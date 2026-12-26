# RCS root-lab plan (priv-app / SipDelegate experiment, 2026-12-26)

Question: with root (above system apps), can a stock-built app be
made privileged enough on this S23 to test whether Samsung's
ImsService grants `SipDelegateManager` single-registration — and
if granted, does Spark's IMS core accept RCS SIP MESSAGEs?

This is a lab experiment on the maintainer's main phone.
Read-only probes done 2026-12-26; NO system modification yet.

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
