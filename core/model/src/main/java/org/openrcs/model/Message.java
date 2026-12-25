// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.model;

/** Immutable message; status changes produce a copy via {@link #withStatus}. */
public final class Message {
    private final String id;
    private final String conversationId;
    private final Participant sender;
    private final String body;
    private final long timestampMillis;
    private final Transport transport;
    private final MessageStatus status;
    private final Attachment attachment;
    /** All recipients for group sends; empty means "sender() is the sole recipient". */
    private final java.util.List<Participant> recipients;

    public Message(String id, String conversationId, Participant sender, String body,
            long timestampMillis, Transport transport, MessageStatus status,
            Attachment attachment) {
        this(id, conversationId, sender, body, timestampMillis, transport, status,
                attachment, null);
    }

    public Message(String id, String conversationId, Participant sender, String body,
            long timestampMillis, Transport transport, MessageStatus status,
            Attachment attachment, java.util.List<Participant> recipients) {
        if (id == null) {
            throw new IllegalArgumentException("id must not be null");
        }
        if (conversationId == null) {
            throw new IllegalArgumentException("conversationId must not be null");
        }
        if (sender == null) {
            throw new IllegalArgumentException("sender must not be null");
        }
        if (transport == null) {
            throw new IllegalArgumentException("transport must not be null");
        }
        if (status == null) {
            throw new IllegalArgumentException("status must not be null");
        }
        this.id = id;
        this.conversationId = conversationId;
        this.sender = sender;
        this.body = body;
        this.timestampMillis = timestampMillis;
        this.transport = transport;
        this.status = status;
        this.attachment = attachment;
        this.recipients = recipients == null
                ? java.util.Collections.<Participant>emptyList()
                : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(recipients));
    }

    public String id() {
        return id;
    }

    public String conversationId() {
        return conversationId;
    }

    public Participant sender() {
        return sender;
    }

    public String body() {
        return body;
    }

    public long timestampMillis() {
        return timestampMillis;
    }

    public Transport transport() {
        return transport;
    }

    public MessageStatus status() {
        return status;
    }

    public Attachment attachment() {
        return attachment;
    }

    /** Group recipients; empty for single-recipient messages (see sender()). */
    public java.util.List<Participant> recipients() {
        return recipients;
    }

    public Message withStatus(MessageStatus next) {
        return new Message(id, conversationId, sender, body, timestampMillis,
                transport, next, attachment, recipients);
    }
}
