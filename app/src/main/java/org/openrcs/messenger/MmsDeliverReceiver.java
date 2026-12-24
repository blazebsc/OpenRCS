// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.messenger;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * MMS push receiver. The platform MmsService downloads and persists MMS into
 * the provider; this receiver only triggers a UI refresh via the provider
 * observer. Full client-side PDU parsing is intentionally out of scope:
 * the provider remains the single source of truth.
 */
public class MmsDeliverReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        // No-op by design: ConversationStore re-queries on provider change.
    }
}
