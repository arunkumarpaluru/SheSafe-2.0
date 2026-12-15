# Remaining integrations and release gates

This document distinguishes repository implementation from external setup and validation. The app is an offline-first safety aid, not an emergency-certified service. Core SOS must remain usable without Firebase, internet, AI, maps, or a wearable.

## Workstream status

| Workstream | Already present in this branch | Remaining code / integration | Release acceptance |
|---|---|---|---|
| Smart SOS escalation | Opt-in delayed WorkManager notification and human-reviewed SMS composer | Acknowledgement now cancels the queued work and visible notification; disabling opt-in cancels queued prompts. Recipient submission-state reconciliation and device-level race testing remain | Verify event state changes, no duplicate prompt, opt-out/cancel, and no automatic SMS on API 26–current devices |
| Firebase guardian network | Auth, callable Functions, Firestore rules/indexes, App Check wiring, generic FCM alert outbox | Owner must configure Auth/templates, Firestore, App Check, Cloud Messaging, billing and budgets; deploy rules/indexes/Functions only after review | Two verified accounts complete invite/accept/revoke; physical-device push/token rotation; rules emulator and Functions CI pass |
| Generative AI companion | Local deterministic self-development coach and offline guidance | Select provider; add consent/privacy notice, server-side proxy, secret storage, rate/cost limits, deletion policy and offline fallback. Never embed provider secrets in APK | Threat-model and privacy review; consent and opt-out tests; key rotation and budget alerts; network failure leaves SOS unaffected |
| Google Maps | Google Maps SDK for Android and Maps Compose view, destination-to-Google-Maps route link, runtime location-permission request, and a clear fallback when no API key is configured | Project owner must create/restrict a Google Maps Android key, enable Maps SDK for Android and billing, then provide the key through ignored local.properties or the GitHub Actions MAPS_API_KEY secret. Offline maps/tiles are not implemented. | Verify key restrictions against debug/release signing certificates, map rendering and location permission behavior on physical devices; confirm billing quotas/budget alerts. |
| Offline emergency resources | User-entered emergency resources cached locally with a self-reported verification date | Select offline map/data provider and licensing; implement tile download, expiry/update and storage limits; source verified facilities from authoritative datasets | Validate licenses, offline routing/coverage, stale-data warnings and location permissions on supported devices |
| Wearable SOS | Wear OS Data Layer request path with phone-side confirmation; BLE scan/connect/service discovery and a documented SheSafe-specific GATT profile | Wear OS message schema now validates UUID, timestamp freshness and replay IDs. The phone asks the user to confirm before starting SOS. This is not cryptographic watch authentication. Other BLE watches work only if their firmware implements the SheSafe GATT profile; Apple Watch requires a separate iOS companion; proprietary devices need vendor APIs | Test on paired Wear OS hardware and every explicitly supported BLE accessory across spoof/replay, disconnect, low battery, background limits and accidental-trigger scenarios; SOS fallback remains available |
| Discreet / duress mode | PIN gate and duress callback/security policy foundations | Define safe threat model and user-visible behavior; avoid promises of invisibility; harden lockout/recovery and emergency-access paths | Instrumented tests plus user safety review; verify SOS remains accessible and no misleading stealth claim |
| Voice SOS | Tap-based voice companion and text-to-speech | Choose push-to-talk or explicitly consented foreground microphone service; disclose microphone/battery behavior; background wake-word requires separate feasibility review | Permission-denial, noise, false-trigger, lock-screen and lifecycle tests; never make AI/voice the only SOS route |
| Evidence vault | Encrypted local evidence storage, audio capture and deletion/retention controls | Audit key lifecycle, export/share, backup exclusions, interrupted writes and recovery semantics; define retention and user-controlled deletion | Instrumented encryption/deletion tests, backup/restore review and device-level storage inspection |
| Medical ID | Encrypted local Medical ID profile and in-app summary | Design lock-screen/emergency access without exposing private data unintentionally; confirm Android/OEM limitations | Test lock-screen behavior and privacy on physical devices; verify no accidental public exposure |
| Safety analytics / journey intelligence | Local SOS history, Safe Journey reminders, cached location and readiness checks | Add transparent opt-in local trend summaries first; any route deviation detection needs explicit location session, thresholds, battery controls and false-positive handling | Unit tests for stale/missing location and false alarms; opt-in/opt-out and retention tests; device background-location testing |

## Required owner inputs

These are genuine integration blockers, not tasks a code-only commit can truthfully finish:

1. Firebase project owner: configure console services, budget, App Check and approve deployment scope. No production deployment is authorized by this checklist.
2. AI: choose a provider and provision credentials through a server-side secret manager. Do not paste secrets into chat, source files, Gradle properties committed to Git, or the APK.
3. Maps: approve a provider/data license and authoritative local emergency-resource source.
4. Wearables: provide exact make/model, firmware and vendor GATT documentation plus a physical test unit.
5. Device QA: test supported Android versions, SIM/carrier SMS/call behavior, notification permissions, background restrictions, TalkBack and lock-screen Medical ID.

## CI and release sequence

1. Every code change: Android unit tests, lint, debug APK assembly and instrumentation APK compilation.
2. Firebase changes: Functions lint/build/unit tests and Firestore rules emulator tests.
3. Before a release candidate: run connected Android instrumentation tests on API 35 and repeat critical SOS flows on physical devices.
4. Before production Firebase use: complete the owner-operated steps in [Firebase setup and verification](FIREBASE_SETUP.md), review rules and budgets, then deploy only the explicitly approved Firebase resources.
5. Before public release: close every applicable acceptance check above, complete privacy/security review, and verify Google Play policy eligibility for sensitive permissions.

## Safety invariants

- SOS SMS/call initiation must not wait for network, Firebase, AI, maps or wearable discovery.
- No escalation SMS is sent automatically; the user reviews and sends it.
- A carrier delivery report is not proof that a person read or acknowledged a message.
- Sender-number matching is not cryptographic identity verification.
- Cached emergency resources may be stale; users must verify them before relying on them.
- No physical-device, production deployment, provider integration or licensed-data validation is claimed by a Git commit alone.
