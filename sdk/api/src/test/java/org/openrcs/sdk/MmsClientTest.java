// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.sdk;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.openrcs.model.Attachment;
import org.openrcs.model.Message;
import org.openrcs.model.MessageStatus;
import org.openrcs.model.MessagingError;
import org.openrcs.model.MessagingResult;
import org.openrcs.model.Transport;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public class MmsClientTest {

    private static class RecordingListener implements SmsListener {
        final List<String> statusIds = new ArrayList<>();
        final List<MessageStatus> statuses = new ArrayList<>();

        @Override
        public void onTextReceived(ReceivedText text) {
            throw new AssertionError("MMS client must not deliver inbound text");
        }

        @Override
        public void onSendStatus(String id, MessageStatus status, MessagingResult<Message> r) {
            statusIds.add(id);
            statuses.add(status);
        }
    }

    private static Attachment photo() {
        return new Attachment("content://media/external/images/1",
                "image/jpeg", 42L, "photo.jpg");
    }

    @Test
    public void successDispatchesSentStatusWithSameId() {
        MmsClient client = new MmsClient((sub, msg) -> CompletableFuture.completedFuture(
                MessagingResult.success(msg.withStatus(MessageStatus.SENT), Transport.MMS)));
        RecordingListener listener = new RecordingListener();
        client.addListener(listener);
        MessagingResult<Message> result = client.sendMultimedia(
                1, "c1", "+6421000000", "hi", photo()).join();
        assertTrue(result instanceof MessagingResult.Success);
        String id = ((MessagingResult.Success<Message>) result).value().id();
        assertEquals(Transport.MMS, ((MessagingResult.Success<Message>) result).transport());
        assertEquals(Arrays.asList(id), listener.statusIds);
        assertEquals(Arrays.asList(MessageStatus.SENT), listener.statuses);
    }

    @Test
    public void groupSendCarriesAllRecipientsDeduped() {
        final List<Message> captured = new ArrayList<>();
        MmsClient client = new MmsClient((sub, msg) -> {
            captured.add(msg);
            return CompletableFuture.completedFuture(
                    MessagingResult.success(msg.withStatus(MessageStatus.SENT), Transport.MMS));
        });
        MessagingResult<Message> result = client.sendMultimedia(7, "g1",
                Arrays.asList("+6421000001", "+6421000002", "+6421000001"),
                "group hi", photo()).join();
        assertTrue(result instanceof MessagingResult.Success);
        assertEquals(1, captured.size());
        Message sent = captured.get(0);
        assertEquals("+6421000001", sent.sender().address());
        assertEquals(2, sent.recipients().size());
        assertEquals("+6421000002", sent.recipients().get(1).address());
        // withStatus copies preserve recipients.
        assertEquals(2, sent.withStatus(MessageStatus.READ).recipients().size());
    }

    @Test
    public void failureDispatchesFailedStatus() {
        MmsClient client = new MmsClient((sub, msg) -> CompletableFuture.completedFuture(
                MessagingResult.failure(MessagingError.TRANSPORT_FAILURE, "no APN")));
        RecordingListener listener = new RecordingListener();
        client.addListener(listener);
        MessagingResult<Message> result = client.sendMultimedia(
                1, "c1", "+6421000000", "hi", null).join();
        assertTrue(result instanceof MessagingResult.Failure);
        assertEquals(Arrays.asList(MessageStatus.FAILED), listener.statuses);
    }
}
