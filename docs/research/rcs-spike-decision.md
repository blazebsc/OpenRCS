# RCS bounded spike decision (2026-12-25)

Scope: decide transport route with evidence before writing
protocol code. No live provisioning attempt was made in this
spike; existing device/carrier evidence was re-checked.

## Route C (direct carrier). NO-GO for Spark/Skinny NZ
- Android carrier config (53005, both subs): RCS provisioning
  required=true, but `rcs_config_server_url_string` empty,
  `use_acs_for_rcs=false`, no presence/SIP-OPTIONS capability
  exchange, `ims_single_registration_required=false`
  (see compatibility.md 2026-12-24 re-verification).
- Apple carrier bundle for Skinny NZ
  (`cupboardunderscore/ios-rcs`, 27.3 bundle, binary plist):
  IMS/VoLTE + MMSC (`mms.mmsaccess.co.nz`) present, **zero**
  RCS/ProvisioningData/ServerURL keys. iOS RCS requires a
  carrier provisioning server; none is configured for 53005.
- Conclusion: there is no Spark/Skinny ACS to provision
  against. A direct SIP client has nothing to register to in
  NZ. (NZ RCS on this phone arrives via Google infrastructure;
  device-verified Oct + Dec.)

## Route A-variant (Google ACS/Tachyon, no Messages app). BLOCKED upstream
- rcs-rs lab (independent client, Dec 21 HEAD): Constellation
  Sync still returns THROTTLED/status 8 across Oct 20–23
  retries, proxy rotation, and fresh-proof controls; number
  verification has never completed for their client. Their
  ordinary-APK experiments also show: MobileConfiguration
  rejects own-app API keys (`API_KEY_ANDROID_APP_BLOCKED`),
  ACS number-only requests HTTP 400, standards ACS got a
  provisioning body only with real IMSI under a temporary
  app-op grant on *their* carrier (not NZ).
- Platform gates (their installed-code audit, Android 17):
  default SMS role grants identifier app-op but NOT ICC AKA
  (`USE_ICC_AUTH_WITH_DEVICE_IDENTIFIER` signature|appop /
  `USE_ICC_AUTH` signature|privileged). So even with a
  provisioning body, SIM AKA is unreachable for a stock APK.
- Google Messages itself uses DroidGuard attestation +
  Tachyon (verified in pulled APK, Dec 24) — no public
  third-party admission path found.

## Route B (native IMS SipDelegate). NO-GO stock, GO only privileged image
Unchanged from feasibility.md: `PERFORM_IMS_SINGLE_REGISTRATION`
and `ACCESS_RCS_USER_CAPABILITY_EXCHANGE` are internal|role —
system package + SMS role. Requires ROM/OEM integration.
2026-12-28 root-lab update (research/rcs-root-lab.md): even with
root + priv-app + all permissions + forced config, the Samsung
S23 stack returns `createRcsFeatureInternal: null feature returned`
(`SecImsService` does not implement AOSP `createRcsFeature`). So
route B is dead on stock Samsung regardless of privilege; it needs
a ROM/OEM ImsService that implements the AOSP `RcsFeature` binder.

## GrapheneOS watch
`origin/main` re-fetched 2026-12-27: new commits `6a435806` (R8
release build) and `39abd0cd` (Apache-2.0 LICENSE file) only —
still zero RCS/IMS/SIP/MLS code. Their Nov 2026 PoC (MLS E2EE
vs Google/iOS, sandboxed-Play-dependent) has not landed
publicly. rcs-rs also unchanged since 2026-12-21 (`ee6b5be`).
Prior check 2026-12-25: `d29e167e` (only MMS parser hardening +
outgoing-driver seam).

## Decision
Ship SMS/MMS (done, verified) + Binder host (done). Do NOT
start protocol implementation until a revisit trigger fires:
1. GrapheneOS commits RCS transport code (re-fetch weekly).
2. rcs-rs completes number verification / registration.
3. Spark publishes an ACS URL (carrier config or iOS bundle
   gains RCS keys) — cheap to re-check monthly.
4. ROM/OEM partner path for privileged SipDelegate opens.

Until then the SDK reports RCS honestly unavailable
(`BackendReport`, Binder `getTransports()`), per ADR-0001.
