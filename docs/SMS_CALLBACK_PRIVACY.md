# SMS callback identity and privacy

SheSafe derives a stable SHA-256 digest from a normalized recipient phone number for callback URI identity and unique WorkManager names. This prevents the raw number from appearing in those identifiers, but it is **pseudonymization, not anonymization**.

Phone numbers come from a relatively small, enumerable space. An unkeyed deterministic digest can be tested against candidate numbers, so it must not be treated as a secret, access credential, or proof of recipient identity.

Implementation constraints:

- Keep raw recipient numbers out of callback URI paths and WorkManager names.
- Treat callback extras and persisted event records as sensitive; the digest does not protect those values.
- Continue validating event, recipient, part index, and retry attempt against the stored event before applying a callback.
- Do not log callback URIs, recipient numbers, message bodies, or delivery payloads.
- Do not describe an SMS submission as delivery, or a device delivery report as human acknowledgment.

A future migration to a keyed message-authentication code would require coordinated handling of pending callbacks and persisted work names. Do not rotate the derivation scheme without a compatibility plan for in-flight SMS operations.
