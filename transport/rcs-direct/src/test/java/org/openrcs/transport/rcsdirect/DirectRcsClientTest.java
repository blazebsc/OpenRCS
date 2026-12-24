// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.transport.rcsdirect;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.openrcs.model.ContactCapabilities;
import org.openrcs.model.Message;
import org.openrcs.model.MessageStatus;
import org.openrcs.model.MessagingError;
import org.openrcs.model.MessagingResult;
import org.openrcs.model.Participant;
import org.openrcs.model.RegistrationState;
import org.openrcs.model.Transport;
import org.openrcs.sdk.RcsListener;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public class DirectRcsClientTest {

    private static class FakeDriver implements ProvisioningDriver {
        boolean provisionOk = true;
        boolean registerOk = true;
        boolean capable = false;

        @Override
        public CompletableFuture<Boolean> provision() {
            return CompletableFuture.completedFuture(provisionOk);
        }

        @Override
        public CompletableFuture<Boolean> register() {
            return CompletableFuture.completedFuture(registerOk);
        }

        @Override
        public CompletableFuture<ContactCapabilities> queryCapabilities(String address) {
            if (capable) {
                return CompletableFuture.completedFuture(new ContactCapabilities(address, true,
                        EnumSet.of(ContactCapabilities.Capability.CHAT_1TO1)));
            }
            return ProvisioningDriver.super.queryCapabilities(address);
        }

        @Override
        public CompletableFuture<MessagingResult<Message>> send(Message message) {
            return CompletableFuture.completedFuture(MessagingResult.success(
                    message.withStatus(MessageStatus.SENT), Transport.RCS));
        }
    }

    private static class StateListener implements RcsListener {
        final List<RegistrationState> states = new ArrayList<>();

        @Override
        public void onRegistrationChanged(RegistrationState state) {
            states.add(state);
        }

        @Override
        public void onMessageReceived(Message message) {
        }

        @Override
        public void onMessageStatusChanged(String id, MessageStatus status) {
        }

        @Override
        public void onCapabilityChanged(ContactCapabilities capabilities) {
        }
    }

    private static Message messageTo(String to) {
        return new Message("m1", "c1", new Participant(to, null), "hi",
                0L, Transport.RCS, MessageStatus.QUEUED, null);
    }

    @Test
    public void withoutAkaConnectFailsTerminally() {
        DirectRcsClient client = new DirectRcsClient(false, new FakeDriver(), 3);
        StateListener listener = new StateListener();
        client.addListener(listener);
        client.connect();
        assertEquals(RegistrationState.FAILED, client.registrationState());
        assertTrue(listener.states.contains(RegistrationState.FAILED));
    }

    @Test
    public void happyPathRegisters() {
        DirectRcsClient client = new DirectRcsClient(true, new FakeDriver(), 3);
        client.connect();
        assertEquals(RegistrationState.REGISTERED, client.registrationState());
    }

    @Test
    public void failedProvisioningBacksOff() {
        FakeDriver driver = new FakeDriver();
        driver.provisionOk = false;
        DirectRcsClient client = new DirectRcsClient(true, driver, 3);
        client.connect();
        assertEquals(RegistrationState.BACKOFF, client.registrationState());
    }

    @Test
    public void sendBeforeRegistrationIsRefused() {
        DirectRcsClient client = new DirectRcsClient(true, new FakeDriver(), 3);
        MessagingResult<Message> result = client.send(messageTo("+6421000000")).join();
        assertTrue(result instanceof MessagingResult.Failure);
        assertEquals(MessagingError.NOT_REGISTERED,
                ((MessagingResult.Failure<Message>) result).error());
    }

    @Test
    public void sendToUnconfirmedRecipientIsUnsupported() {
        DirectRcsClient client = new DirectRcsClient(true, new FakeDriver(), 3);
        client.connect();
        MessagingResult<Message> result = client.send(messageTo("+6421000000")).join();
        assertTrue(result instanceof MessagingResult.Failure);
        assertEquals(MessagingError.UNSUPPORTED,
                ((MessagingResult.Failure<Message>) result).error());
    }

    @Test
    public void sendToCapableRecipientSucceeds() {
        FakeDriver driver = new FakeDriver();
        driver.capable = true;
        DirectRcsClient client = new DirectRcsClient(true, driver, 3);
        client.connect();
        MessagingResult<Message> result = client.send(messageTo("+6421000000")).join();
        assertTrue(result instanceof MessagingResult.Success);
        assertEquals(Transport.RCS,
                ((MessagingResult.Success<Message>) result).transport());
    }

    @Test
    public void unregisteredCapabilitiesAreUnknown() {
        DirectRcsClient client = new DirectRcsClient(true, new FakeDriver(), 3);
        ContactCapabilities caps = client.capabilities("+6421000000").join();
        assertFalse(caps.rcsAvailable());
    }

    @Test
    public void disconnectResets() {
        DirectRcsClient client = new DirectRcsClient(true, new FakeDriver(), 3);
        client.connect();
        client.disconnect();
        assertEquals(RegistrationState.IDLE, client.registrationState());
    }
}
