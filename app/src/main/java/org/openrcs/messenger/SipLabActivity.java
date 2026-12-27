// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.messenger;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Process;
import android.util.Log;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.Executor;

/**
 * Lab probe (RCS root lab, docs/research/rcs-root-lab.md): uses
 * reflection so no hidden-API stub jars are needed. Probes
 * SipDelegateManager.isSupported() and createSipDelegate() with
 * pager feature tags and records exact failure/success strings.
 * Sends no SIP messages (create + destroy only). Never touches
 * the default-SMS role itself (caller controls the role).
 */
public class SipLabActivity extends Activity {

    public static final String EXTRA_SUB_ID = "sub_id";
    private static final String TAG = "OpenRCS-SipLab";

    private TextView view;
    private final StringBuilder report = new StringBuilder();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        view = new TextView(this);
        view.setTextSize(13f);
        view.setPadding(24, 24, 24, 24);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(view);
        setContentView(scroll);

        Set<String> tags = new LinkedHashSet<>();
        tags.add("+g.3gpp.icsi-ref=\"urn%3Aurn-7%3A3gpp-service.ims.icsi.oma.cpm.msg\"");
        tags.add("+g.3gpp.icsi-ref=\"urn%3Aurn-7%3A3gpp-service.ims.icsi.oma.cpm.session\"");

        int defaultSub = android.telephony.SubscriptionManager.getDefaultSmsSubscriptionId();
        int subId = getIntent().getIntExtra(EXTRA_SUB_ID, defaultSub);
        append("probe start uid=" + Process.myUid() + " subId=" + subId);
        append("perm MODIFY_PHONE_STATE=" + hasPerm("android.permission.MODIFY_PHONE_STATE"));

        boolean overrideApplied = false;
        String pkg = getIntent().getStringExtra("override_rcs");
        boolean singleReg = getIntent().getBooleanExtra("override_single_reg", false);
        if (pkg != null || singleReg) {
            try {
                applyCarrierOverride(subId, pkg, singleReg);
                overrideApplied = true;
                append("carrier override applied pkg=" + pkg + " single_reg=" + singleReg
                        + " (waiting for config propagation)");
                Thread.sleep(2500);
                append("cfg rcs_pkg=" + carrierConfigString(subId, "config_ims_rcs_package_override_string"));
                append("cfg single_reg=" + carrierConfigBool(subId, "ims.ims_single_registration_required_bool"));
            } catch (Throwable t) {
                append("carrier override failed " + describe(t));
            }
        }
        append("perm PERFORM_IMS_SINGLE_REGISTRATION=" + hasPerm("android.permission.PERFORM_IMS_SINGLE_REGISTRATION"));
        append("perm ACCESS_RCS_USER_CAPABILITY_EXCHANGE=" + hasPerm("android.permission.ACCESS_RCS_USER_CAPABILITY_EXCHANGE"));
        append("perm CONNECTIVITY_USE_RESTRICTED_NETWORKS=" + hasPerm("android.permission.CONNECTIVITY_USE_RESTRICTED_NETWORKS"));

        Object connHolder[] = new Object[1];
        Object managerHolder[] = new Object[1];
        try {
            Object imsManager = Class.forName("android.telephony.ims.ImsManager")
                    .getDeclaredConstructor(android.content.Context.class)
                    .newInstance(this);
            Method getMgr = imsManager.getClass().getMethod("getSipDelegateManager", int.class);
            Object manager = getMgr.invoke(imsManager, subId);
            managerHolder[0] = manager;
            append("got SipDelegateManager=" + (manager != null));

            try {
                Object supported = manager.getClass().getMethod("isSupported").invoke(manager);
                append("isSupported=" + supported);
            } catch (Throwable t) {
                append("isSupported threw " + describe(t));
            }

            Class<?> reqClass = Class.forName("android.telephony.ims.DelegateRequest");
            Object request = reqClass.getConstructor(Set.class).newInstance(tags);

            Class<?> stateIf = Class.forName("android.telephony.ims.stub.DelegateConnectionStateCallback");
            Class<?> msgIf = Class.forName("android.telephony.ims.stub.DelegateConnectionMessageCallback");
            final CountDown latch = new CountDown();

            Object stateCb = Proxy.newProxyInstance(stateIf.getClassLoader(),
                    new Class<?>[]{stateIf}, new InvocationHandler() {
                        @Override
                        public Object invoke(Object proxy, Method method, Object[] args) {
                            String name = method.getName();
                            if ("toString".equals(name)) {
                                return "SipLabStateCallback";
                            }
                            if ("hashCode".equals(name)) {
                                return 1;
                            }
                            if ("equals".equals(name)) {
                                return proxy == args[0];
                            }
                            append("callback " + name + "(" + safeArgs(args) + ")");
                            if ("onCreated".equals(name)) {
                                connHolder[0] = args[0];
                            }
                            if ("onCreated".equals(name) || "onFeatureTagStatusChanged".equals(name)) {
                                latch.arrived();
                            }
                            return null;
                        }
                    });
            Object msgCb = Proxy.newProxyInstance(msgIf.getClassLoader(),
                    new Class<?>[]{msgIf}, new InvocationHandler() {
                        @Override
                        public Object invoke(Object proxy, Method method, Object[] args) {
                            String name = method.getName();
                            if ("toString".equals(name)) {
                                return "SipLabMsgCallback";
                            }
                            if ("hashCode".equals(name)) {
                                return 1;
                            }
                            if ("equals".equals(name)) {
                                return proxy == args[0];
                            }
                            append("msg callback " + name);
                            return null;
                        }
                    });
            Executor direct = new Executor() {
                @Override
                public void execute(Runnable command) {
                    command.run();
                }
            };

            append("calling createSipDelegate…");
            manager.getClass().getMethod("createSipDelegate", reqClass, Executor.class, stateIf, msgIf)
                    .invoke(manager, request, direct, stateCb, msgCb);
            append("createSipDelegate returned (waiting for callbacks)");
            latch.await(15000);

            if (connHolder[0] != null && managerHolder[0] != null) {
                append("DESTROYING sip delegate (lab cleanup)");
                try {
                    manager.getClass().getMethod("destroySipDelegate",
                            Class.forName("android.telephony.ims.SipDelegateConnection"), int.class)
                            .invoke(managerHolder[0], connHolder[0], 2);
                    Thread.sleep(1000);
                } catch (Throwable t) {
                    append("destroy threw " + describe(t));
                }
            }
        } catch (Throwable t) {
            append("probe threw " + describe(t));
        }
        if (overrideApplied) {
            try {
                applyCarrierOverride(subId, null, false);
                append("carrier override cleared");
                Thread.sleep(1500);
            } catch (Throwable t) {
                append("carrier override clear failed " + describe(t));
            }
        }
        append("probe end");
        writeReportFile();
    }

    /**
     * Transient carrier-config override via ICarrierConfigLoader
     * binder (reflection, hidden API). pkg=null && !singleReg clears
     * overrides (null bundle replaces the override slot).
     * Non-persistent: in-memory override config only.
     */
    private void applyCarrierOverride(int subId, String pkg, boolean singleReg) throws Exception {
        android.os.IBinder binder = (android.os.IBinder) Class.forName("android.os.ServiceManager")
                .getMethod("getService", String.class).invoke(null, "carrier_config");
        if (binder == null) {
            throw new IllegalStateException("carrier_config service unavailable");
        }
        Class<?> loaderClass = Class.forName("com.android.internal.telephony.ICarrierConfigLoader");
        Class<?> stubClass = Class.forName("com.android.internal.telephony.ICarrierConfigLoader$Stub");
        Object loader = stubClass.getMethod("asInterface", android.os.IBinder.class)
                .invoke(null, binder);
        android.os.PersistableBundle bundle = null;
        if (pkg != null || singleReg) {
            bundle = new android.os.PersistableBundle();
            if (pkg != null) {
                bundle.putString("config_ims_rcs_package_override_string", pkg);
            }
            if (singleReg) {
                bundle.putBoolean("ims.ims_single_registration_required_bool", true);
            }
        }
        loaderClass.getMethod("overrideConfig", int.class,
                        android.os.PersistableBundle.class, boolean.class)
                .invoke(loader, subId, bundle, false);
    }

    private String carrierConfigString(int subId, String key) {
        try {
            android.os.PersistableBundle cfg = getSystemService(android.telephony.CarrierConfigManager.class)
                    .getConfigForSubId(subId);
            return cfg == null ? "null" : String.valueOf(cfg.getString(key));
        } catch (SecurityException e) {
            return "denied";
        }
    }

    private boolean carrierConfigBool(int subId, String key) {
        try {
            android.os.PersistableBundle cfg = getSystemService(android.telephony.CarrierConfigManager.class)
                    .getConfigForSubId(subId);
            return cfg != null && cfg.getBoolean(key, false);
        } catch (SecurityException e) {
            return false;
        }
    }

    private boolean hasPerm(String permission) {
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private static String safeArgs(Object[] args) {
        if (args == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < args.length && i < 2; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(String.valueOf(args[i]));
        }
        return sb.toString();
    }

    private static String describe(Throwable t) {
        Throwable cur = t;
        while (cur instanceof InvocationTargetException && cur.getCause() != null) {
            cur = cur.getCause();
        }
        return cur.getClass().getName() + ": " + cur.getMessage();
    }

    private static final class CountDown {
        private final Object lock = new Object();
        private int count;

        void arrived() {
            synchronized (lock) {
                count++;
                lock.notifyAll();
            }
        }

        void await(long millis) {
            long deadline = System.currentTimeMillis() + millis;
            synchronized (lock) {
                while (count == 0) {
                    long left = deadline - System.currentTimeMillis();
                    if (left <= 0) {
                        return;
                    }
                    try {
                        lock.wait(left);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
            }
        }
    }

    private void append(String line) {
        Log.i(TAG, line);
        synchronized (this) {
            report.append(line).append('\n');
        }
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                view.setText(report.toString());
            }
        });
    }

    private void writeReportFile() {
        try (FileOutputStream out = new FileOutputStream(new File(getFilesDir(), "sip-lab-result.txt"))) {
            out.write(report.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            Log.w(TAG, "write report failed", e);
        }
    }
}
