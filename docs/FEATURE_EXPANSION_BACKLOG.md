# SheSafe 2.0 — Full feature expansion backlog

This backlog preserves the complete product scope requested for SheSafe 2.0. Existing functionality must remain available while new capabilities are added. A feature may be marked planned, in progress, implemented, or device-verified; do not label a feature implemented merely because a screen or permission exists.

## Preservation rule

- Do not remove, hide, rename into an unrelated feature, or silently weaken any existing capability.
- Keep the current SOS, contacts, SMS callback/retry, foreground triggers, location-in-SOS, Safe Journey, guardian SMS draft, Medical ID, Safety Tools, guided Safety Companion, emergency history, readiness diagnostics, low-battery alert, encrypted local storage, data deletion and accessibility work.
- Changes to emergency behavior must preserve current permission checks, contact fan-out, primary-contact-only calling, bounded retries, cancellation semantics and event history.
- Any feature requiring hardware, a carrier, an external accessory, or a server must show a truthful unavailable/error state when that dependency is absent.

## Full target scope

| Area | Target capability | Current status | Acceptance criteria |
|---|---|---|---|
| Emergency core | Existing SOS confirmation/countdown, SMS to all contacts, call to primary, event IDs/history and delivery callbacks | Implemented; physical SIM validation pending | No regression in existing flows; accurately distinguish carrier submission, delivery receipt and human acknowledgement |
| SOS reliability | Bounded retry, validated fresh/cached location, duplicate-trigger protection and readiness diagnostics | Implemented; device matrix pending | Retry only explicit failed parts; missing location never blocks alert attempt |
| Hardware triggers | Foreground shake and volume-key triggers | Implemented with foreground/platform limits | Tune false-positive/negative rates on supported physical devices; do not claim lock-screen/global interception |
| Wearable integration | Not included in the current product scope | Removed at product decision: BLE discovery, GATT connection and wearable SOS integration are excluded | No wearable permissions, UI, runtime code or compatibility claims; reconsider only as a separately scoped future project |
| In-app PIN / duress PIN | App-level PIN gate and duress PIN | Removed at user request; app opens directly without an in-app PIN | Keep Android device-lock guidance and encrypted local data; do not reintroduce app PIN without a new explicit request |
| Evidence capture | User-initiated photo/audio capture, playback, review and deletion | App implementation present: explicit photo/audio capture, visible recording indicator, AES-GCM Android Keystore encryption, in-memory audio playback, per-item deletion, five-minute/20 MB audio bounds, unique filenames, abandoned-temp cleanup and no automatic upload; instrumented round-trip tests added, physical camera/microphone lifecycle validation pending | Verify capture/playback/delete on supported devices; ensure no plaintext persistence or background capture; retain jurisdiction/privacy warning. Bulk retention policy and device verification remain open |
| Guardian acknowledgement | Two-way guardian response/acknowledgement workflow tied to an emergency event | App source now supports one-time event-bound guardian bearer links, three response choices, 12-hour expiry, one-time token use and owner-authenticated status polling; manual notes remain unverified. Firebase deployment and device validation pending. Link proves possession, not identity/SIM ownership. | Unique event and saved-recipient correlation; owner-authenticated status polling; 256-bit one-time bearer link, 12-hour expiry and one response; explicit distinction between link possession and personal identity; no claim that delivery equals acknowledgement |
| Safe Journey | Current ETA reminder and reviewed SMS draft, with opt-in future escalation | Current local reminder and user-reviewed SMS draft implemented; route tracking not implemented | Preserve check-in/cancel, stale-work guards, reboot recovery and no automatic message sending unless separately consented and legally/policy permitted |
| Location sharing | User-started/stopped local history and optional guardian live sharing | App implementation includes a visible foreground session, bounded encrypted local point history, retention control, point-in-time SMS snapshot, optional Firebase temporary guardian link, 30-second upload throttle and stop/revoke flow; backend deployment and device validation pending | Deploy and verify Firebase project/functions/hosting; validate expiry/revocation and upload behavior on devices; confirm Android background restrictions and retention/deletion behavior |
| Offline maps | Offline map tiles/route context and cached nearby emergency services | User-maintained offline emergency-resource directory implemented with save/delete, optional dial/map intents and 180-day review warning; saved GPS history has an offline route sketch and GPX export. The app can import licensed raster MBTiles packages with mandatory attribution and render saved route context offline; automatic tile downloads, offline routing, automatic service discovery and verified directory sync remain unimplemented | Add a licensed offline map source and downloadable tiles/routing; keep user-saved entries distinct from verified listings; no invented service listings |
| Medical ID | Existing encrypted local medical profile | Implemented; device/security validation pending | Preserve all fields and privacy boundary; any sharing is explicit and previewable |
| Safety tools | Alarm, flashlight and simulated incoming call | Implemented; device validation pending | Handle missing hardware, interruption and lifecycle cleanup |
| Guided Safety Companion | Preset guided check-in with optional Android TTS | Implemented | Do not describe as generative AI, speech recognition or background wake word |
| Localization | Fully translated UI, locale selection, RTL and locale-aware formatting | In progress: Android per-app language settings declared; app label localized for English, Hindi and Telugu; Compose UI strings and RTL review remain | Translate all user-facing strings, content descriptions, validation/errors and notifications; test RTL and font scaling per locale |
| Accessibility | TalkBack traversal, live announcements, large text, contrast, touch targets and reduced motion | Partially implemented | Audit every screen/dialog; preserve logical focus order and minimum touch targets; test TalkBack and large font on device |
| Security | Threat model, Keystore failure/recovery, legacy migration, secure evidence retention and dependency review | Partially implemented | Document sensitive data and trust boundaries; test deletion/migration; no plaintext fallback; validate backup/export policy |
| Release engineering | Reproducible debug/release builds, signing, automated tests and release checklist | Debug CI/unit tests/lint/APK and instrumentation APK compilation pass; runtime instrumentation and release signing remain | Execute UI tests on stable emulator/device; build signed release candidate; verify artifact hashes; perform privacy and Play policy review |

## Delivery sequence

1. Protect the existing feature baseline: run unit tests, lint, debug build and instrumentation APK compilation before/after each feature group.
2. Keep app-level PIN and duress PIN out of scope unless explicitly requested again.
3. Add guardian acknowledgement with event correlation, consent and clear platform/permission limitations.
4. Add manual evidence capture with visible controls, encrypted local storage, review and retention/deletion.
5. Wearable integration remains out of scope; do not add Bluetooth permissions or pairing UI.
6. Add opt-in location sharing as a foreground-first, user-visible service with strict retention and stop controls.
7. Add offline maps and freshness-aware cached emergency-service data.
8. Complete full UI localization and RTL; expand TalkBack and physical-device accessibility validation.
9. Complete threat review, legacy migration/recovery testing, release signing and physical SIM/accessory test matrix.

## Verification and release gates

- CI passing is necessary but not sufficient. The current CI compiles the instrumentation APK; it does not execute UI instrumentation tests on the hosted emulator.
- Use a physical Android device for camera, microphone, sensors, Bluetooth accessories, background restrictions, reboot and accessibility checks.
- Use consenting test contacts and test SIMs for SMS/call and acknowledgement workflows. Never test SOS against real contacts without their consent.
- Do not promise emergency-service delivery, wearable compatibility, covert capture, background operation or guardian acknowledgement until the exact device/accessory/carrier path has been verified.
