const { onCall, onRequest, HttpsError } = require("firebase-functions/v2/https");
const { onSchedule } = require("firebase-functions/v2/scheduler");
const { initializeApp } = require("firebase-admin/app");
const { getFirestore, Timestamp } = require("firebase-admin/firestore");
const crypto = require("node:crypto");
const { isValidShareToken, normalizeSessionId, isValidSessionDurationMinutes, isExpiredTimestamp, isValidLocationPoint, isLocationStale, normalizeAccuracyMeters } = require("./security");

initializeApp();
const db = getFirestore();
const REGION = "asia-south1";
const MAX_SESSION_MS = 24 * 60 * 60 * 1000;
const DEFAULT_SESSION_MS = 60 * 60 * 1000;
const hashToken = (token) => crypto.createHash("sha256").update(token).digest("hex");
exports.createLocationShare = onCall({ region: REGION, enforceAppCheck: false }, async (request) => {
  if (!request.auth) throw new HttpsError("unauthenticated", "Sign in before starting location sharing.");
  const purpose = request.data?.purpose;
  if (!["SOS", "MANUAL"].includes(purpose)) throw new HttpsError("invalid-argument", "Invalid sharing purpose.");
  const requestedMinutes = request.data?.expiresInMinutes ?? 60;
  if (!isValidSessionDurationMinutes(requestedMinutes)) {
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
  await db.runTransaction(async (tx) => {
    tx.create(sessionRef, {
      ownerUid: uid, purpose, active: true, createdAt: Timestamp.now(),
      expiresAt, lastLocation: null, lastUpdatedAt: null
    });
    tx.create(tokenRef, { sessionId, ownerUid: uid, active: true, createdAt: Timestamp.now(), expiresAt });
  });
  const shareUrl = `https://${projectId}.web.app/share.html#${token}`;
  return { sessionId, shareUrl, expiresAtMillis: expiresAt.toMillis() };
});

exports.updateSharedLocation = onCall({ region: REGION, enforceAppCheck: false }, async (request) => {
  if (!request.auth) throw new HttpsError("unauthenticated", "Authentication required.");
  const sessionId = normalizeSessionId(request.data?.sessionId);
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
    if (!session.active || isExpiredTimestamp(session.expiresAt)) throw new HttpsError("failed-precondition", "Sharing session expired or stopped.");
    tx.update(ref, {
      lastLocation: {
        latitude, longitude,
        accuracyMeters: normalizeAccuracyMeters(accuracyMeters),
        capturedAt: Timestamp.fromMillis(capturedAtMillis)
      },
      lastUpdatedAt: Timestamp.now()
    });
  });
  return { accepted: true };
});

exports.stopLocationShare = onCall({ region: REGION, enforceAppCheck: false }, async (request) => {
  if (!request.auth) throw new HttpsError("unauthenticated", "Authentication required.");
  const sessionId = normalizeSessionId(request.data?.sessionId);
  if (!sessionId) throw new HttpsError("invalid-argument", "Valid session ID required.");
  const ref = db.collection("locationSessions").doc(sessionId);
  await db.runTransaction(async (tx) => {
    const snap = await tx.get(ref);
    const tokens = db.collection("locationShareTokens").where("sessionId", "==", sessionId);
    const tokenSnaps = await tx.get(tokens);
    if (!snap.exists) {
      // A missing session must not leave orphaned bearer tokens active.
      if (tokenSnaps.docs.some((doc) => doc.data().ownerUid !== request.auth.uid)) {
        throw new HttpsError("permission-denied", "Not the session owner.");
      }
      const revokedAt = Timestamp.now();
      tokenSnaps.docs.forEach((doc) => tx.update(doc.ref, { active: false, revokedAt }));
      return;
    }
    const session = snap.data();
    if (session.ownerUid !== request.auth.uid) throw new HttpsError("permission-denied", "Not the session owner.");
    const revokedAt = Timestamp.now();
    tx.update(ref, { active: false, revokedAt, lastLocation: null });
    tokenSnaps.docs.forEach((doc) => tx.update(doc.ref, { active: false, revokedAt }));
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
    const sessionId = normalizeSessionId(share.sessionId);
    if (!sessionId) return res.status(404).json({ error: "Location session not found." });
    if (!share.active || isExpiredTimestamp(share.expiresAt)) return res.status(410).json({ error: "Sharing has stopped or expired." });
    const sessionSnap = await db.collection("locationSessions").doc(sessionId).get();
    if (!sessionSnap.exists) return res.status(404).json({ error: "Location session not found." });
    const session = sessionSnap.data();
    if (!session.active || isExpiredTimestamp(session.expiresAt)) return res.status(410).json({ error: "Sharing has stopped or expired." });
    const point = session.lastLocation;
    if (!point) return res.status(200).json({ status: "waiting", updatedAt: null, location: null });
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


/**
 * Remove expired bearer-token and location-session records from Firestore.
 * Public access is already denied at expiry; this scheduled cleanup limits
 * retention of historical location metadata after the link stops working.
 */
exports.cleanupExpiredLocationShares = onSchedule(
  { schedule: "every 24 hours", region: REGION, timeZone: "UTC" },
  async () => {
    const now = Timestamp.now();
    const tokenSnapshot = await db.collection("locationShareTokens")
      .where("expiresAt", "<=", now)
      .limit(400)
      .get();
    if (!tokenSnapshot.empty) {
      const tokenBatch = db.batch();
      tokenSnapshot.docs.forEach((doc) => tokenBatch.delete(doc.ref));
      await tokenBatch.commit();
    }

    const sessionSnapshot = await db.collection("locationSessions")
      .where("expiresAt", "<=", now)
      .limit(400)
      .get();
    if (!sessionSnapshot.empty) {
      const sessionBatch = db.batch();
      sessionSnapshot.docs.forEach((doc) => sessionBatch.delete(doc.ref));
      await sessionBatch.commit();
    }
    return {
      deletedTokens: tokenSnapshot.size,
      deletedSessions: sessionSnapshot.size
    };
  }
);
