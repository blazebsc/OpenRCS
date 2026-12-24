// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.transport.rcsdirect;

import org.openrcs.model.ContactCapabilities;
import org.openrcs.model.Message;
import org.openrcs.model.MessagingResult;

import java.util.concurrent.CompletableFuture;

/**
 * Carrier-facing provisioning/registration/signalling driver. The default
 * methods report honestly: capabilities default to unknown, sending defaults
 * to unsupported. A real driver (JNI over rust-rcs-core) overrides them;
 * tests use fakes. A driver must never report success it did not perform.
 */
public interface ProvisioningDriver {

    CompletableFuture<Boolean> provision();

    CompletableFuture<Boolean> register();

    default CompletableFuture<ContactCapabilities> queryCapabilities(String address) {
        return CompletableFuture.completedFuture(ContactCapabilities.unknown(address));
    }

    default CompletableFuture<MessagingResult<Message>> send(Message message) {
        return CompletableFuture.completedFuture(MessagingResult.failure(
                org.openrcs.model.MessagingError.UNSUPPORTED, "driver has no send path"));
    }

    /** Native drivers call back inbound events here. Default ignores them. */
    default void setInbound(RcsInbound inbound) {
    }
}
