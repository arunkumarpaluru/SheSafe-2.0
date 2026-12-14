import { createHash, randomBytes } from "node:crypto";
import { initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { FieldValue, Timestamp, getFirestore } from "firebase-admin/firestore";
import { getMessaging } from "firebase-admin/messaging";
import { HttpsError, onCall } from "firebase-functions/v2/https";
import { defineSecret } from "firebase-functions/params";
import { logger } from "firebase-functions";
import { isEventId, isFcmToken, isInvitationId, maySendGuardianAlert, normalizeEmail, verifiedUid } from "./policy.js";

initializeApp();
const db = getFirestore();
const INVITATION_TTL_MS = 7 * 24 * 60 * 60 * 1000;
const CALLABLE_OPTIONS = { region: "asia-south1", enforceAppCheck: true, maxInstances: 10 };

type CallableRequest = {
  auth?: { uid: string; token: Record<string, unknown> } | null;
  data?: Record<string, unknown>;
};

function requireVerifiedUser(request: CallableRequest): string {
  const auth = request.auth;
  if (!auth) throw new HttpsError("unauthenticated", "Sign in to continue.");
  const uid = verifiedUid(auth);
  if (!uid) throw new HttpsError("failed-precondition", "Verify your email before managing guardians.");
  return uid;
}

function tokenId(token: string): string {
  return createHash("sha256").update(token).digest("hex");
}

function deliveryId(ownerUid: string, linkId: string, eventId: string): string {
  return createHash("sha256").update(ownerUid + ":" + linkId + ":" + eventId).digest("hex");
}

/** Creates a pending invitation for an existing, verified account. */
export const inviteGuardian = onCall(CALLABLE_OPTIONS, async (request) => {
  const ownerUid = requireVerifiedUser(request);
  const invitedEmail = normalizeEmail(request.data?.email);
  if (!invitedEmail) throw new HttpsError("invalid-argument", "Enter a valid guardian email address.");
  const owner = await getAuth().getUser(ownerUid);
  if (owner.email?.toLowerCase() === invitedEmail) {
    throw new HttpsError("invalid-argument", "You cannot invite your own account.");
  }

  // Do not look up the invited email here: doing so would expose account
  // existence. The recipient proves control by accepting while signed in to
  // a verified account with this exact normalized email.

  const invitationId = randomBytes(24).toString("hex");
  const invitationRef = db.collection("guardianInvitations").doc(invitationId);
  const rateRef = db.collection("guardianInvitationRateLimits").doc(ownerUid);
  const dayKey = new Date().toISOString().slice(0, 10);

  // Enforce duplicate-invitation and daily-cap checks in the same
  // transaction as creation so concurrent requests cannot race past them.
  await db.runTransaction(async (tx) => {
    const [pending, rate] = await Promise.all([
      tx.get(db.collection("guardianInvitations")
        .where("ownerUid", "==", ownerUid)
        .where("invitedEmail", "==", invitedEmail)
        .where("status", "==", "pending").limit(1)),
      tx.get(rateRef)
    ]);
    if (!pending.empty) throw new HttpsError("already-exists", "An invitation is already pending.");
    const count = rate.get("dayKey") === dayKey ? Number(rate.get("count") ?? 0) : 0;
    if (count >= 10) {
      throw new HttpsError("resource-exhausted", "You have reached the daily guardian invitation limit.");
    }
    tx.create(invitationRef, {
      ownerUid, invitedEmail, status: "pending",
      createdAt: FieldValue.serverTimestamp(),
      expiresAt: Timestamp.fromMillis(Date.now() + INVITATION_TTL_MS)
    });
    tx.set(rateRef, {
      dayKey, count: count + 1, updatedAt: FieldValue.serverTimestamp()
    });
  });
  return { invitationId, status: "pending", expiresInDays: 7 };
});

/** Guardian acceptance is bound to the verified email address in the invitation. */
export const acceptGuardianInvitation = onCall(CALLABLE_OPTIONS, async (request) => {
  const guardianUid = requireVerifiedUser(request);
  const invitationId = request.data?.invitationId;
  if (!isInvitationId(invitationId)) throw new HttpsError("invalid-argument", "Invalid invitation.");
  const guardian = await getAuth().getUser(guardianUid);
  if (!guardian.emailVerified) throw new HttpsError("failed-precondition", "Verify your email first.");
  const invitationRef = db.collection("guardianInvitations").doc(invitationId);
  const linkRef = db.collection("guardianLinks").doc(invitationId);
  const acceptance = await db.runTransaction(async (tx) => {
    const invitation = await tx.get(invitationRef);
    if (!invitation.exists) throw new HttpsError("not-found", "Invitation not found.");
    const data = invitation.data()!;
    if (data.status !== "pending") throw new HttpsError("failed-precondition", "Invitation is no longer pending.");
    if (!(data.expiresAt instanceof Timestamp) || data.expiresAt.toMillis() <= Date.now()) {
      tx.update(invitationRef, { status: "expired", updatedAt: FieldValue.serverTimestamp() });
      return "expired" as const;
    }
    if (guardian.email?.toLowerCase() !== data.invitedEmail) {
      throw new HttpsError("permission-denied", "Sign in with the verified email address that received this invitation.");
    }
    if (data.ownerUid === guardianUid) throw new HttpsError("failed-precondition", "Invalid invitation.");
    const existingLink = await tx.get(db.collection("guardianLinks")
      .where("ownerUid", "==", data.ownerUid)
      .where("guardianUid", "==", guardianUid)
      .where("status", "==", "accepted").limit(1));
    if (!existingLink.empty) {
      tx.update(invitationRef, {
        status: "already_linked", updatedAt: FieldValue.serverTimestamp()
      });
      return "already-linked" as const;
    }
    tx.update(invitationRef, {
      status: "accepted", guardianUid, acceptedAt: FieldValue.serverTimestamp()
    });
    tx.create(linkRef, {
      ownerUid: data.ownerUid, guardianUid, status: "accepted",
      invitationId, createdAt: FieldValue.serverTimestamp(),
      acceptedAt: FieldValue.serverTimestamp()
    });
    return "accepted" as const;
  });
  if (acceptance === "expired") throw new HttpsError("deadline-exceeded", "Invitation has expired.");
  if (acceptance === "already-linked") {
    throw new HttpsError("already-exists", "These accounts already have an active guardian connection.");
  }
  return { status: "accepted", linkId: invitationId };
});

/** Either participant can revoke a link; delivery checks the status before every send. */
export const revokeGuardianLink = onCall(CALLABLE_OPTIONS, async (request) => {
  const uid = requireVerifiedUser(request);
  const linkId = request.data?.linkId;
  if (!isInvitationId(linkId)) throw new HttpsError("invalid-argument", "Invalid guardian link.");
  const ref = db.collection("guardianLinks").doc(linkId);
  await db.runTransaction(async (tx) => {
    const snap = await tx.get(ref);
    if (!snap.exists) throw new HttpsError("not-found", "Guardian link not found.");
    const data = snap.data()!;
    if (uid !== data.ownerUid && uid !== data.guardianUid) {
      throw new HttpsError("permission-denied", "You are not part of this guardian link.");
    }
    if (data.status !== "revoked") {
      tx.update(ref, { status: "revoked", revokedBy: uid, revokedAt: FieldValue.serverTimestamp() });
    }
  });
  return { status: "revoked" };
});

/** Register only the signed-in user's own FCM token; raw tokens are never document IDs. */
export const registerGuardianDevice = onCall(CALLABLE_OPTIONS, async (request) => {
  const uid = requireVerifiedUser(request);
  const token = request.data?.token;
  if (!isFcmToken(token)) throw new HttpsError("invalid-argument", "Invalid notification token.");
  const acceptedGuardianLink = await db.collection("guardianLinks")
    .where("guardianUid", "==", uid)
    .where("status", "==", "accepted")
    .limit(1).get();
  if (acceptedGuardianLink.empty) {
    throw new HttpsError("failed-precondition", "Accept a guardian connection before registering this device for guardian alerts.");
  }
  await db.collection("users").doc(uid).collection("devices").doc(tokenId(token)).set({
    token, updatedAt: FieldValue.serverTimestamp(), platform: "android"
  });
  return { registered: true };
});

/** Remove the current user's device token when they explicitly sign out. */
export const unregisterGuardianDevice = onCall(CALLABLE_OPTIONS, async (request) => {
  const uid = requireVerifiedUser(request);
  const token = request.data?.token;
  if (!isFcmToken(token)) throw new HttpsError("invalid-argument", "Invalid notification token.");
  await db.collection("users").doc(uid).collection("devices").doc(tokenId(token)).delete();
  return { registered: false };
});

/**
 * Deliver one generic alert per owner/link/SOS-event tuple.
 * The event UUID is generated by the Android SOS flow; no location or medical
 * data is accepted. A server-side idempotency record and owner rate limit
 * prevent duplicate taps/retries from producing repeated guardian alerts.
 */
export const sendGuardianAlert = onCall(CALLABLE_OPTIONS, async (request) => {
  const ownerUid = requireVerifiedUser(request);
  const linkId = request.data?.linkId;
  const eventId = request.data?.eventId;
  if (!isInvitationId(linkId) || !isEventId(eventId)) {
    throw new HttpsError("invalid-argument", "A valid guardian link and SOS event ID are required.");
  }
  const linkRef = db.collection("guardianLinks").doc(linkId);
  const link = await linkRef.get();
  const linkData = link.data();
  if (!link.exists || !linkData || linkData.ownerUid !== ownerUid || linkData.status !== "accepted") {
    throw new HttpsError("permission-denied", "No active guardian authorization exists.");
  }
  const guardianUid = linkData.guardianUid as string;
  if (!maySendGuardianAlert(linkData, ownerUid, guardianUid)) {
    throw new HttpsError("permission-denied", "Guardian authorization is invalid.");
  }

  const id = deliveryId(ownerUid, linkId, eventId);
  const deliveryRef = db.collection("guardianAlertDeliveries").doc(id);
  const rateRef = db.collection("guardianAlertRateLimits").doc(ownerUid + "_" + linkId);
  const reservation = await db.runTransaction(async (tx) => {
    const [delivery, rate] = await Promise.all([tx.get(deliveryRef), tx.get(rateRef)]);
    if (delivery.exists) {
      const status = delivery.get("status");
      if (status === "sent") return "duplicate" as const;
      const updatedAt = delivery.get("updatedAt");
      const recentInFlight = status === "sending" && updatedAt instanceof Timestamp &&
        Date.now() - updatedAt.toMillis() < 120_000;
      if (recentInFlight) return "duplicate" as const;
    }
    const lastSent = rate.get("lastAttemptAt");
    if (lastSent instanceof Timestamp && Date.now() - lastSent.toMillis() < 30_000) {
      throw new HttpsError("resource-exhausted", "Please wait before sending another guardian alert.");
    }
    tx.set(deliveryRef, {
      ownerUid, guardianUid, linkId, eventId, status: "sending",
      createdAt: FieldValue.serverTimestamp(), updatedAt: FieldValue.serverTimestamp()
    });
    tx.set(rateRef, { lastAttemptAt: FieldValue.serverTimestamp() }, { merge: true });
    return "reserved" as const;
  });
  if (reservation === "duplicate") return { sent: 0, duplicate: true };

  try {
    // Re-check authorization after reserving the idempotency key.
    const currentLink = await linkRef.get();
    if (!currentLink.exists || currentLink.get("status") !== "accepted" ||
        currentLink.get("ownerUid") !== ownerUid || currentLink.get("guardianUid") !== guardianUid) {
      await deliveryRef.update({ status: "revoked_before_delivery", updatedAt: FieldValue.serverTimestamp() });
      throw new HttpsError("permission-denied", "Guardian connection was revoked.");
    }

    const devices = await db.collection("users").doc(guardianUid).collection("devices").limit(500).get();
    // Keep token/document pairs together: filtering malformed records must not
    // shift FCM response indexes onto the wrong Firestore device document.
    const tokenDocuments = devices.docs.flatMap((doc) => {
      const token = doc.get("token");
      return isFcmToken(token) ? [{ token, ref: doc.ref }] : [];
    });
    const tokens = tokenDocuments.map((device) => device.token);
    if (tokens.length === 0) {
      await deliveryRef.update({ status: "no_device", updatedAt: FieldValue.serverTimestamp() });
      return { sent: 0, reason: "no_registered_guardian_device" };
    }

    const result = await getMessaging().sendEachForMulticast({
      tokens,
      notification: {
        title: "SheSafe safety alert",
        body: "A person who linked with you has requested your attention. Open SheSafe."
      },
      data: { type: "guardian_safety_alert", version: "1", eventId },
      android: {
        priority: "high",
        notification: { channelId: "shesafe_firebase_updates" }
      }
    });
    const batch = db.batch();
    result.responses.forEach((response, index) => {
      if (!response.success && response.error?.code === "messaging/registration-token-not-registered") {
        batch.delete(tokenDocuments[index].ref);
      }
    });
    batch.update(deliveryRef, {
      status: result.successCount > 0 ? "sent" : "failed",
      sentCount: result.successCount, failedCount: result.failureCount,
      updatedAt: FieldValue.serverTimestamp()
    });
    await batch.commit();
    return { sent: result.successCount, failed: result.failureCount };
  } catch (error) {
    const code = (error as { code?: string }).code;
    if (code !== "permission-denied") {
      await deliveryRef.set({ status: "failed", updatedAt: FieldValue.serverTimestamp() }, { merge: true });
    }
    throw error;
  }
});


const GEMINI_API_KEY = defineSecret("GEMINI_API_KEY");

/** Optional AI safety guidance. Requires verified auth and App Check. */
export const generateSafetyGuidance = onCall(
  { ...CALLABLE_OPTIONS, secrets: [GEMINI_API_KEY], timeoutSeconds: 30 },
  async (request) => {
    const uid = requireVerifiedUser(request);
    const message = request.data?.message;
    if (typeof message !== "string" || message.trim().length < 2 || message.length > 1200) {
      throw new HttpsError("invalid-argument", "Enter a question between 2 and 1,200 characters.");
    }
    const rateRef = db.collection("geminiRateLimits").doc(uid);
    await db.runTransaction(async (tx) => {
      const snapshot = await tx.get(rateRef);
      const previous = (snapshot.get("requests") as number[] | undefined) ?? [];
      const recent = previous.filter((time) => Number.isFinite(time) && Date.now() - time < 3600000);
      if (recent.length >= 12) throw new HttpsError("resource-exhausted", "Gemini guidance limit reached. Try again later.");
      recent.push(Date.now());
      tx.set(rateRef, { requests: recent, updatedAt: FieldValue.serverTimestamp() });
    });
    const key = GEMINI_API_KEY.value();
    if (!key) throw new HttpsError("failed-precondition", "Gemini is not configured by the app owner.");
    const response = await fetch(
      "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent",
      {
        method: "POST",
        headers: { "Content-Type": "application/json", "x-goog-api-key": key },
        body: JSON.stringify({
          systemInstruction: { parts: [{ text:
            "You are the optional SheSafe safety-planning companion. Give concise, practical, non-alarmist general safety guidance. If the user may be in immediate danger, tell them to use the app's SOS control if safe and contact local emergency services. Never imply you can send SOS, locate the user, contact guardians or dispatch help. Do not request identifying information, exact addresses, phone numbers, medical records or passwords. Do not advise violence or dangerous confrontation. Acknowledge uncertainty; refer medical/legal questions to qualified professionals."
          }] },
          contents: [{ role: "user", parts: [{ text: message.trim() }] }],
          generationConfig: { temperature: 0.35, maxOutputTokens: 400 }
        })
      }
    );
    if (!response.ok) {
      logger.warn("Gemini request failed", { status: response.status });
      throw new HttpsError("unavailable", "Gemini guidance is temporarily unavailable.");
    }
    const payload = await response.json() as {
      candidates?: Array<{ content?: { parts?: Array<{ text?: string }> } }>;
    };
    const answer = payload.candidates?.[0]?.content?.parts?.map((part) => part.text ?? "").join("").trim();
    if (!answer) throw new HttpsError("unavailable", "Gemini did not return usable guidance.");
    return { text: answer.slice(0, 5000) };
  }
);
