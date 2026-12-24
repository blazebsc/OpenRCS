// SPDX-License-Identifier: GPL-3.0-only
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
