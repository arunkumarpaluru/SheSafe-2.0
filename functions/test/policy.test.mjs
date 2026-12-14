import test from "node:test";
import assert from "node:assert/strict";
import {
  isEventId,
  isFcmToken,
  isInvitationId,
  maySendGuardianAlert,
  normalizeEmail,
  verifiedUid
} from "../lib/policy.js";

test("normalizes valid email and rejects malformed input", () => {
  assert.equal(normalizeEmail(" Guardian@Example.com "), "guardian@example.com");
  assert.equal(normalizeEmail("not-an-email"), null);
  assert.equal(normalizeEmail("person\n@example.com"), null);
  assert.equal(normalizeEmail(null), null);
  assert.equal(normalizeEmail("x".repeat(260) + "@example.com"), null);
});

test("accepts only 48-character lowercase hexadecimal invitation IDs", () => {
  assert.equal(isInvitationId("a".repeat(48)), true);
  assert.equal(isInvitationId("A".repeat(48)), false);
  assert.equal(isInvitationId("a".repeat(47)), false);
  assert.equal(isInvitationId("../" + "a".repeat(46)), false);
});

test("accepts UUID SOS event identifiers only", () => {
  assert.equal(isEventId("550e8400-e29b-41d4-a716-446655440000"), true);
  assert.equal(isEventId("event-1"), false);
  assert.equal(isEventId("550e8400e29b41d4a716446655440000"), false);
});

test("rejects malformed FCM registration tokens", () => {
  assert.equal(isFcmToken("f".repeat(32)), true);
  assert.equal(isFcmToken("short"), false);
  assert.equal(isFcmToken("x".repeat(4097)), false);
  assert.equal(isFcmToken("x".repeat(40) + " token"), false);
  assert.equal(isFcmToken("x".repeat(40) + "\n"), false);
});

test("only the owner of an accepted guardian link can send alerts", () => {
  const link = { ownerUid: "owner", guardianUid: "guardian", status: "accepted" };
  assert.equal(maySendGuardianAlert(link, "owner", "guardian"), true);
  assert.equal(maySendGuardianAlert(link, "guardian", "owner"), false);
  assert.equal(maySendGuardianAlert({ ...link, status: "revoked" }, "owner", "guardian"), false);
  assert.equal(maySendGuardianAlert(link, "attacker", "guardian"), false);
});

test("verified Firebase identity is required", () => {
  assert.equal(verifiedUid(null), null);
  assert.equal(verifiedUid(undefined), null);
  assert.equal(verifiedUid({ uid: "owner", token: { email_verified: false } }), null);
  assert.equal(verifiedUid({ uid: "owner" }), null);
  assert.equal(verifiedUid({ uid: "owner", token: { email_verified: true } }), "owner");
});
