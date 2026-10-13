// SPDX-License-Identifier: Apache-2.0
package org.openrcs.model;

import java.util.Objects;

/** Immutable message; status changes produce a copy via {@link #withStatus}. */
public record Message(
        String id,
        String conversationId,
        Participant sender,
        String body,
        long timestampMillis,
        Transport transport,
        MessageStatus status,
        Attachment attachment) {

    public Message {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(conversationId, "conversationId");
        Objects.requireNonNull(sender, "sender");
        Objects.requireNonNull(transport, "transport");
        Objects.requireNonNull(status, "status");
    }

    public Message withStatus(MessageStatus next) {
        return new Message(id, conversationId, sender, body, timestampMillis, transport, next, attachment);
    }
}
