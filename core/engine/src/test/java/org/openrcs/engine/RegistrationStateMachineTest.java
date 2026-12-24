// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.openrcs.model.RegistrationState;
import org.openrcs.engine.RegistrationStateMachine.Event;

public class RegistrationStateMachineTest {

    @Test
    public void happyPathReachesRegistered() {
        RegistrationStateMachine m = new RegistrationStateMachine(3);
        assertTrue(m.onEvent(Event.START));
        assertTrue(m.onEvent(Event.PROVISIONED_OK));
        assertTrue(m.onEvent(Event.REGISTERED_OK));
        assertEquals(RegistrationState.REGISTERED, m.state());
        assertEquals(0, m.attempts());
    }

    @Test
    public void retryableFailureBacksOffThenRecovers() {
        RegistrationStateMachine m = new RegistrationStateMachine(3);
        m.onEvent(Event.START);
        m.onEvent(Event.PROVISIONED_OK);
        assertTrue(m.onEvent(Event.REGISTER_FAIL_RETRYABLE));
        assertEquals(RegistrationState.BACKOFF, m.state());
        assertEquals(1, m.attempts());
        assertTrue(m.onEvent(Event.START));
        assertTrue(m.onEvent(Event.PROVISIONED_OK));
        assertTrue(m.onEvent(Event.REGISTERED_OK));
        assertEquals(RegistrationState.REGISTERED, m.state());
        assertEquals(0, m.attempts());
    }

    @Test
    public void exhaustingAttemptsFailsTerminally() {
        RegistrationStateMachine m = new RegistrationStateMachine(2);
        m.onEvent(Event.START);
        assertTrue(m.onEvent(Event.PROVISIONED_FAIL));
        assertEquals(RegistrationState.BACKOFF, m.state());
        m.onEvent(Event.START);
        assertTrue(m.onEvent(Event.PROVISIONED_FAIL));
        assertEquals(RegistrationState.FAILED, m.state());
        assertTrue(m.state().isTerminal());
        // FAILED only leaves via RESET.
        assertFalse(m.onEvent(Event.START));
        assertTrue(m.onEvent(Event.RESET));
        assertEquals(RegistrationState.IDLE, m.state());
    }

    @Test
    public void fatalRegisterFailureFailsImmediately() {
        RegistrationStateMachine m = new RegistrationStateMachine(5);
        m.onEvent(Event.START);
        m.onEvent(Event.PROVISIONED_OK);
        assertTrue(m.onEvent(Event.REGISTER_FAIL_FATAL));
        assertEquals(RegistrationState.FAILED, m.state());
    }

    @Test
    public void connectionLossReRegisters() {
        RegistrationStateMachine m = new RegistrationStateMachine(3);
        m.onEvent(Event.START);
        m.onEvent(Event.PROVISIONED_OK);
        m.onEvent(Event.REGISTERED_OK);
        assertTrue(m.onEvent(Event.CONNECTION_LOST));
        assertEquals(RegistrationState.REGISTERING, m.state());
    }

    @Test
    public void illegalEventsAreRejectedWithoutStateChange() {
        RegistrationStateMachine m = new RegistrationStateMachine(3);
        assertFalse(m.onEvent(Event.REGISTERED_OK));
        assertEquals(RegistrationState.IDLE, m.state());
        m.onEvent(Event.START);
        assertFalse(m.onEvent(Event.REGISTERED_OK));
        assertEquals(RegistrationState.PROVISIONING, m.state());
    }
}
