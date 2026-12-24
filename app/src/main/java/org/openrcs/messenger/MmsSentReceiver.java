// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.messenger;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import org.openrcs.transport.sms.AndroidMmsSender;

/** Forwards MMS_SENT results into the SDK sender. */
public class MmsSentReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        // getResultCode() belongs to THIS instance; pass it explicitly,
        // same as SentReceiver.
        OpenRcsApp app = (OpenRcsApp) context.getApplicationContext();
        app.mmsSender().onSentResult(
                intent.getStringExtra(AndroidMmsSender.EXTRA_MESSAGE_ID), getResultCode());
    }
}
