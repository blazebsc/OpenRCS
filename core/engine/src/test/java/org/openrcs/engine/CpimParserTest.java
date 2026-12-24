// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import org.junit.Test;

public class CpimParserTest {

    private static final String VALID =
            "From: <sip:+6421000000@nz.carrier;user=phone>\r\n"
            + "To: <sip:+6421000001@nz.carrier;user=phone>\r\n"
            + "DateTime: 2026-10-13T00:00:00Z\r\n"
            + "NS: imdn <urn:ietf:params:imdn>\r\n"
            + "imdn.Message-ID: abc123\r\n"
            + "Content-type: text/plain; charset=utf-8\r\n"
            + "Content-Length: 5\r\n"
            + "\r\n"
            + "hello";

    @Test
    public void parsesValidMessage() {
        CpimParser.CpimMessage m = CpimParser.parse(VALID);
        assertEquals("<sip:+6421000000@nz.carrier;user=phone>", m.headers().get("From"));
        assertEquals("abc123", m.headers().get("imdn.Message-ID"));
        assertEquals("hello", m.body());
    }

    @Test
    public void rejectsHeaderLineWithoutColon() {
        try {
            CpimParser.parse("From <sip+user+phone>\r\n\r\nbody");
            fail("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
        }
    }

    @Test
    public void rejectsMissingSeparator() {
        try {
            CpimParser.parse("From: <sip:x>\r\nno blank line here");
            fail("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
        }
    }

    @Test
    public void rejectsEmptyInput() {
        try {
            CpimParser.parse("");
            fail("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
        }
        try {
            CpimParser.parse(null);
            fail("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
        }
    }

    @Test
    public void rejectsEmptyHeaderNameOrValue() {
        try {
            CpimParser.parse(": value\r\n\r\nbody");
            fail("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
        }
        try {
            CpimParser.parse("From:\r\n\r\nbody");
            fail("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
        }
    }
}
