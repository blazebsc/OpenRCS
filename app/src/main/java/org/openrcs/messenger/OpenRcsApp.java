// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.messenger;

import android.app.Application;

import org.openrcs.sdk.BackendReport;
import org.openrcs.sdk.MmsClient;
import org.openrcs.sdk.SmsClient;
import org.openrcs.transport.sms.AndroidMmsSender;
import org.openrcs.transport.sms.AndroidSmsSender;

import java.util.Collections;

/** Process-wide SDK wiring. No UI code here. */
public class OpenRcsApp extends Application {

    private SmsClient smsClient;
    private AndroidSmsSender smsSender;
    private MmsClient mmsClient;
    private AndroidMmsSender mmsSender;

    @Override
    public void onCreate() {
        super.onCreate();
        smsSender = new AndroidSmsSender(this);
        smsClient = new SmsClient(smsSender);
        smsSender.setDeliveredCallback(id -> smsClient.dispatchDelivered(id));
        mmsSender = new AndroidMmsSender(this);
        mmsClient = new MmsClient(mmsSender);
    }

    public SmsClient smsClient() {
        return smsClient;
    }

    public AndroidSmsSender smsSender() {
        return smsSender;
    }

    public MmsClient mmsClient() {
        return mmsClient;
    }

    public AndroidMmsSender mmsSender() {
        return mmsSender;
    }

    /** Honest backend report: SMS when the role can be held, RCS never unproven. */
    public BackendReport backendReport(boolean smsRoleHeld) {
        if (smsRoleHeld) {
            return new BackendReport(
                    Collections.singleton(BackendReport.Backend.SMS),
                    "No RCS backend on this device (needs on-device probe; "
                            + "direct RCS requires system privilege).");
        }
        return new BackendReport(Collections.<BackendReport.Backend>emptySet(),
                "Default SMS role not held.");
    }
}
