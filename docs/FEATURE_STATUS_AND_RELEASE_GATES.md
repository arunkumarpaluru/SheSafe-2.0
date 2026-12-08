# SheSafe 2.0 — capability and verification matrix

This document separates implemented behavior from planned work. A feature is not considered complete merely because it appears in the UI.

## Implemented in the current source tree

| Capability | Current behavior | Important boundary |
|---|---|---|
| Emergency SOS | Sends SMS to saved contacts and attempts a call to the primary contact; manual SOS supports a configurable 0–30 second cancellation countdown | Requires SIM/carrier service and runtime permissions; no guarantee of delivery |
| Emergency contacts | Stores up to five contacts locally; one primary contact | User must enter and verify numbers |
| SMS status/history | Records event IDs and Android sent/delivery callbacks | Carrier delivery is not proof that a person read or acknowledged the alert |
| SMS retry | Bounded WorkManager retry for parts reported failed | Does not retry merely because a delivery receipt is missing |
| SOS location | Requests a fresh foreground GPS/network fix with a five-second timeout; validates coordinates, timestamp and accuracy; labels low-accuracy fixes; falls back to validated cached location or unavailable status | Requires foreground location permission and enabled providers; timeout/provider/OEM behavior needs physical-device testing; no continuous tracking |
| Shake SOS | Three strong accelerometer peaks while the activity is foreground | Not a lock-screen/background trigger |
| Volume-down SOS | Five presses in a four-second window while the activity receives key events | Android does not let ordinary apps capture this globally; presses continue to affect system volume |
| Safe Journey | Local WorkManager check-in reminder, displayed ETA, overdue-state warning, and cancellation | Notification permission denial or a disabled app/channel setting does not block saving the in-app journey ETA; availability is rechecked at save time and by the worker; failed scheduling rolls back the journey record, and check-in commits inactive state before best-effort work cancellation; system reminders remain subject to Android scheduling; the due notification has an ETA-bound one-tap “I'm safe” action; an opt-in second-stage prompt runs ten minutes after the due reminder only if the journey remains active, offering an SMS composer to the saved primary contact for explicit review/send; no automatic messaging, acknowledgement confirmation, live route tracking, or remote monitoring |
| Medical ID | Locally stored medical details | Not automatically attached to SOS SMS |
| Safety Tools | Repeating alarm tone, camera flash toggle, simulated incoming call | Alarm/torch depend on device hardware and permissions; simulated call is not a real call |
| Voice companion | Android speech recognition/TTS, preset safety responses, SOS phrase action, language selector | Not a generative AI model; recognition/TTS availability depends on installed device packs; no background wake word or voice identity verification |
| Cellular readiness | Reports airplane mode and device SMS/calling hardware capabilities | Does not verify an active SIM, carrier registration, signal strength, or emergency-service reachability |
| Encrypted local storage | Android Keystore-backed encrypted preferences for core records; explicit deletion also clears dedicated legacy Medical ID and Safe Journey preference files | Legacy values are not migrated; deletion reports failure if a legacy store cannot be cleared |

## Navigation

Primary bottom navigation: Home, Journey, SOS, History, Profile.

Dedicated feature screens reachable from Home and Profile: Trusted Contacts, AI Voice Companion, Medical ID, and Safety Tools. Medical ID and Safety Tools are separate screens, not embedded inside Profile.

## Planned work — not yet implemented or verified

- Periodic/continuous location tracking with explicit start/stop controls, retention limits and background-execution review.
- Cancel PIN/duress PIN and false-trigger safeguards remain planned; the configurable manual-SOS countdown is implemented. Hardware and voice triggers still dispatch immediately.
- Human acknowledgment workflow distinct from SMS delivery receipts.
- Automatic journey-delay escalation to selected contacts, guardian acknowledgement tracking, and optional breadcrumb tracking. The current opt-in second-stage prompt runs ten minutes after the due reminder if the journey remains active and only opens a prefilled SMS composer for user review and send.
- Offline maps and cached nearby hospitals, police stations, pharmacies, and safe places.
- Optional downloadable on-device speech/AI model packs; no model is bundled yet.
- Voice enrollment and speaker verification with anti-replay/liveness evaluation; phrase recognition alone is not identity verification.
- Full UI localization for all 22 scheduled Indian languages, including Urdu RTL; voice locale selection alone is not UI localization.
- Bluetooth/wearable safety button support with device-specific pairing and reconnection testing.
- Low-battery, network-loss, and location-loss safety workflows.
- Fall/impact detection with user confirmation and false-positive controls.
- Encrypted, consent-based evidence capture with explicit retention/deletion controls; background capture is subject to Android restrictions.
- Security hardening, migration of remaining legacy preference stores, and automated unit/instrumentation/device tests.

## Release verification standard

A release candidate must pass Android unit tests, lint, and debug/release assembly. Device testing must separately verify permission denial, no-SIM/no-service, airplane mode, dual-SIM behavior, SMS multipart callbacks, background restrictions, reboot/force-stop behavior, battery saver, unavailable GPS, camera/flash absence, speech-pack absence, and accessibility. Never test SOS against real contacts without explicit consent and a controlled test plan.

## Android platform and safety constraints

No third-party app can guarantee interception of hardware buttons while locked or while another app is foreground. Android permission prompts cannot be bypassed. Force-stopping an app prevents its scheduled work from reliably restarting it. Emergency SMS and calls depend on the carrier, device, region, and granted permissions.