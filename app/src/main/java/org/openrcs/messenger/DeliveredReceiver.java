// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.messenger;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import org.openrcs.transport.sms.AndroidSmsSender;

/** Forwards SMS_DELIVERED results into the SDK sender (delivery observation). */
public class DeliveredReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        OpenRcsApp app = (OpenRcsApp) context.getApplicationContext();
        app.smsSender().onDeliveredResult(
                intent.getStringExtra(AndroidSmsSender.EXTRA_MESSAGE_ID), getResultCode());
    }
}
