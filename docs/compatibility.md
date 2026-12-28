# Device & carrier compatibility

## Lab status
Latest state: 2026-12-28 (SM-S911B, Android 17, Spark NZ + Skinny,
530/05). Entries below are date-stamped; later sections supersede
earlier notes (see the 2026-12 re-verification sections and
`research/rcs-root-lab.md`).

## On-device findings (Galaxy S23, read-only probe + adb)
| Check | Result |
|---|---|
| Carrier Services (`com.google.android.ims`) | NOT installed (adb + in-app probe agree) |
| Google Messages | installed + enabled (`messages.android_20260928_02_RC00.phone_samsung_dynamic`) |
| Samsung Messages | installed, DISABLED (v16.2.10.47) |
| Samsung vendor IMS (`com.sec.imsservice`) | installed + enabled (v6.0.260908.0) |
| `android.telephony.ims` + `RcsUceAdapter` classes | present (sdk 36) |
| IMS APN | CONNECTED, IPv6, carrier P-CSCF disclosed (Spark IMS core reachable at network level) |
| Default SMS holder | QUIK (`dev.octoshrimpy.quik.fdroid`) — untouched |
| Probe caveat found + fixed | Android 11+ package visibility: probe needs `<queries>` entries or it false-negatives (caught live: Messages first read as missing) |

## Android
| Surface | Requirement | Status |
|---|---|---|
| SMS send/receive, default-SMS role | RoleManager SMS role, user-granted | Implemented + device-verified (send/receive; delivery-receipt plumbed, carrier DR not observed) |
| MMS read/display | provider read | Implemented via provider; displayed |
| MMS send | SmsManager.sendMultimediaMessage + SMS role | Implemented (`MmsComposer` + `AndroidMmsSender`, unit-tested). On-device attempt 2026-12-24: Samsung provider rejected the global part Uri (`content://mms/part`); fixed to per-message Uri `content://mms/{id}/part` (AOSP PduPersister form) + partial-row cleanup, From-token addr row, and `v=18` — attempts 2–3 still `MMS_ERROR_IO_ERROR` in ~110 ms (traced through Samsung MmsService code). With persister-faithful headers added (`tr_id`, `ct_cls`, SMIL seq=-1, named SMIL part), Spark→Skinny send **verified 2026-12-24**: `RESULT_OK` after ~2.4 s, row in sent box. Inbox delivery to the second SIM not observed within minutes (async). See `research/mms-send.md` |
| `RcsUceAdapter` / `SipDelegate` | privileged preinstall + SMS role | Blocked for Play-store apps (feasibility B). 2026-12-28 root lab: Samsung `SecImsService` returns no AOSP `RcsFeature` (`createRcsFeatureInternal: null feature returned`) → unreachable even privileged; see `research/rcs-root-lab.md` |
| Carrier Services Jibe IPC | Messages UID + Google signature | Closed to third parties (reverse-engineering.md) |
| Messages external send API | Samsung/Google signature | Closed to third parties, needs Messages installed |

## Carriers (NZ)
| Carrier | RCS core of its own | Path |
|---|---|---|
| Spark | none found: no ACS URL in Android config or Apple bundle (2026-12-25) | RCS arrives via Google infra |
| One NZ | not tested | — |
| 2degrees | not tested | — |

If no NZ carrier exposes an IMS RCS core, approach C is NO-GO in NZ and the
app remains an honest SMS/MMS client with a documented reason (the SDK
reports it via `BackendReport.rcsDetail()`).

## Live device log (2026-10-14)
- SMS send via OpenRCS: VERIFIED end-to-end (compose → SDK → radio
  RESULT_OK → provider write → renders; arrives as normal SMS).
- SMS receive path: implemented; inbound verified later on-device
  (SMS_DELIVER → persist → dispatch over Binder, 2026-12-25).
- RCS via Google Messages: VERIFIED working on this device/carrier by user
  report (2026-10-14, Spark NZ SIM, message showed Delivered in Messages).
  Route is Messages-internal (no Carrier Services package, no Jibe process on
  device; NZ carriers expose no RCS core) — i.e. the only working RCS path is
  the Google-bound one, which is exactly what the project must replace.

## Re-verification 2026-12-24 (Android 17 / SDK 37, read-only adb)
- Device: SM-S911B on Android 17 (was 16 in the Oct run). Both SIMs on
  Spark network 530/05 (Skinny + Spark NZ, DSDS).
- Default SMS holder is now Google Messages (was QUIK in Oct) — untouched.
- `com.google.android.ims` (Carrier Services): still NOT installed.
  `com.sec.imsservice` and Google Messages: present.
- IMS services live: `ImsBase` (Samsung `SemImsService`), `secims`,
  `telephony_ims` (`IImsRcsController`).
- Carrier config (merged-subs dump, identical values for both subs):
  `carrier_rcs_provisioning_required_bool=true`,
  `ims.ims_single_registration_required_bool=false`,
  `rcs_config_server_url_string=` (empty — no carrier ACS URL),
  `use_acs_for_rcs_bool=false`, `use_rcs_presence_bool=false`,
  `use_rcs_sip_options_bool=false`,
  `ims.rcs_bulk_capability_exchange_bool=false`, and the full UP
  feature-tag allowlist (pager/session/FT/chatbot/geopush…).
  Interpretation UNVERIFIED: no carrier provisioning server is pointed
  to by config, consistent with RCS arriving via Google infrastructure
  rather than a Spark IMS RCS core.
- In-app probe re-run (debug APK, no role change): IMS classes=true,
  UCE=true, sdk=37; banner correctly reports RCS unavailable without the
  SMS role. Default SMS holder verified unchanged after the run.

## C0 probe procedure (needs explicit approval; changes nothing on the phone)
1. Install `app-debug.apk` (or the probe) — no default-app change.
2. Record: Messages/Carrier-Services installed+enabled, IMS classes present,
   `RcsCapabilityProbe` output.
3. Attempt carrier provisioning on an authorised account; record where it
   stops (config FQDN? OTP? AKA?).
4. Note whether Messages is installed/enabled/required for each step.
