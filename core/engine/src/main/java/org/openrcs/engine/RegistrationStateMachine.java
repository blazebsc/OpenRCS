// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.engine;

import org.openrcs.model.RegistrationState;

/**
 * Pure RCS registration state machine. No threads, no timers, no I/O: the
 * host drives events and schedules BACKOFF retries itself. Illegal events
 * return false and leave the state untouched, so callers can log honestly
 * instead of crashing.
 */
public final class RegistrationStateMachine {

    public enum Event {
        START,
        PROVISIONED_OK,
        PROVISIONED_FAIL,
        REGISTERED_OK,
        REGISTER_FAIL_RETRYABLE,
        REGISTER_FAIL_FATAL,
        CONNECTION_LOST,
        RESET
    }

    private final int maxAttempts;
    private RegistrationState state = RegistrationState.IDLE;
    private int attempts;

    public RegistrationStateMachine(int maxAttempts) {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts must be >= 1");
        }
        this.maxAttempts = maxAttempts;
    }

    public RegistrationState state() {
        return state;
    }

    /** Consecutive retryable failures in the current episode. */
    public int attempts() {
        return attempts;
    }

    public boolean onEvent(Event event) {
        switch (state) {
            case IDLE:
                if (event == Event.START) {
                    attempts = 0;
                    state = RegistrationState.PROVISIONING;
                    return true;
                }
                return false;
            case PROVISIONING:
                switch (event) {
                    case PROVISIONED_OK:
                        state = RegistrationState.REGISTERING;
                        return true;
                    case PROVISIONED_FAIL:
                        return failOrBackoff();
                    case RESET:
                        state = RegistrationState.IDLE;
                        return true;
                    default:
                        return false;
                }
            case REGISTERING:
                switch (event) {
                    case REGISTERED_OK:
                        attempts = 0;
                        state = RegistrationState.REGISTERED;
                        return true;
                    case REGISTER_FAIL_RETRYABLE:
                        return failOrBackoff();
                    case REGISTER_FAIL_FATAL:
                        state = RegistrationState.FAILED;
                        return true;
                    case RESET:
                        state = RegistrationState.IDLE;
                        return true;
                    default:
                        return false;
                }
            case REGISTERED:
                switch (event) {
                    case CONNECTION_LOST:
                        state = RegistrationState.REGISTERING;
                        return true;
                    case RESET:
                        state = RegistrationState.IDLE;
                        return true;
                    default:
                        return false;
                }
            case BACKOFF:
                switch (event) {
                    case START:
                        state = RegistrationState.PROVISIONING;
                        return true;
                    case RESET:
                        state = RegistrationState.IDLE;
                        return true;
                    default:
                        return false;
                }
            case FAILED:
                if (event == Event.RESET) {
                    state = RegistrationState.IDLE;
                    return true;
                }
                return false;
            default:
                return false;
        }
    }

    private boolean failOrBackoff() {
        attempts++;
        state = attempts >= maxAttempts ? RegistrationState.FAILED : RegistrationState.BACKOFF;
        return true;
    }
}
