// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.transport.sms;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.provider.Telephony;
import android.telephony.SmsManager;
import android.telephony.SmsMessage;

import org.openrcs.model.Message;
import org.openrcs.model.MessageStatus;
import org.openrcs.model.MessagingError;
import org.openrcs.model.MessagingResult;
import org.openrcs.model.Transport;
import org.openrcs.sdk.ReceivedText;
import org.openrcs.sdk.SmsClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Android SmsManager transport: sending side of {@link SmsClient}. Register
 * {@link #sentReceiver} for {@link #ACTION_SENT} in the host app and call
 * {@link #onInboundIntent} from the SMS_DELIVER receiver. Each SMS_DELIVER
 * intent carries one complete message, so the batch is reassembled with
 * positional sequence numbers and validated by {@link SmsAssembler}.
 */
public final class AndroidSmsSender implements SmsClient.Sender {

    public static final String ACTION_SENT = "org.openrcs.transport.sms.SMS_SENT";
    public static final String ACTION_DELIVERED = "org.openrcs.transport.sms.SMS_DELIVERED";
    public static final String EXTRA_MESSAGE_ID = "openrcs.message_id";

    private static final class PendingSend {
        final Message message;
        final CompletableFuture<MessagingResult<Message>> future;

        PendingSend(Message message, CompletableFuture<MessagingResult<Message>> future) {
            this.message = message;
            this.future = future;
        }
    }

    private final Context context;
    private final boolean writeSentToProvider;
    private final Map<String, PendingSend> pending = new ConcurrentHashMap<>();

    public AndroidSmsSender(Context context) {
        this(context, true);
    }

    /**
     * @param writeSentToProvider false for embedders (e.g. Fossify) that
     *     insert and status-track their own provider row; the default
     *     true serves standalone hosts whose sender owns the row.
     */
    public AndroidSmsSender(Context context, boolean writeSentToProvider) {
        if (context == null) {
            throw new IllegalArgumentException("context must not be null");
        }
        this.context = context.getApplicationContext();
        this.writeSentToProvider = writeSentToProvider;
    }

    @Override
    public CompletableFuture<MessagingResult<Message>> sendText(int subscriptionId, Message message) {
        CompletableFuture<MessagingResult<Message>> future = new CompletableFuture<>();
        pending.put(message.id(), new PendingSend(message, future));
        try {
            SmsManager manager;
            if (subscriptionId == android.telephony.SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
                manager = SmsManager.getDefault();
            } else {
                try {
                    manager = SmsManager.getSmsManagerForSubscriptionId(subscriptionId);
                } catch (IllegalArgumentException e) {
                    manager = SmsManager.getDefault();
                }
            }
            android.util.Log.d("OpenRCS-Send", "sub=" + subscriptionId
                    + " parts via " + manager.getSubscriptionId());
            ArrayList<String> parts = manager.divideMessage(message.body());
            ArrayList<PendingIntent> sent = new ArrayList<>(parts.size());
            ArrayList<PendingIntent> delivered = new ArrayList<>(parts.size());
            int flags = Build.VERSION.SDK_INT >= 31
                    ? PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                    : PendingIntent.FLAG_UPDATE_CURRENT;
            for (int i = 0; i < parts.size(); i++) {
                Intent sentIntent = new Intent(ACTION_SENT)
                        .setPackage(context.getPackageName())
                        .putExtra(EXTRA_MESSAGE_ID, message.id());
                Intent deliveredIntent = new Intent(ACTION_DELIVERED)
                        .setPackage(context.getPackageName())
                        .putExtra(EXTRA_MESSAGE_ID, message.id());
                // Per-message requestCode: PI identity ignores extras, so
                // concurrent sends (group fan-out) would otherwise share
                // one PI and results would carry the first id (found on
                // device 2026-12-26). Data Uris were tried first but break
                // implicit-broadcast matching to receivers without <data>
                // filters (sentPIs silently dropped) — requestCode is safe.
                int requestCode = message.id().hashCode() * 31 + i;
                sent.add(PendingIntent.getBroadcast(context, requestCode, sentIntent, flags));
                delivered.add(PendingIntent.getBroadcast(context, requestCode, deliveredIntent, flags));
            }
            String address = message.sender().address();
            boolean wellFormed = android.telephony.PhoneNumberUtils.isWellFormedSmsAddress(address);
            android.util.Log.d("OpenRCS-Send", "addrLen=" + (address == null ? -1 : address.length())
                    + " wellFormed=" + wellFormed);
            if (!wellFormed) {
                pending.remove(message.id());
                future.complete(MessagingResult.failure(
                        MessagingError.TRANSPORT_FAILURE, "malformed recipient address"));
                return future;
            }
            if (parts.size() == 1) {
                manager.sendTextMessage(address, null, parts.get(0), sent.get(0), delivered.get(0));
            } else {
                manager.sendMultipartTextMessage(address, null, parts, sent, delivered);
            }
        } catch (SecurityException e) {
            pending.remove(message.id());
            future.complete(MessagingResult.failure(
                    MessagingError.PERMISSION_DENIED, "SEND_SMS denied"));
        } catch (RuntimeException e) {
            pending.remove(message.id());
            future.complete(MessagingResult.failure(
                    MessagingError.TRANSPORT_FAILURE, String.valueOf(e.getMessage())));
        }
        return future;
    }

    /** Wire in the host app: register for ACTION_SENT. */
    public final BroadcastReceiver sentReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context ctx, Intent intent) {
            android.util.Log.d("OpenRCS-Send", "sentPI id="
                    + intent.getStringExtra(EXTRA_MESSAGE_ID)
                    + " result=" + getResultCode()
                    + " pending=" + pending.containsKey(intent.getStringExtra(EXTRA_MESSAGE_ID)));
            onSentResult(intent.getStringExtra(EXTRA_MESSAGE_ID), getResultCode());
        }
    };

    public final BroadcastReceiver deliveredReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context ctx, Intent intent) {
            // Delivery is informational for the send future (completes at
            // SENT) but drives DELIVERED status via the callback.
            onDeliveredResult(intent.getStringExtra(EXTRA_MESSAGE_ID), getResultCode());
        }
    };

    public void onSentResult(String messageId, int resultCode) {
        android.util.Log.d("OpenRCS-Send", "sentPI id=" + messageId
                + " result=" + resultCode + " pending=" + pending.containsKey(messageId));
        PendingSend send = pending.remove(messageId);
        if (send == null) {
            return;
        }
        if (resultCode == Activity.RESULT_OK) {
            writeSentToProvider(send.message);
            send.future.complete(MessagingResult.success(
                    send.message.withStatus(MessageStatus.SENT), Transport.SMS));
        } else {
            send.future.complete(MessagingResult.failure(
                    MessagingError.TRANSPORT_FAILURE, "sent result=" + resultCode));
        }
    }

    private volatile java.util.function.Consumer<String> deliveredCallback;

    /** Host wires this to SmsClient.dispatchDelivered (delivery receipts). */
    public void setDeliveredCallback(java.util.function.Consumer<String> callback) {
        this.deliveredCallback = callback;
    }

    public void onDeliveredResult(String messageId, int resultCode) {
        android.util.Log.d("OpenRCS-Send", "deliveredPI id=" + messageId
                + " result=" + resultCode);
        java.util.function.Consumer<String> callback = deliveredCallback;
        if (resultCode == Activity.RESULT_OK && callback != null) {
            callback.accept(messageId);
        }
    }

    /** Default SMS apps persist outbound SMS themselves; otherwise history loses them. */
    private void writeSentToProvider(Message message) {
        if (!writeSentToProvider) {
            return;
        }
        try {
            android.content.ContentValues values = new android.content.ContentValues();
            values.put(android.provider.Telephony.Sms.ADDRESS, message.sender().address());
            values.put(android.provider.Telephony.Sms.BODY, message.body());
            values.put(android.provider.Telephony.Sms.DATE, System.currentTimeMillis());
            context.getContentResolver().insert(android.provider.Telephony.Sms.Sent.CONTENT_URI, values);
        } catch (SecurityException | IllegalArgumentException e) {
            android.util.Log.d("OpenRCS-Send", "provider write failed: " + e);
        }
    }

    /**
     * Parses one SMS_DELIVER intent into a {@link ReceivedText}.
     * Returns null when the intent carries no usable SMS.
     */
    public static ReceivedText onInboundIntent(Intent intent) {
        SmsMessage[] messages = Telephony.Sms.Intents.getMessagesFromIntent(intent);
        if (messages == null || messages.length == 0) {
            return null;
        }
        String sender = "";
        List<SmsAssembler.Segment> segments = new ArrayList<>(messages.length);
        for (int i = 0; i < messages.length; i++) {
            SmsMessage message = messages[i];
            if (message == null) {
                continue;
            }
            if (sender.isEmpty() && message.getOriginatingAddress() != null) {
                sender = message.getOriginatingAddress();
            }
            String body = message.getMessageBody() == null ? "" : message.getMessageBody();
            segments.add(new SmsAssembler.Segment(i + 1, messages.length, body));
        }
        if (segments.isEmpty()) {
            return null;
        }
        return new ReceivedText(0, sender, SmsAssembler.assemble(segments),
                System.currentTimeMillis());
    }
}
