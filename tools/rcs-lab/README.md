# RCS root lab (priv-app SipDelegate probe)

Lab-only rig used on 2026-12-27 on a rooted SM-S911B (Android 17, temp
root via DirtyFrag/KernelSU) to test whether Android's
`SipDelegateManager` (`@SystemApi`, hidden API) can be reached by a
priv-app build of the host app. Background, findings and open
questions: `docs/research/rcs-root-lab.md`. **This is not a shipping
mechanism.**

Safety: nothing is written to the read-only system image. The rig
overmounts `/system/priv-app` and `/system/etc/permissions` with tmpfs
layers and bind mounts of the original directories; a plain reboot
removes all mounts and staged files. Temp root itself reverts on a full
reboot (re-run DirtyFrag).

## Files

| File | Purpose |
|---|---|
| `labmount.c` | Raw mount(2) helper (toybox `mount` cannot set mount propagation here) |
| `device-apply.sh` | Stages `/data/local/tmp/rcs-lab`, sets labels/ownership, builds the bind-mounted priv-app + permission XMLs |
| `device-cleanup.sh` | Unmounts the rig and restores Google Messages as default SMS |
| `privapp-permissions-org.openrcs.messenger.xml` | Privileged permissions for the staged package |
| `zz-openrcs-preload.xml` | `allowed-system-preload` entry for Samsung/AOSP `SystemConfig` |

## Procedure

```sh
# 0. Host: build the host app and the mount helper (paths from this repo root)
./gradlew :app:assembleDebug
NDK=${ANDROID_HOME:-$HOME/Android/Sdk}/ndk
CLANG=$(ls $NDK/*/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android24-clang | head -1)
"$CLANG" -O2 -static tools/rcs-lab/labmount.c -o /tmp/labmount

# 1. Push the rig
adb shell mkdir -p /data/local/tmp/rig
adb push /tmp/labmount                                      /data/local/tmp/rig/labmount
adb push app/build/outputs/apk/debug/app-debug.apk          /data/local/tmp/rig/openrcs-debug.apk
adb push tools/rcs-lab/device-apply.sh                      /data/local/tmp/rig/
adb push tools/rcs-lab/device-cleanup.sh                    /data/local/tmp/rig/
adb push tools/rcs-lab/privapp-permissions-org.openrcs.messenger.xml /data/local/tmp/rig/
adb push tools/rcs-lab/zz-openrcs-preload.xml               /data/local/tmp/rig/

# 2. Stage + mount (root, global mount namespace)
adb shell su -M -c 'sh /data/local/tmp/rig/device-apply.sh'      # prints APPLY_OK + counts

# 3. Framework rescan (zygote restart; no reboot). Wait for the package.
adb shell su -M -c 'setprop ctl.restart zygote'
for i in $(seq 1 30); do adb shell pm path org.openrcs.messenger && break; sleep 5; done

# 4. Grant the internal|role permissions the XML cannot grant (root, user 0)
for p in PERFORM_IMS_SINGLE_REGISTRATION ACCESS_RCS_USER_CAPABILITY_EXCHANGE MODIFY_PHONE_STATE; do
  adb shell su -M 0 -c "pm grant org.openrcs.messenger android.permission.$p"
done

# 5. Run the SipDelegate probe (hidden-API policy temporarily opened for
#    reflection; the probe sends no SIP messages)
adb shell su -M -c 'am force-stop org.openrcs.messenger; rm -f /data/user/0/org.openrcs.messenger/files/sip-lab-result.txt; settings put global hidden_api_policy 0; am start -n org.openrcs.messenger/.SipLabActivity --ei sub_id 1'
sleep 5
adb shell su -M -c 'settings delete global hidden_api_policy; cat /data/user/0/org.openrcs.messenger/files/sip-lab-result.txt'
```

Expected baseline (2026-12-27): `isSupported=false` and
`createSipDelegate` throws `ImsException: This subscription does not
support RCS (code: 2)` because Spark's carrier config resolves the RCS
IMS package to `com.google.android.ims` (not installed).

Steps 6–7 (run 2026-12-28, led to the terminal negative result):

```sh
# 6. DEVICE IMS override for the RCS feature (run from adb shell, not su)
adb shell cmd phone ims set-ims-service -s 0 -d -f 2 com.sec.imsservice
adb shell cmd phone ims get-ims-service -s 0 -d -f 2

# 7. Re-run the probe with the transient carrier-config override that
#    makes TelephonyRcsService create the controller; v0.3.0 extra:
adb shell su -M -c 'settings put global hidden_api_policy 0; am start -n org.openrcs.messenger/.SipLabActivity --ei sub_id 1 --es override_rcs com.sec.imsservice --ez override_single_reg true'
sleep 8
adb shell su -M -c 'cat /data/user/0/org.openrcs.messenger/files/sip-lab-result.txt'
adb shell logcat -d | grep -E 'createRcsFeatureInternal|addImsFeatureBinder'

# 8. Clear the device overrides
adb shell cmd phone ims set-ims-service -s 0 -d -f 2 ""
adb shell cmd phone ims set-ims-service -s 1 -d -f 2 ""
```

Result on SM-S911B (2026-12-28): `createRcsFeatureInternal: null
feature returned` / `addImsFeatureBinder: null IInterface reported for
RCS` — Samsung's `SecImsService` never implements the AOSP
`createRcsFeature`, so `SipDelegateManager` cannot work on stock
Samsung even privileged. The AOSP route needs a ROM/OEM IMS service
that implements the AOSP `RcsFeature` binder. Details in
`docs/research/rcs-root-lab.md`.

## Teardown / rollback

```sh
adb shell su -M -c 'sh /data/local/tmp/rig/device-cleanup.sh'
adb shell su -M -c 'setprop ctl.restart zygote'   # or just reboot
```

The cleanup script unmounts all rig mounts, prints stock counts
(220 priv-apps / 334 permission files on SM-S911B), and restores
`com.google.android.apps.messaging` as the default SMS app if present.
After a zygote restart the staged package is gone (its data dir remains
harmless). A plain reboot does the same and needs no root.

## Pitfalls found the hard way (2026-12-27)

- **Mount propagation**: `/system` is a shared mount. Binding
  `/system/priv-app` to a scratch dir and then mounting tmpfs over
  `/system/priv-app` propagates onto the bind and hides its contents.
  Bind the lower layers and mark them `MS_PRIVATE` with `labmount`.
- **Samsung package allowlist**: PM rejects unknown system apps with
  `Package is not in allowed list`. A tiny `allowed-system-preload`
  config file in `/system/etc/permissions` fixes it.
- **PackageManager parse cache**: stale entries live in
  `/data/system/package_cache/<hash>/` (underscore). If a rebuilt APK is
  ignored across restarts, bump `versionCode` and delete that package's
  entries from this dir.
- **Missing manifest permission**: `MODIFY_PHONE_STATE` must be requested
  in `AndroidManifest.xml` or `pm grant` cannot grant it.
- **Hidden API**: the reflection probe needs `hidden_api_policy 0` while
  it runs (clear it afterwards).
- **Non-exported `ThreadActivity`** can't be started from `adb shell`
  (only root / own uid); the lab uses `SipLabActivity` via `su -M -c am start`.

## Known limits

- This is for one rooted test device only, not a shipping path.
- A positive `createSipDelegate` result would still need a real
  provisioning/carrier path; on Spark NZ there is no carrier RCS ACS
  (`docs/research/rcs-spike-decision.md`).
