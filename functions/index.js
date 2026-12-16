const { onCall, onRequest, HttpsError } = require("firebase-functions/v2/https");
const { defineSecret } = require("firebase-functions/params");
const { validateChatInput, extractResponseText, CHAT_MAX_OUTPUT_TOKENS } = require("./ai");
const OPENAI_API_KEY = defineSecret("OPENAI_API_KEY");
const { initializeApp } = require("firebase-admin/app");
const { getFirestore, Timestamp } = require("firebase-admin/firestore");
const crypto = require("node:crypto");
const { isValidShareToken, isValidGuardianAcknowledgementResponse, isValidLocationPoint, isNewerLocationPoint, isLocationUploadIntervalAllowed, canCreateLocationShare, isLocationStale } = require("./security");

initializeApp();
const db = getFirestore();
const REGION = "asia-south1";
const MAX_SESSION_MS = 24 * 60 * 60 * 1000;
const DEFAULT_SESSION_MS = 60 * 60 * 1000;
const hashToken = (token) => crypto.createHash("sha256").update(token).digest("hex");
const clean = (value, max) => typeof value === "string" ? value.trim().slice(0, max) : "";

exports.createLocationShare = onCall({ region: REGION, enforceAppCheck: true }, async (request) => {
  if (!request.auth) throw new HttpsError("unauthenticated", "Sign in before starting location sharing.");
  const purpose = request.data?.purpose;
  if (!["SOS", "JOURNEY", "MANUAL"].includes(purpose)) throw new HttpsError("invalid-argument", "Invalid sharing purpose.");
  const requestedMinutes = Number(request.data?.expiresInMinutes || 60);
  if (!Number.isInteger(requestedMinutes) || requestedMinutes < 5 || requestedMinutes > 1440) {
    throw new HttpsError("invalid-argument", "Expiry must be between 5 minutes and 24 hours.");
  }
  const projectId = process.env.GCLOUD_PROJECT || process.env.GCP_PROJECT;
  if (!projectId) throw new HttpsError("internal", "Firebase project ID is unavailable.");
  const uid = request.auth.uid;
  const sessionId = crypto.randomUUID();
  const token = crypto.randomBytes(32).toString("base64url");
  const expiresAt = Timestamp.fromMillis(Date.now() + Math.min(requestedMinutes * 60000, MAX_SESSION_MS));
  const sessionRef = db.collection("locationSessions").doc(sessionId);
  const tokenRef = db.collection("locationShareTokens").doc(hashToken(token));
  const rateRef = db.collection("locationShareRateLimits").doc(uid);
  await db.runTransaction(async (tx) => {
    const rateSnap = await tx.get(rateRef);
    const rate = rateSnap.exists ? rateSnap.data() : {};
    const now = Date.now();
    const windowStartedAt = rate.windowStartedAt?.toMillis?.() ?? null;
    const count = rate.count ?? 0;
    if (!canCreateLocationShare(windowStartedAt, count, now)) {
      throw new HttpsError("resource-exhausted", "Too many sharing sessions were created. Try again later.");
    }
    const resetWindow = windowStartedAt == null || now - windowStartedAt >= 60 * 60 * 1000;
    tx.create(sessionRef, {
      ownerUid: uid, purpose, active: true, createdAt: Timestamp.now(),
      expiresAt, lastLocation: null, lastUpdatedAt: null
    });
    tx.create(tokenRef, { sessionId, ownerUid: uid, active: true, createdAt: Timestamp.now(), expiresAt });
    tx.set(rateRef, {
      windowStartedAt: Timestamp.fromMillis(resetWindow ? now : windowStartedAt),
      count: resetWindow ? 1 : count + 1
    });
  });
  const shareUrl = `https://${projectId}.web.app/share.html#${token}`;
  return { sessionId, shareUrl, expiresAtMillis: expiresAt.toMillis() };
});

exports.updateSharedLocation = onCall({ region: REGION, enforceAppCheck: true }, async (request) => {
  if (!request.auth) throw new HttpsError("unauthenticated", "Authentication required.");
  const sessionId = clean(request.data?.sessionId, 80);
  // Keep the callable payload type-strict: Number(null), Number(""), and
  // numeric strings otherwise coerce to valid coordinates or timestamps.
  const latitude = request.data?.latitude;
  const longitude = request.data?.longitude;
  const accuracyMeters = request.data?.accuracyMeters;
  const capturedAtMillis = request.data?.capturedAtMillis;
  if (!sessionId || !isValidLocationPoint({ latitude, longitude, capturedAtMillis })) {
    throw new HttpsError("invalid-argument", "Invalid or stale location point.");
  }
  const ref = db.collection("locationSessions").doc(sessionId);
  await db.runTransaction(async (tx) => {
    const snap = await tx.get(ref);
    if (!snap.exists) throw new HttpsError("not-found", "Sharing session not found.");
    const session = snap.data();
    if (session.ownerUid !== request.auth.uid) throw new HttpsError("permission-denied", "Not the session owner.");
    if (!session.active || session.expiresAt.toMillis() <= Date.now()) throw new HttpsError("failed-precondition", "Sharing session expired or stopped.");
    const previousCapturedAtMillis = session.lastLocation?.capturedAt?.toMillis?.() ?? null;
    const previousUpdatedAtMillis = session.lastUpdatedAt?.toMillis?.() ?? null;
    if (!isLocationUploadIntervalAllowed(previousUpdatedAtMillis)) {
      throw new HttpsError("resource-exhausted", "Location updates are temporarily rate limited.");
    }
    if (!isNewerLocationPoint(previousCapturedAtMillis, capturedAtMillis)) {
      throw new HttpsError("failed-precondition", "An older or duplicate location update cannot replace newer data.");
    }
    tx.update(ref, {
      lastLocation: {
        latitude, longitude,
        accuracyMeters: Number.isFinite(accuracyMeters) && accuracyMeters >= 0 ? Math.min(accuracyMeters, 10000) : null,
        capturedAt: Timestamp.fromMillis(capturedAtMillis)
      },
      lastUpdatedAt: Timestamp.now()
    });
  });
  return { accepted: true };
});

exports.stopLocationShare = onCall({ region: REGION, enforceAppCheck: true }, async (request) => {
  if (!request.auth) throw new HttpsError("unauthenticated", "Authentication required.");
  const sessionId = clean(request.data?.sessionId, 80);
  if (!sessionId) throw new HttpsError("invalid-argument", "Session ID required.");
  const ref = db.collection("locationSessions").doc(sessionId);
  await db.runTransaction(async (tx) => {
    const snap = await tx.get(ref);
    if (!snap.exists) return;
    const session = snap.data();
    if (session.ownerUid !== request.auth.uid) throw new HttpsError("permission-denied", "Not the session owner.");
    const tokens = db.collection("locationShareTokens").where("sessionId", "==", sessionId);
    const tokenSnaps = await tx.get(tokens);
    tx.update(ref, { active: false, revokedAt: Timestamp.now(), lastLocation: null });
    tokenSnaps.docs.forEach((doc) => tx.update(doc.ref, { active: false, revokedAt: Timestamp.now() }));
  });
  return { stopped: true };
});

exports.getSharedLocation = onRequest({ region: REGION, cors: false, maxInstances: 20 }, async (req, res) => {
  res.set("Cache-Control", "no-store, max-age=0");
  res.set("X-Content-Type-Options", "nosniff");
  res.set("Referrer-Policy", "no-referrer");
  res.set("X-Frame-Options", "DENY");
  res.set("Content-Security-Policy", "default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'");
  res.set("Allow", "POST");
  if (req.method !== "POST") return res.status(405).json({ error: "POST required" });
  const contentType = String(req.get("content-type") || "").toLowerCase();
  if (!contentType.startsWith("application/json")) return res.status(415).json({ error: "JSON required" });
  const contentLength = Number(req.get("content-length") || 0);
  if ((Number.isFinite(contentLength) && contentLength > 1024) || Buffer.byteLength(JSON.stringify(req.body || {}), "utf8") > 1024) return res.status(413).json({ error: "Request too large" });
  const token = req.body?.token;
  if (!isValidShareToken(token)) return res.status(404).json({ error: "Share link is invalid or expired." });
  try {
    const tokenSnap = await db.collection("locationShareTokens").doc(hashToken(token)).get();
    if (!tokenSnap.exists) return res.status(404).json({ error: "Share link is invalid or expired." });
    const share = tokenSnap.data();
    if (!share.active || share.expiresAt.toMillis() <= Date.now()) return res.status(410).json({ error: "Sharing has stopped or expired." });
    const sessionSnap = await db.collection("locationSessions").doc(share.sessionId).get();
    if (!sessionSnap.exists) return res.status(404).json({ error: "Location session not found." });
    const session = sessionSnap.data();
    if (!session.active || session.expiresAt.toMillis() <= Date.now()) return res.status(410).json({ error: "Sharing has stopped or expired." });
    const point = session.lastLocation;
    if (!point) return res.status(200).json({ status: "waiting", updatedAt: null, location: null });
    const ageMs = Date.now() - point.capturedAt.toMillis();
    return res.status(200).json({
      status: isLocationStale(point.capturedAt.toMillis()) ? "stale" : "live",
      updatedAt: point.capturedAt.toMillis(),
      location: { latitude: point.latitude, longitude: point.longitude, accuracyMeters: point.accuracyMeters }
    });
  } catch (error) {
    console.error("Shared location lookup failed", error);
    return res.status(500).json({ error: "Unable to retrieve location right now." });
  }
});

exports.createGuardianAcknowledgement = onCall({ region: REGION, enforceAppCheck: true }, async (request) => {
  if (!request.auth) throw new HttpsError("unauthenticated", "Authentication required.");
  const eventId = clean(request.data?.eventId, 80);
  const recipientPhone = clean(request.data?.recipientPhone, 24);
  const expiresInMinutes = Number(request.data?.expiresInMinutes ?? 720);
  if (!eventId || !/^[+0-9 ()-]{6,24}$/.test(recipientPhone)) {
    throw new HttpsError("invalid-argument", "A valid event ID and recipient phone are required.");
  }
  if (!Number.isInteger(expiresInMinutes) || expiresInMinutes < 5 || expiresInMinutes > 1440) {
    throw new HttpsError("invalid-argument", "Acknowledgement links must expire within 5 minutes to 24 hours.");
  }
  const projectId = process.env.GCLOUD_PROJECT || process.env.GCP_PROJECT;
  if (!projectId) throw new HttpsError("internal", "Firebase project ID is unavailable.");
  const uid = request.auth.uid;
  const sessionId = crypto.randomUUID();
  const token = crypto.randomBytes(32).toString("base64url");
  const now = Date.now();
  const expiresAt = Timestamp.fromMillis(now + expiresInMinutes * 60000);
  const sessionRef = db.collection("guardianAcknowledgements").doc(sessionId);
  const tokenRef = db.collection("guardianAcknowledgementTokens").doc(hashToken(token));
  const rateRef = db.collection("guardianAcknowledgementRateLimits").doc(uid);
  await db.runTransaction(async (tx) => {
    const rateSnap = await tx.get(rateRef);
    const rate = rateSnap.exists ? rateSnap.data() : {};
    const windowStartedAt = rate.windowStartedAt?.toMillis?.() ?? null;
    const count = rate.count ?? 0;
    if (windowStartedAt != null && !canCreateLocationShare(windowStartedAt, count, now)) {
      throw new HttpsError("resource-exhausted", "Too many acknowledgement links were created. Try again later.");
    }
    const resetWindow = windowStartedAt == null || now - windowStartedAt >= 60 * 60 * 1000;
    tx.create(sessionRef, {
      ownerUid: uid, eventId, recipientPhone, tokenHash: hashToken(token), status: "pending",
      createdAt: Timestamp.fromMillis(now), expiresAt, acknowledgedAt: null, response: null
    });
    tx.create(tokenRef, {
      sessionId, ownerUid: uid, active: true,
      createdAt: Timestamp.fromMillis(now), expiresAt
    });
    tx.set(rateRef, {
      windowStartedAt: Timestamp.fromMillis(resetWindow ? now : windowStartedAt),
      count: resetWindow ? 1 : count + 1
    });
  });
  return { sessionId, shareUrl: `https://${projectId}.web.app/ack.html#${token}`, expiresAtMillis: expiresAt.toMillis() };
});

exports.submitGuardianAcknowledgement = onRequest({ region: REGION, cors: false, maxInstances: 20 }, async (req, res) => {
  res.set("Cache-Control", "no-store, max-age=0");
  res.set("X-Content-Type-Options", "nosniff");
  res.set("Referrer-Policy", "no-referrer");
  res.set("X-Frame-Options", "DENY");
  res.set("Content-Security-Policy", "default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'");
  res.set("Allow", "POST");
  if (req.method !== "POST") return res.status(405).json({ error: "POST required" });
  if (!String(req.get("content-type") || "").toLowerCase().startsWith("application/json")) return res.status(415).json({ error: "JSON required" });
  if (Buffer.byteLength(JSON.stringify(req.body || {}), "utf8") > 1024) return res.status(413).json({ error: "Request too large" });
  const token = req.body?.token;
  const response = req.body?.response;
  if (!isValidShareToken(token) || !isValidGuardianAcknowledgementResponse(response)) {
    return res.status(400).json({ error: "Invalid acknowledgement request." });
  }
  try {
    const tokenRef = db.collection("guardianAcknowledgementTokens").doc(hashToken(token));
    const result = await db.runTransaction(async (tx) => {
      const tokenSnap = await tx.get(tokenRef);
      if (!tokenSnap.exists) return { status: "invalid" };
      const tokenData = tokenSnap.data();
      if (!tokenData.active || tokenData.expiresAt.toMillis() <= Date.now()) return { status: "expired" };
      const sessionRef = db.collection("guardianAcknowledgements").doc(tokenData.sessionId);
      const sessionSnap = await tx.get(sessionRef);
      if (!sessionSnap.exists) return { status: "invalid" };
      const session = sessionSnap.data();
      if (session.status !== "pending" || session.expiresAt.toMillis() <= Date.now()) return { status: "expired" };
      const acknowledgedAt = Timestamp.now();
      tx.update(sessionRef, { status: "acknowledged", response, acknowledgedAt });
      tx.update(tokenRef, { active: false, usedAt: acknowledgedAt });
      return { status: "acknowledged", eventId: session.eventId, acknowledgedAtMillis: acknowledgedAt.toMillis(), response };
    });
    if (result.status === "invalid") return res.status(404).json({ error: "Acknowledgement link is invalid." });
    if (result.status === "expired") return res.status(410).json({ error: "This acknowledgement link has expired or was already used." });
    return res.status(200).json(result);
  } catch (error) {
    console.error("Guardian acknowledgement submission failed", error);
    return res.status(500).json({ error: "Unable to record the acknowledgement." });
  }
});

exports.getGuardianAcknowledgement = onCall({ region: REGION, enforceAppCheck: true }, async (request) => {
  if (!request.auth) throw new HttpsError("unauthenticated", "Authentication required.");
  const sessionId = clean(request.data?.sessionId, 80);
  if (!sessionId) throw new HttpsError("invalid-argument", "Session ID required.");
  const snap = await db.collection("guardianAcknowledgements").doc(sessionId).get();
  if (!snap.exists) throw new HttpsError("not-found", "Acknowledgement request not found.");
  const session = snap.data();
  if (session.ownerUid !== request.auth.uid) throw new HttpsError("permission-denied", "Not the acknowledgement owner.");
  const expired = session.expiresAt.toMillis() <= Date.now();
  return {
    status: expired && session.status === "pending" ? "expired" : session.status,
    eventId: session.eventId,
    recipientPhone: session.recipientPhone,
    response: session.response || null,
    acknowledgedAtMillis: session.acknowledgedAt?.toMillis?.() ?? null,
    expiresAtMillis: session.expiresAt.toMillis()
  };
});


exports.revokeGuardianAcknowledgement = onCall({ region: REGION, enforceAppCheck: true }, async (request) => {
  if (!request.auth) throw new HttpsError("unauthenticated", "Authentication required.");
  const sessionId = clean(request.data?.sessionId, 80);
  if (!sessionId) throw new HttpsError("invalid-argument", "Session ID required.");
  const uid = request.auth.uid;
  const sessionRef = db.collection("guardianAcknowledgements").doc(sessionId);
  await db.runTransaction(async (tx) => {
    const sessionSnap = await tx.get(sessionRef);
    if (!sessionSnap.exists) return;
    const session = sessionSnap.data();
    if (session.ownerUid !== uid) throw new HttpsError("permission-denied", "Not the acknowledgement owner.");
    const tokenHash = session.tokenHash;
    let tokenRef = null;
    let tokenSnap = null;
    if (typeof tokenHash === "string" && /^[a-f0-9]{64}$/.test(tokenHash)) {
      tokenRef = db.collection("guardianAcknowledgementTokens").doc(tokenHash);
      tokenSnap = await tx.get(tokenRef);
    }
    tx.delete(sessionRef);
    if (tokenRef && tokenSnap?.exists) tx.delete(tokenRef);
  });
  return { revoked: true };
});


/**
 * Opt-in text check-in only. This endpoint never receives Medical ID, location,
 * contacts, evidence, or SOS state. Request content is not persisted or logged.
 */
exports.safetyCompanionChat = onCall({
  region: REGION,
  enforceAppCheck: true,
  secrets: [OPENAI_API_KEY],
  timeoutSeconds: 20,
  maxInstances: 10
}, async (request) => {
  if (!request.auth) throw new HttpsError("unauthenticated", "Authentication required.");
  const validation = validateChatInput(request.data?.messages);
  if (!validation.ok) throw new HttpsError("invalid-argument", validation.error);

  const uid = request.auth.uid;
  const rateRef = db.collection("aiChatRateLimits").doc(uid);
  const now = Date.now();
  await db.runTransaction(async (tx) => {
    const snap = await tx.get(rateRef);
    const rate = snap.exists ? snap.data() : {};
    const startedAt = rate.windowStartedAt?.toMillis?.() ?? null;
    const count = rate.count ?? 0;
    if (startedAt != null && now >= startedAt && now - startedAt < 60 * 60 * 1000 && count >= 20) {
      throw new HttpsError("resource-exhausted", "AI check-in limit reached. Try again later.");
    }
    const reset = startedAt == null || now < startedAt || now - startedAt >= 60 * 60 * 1000;
    tx.set(rateRef, {
      windowStartedAt: Timestamp.fromMillis(reset ? now : startedAt),
      count: reset ? 1 : count + 1
    });
  });

  const apiKey = OPENAI_API_KEY.value();
  if (!apiKey) throw new HttpsError("failed-precondition", "AI check-ins are not configured yet.");
  let upstream;
  try {
    upstream = await fetch("https://api.openai.com/v1/responses", {
      method: "POST",
      headers: {
        "Authorization": `Bearer ${apiKey}`,
        "Content-Type": "application/json"
      },
      body: JSON.stringify({
        model: "gpt-4.1-mini",
        store: false,
        max_output_tokens: CHAT_MAX_OUTPUT_TOKENS,
        instructions: [
          "You are SheSafe's optional supportive safety check-in companion, not emergency services.",
          "Be calm, concise, non-judgmental, and practical. Ask one question at a time when clarification is needed.",
          "If the user may be in immediate danger, tell them to move toward a safer public or staffed place if possible and use their device's emergency calling/SOS options or contact local emergency services now.",
          "Never claim to dispatch help, contact guardians, track location, or trigger SOS. Never make calls or send messages.",
          "Do not diagnose, provide legal conclusions, guarantee safety, or discourage seeking trusted human or professional help.",
          "Do not ask for passwords, exact addresses, phone numbers, medical records, or identifying details. The app does not provide you with contacts, Medical ID, evidence, or location.",
          "Do not claim this conversation is confidential or retained for a particular period. The user chose to send the text to an external AI service."
        ].join(" "),
        input: validation.messages.map(({ role, content }) => ({ role, content }))
      }),
      signal: AbortSignal.timeout(12000)
    });
  } catch (_error) {
    throw new HttpsError("unavailable", "The safety companion is temporarily unavailable. Use the app's SOS/HELP controls if you need urgent assistance.");
  }
  if (!upstream.ok) {
    // Do not log the prompt, provider response body, or secret-bearing request.
    throw new HttpsError("unavailable", "The safety companion could not respond. Please try again later.");
  }
  let payload;
  try {
    payload = await upstream.json();
  } catch (_error) {
    throw new HttpsError("unavailable", "The safety companion returned an unreadable response.");
  }
  const reply = extractResponseText(payload);
  if (!reply) throw new HttpsError("unavailable", "The safety companion returned no text. Please try again.");
  return { reply };
});
