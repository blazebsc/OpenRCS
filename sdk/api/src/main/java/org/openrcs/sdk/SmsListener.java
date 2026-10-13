// SPDX-License-Identifier: Apache-2.0
package org.openrcs.sdk;

import org.openrcs.model.Message;
import org.openrcs.model.MessageStatus;
import org.openrcs.model.MessagingResult;

import java.util.concurrent.CompletableFuture;

/**
 * Host-side events. All callbacks arrive on an executor owned by the client
 * implementation; hosts must return quickly and never block.
 */
public interface SmsListener {
    void onTextReceived(ReceivedText text);

    void onSendStatus(String messageId, MessageStatus status, MessagingResult<Message> result);
}
