# Guardian SMS acknowledgements

## Opt-in behavior
Incoming SMS acknowledgement matching is disabled by default. The user must enable it in Profile & settings and grant Android's RECEIVE_SMS runtime permission. Disabling the in-app switch stops processing; permission can also be revoked in Android settings.

## Reply format
After receiving an SOS alert, a saved guardian can reply with exactly:

`SAFE <SOS event ID>`

The event ID is included in the SOS alert. The receiver accepts only an exact command, a locally retained SOS event, and a sender number matching one of that event's saved contacts. Other messages are ignored.

## Data and limitations
SheSafe stores the normalized sender number, receipt timestamp, event association, and an unverified status. It does not retain the incoming message body. SMS sender IDs can be spoofed; this is not cryptographic authentication, proof of identity, proof of reading the SOS, or confirmation that anyone is safe. Carrier delivery reports remain separate from guardian replies.

The feature requires device testing with real SIMs and Android permission flows before release. Google Play SMS permission policy and applicable distribution requirements must be reviewed before publishing.
