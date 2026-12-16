# Safety readiness checks

The in-app readiness panel reports device observations, not a guarantee that an
emergency action will complete.

## Cellular and airplane-mode status

- Airplane mode is checked independently of telephony hardware capability.
- If Android returns an airplane-mode value, the panel reports whether airplane
  mode is active and then describes the detected SMS/calling hardware.
- If Android throws while reading the system setting, the panel reports
  **Airplane mode status unknown**. It must not treat a failed read as airplane
  mode being disabled.
- Hardware feature detection does not prove that a SIM is installed, the account
  is active, carrier service is available, SMS/call permissions are granted, or
  a destination can be reached.

A manual device check is still required before relying on carrier-based
emergency actions. Readiness checks must remain conservative when an operating
system query fails.
