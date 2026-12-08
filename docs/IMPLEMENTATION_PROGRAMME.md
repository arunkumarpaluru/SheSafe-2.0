# SheSafe 2.0 — Full product implementation programme

This is the shared implementation scope for the complete app. Work is organized across parallel workstreams; individual commits are integration increments, not a reduction of product scope.

## Product requirements and implementation tracks

| Workstream | Scope | Current verified state |
|---|---|---|
| Emergency core | HELP flow, 1–5 contacts, exactly one primary, SMS to every contact, call primary only, unique event ID | Basic foreground flow exists; Android/device validation pending |
| Messaging reliability | Per-recipient send/delivery callbacks, multipart aggregation, bounded retry queue, duplicate prevention, network/SIM readiness | Callback receiver, local status persistence, and bounded retry worker committed; SIM/device validation pending |
| Location | Permission-aware fresh location, cached last-known fallback, accuracy/timestamp, location updates, last-known SMS labeling, tracking stop controls | Cached last-known location only |
| Safety journeys | Safe Journey, ETA/check-ins, missed check-in escalation, unusual route/location-loss alerts, safe zones | Local ETA reminder and in-app check-in/cancel exist; due notification has ETA-bound one-tap check-in; optional second-stage guardian prompt runs ten minutes after the due reminder if still active and opens an SMS composer to the primary contact, requiring explicit user review/send; automatic messaging, acknowledgement tracking, and location tracking remain unimplemented |
| Background execution | WorkManager scheduling, permitted foreground service, notification, reboot recovery where allowed, force-stop/OEM limitation handling | Not implemented |
| Trigger engine | In-app HELP, configurable countdown triggers, shake/fall/vehicle heuristics, Bluetooth SOS, widgets/tiles, secret PIN/pattern, volume/power triggers only where OS permits | Manual SOS countdown (0–30 seconds) added; foreground shake and volume triggers exist; broader trigger coverage remains planned |
| Voice safety | Local phrase detection, owner voice enrollment/verification, anti-replay mitigations, hands-free commands, explicit microphone status | Not implemented |
| AI Safety Companion | Clearly disclosed simulated companion, scenario modes, multilingual interaction, local speech/TTS where supported, quick-exit and HELP | Not implemented |
| Language and accessibility | UI localization for all 22 Eighth Schedule languages, Urdu RTL, persisted language selection, accessible touch/contrast/text | English UI only |
| Guardian and escalation | Guardian mode, two-way human acknowledgement, escalation policy, safe-arrival notices | Opt-in delayed missed-journey prompt runs ten minutes after the due reminder and opens a prefilled SMS composer to the primary contact; no automatic send or acknowledgement tracking |
| Medical and evidence | Medical ID, consent-gated encrypted local evidence, retention/deletion controls | Not implemented |
| Safety utilities | Siren/flashlight, fake call, battery/network/GPS readiness, offline safe-place cache/map, readiness test | Not implemented |
| Privacy and security | Data minimization, encrypted storage, permission rationale, consent, local retention and deletion, threat review | Basic SharedPreferences only; encryption not implemented |
| QA and release | Unit/instrumentation tests, lint/build, real-device matrix, SIM/carrier tests, Play policy review, signed APK/AAB | No build or device test verified |

## Integration rules

1. Emergency actions must be independent per contact: one SMS failure cannot block other recipients.
2. HELP initiated directly by the user is immediate; suspected-danger triggers use a configurable cancellation countdown.
3. A carrier send result, carrier delivery report, and human acknowledgement are three distinct states.
4. Retry only recipients/message parts that have not been confirmed sent; retain the original event ID and use bounded backoff. Never blindly resend a full event.
5. GPS failure, missing internet, or a failed phone call must not block SMS submission.
6. Call only the designated primary contact.
7. Background behavior must use supported Android APIs. No promise of operation after force-stop, power-off, or OEM process termination.
8. Voice, location, camera, microphone, evidence, and guardian features require explicit permissions and clear user controls.
9. The AI companion must identify itself as simulated, never as a real person or real phone call.
10. UI translation coverage and offline speech-model availability are tracked separately; do not claim offline speech in a language without verified model/device support.

## Delivery policy

Implement and integrate across workstreams in coordinated batches, commit source to the connected GitHub repository, and keep this matrix current. A source commit is not a successful build. APK release requires a reproducible Android build and test evidence; real emergency behavior requires consenting device/SIM testing. Features that Android, carrier, hardware, or Play policy does not permit must be labeled as unavailable or best-effort rather than represented as guaranteed.
