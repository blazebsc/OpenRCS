// SPDX-License-Identifier: Apache-2.0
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
