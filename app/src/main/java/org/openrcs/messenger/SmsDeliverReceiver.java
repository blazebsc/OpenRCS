// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.messenger;

import android.content.BroadcastReceiver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;

import org.openrcs.sdk.ReceivedText;
import org.openrcs.transport.sms.AndroidSmsSender;

/**
 * SMS_DELIVER receiver. The default SMS app must persist inbound SMS itself,
 * so the message is inserted into the provider before dispatching to the SDK.
 */
public class SmsDeliverReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Telephony.Sms.Intents.SMS_DELIVER_ACTION.equals(intent.getAction())) {
            return;
        }
        ReceivedText text = AndroidSmsSender.onInboundIntent(intent);
        if (text == null) {
            return;
        }
        ContentValues values = new ContentValues();
        values.put(Telephony.Sms.ADDRESS, text.sender());
        values.put(Telephony.Sms.BODY, text.body());
        values.put(Telephony.Sms.DATE, text.timestampMillis());
        values.put(Telephony.Sms.READ, 0);
        try {
            context.getContentResolver().insert(Telephony.Sms.Inbox.CONTENT_URI, values);
        } catch (SecurityException ignored) {
            return;
        }
        OpenRcsApp app = (OpenRcsApp) context.getApplicationContext();
        app.smsClient().dispatchReceived(text);
    }
}
