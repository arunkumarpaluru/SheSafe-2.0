# Firebase live location setup

This repository now contains a Firebase backend scaffold for time-limited SOS and Safe Journey location sharing.

## Firebase project setup required

1. Create a Firebase project in the Firebase Console.
2. Register an Android app with package name `com.shesafe.app`.
3. Download `google-services.json` and place it at `app/google-services.json`. The file contains project/app identifiers, not a server credential; still avoid committing it if you prefer to keep environment configuration outside the repository.
4. Enable Firebase Authentication and the Anonymous sign-in provider for the initial device-owner identity.
5. Create a Cloud Firestore database.
6. Install Firebase CLI, authenticate, select the project, and deploy:
   `firebase deploy --only functions,firestore:rules,hosting`
7. Set billing/plan requirements as shown in Firebase Console. Cloud Functions deployment may require the Blaze plan and a linked billing account. Set budget alerts before enabling live tracking.
8. Configure Firestore TTL policies for the `expiresAt` field in both `locationSessions` and `locationShareTokens`. TTL deletion is asynchronous; application-level expiry checks remain authoritative.
9. Enable Firebase App Check for the Android app (Play Integrity) and the guardian web client before enforcing App Check on callable functions. Do not enable enforcement until both clients send valid App Check tokens.
10. Add Android Firebase Auth and Cloud Functions SDK dependencies and Google Services Gradle plugin after the Firebase project config is available.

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
- Share tokens are high entropy, but the Hosting/Functions endpoint still needs production abuse monitoring and App Check for authenticated app calls.
- Do not put service-account JSON or Admin SDK credentials in the Android app or Git repository.

## Android integration status

The Profile & settings live-location card now has an opt-in remote guardian mode. When a trusted contact exists and the user explicitly enables the switch before starting a session, the app creates a temporary manual-purpose session, starts the foreground location service with that session ID, uploads the latest fix no more often than every 30 seconds, and opens an SMS composer for the user to review and send the guardian link. Stopping the service requests server-side revocation. Local-only collection remains the default.

This is not yet the complete SOS and Safe Journey integration. The SOS action and Safe Journey lifecycle do not yet create their own purpose-specific sessions or automatically revoke them on SOS completion, check-in, cancellation, or expiry. The Firebase project must still be registered/configured and the Functions, Firestore rules, and Hosting deployed. Real-device testing is required before relying on it.
