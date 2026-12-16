"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const { isValidShareToken, isValidLocationPoint, isLocationStale } = require("./security");

test("share tokens reject whitespace, padding and non-base64url characters", () => {
  assert.equal(isValidShareToken("A".repeat(43)), true);
  assert.equal(isValidShareToken("A".repeat(42) + "="), false);
  assert.equal(isValidShareToken("A".repeat(42) + "/"), false);
  assert.equal(isValidShareToken("A".repeat(42) + " "), false);
});

test("location validation accepts geographic boundary coordinates", () => {
  const now = 1_800_000_000_000;
  assert.equal(isValidLocationPoint({ latitude: -90, longitude: -180, capturedAtMillis: now }, now), true);
  assert.equal(isValidLocationPoint({ latitude: 90, longitude: 180, capturedAtMillis: now }, now), true);
});

test("location validation rejects non-finite values and missing timestamps", () => {
  const now = 1_800_000_000_000;
  assert.equal(isValidLocationPoint({ latitude: Number.NaN, longitude: 0, capturedAtMillis: now }, now), false);
  assert.equal(isValidLocationPoint({ latitude: 0, longitude: Number.POSITIVE_INFINITY, capturedAtMillis: now }, now), false);
  assert.equal(isValidLocationPoint({ latitude: 0, longitude: 0, capturedAtMillis: Number.NaN }, now), false);
});

test("live location becomes stale after the freshness window", () => {
  const now = 1_800_000_000_000;
  assert.equal(isLocationStale(now - 120_000, now), false);
  assert.equal(isLocationStale(now - 120_001, now), true);
});
