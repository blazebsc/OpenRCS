// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.messenger;

import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Telephony;
import android.telephony.SubscriptionManager;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.openrcs.model.Message;
import org.openrcs.model.MessagingResult;
import org.openrcs.sdk.ReceivedText;
import org.openrcs.sdk.SmsClient;
import org.openrcs.sdk.SmsListener;

import java.util.ArrayList;
import java.util.List;

/** Single thread: history from the provider, sending through the SDK. */
public class ThreadActivity extends AppCompatActivity {

    public static final String EXTRA_THREAD_ID = "thread_id";

    private long threadId;
    private ConversationStore store;
    private MessageAdapter adapter;
    private EditText compose;
    private SmsClient smsClient;

    private final SmsListener listener = new SmsListener() {
        @Override
        public void onTextReceived(ReceivedText text) {
            runOnUiThread(() -> refresh());
        }

        @Override
        public void onSendStatus(String id, org.openrcs.model.MessageStatus status,
                MessagingResult<Message> result) {
            runOnUiThread(() -> {
                refresh();
                if (result instanceof MessagingResult.Failure) {
                    MessagingResult.Failure<Message> failure =
                            (MessagingResult.Failure<Message>) result;
                    android.util.Log.d("OpenRCS-Send",
                            "failed: " + failure.error() + " " + failure.detail());
                    Toast.makeText(ThreadActivity.this,
                            failure.error() + ": " + failure.detail(), Toast.LENGTH_LONG).show();
                } else {
                    android.util.Log.d("OpenRCS-Send", "sent id=" + id);
                }
            });
        }
    };

    private final ContentObserver observer =
            new ContentObserver(new Handler(Looper.getMainLooper())) {
                @Override
                public void onChange(boolean selfChange) {
                    refresh();
                }
            };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_thread);
        threadId = getIntent().getLongExtra(EXTRA_THREAD_ID, -1);
        store = new ConversationStore(getContentResolver());
        smsClient = ((OpenRcsApp) getApplication()).smsClient();
        RecyclerView list = findViewById(R.id.messages);
        list.setLayoutManager(new LinearLayoutManager(this));
        adapter = new MessageAdapter();
        list.setAdapter(adapter);
        compose = findViewById(R.id.compose);
        Button send = findViewById(R.id.send);
        send.setOnClickListener(v -> send());
        getContentResolver().registerContentObserver(Telephony.Sms.CONTENT_URI, true, observer);
    }

    @Override
    protected void onStart() {
        super.onStart();
        smsClient.addListener(listener);
        refresh();
    }

    @Override
    protected void onStop() {
        smsClient.removeListener(listener);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        getContentResolver().unregisterContentObserver(observer);
        super.onDestroy();
    }

    private void refresh() {
        adapter.setRows(store.messages(threadId));
        String address = store.threadAddress(threadId);
        String who = new ContactNames().displayName(getContentResolver(), address);
        TextView peer = findViewById(R.id.peer);
        peer.setText(who == null ? "" : who);
    }

    private void send() {
        String body = compose.getText().toString().trim();
        if (body.isEmpty()) {
            return;
        }
        String to = store.threadAddress(threadId);
        android.util.Log.d("OpenRCS-Send", "thread=" + threadId + " to=" + (to == null ? "null" : "set"));
        if (to == null) {
            Toast.makeText(this, "No recipient on this thread", Toast.LENGTH_LONG).show();
            return;
        }
        int subId = SubscriptionManager.getDefaultSmsSubscriptionId();
        smsClient.sendText(subId, String.valueOf(threadId), to, body);
        compose.setText("");
    }

    private static final class Holder extends RecyclerView.ViewHolder {
        final TextView body;

        Holder(View itemView) {
            super(itemView);
            body = itemView.findViewById(R.id.body);
        }
    }

    private static final class MessageAdapter extends RecyclerView.Adapter<Holder> {
        private final List<ConversationStore.MessageRow> rows = new ArrayList<>();

        void setRows(List<ConversationStore.MessageRow> next) {
            rows.clear();
            rows.addAll(next);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_message, parent, false);
            return new Holder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            ConversationStore.MessageRow row = rows.get(position);
            String prefix = row.outgoing() ? "» " : "";
            String body = row.body == null ? "(no text)" : row.body;
            holder.body.setText(prefix + body);
        }

        @Override
        public int getItemCount() {
            return rows.size();
        }
    }
}
