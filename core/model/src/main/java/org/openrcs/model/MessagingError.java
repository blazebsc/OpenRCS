// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.model;

/** Machine-readable failure categories. Host apps switch on these, not on strings. */
public enum MessagingError {
    NO_BACKEND(1, "No messaging backend available"),
    PERMISSION_DENIED(2, "Required permission denied"),
    NOT_REGISTERED(3, "RCS backend not registered"),
    UNSUPPORTED(4, "Feature not supported by active backend"),
    TRANSPORT_FAILURE(5, "Transport reported failure"),
    TIMEOUT(6, "Operation timed out"),
    MALFORMED_MESSAGE(7, "Malformed protocol message"),
    INVALID_STATE_TRANSITION(8, "Illegal state transition"),
    UNKNOWN(99, "Unknown error");

    private final int code;
    private final String description;

    MessagingError(int code, String description) {
        this.code = code;
        this.description = description;
    }

    public int code() {
        return code;
    }

    public String description() {
        return description;
    }
}
