// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.model;

/** RCS registration lifecycle. BACKOFF = retryable failure, cooling down. FAILED is terminal. */
public enum RegistrationState {
    IDLE,
    PROVISIONING,
    REGISTERING,
    REGISTERED,
    BACKOFF,
    FAILED;

    public boolean isTerminal() {
        return this == FAILED;
    }
}
