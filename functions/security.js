"use strict";

const SHARE_TOKEN_PATTERN = /^[A-Za-z0-9_-]{43}$/;
const LIVE_LOCATION_MAX_AGE_MS = 2 * 60 * 1000;
const ALLOWED_FUTURE_CLOCK_SKEW_MS = 60 * 1000;
const MAX_LOCATION_TIMESTAMP_SKEW_MS = 5 * 60 * 1000;

function isValidShareToken(value) {
  return typeof value === "string" && SHARE_TOKEN_PATTERN.test(value);
}

function isValidSessionId(value) {
  return typeof value === "string" &&
    /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(value);
}

function normalizeSessionId(value) {
  return isValidSessionId(value) ? value.toLowerCase() : null;
}

function isValidSessionDurationMinutes(value) {
  return Number.isInteger(value) && value >= 5 && value <= 1440;
}

/** Fail closed when an expiry field is missing, malformed, or uses an unsafe clock. */
function isExpiredTimestamp(timestamp, now = Date.now()) {
  if (!timestamp || typeof timestamp.toMillis !== "function" || !Number.isSafeInteger(now) || now <= 0) {
    return true;
  }
  let expiresAt;
  try {
    expiresAt = timestamp.toMillis();
  } catch (_) {
    return true;
  }
  return !Number.isSafeInteger(expiresAt) || expiresAt <= 0 || expiresAt <= now;
}

function isValidLocationPoint(point, now = Date.now()) {
  if (!point || typeof point !== "object" || Array.isArray(point)) return false;
  const { latitude, longitude, capturedAtMillis } = point;
  if (!Number.isSafeInteger(capturedAtMillis) || !Number.isSafeInteger(now)) return false;
  const timestampDelta = capturedAtMillis - now;
  const timestampInRange = Number.isSafeInteger(timestampDelta) &&
    timestampDelta >= -MAX_LOCATION_TIMESTAMP_SKEW_MS &&
    timestampDelta <= MAX_LOCATION_TIMESTAMP_SKEW_MS;
  return Number.isFinite(latitude) &&
    latitude >= -90 && latitude <= 90 &&
    Number.isFinite(longitude) &&
    longitude >= -180 && longitude <= 180 &&
    timestampInRange;
}

/**
 * Normalize optional Android location accuracy before persistence.
 * Unknown, negative, or non-numeric values are represented as null;
 * very large finite values are capped to avoid unbounded client input.
 */
function normalizeAccuracyMeters(value) {
  if (!Number.isFinite(value) || value < 0) return null;
  return Math.min(value, 10_000);
}

function isLocationStale(capturedAtMillis, now = Date.now()) {
  if (!Number.isSafeInteger(capturedAtMillis) || !Number.isSafeInteger(now)) return true;
  const ageMs = now - capturedAtMillis;
  if (!Number.isSafeInteger(ageMs)) return true;
  return ageMs < -ALLOWED_FUTURE_CLOCK_SKEW_MS || ageMs > LIVE_LOCATION_MAX_AGE_MS;
}

module.exports = { isValidShareToken, isValidSessionId, normalizeSessionId, isValidSessionDurationMinutes, isExpiredTimestamp, isValidLocationPoint, isLocationStale, normalizeAccuracyMeters };
