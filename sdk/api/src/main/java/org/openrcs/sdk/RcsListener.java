// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.sdk;

import org.openrcs.model.ContactCapabilities;
import org.openrcs.model.Message;
import org.openrcs.model.MessageStatus;
import org.openrcs.model.RegistrationState;

/** RCS-side events. See {@link SmsListener} for threading rules. */
public interface RcsListener {
    void onRegistrationChanged(RegistrationState state);

    void onMessageReceived(Message message);

    void onMessageStatusChanged(String messageId, MessageStatus status);

    void onCapabilityChanged(ContactCapabilities capabilities);
}
