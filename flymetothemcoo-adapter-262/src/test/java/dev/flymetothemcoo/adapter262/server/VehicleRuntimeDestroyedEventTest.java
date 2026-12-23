package dev.flymetothemcoo.adapter262.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** API 1.10 vehicle-destroyed lifecycle edge contracts. */
class VehicleRuntimeDestroyedEventTest {

    @Test
    void noTransitionDoesNothing() {
        AtomicInteger broadcasts = new AtomicInteger();
        AtomicInteger dispatches = new AtomicInteger();
        assertFalse(VehicleRuntime.handleDestroyedTransition(false, true, true,
                broadcasts::incrementAndGet, dispatches::incrementAndGet));
        assertEquals(0, broadcasts.get());
        assertEquals(0, dispatches.get());
    }

    @Test
    void listenerFiresEvenWhenTheChatBroadcastIsDisabled() {
        AtomicInteger broadcasts = new AtomicInteger();
        AtomicInteger dispatches = new AtomicInteger();
        assertTrue(VehicleRuntime.handleDestroyedTransition(true, false, true,
                broadcasts::incrementAndGet, dispatches::incrementAndGet),
                "a disabled chat switch must not suppress the lifecycle event");
        assertEquals(0, broadcasts.get());
        assertEquals(1, dispatches.get());
    }

    @Test
    void chatBroadcastRequiresTheServerSwitch() {
        AtomicInteger broadcasts = new AtomicInteger();
        AtomicInteger dispatches = new AtomicInteger();
        assertFalse(VehicleRuntime.handleDestroyedTransition(true, true, false,
                broadcasts::incrementAndGet, dispatches::incrementAndGet));
        assertEquals(1, broadcasts.get());
        assertEquals(0, dispatches.get());
    }

    @Test
    void bothConsumersRunWhenEnabled() {
        AtomicInteger broadcasts = new AtomicInteger();
        AtomicInteger dispatches = new AtomicInteger();
        assertTrue(VehicleRuntime.handleDestroyedTransition(true, true, true,
                broadcasts::incrementAndGet, dispatches::incrementAndGet));
        assertEquals(1, broadcasts.get());
        assertEquals(1, dispatches.get());
    }

    @Test
    void nullBroadcastIsSafeForUnpilotedSubmergedDestruction() {
        AtomicInteger dispatches = new AtomicInteger();
        assertTrue(VehicleRuntime.handleDestroyedTransition(true, true, true, null,
                dispatches::incrementAndGet));
        assertEquals(1, dispatches.get());
    }
}
