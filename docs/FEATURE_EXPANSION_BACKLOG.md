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
| Wearable integration | Optional BLE wearable discovery, pairing, connection status, battery/device status where supported, configurable SOS button/gesture event | In progress: optional BLE scan and user-selected GATT connection UI; accessory protocol and SOS trigger not implemented | Document supported accessory models/protocols; explicit pairing consent; runtime permission handling; reconnect/backoff; no background guarantee beyond Android limits; simulated-device tests and real accessory tests |
| Emergency PIN | User-configurable secure app access PIN and recovery/reset flow | Implemented: PIN gate, verifier storage and attempt lockout; recovery flow/device validation pending | Store verifier, not plaintext PIN; rate-limit attempts; Keystore-backed protection; accessible recovery; never lock a user out of the emergency SOS path |
| Duress PIN | Separate user-configured duress PIN that can initiate a discreet, consent-configured safety action | In progress: duress verifier invokes existing SOS workflow; discreet behavior and recovery/device validation pending | Separate verifier; constant-time comparison; clear setup/testing; no visible false claim that a silent alert was sent; explicit consent and Android/carrier availability checks; protect against accidental activation and expose a safe test mode |
| Evidence capture | User-initiated photo/audio evidence capture with clear recording indicator and local review | In progress: explicit photo capture and foreground audio capture, encrypted local storage and delete; audio playback not implemented | Explicit camera/microphone permission and capture action; recording indicator; audio stops when app leaves foreground; private encrypted storage; delete controls; no automatic upload; playback and retention controls remain pending; clear jurisdiction/privacy warning |
| Guardian acknowledgement | Two-way guardian response/acknowledgement workflow tied to an emergency event | In progress: manual event/recipient-correlated reply records; automatic incoming SMS handling and authentication not implemented | Unique event and recipient correlation; explicit incoming-SMS permission/consent where applicable; clear states (sent, delivered, replied, timed out); spoofing limitations; no claim that delivery equals acknowledgement |
| Safe Journey | Current ETA reminder and reviewed SMS draft, with opt-in future escalation | Current local reminder and user-reviewed SMS draft implemented; route tracking not implemented | Preserve check-in/cancel, stale-work guards, reboot recovery and no automatic message sending unless separately consented and legally/policy permitted |
| Location sharing | User-started/stopped continuous or periodic location sharing with retention controls | In progress: foreground local session, retention/deletion controls and reviewed one-time SMS location snapshot; continuous guardian sharing not implemented | Foreground-service and background-location compliance; persistent indicator/notification; explicit start/stop; bounded sampling; encrypted local state; deletion; battery and provider failure handling |
| Offline maps | Offline map tiles/route context and cached nearby emergency services | In progress: user-maintained offline emergency resource directory; map tiles, offline routing and verified directory sync not implemented | Download/refresh and storage controls; age/freshness labels; no invented service listings; graceful offline state |
| Medical ID | Existing encrypted local medical profile | Implemented; device/security validation pending | Preserve all fields and privacy boundary; any sharing is explicit and previewable |
| Safety tools | Alarm, flashlight and simulated incoming call | Implemented; device validation pending | Handle missing hardware, interruption and lifecycle cleanup |
| Guided Safety Companion | Preset guided check-in with optional Android TTS | Implemented | Do not describe as generative AI, speech recognition or background wake word |
| Localization | Fully translated UI, locale selection, RTL and locale-aware formatting | In progress: Android per-app language settings declared; app label localized for English, Hindi and Telugu; Compose UI strings and RTL review remain | Translate all user-facing strings, content descriptions, validation/errors and notifications; test RTL and font scaling per locale |
| Accessibility | TalkBack traversal, live announcements, large text, contrast, touch targets and reduced motion | Partially implemented | Audit every screen/dialog; preserve logical focus order and minimum touch targets; test TalkBack and large font on device |
| Security | Threat model, Keystore failure/recovery, legacy migration, secure evidence retention and dependency review | Partially implemented | Document sensitive data and trust boundaries; test deletion/migration; no plaintext fallback; validate backup/export policy |
| Release engineering | Reproducible debug/release builds, signing, automated tests and release checklist | Debug CI/unit tests/lint/APK and instrumentation APK compilation pass; runtime instrumentation and release signing remain | Execute UI tests on stable emulator/device; build signed release candidate; verify artifact hashes; perform privacy and Play policy review |

## Delivery sequence

1. Protect the existing feature baseline: run unit tests, lint, debug build and instrumentation APK compilation before/after each feature group.
2. Add emergency PIN and duress PIN with testable policy classes, secure verifier storage, recovery and explicit SOS-path integration.
3. Add guardian acknowledgement with event correlation, consent and clear platform/permission limitations.
4. Add manual evidence capture with visible controls, encrypted local storage, review and retention/deletion.
5. Add wearable BLE discovery and pairing, then implement only documented accessory protocols and test against real hardware.
6. Add opt-in location sharing as a foreground-first, user-visible service with strict retention and stop controls.
7. Add offline maps and freshness-aware cached emergency-service data.
8. Complete full UI localization and RTL; expand TalkBack and physical-device accessibility validation.
9. Complete threat review, legacy migration/recovery testing, release signing and physical SIM/accessory test matrix.

## Verification and release gates

- CI passing is necessary but not sufficient. The current CI compiles the instrumentation APK; it does not execute UI instrumentation tests on the hosted emulator.
- Use a physical Android device for camera, microphone, sensors, Bluetooth accessories, background restrictions, reboot and accessibility checks.
- Use consenting test contacts and test SIMs for SMS/call and acknowledgement workflows. Never test SOS against real contacts without their consent.
- Do not promise emergency-service delivery, wearable compatibility, covert capture, background operation or guardian acknowledgement until the exact device/accessory/carrier path has been verified.
