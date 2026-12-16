# SheSafe 2.0 — Feature expansion status

This file distinguishes shipped app behavior from proposed work. UI presence alone does not make a capability complete.

## Current app behavior

| Capability | Current status | What is actually available |
|---|---|---|
| Emergency SOS | Implemented with platform limits | Manual confirmation and configurable cancellation countdown; SMS attempts to saved contacts and call attempt to primary contact |
| Emergency history and SMS status | Implemented | Per-recipient multipart send/delivery callbacks, local event history and bounded retries for parts explicitly reported failed |
| Location in SOS | Implemented | Bounded foreground fresh-fix request, coordinate/timestamp/accuracy validation and validated cached fallback |
| Manual and post-SOS live location | Source integration present | Explicit opt-in, visible foreground service, temporary Firebase guardian link and user-reviewed SMS composer; deployment and physical-device validation pending |
| Evidence capture | Partially implemented | User-started photo/audio capture and encrypted local storage; playback and full review/retention workflows remain |
| Medical ID | Implemented | Encrypted local profile with optional, off-by-default SOS SMS inclusion |
| Safety tools | Implemented with device limits | Local alarm, flashlight control and simulated incoming-call screen |
| Readiness diagnostics | Implemented | Reports selected permission, location, connectivity, cellular hardware and battery state; cannot guarantee emergency delivery |
| Localization | Partial | Bundled English, Hindi and Telugu resources; many screens remain English |
| Accessibility | Partial | Descriptive labels on key SOS, navigation and safety controls; broader TalkBack, large-text, contrast and touch-target audit remains |

## Work requiring external infrastructure or device validation

### Guardian acknowledgement and escalation

Requires event and recipient correlation, authenticated reply handling, consent, anti-spoofing controls, explicit states and a clear timeout/failure model. SMS delivery receipts are not human acknowledgements.

### Live location

Requires Firebase Android configuration, Authentication, Firestore, Functions and Hosting deployment, App Check rollout, short-lived token validation, expiry, revocation, abuse monitoring and physical-device testing. Android background-location behavior remains best effort.

### Evidence management

Requires audio playback, review controls, retention/deletion verification, interruption handling and device testing. Capture must remain user-initiated and visible.

### Localization and accessibility

Requires translation of all user-facing screens, notifications, errors, permission explanations and accessibility labels, plus native-speaker review, RTL checks, TalkBack traversal and large-font testing.

## Release gate

Run unit tests, lint and debug APK assembly. Then test on physical Android devices and real carrier SIMs: SOS send/fallback, SMS callbacks, calls, location accuracy, background/foreground transitions, notification behavior, battery saver, denied permissions, reboot recovery and emergency stop controls. Do not describe the app as emergency-certified or emergency-ready.
