// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.sample;

import android.app.Activity;
import android.content.pm.ApplicationInfo;
import android.os.Bundle;
import android.telephony.SubscriptionManager;
import android.widget.TextView;

import org.openrcs.binder.HostMessagingClient;
import org.openrcs.sdk.ReceivedText;

import java.util.Arrays;

/**
 * Minimal Binder SDK usage: connect to the host, show its honest
 * backend report. Debug builds only: launch with
 *   --es debug_to +64... --es debug_body "hi" [--ei debug_sub 7]
 * to send one SMS through the host and surface the status callback.
 */
public class SampleActivity extends Activity {

    private TextView view;
    private HostMessagingClient client;

    private final HostMessagingClient.Listener listener = new HostMessagingClient.Listener() {
        @Override
        public void onTextReceived(ReceivedText text) {
            append("inbound sms from=" + text.sender() + " body=" + text.body());
        }

        @Override
        public void onMultimediaReceived(ReceivedText text, String mmsId) {
            android.util.Log.i("OpenRCS-Binder", "inbound mms id=" + mmsId);
            append("inbound mms id=" + mmsId);
        }

        @Override
        public void onSendStatus(String messageId, String status, String transport,
                String error, String detail) {
            android.util.Log.i("OpenRCS-Binder", "status id=" + messageId
                    + " status=" + status + " transport=" + transport
                    + " error=" + error + " detail=" + detail);
            append("status=" + status + " transport=" + transport
                    + " error=" + error + (detail == null ? "" : " detail=" + detail));
        }

        @Override
        public void onDisconnected() {
            append("host disconnected");
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        view = new TextView(this);
        view.setText("OpenRCS Binder sample\nconnecting…");
        view.setPadding(32, 32, 32, 32);
        setContentView(view);

        client = new HostMessagingClient(this, listener);
        client.connect(new HostMessagingClient.ConnectCallback() {
            @Override
            public void onConnected(HostMessagingClient c) {
                android.util.Log.i("OpenRCS-Binder", "connected");
                try {
                    append("api=" + c.getApiVersion()
                            + " transports=" + Arrays.toString(c.getTransports())
                            + "\n" + c.getBackendDetail());
                    java.util.List<android.os.Bundle> conversations = c.listConversations();
                    append("conversations=" + conversations.size());
                    android.util.Log.i("OpenRCS-Binder",
                            "conversations=" + conversations.size());
                    if (!conversations.isEmpty()) {
                        String threadId = conversations.get(0).getString("id");
                        java.util.List<android.os.Bundle> messages = c.listMessages(threadId);
                        append("first thread=" + threadId + " messages=" + messages.size());
                        android.util.Log.i("OpenRCS-Binder",
                                "thread=" + threadId + " messages=" + messages.size());
                    }
                    maybeDebugSend(c);
                } catch (Exception e) {
                    android.util.Log.i("OpenRCS-Binder", "host call failed: " + e);
                    append("host call failed: " + e);
                }
            }

            @Override
            public void onFailed(String reason) {
                android.util.Log.i("OpenRCS-Binder", "connect failed: " + reason);
                append("connect failed: " + reason);
            }
        });
    }

    private void maybeDebugSend(HostMessagingClient c) {
        boolean debuggable = (getApplicationInfo().flags
                & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        if (!debuggable || !getIntent().hasExtra("debug_to")) {
            return;
        }
        String to = getIntent().getStringExtra("debug_to");
        String body = getIntent().getStringExtra("debug_body");
        int subId = getIntent().getIntExtra("debug_sub",
                SubscriptionManager.getDefaultSmsSubscriptionId());
        try {
            String id = c.sendText(subId, "", to, body == null ? "OpenRCS binder test" : body);
            android.util.Log.i("OpenRCS-Binder", "sent id=" + id + " to=set sub=" + subId);
            append("sent id=" + id);
        } catch (Exception e) {
            append("send failed: " + e);
        }
    }

    private void append(String line) {
        runOnUiThread(() -> view.append("\n" + line));
    }

    @Override
    protected void onDestroy() {
        if (client != null) {
            client.close();
        }
        super.onDestroy();
    }
}
