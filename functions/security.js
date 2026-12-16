"use strict";

const SHARE_TOKEN_PATTERN = /^[A-Za-z0-9_-]{43}$/;
const LIVE_LOCATION_MAX_AGE_MS = 2 * 60 * 1000;
const ALLOWED_FUTURE_CLOCK_SKEW_MS = 60 * 1000;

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

function isLocationStale(capturedAtMillis, now = Date.now()) {
  if (!Number.isFinite(capturedAtMillis)) return true;
  const ageMs = now - capturedAtMillis;
  return ageMs < -ALLOWED_FUTURE_CLOCK_SKEW_MS || ageMs > LIVE_LOCATION_MAX_AGE_MS;
}

module.exports = {
  isValidShareToken,
  isValidLocationPoint,
  isNewerLocationPoint,
  isLocationStale
};
