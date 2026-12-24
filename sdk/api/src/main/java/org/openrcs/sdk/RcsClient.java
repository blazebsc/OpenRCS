// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.sdk;

import org.openrcs.model.ContactCapabilities;
import org.openrcs.model.Message;
import org.openrcs.model.MessagingResult;
import org.openrcs.model.RegistrationState;

import java.util.concurrent.CompletableFuture;

/**
 * RCS backend contract. Implementations must report {@link RegistrationState}
 * honestly and return {@code UNSUPPORTED} for capabilities the backend did
 * not confirm — never a faked success.
 */
public interface RcsClient {

    RegistrationState registrationState();

    void addListener(RcsListener listener);

    void removeListener(RcsListener listener);

    /** Starts provisioning/registration. Repeats are idempotent. */
    void connect();

    void disconnect();

    CompletableFuture<ContactCapabilities> capabilities(String address);

    CompletableFuture<MessagingResult<Message>> send(Message message);
}
