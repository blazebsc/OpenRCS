// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.probe;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Phase 3 proof-of-concept probe. On a device it reports which RCS integration
 * paths exist and whether Google Messages is installed/enabled/required —
 * without sending anything or changing any setting. Never infers "connected"
 * from mere package presence: every finding is presence metadata only.
 *
 * Plain classes (not records): the app supports API 24+ and java.lang.Record
 * needs API 34 (ADR-0002).
 */
public final class RcsCapabilityProbe {

    /** Packages whose presence is probed. None are assumed to expose an API. */
    public static final String PKG_CARRIER_SERVICES = "com.google.android.ims";
    public static final String PKG_MESSAGES = "com.google.android.apps.messaging";
    public static final String PKG_SAMSUNG_MESSAGES = "com.samsung.android.messaging";
    public static final String PKG_SAMSUNG_IMS = "com.sec.imsservice";

    public static final class PackageFinding {
        private final String packageName;
        private final boolean installed;
        private final boolean enabled;
        private final String version;

        PackageFinding(String packageName, boolean installed, boolean enabled, String version) {
            this.packageName = packageName;
            this.installed = installed;
            this.enabled = enabled;
            this.version = version;
        }

        public String packageName() {
            return packageName;
        }

        public boolean installed() {
            return installed;
        }

        public boolean enabled() {
            return enabled;
        }

        public String version() {
            return version;
        }

        @Override
        public String toString() {
            return packageName + " installed=" + installed + " enabled=" + enabled
                    + " version=" + version;
        }
    }

    public static final class ProbeReport {
        private final List<PackageFinding> packages;
        private final boolean hasTelephonyImsClasses;
        private final boolean hasRcsUceAdapter;
        private final int sdkInt;

        ProbeReport(List<PackageFinding> packages, boolean hasTelephonyImsClasses,
                boolean hasRcsUceAdapter, int sdkInt) {
            this.packages = Collections.unmodifiableList(new ArrayList<>(packages));
            this.hasTelephonyImsClasses = hasTelephonyImsClasses;
            this.hasRcsUceAdapter = hasRcsUceAdapter;
            this.sdkInt = sdkInt;
        }

        public List<PackageFinding> packages() {
            return packages;
        }

        public boolean hasTelephonyImsClasses() {
            return hasTelephonyImsClasses;
        }

        public boolean hasRcsUceAdapter() {
            return hasRcsUceAdapter;
        }

        public int sdkInt() {
            return sdkInt;
        }

        @Override
        public String toString() {
            return "ProbeReport" + packages
                    + " imsClasses=" + hasTelephonyImsClasses
                    + " uce=" + hasRcsUceAdapter + " sdk=" + sdkInt;
        }
    }

    private RcsCapabilityProbe() {
    }

    public static ProbeReport run(Context context) {
        List<PackageFinding> findings = new ArrayList<>();
        findings.add(inspect(context, PKG_CARRIER_SERVICES));
        findings.add(inspect(context, PKG_MESSAGES));
        findings.add(inspect(context, PKG_SAMSUNG_MESSAGES));
        findings.add(inspect(context, PKG_SAMSUNG_IMS));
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
