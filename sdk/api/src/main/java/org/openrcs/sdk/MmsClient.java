// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.sdk;

import org.openrcs.model.Attachment;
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
 * Sending side of MMS, mirroring {@link SmsClient}. Implemented by the
 * host's transport (transport:sms provides the Android
 * SmsManager/provider one). Inbound MMS arrives through the platform
 * provider, so listeners here receive send-status events only.
 *
 * Limits: multiple recipients (group MMS) supported via the
 * list overload; one attachment (nullable), no subject
 * (the Message model has no subject field).
 */
public final class MmsClient {

    /** Implemented once per platform. Must complete the future exactly once. */
    public interface Sender {
        CompletableFuture<MessagingResult<Message>> sendMultimedia(int subscriptionId, Message message);
    }

    private final Sender sender;
    private final CopyOnWriteArrayList<SmsListener> listeners = new CopyOnWriteArrayList<>();

    public MmsClient(Sender sender) {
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

    /** Sends one MMS; the message id is assigned here so status events join up. */
    public CompletableFuture<MessagingResult<Message>> sendMultimedia(
            int subscriptionId, String conversationId, String to, String text,
            Attachment attachment) {
        return sendMultimedia(subscriptionId, conversationId,
                java.util.Collections.singletonList(to), text, attachment);
    }

    /**
     * Sends a group MMS to multiple recipients. The first recipient
     * also occupies Message.sender() (single-recipient compat);
     * the full ordered, de-duplicated list is in recipients().
     */
    public CompletableFuture<MessagingResult<Message>> sendMultimedia(
            int subscriptionId, String conversationId, java.util.List<String> recipients,
            String text, Attachment attachment) {
        if (recipients == null || recipients.isEmpty()) {
            throw new IllegalArgumentException("recipients must not be empty");
        }
        java.util.List<Participant> participants = new java.util.ArrayList<>();
        for (String address : recipients) {
            Participant participant = new Participant(address, null);
            if (!participants.contains(participant)) {
                participants.add(participant);
            }
        }
        Message message = new Message(UUID.randomUUID().toString(), conversationId,
                participants.get(0), text, System.currentTimeMillis(),
                Transport.MMS, MessageStatus.QUEUED, attachment, participants);
        return send(subscriptionId, message);
    }

    /**
     * Sends a caller-built message (id already assigned). Used by the
     * Binder host, which must return the id to its client synchronously;
     * status events still dispatch through this client's listeners.
     */
    public CompletableFuture<MessagingResult<Message>> send(int subscriptionId, Message message) {
        return sender.sendMultimedia(subscriptionId, message).whenComplete((result, error) -> {
            if (result instanceof MessagingResult.Success) {
                Message sent = ((MessagingResult.Success<Message>) result).value();
                dispatchStatus(sent.id(), sent.status(), result);
            } else if (result instanceof MessagingResult.Failure) {
                MessagingResult.Failure<Message> failure = (MessagingResult.Failure<Message>) result;
                dispatchStatus(message.id(), MessageStatus.FAILED,
                        MessagingResult.failure(failure.error(), failure.detail()));
            } else {
                dispatchStatus(message.id(), MessageStatus.FAILED,
                        MessagingResult.failure(MessagingError.UNKNOWN, String.valueOf(error)));
            }
        });
    }

    private void dispatchStatus(String id, MessageStatus status, MessagingResult<Message> result) {
        for (SmsListener listener : listeners) {
            listener.onSendStatus(id, status, result);
        }
    }
}
