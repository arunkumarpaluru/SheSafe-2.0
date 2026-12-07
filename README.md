# SheSafe 2.0

Offline-first Android personal-safety application.

**Current status:** early development build. The contact manager and carrier-SMS/primary-call workflow are being implemented. This is not an emergency-certified or emergency-ready product. Do not rely on it as your only safety measure.

## Current implemented scope
- Android 11+ app shell with system light/dark theme.
- Local emergency contact list (1–5 contacts) stored on-device.
- Exactly one primary contact.
- HELP workflow attempts a separate carrier SMS for each saved contact and initiates a call to the primary contact only, subject to runtime permissions and device/Android restrictions.
- Emergency event ID and timestamp included in the message.
- Local emergency history screen retaining up to 100 recent events.
- Per-recipient SMS sent and delivery callbacks using Android `PendingIntent` broadcasts, including multipart-message part aggregation.\n- Separate statuses for sent-to-carrier and delivered-to-recipient-device; a delivery report is not proof that a person read or acknowledged the message.\n- Callback results are persisted locally and refresh the visible history while the app process is active.
- A WorkManager-backed, bounded retry queue retries only SMS parts explicitly reported as failed by Android send callbacks; it retains the original event ID and retries at most twice with a delay. Delivery-report absence alone does not trigger a resend.
- Foreground-only shake SOS trigger: three strong accelerometer peaks within 2.5 seconds initiate the existing HELP flow while the activity is resumed. It is not active in the background, on the lock screen, or after force-stop; false triggers and missed gestures are possible and it requires physical-device tuning.
- A local readiness panel reports saved-contact count, SMS/call permission state, location permission/provider availability, internet connectivity, and Android-reported battery percentage. These are diagnostics, not guarantees of emergency delivery.
- Safe Journey supports a locally scheduled arrival check-in reminder with a destination label, bounded ETA input, WorkManager scheduling, and an in-app “I’m safe” cancellation action. The reminder does not send guardian alerts or initiate emergency escalation.
- Emergency Medical ID supports a local profile for blood group, allergies, conditions, medications, and emergency notes, with an on-screen summary. Medical ID, contacts, emergency history, Safe Journey state, and retry queue data now use AndroidX EncryptedSharedPreferences with an Android Keystore-backed master key.

## Not yet implemented
Guardian escalation and automatic missed-check-in messaging, background safety monitoring, boot recovery, fresh location acquisition/tracking, voice owner verification, all 22 UI translations, offline speech, AI companion conversations, fall/vehicle detection, evidence capture, wearables, maps, and release QA. These are planned, not working features.

## Build
Open this repository in Android Studio. Use JDK 17 and Android SDK 35. Sync Gradle and build the app debug variant. Install on a test phone and use consenting test numbers only. SMS/call behavior requires a telephony-capable device/SIM and permissions. Distribution through Google Play may have additional SMS permission restrictions.

## Safety / Android limitations
Carrier SMS needs cellular service and an SMS-capable SIM; internet is not needed for carrier SMS. Android may restrict background execution, calls, microphone/camera access, volume-key interception and reboot restart. Force-stopped apps cannot reliably restart. OEM battery management can interrupt monitoring. Delivery receipts do not prove a person read a message.


## SMS retry behavior and limitations
The retry worker is durable through ordinary process restarts when WorkManager can run. It retries only segments recorded as failed by Android's send callback, with up to two retries. A successful SMS send callback means Android/carrier accepted the segment for sending; it is not proof of delivery or human acknowledgement. A missing delivery receipt does not trigger a retry. Android force-stop, disabled permissions, unavailable telephony service, carrier restrictions, and device shutdown can prevent queued work from running. This retry implementation is source-committed but has not yet been compiled or verified on a physical SIM/device.


## Safe Journey reminder scope
The current Safe Journey module schedules a local notification reminder using WorkManager. Checking in or cancelling clears the active reminder. It does not yet track a route, acquire continuous GPS, notify guardians, or escalate automatically when a reminder is missed. Android notification permission and background scheduling behavior apply; force-stop or device shutdown may delay or prevent execution. This source has not yet been compiled or device-tested.


## Medical ID privacy status
Medical ID fields are stored in app-private SharedPreferences. This is not application-level encryption, and the data is not automatically attached to emergency SMS. Avoid entering highly sensitive information until encrypted storage and a privacy review are implemented. The feature has not yet been compiled or device-tested.


## Local data encryption
The app now uses AndroidX EncryptedSharedPreferences backed by an Android Keystore master key for emergency contacts, event history, retry state, Medical ID, and Safe Journey state. Existing values in the legacy `safety_local` preferences file are copied into the encrypted preferences and cleared only after the encrypted write commits. Data in older separate Medical ID/Safe Journey preference files is not yet migrated. If Keystore-backed encryption cannot initialize, the app does not intentionally fall back to plaintext storage; this failure mode still needs device testing and recovery UX.

## Automated Android build
GitHub Actions workflow `.github/workflows/android-build.yml` runs `assembleDebug` on pushes and pull requests and stores the debug APK as a workflow artifact when the build succeeds. This workflow has been committed but has not yet been observed completing successfully.
