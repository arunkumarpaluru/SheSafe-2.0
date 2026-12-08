# SheSafe 2.0 — Full product implementation programme

This is the implementation baseline for the complete app. Status describes the current source tree; a committed feature is not automatically device-validated or release-ready.

## Product workstreams

| Workstream | Current implementation | Remaining work / validation |
|---|---|---|
| Emergency core | Local 1–5 contact manager with exactly one primary; manual SOS confirmation and configurable 0–30 second countdown; SMS to saved contacts and call attempt to primary; unique event ID | Physical SIM/carrier tests, permission-denial paths, dual-SIM behavior, and real-device call/SMS verification |
| Messaging reliability | Per-recipient multipart SMS sent/delivery callbacks; persisted local status; bounded WorkManager retry for failed parts only, up to two retries | Verify callbacks and retry behavior across Android versions, OEMs, SIM configurations, and process/device restarts |
| Location | Five-second foreground fresh GPS/network request; coordinate, timestamp and accuracy validation; low-accuracy labeling; validated cached-location fallback | Continuous/periodic location tracking is not implemented; test provider timeouts, permission changes and stale fixes on devices |
| Safe Journey | ETA reminder, in-app check-in/cancel, ETA-bound notification check-in action, reboot/app-replacement reminder recovery, optional ten-minute follow-up notification with a prefilled SMS composer requiring user review/send | No route tracking, live location sharing, automatic SMS, or guardian response tracking; verify scheduling, notification denial, reboot and OEM battery restrictions |
| Background execution | WorkManager for bounded SMS retry and Safe Journey reminders; boot/package-replacement recovery for active journey reminder | No continuous monitoring service; Android force-stop, power-off and OEM restrictions remain hard limits |
| Trigger engine | Manual SOS countdown; foreground shake trigger; foreground Volume Up + Volume Down chord held for five seconds trigger; shared duplicate-request guard and hardware cooldown | No background/lock-screen trigger guarantee; test false positives and tune thresholds on physical devices |
| Safety Companion | Guided topic selector with preset scenario responses and optional Android text-to-speech; accessible controls and speech-output status | No microphone permission, speech recognition, wake word, generative AI, or voice-triggered SOS; TTS voice availability and audio routing require physical-device checks |
| Language and accessibility | Language selection for speech features; descriptive screen-reader labels for SOS, feature tiles and navigation icons | App UI remains primarily English; full UI localization, RTL review and broader accessibility audit remain |
| Medical ID | Local blood group, allergies, conditions, medications and notes; encrypted local storage; optional user-enabled inclusion in SOS SMS | Medical field labels in SMS remain English; test encryption migration/failure and deletion on devices |
| Safety utilities | Repeating alarm, camera-flash control, simulated incoming-call screen, readiness diagnostics and optional low-battery notification | Device hardware/permission testing; readiness indicators cannot guarantee carrier or emergency-service reachability |
| Privacy and security | Android Keystore-backed encrypted preferences for core safety records; configurable local history retention; delete-all-local-safety-data action | Legacy Medical ID/Safe Journey stores are cleared by deletion but not migrated; complete threat review, migration strategy and device validation remain |
| QA and release | GitHub Actions runs Android unit tests, lint, debug APK assembly and a instrumentation test APK compilation; hosted emulator execution is currently excluded because Android system startup is unstable in that runner | Physical-device/SIM matrix, real speech input/output validation, release build/signing, Play policy review and release acceptance remain |

## Integration and safety rules

1. SMS submission to one contact must not prevent attempts to other saved contacts.
2. A direct user SOS follows the configured confirmation/countdown flow; hardware and voice triggers currently dispatch immediately.
3. Carrier send status and carrier delivery status must not be described as proof that a person read an alert.
4. Retry only message parts explicitly reported failed by Android callbacks; preserve the event ID and use bounded retries.
5. Missing GPS or internet must not block the carrier-SMS attempt.
6. Call only the configured primary contact.
7. Use supported Android background APIs and describe best-effort behavior honestly. Do not promise operation after force-stop or power-off.
8. Microphone, location, camera, notification and SMS/call permissions require clear rationale and user control.
9. The voice companion is a preset-response utility, not a real person or a generative AI service.
10. Speech locale selection, installed speech models, and translated UI are separate capabilities; never claim one based on another.

## Delivery and release policy

Implement in coherent feature groups, add focused tests for policy/business logic, and update this matrix with each meaningful milestone. A source commit is not a successful build. A successful CI build is not proof of carrier behavior or emergency readiness. Release requires reproducible build evidence, device/SIM testing with consenting test numbers, privacy/security review, and documented limitations. Features unsupported by Android, hardware, carrier, or distribution policy must be labeled unavailable or best-effort.
