"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const { isValidShareToken, isValidSessionId, normalizeSessionId, isValidSessionDurationMinutes, isExpiredTimestamp, isValidLocationPoint, isLocationStale, normalizeAccuracyMeters } = require("./security");

test("accepts only a 256-bit base64url share token shape", () => {
  assert.equal(isValidShareToken("A".repeat(43)), true);
  assert.equal(isValidShareToken("A".repeat(42)), false);
  assert.equal(isValidShareToken("A".repeat(44)), false);
  assert.equal(isValidShareToken("A".repeat(42) + "!"), false);
  assert.equal(isValidShareToken(null), false);
  assert.equal(isValidShareToken("A".repeat(42) + " "), false);
  assert.equal(isValidShareToken("Ａ".repeat(43)), false);
  assert.equal(isValidShareToken(""), false);
});

test("accepts only integer location-share durations from five minutes to one day", () => {
  assert.equal(isValidSessionDurationMinutes(5), true);
  assert.equal(isValidSessionDurationMinutes(60), true);
  assert.equal(isValidSessionDurationMinutes(1440), true);
  assert.equal(isValidSessionDurationMinutes(0), false);
  assert.equal(isValidSessionDurationMinutes(4), false);
  assert.equal(isValidSessionDurationMinutes(1441), false);
  assert.equal(isValidSessionDurationMinutes("60"), false);
  assert.equal(isValidSessionDurationMinutes(60.5), false);
  assert.equal(isValidSessionDurationMinutes(Number.NaN), false);
});

test("accepts only UUID v4 session identifiers", () => {
  assert.equal(isValidSessionId("550e8400-e29b-41d4-a716-446655440000"), true);
  assert.equal(isValidSessionId("550E8400-E29B-41D4-A716-446655440000"), true);
  assert.equal(isValidSessionId("550e8400-e29b-11d4-a716-446655440000"), false);
  assert.equal(isValidSessionId("../locationSessions/session"), false);
  assert.equal(isValidSessionId("not-a-uuid"), false);
  assert.equal(isValidSessionId(null), false);
});


test("fails closed for missing, malformed, expired, and unsafe expiry timestamps", () => {
  const now = 1_800_000_000_000;
  assert.equal(isExpiredTimestamp({ toMillis: () => now + 1 }, now), false);
  assert.equal(isExpiredTimestamp({ toMillis: () => now }, now), true);
  assert.equal(isExpiredTimestamp({ toMillis: () => now - 1 }, now), true);
  assert.equal(isExpiredTimestamp(null, now), true);
  assert.equal(isExpiredTimestamp({}, now), true);
  assert.equal(isExpiredTimestamp({ toMillis: () => Number.NaN }, now), true);
  assert.equal(isExpiredTimestamp({ toMillis: () => Number.MAX_SAFE_INTEGER + 1 }, now), true);
  assert.equal(isExpiredTimestamp({ toMillis: () => { throw new Error("invalid timestamp"); } }, now), true);
  assert.equal(isExpiredTimestamp({ toMillis: () => now + 1 }, 0), true);
});

test("validates coordinate ranges and rejects stale/future timestamps", () => {
  const now = 1_800_000_000_000;
  assert.equal(isValidLocationPoint({ latitude: 0, longitude: 0, capturedAtMillis: now }, now), true);
  assert.equal(isValidLocationPoint({ latitude: 91, longitude: 0, capturedAtMillis: now }, now), false);
  assert.equal(isValidLocationPoint({ latitude: 0, longitude: 181, capturedAtMillis: now }, now), false);
  assert.equal(isValidLocationPoint({ latitude: 0, longitude: 0, capturedAtMillis: now - 300_001 }, now), false);
  assert.equal(isValidLocationPoint({ latitude: 0, longitude: 0, capturedAtMillis: now + 300_001 }, now), false);
  assert.equal(isValidLocationPoint({ latitude: "0", longitude: 0, capturedAtMillis: now }, now), false);
  assert.equal(isValidLocationPoint({ latitude: null, longitude: 0, capturedAtMillis: now }, now), false);
  assert.equal(isValidLocationPoint({ latitude: 0, longitude: "0", capturedAtMillis: now }, now), false);
  assert.equal(isValidLocationPoint({ latitude: 0, longitude: 0, capturedAtMillis: String(now) }, now), false);
  assert.equal(isValidLocationPoint({
    latitude: 0, longitude: 0, capturedAtMillis: Number.MAX_SAFE_INTEGER
  }, Number.MIN_SAFE_INTEGER), false);
});

test("rejects missing and non-object location payloads without throwing", () => {
  assert.equal(isValidLocationPoint(null, 1_800_000_000_000), false);
  assert.equal(isValidLocationPoint(undefined, 1_800_000_000_000), false);
  assert.equal(isValidLocationPoint([], 1_800_000_000_000), false);
  assert.equal(isValidLocationPoint("location", 1_800_000_000_000), false);
});

test("rejects unsafe, fractional, and extreme timestamps without integer overflow", () => {
  const now = 1_800_000_000_000;
  for (const capturedAtMillis of [
    Number.MIN_SAFE_INTEGER,
    Number.MAX_SAFE_INTEGER,
    Number.MIN_VALUE,
    Number.MAX_VALUE,
    Number.POSITIVE_INFINITY,
    Number.NaN,
    now + 0.5
  ]) {
    assert.equal(
      isValidLocationPoint({ latitude: 0, longitude: 0, capturedAtMillis }, now),
      false
    );
  }
});

test("normalizes optional location accuracy without trusting unbounded input", () => {
  assert.equal(normalizeAccuracyMeters(0), 0);
  assert.equal(normalizeAccuracyMeters(12.5), 12.5);
  assert.equal(normalizeAccuracyMeters(10_001), 10_000);
  assert.equal(normalizeAccuracyMeters(-1), null);
  assert.equal(normalizeAccuracyMeters(Number.NaN), null);
  assert.equal(normalizeAccuracyMeters(Number.POSITIVE_INFINITY), null);
  assert.equal(normalizeAccuracyMeters("25"), null);
  assert.equal(normalizeAccuracyMeters(null), null);
});

test("does not label old or materially future-dated fixes as live", () => {
  const now = 1_800_000_000_000;
  assert.equal(isLocationStale(now, now), false);
  assert.equal(isLocationStale(now - 120_000, now), false);
  assert.equal(isLocationStale(now - 120_001, now), true);
  assert.equal(isLocationStale(now + 60_000, now), false);
  assert.equal(isLocationStale(now + 60_001, now), true);
  assert.equal(isLocationStale(now - 120_001, now), true);
  assert.equal(isLocationStale(now + 60_001, now), true);
  assert.equal(isLocationStale(now + 30_000, now), false);
  assert.equal(isLocationStale(Number.NaN, now), true);
  assert.equal(isLocationStale(now + 0.5, now), true);
  assert.equal(isLocationStale(now, Number.NaN), true);
  assert.equal(isLocationStale(now, Number.POSITIVE_INFINITY), true);
  assert.equal(isLocationStale(Number.MAX_SAFE_INTEGER, Number.MIN_SAFE_INTEGER), true);
});

test("accepts location timestamps exactly at both allowed skew boundaries", () => {
  const now = 1_800_000_000_000;
  assert.equal(isValidLocationPoint({ latitude: 0, longitude: 0, capturedAtMillis: now - 300_000 }, now), true);
  assert.equal(isValidLocationPoint({ latitude: 0, longitude: 0, capturedAtMillis: now + 300_000 }, now), true);
  assert.equal(isValidLocationPoint({ latitude: 0, longitude: 0, capturedAtMillis: now - 300_001 }, now), false);
  assert.equal(isValidLocationPoint({ latitude: 0, longitude: 0, capturedAtMillis: now + 300_001 }, now), false);
});

test("accuracy normalization preserves the cap boundary and clamps larger values", () => {
  assert.equal(normalizeAccuracyMeters(10_000), 10_000);
  assert.equal(normalizeAccuracyMeters(10_000.01), 10_000);
});
test("accepts URL-safe token alphabet including dash and underscore", () => {
  assert.equal(isValidShareToken("-".repeat(43)), true);
  assert.equal(isValidShareToken("_".repeat(43)), true);
  assert.equal(isValidShareToken("A".repeat(42) + "="), false);
});
test("accepts exact geographic coordinate bounds and rejects adjacent out-of-range values", () => {
  const now = 1_800_000_000_000;
  assert.equal(isValidLocationPoint({ latitude: -90, longitude: -180, capturedAtMillis: now }, now), true);
  assert.equal(isValidLocationPoint({ latitude: 90, longitude: 180, capturedAtMillis: now }, now), true);
  assert.equal(isValidLocationPoint({ latitude: 90.000001, longitude: 0, capturedAtMillis: now }, now), false);
  assert.equal(isValidLocationPoint({ latitude: 0, longitude: -180.000001, capturedAtMillis: now }, now), false);
});

test("normalizes valid session UUIDs to lowercase and rejects invalid identifiers", () => {
  const upper = "550E8400-E29B-41D4-A716-446655440000";
  const lower = "550e8400-e29b-41d4-a716-446655440000";
  assert.equal(normalizeSessionId(upper), lower);
  assert.equal(normalizeSessionId(lower), lower);
  assert.equal(normalizeSessionId("../locationSessions/session"), null);
  assert.equal(normalizeSessionId(null), null);
});
