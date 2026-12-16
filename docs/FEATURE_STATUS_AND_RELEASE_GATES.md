# SheSafe 2.0 — Capability and verification matrix

This document distinguishes implemented source behavior, platform limitations and outstanding validation. A source implementation is not automatically device-validated or release-ready.

## Implemented in the current source tree

| Capability | Current behavior | Boundary / validation |
|---|---|---|
| Emergency SOS | Confirmation dialog; configurable 0–30 second manual cancellation countdown; carrier SMS attempts to saved contacts; call attempt to primary | Requires runtime permissions, telephony-capable device, SIM and carrier service; no delivery guarantee |
| Emergency contacts | Stores 1–5 contacts locally, enforces exactly one primary, strips control/format characters from names and counts the 60-character limit by Unicode code point | Phone input accepts 7–15 ASCII digits with optional leading `+`; users must enter and verify numbers |
| SMS status/history | Per-recipient multipart sent/delivery callbacks, event IDs, persisted history and configurable retention | Delivery report is not proof of human reading or acknowledgement |
| SMS retry | WorkManager retries only parts explicitly reported failed by Android, at most twice | No retry solely because a delivery receipt is absent; verify with physical SIMs |
| SOS location | Requests fresh foreground GPS/network fix for up to five seconds; validates coordinates, timestamp and accuracy; labels low-accuracy fixes; falls back to validated cached location | No continuous tracking required for SOS; permission/provider availability and device testing apply |
| Manual/SOS live location | Explicit opt-in temporary share with visible foreground service and revocable guardian link | Firebase project deployment, guardian viewer tests, expiry/revocation tests and real-device background testing remain |
| Evidence capture | User-started photo/audio capture, encrypted local storage and explicit deletion | Audio playback and full review/retention workflow remain; no automatic upload |
| Medical ID | Local medical details in encrypted preferences; optional user-enabled inclusion in SOS SMS; fields are bounded by Unicode code point and sanitized for control/format characters while preserving text joiners | Test encryption migration/failure and deletion on devices |
| Hardware SOS gestures | Foreground shake and volume-key gestures with cooldown and duplicate-request guard | Not a guaranteed background or lock-screen trigger; thresholds require device tuning |
| Safety tools | Repeating alarm, camera-flash control and simulated incoming-call screen | Hardware and permissions vary; simulated call is not a real call |
| Readiness diagnostics | Reports contact setup, permissions, location provider, validated internet, cellular hardware, battery and power-saver status | Does not verify active SIM registration, signal strength, carrier delivery or emergency-service reachability |
| Low-battery alert | Optional local notification on Android low-battery broadcast | Does not send SOS or contact anyone; notification permission/channel required |
| Encrypted local storage | Keystore-backed encrypted preferences for core safety records; explicit delete-all action and legacy-store cleanup | App-level PIN/duress-PIN gate is intentionally absent; Android device lock remains separate. Keystore failure and deletion behavior need device testing |
| Accessibility | Descriptive labels on SOS button, safety feature tiles and bottom-navigation icons | Broader TalkBack, font scaling, contrast, touch-target and dialog-announcement audit remains |

## Navigation

Primary bottom navigation: Home, SOS, History and Profile. Dedicated screens include Trusted Contacts, Medical ID and Safety Tools.

## Remaining implementation and validation

- Guardian acknowledgement with event/recipient correlation and authenticated reply handling.
- Consent-based escalation when an SOS event remains unacknowledged.
- Firebase deployment and complete manual/SOS guardian-link validation.
- Evidence playback, review, retention and deletion verification.
- Full UI localization and RTL review.
- Broader accessibility audit, including TalkBack traversal, dynamic announcements, large text, contrast and touch targets.
- Legacy preference migration, threat review and Keystore failure/recovery UX.
- Instrumentation APK is compiled in CI but is not executed on a hosted emulator; hosted Android system startup has been unstable.
- Physical-device/SIM validation for permission revocation, interruptions, SMS/call behavior, location, audio capture and trigger tuning.
- Release build/signing, privacy review and Play policy review.

## Release verification standard

CI must pass Android unit tests, lint and debug APK assembly. A release candidate also needs a reproducible release build and signing review. Physical-device testing must separately cover permission denial, no SIM/no service, airplane mode, dual-SIM, multipart SMS callbacks, retry behavior, notification denial, reboot, force-stop, battery saver, unavailable GPS, absent camera flash, accessibility and local-data deletion. Use consenting test numbers and a controlled test plan.

## Android platform and safety constraints

Ordinary apps cannot guarantee interception of hardware buttons while locked or while another app is foreground. Permission prompts cannot be bypassed. Force-stopping an app prevents scheduled work from reliably restarting it. Emergency SMS and calls depend on device, region, carrier and granted permissions. No readiness panel can guarantee successful emergency delivery.
