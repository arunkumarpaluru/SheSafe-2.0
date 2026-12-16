# Safe Journey destination input

Destination labels are user-provided display text, not trusted identifiers.
Before they are persisted for reminders, the app:

- replaces ISO control characters with spaces;
- removes invisible formatting controls, including zero-width characters,
  directional marks, bidi overrides/isolates, soft hyphen, and BOM;
- collapses repeated whitespace and trims the result;
- limits the visible label to 80 characters; and
- substitutes a neutral fallback when the result is blank.

This is display-label hygiene, not address validation or geocoding. The app must
not infer a route, contact a destination, or claim that a journey is being
monitored merely because a label was entered.
