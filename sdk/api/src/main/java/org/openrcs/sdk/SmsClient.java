// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.sdk;

import org.openrcs.model.Message;
import org.openrcs.model.MessageStatus;
import org.openrcs.model.MessagingError;
import org.openrcs.model.MessagingResult;
import org.openrcs.model.Participant;
import org.openrcs.model.Transport;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Sending side of SMS. Implemented by the host's transport
 * (transport:sms provides the Android SmsManager one). Inbound dispatch is
 * transport-independent: the host calls {@link #dispatchReceived} from its
 * SMS_DELIVER receiver.
 */
public final class SmsClient {

    /** Implemented once per platform. Must complete the future exactly once. */
    public interface Sender {
        CompletableFuture<MessagingResult<Message>> sendText(int subscriptionId, Message message);
    }

    private final Sender sender;
    private final CopyOnWriteArrayList<SmsListener> listeners = new CopyOnWriteArrayList<>();

    // Sent messages awaiting a delivery receipt, eldest evicted past cap
    // (numbers that never send delivery reports must not leak forever).
    private final java.util.Map<String, Message> awaitingDelivery =
            java.util.Collections.synchronizedMap(
                    new java.util.LinkedHashMap<String, Message>(16, 0.75f, true) {
                        @Override
                        protected boolean removeEldestEntry(java.util.Map.Entry<String, Message> eldest) {
                            return size() > 128;
                        }
                    });

    public SmsClient(Sender sender) {
        if (sender == null) {
            throw new IllegalArgumentException("sender must not be null");
        }
        this.sender = sender;
    }

    public void addListener(SmsListener listener) {
        listeners.add(listener);
    }

    public void removeListener(SmsListener listener) {
        listeners.remove(listener);
    }

    /**
     * Group SMS fan-out: SMS has no group primitive (provider
     * threads are 1:1), so this sends one SMS per recipient, each
     * with its own message id and status events. The returned
     * future completes with one result per recipient (failures
     * included as Failure entries, never exceptional). Group
     * conversations with shared threading belong on MMS/RCS.
     */
    public CompletableFuture<java.util.List<MessagingResult<Message>>> sendTextGroup(
            int subscriptionId, String conversationId, java.util.List<String> recipients,
            String body) {
        if (recipients == null || recipients.isEmpty()) {
            throw new IllegalArgumentException("recipients must not be empty");
        }
        java.util.List<CompletableFuture<MessagingResult<Message>>> futures = new java.util.ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (String to : recipients) {
            if (to == null || !seen.add(to)) {
                continue;
            }
            futures.add(sendText(subscriptionId, conversationId, to, body)
                    .handle((result, error) -> error != null
                            ? MessagingResult.<Message>failure(MessagingError.UNKNOWN,
                                    String.valueOf(error))
                            : result));
        }
        if (futures.isEmpty()) {
            throw new IllegalArgumentException("recipients must not be empty");
        }
        return CompletableFuture
                .allOf(futures.toArray(new CompletableFuture[0]))
                .thenApply(ignored -> {
                    java.util.List<MessagingResult<Message>> results = new java.util.ArrayList<>();
                    for (CompletableFuture<MessagingResult<Message>> future : futures) {
                        results.add(future.join());
                    }
                    return results;
                });
    }

    /** Sends one SMS; the message id is assigned here so status events join up. */
    public CompletableFuture<MessagingResult<Message>> sendText(
            int subscriptionId, String conversationId, String to, String body) {
        Message message = new Message(UUID.randomUUID().toString(), conversationId,
                new Participant(to, null), body, System.currentTimeMillis(),
                Transport.SMS, MessageStatus.QUEUED, null);
        return send(subscriptionId, message);
    }

    /**
     * Sends a caller-built message (id already assigned). Used by the
     * Binder host, which must return the id to its client synchronously;
     * status events still dispatch through this client's listeners.
     */
    public CompletableFuture<MessagingResult<Message>> send(int subscriptionId, Message message) {
        return sender.sendText(subscriptionId, message).whenComplete((result, error) -> {
            if (result instanceof MessagingResult.Success) {
                Message sent = ((MessagingResult.Success<Message>) result).value();
                awaitingDelivery.put(sent.id(), sent);
                dispatchStatus(sent.id(), sent.status(), result);
            } else if (result instanceof MessagingResult.Failure) {
                MessagingResult.Failure<Message> failure = (MessagingResult.Failure<Message>) result;
                awaitingDelivery.remove(message.id());
                dispatchStatus(message.id(), MessageStatus.FAILED,
                        MessagingResult.failure(failure.error(), failure.detail()));
            } else {
                awaitingDelivery.remove(message.id());
                dispatchStatus(message.id(), MessageStatus.FAILED,
                        MessagingResult.failure(MessagingError.UNKNOWN, String.valueOf(error)));
            }
        });
    }

    /**
     * Delivery receipt from the transport (wired by the host app from
     * its delivered-PendingIntent receiver). Dispatches DELIVERED to
     * listeners once; unknown/stale ids are ignored.
     */
    public void dispatchDelivered(String messageId) {
        Message sent = messageId == null ? null : awaitingDelivery.remove(messageId);
        if (sent == null) {
            return;
        }
        dispatchStatus(sent.id(), MessageStatus.DELIVERED,
                MessagingResult.success(sent.withStatus(MessageStatus.DELIVERED), Transport.SMS));
    }

    /** Called by the host's SMS receiver for every inbound segment batch. */
    public void dispatchReceived(ReceivedText text) {
        for (SmsListener listener : listeners) {
            listener.onTextReceived(text);
        }
    }

    private void dispatchStatus(String id, MessageStatus status, MessagingResult<Message> result) {
        for (SmsListener listener : listeners) {
            listener.onSendStatus(id, status, result);
        }
    }
}
