"use strict";

const test = require("node:test");
const fs = require("node:fs");
const path = require("node:path");
const assert = require("node:assert/strict");
const { isValidShareToken, isValidGuardianAcknowledgementResponse, isValidLocationPoint, isNewerLocationPoint, isLocationUploadIntervalAllowed, canCreateLocationShare, isLocationStale } = require("./security");

test("accepts only a 256-bit base64url share token shape", () => {
  assert.equal(isValidShareToken("A".repeat(43)), true);
  assert.equal(isValidShareToken("A".repeat(42)), false);
  assert.equal(isValidShareToken("A".repeat(44)), false);
  assert.equal(isValidShareToken("A".repeat(42) + "!"), false);
  assert.equal(isValidShareToken(null), false);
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

test("accepts only strictly newer location updates", () => {
  assert.equal(isNewerLocationPoint(null, 1_800_000_000_000), true);
  assert.equal(isNewerLocationPoint(1_800_000_000_000, 1_800_000_000_001), true);
  assert.equal(isNewerLocationPoint(1_800_000_000_000, 1_800_000_000_000), false);
  assert.equal(isNewerLocationPoint(1_800_000_000_001, 1_800_000_000_000), false);
  assert.equal(isNewerLocationPoint(null, Number.NaN), false);
  assert.equal(isNewerLocationPoint(Number.NaN, 1_800_000_000_000), false);
});

test("rate limits location writes while allowing the normal 30-second client cadence", () => {
  const now = 1_800_000_000_000;
  assert.equal(isLocationUploadIntervalAllowed(null, now), true);
  assert.equal(isLocationUploadIntervalAllowed(now - 9_999, now), false);
  assert.equal(isLocationUploadIntervalAllowed(now - 10_000, now), true);
  assert.equal(isLocationUploadIntervalAllowed(now + 1, now), false);
});

test("limits share creation to sixty sessions per rolling hour", () => {
  const now = 1_800_000_000_000;
  assert.equal(canCreateLocationShare(null, 0, now), true);
  assert.equal(canCreateLocationShare(now - 3_600_000, 60, now), true);
  assert.equal(canCreateLocationShare(now - 1, 59, now), true);
  assert.equal(canCreateLocationShare(now - 1, 60, now), false);
  assert.equal(canCreateLocationShare(now + 1, 1, now), false);
  assert.equal(canCreateLocationShare(now - 1, -1, now), false);
});

test("accepts only the defined guardian acknowledgement responses", () => {
  assert.equal(isValidGuardianAcknowledgementResponse("RECEIVED"), true);
  assert.equal(isValidGuardianAcknowledgementResponse("CONTACTING"), true);
  assert.equal(isValidGuardianAcknowledgementResponse("NEED_HELP"), true);
  assert.equal(isValidGuardianAcknowledgementResponse("yes"), false);
  assert.equal(isValidGuardianAcknowledgementResponse(null), false);
});


test("requires App Check on every authenticated callable endpoint", () => {
  const source = fs.readFileSync(path.join(__dirname, "index.js"), "utf8");
  const endpoints = [...source.matchAll(/exports\\.(\\w+)\\s*=\\s*onCall\\(\\{\\s*region:\\s*REGION,\\s*enforceAppCheck:\\s*(true|false)/g)];
  assert.equal(endpoints.length, 6);
  assert.ok(endpoints.every((match) => match[2] === "true"));
});
