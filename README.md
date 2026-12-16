# SheSafe 2.0

Offline-first Android personal-safety application.

**Current status:** development build with local SOS/contact workflows, encrypted evidence capture, Medical ID, safety tools, and opt-in manual/SOS live-location sharing source integration. Android CI validates unit tests, lint, debug APK assembly and instrumentation APK compilation. Firebase deployment and physical-device/SIM validation remain outstanding. This is not an emergency-certified or emergency-ready product. Do not rely on it as your only safety measure.

## Current implemented scope

- Android 11+ app shell with system light/dark theme.
- Local emergency contact list (1–5 contacts) stored on-device, with exactly one primary contact. Contact names are control/format-character sanitized and limited by Unicode code point; phone numbers accept 7–15 ASCII digits with an optional leading `+`.
- Manual SOS with explicit confirmation and configurable 0–30 second cancellation countdown (0 = immediate). Foreground hardware triggers include shake, five Volume Down presses, and a Volume Up + Volume Down chord. Hardware triggers are immediate and subject to Android foreground/key-event limitations.
- SOS attempts a separate carrier SMS for each saved contact and calls only the primary contact, subject to permissions, installer eligibility, device and carrier support. If direct SMS permission is unavailable, the app opens the system SMS composer with a prefilled alert; the user must review and tap Send.
- SOS requests a fresh foreground GPS/network fix for up to five seconds, validates coordinates, timestamp and accuracy, labels low-accuracy fixes, then falls back to a validated cached location or reports that location is unavailable.
- Emergency event IDs, timestamps, local history, configurable retention (10, 25, 50 or 100 events), per-recipient multipart SMS sent/delivery callbacks, and a bounded WorkManager retry queue for parts explicitly reported failed by Android.
- Carrier submission and delivery-receipt states are distinct. A delivery report does not prove a person read or acknowledged a message.
- Optional manual and post-SOS live-location sharing source integration. Sharing is off by default. A visible foreground location service uploads the latest point while Android allows it to run; temporary guardian links can be revoked. SMS composers are user-reviewed. Firebase Android configuration, deployment and real-device validation are still required before end-to-end use.
- User-started photo/audio evidence capture in an encrypted local evidence vault. Evidence is not automatically uploaded. Audio playback and full evidence-management workflows remain outstanding.
- Emergency Medical ID for blood group, allergies, conditions, medications and emergency notes, stored locally. Fields use Unicode code-point limits, remove unsafe formatting controls, and preserve script/emoji joiners. Inclusion in SOS SMS is optional and off by default.
- Local alarm, flashlight control and simulated incoming-call screen.
- Readiness diagnostics for contacts, permissions, location, connectivity, cellular hardware and battery. These are diagnostics, not guarantees of emergency delivery.
- Optional low-battery notifications. They never send SOS or contact anyone.
- App language selection for bundled English, Hindi and Telugu resources. Many app screens remain English; full localization is not complete.
- Android Keystore-backed encrypted preferences for core safety records, with explicit local-data deletion controls.
- Accessibility labels for key SOS, navigation and safety controls; a broader accessibility audit remains outstanding.

## Not yet complete

- Authenticated guardian acknowledgement and event-correlated reply handling.
- Consent-based SOS escalation when no guardian acknowledges.
- Firebase project registration, Authentication, Firestore, Cloud Functions and Hosting deployment for live sharing.
- End-to-end guardian-link, expiry, revocation and background-location testing.
- Evidence playback, retention and complete review/management workflows.
- Full UI translation, TalkBack audit, large-text, contrast and RTL validation.
- Physical Android device and carrier/SIM QA.
- Production release signing, reproducible release build and Play Store policy review.

## Build

Open this repository in Android Studio. Use JDK 17 and Android SDK 35. Sync Gradle and build the debug variant. Install on a test phone and use consenting test numbers only. SMS/call behavior requires a telephony-capable device/SIM and permissions. Android treats `SEND_SMS` as a hard-restricted permission: a manually installed APK may be unable to obtain it unless the installer allowlists it. The app therefore provides a user-confirmed SMS-composer fallback.

## Safety and Android limitations

Carrier SMS needs cellular service and an SMS-capable SIM; internet is not needed for carrier SMS. Android may restrict background execution, calls, microphone/camera access, volume-key interception and reboot restart. Force-stopped apps cannot reliably restart. OEM battery management can interrupt monitoring. Delivery receipts do not prove a person read a message.

## Firebase live-location setup

The source tree includes callable functions for creating, updating and revoking temporary location sessions, a public guardian lookup endpoint, Firestore rules and a static guardian viewer. Android entry points are limited to opt-in manual sharing and a separate post-SOS consent prompt. The Firebase project has not yet been confirmed as deployed, and `app/google-services.json` is not present.

Before live sharing can work end to end:
1. Register the Android app in the intended Firebase project and add its `google-services.json`.
2. Enable Anonymous Authentication and create Firestore.
3. Deploy Functions, Firestore rules and Hosting.
4. Configure TTL and billing budget alerts.
5. Configure App Check for Android and the guardian web client before enforcing it.
6. Test session creation, update, stop/revocation, expiry, stale/waiting viewer states, permission denial, network loss, process death, reboot and Android background restrictions on supported physical devices.

Callable functions currently have App Check enforcement disabled. Do not treat a live link as a guaranteed safety channel. Never commit Firebase service-account credentials or release-signing keys.

## Privacy and release gates

Local safety data uses Android Keystore-backed encryption. Delete-all-local-safety-data must be verified on physical devices, including remote-share revocation. If Keystore-backed encryption cannot initialize, the app does not intentionally fall back to plaintext storage.

GitHub Actions runs Android unit tests, lint, debug APK assembly and instrumentation APK compilation. Instrumentation tests are compiled but are not executed by the hosted CI runner. CI success does not replace physical-device, carrier/SIM, GPS, background-execution or accessibility testing.

A production release needs a separately managed release-signing key, privacy/security review, permission review and a documented device/SIM test matrix. This app is not emergency-certified and cannot guarantee delivery, tracking, recording or response.
