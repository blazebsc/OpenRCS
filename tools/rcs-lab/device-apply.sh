#!/system/bin/sh
# SPDX-License-Identifier: GPL-3.0-only
# RCS root-lab rig: stage a priv-app via bind mounts only (nothing is
# written to the read-only system image; a reboot clears everything).
# Run as root in the global mount namespace:
#   adb push tools/rcs-lab/device-apply.sh /data/local/tmp/rig/
#   adb shell su -M -c 'sh /data/local/tmp/rig/device-apply.sh'
# Expects in /data/local/tmp/rig/: labmount, openrcs-debug.apk,
# privapp-permissions-org.openrcs.messenger.xml, zz-openrcs-preload.xml
set -eu
RIG=/data/local/tmp/rig
LAB=/data/local/tmp/rcs-lab
B=/data/local/tmp/labmount

for f in labmount openrcs-debug.apk privapp-permissions-org.openrcs.messenger.xml zz-openrcs-preload.xml; do
    [ -f "$RIG/$f" ] || { echo "missing $RIG/$f"; exit 1; }
done

cp "$RIG/labmount" "$B"
chmod 755 "$B"
mkdir -p "$LAB"

unmount_tree() {
    # Unmount every mount at or under $1, deepest first, until stable.
    n=0
    while [ "$n" -lt 8 ]; do
        mps=$(grep -E " $1(/| )" /proc/self/mountinfo 2>/dev/null | awk '{print $5}' | sort -r || true)
        [ -z "$mps" ] && break
        echo "$mps" | while read -r mp; do "$B" umount "$mp" || true; done
        n=$((n + 1))
    done
}

# Best effort: remove a normal (nonpriv) install of the same package first.
if pm path org.openrcs.messenger >/dev/null 2>&1; then
    tar -C /data/data -cf "$LAB/data-backup.tar" org.openrcs.messenger 2>/dev/null || true
    pm uninstall org.openrcs.messenger >/dev/null 2>&1 || true
fi

# Clear any previous rig.
unmount_tree /system/priv-app
unmount_tree /system/etc/permissions
unmount_tree "$LAB/lower-priv"
unmount_tree "$LAB/lower-perm"

rm -rf "$LAB/priv-upper" "$LAB/perm-upper" "$LAB/lower-priv" "$LAB/lower-perm"
mkdir -p "$LAB/priv-upper/OpenRCS" "$LAB/perm-upper" "$LAB/lower-priv" "$LAB/lower-perm"
cp "$RIG/openrcs-debug.apk" "$LAB/priv-upper/OpenRCS/OpenRCS.apk"
cp "$RIG/privapp-permissions-org.openrcs.messenger.xml" "$LAB/perm-upper/"
cp "$RIG/zz-openrcs-preload.xml" "$LAB/perm-upper/"
chown -R 0:0 "$LAB/priv-upper" "$LAB/perm-upper"
chmod 755 "$LAB/priv-upper" "$LAB/priv-upper/OpenRCS" "$LAB/perm-upper"
chmod 644 "$LAB/priv-upper/OpenRCS/OpenRCS.apk" "$LAB/perm-upper/"*.xml
chcon -R u:object_r:system_file:s0 "$LAB/priv-upper" "$LAB/perm-upper"

# Private bind mounts as the lower layers: /system is a shared mount, so
# without MS_PRIVATE an overmount on /system/priv-app propagates onto the
# bind and hides its contents (see docs/research/rcs-root-lab.md).
"$B" bind /system/priv-app "$LAB/lower-priv"
"$B" private "$LAB/lower-priv"
"$B" bind /system/etc/permissions "$LAB/lower-perm"
"$B" private "$LAB/lower-perm"

ORIG_PRIV=$(ls -1A "$LAB/lower-priv" | wc -l)
ORIG_PERM=$(ls -1A "$LAB/lower-perm" | wc -l)
echo "orig priv=$ORIG_PRIV perm=$ORIG_PERM"

"$B" tmpfs /system/priv-app "size=8m"
chcon u:object_r:system_file:s0 /system/priv-app
for entry in "$LAB/lower-priv"/*; do
    name=$(basename "$entry")
    mkdir -p "/system/priv-app/$name"
    "$B" bind "$entry" "/system/priv-app/$name"
done
mkdir -p /system/priv-app/OpenRCS
"$B" bind "$LAB/priv-upper/OpenRCS" /system/priv-app/OpenRCS

"$B" tmpfs /system/etc/permissions "size=8m"
chcon u:object_r:system_file:s0 /system/etc/permissions
for entry in "$LAB/lower-perm"/*; do
    name=$(basename "$entry")
    touch "/system/etc/permissions/$name"
    "$B" bind "$entry" "/system/etc/permissions/$name"
done
for extra in privapp-permissions-org.openrcs.messenger.xml zz-openrcs-preload.xml; do
    touch "/system/etc/permissions/$extra"
    "$B" bind "$LAB/perm-upper/$extra" "/system/etc/permissions/$extra"
done

NOW_PRIV=$(ls -1A /system/priv-app | wc -l)
NOW_PERM=$(ls -1A /system/etc/permissions | wc -l)
echo "now priv=$NOW_PRIV (expect $((ORIG_PRIV + 1))) perm=$NOW_PERM (expect $((ORIG_PERM + 2)))"
ls -lZ /system/priv-app/OpenRCS/OpenRCS.apk \
    /system/etc/permissions/privapp-permissions-org.openrcs.messenger.xml \
    /system/etc/permissions/zz-openrcs-preload.xml
if [ "$NOW_PRIV" -ne $((ORIG_PRIV + 1)) ] || [ "$NOW_PERM" -ne $((ORIG_PERM + 2)) ]; then
    echo "COUNT MISMATCH - run device-cleanup.sh"
    exit 1
fi
echo "APPLY_OK"
echo "next: adb shell su -M -c 'setprop ctl.restart zygote' (framework rescan; no reboot)"
