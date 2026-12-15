# Emergency SOS completion plan

## Scope and release boundary

This plan consolidates the eight remaining Emergency SOS release workstreams. It is a tracked implementation and verification plan, not a claim that external setup or physical-device tests have passed. SheSafe is an offline-first safety aid, not an emergency-certified service. Keep independent emergency contact methods available.

Core SOS must remain independent of Firebase, internet, AI, maps, and optional location sessions. A commit can add code and tests, but cannot truthfully complete carrier/SIM testing, owner-controlled cloud deployment, licensing, or Play policy approval.

## Eight workstreams

### 1. Smart SOS escalation
**Present:** opt-in delayed WorkManager prompt; a prefilled SMS composer; explicit user review/send; acknowledgement cancellation; opt-out cancellation; a final event/opt-in re-read before notification; optional WorkManager enqueue failures are contained so they do not propagate into SOS dispatch; backup selection skips blank entries and never falls back to the primary contact.

**Remaining:** the final read-to-notification interval is not an atomic transaction with incoming acknowledgement or settings changes. Verify acknowledgement-vs-worker races, notification cancellation, and WorkManager failure behavior across supported Android versions. The regression test covers backup selection; it does not replace device-level worker tests.

**Acceptance:** no duplicate prompt; no prompt after a qualifying acknowledgement or opt-out; no automatic SMS; no second recipient alert when the original event is missing or invalid; a missing second contact does not prevent using a later saved backup; scheduling failure never blocks primary SOS SMS/call.

### 2. Firebase guardian network
**Present:** verified-account invitation and acceptance, revocation, callable Functions, Firestore rules/indexes, App Check enforcement, generic FCM outbox, and CI emulator tests.

**Owner actions:** configure Firebase Authentication and email templates, Firestore, App Check/Play Integrity, Cloud Messaging, Crashlytics, billing and budgets; review and deploy rules/indexes/Functions.

**Acceptance:** two independent verified accounts complete invite/accept/revoke/re-invite; physical devices receive foreground/background generic pushes; token rotation/removal and offline/permission-denied behavior are recorded. Push is supplementary and never blocks SOS.

### 3. Physical-device SOS validation
**Present:** automated unit tests, lint, APK assembly, instrumentation APK compilation, and an API 35 emulator workflow.

**Remaining:** test actual supported phones and consenting test SIMs/carriers. Emulator success is not carrier validation.

**Acceptance:** record device/OEM, Android/API, security patch, SIM/carrier, permissions, test contact consent, date, app SHA and result. Verify SMS to all saved contacts, call to exactly one primary, denied-permission behavior, callback statuses, multipart messages, bounded retries, countdown cancellation, duplicate guard, stale location handling, and reboot/force-stop limitations. Never test against emergency-service numbers.

### 4. Accessibility and lifecycle QA
**Present:** accessible labels/state descriptions and live status announcements on key SOS, trusted-contact, location, evidence and Safe Journey controls.

**Remaining:** complete TalkBack-only and large-text/display-scale runs; test lock-screen, foreground/background transitions, process death, notification denial, battery restrictions, and OEM variations.

**Acceptance:** critical SOS actions remain discoverable; state changes are announced; no countdown or background action is described as running when it has stopped; no permission or notification denial produces a false success state.

### 5. Location-session validation
**Present:** explicitly user-started foreground service, ongoing notification with Stop action, encrypted local point storage, bounded retention, freshness validation before SMS composition, explicit recipient review, deletion control, and synchronized retention writes.

**Remaining:** device-test service start/stop, provider fallback, permission revocation, callback/stop races, retention/corruption behavior, deletion and process lifecycle.

**Acceptance:** no location starts from SOS hub or drill; no coordinates upload; Stop prevents future writes; deletion removes stored points; stale/invalid points cannot be shared as current; SMS is only sent by the user after reviewing recipient and message.

### 6. Offline emergency resources
**Present:** user-maintained local resource directory with bounded validation, optional coordinates, dial/map handoff and explicit stale/unverified warnings.

**Remaining:** select a licensed map/data provider and authoritative local facility source. Offline map tiles, offline routing, authoritative facility imports and update/expiry pipeline are not implemented.

**Acceptance:** document data provenance and license; show source/update timestamp and stale-data warning; verify offline availability, storage limits, update rollback and location permission behavior. Do not present user-entered resources as independently verified.

### 7. Security and privacy review
**Present:** Android Keystore-backed encrypted local preferences, evidence encryption/deletion controls, local Medical ID, local emergency history, and privacy boundaries for guardian alerts.

**Remaining:** independent review of key lifecycle, backup exclusions, migration/error recovery, interrupted evidence writes, deletion completeness, notification/lock-screen exposure, Medical ID exposure and personal-data flows.

**Acceptance:** threat model and data inventory reviewed; verify no plaintext fallback; verify backup/restore and delete-all behavior on devices; inspect app storage; ensure no location, medical details or evidence appear in generic guardian push payloads.

### 8. Release and policy readiness
**Present:** Android/Firebase CI workflows, setup documentation, physical-device test plan and documented safety limitations.

**Remaining:** Google Play policy eligibility for SMS/call permissions, privacy disclosures, data-safety declarations, permission rationale, signing/release configuration, production Firebase approval, final QA sign-off and incident/support process.

**Acceptance:** policy review completed before distribution; production secrets and signing material handled outside source; all applicable workstream acceptance evidence attached to the release; no emergency-ready or delivery-guarantee claim.

## Out of scope for core SOS

Generative-AI conversations, continuous/background location tracking, offline maps, wearable integrations, and voice wake-word detection are optional separate products/integrations. They are not prerequisites for the local SMS/call SOS path and must never become dependencies for activation. Do not add a generative-AI provider or collect microphone/location data without a selected provider, explicit consent, threat model, retention policy, cost controls and offline fallback.

## Release decision

Do not mark Emergency SOS production-ready until all applicable acceptance checks are completed and recorded. CI unit tests, lint, APK builds and emulator tests are necessary but do not replace carrier/SIM, OEM, privacy, policy or owner-operated Firebase validation.
