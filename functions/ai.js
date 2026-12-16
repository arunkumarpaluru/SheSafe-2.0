"use strict";

const CHAT_MAX_MESSAGES = 8;
const CHAT_MAX_MESSAGE_CHARS = 1200;
const CHAT_MAX_TOTAL_CHARS = 4000;
const CHAT_MAX_OUTPUT_TOKENS = 450;

function validateChatInput(messages) {
  if (!Array.isArray(messages) || messages.length < 1 || messages.length > CHAT_MAX_MESSAGES) {
    return { ok: false, error: "Send between 1 and 8 messages." };
  }
  let total = 0;
  const normalized = [];
  for (const message of messages) {
    if (!message || !["user", "assistant"].includes(message.role) ||
        typeof message.content !== "string") {
      return { ok: false, error: "Each message must have a user or assistant role and text." };
    }
    const content = message.content.trim();
    if (!content || content.length > CHAT_MAX_MESSAGE_CHARS) {
      return { ok: false, error: "Each message must contain 1 to 1200 characters." };
    }
    total += content.length;
    normalized.push({ role: message.role, content });
  }
  if (total > CHAT_MAX_TOTAL_CHARS) {
    return { ok: false, error: "The conversation is too long. Start a new check-in." };
  }
  if (normalized[normalized.length - 1].role !== "user") {
    return { ok: false, error: "The latest message must be from you." };
  }
  return { ok: true, messages: normalized };
}

function canUseAiChat(windowStartedAtMillis, count, now = Date.now()) {
  if (windowStartedAtMillis == null) return true;
  if (!Number.isFinite(windowStartedAtMillis) || !Number.isFinite(count) || !Number.isInteger(count) || count < 0 || !Number.isFinite(now) || now < windowStartedAtMillis) return false;
  if (now - windowStartedAtMillis >= 60 * 60 * 1000) return true;
  return count < 20;
}

function extractResponseText(payload) {
  if (typeof payload?.output_text === "string") return payload.output_text.trim().slice(0, 3000);
  const chunks = [];
  for (const item of payload?.output || []) {
    for (const content of item?.content || []) {
      if (content?.type === "output_text" && typeof content.text === "string") chunks.push(content.text);
    }
  }
  return chunks.join("\n").trim().slice(0, 3000);
}

module.exports = { validateChatInput, extractResponseText, canUseAiChat, CHAT_MAX_OUTPUT_TOKENS };
