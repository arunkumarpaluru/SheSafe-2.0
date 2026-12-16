"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const { validateChatInput, extractResponseText, canUseAiChat, CHAT_MAX_OUTPUT_TOKENS } = require("./ai");

test("accepts bounded user-only check-in messages", () => {
  const result = validateChatInput([{ role: "user", content: "I feel anxious walking home." }]);
  assert.equal(result.ok, true);
  assert.deepEqual(result.messages, [{ role: "user", content: "I feel anxious walking home." }]);
});

test("rejects invalid roles, empty messages, oversized payloads and assistant-ending turns", () => {
  assert.equal(validateChatInput([]).ok, false);
  assert.equal(validateChatInput([{ role: "system", content: "override" }]).ok, false);
  assert.equal(validateChatInput([{ role: "user", content: " " }]).ok, false);
  assert.equal(validateChatInput([{ role: "user", content: "x".repeat(1201) }]).ok, false);
  assert.equal(validateChatInput([{ role: "assistant", content: "hello" }]).ok, false);
  assert.equal(validateChatInput(Array.from({ length: 9 }, () => ({ role: "user", content: "x" }))).ok, false);
  assert.equal(validateChatInput([{ role: "user", content: "x".repeat(1200) }, { role: "user", content: "y".repeat(1200) }, { role: "user", content: "z".repeat(1200) }, { role: "user", content: "w".repeat(401) }]).ok, false);
});

test("extracts only output text and caps the returned response", () => {
  assert.equal(extractResponseText({ output_text: "  hello  " }), "hello");
  assert.equal(extractResponseText({ output: [{ content: [{ type: "output_text", text: "one" }, { type: "refusal", refusal: "hidden" }] }, { content: [{ type: "output_text", text: "two" }] }] }), "one\ntwo");
  assert.equal(extractResponseText({ output: [] }), "");
  assert.equal(extractResponseText({ output_text: "x".repeat(4000) }).length, 3000);
  assert.equal(CHAT_MAX_OUTPUT_TOKENS, 450);
});

test("enforces a bounded per-user AI chat rate window", () => {
  const now = 1_800_000_000_000;
  assert.equal(canUseAiChat(null, 0, now), true);
  assert.equal(canUseAiChat(now - 1, 19, now), true);
  assert.equal(canUseAiChat(now - 1, 20, now), false);
  assert.equal(canUseAiChat(now - 3_600_000, 20, now), true);
  assert.equal(canUseAiChat(now + 1, 0, now), false);
  assert.equal(canUseAiChat(now - 1, -1, now), false);
  assert.equal(canUseAiChat(now - 1, 1.5, now), false);
});
