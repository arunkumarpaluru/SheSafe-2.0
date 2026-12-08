# SheSafe 2.0 — Comprehensive review and delivery plan

**Review basis:** repository default branch `main`, Android source and project documentation inspected on 8 December 2026. This is a source/configuration review, not a physical-device security certification or emergency-service reliability assessment.

## Executive summary

SheSafe 2.0 is an offline-first Android safety application with a meaningful implemented baseline: SOS confirmation/countdown, contact fan-out, primary-contact calling, SMS status/retry, validated location snapshots, Safe Journey reminders, encrypted local records, Medical ID, evidence capture, BLE discovery, local location sessions, and readiness diagnostics.

The repository itself correctly describes the product as an early development build and explicitly warns that it is not emergency-certified or emergency-ready. Keep that limitation visible in every release channel until the device/carrier validation programme is complete.

## CI baseline observed

- An earlier Android Actions run failed during Android resource linking because the locale configuration resource was missing at that commit.
- A later run passed unit tests, Android lint, and debug APK assembly; its instrumentation APK compilation was still in progress at the time of this review.
- The baseline repository workflow compiled the instrumentation APK but did not execute tests. The emulator-instrumentation branch adds a separate API 35 Android Emulator job that runs connectedDebugAndroidTest and uploads test reports.
- CI success is necessary, but it does not validate SMS delivery, carrier calling, foreground-service behavior, camera/microphone lifecycle, BLE accessories, reboot recovery, or OEM battery restrictions.

## Findings and changes in this branch

### P0 — Complete local-data deletion

The existing delete-all operation removed core encrypted preferences and legacy Medical ID/Safe Journey stores, but it did not clear newly introduced live-location history or evidence recordings. This created a mismatch between the user-facing deletion promise and the stored data surface.

This branch:
- Clears live-location points, active-session state, last-fix metadata, and retention preference.
- Requests shutdown of the user-started location session.
- Deletes encrypted evidence files and interrupted temporary audio recordings.
- Removes the evidence AES key only after evidence files are deleted.
- Makes evidence-photo writes atomic through a temporary file and rename.
- Routes photo decryption through the same canonical-path validation used by audio decryption.
- Updates the README and release verification matrix to describe the expanded deletion behavior.

### P1 — Permission and platform-policy review

The manifest declares SMS, calling, foreground/background location, camera, microphone, activity-recognition, Bluetooth, and notification permissions. Each permission must remain tied to a user-visible core feature, requested in context, and accurately disclosed. Re-evaluate whether any permission is no longer required as features evolve; do not keep permissions solely for speculative roadmap items.

Android's current guidance emphasizes permission minimization, in-context requests, transparency, and foreground-first location access. Foreground services must declare the correct service type and satisfy the platform's runtime prerequisites.

The permission center now exposes a separate request action for each runtime permission instead of launching a combined request for unrelated features. SOS continues to request its SMS and calling permissions together only after the user confirms an SOS. Permission-result feedback is scoped to the permissions actually requested, so unrelated requests (for example, camera access) do not generate misleading SMS/call denial messages. The permission snapshot is refreshed whenever the activity resumes, so changes made in Android Settings are reflected when the user returns to SheSafe. Accessibility instrumentation also checks that permission rows expose an explicit granted/not-granted state description. The hosted API 35 emulator repeatedly failed before creating an ADB device. Per the agreed decision to move on rather than retry the unstable runner, the emulator job has been removed from CI; the instrumentation APK is still compiled, but connected UI tests remain unexecuted. Physical-device verification remains necessary.

References:
- https://developer.android.com/quality/privacy-and-security
- https://developer.android.com/privacy-and-security/security-tips
- https://developer.android.com/develop/background-work/services/fgs/declare
- https://developer.android.com/training/permissions/requesting

### P1 — Security and privacy validation

Required physical-device checks:
- Verify encrypted preference migration and behavior when Android Keystore is unavailable or keys are invalidated.
- Verify delete-all removes evidence, temporary audio, location history, notifications, scheduled work, and active collection.
- Verify no plaintext fallback occurs after encryption failures.
- Verify evidence capture stops on lifecycle changes and no temporary plaintext audio remains after interruption/restart.
- Review SMS/call permission disclosures and Google Play policy eligibility before distribution.
- Review third-party dependency versions and update strategy, including the current AndroidX Security Crypto alpha dependency.

### P1 — SOS trigger and accessibility hardening

This branch moves hardware gesture windows and cooldown calculations to Android's monotonic elapsed clock, so wall-clock changes do not extend or shorten gesture timing. The volume-button and shake triggers now pass through a shared policy that requires the full gesture count within its configured time window and an expired cooldown. Completed gestures are cleared even when the cooldown blocks activation, preventing leftover presses/peaks from carrying into a later attempt.

Unit tests cover incomplete gestures, expired windows, cooldown boundaries, and non-monotonic event timestamps. UI instrumentation coverage asserts that the SOS entry point has an explicit accessibility description, that manual SOS opens a confirmation dialog before sending, that the permission center exposes individual request actions, and that emergency-action status is exposed as a polite live announcement. The home screen now keeps a persistent status region visible so cancellation and action-result updates are not confined to transient toasts. Both the explicit Cancel SOS action and system Back dismissal use the same cancellation path, clearing the countdown and updating the accessible status to confirm that no alert was sent. Permission-center rows now expose each permission as a distinct accessible item with an explicit granted/not-granted state, and each request action has a permission-specific label rather than repeating an ambiguous “Request” label. Trusted-contact management actions now include the contact's name in their accessible labels, distinguishing repeated “Make primary” and “Remove” controls when navigating with TalkBack. Each trusted-contact entry also exposes the contact name and phone number with an explicit primary/not-primary state description, making the designated call recipient identifiable without relying on visual styling. Instrumentation assertions cover permission labels and Back dismissal during an active countdown.

### P1 — Emergency-flow reliability

Use consenting test contacts and a controlled test SIM plan:
- No SIM, no service, airplane mode, dual-SIM, denied SMS/call/location permissions.
- Multipart SMS send and delivery callbacks, partial failures, and bounded retry behavior.
- Primary-contact-only call behavior and duplicate-trigger suppression.
- Fresh-location timeout, stale cached location, low-accuracy location, and unavailable providers.
- Manual SOS cancellation countdown and immediate hardware-trigger limitations.
- Notification denial, reboot, force-stop, battery saver, and OEM background restrictions.

Never describe an SMS submission or delivery receipt as proof that a human read or acknowledged the alert.

### P2 — Product capabilities still incomplete

The feature backlog remains the source of truth. Important unfinished work includes:
- Accessory-specific wearable SOS protocol and secure device identity; generic BLE discovery is not an SOS integration.
- Authenticated/incoming guardian acknowledgement; the current manual reply record is unverified.
- Duress-mode discreet behavior and recovery validation.
- Evidence audio playback and retention controls.
- Offline maps and freshness-aware emergency-service directory synchronization.
- Full Compose UI localization and RTL validation.
- Full TalkBack, large-font, contrast, touch-target, and dynamic-announcement audit.
- Broader UI instrumentation execution and physical-device regression coverage.

Do not promote these items to “implemented” based on a screen, permission, or generic Bluetooth connection alone.

## Delivery sequence

1. Merge the privacy-deletion hardening only after its CI checks pass and physical-device deletion tests are completed.
2. Complete permission minimization, disclosure, dependency, Keystore, and data-retention review.
3. Expand automated policy/unit tests and run UI instrumentation on a stable emulator.
4. Validate SOS, SMS, call, location, notifications, reboot, and battery behavior on a documented physical-device matrix.
5. Finish the remaining feature backlog in isolated feature branches with explicit acceptance criteria.
6. Complete accessibility, localization, signing, release artifact, and Play policy reviews before any public release.

## Release gate

A release candidate must have passing unit tests, lint, debug and release builds, executed UI tests, a reviewed permission/data-safety declaration, verified data deletion, and physical-device/SIM test evidence. No CI result alone can establish emergency readiness.
