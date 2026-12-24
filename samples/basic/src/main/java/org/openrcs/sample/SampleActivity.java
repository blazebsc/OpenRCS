// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.sample;

import android.app.Activity;
import android.os.Bundle;
import android.widget.TextView;

import org.openrcs.sdk.BackendReport;
import org.openrcs.sdk.SmsClient;

import java.util.Collections;

/**
 * Minimal SDK usage: build a client, report backends honestly.
 * Sending needs a transport (see the Messenger app for SmsManager wiring).
 */
public class SampleActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SmsClient client = new SmsClient((subId, message) ->
                java.util.concurrent.CompletableFuture.completedFuture(
                        org.openrcs.model.MessagingResult.failure(
                                org.openrcs.model.MessagingError.NO_BACKEND,
                                "sample has no transport")));
        BackendReport report = new BackendReport(
                Collections.<BackendReport.Backend>emptySet(),
                "sample ships no transport; add transport:sms for SMS.");
        TextView view = new TextView(this);
        view.setText("OpenRCS sample\nbackends: " + report.available()
                + "\n" + report.rcsDetail() + "\nclient: " + (client != null ? "ready" : "missing"));
        view.setPadding(32, 32, 32, 32);
        setContentView(view);
    }
}
