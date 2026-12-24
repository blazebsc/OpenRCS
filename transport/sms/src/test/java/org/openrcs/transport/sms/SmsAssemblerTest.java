// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.transport.sms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class SmsAssemblerTest {

    @Test
    public void singleSegmentPassesThrough() {
        assertEquals("hi", SmsAssembler.assemble(
                Arrays.asList(new SmsAssembler.Segment(1, 1, "hi"))));
    }

    @Test
    public void outOfOrderSegmentsReassembleInSequence() {
        assertEquals("aaabbbccc", SmsAssembler.assemble(Arrays.asList(
                new SmsAssembler.Segment(3, 3, "ccc"),
                new SmsAssembler.Segment(1, 3, "aaa"),
                new SmsAssembler.Segment(2, 3, "bbb"))));
    }

    @Test
    public void missingSegmentFails() {
        try {
            SmsAssembler.assemble(Arrays.asList(new SmsAssembler.Segment(1, 2, "aaa")));
            fail("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
        }
    }

    @Test
    public void duplicateSegmentFails() {
        try {
            SmsAssembler.assemble(Arrays.asList(
                    new SmsAssembler.Segment(1, 2, "aaa"),
                    new SmsAssembler.Segment(1, 2, "aaa")));
            fail("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
        }
    }

    @Test
    public void mixedTotalsFail() {
        try {
            SmsAssembler.assemble(Arrays.asList(
                    new SmsAssembler.Segment(1, 2, "aaa"),
                    new SmsAssembler.Segment(2, 3, "bbb")));
            fail("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
        }
    }

    @Test
    public void emptyBatchFails() {
        try {
            SmsAssembler.assemble(Collections.<SmsAssembler.Segment>emptyList());
            fail("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
        }
    }
}
