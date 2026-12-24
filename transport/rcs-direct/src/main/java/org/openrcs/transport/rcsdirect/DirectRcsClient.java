// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.transport.rcsdirect;

import org.openrcs.engine.RegistrationStateMachine;
import org.openrcs.engine.RegistrationStateMachine.Event;
import org.openrcs.model.ContactCapabilities;
import org.openrcs.model.Message;
import org.openrcs.model.MessageStatus;
import org.openrcs.model.MessagingError;
import org.openrcs.model.MessagingResult;
import org.openrcs.model.RegistrationState;
import org.openrcs.sdk.RcsClient;
import org.openrcs.sdk.RcsListener;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Direct-carrier {@link RcsClient}. Registration runs through
 * {@link RegistrationStateMachine}; without SIM-channel AKA (system
 * privilege) {@link #connect} fails terminally with an honest reason instead
 * of pretending. Capability-gated sends: unconfirmed recipients get
 * UNSUPPORTED, never a faked success.
 */
public final class DirectRcsClient implements RcsClient, RcsInbound {

    private final boolean akaAvailable;
    private final ProvisioningDriver driver;
    private final RegistrationStateMachine machine;
    private final CopyOnWriteArrayList<RcsListener> listeners = new CopyOnWriteArrayList<>();

    public DirectRcsClient(boolean akaAvailable, ProvisioningDriver driver, int maxAttempts) {
        if (driver == null) {
            throw new IllegalArgumentException("driver must not be null");
        }
        this.akaAvailable = akaAvailable;
        this.driver = driver;
        this.machine = new RegistrationStateMachine(maxAttempts);
        driver.setInbound(this);
    }

    @Override
    public RegistrationState registrationState() {
        return machine.state();
    }

    @Override
    public void addListener(RcsListener listener) {
        listeners.add(listener);
    }

    @Override
    public void removeListener(RcsListener listener) {
        listeners.remove(listener);
    }

    @Override
    public void connect() {
        if (!akaAvailable) {
            // No SIM-channel AKA: provisioning can never succeed. Drain the
            // retry budget immediately so the state is terminally FAILED with
            // an honest cause, never stuck in BACKOFF pretending a retry helps.
            machine.onEvent(Event.START);
            while (machine.state() == RegistrationState.PROVISIONING
                    || machine.state() == RegistrationState.BACKOFF) {
                machine.onEvent(Event.PROVISIONED_FAIL);
                machine.onEvent(Event.START);
            }
            notifyState();
            return;
        }
        if (!machine.onEvent(Event.START)) {
            return;
        }
        notifyState();
        driver.provision().whenComplete((ok, error) -> {
            if (Boolean.TRUE.equals(ok) && error == null) {
                machine.onEvent(Event.PROVISIONED_OK);
            } else {
                machine.onEvent(Event.PROVISIONED_FAIL);
            }
            notifyState();
            if (machine.state() == RegistrationState.REGISTERING) {
                driver.register().whenComplete((registered, registerError) -> {
                    if (Boolean.TRUE.equals(registered) && registerError == null) {
                        machine.onEvent(Event.REGISTERED_OK);
                    } else {
                        machine.onEvent(Event.REGISTER_FAIL_RETRYABLE);
                    }
                    notifyState();
                });
            }
        });
    }

    @Override
    public void disconnect() {
        machine.onEvent(Event.RESET);
        notifyState();
    }

    @Override
    public CompletableFuture<ContactCapabilities> capabilities(String address) {
        if (machine.state() != RegistrationState.REGISTERED) {
            return CompletableFuture.completedFuture(ContactCapabilities.unknown(address));
        }
        return driver.queryCapabilities(address);
    }

    @Override
    public CompletableFuture<MessagingResult<Message>> send(Message message) {
        if (machine.state() != RegistrationState.REGISTERED) {
            return CompletableFuture.completedFuture(MessagingResult.failure(
                    MessagingError.NOT_REGISTERED, "RCS backend is " + machine.state()));
        }
        return capabilities(message.sender().address()).thenCompose(caps -> {
            if (!caps.rcsAvailable()) {
                return CompletableFuture.completedFuture(MessagingResult.<Message>failure(
                        MessagingError.UNSUPPORTED,
                        "no confirmed RCS capability for " + message.sender().address()));
            }
            return driver.send(message).thenApply(result -> {
                if (result instanceof MessagingResult.Success) {
                    notifyStatus(message.id(), MessageStatus.SENT);
                } else {
                    notifyStatus(message.id(), MessageStatus.FAILED);
                }
                return result;
            });
        });
    }

    private void notifyState() {
        RegistrationState state = machine.state();
        for (RcsListener listener : listeners) {
            listener.onRegistrationChanged(state);
        }
    }

    private void notifyStatus(String id, MessageStatus status) {
        for (RcsListener listener : listeners) {
            listener.onMessageStatusChanged(id, status);
        }
    }

    // RcsInbound: native-layer callbacks. State mapping is the one observed
    // in RustyRcs (1 == registered); anything else is logged and ignored
    // until verified live against a real backend.

    @Override
    public void onStateChanged(int nativeState) {
        if (nativeState == 1 && machine.state() == RegistrationState.REGISTERING) {
            machine.onEvent(Event.REGISTERED_OK);
            notifyState();
        }
    }

    @Override
    public void onMessageReceived(int serviceType, String contactUri, String contentType,
            String contentBody, String imdnMessageId, String date) {
        if (contactUri == null) {
            return;
        }
        Message message = new Message(
                imdnMessageId == null ? java.util.UUID.randomUUID().toString() : imdnMessageId,
                contactUri,
                new org.openrcs.model.Participant(contactUri, null),
                contentBody, System.currentTimeMillis(),
                org.openrcs.model.Transport.RCS, MessageStatus.QUEUED, null);
        for (RcsListener listener : listeners) {
            listener.onMessageReceived(message);
        }
    }
}
