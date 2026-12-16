# SheSafe all-feature validation plan

This checklist separates automated policy/unit coverage from tests that require a real Android device, configured Firebase project, or trusted test contacts. A green CI run is not proof that emergency delivery works on every carrier or device.

## Automated CI coverage

- [ ] SOS activation, emergency contact selection, SMS retry/status and permission policy tests.
- [ ] Safe Journey reminder, recovery and notification policy tests.
- [ ] Location freshness, cached-location and network/offline readiness policy tests.
- [ ] Guardian acknowledgement, revocation retry and retention policy tests.
- [ ] Firebase Functions syntax/configuration validation and Node test suite.
- [ ] Complete Android unit test suite, Android lint, debug APK and instrumentation APK compilation.
- [ ] Android emulator instrumentation tests.
- [ ] Repository history secret scan and credential-ignore checks.

## Device and backend acceptance tests (manual / controlled test environment)

### SOS messaging and calling
- [ ] Grant and deny SMS, phone and location permissions; verify clear recovery guidance.
- [ ] Verify selected recipients, message contents and location freshness before dispatch.
- [ ] Verify retry limits, duplicate-send prevention, delivery failure state and cancellation.
- [ ] Exercise call handoff on a physical device with a test number; never call public emergency services during testing.

### Safe Journey
- [ ] Start a journey, set/change destination and verify persisted state after process restart.
- [ ] Verify reminder scheduling, notification permission denial and overdue journey recovery.
- [ ] Verify completion/cancellation removes pending reminders and stale notifications.

### Live location
- [ ] Verify foreground/background location permission transitions and approximate-location handling.
- [ ] Verify updates, stale fixes, revoked permissions, network loss/recovery and sharing stop.
- [ ] Verify guardian access is scoped, revocable and expires according to the configured policy.

### Offline-first behavior
- [ ] Exercise SOS preparation, emergency contacts, safety resources and journey state with airplane mode enabled.
- [ ] Verify queued work is bounded, deduplicated and only retried when connectivity returns.
- [ ] Verify the UI clearly distinguishes locally saved, queued, sent and confirmed states.

### Guardian and Firebase
- [ ] Run Functions tests against Firebase Emulator Suite with non-production test data.
- [ ] Verify authentication/authorization rules for owner, guardian, revoked guardian and unauthenticated callers.
- [ ] Verify revocation under transient network failure and confirm access is denied server-side.
- [ ] Confirm no secrets, service-account keys, signing keys or local Firebase configuration are committed.

## Release gate

Do not treat CI success as emergency-service certification. Before any real-world pilot, complete physical-device/carrier testing, Firebase rules and emulator validation, privacy/security review, and an explicit operational safety review. Keep an independent emergency-contact method available during testing.
