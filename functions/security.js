"use strict";

const SHARE_TOKEN_PATTERN = /^[A-Za-z0-9_-]{43}$/;
const LIVE_LOCATION_MAX_AGE_MS = 2 * 60 * 1000;
const ALLOWED_FUTURE_CLOCK_SKEW_MS = 60 * 1000;
const LOCATION_UPLOAD_MIN_INTERVAL_MS = 10 * 1000;
const SHARE_CREATION_WINDOW_MS = 60 * 60 * 1000;
const SHARE_CREATION_MAX_PER_WINDOW = 60;
const GUARDIAN_ACK_RESPONSES = new Set(["RECEIVED", "CONTACTING", "NEED_HELP"]);

function isValidGuardianAcknowledgementResponse(value) {
  return typeof value === "string" && GUARDIAN_ACK_RESPONSES.has(value);
}

function isValidShareToken(value) {
  return typeof value === "string" && SHARE_TOKEN_PATTERN.test(value);
}

function isValidLocationPoint({ latitude, longitude, capturedAtMillis }, now = Date.now()) {
  return Number.isFinite(latitude) &&
    latitude >= -90 && latitude <= 90 &&
    Number.isFinite(longitude) &&
    longitude >= -180 && longitude <= 180 &&
    Number.isFinite(capturedAtMillis) &&
    Math.abs(now - capturedAtMillis) <= 5 * 60 * 1000;
}

/**
 * Prevent delayed or duplicated network requests from moving a share backwards
 * in time. A null previous timestamp represents the first accepted point.
 */
function isNewerLocationPoint(previousCapturedAtMillis, nextCapturedAtMillis) {
  if (!Number.isFinite(nextCapturedAtMillis)) return false;
  if (previousCapturedAtMillis == null) return true;
  return Number.isFinite(previousCapturedAtMillis) &&
    nextCapturedAtMillis > previousCapturedAtMillis;
}

function isLocationUploadIntervalAllowed(lastUpdatedAtMillis, now = Date.now()) {
  if (lastUpdatedAtMillis == null) return true;
  return Number.isFinite(lastUpdatedAtMillis) && now >= lastUpdatedAtMillis &&
    now - lastUpdatedAtMillis >= LOCATION_UPLOAD_MIN_INTERVAL_MS;
}

function canCreateLocationShare(windowStartedAtMillis, count, now = Date.now()) {
  if (windowStartedAtMillis == null || !Number.isFinite(windowStartedAtMillis)) return true;
  if (!Number.isFinite(count) || !Number.isInteger(count) || count < 0 || now < windowStartedAtMillis) return false;
  if (now - windowStartedAtMillis >= SHARE_CREATION_WINDOW_MS) return true;
  return count < SHARE_CREATION_MAX_PER_WINDOW;
}

function isLocationStale(capturedAtMillis, now = Date.now()) {
  if (!Number.isFinite(capturedAtMillis)) return true;
  const ageMs = now - capturedAtMillis;
  return ageMs < -ALLOWED_FUTURE_CLOCK_SKEW_MS || ageMs > LIVE_LOCATION_MAX_AGE_MS;
}

module.exports = {
  isValidShareToken,
  isValidGuardianAcknowledgementResponse,
  isValidLocationPoint,
  isNewerLocationPoint,
  isLocationUploadIntervalAllowed,
  canCreateLocationShare,
  isLocationStale
};
