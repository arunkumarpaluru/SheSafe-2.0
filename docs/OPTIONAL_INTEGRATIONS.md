# SheSafe optional integrations

These integrations supplement, and never replace, the local carrier-SMS/call SOS path. They require owner-operated configuration and physical-device validation.

## Gemini safety companion
1. Configure Firebase Authentication, App Check and Functions.
2. Set the server secret with `firebase functions:secrets:set GEMINI_API_KEY`.
3. Deploy with `firebase deploy --only functions`.
4. Sign in to SheSafe and open Safety Companion > Gemini safety companion.

The callable requires a verified Firebase account and App Check. The API key remains in a Functions secret, never in the Android app. Requests are limited to 1,200 characters and 12 per account per hour. Avoid entering names, phone numbers, precise location, medical details or other sensitive data. AI output can be wrong and is not emergency dispatch or professional medical/legal advice.

## Google Maps Platform
1. Enable Maps SDK for Android in Google Cloud.
2. Create an Android-restricted API key limited to the SheSafe application ID and signing certificate fingerprints.
3. Put `MAPS_API_KEY=your_key` in local `local.properties` (never commit it).
4. Re-sync Gradle and install the app.

The map asks for location permission only when requested. Route planning opens Google Maps through its directions URL. SOS and local Safe Journey reminders work without a Maps key or network.

## Wear OS SOS
Build and install both `:app` and `:wear` using the same signing identity on a compatible phone/watch pair. The watch requires confirmation, then sends a Data Layer message to the paired phone. The phone starts its existing SOS workflow, including contacts, permissions and countdown. A connected phone is required; the watch does not independently contact emergency services.

## Bluetooth SOS relay profile
The Android app writes only to a bonded BLE accessory that implements the SheSafe GATT service and SOS characteristic UUIDs in `BluetoothSosProtocol.kt`. Generic BLE devices are never treated as emergency relays. Accessory firmware must authenticate the bonded peer, debounce triggers, acknowledge writes and provide a safe failure indicator. A generic connection or service scan is not proof an accessory can relay SOS.

## Release gates
- Validate Gemini secret, App Check, auth, rate limits and failure behavior in staging.
- Restrict Maps keys by Android package and signing certificate; monitor quota and billing.
- Test watch pairing, phone locked/background states, duplicate requests and disconnect behavior.
- Test BLE accessory firmware, bond state, write acknowledgements and interference on physical hardware.
- Verify base SOS works with network, maps, Gemini, Bluetooth and wearable features disabled.
