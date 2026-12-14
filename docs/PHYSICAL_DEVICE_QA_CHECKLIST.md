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

- [ ] Trigger HELP with both SMS and call permissions denied. Verify Android prompts for only the missing critical permissions; no SMS or call is attempted without its permission.
- [ ] Deny SMS but grant call. Verify the call path is available only for the primary contact and no SMS is attempted.
- [ ] Grant SMS but deny call. Verify SMS is attempted for saved contacts and no call is placed.
- [ ] Grant both permissions. Verify the expected SMS and primary-contact call paths are initiated.
- [ ] Deny a permission, open Profile & settings > Permission center, grant it, return to the app, and verify the permission state refreshes.
- [ ] Test Android's permanent-denial / “Don't ask again” behavior. Verify the user can reach the app's system settings and that the app does not imply permission was granted.
- [ ] While the runtime permission dialog is open, trigger SOS again after the duplicate-request cooldown. Verify no second permission request replaces the pending action.
- [ ] Change the saved contacts while the permission dialog is open (where the UI allows it). Verify the latest saved contact list is used when the pending SOS resumes.

## Countdown and lifecycle

- [ ] Set a non-zero manual SOS cancellation countdown. Cancel before it expires; verify no SMS or call is initiated and the UI reports cancellation.
- [ ] Allow a manual countdown to expire while the app remains foregrounded. Verify the SOS flow starts once.
- [ ] During an active countdown, press Home or switch to another app. Verify the countdown is cancelled and no alert is sent.
- [ ] During an active countdown, lock the screen. Verify the countdown is cancelled and no alert is sent.
- [ ] Return to SheSafe after foreground cancellation. Verify no stale countdown resumes and a new manual SOS can be started.
- [ ] Verify immediate (zero-second) manual SOS and hardware-trigger paths retain their intended behavior.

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
