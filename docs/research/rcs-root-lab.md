# RCS root-lab plan (priv-app / SipDelegate experiment, 2026-12-26)

Question: with root (above system apps), can a stock-built app be
made privileged enough on this S23 to test whether Samsung's
ImsService grants `SipDelegateManager` single-registration — and
if granted, does Spark's IMS core accept RCS SIP MESSAGEs?

This is a lab experiment on the maintainer's main phone.
Read-only probes done 2026-12-26; maintainer approved stage 2
on 2026-12-27. All staging is bind-mounts only (nothing written
to the erofs system image; reboot clears mounts = rollback).

## Read-only findings (SM-S911B, Android 17, root via DirtyFrag temp)
- IMS service: `com.sec.imsservice` (device overlay), present.
- Feature flags (Oct/Dec): `telephony.ims.singlereg` present;
  carrier config `ims_single_registration_required=false`,
  no RCS ACS URL (see rcs-spike-decision.md).
- `/` is **erofs, read-only** (`/dev/block/dm-7 on / type erofs`):
  cannot mkdir under `/system/priv-app`. Priv-app staging needs
  either KernelSU magic-mount modules, or a tmpfs bind over
  `/system/priv-app` with existing dirs bound back + ours added.
- SELinux: Enforcing. Bind-mounted files need `system_file`
  contexts (`restorecon`).
- Temp root reverts on full reboot (re-run DirtyFrag); soft
  reboot preserves it. Mounts vanish on any reboot (rollback =
  reboot + re-exploit if root wanted again).

## Experiment plan (staged, rollback at every stage)
1. **Probe app**: minimal activity (in host app, debug only):
   `SipDelegateManager.createSipDelegate(subId, SipTransportType,
   listener)` → log `onCreated` vs `onError`. No message sending
   in stage 1. Public SDK class; needs
   `PERFORM_IMS_SINGLE_REGISTRATION` at runtime.
2. **Priv-app staging** (root, reversible bind mounts only —
   nothing written to erofs):
   - stage APK + `privapp-permissions-org.openrcs.messenger.xml`
     (PERFORM_IMS_SINGLE_REGISTRATION,
     ACCESS_RCS_USER_CAPABILITY_EXCHANGE,
     CONNECTIVITY_USE_RESTRICTED_NETWORKS, BIND_HOST*) in
     `/data/local/tmp/rcslab/`;
   - bind-mount tmpfs over `/system/priv-app`, bind back every
     existing priv-app dir, add `OpenRCS/` + permissions xml
     under `/system/etc/permissions` via second bind mount;
   - `restorecon -R` staged paths; restart framework
     (`stop && start`) so PackageManager rescans.
   Abort criterion: any telephony degradation → reboot (mounts
   clear, phone back to stock + re-exploit for root).
3. **Grant test**: host as default SMS (role), launch probe.
   `onCreated` = privileged path works on Samsung stack.
   `onError` codes tell us which gate refused.
4. **Only if stage 3 grants**: single SIP MESSAGE attempt to
   the other SIM (TestRcsApp ChatManager is the protocol
   reference — note its stack is demo-grade). Expectation set
   by evidence: Spark has no RCS AS/ACS, so rejection
   (403/404/501 class) is the likely outcome; a delivered
   message would be a breakthrough requiring carrier checks.

## Why this does not ship
Bind-mount priv-app staging is a lab technique for one rooted
device. Shippable equivalent remains a ROM/OEM system image
(feasibility route B) — this experiment only answers whether
the Samsung IMS stack + Spark core would cooperate if we had it.

## Decision needed from maintainer
Go/no-go on stage 2 (tmpfs bind over /system/priv-app on the
daily driver, reboot-rollback). Stages 1/3/4 follow only on
stage-2 success.

**Approved 2026-12-27; stages 1–3 executed, stage 4 not reached.**

## Results so far (2026-12-27)
- Stage 1 baseline (normal app): `SipDelegateManager` is a
  hidden `@SystemApi` (absent from SDK jars); probe uses
  reflection. Without privileges:
  `isSupported`/`createSipDelegate` throw `SecurityException`
  naming `PERFORM_IMS_SINGLE_REGISTRATION`.
- Stage 2 staging that worked: tmpfs over `/system/priv-app`
  and `/system/etc/permissions`, every original entry bound
  back individually, plus `OpenRCS/OpenRCS.apk` and
  `privapp-permissions-org.openrcs.messenger.xml`, all labeled
  `system_file`. Two traps found live: (a) `/system` is a
  *shared* mount — naive binds propagate and hide the lower
  dirs (toybox `mount` cannot set propagation; a tiny C helper
  using raw `mount(2)` with `MS_PRIVATE` on the lower binds
  fixed it); (b) overlayfs over erofs lower fails, tmpfs works.
- Samsung PM gate: scan initially rejected the package with
  `Package is not in allowed list` — AOSP
  `SystemConfig.mAllowedSystemPreloadApps` (backed by
  `allowed-system-preload-apps.xml`). Fix staged as
  `zz-openrcs-preload.xml` containing
  `<allowed-system-preload package="org.openrcs.messenger"/>`
  in the same mounted permissions dir.
- After `ctl.restart zygote` rescans: `pm path` =
  `/system/priv-app/OpenRCS/OpenRCS.apk`, flags include
  `SYSTEM` + `PRIVILEGED`, counts 221 priv-apps / 336
  permission files (originals + ours), telephony healthy.
- Grants: `READ_PRIVILEGED_PHONE_STATE` and
  `CONNECTIVITY_USE_RESTRICTED_NETWORKS` granted from XML;
  `PERFORM_IMS_SINGLE_REGISTRATION` /
  `ACCESS_RCS_USER_CAPABILITY_EXCHANGE` are `internal|role`
  and were granted via root `pm grant` (user 0).
  `MODIFY_PHONE_STATE` was missing from our manifest (added).
  PM's parsed-package cache lives in `/data/system/package_cache`
  (underscore; the `package-cacher` path guessed earlier does
  not exist). Old entries for our package kept PM on
  versionCode 1 / no MODIFY request across zygote restarts until
  `rm -rf` of the `org.openrcs.messenger*` + `OpenRCS-*` entries
  in that dir; then scan picked up versionCode 2 and
  `MODIFY_PHONE_STATE` (granted via root `pm grant`, user 0).
- Stage 3 result (both SIMs, with and without SMS role):
  manager created, then `isSupported=false` and
  `createSipDelegate` threw
  `ImsException: This subscription does not support RCS (code: 2)`.
- Static trace of that exact refusal:
  `ImsRcsController.verifyImsRcsConfiguredOrThrow` →
  `ImsResolver.isImsServiceConfiguredForFeature(slot, RCS=2)`.
  Resolution order is carrier-config package → device-overlay
  package, gated by `doesCachedImsServiceExist` (cached
  `ImsServiceInfo` must declare the (slot, feature) pair).
  On Spark config, `config_ims_package_override_string` =
  `com.google.android.ims` (Carrier Services, **absent** on
  this Samsung) and `config_ims_rcs_package_override_string`
  is unset — so RCS inherits the absent Google package and
  resolution returns null. Meanwhile Samsung's
  `SecImsService.querySupportedImsFeatures()` *does* claim
  RCS (feature 2) on both slots. Next lab step is therefore a
  transient carrier-config override
  (`config_ims_rcs_package_override_string=com.sec.imsservice`
  via binder `overrideConfig(..., persistent=false)`, cleared
  after), then re-run the probe. Whether
  `SipTransportController.isSupported()` (needs Samsung
  `RcsFeature.getSipTransport() != null`) then passes is the
  open question stage 4 depends on.

### Carrier override attempt (2026-12-27) — no change
`SipLabActivity` mode `--es override_rcs com.sec.imsservice`
calls `ICarrierConfigLoader.overrideConfig(subId, bundle,
persistent=false)` via reflection, waits 2.5 s, probes, then
clears. With `MODIFY_PHONE_STATE` granted it applied and
cleared cleanly (no SecurityException), but the probe still
returned `isSupported=false` / code 2 "This subscription does
not support RCS" on sub 1. Not yet determined whether the
override didn't reach ImsResolver in time, or whether
`doesCachedImsServiceExist("com.sec.imsservice", slot, 2)`
failed (SecImsService has no RCS feature meta-data, so its
cached features come from the async dynamic query).

### Next step: shell device override (no carrier config dance)
Found while offline in `TelephonyShellCommand` +
`PhoneInterfaceManager`: `cmd phone ims set-ims-service` calls
`ITelephony.setBoundImsServiceOverride` → 
`ImsResolver.overrideImsServiceConfiguration(pkg, slotId,
userId, isCarrier, featureTypes)`. It is shell-UID gated
(`enforceShellOnly`), so run from `adb shell`, not the app.
Command to try on slot 0, RCS feature 2, device override (the
`getDeviceConfiguration(2)` path, which makes
`isImsServiceConfiguredForFeature` return true immediately
without a cache/feature check):

```
adb shell cmd phone ims set-ims-service -s 0 -d -f 2 com.sec.imsservice
adb shell cmd phone ims get-ims-service -s 0 -d -f 2
# rerun SipLabActivity; then neutralize with empty package
adb shell cmd phone ims set-ims-service -s 0 -d -f 2 ""
```

(`-u USER_ID` optional, default -10000 = no user pin; `-c` is
the carrier-override variant using `overrideCarrierService`.)
Then re-probe `isSupported`/`createSipDelegate`.

Omen from static reading: `SecImsService.getImsServiceCapabilities()`
returns `2L` (= `ImsService.CAPABILITY_SIP_DELEGATE_CREATION`),
`SecImsService.querySupportedImsFeatures()` lists `(0,2)` and
`(1,2)` (feature 2 = RCS), and `RcsFeatureManager.getSipTransport()`
only checks `isImsServiceCapable(2L)` before asking the bound
service for `getSipTransport()`. So the Samsung stack may be
ready for `SipDelegateManager` once resolution stops pointing at
the absent `com.google.android.ims`. Still unproven; stage 4
(one SIP MESSAGE) only after `createSipDelegate` returns
`onCreated`.

## Final result (2026-12-28): AOSP SipDelegate is unsupported by Samsung's ImsService

Phone rebooted overnight, so the 2026-12-27 rig was re-applied
from `tools/rcs-lab` after re-running the DirtyFrag exploit.
Baseline matched the earlier run: priv-app + permissions granted,
`isSupported=false`, `createSipDelegate` code 2 "This subscription
does not support RCS".

Step 1 — device override for the RCS feature (shell):
`adb shell cmd phone ims set-ims-service -s 0 -d -f 2 com.sec.imsservice`
(from adb shell; shell UID + MODIFY_PHONE_STATE path accepted;
`get-ims-service -s 0 -d -f 2` then prints `com.sec.imsservice`).
Result: the error moved forward to
`The requested operation is not supported for subId 1 (code: 2)`
= `getRcsFeatureController` saw `mRcsService.getFeatureController`
null. Static cause: `TelephonyRcsService.updateSupportedFeatures`
only adds `SipTransportController` when carrier config
`ims.ims_single_registration_required_bool=true` (Spark config is
false, and presence/sip-options flags are false too), so no
feature is active and no controller is stored.

Step 2 — `cmd phone cc set-value` is denied on user builds
(`cc: Permission denied.`, uid/IS_USER gate). Instead
`SipLabActivity` (v0.3.0) was extended with
`--ez override_single_reg true`: a transient
`ICarrierConfigLoader.overrideConfig(subId, bundle, false)` with
both `config_ims_rcs_package_override_string=com.sec.imsservice`
and `ims.ims_single_registration_required_bool=true`, cleared at
probe end. Config reads confirmed both values took effect.

Result: error moved again to
`The ImsService is not currently available for subid 1, please
try again (code: 1)` (`getRcsFeatureController`: associated
subId mismatch). Logcat showed the real wall:

```
SecImsService: querySupportedImsFeatures
ImsService: createRcsFeatureInternal: null feature returned.
ImsServiceController: addImsFeatureBinder: null IInterface reported for RCS
ImsFeatureBinderRepo: [0] removeConnection, type=RCS
ImsRcsController: getRcsFeatureController: service unavailable on slot 0 for subId 1
RcsFeatureController: destroy: slotId=0
```

Same on slot 1 / subId 7 after applying the same overrides.
Static confirmation: `android.telephony.ims.ImsService.
createRcsFeatureForSubscription(slot, sub)` calls the deprecated
`createRcsFeature(slot)`, whose base implementation returns
`null`. Samsung's `SecImsService` overrides MmTel methods and has
its own Samsung `getSipTransport(int)` SDK hook, but does **not**
override `createRcsFeature`. So although Samsung's service lists
RCS in `querySupportedImsFeatures()` and advertises capability
bit `2L`, the AOSP RCS feature binder is never created.

### Verdict
The `SipDelegateManager` path (feasibility B) is not available on
stock Samsung IMS, regardless of privilege: Samsung's IMS service
is MmTel-only on the AOSP `RcsFeature` interface. Even a
priv-app/root build on this phone cannot get a SIP delegate.
This route needs a vendor/ROM IMS service that implements the
AOSP `RcsFeature`/`SipTransport` contract (or a different OEM
stack) — on this S23 it is dead. Stage 4 (SIP MESSAGE attempt)
was not reached and should not be attempted on this stack.

Teardown 2026-12-28: device overrides cleared with empty packages
(`get-ims-service` empty), `device-cleanup.sh` ran (priv 220 /
perm 334, role = Google Messages, 0 lab mounts), framework
restarted so PM dropped the staged package; `hidden_api_policy`
deleted, `stayon` off. Temp root (DirtyFrag) remains active until
the next reboot.

### Phone state when maintainer unplugged it (2026-12-27 ~17:00)
Lab mounts + role were still active when the phone went away
(last probe left default SMS = `org.openrcs.messenger`; bind
mounts over `/system/priv-app` and `/system/etc/permissions`
stay until a reboot). A plain reboot restores stock behaviour
(mounts vanish, `/system/priv-app/OpenRCS` disappears, and
Google Messages should be re-selected as default SMS). Nothing
was written to the erofs system image; staged files live only
under `/data/local/tmp/rcs-lab` and revert on reboot. Do not
confuse this with a shipped feature — it is a lab-only rig.
