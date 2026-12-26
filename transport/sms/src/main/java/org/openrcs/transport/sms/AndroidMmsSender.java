// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.transport.sms;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Telephony;
import android.telephony.CarrierConfigManager;
import android.telephony.PhoneNumberUtils;
import android.telephony.SmsManager;
import android.telephony.SubscriptionManager;

import org.openrcs.model.Attachment;
import org.openrcs.model.Message;
import org.openrcs.model.MessageStatus;
import org.openrcs.model.MessagingError;
import org.openrcs.model.MessagingResult;
import org.openrcs.model.Transport;
import org.openrcs.sdk.MmsClient;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * MMS sending via the public SmsManager.sendMultimediaMessage API:
 * write Telephony.Mms provider rows (outbox), then hand the Uri to the
 * platform MmsService, which does the APN network + MMSC transfer.
 * The host app registers a manifest receiver for {@link #ACTION_MMS_SENT}
 * and forwards its result code to {@link #onSentResult} (same pattern
 * as AndroidSmsSender / SentReceiver).
 *
 * Limits: multiple recipients (group MMS; one Addr row each),
 * one attachment, no subject.
 */
public final class AndroidMmsSender implements MmsClient.Sender {

    public static final String ACTION_MMS_SENT = "org.openrcs.transport.sms.MMS_SENT";
    public static final String EXTRA_MESSAGE_ID = "openrcs.message_id";
    public static final String EXTRA_MMS_URI = "openrcs.mms_uri";

    private static final String MULTIPART_RELATED = "application/vnd.wap.multipart.related";
    private static final int MESSAGE_TYPE_SEND_REQ = 128;
    private static final int ADDR_TYPE_FROM = 137;
    private static final int ADDR_TYPE_TO = 151;
    // AOSP PduPersister placeholder; MmsService substitutes the real MSISDN.
    private static final String INSERT_ADDRESS_TOKEN = "insert-address-token";

    private static final class PendingSend {
        final Message message;
        final CompletableFuture<MessagingResult<Message>> future;
        final Uri mmsUri;

        PendingSend(Message message, CompletableFuture<MessagingResult<Message>> future, Uri mmsUri) {
            this.message = message;
            this.future = future;
            this.mmsUri = mmsUri;
        }
    }

    private final Context context;
    private final ConcurrentHashMap<String, PendingSend> pending = new ConcurrentHashMap<>();

    public AndroidMmsSender(Context context) {
        if (context == null) {
            throw new IllegalArgumentException("context must not be null");
        }
        this.context = context.getApplicationContext();
    }

    /**
     * Ordered, de-duplicated recipient addresses for a message:
     * recipients() when present (group), else the single sender().
     * Pure (no Android calls) so it is JVM-testable.
     */
    static java.util.List<String> recipientAddresses(Message message) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (org.openrcs.model.Participant participant : message.recipients()) {
            if (participant != null && participant.address() != null
                    && !out.contains(participant.address())) {
                out.add(participant.address());
            }
        }
        if (out.isEmpty() && message.sender() != null
                && message.sender().address() != null) {
            out.add(message.sender().address());
        }
        return out;
    }

    @Override
    public CompletableFuture<MessagingResult<Message>> sendMultimedia(int subscriptionId, Message message) {
        CompletableFuture<MessagingResult<Message>> future = new CompletableFuture<>();
        java.util.List<String> recipients = recipientAddresses(message);
        if (recipients.isEmpty()) {
            future.complete(MessagingResult.failure(
                    MessagingError.TRANSPORT_FAILURE, "malformed recipient address"));
            return future;
        }
        for (String address : recipients) {
            if (!PhoneNumberUtils.isWellFormedSmsAddress(address)) {
                future.complete(MessagingResult.failure(
                        MessagingError.TRANSPORT_FAILURE, "malformed recipient address"));
                return future;
            }
        }
        SmsManager manager = managerFor(subscriptionId);
        MmsComposer.Composition composition;
        try {
            composition = MmsComposer.compose(message.body(), message.attachment(),
                    maxMessageSize(manager));
        } catch (IllegalArgumentException e) {
            future.complete(MessagingResult.failure(
                    MessagingError.TRANSPORT_FAILURE, e.getMessage()));
            return future;
        }
        Uri mmsUri;
        try {
            mmsUri = insertRows(composition, recipients, subscriptionId);
        } catch (SecurityException e) {
            future.complete(MessagingResult.failure(
                    MessagingError.PERMISSION_DENIED, "MMS provider write denied"));
            return future;
        } catch (IOException | RuntimeException e) {
            future.complete(MessagingResult.failure(
                    MessagingError.TRANSPORT_FAILURE, "MMS provider write failed: " + e.getMessage()));
            return future;
        }
        pending.put(message.id(), new PendingSend(message, future, mmsUri));
        Intent sentIntent = new Intent(ACTION_MMS_SENT)
                .setPackage(context.getPackageName())
                .putExtra(EXTRA_MESSAGE_ID, message.id())
                .putExtra(EXTRA_MMS_URI, mmsUri.toString());
        int flags = Build.VERSION.SDK_INT >= 31
                ? PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                : PendingIntent.FLAG_UPDATE_CURRENT;
        // Per-message requestCode (see AndroidSmsSender): PI identity
        // ignores extras, concurrent sends would otherwise collide.
        PendingIntent sentPI = PendingIntent.getBroadcast(context,
                message.id().hashCode(), sentIntent, flags);
        try {
            android.util.Log.d("OpenRCS-MMS", "sub=" + subscriptionId
                    + " parts=" + composition.parts().size()
                    + " bytes=" + composition.totalBytes());
            manager.sendMultimediaMessage(context, mmsUri, null, new Bundle(), sentPI);
        } catch (SecurityException e) {
            failBeforeSend(message.id(), MessagingError.PERMISSION_DENIED, "SEND_SMS denied");
        } catch (RuntimeException e) {
            failBeforeSend(message.id(), MessagingError.TRANSPORT_FAILURE,
                    "sendMultimediaMessage failed: " + e.getMessage());
        }
        return future;
    }

    /** Called by the host's manifest receiver with its own result code. */
    public void onSentResult(String messageId, int resultCode) {
        PendingSend send = messageId == null ? null : pending.remove(messageId);
        if (send == null) {
            return;
        }
        android.util.Log.d("OpenRCS-MMS", "result=" + resultCode);
        if (resultCode == Activity.RESULT_OK) {
            updateMessageBox(send.mmsUri, Telephony.Mms.MESSAGE_BOX_SENT);
            send.future.complete(MessagingResult.success(
                    send.message.withStatus(MessageStatus.SENT), Transport.MMS));
        } else {
            updateMessageBox(send.mmsUri, Telephony.Mms.MESSAGE_BOX_FAILED);
            send.future.complete(MessagingResult.failure(
                    MessagingError.TRANSPORT_FAILURE, "mms result=" + resultCode));
        }
    }

    private void failBeforeSend(String messageId, MessagingError error, String detail) {
        PendingSend send = pending.remove(messageId);
        if (send == null) {
            return;
        }
        deleteQuietly(send.mmsUri);
        send.future.complete(MessagingResult.failure(error, detail));
    }

    private SmsManager managerFor(int subscriptionId) {
        if (subscriptionId == SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            return SmsManager.getDefault();
        }
        try {
            return SmsManager.getSmsManagerForSubscriptionId(subscriptionId);
        } catch (IllegalArgumentException e) {
            return SmsManager.getDefault();
        }
    }

    private static long maxMessageSize(SmsManager manager) {
        try {
            Bundle config = manager.getCarrierConfigValues();
            long value = config.getInt(
                    CarrierConfigManager.KEY_MMS_MAX_MESSAGE_SIZE_INT, 0);
            if (value > 0) {
                return value;
            }
        } catch (RuntimeException ignored) {
            // fall through to the conservative default
        }
        return MmsComposer.DEFAULT_MAX_BYTES;
    }

    private Uri insertRows(MmsComposer.Composition composition, java.util.List<String> recipients,
            int subscriptionId) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        long threadId = recipients.size() == 1
                ? Telephony.Threads.getOrCreateThreadId(context, recipients.get(0))
                : Telephony.Threads.getOrCreateThreadId(context,
                        new java.util.LinkedHashSet<>(recipients));

        ContentValues mms = new ContentValues();
        mms.put(Telephony.Mms.CONTENT_TYPE, MULTIPART_RELATED);
        mms.put(Telephony.Mms.MESSAGE_TYPE, MESSAGE_TYPE_SEND_REQ);
        mms.put(Telephony.Mms.MESSAGE_BOX, Telephony.Mms.MESSAGE_BOX_OUTBOX);
        mms.put(Telephony.Mms.THREAD_ID, threadId);
        mms.put(Telephony.Mms.DATE, System.currentTimeMillis() / 1000L);
        mms.put(Telephony.Mms.READ, 1);
        mms.put(Telephony.Mms.SEEN, 1);
        mms.put(Telephony.Mms.MESSAGE_SIZE, composition.totalBytes());
        // DB stores MMS version as (major<<4)|minor; 18 = 1.2. Omitting it
        // loads as 0 and fails PduHeaders validation in the platform
        // persister (verified against AOSP PduPersister).
        mms.put(Telephony.Mms.MMS_VERSION, 18);
        // Transaction-ID is mandatory for the platform composer; rows
        // written by PduPersister always carry it (and message class).
        mms.put(Telephony.Mms.TRANSACTION_ID,
                java.util.UUID.randomUUID().toString());
        mms.put(Telephony.Mms.MESSAGE_CLASS, "personal");
        if (subscriptionId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            mms.put(Telephony.Mms.SUBSCRIPTION_ID, subscriptionId);
        }
        Uri mmsUri = resolver.insert(Telephony.Mms.CONTENT_URI, mms);
        if (mmsUri == null) {
            throw new IllegalStateException("MMS insert returned null Uri");
        }
        String mid = mmsUri.getLastPathSegment();
        try {
            // Addr Uri built manually: Addr.getAddrUriForMessage needs
            // API 30, this module's minSdk is 24 (lint NewApi). Same
            // Uri AOSP PduPersister uses: content://mms/{id}/addr.
            Uri addrBase = Telephony.Mms.CONTENT_URI.buildUpon()
                    .appendPath(mid).appendPath("addr").build();
            for (String recipient : recipients) {
                ContentValues addr = new ContentValues();
                addr.put(Telephony.Mms.Addr.ADDRESS, recipient);
                addr.put(Telephony.Mms.Addr.TYPE, ADDR_TYPE_TO);
                addr.put(Telephony.Mms.Addr.CHARSET, MmsComposer.CHARSET_UTF8);
                resolver.insert(addrBase, addr);
            }

            ContentValues from = new ContentValues();
            from.put(Telephony.Mms.Addr.ADDRESS, INSERT_ADDRESS_TOKEN);
            from.put(Telephony.Mms.Addr.TYPE, ADDR_TYPE_FROM);
            from.put(Telephony.Mms.Addr.CHARSET, MmsComposer.CHARSET_UTF8);
            resolver.insert(addrBase, from);

            // Per-message part Uri (content://mms/{id}/part), as AOSP's
            // PduPersister uses. Samsung's provider rejects the global
            // content://mms/part Uri with "invalid request" (verified
            // on-device 2026-12-24).
            Uri partBase = Telephony.Mms.CONTENT_URI.buildUpon()
                    .appendPath(mid).appendPath("part").build();
            for (MmsComposer.Part part : composition.parts()) {
                ContentValues values = new ContentValues();
                values.put(Telephony.Mms.Part.MSG_ID, Long.parseLong(mid));
                values.put(Telephony.Mms.Part.SEQ, part.seq());
                values.put(Telephony.Mms.Part.CONTENT_TYPE, part.contentType());
                if (part.name() != null) {
                    values.put(Telephony.Mms.Part.NAME, part.name());
                }
                if (part.charset() != 0) {
                    values.put(Telephony.Mms.Part.CHARSET, part.charset());
                }
                if (part.text() != null) {
                    values.put(Telephony.Mms.Part.TEXT, part.text());
                }
                Uri partUri = resolver.insert(partBase, values);
                if (partUri == null) {
                    throw new IllegalStateException("MMS part insert returned null Uri");
                }
                if (part.attachment() != null) {
                    writeAttachmentBytes(partUri, part.attachment());
                }
            }
        } catch (IOException | RuntimeException e) {
            deleteQuietly(mmsUri);
            throw e;
        }
        return mmsUri;
    }

    private void writeAttachmentBytes(Uri partUri, Attachment attachment) throws IOException {
        InputStream in = openAttachment(attachment.contentUri());
        if (in == null) {
            throw new IOException("cannot open attachment");
        }
        OutputStream out = context.getContentResolver().openOutputStream(partUri, "w");
        if (out == null) {
            in.close();
            throw new IOException("cannot open part for writing");
        }
        try (InputStream input = in; OutputStream output = out) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
        }
    }

    private InputStream openAttachment(String uriString) throws IOException {
        if (uriString.startsWith(ContentResolver.SCHEME_CONTENT)) {
            return context.getContentResolver().openInputStream(Uri.parse(uriString));
        }
        if (uriString.startsWith(ContentResolver.SCHEME_FILE)) {
            String path = Uri.parse(uriString).getPath();
            return path == null ? null : new FileInputStream(new File(path));
        }
        return new FileInputStream(new File(uriString));
    }

    private void updateMessageBox(Uri mmsUri, int messageBox) {
        try {
            ContentValues values = new ContentValues();
            values.put(Telephony.Mms.MESSAGE_BOX, messageBox);
            context.getContentResolver().update(mmsUri, values, null, null);
        } catch (RuntimeException e) {
            android.util.Log.d("OpenRCS-MMS", "provider update failed: " + e.getMessage());
        }
    }

    private void deleteQuietly(Uri mmsUri) {
        try {
            context.getContentResolver().delete(mmsUri, null, null);
        } catch (RuntimeException ignored) {
            // best-effort cleanup of a row that never reached the MMSC
        }
    }
}
