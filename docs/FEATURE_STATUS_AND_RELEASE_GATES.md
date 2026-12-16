# SheSafe 2.0 — capability and verification matrix

This document distinguishes implemented source behavior, platform limitations and outstanding validation. UI presence alone does not make a capability complete.

## Implemented in the current source tree

| Capability | Current behavior | Boundary / validation |
|---|---|---|
| Emergency SOS | Confirmation dialog; configurable 0–30 second manual cancellation countdown; carrier SMS attempts to saved contacts; call attempt to primary contact | Requires runtime permissions, telephony-capable device, SIM and carrier service; no delivery guarantee |
| Emergency contacts | Stores 1–5 contacts locally and enforces exactly one primary | Users must enter and verify numbers |
| SMS status/history | Per-recipient multipart sent/delivery callbacks, event IDs, persisted history, configurable retention of 10/25/50/100 | Delivery report is not proof of human reading or acknowledgement |
| SMS retry | WorkManager retries only parts reported failed by Android, with at most two retries | No retry solely because a delivery receipt is absent; verify with physical SIMs |
| SOS location | Requests fresh foreground GPS/network fix for up to five seconds; validates coordinates, timestamp and accuracy; labels low-accuracy fixes; falls back to validated cached location | Requires permission/provider availability; device testing required |
| Live location sharing and route history | User-started foreground location session, bounded local point history and retention setting, offline GPS-track sketch, GPX export, optional imported raster MBTiles map with attribution and route overlay, individual map handoff and multi-point Google Maps route handoff; optional expiring Firebase guardian link with stop/revoke | MBTiles package must be obtained under a licence allowing offline storage; no public tile scraping or automatic downloads. Offline routing remains unimplemented. Firebase deployment and physical-device/background restriction testing remain |
| Shake SOS | Three strong accelerometer peaks while activity is foregrounded | Not available as a guaranteed background or lock-screen trigger; threshold requires device tuning |
| Volume-button SOS | Hold Volume Up + Volume Down together for five seconds while the activity receives key events | Not globally intercepted; availability depends on device key-event delivery and foreground activity state |
| Safe Journey | Local ETA reminder, in-app check-in/cancel, overdue display, ETA-bound notification check-in, reboot/app-replacement recovery, optional delayed prompt that opens SMS composer | No route tracking or automatic message; user must review and send guardian SMS; WorkManager/notification/OEM limits apply |
| Medical ID | Local medical details in encrypted preferences; a separate opt-in controls whether a concise medical summary is appended to SOS SMS (off by default) | Verify opt-in/off behavior, SMS length and legacy-store migration on devices |
| Safety tools | Repeating alarm, camera flash toggle, simulated incoming call | Hardware and permissions vary; simulated call is not a real call |
| Safety Companion | Guided topic selector with preset safety responses and optional Android text-to-speech | No microphone permission, speech recognition, wake word, generative AI, or automatic SOS trigger; TTS voice availability depends on the device |
| Evidence capture | User-initiated photo/audio, visible recording indicator, AES-GCM Android Keystore encryption, in-memory audio playback, per-item deletion, bounded five-minute/20 MB audio capture and privacy-delete integration | Instrumentation round-trip/security tests are included and compiled by CI; execute on physical devices to validate camera/microphone behavior and lifecycle interruptions |
| Guardian acknowledgement | Event-bound one-time bearer link to a saved recipient; explicit RECEIVED / CONTACTING / NEED_HELP response; 12-hour expiry; single-use token; owner-authenticated status polling; manual notes kept separate and unverified | Delete-all queues retryable remote session/token revocation before erasing local event history. Firebase Hosting/Functions deployment and live-device validation pending. Link proves access to the bearer link, not identity, SIM ownership or physical presence |
| Readiness diagnostics | Reports contact setup, permissions, location provider, validated internet, cellular hardware capabilities, battery and power-saver status | Does not verify active SIM registration, signal strength, carrier delivery or emergency-service reachability |
| Low-battery alert | Optional local notification on Android low-battery broadcast; clears on battery-okay broadcast | Does not send SOS or contact anyone; notification permission/channel required |
| Encrypted local storage | Keystore-backed encrypted preferences for core safety records; explicit delete-all action clears encrypted records, dedicated legacy Medical ID/Safe Journey stores, evidence files, and the imported offline MBTiles package and interrupted import file | App-level PIN/duress-PIN gate is intentionally absent; Android device lock remains separate. Legacy migration, Keystore failure and deletion behavior need device testing |
| Accessibility | Descriptive labels on SOS button, safety feature tiles and bottom-navigation icons; polite live-region status updates for guardian, location and resource actions; assertive recording-state announcement | Broader TalkBack traversal, font scaling, contrast, touch-target and dialog-announcement audit remains |

## Navigation

Primary bottom navigation: Home, Journey, SOS, History and Profile. Dedicated feature screens include Trusted Contacts, Voice Companion, Medical ID and Safety Tools.

## Remaining implementation and validation

- Firebase live-sharing and guardian-acknowledgement deployment, production App Check registration/Play Integrity configuration, guardian-link expiry/revocation and real-device background-execution review. All six authenticated callable endpoints now enforce App Check; the browser-facing bearer-link HTTP endpoints intentionally use high-entropy, expiring tokens instead.
- Expanded Safe Journey functionality only where safe and consent-based; current implementation is a local ETA reminder and user-reviewed guardian SMS composer, not route tracking or automatic messaging.
- Broader accessibility audit, including TalkBack traversal, dynamic announcements, large text, contrast and touch targets.
- Partial Compose UI localization has English/Hindi/Telugu resources for selected home/SOS/contact flows, permission center, Safe Journey, Medical ID, SOS live-location consent, evidence capture, guardian acknowledgement, offline emergency-resource directory, MBTiles import/status UI, and Safety Companion controls/topics. Safety Companion preset replies and dynamic status/error messages remain English. The language selector exposes 22 scheduled Indian languages plus English; only selected flows have Hindi/Telugu translations, while the other language resource folders currently contain only app-name strings. Remaining screens, notifications, accessibility labels and native-speaker review remain outstanding.
- Optional downloadable on-device speech models; no model is bundled, and device availability varies.
- Additional SOS false-trigger evaluation and physical-device tuning; hardware and voice triggers currently bypass the manual countdown.
- Offline raster map display is supported only after the user imports a licensed MBTiles package; no map data is bundled or downloaded by the app. Offline turn-by-turn/road routing remains unimplemented. The emergency-resource directory is user-maintained and external map handoff remains available.
- Legacy preference migration plan, threat review and Keystore failure/recovery UX.
- Instrumentation APK is compiled in CI but is not executed on a hosted emulator; hosted Android system startup has been unstable.
- Physical-device/SIM validation remains required for microphone capture, offline language packs, TTS voice availability, permission revocation, interruptions, SMS/call behavior and emergency-trigger tuning.

## Release verification standard

Latest verified CI run #1291 passed Firebase validation, Android unit tests, lint, debug APK assembly, instrumentation APK compilation and unsigned release APK assembly; the workflow must continue to pass these checks for subsequent commits. The release artifact is intentionally unsigned; a maintainer must configure protected signing credentials outside the repository before distribution. Physical-device testing must separately cover permission denial, no SIM/no service, airplane mode, dual-SIM, multipart SMS callbacks, retry behavior, notification denial, reboot, force-stop, battery saver, unavailable GPS, absent camera flash, absent speech packs, accessibility and local-data deletion. Use consenting test numbers and a controlled test plan; do not test SOS against real contacts without explicit consent.

## Android platform and safety constraints

Ordinary apps cannot guarantee interception of hardware buttons while locked or while another app is foreground. Permission prompts cannot be bypassed. Force-stopping an app prevents scheduled work from reliably restarting it. Emergency SMS and calls depend on device, region, carrier and granted permissions. No readiness panel can guarantee successful emergency delivery.
