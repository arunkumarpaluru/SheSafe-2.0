"use strict";
(() => {
  let token = location.hash.slice(1);
  history.replaceState(null, "", location.pathname);
  const statusEl = document.getElementById("status");
  const detail = document.getElementById("detail");
  const map = document.getElementById("map");
  const button = document.getElementById("refresh");
  let requestInFlight = false;
  let terminal = false;
  let pollInterval = null;

  async function refresh() {
    if (!token) {
      statusEl.textContent = "This link is incomplete.";
      terminal = true;
      if (pollInterval !== null) window.clearInterval(pollInterval);
      return;
    }
    if (requestInFlight || terminal) return;
    requestInFlight = true;
    button.disabled = true;
    statusEl.textContent = "Checking location…";
    try {
      const response = await fetch("/api/location", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        cache: "no-store",
        body: JSON.stringify({ token })
      });
      const data = await response.json();
      if (!response.ok) {
        if (response.status === 404 || response.status === 410) {
          terminal = true;
          token = "";
          if (pollInterval !== null) window.clearInterval(pollInterval);
          detail.textContent = "This share link is no longer active.";
        }
        throw new Error(data.error || "Link unavailable.");
      }
      if (data.status === "waiting") {
        statusEl.textContent = "Sharing is active. Waiting for the first GPS update.";
        detail.textContent = "Keep this page open or refresh later.";
        map.replaceChildren();
      } else if (data.location && Number.isFinite(data.updatedAt) &&
          Number.isFinite(data.location.latitude) &&
          Number.isFinite(data.location.longitude)) {
        const age = Math.max(0, Math.round((Date.now() - data.updatedAt) / 1000));
        statusEl.textContent = data.status === "stale" ? "Last location is stale" : "Location update received";
        const accuracy = Number.isFinite(data.location.accuracyMeters)
          ? Math.round(data.location.accuracyMeters) + " m" : "unknown";
        detail.textContent = "Last phone fix: " + age + " seconds ago. Accuracy: " + accuracy;
        const coords = data.location.latitude + "," + data.location.longitude;
        const link = document.createElement("a");
        link.href = "https://www.google.com/maps?q=" + encodeURIComponent(coords);
        link.target = "_blank";
        link.rel = "noopener noreferrer";
        link.textContent = "Open location in Maps";
        map.replaceChildren(link);
      } else {
        throw new Error("The location response was incomplete.");
      }
    } catch (error) {
      statusEl.textContent = error instanceof Error ? error.message : "Unable to retrieve location.";
      if (!terminal) detail.textContent = "The link may have expired, been revoked, or the service may be offline.";
    } finally {
      requestInFlight = false;
      button.disabled = false;
      button.hidden = terminal;
    }
  }

  button.addEventListener("click", refresh);
  document.addEventListener("visibilitychange", () => {
    if (!document.hidden && !terminal) refresh();
  });
  pollInterval = window.setInterval(() => {
    if (!document.hidden && !terminal) refresh();
  }, 15000);
  refresh();
})();
