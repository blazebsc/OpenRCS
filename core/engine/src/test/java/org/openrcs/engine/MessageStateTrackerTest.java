// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.openrcs.model.Message;
import org.openrcs.model.MessageStatus;
import org.openrcs.model.MessagingError;
import org.openrcs.model.MessagingResult;
import org.openrcs.model.Participant;
import org.openrcs.model.Transport;

public class MessageStateTrackerTest {

    private static Message queued() {
        return new Message("m1", "c1", new Participant("+6421000000", null),
                "hello", 0L, Transport.RCS, MessageStatus.QUEUED, null);
    }

    @Test
    public void fullLifecycleAdvances() {
        Message m = queued();
        for (MessageStatus next : new MessageStatus[]{
                MessageStatus.SENDING, MessageStatus.SENT,
                MessageStatus.DELIVERED, MessageStatus.READ}) {
            MessagingResult<Message> r = MessageStateTracker.advance(m, next);
            assertTrue(r instanceof MessagingResult.Success);
            m = ((MessagingResult.Success<Message>) r).value();
            assertEquals(next, m.status());
        }
    }

    @Test
    public void failureAllowedFromAnyNonTerminalState() {
        MessagingResult<Message> r = MessageStateTracker.advance(queued(), MessageStatus.FAILED);
        assertTrue(r instanceof MessagingResult.Success);
        assertEquals(MessageStatus.FAILED,
                ((MessagingResult.Success<Message>) r).value().status());
    }

    @Test
    public void terminalStatesAreImmutable() {
        Message read = queued().withStatus(MessageStatus.READ);
        MessagingResult<Message> r = MessageStateTracker.advance(read, MessageStatus.DELIVERED);
        assertTrue(r instanceof MessagingResult.Failure);
        assertEquals(MessagingError.INVALID_STATE_TRANSITION,
                ((MessagingResult.Failure<Message>) r).error());
    }

    @Test
    public void skippedStatesAreRejected() {
        MessagingResult<Message> r = MessageStateTracker.advance(queued(), MessageStatus.SENT);
        assertTrue(r instanceof MessagingResult.Failure);
    }

    @Test
    public void sameStateIsIdempotent() {
        MessagingResult<Message> r = MessageStateTracker.advance(queued(), MessageStatus.QUEUED);
        assertTrue(r instanceof MessagingResult.Success);
    }
}
