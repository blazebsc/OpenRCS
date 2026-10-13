// SPDX-License-Identifier: Apache-2.0
package org.openrcs.model;

/**
 * Result of a messaging operation. Success always names the transport that
 * actually carried the traffic; Failure names a machine-readable error.
 */
public sealed interface MessagingResult<T> permits MessagingResult.Success, MessagingResult.Failure {

    record Success<T>(T value, Transport transport) implements MessagingResult<T> {
        public Success {
            if (value == null) {
                throw new IllegalArgumentException("value must not be null");
            }
            if (transport == null) {
                throw new IllegalArgumentException("transport must not be null");
            }
        }
    }

    record Failure<T>(MessagingError error, String detail) implements MessagingResult<T> {
        public Failure {
            if (error == null) {
                throw new IllegalArgumentException("error must not be null");
            }
            if (detail == null) {
                throw new IllegalArgumentException("detail must not be null");
            }
        }
    }

    static <T> MessagingResult<T> success(T value, Transport transport) {
        return new Success<>(value, transport);
    }

    static <T> MessagingResult<T> failure(MessagingError error, String detail) {
        return new Failure<>(error, detail);
    }
}
