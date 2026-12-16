"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const { isValidShareToken, sessionDurationMinutes, isValidLocationPoint, isLocationStale } = require("./security");

test("accepts only a 256-bit base64url share token shape", () => {
  assert.equal(isValidShareToken("A".repeat(43)), true);
  assert.equal(isValidShareToken("A".repeat(42)), false);
  assert.equal(isValidShareToken("A".repeat(44)), false);
  assert.equal(isValidShareToken("A".repeat(42) + "!"), false);
  assert.equal(isValidShareToken(null), false);
});

test("uses the documented default expiry only when the field is omitted", () => {
  assert.equal(sessionDurationMinutes(undefined), 60);
});

test("accepts only integer expiry values within the five-minute to 24-hour range", () => {
  assert.equal(sessionDurationMinutes(5), 5);
  assert.equal(sessionDurationMinutes(60), 60);
  assert.equal(sessionDurationMinutes(1440), 1440);
  for (const value of [null, 0, 4, 1441, -1, 5.5, "60", "", true, false, NaN, Infinity]) {
    assert.equal(sessionDurationMinutes(value), null, `expected ${String(value)} to be rejected`);
  }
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
});

test("does not label old or materially future-dated fixes as live", () => {
  const now = 1_800_000_000_000;
  assert.equal(isLocationStale(now, now), false);
  assert.equal(isLocationStale(now - 120_001, now), true);
  assert.equal(isLocationStale(now + 60_001, now), true);
  assert.equal(isLocationStale(now + 30_000, now), false);
  assert.equal(isLocationStale(Number.NaN, now), true);
});
