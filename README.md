# SheSafe 2.0

Offline-first Android personal-safety application. The app opens directly without an in-app PIN, duress PIN, or PIN lockout.

**Current status:** development build with local SOS/contact workflows, Safe Journey reminders, encrypted evidence capture, Medical ID, safety tools and opt-in live-location source integrations. GitHub Actions validates backend tests, Android unit tests, lint and APK builds. Firebase project configuration/deployment and physical-device/SIM validation remain outstanding. This is not an emergency-certified or emergency-ready product. Do not rely on it as your only safety measure.

## Current implemented scope
- Optional AI Safety Companion text check-in is available only after explicit per-message consent and Firebase configuration. The Android client sends the current message and the in-memory conversation context to an authenticated, App Check-protected Firebase callable; the OpenAI credential remains server-side in Firebase Secret Manager. Requests are bounded and rate-limited, and the function does not persist prompt/response content. The AI provider still processes the submitted text, so users must not include identifying or sensitive information. AI does not access contacts, Medical ID, evidence, location, or SOS state and cannot send messages, place calls, or trigger SOS. It is supportive guidance, not emergency services.
- Android 11+ app shell with system light/dark theme.
- Local emergency contact list (1–5 contacts) stored on-device.
- Exactly one primary contact.
- HELP workflow attempts a separate carrier SMS for each saved contact when Android grants `SEND_SMS`, and initiates a call to the primary contact only, subject to runtime permissions and device/Android restrictions. If direct SMS permission is unavailable (including installer restrictions on manually installed APKs), the app opens the system SMS composer addressed to the saved contacts with the alert prefilled; the user must review and tap Send. Opening the composer is not counted as sending or delivery. SMS/call permission prompts do not block the alert on optional location permission; the SOS flow requests a fresh foreground GPS/network fix for up to five seconds, validates its coordinates, timestamp and accuracy, labels low-accuracy fixes, then falls back to a validated cached location or clearly reports when location is unavailable. If contacts change while a permission prompt is open, the latest saved contact list is used.
- Emergency event ID and timestamp included in the message.
- Local emergency history screen with configurable retention of 10, 25, 50, or 100 recent events; lowering the limit removes the oldest local entries first.
- Per-recipient SMS sent and delivery callbacks using Android `PendingIntent` broadcasts, including multipart-message part aggregation.
- Separate statuses for sent-to-carrier and delivered-to-recipient-device; a delivery report is not proof that a person read or acknowledged the message.
- Callback results are persisted locally and refresh the visible history while the app process is active.
- A WorkManager-backed, bounded retry queue retries only SMS parts explicitly reported as failed by Android send callbacks; it retains the original event ID and retries at most twice with a delay. Delivery-report absence alone does not trigger a resend.
- The primary SOS button exposes a descriptive accessibility label explaining that it opens a confirmation step and summarizing the emergency actions; screen-reader users can identify its purpose without relying on the visual HELP/SOS text.
- Guided Safety Companion offers preset check-in topics and optional Android text-to-speech replies. It does not request microphone permission, recognize speech, or trigger SOS by voice.
- Manual SOS now supports a configurable 0–30 second cancellation countdown (0 = immediate); the countdown can be cancelled before any SMS or call begins. Hardware-triggered SOS paths remain immediate.
- Foreground-only hardware SOS triggers: three strong accelerometer peaks within 2.5 seconds; five Volume Down presses within four seconds; or Volume Up + Volume Down held together for five seconds. These initiate the HELP flow while the activity is resumed. Hardware triggers share a 15-second cooldown, and all HELP entry points share a short three-second duplicate-request guard to reduce accidental repeat calls/SMS. Ordinary Android apps cannot reliably intercept the Power button, so repeated Power presses are not supported. These triggers are not active in the background, on the lock screen, or after force-stop; false triggers and missed gestures are possible and they require physical-device tuning.
- A local readiness panel reports saved-contact count, SMS/call permission state, location permission/provider availability, Android-validated internet connectivity (distinguishing unvalidated and captive-portal networks), cellular hardware and airplane-mode status, and Android-reported battery percentage, including low-battery and power-saver warnings. Unsupported battery readings are shown as unknown rather than misreported as 0%. These are diagnostics, not guarantees of emergency delivery.
- Optional low-battery notifications can be enabled in Profile. Android's low-battery broadcast shows a local warning only while opted in; the battery-okay broadcast clears it. It never sends an SOS or contacts anyone. Notifications still depend on Android notification permission and channel settings.
- Safe Journey supports a locally scheduled arrival check-in reminder with a destination label, bounded ETA input, WorkManager scheduling, an ETA display, and an overdue warning when the scheduled time has passed; the user can check in or cancel in-app. Notification denial or a disabled notification channel does not block saving the journey; notification availability is checked again when saving and by the worker, and the UI explains that the ETA remains visible when a system reminder cannot be shown. Failed WorkManager scheduling rolls back the full active journey record; check-in commits inactive state before best-effort work cancellation. After device reboot or app replacement, the app restores the still-active ETA reminder from encrypted local state; it does not resume tracking or contact anyone. The due notification now includes an “I'm safe” action that checks in without opening the app; its action is bound to the scheduled journey ETA so an old notification cannot clear a newer journey. An optional, per-journey guardian prompt schedules a second notification ten minutes after the due reminder if the journey is still active. It offers a prefilled SMS composer to the saved primary contact; the user must review and tap Send. No SMS is sent automatically, and no response is interpreted as consent. Checking in cancels the delayed prompt.
- Emergency Medical ID supports a local profile for blood group, allergies, conditions, medications, and emergency notes, with an on-screen summary. Medical ID, contacts, emergency history, Safe Journey state, and retry queue data use AndroidX EncryptedSharedPreferences with an Android Keystore-backed master key. App-level PIN/duress-PIN gating has been removed; Android device lock remains the user's device-level protection.
- Opt-in live-location sharing source integration is present for manual sharing, Safe Journey, and post-SOS consent. Sharing is off by default. The Android foreground location service uploads the latest point periodically while Android allows it to run; guardian links are time-limited and can be revoked. Manual and SOS flows open a user-reviewed SMS composer, while Safe Journey uses the Android share sheet. **This is not operational end-to-end yet:** Firebase Android configuration, Authentication setup, Cloud Functions/Firestore/Hosting deployment, and real-device tests are still required. Background location delivery is subject to Android/OEM restrictions; do not treat a live link as a guaranteed safety channel.

## Not yet implemented
Not yet implemented: automatic guardian messaging without user review, guaranteed background safety monitoring, voice owner verification, complete translations for all 22 UI locales, offline speech recognition, AI voice conversations, fall/vehicle detection, offline road routing, cloud backup and release QA. An optional consent-based cloud text check-in has been added to the Safety Companion, but it remains inactive until the owner configures and deploys Firebase, App Check and the server-side AI secret, then completes device and privacy QA. Local route history and GPX export are implemented. Offline raster-map display is available only after the user imports a properly licensed MBTiles package; no map data is bundled or downloaded. Live-location sharing requires Firebase deployment and end-to-end validation before it can be considered operational.

## Build
Open this repository in Android Studio. Use JDK 17 and Android SDK 35. Sync Gradle and build the app debug variant. Install on a test phone and use consenting test numbers only. SMS/call behavior requires a telephony-capable device/SIM and permissions. Android treats `SEND_SMS` as a hard-restricted permission: a manually installed APK may be unable to obtain it unless the installer allowlists it. The app therefore provides a user-confirmed SMS-composer fallback; direct carrier SMS remains dependent on installer eligibility, runtime permission, device and carrier support.

## Safety / Android limitations
Carrier SMS needs cellular service and an SMS-capable SIM; internet is not needed for carrier SMS. Android may restrict background execution, calls, microphone/camera access, volume-key interception and reboot restart. Force-stopped apps cannot reliably restart. OEM battery management can interrupt monitoring. Delivery receipts do not prove a person read a message.


## SMS retry behavior and limitations
The retry worker is durable through ordinary process restarts when WorkManager can run. It retries only segments recorded as failed by Android's send callback, with up to two retries. A successful SMS send callback means Android/carrier accepted the segment for sending; it is not proof of delivery or human acknowledgement. A missing delivery receipt does not trigger a retry. Android force-stop, disabled permissions, unavailable telephony service, carrier restrictions, and device shutdown can prevent queued work from running. The Android CI workflow runs unit tests, lint and debug APK assembly. Carrier behavior and callback delivery still require physical-device/SIM testing.


## Safe Journey reminder scope
The current Safe Journey module schedules a local notification reminder using WorkManager and restores the still-active ETA reminder after reboot or app replacement. Recovery reschedules only the local reminder from encrypted state; it does not restart location tracking or send messages. Checking in or cancelling commits the journey as inactive before best-effort WorkManager cancellation; any late worker checks the persisted active state and ETA before notifying. Failed scheduling rolls back the complete active/destination/ETA record. It does not yet track a route or acquire continuous GPS. Optional guardian prompting is available ten minutes after the due reminder if the journey remains active; the follow-up notification opens the SMS composer for user review and send. It does not automatically send SMS or confirm guardian acknowledgement. Android notification permission and background scheduling behavior apply; force-stop or device shutdown may delay or prevent execution. This module is covered by the repository's Android CI build; reminder timing, reboot recovery and notification behavior still require physical-device testing.


## Medical ID privacy status
Medical ID fields are stored in the app encrypted preferences backed by Android Keystore. They are not automatically attached to emergency SMS. Older values in the separate legacy Medical ID preference file are not yet migrated. Keystore failure recovery and physical-device behavior still require testing.


## Local data encryption
The app now uses AndroidX EncryptedSharedPreferences backed by an Android Keystore master key for emergency contacts, event history, retry state, Medical ID, and Safe Journey state. Existing values in the legacy `safety_local` preferences file are copied into the encrypted preferences and cleared only after the encrypted write commits. Older separate Medical ID/Safe Journey preference files are dedicated legacy stores and are included in the explicit delete-all-local-safety-data cleanup; their values are not migrated. If Keystore-backed encryption cannot initialize, the app does not intentionally fall back to plaintext storage; this failure mode still needs device testing and recovery UX.

## Automated Android build
GitHub Actions workflow `.github/workflows/android-build.yml` runs unit tests, Android lint and debug APK assembly on pushes and pull requests, then stores the debug APK as a workflow artifact when all steps succeed.


## Roadmap and validation boundary

Planned work is being delivered in feature-group commits rather than one change per small task. Remaining candidate areas include missed-journey escalation beyond the existing user-reviewed guardian SMS prompt, foreground/background monitoring within Android limits, periodic location updates, discreet SOS UI, further accessibility and localization, offline text-to-speech voice packs, and broader physical-device QA. The optional guardian prompt, reboot recovery for the local Safe Journey reminder, configurable emergency-history retention, and initial screen-reader labels are already implemented; they are not future roadmap items. Features that initiate messages/calls, collect location, record evidence, or monitor in the background require explicit user controls, permission review, failure-state handling, and physical-device testing before being described as operational.


## Emergency history retention

The Profile screen lets users retain the latest 10, 25, 50, or 100 SOS history events on-device. Reducing the limit deletes the oldest entries first. The default remains 100. This affects local history only and does not change emergency messaging or Safe Journey scheduling.

## App lock status

The app does not implement an in-app PIN gate, duress PIN, or PIN lockout. This does not disable Android's device lock or the app's encrypted local storage.

## Local data deletion controls

The Profile screen provides an explicit delete-all-local-safety-data action. After confirmation, it removes encrypted emergency contacts, emergency history, Medical ID, and Safe Journey state, clears the dedicated legacy `medical_id_local` and `safe_journey` preference stores, then attempts to cancel the scheduled Safe Journey notification. If a legacy store cannot be cleared, the action reports incomplete deletion. This action does not send an alert. SMS retry work already queued will find no matching event record and should exit without resending. Verify deletion and cancellation on a physical device before release.

## Android permissions and key management

The manifest declares only platform capabilities used by the current app modules. SOS vibration uses the normal install-time `android.permission.VIBRATE` permission; it does not require a runtime permission prompt. SMS, calling, location, camera, microphone, activity recognition and notifications are subject to the relevant Android permission and device restrictions. The app must explain each sensitive permission in context and request runtime access only when the user invokes the feature that needs it. Background location and foreground location-service permissions do not bypass Android background-start restrictions.

No third-party API key is currently required for the offline/local SOS workflow. Do not place API keys, passwords, guardian credentials, or signing secrets in Kotlin source, the manifest, or the repository. Local encrypted data uses Android Keystore-backed key generation on the device; the master key is generated by AndroidX security code and is not a hard-coded string. GitHub Actions' debug build uses a debug signing identity for testing. A production release would need a separately managed release-signing key stored as a protected GitHub Actions secret or in a secure signing service; it must never be committed to GitHub. Because the original app signing key is unavailable, this app cannot be signed as an update to the original app.


## Live-location deployment and validation status

The source tree includes Firebase callable functions for creating, updating, and revoking sessions, a public guardian lookup endpoint, Firestore rules, and a static guardian viewer. Android entry points are opt-in and distinct: manual sharing, Safe Journey sharing, and a separate post-SOS consent prompt. The latest Android CI run also executes Node backend validation tests.

This repository does **not** currently contain the project's `app/google-services.json`, and the Firebase project has not been confirmed as deployed. Before live sharing can work end to end:
1. Register the Android app in the intended Firebase project and add its `google-services.json` configuration.
2. Enable Anonymous Authentication and create Firestore.
3. Deploy the Functions, Firestore rules, and Hosting from the `functions` and Firebase configuration in this repository.
4. Configure TTL for session/token expiry and set billing budget alerts where required.
5. Configure Firebase App Check for the Android app using Play Integrity and register the release signing-certificate fingerprints. Owner-authenticated callable functions already enforce App Check in `functions/index.js`; production calls will be rejected until valid App Check tokens are configured. Debug builds use the Firebase debug provider, whose token must be registered only for trusted development devices. Public guardian bearer-link endpoints intentionally authenticate with high-entropy, expiring tokens instead of Firebase App Check.
6. Test session creation, update, stop/revocation, expiry, stale/waiting viewer states, permission denial, network loss, process death, reboot, and Android background restrictions on supported physical devices.

The public guardian lookup endpoint is bearer-token protected. The share token is high entropy and only its hash is stored. Location updates are accepted only when their capture timestamp is strictly newer than the last accepted point, preventing delayed or duplicate requests from replacing a more recent fix. This ordering guard is covered by backend unit tests. This does not eliminate endpoint abuse risk; add production monitoring and consider rate limiting/edge protection before public deployment. Never commit Firebase service-account credentials or release-signing keys.

## Latest verified CI build

The latest fully successful validation is [GitHub Actions run 49827972062](https://github.com/arunkumarpaluru/SheSafe-2.0/actions/runs/49827972062), run against the feature branch immediately before its changes were merged into `main`. Firebase function validation tests, Android unit tests, Android lint, debug APK assembly, instrumentation APK compilation, unsigned release APK assembly, and all artifact uploads completed successfully. The merged `main` commit is `812886daba9c879b8bad6e020cb38ddaa70171b4`; its push-triggered workflow is [run 49828703057](https://github.com/arunkumarpaluru/SheSafe-2.0/actions/runs/49828703057).

The successful validation run publishes three temporary artifacts: `SheSafe-2.0-debug`, `SheSafe-2.0-instrumentation`, and `SheSafe-2.0-release-unsigned`. The release artifact from that historical run is **unsigned** and is not installable as a production release. The current workflow supports optional protected signing when all four `ANDROID_KEYSTORE_*` / `ANDROID_KEY_*` repository Actions secrets are configured; otherwise it continues to publish an unsigned testing artifact. See `docs/FIREBASE_LIVE_LOCATION_SETUP.md` for the exact secret names and handling. Artifacts expire according to GitHub's retention policy. CI now launches an API 35 Google APIs emulator with software CPU emulation enabled for hosted Linux runners and executes the Android instrumentation smoke suite with `connectedDebugAndroidTest`; this verifies launcher activity startup in an emulator, but does not replace physical-device, carrier/SIM, GPS, background-execution, or Firebase production testing.

A successful CI build verifies compilation and automated checks; it does not replace installation, carrier/SIM, GPS, background execution, Firebase deployment, guardian-link, or real-device testing. This repository is not yet a production-validated emergency service.


## Optional AI companion deployment
1. Configure the Android Firebase app and deploy the existing Firebase project configuration, Authentication, Firestore rules, Hosting and Functions first.
2. Register the production App Check provider for the Android app and verify callable App Check enforcement.
3. Set the provider credential using Firebase Secret Manager, for example `firebase functions:secrets:set OPENAI_API_KEY`. Never put the key in Android resources, source control, CI logs, or the APK.
4. Deploy Functions and verify `safetyCompanionChat` with an authenticated, App Check-valid device. The feature remains unavailable until these owner-controlled steps are completed.
5. Review the AI provider's current data-processing and retention terms before enabling the feature for users. The function requests non-persisted Responses API handling (`store: false`), but this is not a promise about all provider-side operational retention.
