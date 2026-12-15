# Remaining feature workstreams — implementation contracts

This plan tracks the eight incomplete workstreams. A workstream is not complete because a screen, permission, placeholder, or generic API exists. Each item requires the acceptance evidence below.

## 1. Wearable SOS integration
- Wear OS Data Layer requests use a versioned message shape with UUID event IDs, freshness checks and persisted replay rejection; phone-side confirmation is required before SOS starts.
- This does not authenticate the sender cryptographically. The phone confirmation is a safety boundary, not proof of watch identity.
- The BLE profile is SheSafe-specific; only accessories whose firmware implements its service and characteristic can interoperate. Generic BLE discovery is not generic SOS support.
- Apple Watch requires a separate iOS companion app; proprietary watches require their vendor SDK/API or firmware support.
- Handle pairing, unpairing, lost connection, low battery, firmware/version mismatch, and duplicate events.
- Keep phone-side SOS permissions, cooldown, and delivery-status truthfulness in force.
- Acceptance: protocol tests, spoof/replay tests, reconnect tests, and physical tests on every supported accessory model.
- Blocker: no physical watch or accessory has been supplied, so interoperability and reliability are not verified.

## 2. Authenticated guardian acknowledgement
- Define the acknowledgement channel and threat model before accepting incoming messages as trusted.
- Bind acknowledgements to an SOS event ID, intended guardian, expiry, and one-time nonce; reject stale, duplicated, malformed, or unauthenticated replies.
- Preserve a clear distinction between carrier delivery, guardian reply, and verified acknowledgement.
- Do not auto-cancel escalation solely on an unverified SMS reply.
- Acceptance: cryptographic/protocol tests, replay and impersonation tests, expiry tests, and controlled two-device tests.
- Blocker: no trusted guardian identity/key enrollment or acknowledgement transport has been specified.

## 3. Duress mode
- Define a discreet but non-deceptive user experience and an explicit recovery path.
- Keep the duress PIN distinct from the normal PIN; never expose its value in logs, analytics, notifications, or UI status.
- Make SOS dispatch behavior explicit, permission-aware, rate-limited, and auditable without revealing the duress state to an observer.
- Ensure failed dispatch, app restart, lockout, and accidental activation have safe recovery behavior.
- Acceptance: state-machine tests, privacy review, TalkBack review, and supervised physical-device tests.
- Current baseline: a configured duress PIN invokes the existing SOS flow; discreet interaction and recovery validation remain incomplete. Android instrumentation coverage now verifies regular-PIN unlock, duress callback routing, lockout behavior, and the locked-screen emergency action. This is not a silent/stealth alert guarantee.

## 4. Evidence Vault playback and retention
- Keep decrypted audio in memory only and zero the source buffer on close.
- Offer bounded retention choices, delete oldest items first, and report partial deletion failures honestly.
- Never delete evidence silently when a retention change fails.
- Acceptance: retention-policy unit tests, encrypted-file instrumentation tests, interruption tests, and playback lifecycle tests.
- Current branch work: configurable 10/25/50/100-item retention, oldest-first deletion, encrypted-file instrumentation coverage, decrypted-photo buffer clearing, and screen-reader selection state added. Opening the evidence screen no longer silently applies/deletes to the saved retention limit. Device-level playback/interruption verification remains.

## 5. Offline maps and emergency-service directory
- Select an offline map/data provider with explicit licensing, attribution, update cadence, and storage limits.
- Make freshness and geographic coverage visible; never imply stale cached data is current.
- Keep emergency-service listings independently verified and provide a clear unavailable/stale state.
- Do not introduce automatic location upload or continuous tracking.
- Acceptance: offline cold-start tests, stale-data tests, region coverage tests, attribution review, and privacy review.
- Blocker: no licensed offline map dataset or authoritative directory feed has been selected.

## 6. Full UI localization and RTL
- Move user-facing Compose text into Android string resources; avoid hard-coded user-visible strings in screens.
- Add complete translations only after native-language review; configure only locales with complete, reviewed resources.
- Verify pluralization, date/number formatting, TalkBack pronunciation, and RTL layout.
- Acceptance: resource coverage check, pseudolocalization, RTL screenshots, and native-speaker review.
- Current branch work: removed Hindi and Telugu from the advertised locale list because complete UI translations are not present; English remains the only advertised locale.

## 7. Accessibility audit
- Provide contextual labels and state descriptions for repeated actions and controls.
- Verify focus order, touch target size, text scaling, contrast, dialog announcements, and dynamic status announcements.
- Do not rely on color, iconography, or position alone to communicate state.
- Acceptance: Compose accessibility tests plus TalkBack walkthroughs at default and enlarged font/display sizes.
- Current branch work: added descriptive labels for evidence capture/playback/delete actions, retention selection state, SOS, trusted-contact controls, permission controls and navigation. Latest changes add per-device labels to wearable Connect actions, per-resource labels to offline directory Call/Map/Delete actions, and polite live-region announcements for BLE and guardian-response status. Full focus-order, touch-target, text-scaling, contrast and TalkBack audit remains.

## 8. Automated UI and physical-device validation
- Keep deterministic policy/unit tests in CI and execute Compose instrumentation tests on a stable Android emulator.
- Record device model, Android/API version, app commit, SIM/carrier, test date, and outcome for physical tests.
- Cover SMS/call permissions, multipart SMS callbacks, location-provider changes, foreground-service lifecycle, reboot, force-stop, battery restrictions, evidence lifecycle, BLE accessories, and offline data.
- Acceptance: reproducible CI reports and completed physical-device QA checklist; APK compilation alone is not a passed UI test.


### Additional security/privacy hardening added on the current branch
- Emergency PIN lockout arithmetic now saturates safely at integer/time boundaries, with unit coverage.
- Explicit privacy reset now removes regular and duress PIN salts/hashes plus persisted lockout counters; an instrumentation test covers PIN credentials, evidence, location state and legacy Medical ID/Safe Journey stores.
- PIN recovery and identity re-enrollment remain separate product requirements; this change only ensures credentials are included in explicit local-data deletion.

## Delivery rule
Implement independent work in parallel, but serialize edits to shared files and integrate behind one reviewed feature branch. Do not claim a blocked workstream is implemented. Do not merge or publish a release until its acceptance evidence and the repository release gates are satisfied.
