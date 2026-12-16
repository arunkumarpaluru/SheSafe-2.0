"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");

const source = fs.readFileSync(path.join(__dirname, "../hosting/share.js"), "utf8");

function runSharePage({ hash = "#" + "A".repeat(43), response } = {}) {
  const elements = {
    status: { textContent: "" },
    detail: { textContent: "" },
    map: { children: [], replaceChildren(...children) { this.children = children; } },
    refresh: {
      disabled: false,
      hidden: true,
      listeners: {},
      addEventListener(name, callback) { this.listeners[name] = callback; }
    }
  };
  const calls = { fetch: [], replaced: null, intervals: [], clearedIntervals: [] };
  const document = {
    hidden: false,
    getElementById(id) { return elements[id]; },
    createElement(tag) { return { tagName: tag.toUpperCase() }; },
    addEventListener() {}
  };
  const context = {
    document,
    location: { hash, pathname: "/share.html" },
    history: { replaceState(_state, _title, url) { calls.replaced = url; } },
    window: {
      setInterval(callback, interval) { calls.intervals.push({ callback, interval }); return 1; },
      clearInterval(id) { calls.clearedIntervals.push(id); }
    },
    fetch: async (...args) => {
      calls.fetch.push(args);
      return response;
    }
  };
  vm.runInNewContext(source, context);
  return new Promise(resolve => setImmediate(() => resolve({ elements, calls })));
}

test("removes the bearer token from browser history before fetching", async () => {
  const { calls } = await runSharePage({
    response: { ok: true, status: 200, json: async () => ({ status: "waiting" }) }
  });
  assert.equal(calls.replaced, "/share.html");
  assert.equal(calls.fetch.length, 1);
  assert.equal(calls.fetch[0][0], "/api/location");
  assert.equal(calls.fetch[0][1].method, "POST");
  assert.equal(JSON.parse(calls.fetch[0][1].body).token, "A".repeat(43));
});

test("expired links stop polling and hide the refresh control", async () => {
  const { elements, calls } = await runSharePage({
    response: { ok: false, status: 410, json: async () => ({ error: "This share link is no longer active." }) }
  });
  assert.equal(elements.detail.textContent, "This share link is no longer active.");
  assert.equal(elements.refresh.hidden, true);
  assert.equal(elements.refresh.disabled, false);
  assert.equal(calls.intervals.length, 1);
  assert.deepEqual(calls.clearedIntervals, [1]);
  calls.intervals[0].callback();
  await new Promise(resolve => setImmediate(resolve));
  assert.equal(calls.fetch.length, 1);
});

test("valid location response creates a safe external map link", async () => {
  const { elements } = await runSharePage({
    response: {
      ok: true,
      status: 200,
      json: async () => ({
        status: "active",
        updatedAt: Date.now(),
        location: { latitude: 16.5, longitude: 80.6, accuracyMeters: 12 }
      })
    }
  });
  assert.equal(elements.status.textContent, "Location update received");
  assert.equal(elements.map.children.length, 1);
  const link = elements.map.children[0];
  assert.equal(link.tagName, "A");
  assert.equal(link.target, "_blank");
  assert.equal(link.rel, "noopener noreferrer");
  assert.match(link.href, /^https:\/\/www\.google\.com\/maps\?q=/);
  assert.equal(elements.refresh.hidden, false);
});


test("transient server errors keep refresh available for retry", async () => {
  const { elements, calls } = await runSharePage({
    response: { ok: false, status: 500, json: async () => ({ error: "Temporary service error." }) }
  });
  assert.equal(elements.refresh.hidden, false);
  assert.equal(elements.status.textContent, "Temporary service error.");
  calls.intervals[0].callback();
  await new Promise(resolve => setImmediate(resolve));
  assert.equal(calls.fetch.length, 2);
});

test("incomplete links never call the location endpoint", async () => {
  const { elements, calls } = await runSharePage({
    hash: "",
    response: { ok: true, status: 200, json: async () => ({ status: "waiting" }) }
  });
  assert.equal(elements.status.textContent, "This link is incomplete.");
  assert.equal(elements.refresh.hidden, true);
  assert.equal(calls.fetch.length, 0);
  assert.deepEqual(calls.clearedIntervals, [1]);
});
