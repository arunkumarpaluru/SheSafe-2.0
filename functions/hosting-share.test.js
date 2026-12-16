"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");

const source = fs.readFileSync(path.join(__dirname, "../hosting/share.js"), "utf8");

function createElement() {
  return {
    textContent: "",
    hidden: false,
    disabled: false,
    children: [],
    listeners: {},
    addEventListener(name, callback) { this.listeners[name] = callback; },
    replaceChildren(...children) { this.children = children; }
  };
}

async function loadSharePage({ hash = "#" + "A".repeat(43), response } = {}) {
  const elements = {
    status: createElement(),
    detail: createElement(),
    map: createElement(),
    refresh: createElement()
  };
  const document = {
    hidden: false,
    getElementById(id) { return elements[id]; },
    addEventListener() {}
  };
  const calls = [];
  const context = {
    location: { hash, pathname: "/share.html" },
    history: { replaceState() {} },
    document,
    window: { setInterval() {} },
    fetch: async (...args) => {
      calls.push(args);
      return response;
    }
  };
  vm.runInNewContext(source, context, { filename: "share.js" });
  await new Promise((resolve) => setImmediate(resolve));
  return { elements, calls };
}

function jsonResponse(status, body) {
  return { status, ok: status >= 200 && status < 300, json: async () => body };
}

test("invalid or missing share token hides and disables refresh", async () => {
  const { elements, calls } = await loadSharePage({ hash: "" });
  assert.equal(calls.length, 0);
  assert.equal(elements.status.textContent, "This link is incomplete or invalid.");
  assert.equal(elements.refresh.hidden, true);
  assert.equal(elements.refresh.disabled, true);
});

test("expired or revoked share link hides and disables refresh", async () => {
  const { elements, calls } = await loadSharePage({
    response: jsonResponse(410, { error: "Sharing has stopped or expired." })
  });
  assert.equal(calls.length, 1);
  assert.equal(elements.detail.textContent, "This share link is no longer active.");
  assert.equal(elements.refresh.hidden, true);
  assert.equal(elements.refresh.disabled, true);
});

test("temporary service failure leaves refresh available for retry", async () => {
  const { elements } = await loadSharePage({
    response: jsonResponse(503, { error: "Service temporarily unavailable." })
  });
  assert.equal(elements.refresh.hidden, false);
  assert.equal(elements.refresh.disabled, false);
});

test("active share waiting for first GPS fix keeps refresh available", async () => {
  const { elements } = await loadSharePage({
    response: jsonResponse(200, { status: "waiting", updatedAt: null, location: null })
  });
  assert.match(elements.status.textContent, /Waiting for the first GPS update/);
  assert.equal(elements.refresh.hidden, false);
  assert.equal(elements.refresh.disabled, false);
});
