// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.messenger;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import org.openrcs.transport.sms.AndroidSmsSender;

/** Forwards SMS_SENT results into the SDK sender. */
public class SentReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        // getResultCode() belongs to THIS instance; the SDK receiver is only
        // invoked directly and would always read 0. Pass the code explicitly.
        OpenRcsApp app = (OpenRcsApp) context.getApplicationContext();
        app.smsSender().onSentResult(
                intent.getStringExtra(AndroidSmsSender.EXTRA_MESSAGE_ID), getResultCode());
    }
}
