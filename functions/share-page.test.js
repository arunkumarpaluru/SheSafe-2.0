"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");

const sharePageSource = fs.readFileSync(
  path.join(__dirname, "..", "hosting", "share.js"),
  "utf8"
);

async function loadSharePage(response, hash = "#valid-token") {
  let fetchCalls = 0;
  const elements = {
    status: { textContent: "" },
    detail: { textContent: "" },
    map: { children: [], replaceChildren(...children) { this.children = children; } },
    refresh: {
      hidden: true,
      disabled: false,
      addEventListener(event, handler) {
        if (event === "click") this.onClick = handler;
      }
    }
  };
  const document = {
    hidden: false,
    getElementById(id) { return elements[id]; },
    createElement(tagName) { return { tagName }; },
    addEventListener() {}
  };
  const context = {
    location: { hash, pathname: "/share.html" },
    history: { replaceState() {} },
    document,
    window: { setInterval() {} },
    fetch: async () => { fetchCalls += 1; return response; }
  };

  vm.runInNewContext(sharePageSource, context, { filename: "hosting/share.js" });
  await new Promise((resolve) => setImmediate(resolve));
  elements.fetchCalls = fetchCalls;
  return elements;
}

test("hides the refresh control after an expired or revoked link response", async () => {
  const elements = await loadSharePage({
    ok: false,
    status: 410,
    json: async () => ({ error: "Sharing has stopped or expired." })
  });

  assert.equal(elements.refresh.hidden, true);
  assert.equal(elements.refresh.disabled, true);
  assert.equal(elements.status.textContent, "Sharing has stopped or expired.");
});

test("keeps refresh available after a recoverable server error", async () => {
  const elements = await loadSharePage({
    ok: false,
    status: 503,
    json: async () => ({ error: "Service temporarily unavailable." })
  });

  assert.equal(elements.refresh.hidden, false);
  assert.equal(elements.refresh.disabled, false);
  assert.equal(elements.status.textContent, "Service temporarily unavailable.");
});

test("shows an incomplete-link message without making a request", async () => {
  const elements = await loadSharePage(null, "");

  assert.equal(elements.status.textContent, "This link is incomplete.");
  assert.equal(elements.refresh.hidden, true);
  assert.equal(elements.fetchCalls, 0);
});

test("makes the refresh control available while waiting for the first fix", async () => {
  const elements = await loadSharePage({
    ok: true,
    status: 200,
    json: async () => ({ status: "waiting" })
  });

  assert.equal(elements.refresh.hidden, false);
  assert.equal(elements.refresh.disabled, false);
  assert.equal(elements.status.textContent, "Sharing is active. Waiting for the first GPS update.");
});

test("renders a live location as a safe external Maps link", async () => {
  const elements = await loadSharePage({
    ok: true,
    status: 200,
    json: async () => ({
      status: "live",
      updatedAt: Date.now(),
      location: { latitude: 12.34, longitude: 56.78, accuracyMeters: 12 }
    })
  });

  assert.equal(elements.status.textContent, "Location update received");
  assert.match(elements.detail.textContent, /Accuracy: 12 m/);
  assert.equal(elements.map.children.length, 1);
  assert.equal(elements.map.children[0].tagName, "a");
  assert.equal(elements.map.children[0].href, "https://www.google.com/maps?q=12.34%2C56.78");
  assert.equal(elements.map.children[0].target, "_blank");
  assert.equal(elements.map.children[0].rel, "noopener noreferrer");
});
