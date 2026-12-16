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

async function loadSharePage(response) {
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
    addEventListener() {}
  };
  const context = {
    location: { hash: "#valid-token", pathname: "/share.html" },
    history: { replaceState() {} },
    document,
    window: { setInterval() {} },
    fetch: async () => response
  };

  vm.runInNewContext(sharePageSource, context, { filename: "hosting/share.js" });
  await new Promise((resolve) => setImmediate(resolve));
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
