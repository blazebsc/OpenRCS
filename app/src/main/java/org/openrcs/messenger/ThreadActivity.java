// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.messenger;

import android.database.ContentObserver;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.provider.Telephony;
import android.telephony.SubscriptionManager;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.openrcs.model.Attachment;
import org.openrcs.model.Message;
import org.openrcs.model.MessagingResult;
import org.openrcs.sdk.MmsClient;
import org.openrcs.sdk.ReceivedText;
import org.openrcs.sdk.SmsClient;
import org.openrcs.sdk.SmsListener;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/** Single thread: history from the provider, sending through the SDK. */
public class ThreadActivity extends AppCompatActivity {

    public static final String EXTRA_THREAD_ID = "thread_id";

    private long threadId;
    private ConversationStore store;
    private MessageAdapter adapter;
    private EditText compose;
    private Button attachButton;
    private SmsClient smsClient;
    private MmsClient mmsClient;
    private Attachment pendingAttachment;
    private boolean debuggable;

    private final ActivityResultLauncher<String> photoPicker =
            registerForActivityResult(new ActivityResultContracts.GetContent(), this::onPhotoPicked);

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
        mmsClient = ((OpenRcsApp) getApplication()).mmsClient();
        RecyclerView list = findViewById(R.id.messages);
        list.setLayoutManager(new LinearLayoutManager(this));
        adapter = new MessageAdapter();
        list.setAdapter(adapter);
        compose = findViewById(R.id.compose);
        Button send = findViewById(R.id.send);
        send.setOnClickListener(v -> send());
        attachButton = findViewById(R.id.attach);
        attachButton.setOnClickListener(v -> photoPicker.launch("image/*"));
        attachButton.setOnLongClickListener(v -> {
            pendingAttachment = null;
            updateAttachLabel();
            return true;
        });
        // Debug builds only: `adb shell am start ... --es debug_attach_path <file>`
        // pre-attaches a file already placed in the app cache (device tests
        // without driving the photo picker). No-op in release builds.
        debuggable = (getApplicationInfo().flags
                & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        if (debuggable && getIntent().hasExtra("debug_attach_path")) {
            File f = new File(getIntent().getStringExtra("debug_attach_path"));
            if (f.isFile()) {
                String mime = getIntent().getStringExtra("debug_attach_mime");
                String name = getIntent().getStringExtra("debug_attach_name");
                pendingAttachment = new Attachment(Uri.fromFile(f).toString(),
                        mime == null ? "image/jpeg" : mime, f.length(),
                        name == null ? f.getName() : name);
                updateAttachLabel();
            }
        }
        getContentResolver().registerContentObserver(Telephony.Sms.CONTENT_URI, true, observer);
        getContentResolver().registerContentObserver(Telephony.Mms.CONTENT_URI, true, observer);
    }

    @Override
    protected void onStart() {
        super.onStart();
        smsClient.addListener(listener);
        mmsClient.addListener(listener);
        refresh();
    }

    @Override
    protected void onStop() {
        smsClient.removeListener(listener);
        mmsClient.removeListener(listener);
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
        if (body.isEmpty() && pendingAttachment == null) {
            return;
        }
        String to = store.threadAddress(threadId);
        // Debug builds only: device tests may pass --es debug_recipient <number>
        // when no thread exists yet (the sender creates the thread itself).
        if ((to == null || to.isEmpty()) && debuggable
                && getIntent().hasExtra("debug_recipient")) {
            to = getIntent().getStringExtra("debug_recipient");
        }
        android.util.Log.d("OpenRCS-Send", "thread=" + threadId + " to=" + (to == null ? "null" : "set"));
        boolean hasGroupExtra = debuggable && getIntent().hasExtra("debug_recipients");
        if (to == null && !hasGroupExtra) {
            Toast.makeText(this, "No recipient on this thread", Toast.LENGTH_LONG).show();
            return;
        }
        int subId = SubscriptionManager.getDefaultSmsSubscriptionId();
        // Debug builds only: --ei debug_sub_id <id> overrides the sending SIM.
        if (debuggable && getIntent().hasExtra("debug_sub_id")) {
            subId = getIntent().getIntExtra("debug_sub_id", subId);
        }
        // Debug builds only: --es debug_recipients "num1,num2" = group send
        // (group MMS with attachment, group SMS fan-out without).
        java.util.List<String> group = null;
        if (hasGroupExtra) {
            group = new java.util.ArrayList<>();
            for (String part : getIntent().getStringExtra("debug_recipients").split(",")) {
                String trimmed = part.trim();
                if (!trimmed.isEmpty()) {
                    group.add(trimmed);
                }
            }
            if (group.isEmpty()) {
                group = null;
            }
        }
        if (pendingAttachment != null) {
            if (group != null) {
                mmsClient.sendMultimedia(subId, String.valueOf(threadId), group, body, pendingAttachment);
            } else {
                mmsClient.sendMultimedia(subId, String.valueOf(threadId), to, body, pendingAttachment);
            }
            pendingAttachment = null;
            updateAttachLabel();
        } else if (group != null) {
            smsClient.sendTextGroup(subId, String.valueOf(threadId), group, body);
        } else {
            smsClient.sendText(subId, String.valueOf(threadId), to, body);
        }
        compose.setText("");
    }

    private void onPhotoPicked(Uri uri) {
        if (uri == null) {
            return;
        }
        new Thread(() -> {
            try {
                Attachment attachment = copyToCache(uri);
                runOnUiThread(() -> {
                    pendingAttachment = attachment;
                    updateAttachLabel();
                });
            } catch (IOException | RuntimeException e) {
                runOnUiThread(() -> Toast.makeText(ThreadActivity.this,
                        "Could not attach photo", Toast.LENGTH_LONG).show());
            }
        }, "mms-attach-copy").start();
    }

    /** Copies the picked image into cache so the send survives URI-grant expiry. */
    private Attachment copyToCache(Uri uri) throws IOException {
        String name = "photo.jpg";
        Cursor cursor = getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
        if (cursor != null) {
            try {
                if (cursor.moveToFirst()) {
                    String displayName = cursor.getString(0);
                    if (displayName != null && !displayName.isEmpty()) {
                        name = displayName;
                    }
                }
            } finally {
                cursor.close();
            }
        }
        String mime = getContentResolver().getType(uri);
        if (mime == null) {
            mime = "application/octet-stream";
        }
        File dir = new File(getCacheDir(), "mms-attachments");
        dir.mkdirs();
        String safeName = System.currentTimeMillis() + "_"
                + name.replaceAll("[^A-Za-z0-9._-]", "_");
        File out = new File(dir, safeName);
        try (InputStream in = getContentResolver().openInputStream(uri);
             OutputStream output = new FileOutputStream(out)) {
            if (in == null) {
                throw new IOException("cannot open picked photo");
            }
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
        }
        return new Attachment(Uri.fromFile(out).toString(), mime, out.length(), name);
    }

    private void updateAttachLabel() {
        if (pendingAttachment == null) {
            attachButton.setText("Attach");
            attachButton.setContentDescription(null);
        } else {
            attachButton.setText("Attached");
            attachButton.setContentDescription(pendingAttachment.name());
        }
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
