// SPDX-License-Identifier: Apache-2.0
package org.openrcs.model;

/** Lifecycle of one outgoing message, as reported by the transport. */
public enum MessageStatus {
    QUEUED,
    SENDING,
    SENT,
    DELIVERED,
    READ,
    FAILED;

    public boolean isTerminal() {
        return this == READ || this == FAILED;
    }
}
