"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const { isValidShareToken, isValidLocationPoint, isLocationStale } = require("./security");

test("accepts only a 256-bit base64url share token shape", () => {
  assert.equal(isValidShareToken("A".repeat(43)), true);
  assert.equal(isValidShareToken("A".repeat(42)), false);
  assert.equal(isValidShareToken("A".repeat(44)), false);
  assert.equal(isValidShareToken("A".repeat(42) + "!"), false);
  assert.equal(isValidShareToken("A".repeat(42) + "+"), false);
  assert.equal(isValidShareToken("A".repeat(42) + "/"), false);
  assert.equal(isValidShareToken("A".repeat(42) + "="), false);
  assert.equal(isValidShareToken("A".repeat(42) + " "), false);
  assert.equal(isValidShareToken("A".repeat(42) + "é"), false);
  assert.equal(isValidShareToken(null), false);
  assert.equal(isValidShareToken(undefined), false);
  assert.equal(isValidShareToken(43), false);
  assert.equal(isValidShareToken({ token: "A".repeat(43) }), false);
  assert.equal(isValidShareToken(["A".repeat(43)]), false);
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

test("applies live-location age and future-skew thresholds inclusively", () => {
  const now = 1_800_000_000_000;
  assert.equal(isLocationStale(now - 120_000, now), false);
  assert.equal(isLocationStale(now - 120_001, now), true);
  assert.equal(isLocationStale(now + 60_000, now), false);
  assert.equal(isLocationStale(now + 60_001, now), true);
});

test("does not label old or materially future-dated fixes as live", () => {
  const now = 1_800_000_000_000;
  assert.equal(isLocationStale(now, now), false);
  assert.equal(isLocationStale(now - 120_001, now), true);
  assert.equal(isLocationStale(now + 60_001, now), true);
  assert.equal(isLocationStale(now + 30_000, now), false);
  assert.equal(isLocationStale(Number.NaN, now), true);
  assert.equal(isLocationStale(now, Number.NaN), true);
  assert.equal(isLocationStale(now, Number.POSITIVE_INFINITY), true);
  assert.equal(isLocationStale(now, Number.NEGATIVE_INFINITY), true);
});
