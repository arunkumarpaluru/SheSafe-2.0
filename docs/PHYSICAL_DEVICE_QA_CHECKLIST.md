# Physical-device QA checklist

This checklist is for manual verification on supported Android phones. It is a test plan, not evidence that a test has passed. Record the device model, Android version, app commit, SIM/carrier, date, result, and issue link for each run. Use consenting test contacts and a non-production test SIM. Never test emergency calling or messaging against an actual emergency service.

## Test setup

- [ ] Install the debug APK from the exact commit under test; record its commit SHA.
- [ ] Record phone model, Android version/API level, security patch, SIM/carrier, and whether the device has active cellular service.
- [ ] Add two consenting test contacts with exactly one marked primary.
- [ ] Confirm the test phone can place a normal call and send a normal SMS outside SheSafe.
- [ ] Ensure test recipients know that test messages/calls are coming and how to report receipt.
- [ ] Start with app permissions denied, then repeat relevant cases with permissions granted.

## SOS permission and recovery

- [ ] With SMS and call permissions denied, trigger HELP. Verify the app does not open a runtime-permission dialog, does not attempt the denied action, and clearly reports the skipped action.
- [ ] Deny SMS but grant call. Verify the call path is attempted only for the primary contact and no SMS is attempted.
- [ ] Grant SMS but deny call. Verify SMS is attempted for saved contacts and no call is placed.
- [ ] Grant both permissions. Verify the expected SMS and primary-contact call paths are initiated.
- [ ] Open Profile & settings > Permission center, grant each required permission through Android settings/runtime controls, return to the app, and verify the permission state refreshes.
- [ ] Revoke a previously granted permission in Android system settings. Return to SheSafe and verify the readiness panel reports the current denied state.
- [ ] Verify SOS activation never waits for a permission prompt or location fix; an unavailable optional location must not block permitted SMS/call actions.
- [ ] Verify a repeated HELP action during the duplicate-request cooldown does not initiate duplicate SMS/call attempts.
- [ ] Change the saved contacts, then trigger HELP. Verify the latest saved contact list and exactly one primary contact are used.

## Countdown and lifecycle

- [ ] Set a non-zero manual SOS cancellation countdown. Cancel before it expires; verify no SMS or call is initiated and the UI reports cancellation.
- [ ] Allow a manual countdown to expire while the app remains foregrounded. Verify the SOS flow starts once.
- [ ] During an active countdown, press Home or switch to another app. Verify the countdown is cancelled and no alert is sent.
- [ ] During an active countdown, lock the screen. Verify the countdown is cancelled and no alert is sent.
- [ ] Return to SheSafe after foreground cancellation. Verify no stale countdown resumes and a new manual SOS can be started.
- [ ] Verify immediate (zero-second) manual SOS and hardware-trigger paths retain their intended behavior.

## Unified Emergency SOS workflow

- [ ] Open the Emergency SOS destination and verify the HELP confirmation, readiness check, emergency drill, trusted contacts, guardian settings, location session, offline resources, and emergency history are reachable.
- [ ] Run the emergency drill. Verify it is explicitly labelled as a local simulation and sends no SMS, places no call, starts no location session, and creates no real guardian alert.
- [ ] Review readiness with zero contacts, one contact, and a valid primary contact. Verify the displayed setup state changes accurately.
- [ ] Start live location sharing only through its explicit control. Verify the active state is visible and stopping the session ends sharing.
- [ ] Verify opening the SOS hub or running the drill does not silently start live location sharing.

## Smart SOS escalation

- [ ] Enable Smart SOS escalation and trigger a test SOS with at least two consenting test contacts. Verify no escalation prompt appears before the configured five-minute delay.
- [ ] Record a guardian response in-app before the delay expires. Verify the queued work and any visible escalation notification are cancelled.
- [ ] Receive a matching incoming SAFE event-ID SMS without manually reviewing it. Verify it is labelled unverified and does not suppress the follow-up reminder.
- [ ] Disable Smart SOS escalation while a reminder is queued. Verify queued work and visible reminders are cancelled and no later prompt appears.
- [ ] With a test event containing a blank/missing second recipient and a valid later backup contact, verify the first available backup is selected and the primary contact is never selected as the backup.
- [ ] Verify a deleted event, malformed event history, or missing backup contact produces no escalation notification.
- [ ] Simulate notification permission denial and WorkManager initialization/enqueue failure where practical. Verify the primary SOS SMS/call path remains unaffected and no success state claims a reminder was scheduled.
- [ ] Open the escalation notification and verify it launches a prefilled SMS composer. Confirm no SMS is sent until the user reviews and taps Send.

## SMS, call, and location

- [ ] With consenting test numbers, verify separate SMS submissions for each saved contact and a call attempt to the primary contact only.
- [ ] Verify UI/history distinguishes SMS submitted/sent-to-carrier from delivered-to-recipient-device; do not interpret a delivery report as proof of reading.
- [ ] Use a multipart SMS test message if available. Verify part status aggregation and that failed-send retries do not resend parts already accepted.
- [ ] Verify a missing delivery receipt alone does not schedule an SMS retry.
- [ ] Disable cellular service or use a controlled test condition to observe failure handling; verify retries remain bounded and status is not falsely reported as delivered.
- [ ] Test with location permission denied, location services disabled, and location available. Verify SMS/call behavior is not blocked by optional location and unavailable location is labelled honestly.
- [ ] Verify a fresh location is preferred when valid, and stale/invalid cached coordinates are not presented as current.
- [ ] Verify the event history reflects actual callback outcomes after the app returns to the foreground.

## Evidence Vault and local privacy

- [ ] Capture a test photo and audio item. Verify saved evidence can be listed and opened from the vault.
- [ ] Play saved audio, stop playback, navigate away, and delete the item. Verify playback stops when expected.
- [ ] Verify audio playback does not create a plaintext media file in shared storage or an app-visible temporary location.
- [ ] Delete one item and then clear all evidence. Verify deleted items no longer appear or play.
- [ ] Force-stop or interrupt an evidence save in a controlled test. Reopen the vault and verify incomplete temporary files are cleaned up without deleting valid evidence.
- [ ] Exercise delete-all-local-safety-data. Verify the app reports incomplete deletion if a required store cannot be cleared; otherwise verify local records, evidence, and scheduled local reminders are removed.

## Accessibility and device variation

- [ ] Navigate SOS, permission center, trusted contacts, countdown, and status messages using TalkBack only.
- [ ] Verify control labels and state descriptions communicate purpose, selected state, and cancellation/status changes.
- [ ] Verify text scaling, display scaling, light/dark theme, and portrait/landscape layouts do not hide critical actions or status.
- [ ] Repeat critical flows on at least one additional Android device / OEM if possible; note OEM battery and background restrictions.

## Sign-off

- Device / Android version:
- App commit SHA:
- SIM / carrier:
- Tester / date:
- Passed cases:
- Failed cases and issue links:
- Blockers / release decision:

**Release boundary:** CI unit tests, lint, and APK compilation do not replace this checklist. Do not describe physical-device cases as passed until they have actually been run and recorded. This app is not emergency-certified; retain independent emergency contact methods during testing.
