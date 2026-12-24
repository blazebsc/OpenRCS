// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.model;

/**
 * Result of a messaging operation. Success always names the transport that
 * actually carried the traffic; Failure names a machine-readable error.
 *
 * Plain classes (not records/sealed): java.lang.Record needs API 34, and
 * this SDK supports API 23+. Accessor names intentionally match what a
 * future record migration would use.
 */
public abstract class MessagingResult<T> {

    private MessagingResult() {
    }

    public static final class Success<T> extends MessagingResult<T> {
        private final T value;
        private final Transport transport;

        public Success(T value, Transport transport) {
            if (value == null) {
                throw new IllegalArgumentException("value must not be null");
            }
            if (transport == null) {
                throw new IllegalArgumentException("transport must not be null");
            }
            this.value = value;
            this.transport = transport;
        }

        public T value() {
            return value;
        }

        public Transport transport() {
            return transport;
        }
    }

    public static final class Failure<T> extends MessagingResult<T> {
        private final MessagingError error;
        private final String detail;

        public Failure(MessagingError error, String detail) {
            if (error == null) {
                throw new IllegalArgumentException("error must not be null");
            }
            if (detail == null) {
                throw new IllegalArgumentException("detail must not be null");
            }
            this.error = error;
            this.detail = detail;
        }

        public MessagingError error() {
            return error;
        }

        public String detail() {
            return detail;
        }
    }

    public static <T> MessagingResult<T> success(T value, Transport transport) {
        return new Success<>(value, transport);
    }

    public static <T> MessagingResult<T> failure(MessagingError error, String detail) {
        return new Failure<>(error, detail);
    }
}
