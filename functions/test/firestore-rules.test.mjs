import test from "node:test";
import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds
} from "@firebase/rules-unit-testing";
import { doc, getDoc, setDoc } from "firebase/firestore";

const projectId = "shesafe-security-rules-test";
const rules = await readFile(new URL("../../firestore.rules", import.meta.url), "utf8");
const env = await initializeTestEnvironment({ projectId, firestore: { rules } });

test("user can access only their own user namespace", async () => {
  const owner = env.authenticatedContext("owner").firestore();
  const other = env.authenticatedContext("other").firestore();
  await assertSucceeds(setDoc(doc(owner, "users/owner"), { displayName: "Owner" }));
  await assertSucceeds(getDoc(doc(owner, "users/owner")));
  await assertFails(setDoc(doc(owner, "users/owner/devices/device-1"), { token: "secret-token" }));
  await assertFails(getDoc(doc(owner, "users/owner/devices/device-1")));
  await assertFails(setDoc(doc(owner, "users/owner/private/private-1"), { data: "not allowed" }));
  await assertFails(getDoc(doc(owner, "users/other")));
  await assertFails(setDoc(doc(owner, "users/other"), { displayName: "Injected" }));
  await assertFails(getDoc(doc(other, "users/owner")));
});

test("guardian link reads are limited to the two participants and client writes are denied", async () => {
  await env.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), "guardianLinks/link-1"), {
      ownerUid: "owner", guardianUid: "guardian", status: "accepted"
    });
  });
  const owner = env.authenticatedContext("owner").firestore();
  const guardian = env.authenticatedContext("guardian").firestore();
  const outsider = env.authenticatedContext("outsider").firestore();
  await assertSucceeds(getDoc(doc(owner, "guardianLinks/link-1")));
  await assertSucceeds(getDoc(doc(guardian, "guardianLinks/link-1")));
  await assertFails(getDoc(doc(outsider, "guardianLinks/link-1")));
  await assertFails(setDoc(doc(owner, "guardianLinks/link-2"), {
    ownerUid: "owner", guardianUid: "outsider", status: "accepted"
  }));
});

test("invitation and alert delivery records are server-only", async () => {
  const owner = env.authenticatedContext("owner").firestore();
  await assertFails(getDoc(doc(owner, "guardianInvitations/invite-1")));
  await assertFails(setDoc(doc(owner, "guardianInvitations/invite-2"), { status: "accepted" }));
  await assertFails(getDoc(doc(owner, "guardianAlertDeliveries/delivery-1")));
  await assertFails(setDoc(doc(owner, "guardianAlertDeliveries/delivery-2"), { status: "sent" }));
  await assertFails(getDoc(doc(owner, "guardianInvitationRateLimits/owner")));
  await assertFails(setDoc(doc(owner, "guardianInvitationRateLimits/owner"), { count: 1 }));
  await assertFails(getDoc(doc(owner, "guardianAlertRateLimits/owner")));
  await assertFails(setDoc(doc(owner, "guardianAlertRateLimits/owner"), { count: 1 }));
});

test("unauthenticated clients cannot access protected collections", async () => {
  const guest = env.unauthenticatedContext().firestore();
  await assertFails(getDoc(doc(guest, "users/owner")));
  await assertFails(getDoc(doc(guest, "guardianLinks/link-1")));
});

test.after(async () => {
  await env.cleanup();
});
