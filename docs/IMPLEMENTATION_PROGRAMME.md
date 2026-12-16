# SheSafe 2.0 — Product implementation programme

Status describes the current source tree; a committed feature is not automatically device-validated or release-ready.

## Product workstreams

| Workstream | Current implementation | Remaining work / validation |
|---|---|---|
| Emergency core | Local 1–5 contact manager with exactly one primary; manual SOS confirmation and configurable 0–30 second countdown; SMS attempts to saved contacts and call attempt to primary | Physical SIM/carrier tests, permission-denial paths, dual-SIM behavior and real-device call/SMS verification |
| Messaging reliability | Per-recipient multipart SMS sent/delivery callbacks; persisted local status; bounded WorkManager retry for failed parts only | Verify callbacks and retry behavior across Android versions, OEMs, SIM configurations and process/device restarts |
| SOS location | Five-second foreground fresh GPS/network request; coordinate, timestamp and accuracy validation; low-accuracy labeling; validated cached-location fallback | Test provider timeouts, permission changes and stale fixes on devices |
| Guardian live location | Opt-in manual and post-SOS sessions; temporary bearer link; visible foreground service; server-side expiry and revocation code | Firebase deployment, App Check, guardian viewer validation, expiry/revocation, network-loss and background restriction testing |
| Evidence capture | User-started photo/audio capture and encrypted local storage | Audio playback, review, retention, deletion and physical-device verification |
| Trigger engine | Manual SOS countdown; foreground shake trigger; foreground volume-button gestures; duplicate-request guard and hardware cooldown | No background/lock-screen trigger guarantee; test false positives and tune thresholds on physical devices |
| Medical ID | Local blood group, allergies, conditions, medications and notes; encrypted local storage; optional user-enabled inclusion in SOS SMS | Test encryption migration/failure and deletion on devices |
| Safety utilities | Repeating alarm, camera-flash control, simulated incoming-call screen, readiness diagnostics and optional low-battery notification | Device hardware/permission testing; readiness indicators cannot guarantee carrier or emergency-service reachability |
| Language and accessibility | English/Hindi/Telugu resources; descriptive screen-reader labels for SOS, feature tiles and navigation icons | Full UI localization, RTL review and broader accessibility audit remain |
| Privacy and security | Android Keystore-backed encrypted preferences; configurable local history retention; delete-all-local-safety-data action | Complete threat review, legacy migration strategy, remote-share revocation and device validation |
| QA and release | GitHub Actions runs Android unit tests, lint, debug APK assembly and instrumentation APK compilation | Physical-device/SIM matrix, instrumentation execution, release build/signing, Play policy review and release acceptance |

## Integration and safety rules

1. SMS submission to one contact must not prevent attempts to other saved contacts.
2. A direct user SOS follows the configured confirmation/countdown flow; hardware triggers currently dispatch immediately.
3. Carrier send status and carrier delivery status must not be described as proof that a person read a message.
4. Retry only message parts explicitly reported failed by Android callbacks; preserve the event ID and use bounded retries.
5. Missing GPS or internet must not block the carrier-SMS attempt.
6. Call only the configured primary contact.
7. Use supported Android background APIs and describe best-effort behavior honestly. Do not promise operation after force-stop or power-off.
8. Microphone, location, camera, notification and SMS/call permissions require clear rationale and user control.
9. Guardian location links must be temporary, revocable and user-initiated; a map link is not guaranteed tracking.

## Delivery and release policy

Implement in coherent feature groups, add focused tests for policy/business logic, and update this matrix with each meaningful milestone. A source commit is not a successful build. A successful CI build is not proof of carrier behavior or emergency readiness. Release requires reproducible build evidence, device/SIM testing with consenting test numbers, privacy/security review and documented limitations.
