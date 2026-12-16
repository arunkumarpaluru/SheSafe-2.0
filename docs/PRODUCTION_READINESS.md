# SheSafe 2.0 production-readiness plan

## Release status

**Not approved for production or emergency reliance.** The app contains substantial local-first functionality, but production readiness requires verified operation on supported physical devices, a deployed and secured Firebase project for cloud features, an owned release-signing identity, privacy/security review, and operational support. A passing build is not a safety certification.

## Implemented source areas and current evidence

| Area | Source present | Automated evidence | Remaining release evidence |
|---|---|---|---|
| SOS, contacts, carrier SMS and call handoff | Yes | Policy/unit coverage | Physical SIM/carrier tests, permission denial, delivery callback behavior |
| SMS status and bounded retry | Yes | Policy/unit coverage | Duplicate/retry behavior under real carrier failures |
| Hardware SOS gestures | Yes | Trigger policy tests | Per-device tuning, false-positive/negative measurement |
| Safety readiness | Yes | Policy/unit coverage | Device/OEM accuracy and unavailable-sensor behavior |
| Safe Journey ETA reminders | Yes | Scheduling/recovery policy tests | Reboot, Doze, notification denial, OEM battery management |
| Medical ID and local encrypted data | Yes | Partial | Keystore migration/failure recovery and privacy review |
| Evidence capture/vault | Yes | Instrumentation tests | Camera/microphone permission lifecycle, storage pressure and recovery |
| Safety Companion | Preset guidance and Android TTS | Policy and Compose tests | Accessibility, speech-engine availability and locale QA |
| Guardian acknowledgement | Android, Functions and Hosting source | Backend tests | Firebase deployment, real-link, replay, expiry and revocation tests |
| Live location sharing | Android, Functions and Hosting source | Backend and viewer tests | Firebase deployment, App Check, background GPS and real guardian device |
| Offline raster maps | Import/display source | Privacy/delete instrumentation | Licensed MBTiles supply, device performance and storage tests |
| Route history / GPX | Yes | Policy tests | Import/export interoperability and privacy checks |
| Localization | Resource sets exist | Language policy tests | Translation review, layout and accessibility QA for every supported locale |

## Implemented features with explicit limitations

The following capabilities have source code and automated policy/unit coverage, but are not production-certified:

- **Offline speech input:** opt-in local transcription on Android 12+ using the device's on-device recognizer. Actual availability depends on OEM recognizer support and an installed offline language model. It is not voice authentication and cannot trigger SOS.
- **AI safety companion:** optional text-only conversation requiring per-message consent and a deployed Firebase callable with App Check, Authentication, a server-side OpenAI secret, billing controls and provider/privacy review. It is not an emergency dispatcher and cannot access contacts, location, Medical ID, evidence or SOS state.
- **Fall prompt:** experimental foreground-only motion heuristic. It may miss falls or prompt during ordinary activity. It stops sensor monitoring when the Safety Tools screen/app is no longer resumed, asks the user to check their condition, and never sends SOS automatically. Vehicle crash detection is not implemented.
- **Offline road routing:** shortest-path search over a user-imported, licensed GeoJSON road graph. No map data is bundled. The graph does not model one-way or turn restrictions, access rules, traffic, closures, travel modes or turn-by-turn navigation.
- **Encrypted backup:** manual passphrase-encrypted export/import using PBKDF2-HMAC-SHA256 and AES-256-GCM. It is not automatic cloud backup. Evidence files bound to the device Keystore, offline map packages, active guardian sessions/tokens, location fixes, upload state and Android permissions are excluded.

The following remain out of scope until separately designed and validated:
- Automatic guardian messaging without user review.
- Guaranteed background safety monitoring or guaranteed SMS/call/location delivery.
- Voice owner verification and AI voice conversations.
- Vehicle crash detection or automatic SOS based on motion sensors.
- Turn-by-turn navigation and bundled road/map datasets.
- Automatic cloud backup of safety data or evidence.
- Any claim that the app is emergency-certified or a substitute for emergency services.

## Required production gates

### 1. Build and supply-chain
- [ ] CI passes backend tests, Android unit tests, lint, APK assembly and API 35 instrumentation tests.
- [ ] Release keystore is controlled by the owner, backed up securely and never committed.
- [ ] Firebase Android configuration matches `com.shesafe.app`.
- [ ] Signed APK passes `apksigner verify --verbose`; certificate fingerprint is recorded and matches Firebase App Check.
- [ ] Version code/name, privacy policy URL, Play listing, target SDK and Play policy declarations are reviewed.
- [ ] Dependency and static-analysis review completed; no debug provider, debug token or test endpoints in release.

### 2. Firebase and backend
- [ ] Production Firebase project selected and billing budget/alerts configured.
- [ ] Anonymous Auth enabled; Firestore rules deployed and verified deny-by-default.
- [ ] Functions, Hosting and rules deployed from this repository.
- [ ] App Check Play Integrity verified with the production signing certificate before enforcement.
- [ ] TTL configured for expiring documents; expiry is also enforced in code.
- [ ] Abuse monitoring, rate limits, alerting, logs and incident response documented.
- [ ] End-to-end create/update/stop/revoke/expire tests completed with two real devices.
- [ ] Guardian links tested for malformed token, replay, expiry, revocation, stale location, no fix, network loss and concurrent requests.

### 3. Physical-device safety matrix
Test each supported Android version and at least representative Pixel and major OEM devices:
- [ ] SIM absent, no service, airplane mode, weak signal, dual SIM and SMS-only failure.
- [ ] SEND_SMS allowed, denied, restricted by installer, and fallback composer path.
- [ ] CALL_PHONE allowed/denied and call handoff behavior.
- [ ] Fresh GPS, coarse-only, denied, disabled provider, stale cache and poor accuracy.
- [ ] Notifications allowed/denied/channel disabled; exact alarm/WorkManager/Doze behavior as applicable.
- [ ] Background/foreground transitions, screen lock, process death, reboot, app update and force-stop limitations.
- [ ] Shake/volume gestures false positives, false negatives, cooldown and cancellation.
- [ ] SMS sent callback, delivery report, multipart failure, retry, duplicate suppression and queued-work cancellation.
- [ ] Evidence capture permission denial, interrupted write, low storage, encryption/decryption and delete.
- [ ] Keystore invalidation, restore/migration, app data clear and delete-all behavior.
- [ ] Accessibility with TalkBack, large fonts, display scaling and localization.
- [ ] Heat, battery consumption, location frequency and data usage under realistic journeys.

### 4. Privacy, legal and operational
- [ ] Data inventory, purpose limitation, retention and deletion policy approved.
- [ ] Privacy policy and consent text match actual permissions, Firebase processing and guardian-link behavior.
- [ ] Threat model and independent security review completed.
- [ ] Data breach/abuse response and user support contact established.
- [ ] Emergency-service disclaimers and country-specific contact workflows reviewed.
- [ ] No claim of emergency certification, guaranteed delivery or guaranteed monitoring unless independently substantiated.

## Owner-provided prerequisites

The repository cannot manufacture or infer these:
1. Firebase project and `google-services.json`.
2. Release keystore and passwords.
3. Firebase billing, App Check Play Integrity registration, and deployment authorization.
4. Supported-device list, test SIMs/numbers and consent from physical testers.
5. Approved privacy policy, support contact and distribution credentials.

The CI workflow now refuses to produce a **signed** release unless Firebase Android configuration and all four signing secrets are supplied. It validates the Firebase package, keystore alias and resulting APK signature. An unsigned artifact remains available for development/testing only.

## Completion definition

Production readiness is achieved only when all applicable gates above have evidence attached to a release candidate, all critical/high defects are closed, cloud services are deployed and monitored, and physical-device tests pass. Until then, describe the app as a development build and do not rely on it as the sole safety measure.
