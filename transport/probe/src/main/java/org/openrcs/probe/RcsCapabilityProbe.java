// SPDX-License-Identifier: Apache-2.0
package org.openrcs.probe;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;

import java.util.ArrayList;
import java.util.List;

/**
 * Phase 3 proof-of-concept probe. On a device it reports which RCS integration
 * paths exist and whether Google Messages is installed/enabled/required —
 * without sending anything or changing any setting. Never infers "connected"
 * from mere package presence: every finding is presence metadata only.
 *
 * Compile-check (no device needed):
 *   javac -cp $ANDROID_SDK/platforms/android-34/android.jar \
 *     -d /tmp/opencode/probe-classes $(find transport/probe -name '*.java')
 */
public final class RcsCapabilityProbe {

    /** Packages whose presence is probed. None are assumed to expose an API. */
    public static final String PKG_CARRIER_SERVICES = "com.google.android.ims";
    public static final String PKG_MESSAGES = "com.google.android.apps.messaging";

    public record PackageFinding(String packageName, boolean installed, boolean enabled, String version) {
    }

    public record ProbeReport(
            List<PackageFinding> packages,
            boolean hasTelephonyImsClasses,
            boolean hasRcsUceAdapter,
            int sdkInt) {
    }

    private RcsCapabilityProbe() {
    }

    public static ProbeReport run(Context context) {
        List<PackageFinding> findings = new ArrayList<>();
        findings.add(inspect(context, PKG_CARRIER_SERVICES));
        findings.add(inspect(context, PKG_MESSAGES));
        return new ProbeReport(
                findings,
                hasClass("android.telephony.ims.ImsManager"),
                hasClass("android.telephony.ims.RcsUceAdapter"),
                Build.VERSION.SDK_INT);
    }

    private static PackageFinding inspect(Context context, String pkg) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(pkg, 0);
            boolean enabled = context.getPackageManager().getApplicationEnabledSetting(pkg)
                    != PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                    && info.applicationInfo != null && info.applicationInfo.enabled;
            return new PackageFinding(pkg, true, enabled, info.versionName);
        } catch (PackageManager.NameNotFoundException e) {
            return new PackageFinding(pkg, false, false, null);
        }
    }

    private static boolean hasClass(String name) {
        try {
            Class.forName(name);
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }
}
