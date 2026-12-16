# Firebase live location setup

This repository contains Firebase-backed source code for time-limited SOS and Safe Journey location sharing. Source code is not a deployed service; complete the owner-controlled setup and physical-device validation below before enabling production use.

## Firebase project setup required

1. Create a Firebase project in the intended production region and register the Android app with package name `com.shesafe.app`.
2. Download the Android `google-services.json`. For local development, place it at `app/google-services.json`. Do not add Admin SDK service-account credentials to the app or repository.
3. Enable Firebase Authentication's Anonymous sign-in provider. This is an invisible device identity; the app has no user-facing login or registration screen.
4. Create Cloud Firestore.
5. Install Firebase CLI, authenticate, select the intended project, and deploy:
   `firebase deploy --only functions,firestore:rules,hosting`
6. Confirm the billing/plan requirements for Cloud Functions, configure budget alerts, and assign least-privilege IAM roles.
7. Configure Firestore TTL policies for `expiresAt` in `locationSessions` and `locationShareTokens`. TTL deletion is asynchronous; server-side expiry checks remain authoritative.
8. Register the Android app in Firebase App Check, enable Play Integrity, and register the release signing-certificate SHA-256 fingerprint. Do not enforce App Check until valid tokens are verified from the release-signed app and trusted development builds.
9. Register the guardian web client and test the hosted viewer and acknowledgement pages using real deployed HTTPS URLs.
10. Configure monitoring and alerting for callable errors, HTTP 5xx responses, abuse/rate-limit events, function latency, and unexpected billing.

## CI release configuration

The Android workflow accepts these protected GitHub Actions repository secrets:

- `FIREBASE_ANDROID_CONFIG_BASE64`: base64-encoded contents of the production Android `google-services.json`. It is decoded only on the ephemeral runner to `app/google-services.json` and checked for package `com.shesafe.app`.
- `ANDROID_KEYSTORE_BASE64`: base64-encoded release keystore (JKS or PKCS12).
- `ANDROID_KEYSTORE_PASSWORD`: keystore password.
- `ANDROID_KEY_ALIAS`: signing key alias.
- `ANDROID_KEY_PASSWORD`: signing key password.

A signed release is refused if Firebase configuration is absent or if only some signing secrets are set. If no signing secrets are configured, CI can still produce an unsigned testing APK; it must not be distributed. When signing is configured, CI runs `apksigner verify --verbose` before uploading the artifact. The workflow never prints secret values. The keystore and passwords must be generated and retained by the app owner; they are not recoverable from this repository. If an original Play-distributed signing key exists, the owner must confirm key continuity before publishing an update.

## Security model

- The app silently authenticates with an anonymous Firebase identity; users do not create accounts or enter credentials.
- Callable functions create, update and revoke sessions. Ownership is checked server-side.
- Random 256-bit bearer tokens are sent to guardians; only SHA-256 hashes are stored.
- Firestore client rules deny direct reads and writes. Trusted server functions use the Admin SDK.
- Guardian viewer links expire after 5–1440 minutes (default 60) and can be revoked.
- Viewer endpoint returns only the latest point, never route history.
- Viewer responses are marked live, stale, or waiting. A stale fix is not presented as current.
- Stop sharing revokes the session and its tokens.
- Public guardian endpoints accept POSTed JSON, strict 43-character base64url bearer tokens, and small request bodies; responses disable caching and framing.
- Session creation is rate-limited per authenticated owner and location writes are rate-limited. These controls do not replace production abuse monitoring and edge protection.
- Never put service-account JSON, Admin SDK credentials, API secrets, or release-signing keys in the Android app or Git repository.

## Android integration status

Three opt-in entry points are wired in Android source:
- Profile & settings creates a temporary manual-purpose session only after the user enables sharing and starts it. It opens an SMS composer; the user reviews and sends the link.
- Safe Journey has a separate off-by-default live-location switch. If enabled, it creates a JOURNEY session and starts the foreground service. The user shares the link through Android's share sheet. Check-in or cancellation requests server-side revocation.
- SOS has a separate settings opt-in and asks for consent only after local SOS call/SMS actions have been attempted. If confirmed, it creates an SOS session, starts the foreground service, and opens an SMS composer for review.

The foreground service uploads location while Android allows it to run. Android/OEM background limits, force-stop, revoked permissions, network loss and battery optimization can interrupt updates. This feature is not a guaranteed emergency channel.

These source integrations are not proof of a deployed production service. Firebase project setup, deployment, App Check and real-device validation are required before reliance.

## Guardian acknowledgement link

The Android app can request a one-time guardian acknowledgement capability for an SOS event and saved recipient. The callable function creates a 256-bit random token; only its SHA-256 hash is stored. The SMS composer is opened for the user to review and send the link. The static `ack.html` page submits one of three explicit responses; the token is single-use and expires after 12 hours by default. The owner polls an authenticated endpoint. The link proves only that someone with access to the private link responded, not legal identity, SIM ownership or physical presence. Deploy Hosting and Functions together and test revocation, expiry, replay, invalid token and simultaneous submissions.

## App Check enforcement

Owner-authenticated callable endpoints enforce Firebase App Check. Debug builds use the Firebase debug provider and non-debug builds use Play Integrity. Register the debug token only for trusted developer devices; never ship it. Register the exact release signing-certificate fingerprint before enforcing Play Integrity. Public bearer-link HTTP endpoints use high-entropy, expiring capabilities rather than Firebase App Check.

## Production validation still required

- Verify deployed project ID, Hosting URLs, Firestore rules, TTL, billing and App Check enforcement.
- Test session create/update/stop/revoke/expiry, guardian acknowledgement replay protection, permission denial, network loss, process death, reboot and background limits on supported physical devices.
- Verify stale and waiting location states are clear and never imply a current fix.
- Test owner data deletion and remote revocation.
- Complete security review, privacy review, incident response, backup/restore policy and monitoring before public release.
