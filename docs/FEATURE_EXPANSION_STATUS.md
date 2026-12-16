# Feature expansion status

This file distinguishes shipped app behavior from proposed work. A feature is not considered complete merely because a settings screen or local prototype exists.

## Current app behavior

| Suggested feature | Current status | What is actually available |
|---|---|---|
| SOS escalation | One-time guardian link implemented in source; deployment pending | App creates an event-bound 256-bit bearer link for a saved contact, with three explicit responses, one-time use, 12-hour expiry and owner-authenticated status polling. Manual notes remain separately unverified. A response proves access to the link, not personal identity or SIM ownership. Firebase Hosting/Functions deployment and device validation remain. No automated escalation chain. |
| Remote live location | Implemented in app; deployment/device validation pending | User-started foreground session stores bounded local points and shows the newest valid fixes with individual map links plus a Google Maps route handoff. Optional Firebase session creates an expiring guardian link and uploads fixes while service/providers run; the user reviews and sends the link. A separate point-in-time SMS snapshot is also available. Requires configured/deployed Firebase and is not guaranteed after Android stops the service. The route handoff is not an offline map or road-matched route recording. |
| Advanced fake call | Partially implemented | Simulated call UI now supports a custom caller label and a 0–60 second in-app delay. It is not a real call and the scheduled UI is not guaranteed if the app is closed or Android stops the process. |
| Evidence quick capture | Implemented with limits | User-started photo/audio capture, encrypted local storage, photo review, audio playback from memory and per-item deletion. Recording stops on leaving foreground; no automatic or covert recording. Physical device validation remains pending. |
| Silent SOS | Not implemented | SOS is not guaranteed to be silent; device, permission and carrier feedback may be visible. |
| Siren and flashlight | Partially implemented | Local alarm tone and steady torch controls exist. Flash strobe patterns are not implemented. |
| Smart journey monitoring | Partially implemented | Local ETA reminders and check-in controls exist. Guardian escalation opens a prefilled composer and requires user confirmation; no automatic remote alert. |
| Nearby emergency services | User-maintained offline directory, offline GPS route sketch and optional imported raster MBTiles map | Users can save/delete local entries with optional phone/coordinates; entries older than 180 days are flagged for review. Saved GPS route points can be plotted offline, exported as GPX, and displayed over a user-imported, licensed raster MBTiles package with attribution. The app does not discover or verify nearby services automatically, bundle map data, download map tiles, or provide offline turn-by-turn routing. |
| Full multilingual UI | In progress | Android per-app language configuration and language policy cover 22 scheduled Indian languages plus English, but many Compose screens remain English; selected home/SOS/contact flows, permission center, Safe Journey, Medical ID, SOS location consent, evidence capture, guardian acknowledgement, offline emergency directory, MBTiles import/status UI and Safety Companion controls/topics have Hindi/Telugu resources. Safety Companion preset replies and dynamic status/error messages remain English. This is partial localization, not 22-language coverage; other language folders currently contain only app-name strings. Remaining screens, notifications, dynamic errors and accessibility labels still need translation and native-speaker review. |
| Voice SOS | Not implemented | Safety Companion uses text-to-speech only. There is no always-listening wake phrase or background speech recognition. |
| AI Safety Assistant | Not implemented | No AI model or remote AI service is connected. |
| Offline safety guide | Implemented as local guidance | The app includes locally available emergency guidance and a user-maintained emergency-resource list. Optional offline raster map display requires a user-supplied licensed MBTiles package; it is not a verified directory or offline routing engine. |
| Customizable shake / hardware trigger | Partially implemented | Shake and Volume Up + Down chord triggers operate only while the Activity is active and receiving events. |
| Trusted contact groups | Not implemented | The app currently supports a limited saved-contact list with one primary contact, not named groups. |
| Medical ID | Implemented with opt-in | Medical details are stored locally; a concise summary is included in SOS SMS only when the user explicitly enables that option (off by default). |

## Work requiring external infrastructure or device validation

### Secure remote live location and SOS escalation
The repository now includes Firebase callables for owner-authenticated location and guardian-acknowledgement sessions, App Check enforcement for callable endpoints, one-time acknowledgement bearer tokens, expiry, revocation and owner-only status reads. Firebase project configuration, Hosting/Functions deployment, production App Check registration and Play Integrity configuration, TTL/abuse monitoring and device validation remain external release tasks. All six authenticated callable endpoints enforce App Check; browser-facing bearer-link HTTP endpoints intentionally rely on high-entropy, expiring tokens so guardians can respond without installing the app. A guardian link proves possession of the link, not personal identity. A static map URL sent by SMS is not live tracking. Carrier SMS delivery receipts do not prove a guardian read or acknowledged an alert.

### AI assistant
Requires a selected AI provider, privacy disclosure, network handling, cost controls, abuse/safety evaluation, and a clear offline fallback. It must never delay SOS or present generated guidance as emergency dispatch.

### Voice activation
Requires explicit microphone opt-in, a visible foreground service notification, battery management, lock-screen/background behavior testing across OEMs, and clear recording/privacy controls. Android does not guarantee continuous microphone availability.

### Nearby service discovery and maps
Requires a reliable maps/places data source and location/network permission handling. Emergency numbers and facility listings must be regionally verified and must not imply dispatch integration.

### Multilingual UI
Requires translating every user-facing screen, accessibility label, notification, error, permission explanation and medical/SOS field, then native-speaker review. Existing SOS translations alone are not full localization.

## Release gate

Run unit tests, lint and debug APK assembly in GitHub Actions. Then test on physical Android devices and real carrier SIMs: SOS send/fallback, SMS delivery callbacks, calls, location accuracy, background/foreground transitions, notification behavior, battery saver, denied permissions, reboot recovery, and emergency stop controls. Do not describe the app as emergency-certified or guarantee delivery, tracking, recording, or voice activation.
