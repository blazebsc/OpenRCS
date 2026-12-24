// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.openrcs.model.ContactCapabilities;

/**
 * Honesty guard: unknown capabilities must never present as RCS-capable,
 * so no UI or adapter can claim support the backend did not confirm.
 */
public class CapabilityHonestyTest {

    @Test
    public void unknownContactIsNeverRcsAvailable() {
        ContactCapabilities c = ContactCapabilities.unknown("+6421000000");
        assertFalse(c.rcsAvailable());
        assertTrue(c.features().isEmpty());
    }

    @Test
    public void unavailableContactCannotListFeatures() {
        try {
            new ContactCapabilities("+6421000000", false,
                    java.util.EnumSet.of(ContactCapabilities.Capability.CHAT_1TO1));
            org.junit.Assert.fail("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
        }
    }

    @Test
    public void successResultMustNameItsTransport() {
        try {
            org.openrcs.model.MessagingResult.success("x", null);
            org.junit.Assert.fail("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
        }
        org.openrcs.model.MessagingResult<String> r =
                org.openrcs.model.MessagingResult.success("x", org.openrcs.model.Transport.UNKNOWN);
        assertEquals(org.openrcs.model.Transport.UNKNOWN,
                ((org.openrcs.model.MessagingResult.Success<String>) r).transport());
    }
}
