# Security model (v1, evolving)

## Binder host (`sdk:binder` + `HostService`)
- Gate: custom signature-level permissions, re-checked per
  call (`enforceCallingPermission`; same-uid callers bypass —
  they are the host itself). Scopes (device-tested 2026-12-25):
  `BIND_HOST_SEND` = sendText/sendMultimedia + listener
  registration; `BIND_HOST_READ` = history queries +
  capability metadata. Legacy `BIND_HOST` grants both.
  Service has no manifest permission (bind open, methods
  gated) so single-scope clients can connect.
  Practical effect: only same-signing-certificate apps can
  bind/call (debug builds, or platform-signed ROM components).
- Exposure: send SMS/MMS, receive inbound-SMS and send-status
  events, read backend capability summary, and (consented
  callers) provider-backed conversation/message history via
  typed Bundle queries. No raw database/provider-Uri access;
  query failures degrade to empty lists.
- Denial path device-tested 2026-12-25 (alt-signed client
  rejected at bind; client reports `onFailed`, no crash).
- Consent gate device-tested 2026-12-25: same-signed
  non-system callers are denied by default
  (`calling package not consented: [org.openrcs.sample]`);
  granting via the `binder-consent` prefs (debug seeding:
  `run-as … cp` a prefs XML with
  `<boolean name="PKG" value="true"/>`, restart host) allows
  the same client. System/updated-system apps bypass (ROM
  shape). Grant UI still TODO.
- Grant UI: host `MainActivity` lists consented packages
  and grants/revokes by package name (same prefs; onCreate
  render verified in logcat 2026-12-25, tap-flow needs an
  unlocked device). Debug run-as seeding still works.

## In-process SDK (`sdk:api` + transports)
- Same-process trust only: linking the module is the trust
  decision. Host apps must still hold the default-SMS role for
  provider writes; transports never log bodies/tokens.

## General rules
- No secrets in repo; test artefacts (APKs pulled from device)
  live outside the repo under `lab/`.
- GPL-3.0-only; third-party licences in `docs/licences.md`.
