# SheSafe 2.0 — capability and verification matrix

This document distinguishes implemented source behavior, platform limitations and outstanding validation. UI presence alone does not make a capability complete.

## Implemented in the current source tree

| Capability | Current behavior | Boundary / validation |
|---|---|---|
| Emergency SOS | Confirmation dialog; configurable 0–30 second manual cancellation countdown; carrier SMS attempts to saved contacts; call attempt to primary contact | Requires runtime permissions, telephony-capable device, SIM and carrier service; no delivery guarantee |
| Emergency contacts | Stores 1–5 contacts locally and enforces exactly one primary | Users must enter and verify numbers |
| SMS status/history | Per-recipient multipart sent/delivery callbacks, event IDs, persisted history, configurable retention of 10/25/50/100 | Delivery report is not proof of human reading or acknowledgement |
| SMS retry | WorkManager retries only parts reported failed by Android, with at most two retries | No retry solely because a delivery receipt is absent; verify with physical SIMs |
| SOS location | Requests fresh foreground GPS/network fix for up to five seconds; validates coordinates, timestamp and accuracy; labels low-accuracy fixes; falls back to validated cached location | No continuous location tracking; requires permission/provider availability; device testing required |
| Live guardian location share | Explicit opt-in creates a temporary private link; visible foreground service uploads location while the session is active; share link can be sent by user-reviewed SMS | Uploads are throttled with monotonic elapsed time; expiry is persisted and checked by the UI and foreground service; missing or malformed local expiry metadata fails closed and clears the displayed link; expired sessions stop uploading and queue revocation; stop requests are durably retried until remote confirmation and recovered after app launch/reboot; network and Android service limits apply |
| Shake SOS | Three strong accelerometer peaks while activity is foregrounded | Not available as a guaranteed background or lock-screen trigger; threshold requires device tuning |
| Volume-button SOS | Hold Volume Up + Volume Down together for five seconds while the activity receives key events | Not globally intercepted; availability depends on device key-event delivery and foreground activity state |
| Safe Journey | Local ETA reminder, in-app check-in/cancel, overdue display, ETA-bound notification check-in, reboot/app-replacement recovery, optional delayed prompt that opens SMS composer | Destination labels are control/bidi-sanitized and bounded; reminder duration is constrained to one day; readiness checks app notification settings, runtime permission and channel importance; no route tracking or automatic message; user must review and send guardian SMS |
| Medical ID | Local medical details in encrypted preferences | Medical text is bounded, embedded control characters are replaced with separators, and bidi/invisible formatting controls are removed; not automatically attached to emergency SMS; legacy-store migration and device verification remain |
| Offline emergency resources | User-maintained local list of hospitals, police stations, pharmacies and trusted services | Entries are sanitized and bounded; phone numbers, coordinate pairs, record count and verification timestamps are validated; saved details are not independently verified |
| Evidence capture | User-started photo/audio capture, encrypted local storage, in-memory audio playback and explicit deletion | Photo dimensions capped at 4096×4096; photo payload 12 MB, audio payload 20 MB and combined encrypted vault 100 MB; abandoned plaintext audio buffers are removed on screen entry; no upload |
| Emergency contact recovery | Legacy contact records are normalized before SOS use or persistence | Invalid IDs, malformed numbers, duplicate numbers and unsafe names are discarded individually; list capped at five and only the first valid primary flag is retained |
| SMS callback identity | Per-segment callbacks and retry jobs use SHA-256 recipient tokens | Prevents phone-number hash collisions from conflating callback identities; phone numbers are not embedded in WorkManager unique-work names |
| Hardware SOS gestures | Five Volume Down presses within four seconds, or a five-second Volume Up + Down hold; shake trigger remains foreground-only | Gesture timing uses monotonic elapsed time; mixed volume gestures reset the single-button press sequence; thresholds still require physical-device tuning |
| Deferred guardian revocation | Pending remote share revocations are retained in encrypted preferences until the stop callable succeeds | Bounded to 100 UUIDv4 session IDs; re-enqueued on app launch, reboot and package replacement; link expiry remains the final backstop |
| Safety tools | Repeating alarm, camera flash toggle, simulated incoming call | Hardware and permissions vary; simulated call is not a real call |
| Safety Companion | Guided topic selector with preset safety responses and optional Android text-to-speech | No microphone permission, speech recognition, wake word, generative AI, or automatic SOS trigger; TTS voice availability depends on the device |
| Readiness diagnostics | Reports contact setup, permissions, location provider, validated internet, cellular hardware capabilities, battery and power-saver status | Does not verify active SIM registration, signal strength, carrier delivery or emergency-service reachability |
| Low-battery alert | Optional local notification on Android low-battery broadcast; clears on battery-okay broadcast | Does not send SOS or contact anyone; notification permission/channel required |
| Encrypted local storage | Keystore-backed encrypted preferences for core safety records; explicit delete-all action clears encrypted records and dedicated legacy Medical ID/Safe Journey stores; persists pending revocation IDs until the remote stop callable succeeds, and re-enqueues them on app launch/reboot before removing active session metadata | App-level PIN/duress-PIN gate is intentionally absent; Android device lock remains separate. Legacy migration, Keystore failure and deletion behavior need device testing |
| Accessibility | Descriptive labels on SOS button, safety feature tiles and bottom-navigation icons | Broader TalkBack, font scaling, contrast, touch-target and dialog-announcement audit remains |

## Navigation

Primary bottom navigation: Home, Journey, SOS, History and Profile. Dedicated feature screens include Trusted Contacts, Voice Companion, Medical ID and Safety Tools.

## Remaining implementation and validation

- Continuous/periodic location tracking with explicit start/stop controls, data minimization, retention and Android background-execution review.
- Expanded Safe Journey functionality only where safe and consent-based; current implementation is a local ETA reminder and user-reviewed guardian SMS composer, not route tracking or automatic messaging.
- Broader accessibility audit, including TalkBack traversal, dynamic announcements, large text, contrast and touch targets.
- Full UI localization, including RTL layout validation. The app-language selector currently offers only bundled English, Hindi and Telugu resources for navigation and SOS text; other listed Indian languages remain available to speech features only and do not translate app screens. Voice language selection does not mean the app UI is translated.
- Optional downloadable on-device speech models; no model is bundled, and device availability varies.
- Additional SOS false-trigger evaluation and physical-device tuning; hardware and voice triggers currently bypass the manual countdown.
- Offline maps and cached nearby services, subject to data freshness and offline-storage review.
- Legacy preference migration plan, threat review and Keystore failure/recovery UX.
- Instrumentation APK is compiled in CI but is not executed on a hosted emulator; hosted Android system startup has been unstable.
- Physical-device/SIM validation remains required for microphone capture, offline language packs, TTS voice availability, permission revocation, interruptions, SMS/call behavior and emergency-trigger tuning.
- Delete-all validation must cover both the no-active-share path and an active remote share: the revocation work must be durably enqueued before local session metadata is erased, and the share must become inaccessible after the worker succeeds.

## Release verification standard

CI must pass Android unit tests, lint and debug APK assembly. A release candidate also needs a reproducible release build and signing review. Physical-device testing must separately cover permission denial, no SIM/no service, airplane mode, dual-SIM, multipart SMS callbacks, retry behavior, notification denial, reboot, force-stop, battery saver, unavailable GPS, absent camera flash, absent speech packs, accessibility and local-data deletion. Use consenting test numbers and a controlled test plan; do not test SOS against real contacts without explicit consent.

## Android platform and safety constraints

Ordinary apps cannot guarantee interception of hardware buttons while locked or while another app is foreground. Permission prompts cannot be bypassed. Force-stopping an app prevents scheduled work from reliably restarting it. Emergency SMS and calls depend on device, region, carrier and granted permissions. No readiness panel can guarantee successful emergency delivery.
