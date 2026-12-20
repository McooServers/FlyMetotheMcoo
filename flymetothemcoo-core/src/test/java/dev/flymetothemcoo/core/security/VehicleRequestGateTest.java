package dev.flymetothemcoo.core.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.ResultCode;
import dev.flymetothemcoo.core.net.ProtocolConstants;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class VehicleRequestGateTest {
    private static final long SECOND = 1_000_000_000L;

    @Test
    void guiBurstAndRefillFollowSpec() {
        AtomicLong clock = new AtomicLong(3 * SECOND);
        VehicleRequestGate gate = new VehicleRequestGate(clock::get);
        UUID player = UUID.randomUUID();
        for (int i = 0; i < VehicleRequestGate.GUI_BURST; i++) {
            assertEquals(ResultCode.OK, gate.checkGuiRequest(player, "req-" + i));
        }
        assertEquals(ResultCode.RATE_LIMITED, gate.checkGuiRequest(player, "req-overflow"));
        clock.addAndGet(SECOND / 5);
        assertEquals(ResultCode.OK, gate.checkGuiRequest(player, "req-refilled"));
        assertEquals(ResultCode.RATE_LIMITED, gate.checkGuiRequest(player, "req-refilled-2"));
    }

    @Test
    void duplicateRequestIdIsReplayRejectedWithoutExecutingTwice() {
        VehicleRequestGate gate = new VehicleRequestGate(() -> 0L);
        UUID player = UUID.randomUUID();
        assertEquals(ResultCode.OK, gate.checkGuiRequest(player, "same-id"));
        assertEquals(ResultCode.REPLAY_REJECTED, gate.checkGuiRequest(player, "same-id"));
        assertEquals(ResultCode.OK, gate.checkGuiRequest(player, "fresh-id"));
        assertEquals(2, gate.recentRequestIds(player));
    }

    @Test
    void emptyRequestIdIsInvalid() {
        VehicleRequestGate gate = new VehicleRequestGate(() -> 0L);
        UUID player = UUID.randomUUID();
        assertEquals(ResultCode.INVALID_REQUEST, gate.checkGuiRequest(player, null));
        assertEquals(ResultCode.INVALID_REQUEST, gate.checkGuiRequest(player, ""));
        assertEquals(ResultCode.INVALID_REQUEST, gate.checkGuiRequest(player, "  "));
        assertFalse(gate.allowControlPacket(null));
    }

    @Test
    void refuelBucketSustainsTenPerSecondHoldWithoutTrippingOtherActions() {
        AtomicLong clock = new AtomicLong();
        VehicleRequestGate gate = new VehicleRequestGate(clock::get);
        UUID player = UUID.randomUUID();
        // 100 client ticks = 5 s; one refuel request every 2 ticks = 10 requests/second.
        for (int tick = 0; tick < 100; tick += 2) {
            clock.set(tick * (SECOND / 20));
            assertEquals(ResultCode.OK, gate.checkGuiRequest(player, "refuel-" + tick,
                    ProtocolConstants.ACTION_REFUEL));
        }
        assertEquals(ResultCode.REPLAY_REJECTED, gate.checkGuiRequest(player, "refuel-0",
                ProtocolConstants.ACTION_REFUEL));

        // Refuel traffic must not consume the strict general GUI bucket.
        for (int i = 0; i < VehicleRequestGate.GUI_BURST; i++) {
            assertEquals(ResultCode.OK, gate.checkGuiRequest(player, "open-" + i));
        }
        assertEquals(ResultCode.RATE_LIMITED, gate.checkGuiRequest(player, "open-overflow"));
    }

    @Test
    void groundTuningBucketIsIndependentFromDrivingAndGuiBudgets() {
        AtomicLong clock = new AtomicLong();
        VehicleRequestGate gate = new VehicleRequestGate(clock::get);
        UUID player = UUID.randomUUID();
        VehicleRequestGate dedupGate = new VehicleRequestGate(() -> 0L);
        assertEquals(ResultCode.OK, dedupGate.checkGroundTuningRequest(player, "tune-dup"));
        assertEquals(ResultCode.REPLAY_REJECTED,
                dedupGate.checkGroundTuningRequest(player, "tune-dup"));
        for (int index = 0; index < VehicleRequestGate.GROUND_TUNING_BURST; index++) {
            assertEquals(ResultCode.OK, gate.checkGroundTuningRequest(player, "tune-" + index));
        }
        assertEquals(ResultCode.RATE_LIMITED,
                gate.checkGroundTuningRequest(player, "tune-overflow"));

        // The tuning bucket never consumes driving frames or the general GUI bucket.
        for (int index = 0; index < VehicleRequestGate.CONTROL_PACKETS_PER_SECOND; index++) {
            assertTrue(gate.allowControlPacket(player));
        }
        for (int index = 0; index < VehicleRequestGate.GUI_BURST; index++) {
            assertEquals(ResultCode.OK, gate.checkGuiRequest(player, "gui-" + index));
        }
        clock.addAndGet(SECOND / 2);
        assertEquals(ResultCode.OK, gate.checkGroundTuningRequest(player, "tune-refilled"));
    }

    @Test
    void controlPacketsAreCappedAtTwentyFivePerSecond() {
        AtomicLong clock = new AtomicLong();
        VehicleRequestGate gate = new VehicleRequestGate(clock::get);
        UUID player = UUID.randomUUID();
        for (int i = 0; i < VehicleRequestGate.CONTROL_PACKETS_PER_SECOND; i++) {
            assertTrue(gate.allowControlPacket(player));
        }
        assertFalse(gate.allowControlPacket(player));
        assertTrue(gate.shouldLogControlRateLimit(player));
        assertFalse(gate.shouldLogControlRateLimit(player));
        clock.addAndGet(5 * SECOND);
        assertTrue(gate.shouldLogControlRateLimit(player));
    }

    @Test
    void playersAreIsolatedAndDisconnectClearsAllWindows() {
        VehicleRequestGate gate = new VehicleRequestGate(() -> 0L);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        for (int i = 0; i < VehicleRequestGate.GUI_BURST; i++) {
            assertEquals(ResultCode.OK, gate.checkGuiRequest(first, "first-" + i));
        }
        assertEquals(ResultCode.RATE_LIMITED, gate.checkGuiRequest(first, "first-overflow"));
        assertEquals(ResultCode.OK, gate.checkGuiRequest(second, "second-0"));
        assertEquals(2, gate.trackedPlayers());
        gate.onDisconnect(first);
        assertEquals(1, gate.trackedPlayers());
        assertEquals(ResultCode.OK, gate.checkGuiRequest(first, "first-0"));
    }
}
