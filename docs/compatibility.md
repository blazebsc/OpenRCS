# Device & carrier compatibility

## Lab status (no device attached at build time)
Everything below marked UNVERIFIED needs the Galaxy S23 run (checklist C0).
Nothing here is claimed working without that run.

## Android
| Surface | Requirement | Status |
|---|---|---|
| SMS send/receive, default-SMS role | RoleManager SMS role, user-granted | Implemented, compiles; device run pending |
| MMS read/display | provider read | Implemented via provider; device run pending |
| MMS send (PDU composer) | SEND_SMS + role | NOT implemented (follow-up; tracked below) |
| `RcsUceAdapter` / `SipDelegate` | privileged preinstall + SMS role | Blocked for Play-store apps (feasibility B) |
| Carrier Services Jibe IPC | Messages UID + Google signature | Closed to third parties (reverse-engineering.md) |
| Messages external send API | Samsung/Google signature | Closed to third parties, needs Messages installed |

## Carriers (NZ)
| Carrier | RCS core of its own | Path |
|---|---|---|
| Spark | UNVERIFIED (reports: none; RCS via Google infra) | C0 probe must confirm |
| One NZ | UNVERIFIED (same) | C0 probe must confirm |
| 2degrees | UNVERIFIED (same) | C0 probe must confirm |

If no NZ carrier exposes an IMS RCS core, approach C is NO-GO in NZ and the
app remains an honest SMS/MMS client with a documented reason (the SDK
reports it via `BackendReport.rcsDetail()`).

## C0 probe procedure (needs explicit approval; changes nothing on the phone)
1. Install `app-debug.apk` (or the probe) — no default-app change.
2. Record: Messages/Carrier-Services installed+enabled, IMS classes present,
   `RcsCapabilityProbe` output.
3. Attempt carrier provisioning on an authorised account; record where it
   stops (config FQDN? OTP? AKA?).
4. Note whether Messages is installed/enabled/required for each step.
