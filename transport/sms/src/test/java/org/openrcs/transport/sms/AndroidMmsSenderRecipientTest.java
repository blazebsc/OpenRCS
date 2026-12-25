// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.transport.sms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.openrcs.model.Message;
import org.openrcs.model.MessageStatus;
import org.openrcs.model.Participant;
import org.openrcs.model.Transport;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class AndroidMmsSenderRecipientTest {

    private static Message message(Participant sender, List<Participant> recipients) {
        return new Message("id1", "c1", sender, "hi", 0L,
                Transport.MMS, MessageStatus.QUEUED, null, recipients);
    }

    @Test
    public void singleRecipientFallsBackToSender() {
        Message message = new Message("id1", "c1",
                new Participant("+6421000001", null), "hi", 0L,
                Transport.MMS, MessageStatus.QUEUED, null);
        assertEquals(Collections.singletonList("+6421000001"),
                AndroidMmsSender.recipientAddresses(message));
    }

    @Test
    public void groupRecipientsWinAndDedupePreservingOrder() {
        Message message = message(new Participant("+6421000001", null), Arrays.asList(
                new Participant("+6421000002", null),
                new Participant("+6421000003", null),
                new Participant("+6421000002", null)));
        assertEquals(Arrays.asList("+6421000002", "+6421000003"),
                AndroidMmsSender.recipientAddresses(message));
    }

    @Test
    public void emptyRecipientsListFallsBackToSender() {
        Message message = message(new Participant("+6421000009", null),
                Collections.<Participant>emptyList());
        assertEquals(Collections.singletonList("+6421000009"),
                AndroidMmsSender.recipientAddresses(message));
        assertTrue(message.recipients().isEmpty());
    }
}
