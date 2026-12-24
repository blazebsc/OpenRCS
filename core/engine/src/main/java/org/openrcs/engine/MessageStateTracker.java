// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.engine;

import org.openrcs.model.Message;
import org.openrcs.model.MessageStatus;
import org.openrcs.model.MessagingError;
import org.openrcs.model.MessagingResult;

/**
 * Enforces legal outgoing-message transitions. Terminal states
 * (READ, FAILED) are immutable; anything else advancing to
 * FAILED is always allowed so failures are never masked.
 */
public final class MessageStateTracker {

    private MessageStateTracker() {
    }

    public static MessagingResult<Message> advance(Message message, MessageStatus next) {
        MessageStatus current = message.status();
        if (current == next) {
            return MessagingResult.success(message, message.transport());
        }
        if (current.isTerminal()) {
            return MessagingResult.failure(MessagingError.INVALID_STATE_TRANSITION,
                    "message " + message.id() + " is terminal in " + current);
        }
        if (next == MessageStatus.FAILED) {
            return MessagingResult.success(message.withStatus(next), message.transport());
        }
        if (next.ordinal() == current.ordinal() + 1) {
            return MessagingResult.success(message.withStatus(next), message.transport());
        }
        return MessagingResult.failure(MessagingError.INVALID_STATE_TRANSITION,
                "message " + message.id() + ": " + current + " -> " + next);
    }
}
