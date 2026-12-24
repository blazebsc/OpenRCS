// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.messenger;

import android.app.Service;
import android.content.Intent;
import android.net.Uri;
import android.os.IBinder;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;

/**
 * RESPOND_VIA_MESSAGE handler (missed-call quick reply). Required for
 * default-SMS eligibility; sends the reply text through the SDK like any
 * other outbound SMS.
 */
public class RespondViaMessageService extends Service {

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && TelephonyManager.ACTION_RESPOND_VIA_MESSAGE.equals(intent.getAction())) {
            UriRecipient recipient = UriRecipient.parse(intent.getData());
            String body = intent.getStringExtra(Intent.EXTRA_TEXT);
            if (recipient.address != null && body != null && !body.isEmpty()) {
                OpenRcsApp app = (OpenRcsApp) getApplication();
                int subId = SubscriptionManager.getDefaultSmsSubscriptionId();
                app.smsClient().sendText(subId, "respond-via-message", recipient.address, body);
            }
        }
        stopSelf(startId);
        return START_NOT_STICKY;
    }

    private static final class UriRecipient {
        final String address;

        UriRecipient(String address) {
            this.address = address;
        }

        static UriRecipient parse(Uri data) {
            if (data == null) {
                return new UriRecipient(null);
            }
            String schemeSpecific = data.getSchemeSpecificPart();
            if (schemeSpecific == null) {
                return new UriRecipient(null);
            }
            int query = schemeSpecific.indexOf('?');
            return new UriRecipient(query < 0 ? schemeSpecific : schemeSpecific.substring(0, query));
        }
    }
}
