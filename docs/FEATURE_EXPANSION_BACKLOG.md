# SheSafe 2.0 — Remaining implementation backlog

This backlog covers the retained SheSafe product scope. A feature is not complete merely because a settings screen or local prototype exists.

## Preservation rules

- Preserve the existing SOS, contacts, SMS callback/retry, foreground triggers, location-in-SOS, manual/SOS live-location sharing, evidence capture, Medical ID, Safety Tools, emergency history, readiness diagnostics, low-battery alert, encrypted local storage, data deletion and accessibility work.
- Emergency behavior changes must preserve permission checks, contact fan-out, primary-contact-only calling, bounded retries, cancellation semantics and event history.
- Any feature requiring hardware, a carrier or a server must show a truthful unavailable/error state when that dependency is absent.
- Do not claim delivery, acknowledgement, continuous tracking or background reliability without evidence.

## Remaining work

| Area | Target capability | Current status | Acceptance criteria |
|---|---|---|---|
| Emergency core | SOS confirmation/countdown, SMS to all contacts, call to primary, event IDs/history and delivery callbacks | Implemented; physical SIM validation pending | No regressions; distinguish carrier submission, delivery receipt and human acknowledgement |
| Guardian acknowledgement | Event-correlated, authenticated guardian response | Not implemented | Correlate each reply to an event and recipient; show sent/delivered/replied/timed-out states; address spoofing and permission limitations |
| SOS escalation | Consent-based escalation after no acknowledgement | Not implemented | Explicit user configuration, bounded timing, duplicate suppression, clear cancellation and truthful failure states |
| Location sharing | Opt-in manual and post-SOS temporary guardian links | Android/backend source integration exists; Firebase deployment and end-to-end tests pending | Foreground-service compliance, explicit start/stop, short-lived access, revocation, expiry, retention and network failure handling |
| Evidence capture | User-initiated photo/audio capture and local review | Capture and encrypted storage implemented; playback and full management incomplete | Clear recording state, explicit permissions, local encrypted storage, review, retention and deletion; no automatic upload |
| Medical ID | Encrypted local medical profile and optional SOS inclusion | Implemented; device/security validation pending | Preserve fields and privacy boundary; any sharing remains explicit and previewable |
| Safety tools | Alarm, flashlight and simulated incoming-call screen | Implemented; device validation pending | Handle missing hardware, interruption and lifecycle cleanup |
| Localization | Fully translated UI, locale-aware formatting and RTL | Partial English/Hindi/Telugu resources | Translate every user-facing string, content description, notification, error and permission explanation; native-speaker review |
| Accessibility | TalkBack, live announcements, large text, contrast and touch targets | Partially implemented | Audit every screen/dialog; verify focus order, touch targets and large font on physical devices |
| Security | Threat model, Keystore failure/recovery, legacy migration, secure evidence retention and dependency review | Partially implemented | Document trust boundaries; test deletion/migration; no plaintext fallback; review Firebase and bearer-token access |
| Release engineering | Reproducible debug/release builds, signing, automated tests and release checklist | Debug CI and instrumentation APK compilation pass | Execute UI tests on stable emulator/device; build signed release candidate; verify artifact hashes; complete privacy and Play policy review |

## Delivery sequence

1. Protect the existing feature baseline with unit tests, lint, debug build and instrumentation APK compilation.
2. Implement guardian acknowledgement with event correlation, consent and clear platform/permission limitations.
3. Complete opt-in live-location deployment, expiry, revocation and guardian-viewer testing.
4. Complete evidence playback, review, retention and deletion.
5. Complete accessibility and localization.
6. Complete threat review, migration/recovery testing, release signing and physical SIM/device qualification.

## Verification and release gates

- CI passing is necessary but not sufficient. The current CI compiles the instrumentation APK; it does not execute UI instrumentation tests on the hosted emulator.
- Use physical Android devices for camera, microphone, sensors, background restrictions, reboot and accessibility checks.
- Use consenting test contacts and test SIMs for SMS/call and acknowledgement workflows.
- Do not promise emergency-service delivery, continuous background operation or guardian acknowledgement until the exact device/carrier/server path has been verified.
