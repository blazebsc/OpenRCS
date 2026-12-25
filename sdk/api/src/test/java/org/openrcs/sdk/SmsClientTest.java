// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.sdk;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.openrcs.model.Message;
import org.openrcs.model.MessageStatus;
import org.openrcs.model.MessagingError;
import org.openrcs.model.MessagingResult;
import org.openrcs.model.Transport;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public class SmsClientTest {

    private static class RecordingListener implements SmsListener {
        final List<ReceivedText> received = new ArrayList<>();
        final List<String> statusIds = new ArrayList<>();
        final List<MessageStatus> statuses = new ArrayList<>();

        @Override
        public void onTextReceived(ReceivedText text) {
            received.add(text);
        }

        @Override
        public void onSendStatus(String id, MessageStatus status, MessagingResult<Message> r) {
            statusIds.add(id);
            statuses.add(status);
        }
    }

    @Test
    public void successDispatchesSentStatusWithSameId() {
        SmsClient client = new SmsClient((sub, msg) -> CompletableFuture.completedFuture(
                MessagingResult.success(msg.withStatus(MessageStatus.SENT), Transport.SMS)));
        RecordingListener listener = new RecordingListener();
        client.addListener(listener);
        MessagingResult<Message> result = client.sendText(1, "c1", "+6421000000", "hi").join();
        assertTrue(result instanceof MessagingResult.Success);
        String id = ((MessagingResult.Success<Message>) result).value().id();
        assertEquals(Arrays.asList(id), listener.statusIds);
        assertEquals(Arrays.asList(MessageStatus.SENT), listener.statuses);
    }

    @Test
    public void failureDispatchesFailedStatus() {
        SmsClient client = new SmsClient((sub, msg) -> CompletableFuture.completedFuture(
                MessagingResult.failure(MessagingError.TRANSPORT_FAILURE, "radio off")));
        RecordingListener listener = new RecordingListener();
        client.addListener(listener);
        MessagingResult<Message> result = client.sendText(1, "c1", "+6421000000", "hi").join();
        assertTrue(result instanceof MessagingResult.Failure);
        assertEquals(Arrays.asList(MessageStatus.FAILED), listener.statuses);
    }

    @Test
    public void removedListenerGetsNothing() {
        SmsClient client = new SmsClient((sub, msg) -> CompletableFuture.completedFuture(
                MessagingResult.success(msg.withStatus(MessageStatus.SENT), Transport.SMS)));
        RecordingListener listener = new RecordingListener();
        client.addListener(listener);
        client.removeListener(listener);
        client.dispatchReceived(new ReceivedText(1, "+6421000000", "hi", 0L));
        assertTrue(listener.received.isEmpty());
    }

    @Test
    public void deliveredDispatchesOnceAfterSent() {
        SmsClient client = new SmsClient((sub, msg) -> CompletableFuture.completedFuture(
                MessagingResult.success(msg.withStatus(MessageStatus.SENT), Transport.SMS)));
        RecordingListener listener = new RecordingListener();
        client.addListener(listener);
        MessagingResult<Message> result = client.sendText(1, "c1", "+6421000000", "hi").join();
        String id = ((MessagingResult.Success<Message>) result).value().id();
        client.dispatchDelivered(id);
        assertEquals(Arrays.asList(MessageStatus.SENT, MessageStatus.DELIVERED), listener.statuses);
        // Second receipt for same id is ignored.
        client.dispatchDelivered(id);
        assertEquals(2, listener.statuses.size());
    }

    @Test
    public void deliveredForUnknownIdIgnored() {
        SmsClient client = new SmsClient((sub, msg) -> CompletableFuture.completedFuture(
                MessagingResult.success(msg.withStatus(MessageStatus.SENT), Transport.SMS)));
        RecordingListener listener = new RecordingListener();
        client.addListener(listener);
        client.dispatchDelivered("no-such-id");
        assertTrue(listener.statuses.isEmpty());
    }

    @Test
    public void inboundDispatchReachesAllListeners() {
        SmsClient client = new SmsClient((sub, msg) -> null);
        RecordingListener a = new RecordingListener();
        RecordingListener b = new RecordingListener();
        client.addListener(a);
        client.addListener(b);
        client.dispatchReceived(new ReceivedText(2, "+6421000001", "hello", 5L));
        assertEquals(1, a.received.size());
        assertEquals(1, b.received.size());
        assertEquals("+6421000001", a.received.get(0).sender());
    }
}
