"use strict";
(() => {
  const token = location.hash.slice(1);
  history.replaceState(null, "", location.pathname);
  const status = document.getElementById("status");
  const detail = document.getElementById("detail");
  const choices = document.getElementById("choices");
  let busy = false;
  if (!token || !/^[A-Za-z0-9_-]{43}$/.test(token)) {
    status.textContent = "This acknowledgement link is incomplete or invalid.";
    return;
  }
  status.textContent = "This link is ready.";
  choices.hidden = false;
  choices.addEventListener("click", async (event) => {
    const button = event.target.closest("button[data-response]");
    if (!button || busy) return;
    busy = true;
    [...choices.querySelectorAll("button")].forEach(item => item.disabled = true);
    status.textContent = "Submitting your response…";
    try {
      const response = await fetch("/api/guardian-acknowledgement", {
        method: "POST", headers: {"Content-Type":"application/json"}, cache: "no-store",
        body: JSON.stringify({token, response: button.dataset.response})
      });
      const data = await response.json();
      if (!response.ok) throw new Error(data.error || "Unable to submit response.");
      status.textContent = "Your acknowledgement has been recorded.";
      detail.textContent = "Thank you. You can close this page. The link cannot be used again.";
      choices.hidden = true;
    } catch (error) {
      status.textContent = error instanceof Error ? error.message : "Unable to submit response.";
      busy = false;
      [...choices.querySelectorAll("button")].forEach(item => item.disabled = false);
    }
  });
})();
