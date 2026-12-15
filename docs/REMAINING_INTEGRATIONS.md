# Remaining integrations and release gates

The Emergency SOS work is tracked in [Emergency SOS completion plan](EMERGENCY_SOS_COMPLETION_PLAN.md), which defines eight workstreams, current implementation boundaries and release acceptance criteria. This file retains the broader integration inventory. SheSafe is an offline-first safety aid, not an emergency-certified service.

## Current integration inventory

| Area | Present in this branch | Remaining / acceptance boundary |
|---|---|---|
| Smart SOS escalation | Opt-in delayed WorkManager notification, user-reviewed SMS composer, acknowledgement cancellation, opt-out cleanup resilient to preference-storage failures, and multipart `SAFE {event UUID}` reply parsing recorded as an unverified sender-number match, with manual/incoming acknowledgement writes, primary SOS event updates, SMS callbacks, retry snapshots/claims and history refreshes serialized in-process | Reconcile event/recipient submission state; test worker/acknowledgement races, duplicate suppression and notification cancellation on supported devices. No automatic SMS. |
| Firebase guardian network | Verified-account guardian invitations, acceptance/revocation, callable Functions, Firestore rules/indexes, App Check, generic FCM outbox and emulator tests | Project owner must configure Firebase Console, Play Integrity, email templates, billing/budgets and deploy reviewed rules/indexes/Functions. Verify two accounts, physical FCM delivery, token rotation/removal and offline behavior. |
| Google Maps | Android Maps SDK/Maps Compose foundation, external Google Maps route handoff and no-key fallback | Owner supplies a restricted Android Maps key, enables billing/SDK and sets quotas. Verify debug/release signing fingerprints. Offline tiles/routing are not implemented. |
| Offline emergency resources | User-maintained local resource entries with optional coordinates, dial/map handoff and stale/unverified warning | Choose licensed provider and authoritative facility dataset; offline tiles/routing, provenance, expiry and update pipeline remain unimplemented. |
| Voice companion | Tap-based preset guidance and text-to-speech | No always-listening or background wake-word capability is claimed. Any push-to-talk microphone feature needs explicit consent, permission/lifecycle handling and device tests. |
| Evidence vault | Encrypted local evidence, capture, playback and deletion controls | Complete key lifecycle, backup exclusion, interrupted-write/recovery and physical storage inspection. |
| Medical ID | Encrypted local profile and in-app summary | Validate lock-screen/OEM behavior and prevent unintended exposure. |
| Safety analytics / Safe Journey | Local history, readiness diagnostics, Safe Journey reminder and opt-in location session | Any trend summaries must be transparent and local-first. Route deviation detection requires a separate explicit location consent, thresholds, battery controls and false-positive testing. |
| Wearables | Removed from this branch per project scope | No Wear OS, BLE or watch integration is part of the current app or release plan. |

## Owner-operated inputs

These cannot be completed by a source-code commit alone:

1. Firebase project owner: configure Auth, email templates, Firestore, App Check/Play Integrity, Cloud Messaging, Crashlytics, billing and budgets; approve deployment.
2. Maps/data owner: approve a provider, Android key restrictions, data licensing and authoritative emergency-resource sources.
3. Device QA: supply supported Android phones and consenting test SIMs/recipients; execute the physical-device checklist.
4. Release owner: review Google Play sensitive-permission eligibility, privacy disclosures, signing and data-safety declarations.

## CI and release sequence

1. Every code change: Android unit tests, lint, debug APK assembly and instrumentation APK compilation.
2. Firebase changes: Functions lint/build/unit tests and Firestore Rules Emulator tests.
3. Before release candidate: connected Android instrumentation on API 35 plus physical-device/SIM checks.
4. Before production Firebase use: complete [Firebase setup and verification](FIREBASE_SETUP.md), review rules/budgets and deploy only explicitly approved resources.
5. Before public release: close all applicable acceptance checks, complete security/privacy review and verify Google Play policy eligibility.

## Safety invariants

- SOS SMS/call initiation must not wait for network, Firebase, AI, maps or optional location sessions.
- No escalation SMS is sent automatically; the user reviews and sends it.
- A carrier delivery report is not proof that a person read or acknowledged a message.
- Sender-number matching is not cryptographic identity verification.
- Cached emergency resources may be stale; users must verify them before relying on them.
- No physical-device, production deployment, provider integration or licensed-data validation is claimed by a Git commit alone.
