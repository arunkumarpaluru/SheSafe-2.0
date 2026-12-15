# SheSafe 2.0

Offline-first Android personal-safety application.

**Current status:** development build with an offline-first SOS workflow, local trusted contacts and emergency history, Safe Journey reminders, safety tools, and optional Firebase guardian integrations. This is not an emergency-certified or emergency-ready product. Do not rely on it as your only safety measure.

## Current implemented scope
- Android 11+ app shell with system light/dark theme.
- Local emergency contact list (1–5 contacts) stored on-device.
- Exactly one primary contact.
- HELP workflow attempts a separate carrier SMS for each saved contact and initiates a call to the primary contact only, subject to permissions already granted and device/Android restrictions. SOS never opens a runtime-permission dialog or waits for a GPS fix: grant SMS, call and location permissions in Profile > Permission center before an emergency. At trigger time, SheSafe immediately attempts available SMS/call actions and includes a validated cached location with its age and accuracy, or clearly reports when location is unavailable. Missing permissions skip only the affected action; they do not delay other SOS actions.
- Emergency event ID and timestamp included in the message.
- The Emergency SOS destination brings activation, readiness diagnostics, a local-only drill, trusted contacts, guardian acknowledgement/escalation settings, opt-in live-location sessions, offline emergency resources, voice companion access, and emergency history into one workflow. The drill does not send SMS, place calls, or contact guardians; live location is a separate explicit session and is not silently started by SOS.
- Local emergency history screen with configurable retention of 10, 25, 50, or 100 recent events; lowering the limit removes the oldest local entries first.
- Per-recipient SMS sent and delivery callbacks using Android `PendingIntent` broadcasts, including multipart-message part aggregation.
- Separate statuses for sent-to-carrier and delivered-to-recipient-device; a delivery report is not proof that a person read or acknowledged the message.
- Optional guardian SMS acknowledgements: users can enable exact `SAFE <SOS event ID>` reply matching in Profile & settings. SheSafe matches the event and saved sender number, stores no SMS body, and labels the result unverified. SMS sender numbers can be spoofed; this is not proof of identity or personal safety. See the [guardian SMS protocol and privacy notes](docs/guardian-sms-acknowledgements.md).
- Callback results are persisted locally and refresh the visible history while the app process is active.
- A WorkManager-backed, bounded retry queue retries only SMS parts explicitly reported as failed by Android send callbacks; it retains the original event ID and retries at most twice with a delay. Delivery-report absence alone does not trigger a resend.
- The primary SOS button exposes a descriptive accessibility label explaining that it opens a confirmation step and summarizing the emergency actions; screen-reader users can identify its purpose without relying on the visual HELP/SOS text.
- Guided Safety Companion offers preset check-in topics and optional Android text-to-speech replies. It does not request microphone permission, recognize speech, or trigger SOS by voice.
- Manual SOS now supports a configurable 0–30 second cancellation countdown (0 = immediate); the countdown can be cancelled before any SMS or call begins. Hardware and voice-triggered SOS paths remain immediate.
- Foreground-only shake SOS trigger: three strong accelerometer peaks within 2.5 seconds initiate the existing HELP flow while the activity is resumed. A foreground volume-down shortcut also triggers HELP after five presses within four seconds. Hardware triggers share a 15-second cooldown, and all HELP entry points share a short three-second duplicate-request guard to reduce accidental repeat calls/SMS. It is not active in the background, on the lock screen, or after force-stop; false triggers and missed gestures are possible and it requires physical-device tuning.
- A local readiness panel reports saved-contact count, SMS/call permission state, location permission/provider availability, Android-validated internet connectivity (distinguishing unvalidated and captive-portal networks), cellular hardware and airplane-mode status, and Android-reported battery percentage, including low-battery and power-saver warnings. Unsupported battery readings are shown as unknown rather than misreported as 0%. These are diagnostics, not guarantees of emergency delivery.
- Optional low-battery notifications can be enabled in Profile. Android's low-battery broadcast shows a local warning only while opted in; the battery-okay broadcast clears it. It never sends an SOS or contacts anyone. Notifications still depend on Android notification permission and channel settings.
- Safe Journey supports a locally scheduled arrival check-in reminder with a destination label, bounded ETA input, WorkManager scheduling, an ETA display, and an overdue warning when the scheduled time has passed; the user can check in or cancel in-app. Notification denial or a disabled notification channel does not block saving the journey; notification availability is checked again when saving and by the worker, and the UI explains that the ETA remains visible when a system reminder cannot be shown. Failed WorkManager scheduling rolls back the full active journey record; check-in commits inactive state before best-effort work cancellation. After device reboot or app replacement, the app restores the still-active ETA reminder from encrypted local state; it does not resume tracking or contact anyone. The due notification now includes an “I'm safe” action that checks in without opening the app; its action is bound to the scheduled journey ETA so an old notification cannot clear a newer journey. An optional, per-journey guardian prompt schedules a second notification ten minutes after the due reminder if the journey is still active. It offers a prefilled SMS composer to the saved primary contact; the user must review and tap Send. No SMS is sent automatically, and no response is interpreted as consent. Checking in cancels the delayed prompt.
- Emergency Medical ID supports a local profile for blood group, allergies, conditions, medications, and emergency notes, with an on-screen summary. Medical ID, contacts, emergency history, Safe Journey state, and retry queue data now use AndroidX EncryptedSharedPreferences with an Android Keystore-backed master key.

## Not yet implemented
Background safety monitoring, continuous location tracking, voice owner verification, all 22 UI translations, offline speech recognition, AI companion conversations, fall/vehicle detection, maps, and release QA. Optional guardian invitations and best-effort generic push alerts are implemented in the Firebase feature branch, but require project-owner deployment and physical-device verification before use. See [Firebase setup and verification](docs/FIREBASE_SETUP.md).

## Build
Open this repository in Android Studio. Use JDK 17 and Android SDK 35. Sync Gradle and build the app debug variant. Install on a test phone and use consenting test numbers only. SMS/call behavior requires a telephony-capable device/SIM and permissions. Distribution through Google Play may have additional SMS permission restrictions.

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

## Physical-device QA

A manual checklist covers SOS permission denial and recovery, foreground countdown cancellation, SMS/call/location behavior, evidence-vault privacy, local-data deletion, and TalkBack/device variation. Run and record these cases on physical test devices before release: [Physical-device QA checklist](docs/PHYSICAL_DEVICE_QA_CHECKLIST.md). The checklist is a test plan; it does not imply the cases have passed.

## Automated Android build
GitHub Actions workflow `.github/workflows/shesafe-ci.yml` runs Android unit tests and lint, assembles the phone debug APK, compiles the phone instrumentation APK, and runs Firebase Functions and Firestore security tests. A separate API 35 emulator job runs Android instrumentation tests. Successful phone build outputs are uploaded as workflow artifacts.


## Roadmap and validation boundary

Planned work is being delivered in feature-group commits rather than one change per small task. Remaining candidate areas include missed-journey escalation beyond the existing user-reviewed guardian SMS prompt, foreground/background monitoring within Android limits, periodic location updates, discreet SOS UI, further accessibility and localization, offline text-to-speech voice packs, and broader physical-device QA. The optional guardian prompt, reboot recovery for the local Safe Journey reminder, configurable emergency-history retention, and initial screen-reader labels are already implemented; they are not future roadmap items. Features that initiate messages/calls, collect location, record evidence, or monitor in the background require explicit user controls, permission review, failure-state handling, and physical-device testing before being described as operational.


## Emergency history retention

The Profile screen lets users retain the latest 10, 25, 50, or 100 SOS history events on-device. Reducing the limit deletes the oldest entries first. The default remains 100. This affects local history only and does not change emergency messaging or Safe Journey scheduling.

## Local data deletion controls

The Profile screen provides an explicit delete-all-local-safety-data action. After confirmation, it removes encrypted emergency contacts, emergency history, Medical ID, Safe Journey state, and retained live-location points; deletes encrypted evidence files and interrupted temporary evidence recordings; removes the evidence Keystore key after evidence files are deleted; clears the dedicated legacy `medical_id_local` and `safe_journey` preference stores; then attempts to stop the location session and cancel scheduled Safe Journey notifications. If any required store or evidence file cannot be cleared, the action reports incomplete deletion. This action does not send an alert. SMS retry work already queued will find no matching event record and should exit without resending. Verify deletion, service shutdown and cancellation on a physical device before release.

## Remaining integrations and release workflow

The repository contains working foundations for the following areas, but they are not all production-complete. Track the exact code scope, owner-operated setup, and acceptance checks in [Remaining integrations and release gates](docs/REMAINING_INTEGRATIONS.md). Do not describe a workstream as complete until its listed acceptance checks pass. In particular, Firebase production deployment, licensed map data, and physical-device/SIM validation cannot be supplied by a source-code commit alone. See [Emergency SOS completion plan](docs/EMERGENCY_SOS_COMPLETION_PLAN.md) for the eight remaining release workstreams and their acceptance criteria.


## Google Maps configuration

The Android app includes the Google Maps SDK for Android and Maps Compose. The embedded map is shown only when `MAPS_API_KEY` is configured; destination route planning can still open Google Maps without an embedded-map key.

1. In the Google Cloud project, enable billing and **Maps SDK for Android**.
2. Create an API key and restrict it to Android apps using package name `com.shesafe.app` plus the SHA-1 signing-certificate fingerprints for every build you intend to run (debug and release are different certificates).
3. Under API restrictions, allow only **Maps SDK for Android**. Set quotas and budget alerts.
4. For local builds, copy `local.properties.example` to `local.properties` and replace the placeholder value. This file is git-ignored.
5. For GitHub Actions builds, add a repository Actions secret named `MAPS_API_KEY`. CI passes it to Gradle without writing it into source files. If the secret is absent, CI builds with the map fallback instead.

The Android Maps key is necessarily present in the installed APK, so it must be protected with application/signing-certificate and API restrictions; do not mistake it for a private server credential. Google Maps billing and usage terms apply. SheSafe's locally saved emergency-resource list is separate and does not provide offline Google Maps tiles or offline routing.
