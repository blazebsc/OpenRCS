// SPDX-License-Identifier: Apache-2.0
package org.openrcs.messenger;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Forwards SMS_SENT results into the SDK sender. */
public class SentReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        OpenRcsApp app = (OpenRcsApp) context.getApplicationContext();
        app.smsSender().sentReceiver.onReceive(context, intent);
    }
}
