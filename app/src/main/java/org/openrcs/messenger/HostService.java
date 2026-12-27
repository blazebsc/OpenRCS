// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.messenger;

import android.app.Service;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;
import android.os.RemoteException;
import android.provider.Telephony;
import android.telephony.SubscriptionManager;
import android.util.Log;

import org.openrcs.binder.IOpenRcsHost;
import org.openrcs.binder.IOpenRcsListener;
import org.openrcs.model.Attachment;
import org.openrcs.model.Message;
import org.openrcs.model.MessageStatus;
import org.openrcs.model.MessagingError;
import org.openrcs.model.MessagingResult;
import org.openrcs.model.Participant;
import org.openrcs.model.Transport;
import org.openrcs.sdk.BackendReport;
import org.openrcs.sdk.ReceivedText;
import org.openrcs.sdk.SmsListener;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Binder host (API v3): exposes the in-process SMS/MMS clients to
 * other apps over IOpenRcsHost. Guarded by per-method signature
 * permissions (BIND_HOST_SEND / BIND_HOST_READ, legacy BIND_HOST
 * grants both) plus a per-package consent allowlist (system apps
 * bypass) — see docs/SECURITY.md. History is served through the
 * scoped query methods only; no raw provider/database access.
 *
 * Inbound SMS forwarding: SmsDeliverReceiver dispatches to
 * SmsClient listeners; the forwarder below rebroadcasts to Binder
 * listeners. Send status: caller-built messages go through
 * SmsClient/MmsClient.send(...), whose listener dispatch fires
 * this forwarder exactly once per outcome.
 */
public class HostService extends Service {

    public static final String PREFS_CONSENT = "binder-consent";
    public static final String PERMISSION_BIND_HOST = "org.openrcs.messenger.BIND_HOST";
    public static final String PERMISSION_SEND = "org.openrcs.messenger.BIND_HOST_SEND";
    public static final String PERMISSION_READ = "org.openrcs.messenger.BIND_HOST_READ";
    private static final String TAG = "OpenRcsHost";

    private final CopyOnWriteArrayList<IOpenRcsListener> listeners = new CopyOnWriteArrayList<>();

    private long lastInboxMmsId = -1;
    private android.database.ContentObserver mmsObserver;

    private final SmsListener forwarder = new SmsListener() {
        @Override
        public void onTextReceived(ReceivedText text) {
            for (IOpenRcsListener l : listeners) {
                try {
                    l.onTextReceived(text.subscriptionId(), text.sender(), text.body(),
                            text.timestampMillis());
                } catch (RemoteException e) {
                    Log.w(TAG, "listener died on text event", e);
                    listeners.remove(l);
                }
            }
        }

        @Override
        public void onSendStatus(String messageId, MessageStatus status,
                MessagingResult<Message> result) {
            String transport = null;
            String error = null;
            String detail = null;
            if (result instanceof MessagingResult.Success) {
                transport = ((MessagingResult.Success<Message>) result).transport().name();
            } else if (result instanceof MessagingResult.Failure) {
                MessagingResult.Failure<Message> f = (MessagingResult.Failure<Message>) result;
                error = f.error().name();
                detail = f.detail();
                transport = Transport.UNKNOWN.name();
            }
            for (IOpenRcsListener l : listeners) {
                try {
                    l.onSendStatus(messageId, status.name(), transport, error, detail);
                } catch (RemoteException e) {
                    Log.w(TAG, "listener died on status event", e);
                    listeners.remove(l);
                }
            }
        }
    };

    private final IOpenRcsHost.Stub binder = new IOpenRcsHost.Stub() {
        @Override
        public int getApiVersion() {
            checkCaller(PERMISSION_READ);
            return 3;
        }

        @Override
        public String[] getTransports() {
            checkCaller(PERMISSION_READ);
            boolean smsRole = SubscriptionManager.getDefaultSmsSubscriptionId()
                    != SubscriptionManager.INVALID_SUBSCRIPTION_ID
                    && isDefaultSmsApp();
            return smsRole ? new String[]{Transport.SMS.name(), Transport.MMS.name()}
                    : new String[0];
        }

        @Override
        public String getBackendDetail() {
            checkCaller(PERMISSION_READ);
            BackendReport report = app().backendReport(isDefaultSmsApp());
            return report.rcsDetail();
        }

        @Override
        public String sendText(int subscriptionId, String conversationId, String to, String body) {
            checkCaller(PERMISSION_SEND);
            String id = UUID.randomUUID().toString();
            Message message = new Message(id, conversationId == null ? "" : conversationId,
                    new Participant(to, null), body == null ? "" : body,
                    System.currentTimeMillis(), Transport.SMS, MessageStatus.QUEUED, null);
            app().smsClient().send(subscriptionId, message);
            return id;
        }

        @Override
        public String sendMultimedia(int subscriptionId, String conversationId, String to,
                String text, byte[] attachmentBytes, String mimeType, String fileName) {
            checkCaller(PERMISSION_SEND);
            Attachment attachment = null;
            if (attachmentBytes != null && attachmentBytes.length > 0) {
                attachment = writeAttachment(attachmentBytes, mimeType, fileName);
            }
            String id = UUID.randomUUID().toString();
            Message message = new Message(id, conversationId == null ? "" : conversationId,
                    new Participant(to, null), text == null ? "" : text,
                    System.currentTimeMillis(), Transport.MMS, MessageStatus.QUEUED, attachment);
            app().mmsClient().send(subscriptionId, message);
            return id;
        }

        @Override
        public String sendMultimediaGroup(int subscriptionId, String conversationId,
                String[] recipients, String text, byte[] attachmentBytes,
                String mimeType, String fileName) {
            checkCaller(PERMISSION_SEND);
            if (recipients == null || recipients.length == 0) {
                throw new IllegalArgumentException("recipients must not be empty");
            }
            Attachment attachment = null;
            if (attachmentBytes != null && attachmentBytes.length > 0) {
                attachment = writeAttachment(attachmentBytes, mimeType, fileName);
            }
            java.util.List<Participant> participants = new java.util.ArrayList<>();
            for (String address : recipients) {
                Participant participant = new Participant(address, null);
                if (!participants.contains(participant)) {
                    participants.add(participant);
                }
            }
            String id = UUID.randomUUID().toString();
            Message message = new Message(id, conversationId == null ? "" : conversationId,
                    participants.get(0), text == null ? "" : text,
                    System.currentTimeMillis(), Transport.MMS, MessageStatus.QUEUED,
                    attachment, participants);
            app().mmsClient().send(subscriptionId, message);
            return id;
        }

        @Override
        public java.util.List<String> sendTextGroup(int subscriptionId, String conversationId,
                String[] recipients, String body) {
            checkCaller(PERMISSION_SEND);
            if (recipients == null || recipients.length == 0) {
                throw new IllegalArgumentException("recipients must not be empty");
            }
            java.util.List<String> ids = new java.util.ArrayList<>();
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (String to : recipients) {
                if (to == null || !seen.add(to)) {
                    continue;
                }
                String id = UUID.randomUUID().toString();
                Message message = new Message(id, conversationId == null ? "" : conversationId,
                        new Participant(to, null), body == null ? "" : body,
                        System.currentTimeMillis(), Transport.SMS, MessageStatus.QUEUED, null);
                app().smsClient().send(subscriptionId, message);
                ids.add(id);
            }
            return ids;
        }

        @Override
        public void registerListener(IOpenRcsListener listener) {
            checkCaller(PERMISSION_SEND);
            if (listener != null && !listeners.contains(listener)) {
                listeners.add(listener);
            }
        }

        @Override
        public void unregisterListener(IOpenRcsListener listener) {
            checkCaller(PERMISSION_SEND);
            // Binder.clearCallingIdentity not needed: remove by binder equality.
            listeners.remove(listener);
        }

        @Override
        public java.util.List<android.os.Bundle> listConversations() {
            checkCaller(PERMISSION_READ);
            java.util.List<android.os.Bundle> out = new java.util.ArrayList<>();
            ConversationStore store = new ConversationStore(getContentResolver());
            for (ConversationStore.ConversationRow row : store.conversations()) {
                android.os.Bundle bundle = new android.os.Bundle();
                bundle.putString("id", String.valueOf(row.threadId));
                bundle.putString("address", row.address);
                bundle.putString("snippet", row.snippet);
                bundle.putLong("date_ms", row.dateMillis);
                out.add(bundle);
            }
            return out;
        }

        @Override
        public java.util.List<android.os.Bundle> listMessages(String threadId) {
            checkCaller(PERMISSION_READ);
            java.util.List<android.os.Bundle> out = new java.util.ArrayList<>();
            long thread;
            try {
                thread = Long.parseLong(threadId);
            } catch (NumberFormatException e) {
                return out;
            }
            appendSmsMessages(out, thread);
            appendMmsMessages(out, thread);
            out.sort((a, b) -> Long.compare(a.getLong("date_ms"), b.getLong("date_ms")));
            return out;
        }
    };

    private OpenRcsApp app() {
        return (OpenRcsApp) getApplication();
    }

    private boolean isDefaultSmsApp() {
        try {
            String pkg = Telephony.Sms.getDefaultSmsPackage(this);
            return getPackageName().equals(pkg);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private void checkCaller(String scopedPermission) {
        // Same-uid (own UI in-process probes) passes.
        int callingUid = Binder.getCallingUid();
        if (callingUid == android.os.Process.myUid()) {
            return;
        }
        // Cross-app gate 1: scoped signature permission (same cert).
        // Legacy BIND_HOST grants both scopes (pre-scope clients).
        try {
            enforceCallingPermission(scopedPermission,
                    "OpenRCS host: signature permission required");
        } catch (SecurityException scopedDenied) {
            enforceCallingPermission(PERMISSION_BIND_HOST,
                    "OpenRCS host: signature permission required");
        }
        // Cross-app gate 2: consent. System apps bypass (ROM shape:
        // platform-signed priv-app front-ends); ordinary same-signed
        // callers need an explicit per-package grant in the
        // "binder-consent" prefs (debug seeding via run-as; grant
        // UI is a follow-up, see docs/SECURITY.md).
        String[] packages = getPackageManager().getPackagesForUid(callingUid);
        if (packages == null) {
            throw new SecurityException("OpenRCS host: unknown calling uid");
        }
        android.content.SharedPreferences consent =
                getSharedPreferences(PREFS_CONSENT, MODE_PRIVATE);
        for (String pkg : packages) {
            if (consent.getBoolean(pkg, false)) {
                return;
            }
            try {
                android.content.pm.ApplicationInfo info =
                        getPackageManager().getApplicationInfo(pkg, 0);
                if ((info.flags & (android.content.pm.ApplicationInfo.FLAG_SYSTEM
                        | android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0) {
                    return;
                }
            } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
                // keep checking other packages for this uid
            }
        }
        throw new SecurityException(
                "OpenRCS host: calling package not consented: " + java.util.Arrays.toString(packages));
    }

    // Provider queries degrade to empty on SecurityException (host
    // lacks SMS role/permissions): clients see "no history", never
    // a fabricated success. Bodies are returned to the consented
    // same-signature caller only (checkCaller above).
    private void appendSmsMessages(java.util.List<android.os.Bundle> out, long threadId) {
        android.database.Cursor cursor = null;
        try {
            cursor = getContentResolver().query(Telephony.Sms.CONTENT_URI,
                    new String[]{Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY,
                            Telephony.Sms.DATE, Telephony.Sms.TYPE, Telephony.Sms.SUBSCRIPTION_ID},
                    Telephony.Sms.THREAD_ID + "=?",
                    new String[]{String.valueOf(threadId)}, Telephony.Sms.DATE + " ASC");
            if (cursor == null) {
                return;
            }
            while (cursor.moveToNext()) {
                android.os.Bundle bundle = new android.os.Bundle();
                long id = cursor.getLong(0);
                bundle.putString("id", "sms:" + id);
                bundle.putString("thread_id", String.valueOf(threadId));
                bundle.putString("address", cursor.isNull(1) ? null : cursor.getString(1));
                bundle.putString("body", cursor.isNull(2) ? null : cursor.getString(2));
                bundle.putLong("date_ms", cursor.getLong(3));
                bundle.putInt("box", cursor.getInt(4));
                bundle.putString("transport", Transport.SMS.name());
                bundle.putInt("sub_id", cursor.getInt(5));
                out.add(bundle);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "sms history query failed", e);
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
    }

    private void appendMmsMessages(java.util.List<android.os.Bundle> out, long threadId) {
        android.database.Cursor cursor = null;
        try {
            cursor = getContentResolver().query(Telephony.Mms.CONTENT_URI,
                    new String[]{Telephony.Mms._ID, Telephony.Mms.DATE,
                            Telephony.Mms.MESSAGE_BOX, Telephony.Mms.SUBSCRIPTION_ID},
                    Telephony.Mms.THREAD_ID + "=?",
                    new String[]{String.valueOf(threadId)}, Telephony.Mms.DATE + " ASC");
            if (cursor == null) {
                return;
            }
            while (cursor.moveToNext()) {
                android.os.Bundle bundle = new android.os.Bundle();
                long id = cursor.getLong(0);
                bundle.putString("id", "mms:" + id);
                bundle.putString("thread_id", String.valueOf(threadId));
                // MMS dates are seconds in the provider.
                bundle.putLong("date_ms", cursor.getLong(1) * 1000L);
                bundle.putInt("box", cursor.getInt(2));
                bundle.putString("transport", Transport.MMS.name());
                bundle.putInt("sub_id", cursor.getInt(3));
                bundle.putString("body", mmsTextBody(id));
                out.add(bundle);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "mms history query failed", e);
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
    }

    /** First text/plain part body of an MMS, or null. Bounded read. */
    private String mmsTextBody(long mmsId) {
        android.database.Cursor cursor = null;
        try {
            android.net.Uri partUri = Telephony.Mms.CONTENT_URI.buildUpon()
                    .appendPath(String.valueOf(mmsId)).appendPath("part").build();
            cursor = getContentResolver().query(partUri,
                    new String[]{Telephony.Mms.Part.CONTENT_TYPE, Telephony.Mms.Part.TEXT},
                    Telephony.Mms.Part.CONTENT_TYPE + "=?",
                    new String[]{"text/plain"}, null);
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(1)) {
                String text = cursor.getString(1);
                return text == null ? null : text.substring(0, Math.min(text.length(), 4096));
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "mms part query failed", e);
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return null;
    }

    private Attachment writeAttachment(byte[] bytes, String mimeType, String fileName) {
        String name = fileName == null || fileName.isEmpty() ? "attachment" : fileName;
        String safe = name.replaceAll("[^A-Za-z0-9._-]", "_");
        File dir = new File(getCacheDir(), "binder-attachments");
        dir.mkdirs();
        File out = new File(dir, System.currentTimeMillis() + "_" + safe);
        try (FileOutputStream fos = new FileOutputStream(out)) {
            fos.write(bytes);
        } catch (IOException e) {
            throw new IllegalStateException("cannot stage attachment", e);
        }
        return new Attachment(android.net.Uri.fromFile(out).toString(),
                mimeType == null ? "application/octet-stream" : mimeType,
                bytes.length, name);
    }

    /** Newest inbox MMS id, or -1. Seeds the observer so history is not replayed. */
    private long queryMaxInboxMmsId() {
        android.database.Cursor cursor = null;
        try {
            cursor = getContentResolver().query(Telephony.Mms.CONTENT_URI,
                    new String[]{Telephony.Mms._ID},
                    Telephony.Mms.MESSAGE_BOX + "=?",
                    new String[]{String.valueOf(Telephony.Mms.MESSAGE_BOX_INBOX)},
                    Telephony.Mms._ID + " DESC");
            if (cursor != null && cursor.moveToFirst()) {
                return cursor.getLong(0);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "max mms query failed", e);
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return -1;
    }

    private String mmsFromAddress(long mmsId) {
        android.database.Cursor cursor = null;
        try {
            android.net.Uri addrUri = Telephony.Mms.CONTENT_URI.buildUpon()
                    .appendPath(String.valueOf(mmsId)).appendPath("addr").build();
            cursor = getContentResolver().query(addrUri,
                    new String[]{Telephony.Mms.Addr.ADDRESS},
                    Telephony.Mms.Addr.TYPE + "=?",
                    new String[]{"137"}, null);
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) {
                return cursor.getString(0);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "mms addr query failed", e);
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return null;
    }

    private void dispatchNewInboundMms() {
        android.database.Cursor cursor = null;
        try {
            cursor = getContentResolver().query(Telephony.Mms.CONTENT_URI,
                    new String[]{Telephony.Mms._ID, Telephony.Mms.DATE,
                            Telephony.Mms.SUBSCRIPTION_ID},
                    Telephony.Mms.MESSAGE_BOX + "=? AND " + Telephony.Mms._ID + ">?",
                    new String[]{String.valueOf(Telephony.Mms.MESSAGE_BOX_INBOX),
                            String.valueOf(lastInboxMmsId)},
                    Telephony.Mms._ID + " ASC");
            if (cursor == null) {
                return;
            }
            long nowSec = System.currentTimeMillis() / 1000L;
            while (cursor.moveToNext()) {
                long id = cursor.getLong(0);
                lastInboxMmsId = id;
                // Recency guard: when provider visibility expands (e.g.
                // host gains the SMS role), older unseen rows would
                // otherwise replay as "new". Only dispatch fresh rows;
                // cursor still advances past stale ones (verified
                // backlog replay 2026-12-25: rows 8776/8778/8779).
                if (cursor.getLong(1) < nowSec - 180) {
                    continue;
                }
                String sender = mmsFromAddress(id);
                String body = mmsTextBody(id);
                Log.i(TAG, "inbound mms id=mms:" + id + " hasSender=" + (sender != null));
                for (IOpenRcsListener l : listeners) {
                    try {
                        l.onMultimediaReceived(cursor.getInt(2), sender,
                                body == null ? "" : body, cursor.getLong(1) * 1000L,
                                "mms:" + id);
                    } catch (RemoteException e) {
                        Log.w(TAG, "listener died on mms event", e);
                        listeners.remove(l);
                    }
                }
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "inbound mms scan failed", e);
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        app().smsClient().addListener(forwarder);
        app().mmsClient().addListener(forwarder);
        lastInboxMmsId = queryMaxInboxMmsId();
        mmsObserver = new android.database.ContentObserver(
                new android.os.Handler(android.os.Looper.getMainLooper())) {
            @Override
            public void onChange(boolean selfChange) {
                dispatchNewInboundMms();
            }
        };
        getContentResolver().registerContentObserver(
                Telephony.Mms.CONTENT_URI, true, mmsObserver);
        Log.i(TAG, "host service created lastInboxMms=" + lastInboxMmsId);
    }

    @Override
    public void onDestroy() {
        if (mmsObserver != null) {
            getContentResolver().unregisterContentObserver(mmsObserver);
        }
        app().smsClient().removeListener(forwarder);
        app().mmsClient().removeListener(forwarder);
        listeners.clear();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }
}
