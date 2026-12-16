# Firebase live location setup

This repository now contains a Firebase backend scaffold for time-limited SOS and Safe Journey location sharing.

## Firebase project setup required

1. Create a Firebase project in the Firebase Console.
2. Register an Android app with package name `com.shesafe.app`.
3. Register the Android app with package name `com.shesafe.app`, download `google-services.json`, and place it at `app/google-services.json`. The Gradle build applies the Google Services plugin only when this file exists. The file contains client app configuration, not an Admin SDK credential; never put service-account keys in the app or repository.
4. Enable Firebase Authentication and the Anonymous sign-in provider for the initial device-owner identity.
5. Create a Cloud Firestore database.
6. Install Firebase CLI, authenticate, select the project, and deploy:
   `firebase deploy --only functions,firestore:rules,hosting`
7. Set billing/plan requirements as shown in Firebase Console. Cloud Functions deployment may require the Blaze plan and a linked billing account. Set budget alerts before enabling live tracking.
8. Configure Firestore TTL policies for the `expiresAt` field in both `locationSessions` and `locationShareTokens`. TTL deletion is asynchronous; application-level expiry checks remain authoritative.
9. Enable Firebase App Check for the Android app (Play Integrity) and the guardian web client before enforcing App Check on callable functions. Do not enable enforcement until both clients send valid App Check tokens.


## Security model

- The Android app authenticates as the session owner.
- Callable functions create, update and revoke sessions. Owner identity is checked server-side.
- Random 256-bit bearer tokens are sent to guardians; only SHA-256 hashes are stored.
- Firestore client rules deny all direct reads and writes. Only trusted server functions use the Admin SDK.
- Guardian viewer links expire after 5–1440 minutes (default 60) and can be revoked by the owner.
- Viewer endpoint returns only the latest point, never the route history.
- Viewer responses are marked live, stale, or waiting. A stale fix is not presented as current.
- Stop sharing revokes the session and its tokens.
- The public guardian endpoint accepts only POSTed JSON, strict 43-character base64url bearer tokens, and small request bodies; responses disable caching and framing.
- Share tokens are high entropy. Session creation is rate-limited to 60 sessions per authenticated owner per rolling hour, and location writes are rate-limited to one update per ten seconds (the Android client targets about 30 seconds). These controls reduce accidental and basic abuse but do not replace production abuse monitoring and App Check for authenticated app calls.
- Do not put service-account JSON or Admin SDK credentials in the Android app or Git repository.

## Android integration status

Three opt-in entry points are now wired in Android source:
- The Profile & settings live-location card creates a temporary manual-purpose session only after the user enables sharing and starts the session. It opens an SMS composer for a saved trusted contact; the user reviews and sends the guardian link.
- Safe Journey has a separate off-by-default live-location switch. If enabled, it creates a JOURNEY session and starts the foreground service. The user shares the link through Android's share sheet. Check-in or cancellation requests server-side revocation.
- SOS has a separate settings opt-in that offers a consent dialog only after the SOS call/SMS actions have already been attempted. If the user confirms, it creates an SOS session, starts the foreground service, and opens an SMS composer for review.

The foreground service stores recent points locally and uploads the latest valid point no more often than every 30 seconds while it receives location updates. It requests periodic provider updates even when stationary. Stopping the service requests remote revocation and clears local session metadata. Local-only collection and remote sharing remain separate; remote sharing is off by default.

These changes are source integration, not proof of a deployed production service. The Firebase project must still be registered/configured and Functions, Firestore rules, and Hosting deployed. Anonymous Authentication must be enabled, and `app/google-services.json` must be added before a Firebase-enabled APK can be built. Real-device, network-loss, permission-revocation, expiry, and guardian-link revocation tests are required before relying on it. Android may restrict background location delivery; the viewer's timestamp is authoritative for freshness.


## Guardian acknowledgement link

The Android app can request a one-time guardian acknowledgement capability for an existing SOS event and a saved recipient. The callable function creates a 256-bit random token; only its SHA-256 hash is stored. The SMS composer is opened for the user to review and send the link. The static `ack.html` page submits one of three explicit responses to `submitGuardianAcknowledgement`; the token is single-use and expires after 12 hours by default. The owner polls `getGuardianAcknowledgement`, which checks Firebase Authentication ownership before returning status. Delete-all queues retryable owner-authenticated revocation that deletes the remote acknowledgement session and hashed-token record before local event history is erased. The link is a bearer capability: it proves that someone with access to the private link responded, not the person's legal identity, SIM ownership or physical presence. Deploy Hosting and Functions together. Enable Firebase anonymous authentication for the app. App Check is enforced by the owner-authenticated callable functions in code; production use still requires registering Play Integrity and the trusted developer debug token in the Firebase console.


## App Check enforcement

Owner-authenticated callable endpoints enforce Firebase App Check. The Android application installs the Debug App Check provider in debug builds and Play Integrity in non-debug builds before screens can invoke Firebase. Before using remote features, register the Android app in Firebase App Check, enable Play Integrity, add SHA-256 signing certificate fingerprints for the distributed build, and register the generated debug token from a trusted developer device in the Firebase console. Do not ship a debug token or debug provider in a release build. Public bearer-link HTTP endpoints remain capability-authenticated; guardian acknowledgement tokens are single-use and location-view tokens are time-limited.


## Android release signing in GitHub Actions

The Android release build supports optional signing without committing a keystore. To enable it, add these repository Actions secrets:

- `ANDROID_KEYSTORE_BASE64`: base64-encoded Java keystore file (JKS or PKCS12).
- `ANDROID_KEYSTORE_PASSWORD`: keystore password.
- `ANDROID_KEY_ALIAS`: signing key alias.
- `ANDROID_KEY_PASSWORD`: signing key password.

The workflow decodes the keystore only into the ephemeral GitHub-hosted runner's temporary directory and passes its path and credentials to Gradle through environment variables. Never commit the keystore or print secret values in logs. If any secret is missing, CI intentionally produces an unsigned release APK; that artifact is for testing only and cannot be distributed as a production install. The keystore and passwords must be generated and retained by the app owner; this repository change does not create or recover signing credentials. After enabling secrets, verify the artifact's signature with Android SDK `apksigner verify --verbose --print-certs` before distribution.
