package dev.flymetothemcoo.adapter262.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.runtime.VehicleDestroyBroadcastRule;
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
    void unpilotedCollisionBroadcastsOnceAndDispatchesTheEvent() {
        VehicleDestroyBroadcastRule rule = new VehicleDestroyBroadcastRule(100f, 100f);
        AtomicInteger broadcasts = new AtomicInteger();
        AtomicInteger dispatches = new AtomicInteger();

        assertFalse(rule.update(true, false, 50f, 100f),
                "the parked vehicle is still healthy after its regular tick");
        boolean destroyed = rule.updateOnCollision(1f, 100f);
        assertTrue(destroyed, "collision damage must consume the destruction edge immediately");
        assertTrue(VehicleRuntime.handleDestroyedTransition(destroyed, true, true,
                broadcasts::incrementAndGet, dispatches::incrementAndGet));
        assertFalse(rule.update(true, false, 0.5f, 100f),
                "the following regular tick must not replay the collision");
        assertEquals(1, broadcasts.get());
        assertEquals(1, dispatches.get());
    }

    @Test
    void disabledCollisionBroadcastStillDispatchesTheEvent() {
        VehicleDestroyBroadcastRule rule = new VehicleDestroyBroadcastRule(100f, 100f);
        AtomicInteger broadcasts = new AtomicInteger();
        AtomicInteger dispatches = new AtomicInteger();

        boolean destroyed = rule.updateOnCollision(1f, 100f);
        assertTrue(destroyed);
        assertTrue(VehicleRuntime.handleDestroyedTransition(destroyed, false, true,
                broadcasts::incrementAndGet, dispatches::incrementAndGet));
        assertEquals(0, broadcasts.get(), "broadcastVehicleDestroyed=false must mute chat");
        assertEquals(1, dispatches.get(), "the API lifecycle event stays independent");
    }

    @Test
    void nullBroadcastIsSafeForUnpilotedSubmergedDestruction() {
        AtomicInteger dispatches = new AtomicInteger();
        assertTrue(VehicleRuntime.handleDestroyedTransition(true, true, true, null,
                dispatches::incrementAndGet));
        assertEquals(1, dispatches.get());
    }
}
