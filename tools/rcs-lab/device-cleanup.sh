#!/system/bin/sh
# SPDX-License-Identifier: GPL-3.0-only
# Tear down the RCS root-lab mounts and give the SMS role back to
# Google Messages if present. Nothing was written to the system image.
# Run: adb shell su -M -c 'sh /data/local/tmp/rig/device-cleanup.sh'
# Then restart the framework (or reboot) so PackageManager forgets the
# staged priv-app.
LAB=/data/local/tmp/rcs-lab
B=/data/local/tmp/labmount

if [ -x "$B" ]; then
    unmount_tree() {
        n=0
        while [ "$n" -lt 8 ]; do
            mps=$(grep -E " $1(/| )" /proc/self/mountinfo 2>/dev/null | awk '{print $5}' | sort -r || true)
            [ -z "$mps" ] && break
            echo "$mps" | while read -r mp; do "$B" umount "$mp" || true; done
            n=$((n + 1))
        done
    }
    for d in /system/priv-app/OpenRCS /system/etc/permissions/privapp-permissions-org.openrcs.messenger.xml \
             /system/etc/permissions/zz-openrcs-preload.xml "$LAB/lower-priv" "$LAB/lower-perm" \
             /system/priv-app /system/etc/permissions; do
        unmount_tree "$d"
    done
else
    echo "labmount helper missing; use toybox umount manually or reboot"
fi

if pm list packages 2>/dev/null | grep -q 'package:com.google.android.apps.messaging'; then
    cmd role add-role-holder android.app.role.SMS com.google.android.apps.messaging >/dev/null 2>&1 || true
fi

echo "priv-count=$(ls -1A /system/priv-app 2>/dev/null | wc -l) (stock 220 on SM-S911B)"
echo "perm-count=$(ls -1A /system/etc/permissions 2>/dev/null | wc -l) (stock 334 on SM-S911B)"
echo "role-holder=$(cmd role get-role-holders android.app.role.SMS 2>/dev/null)"
left=$(grep -cE ' /system/(priv-app|etc/permissions)(/| )| /data/local/tmp/rcs-lab/lower-' /proc/self/mountinfo 2>/dev/null || true)
echo "lab-mounts-left=$left (expected 0)"
echo "CLEANUP_DONE: restart framework or reboot to drop the staged package registration"
