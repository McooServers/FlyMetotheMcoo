package dev.flymetothemcoo.core.ia;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Natural sports-car auto-rev scheduling: four scenes, exact durations, cooldowns and safety. */
class GroundAutoRevLogicTest {
    private static final float DT = 0.05f;
    private static final float TOP_SPEED = 28f;

    @Test
    void standingStartAfterIdlePullsALongLaunchRev() {
        GroundAutoRevLogic logic = new GroundAutoRevLogic();
        for (int tick = 0; tick < 8; tick++) {
            assertFalse(logic.tick(inputs(0f, false, false, false, false, 0f), DT).active());
        }
        GroundAutoRevLogic.Cue cue = null;
        for (int tick = 0; tick < 2 && (cue == null || !cue.active()); tick++) {
            cue = logic.tick(inputs(0f, true, false, false, false, 0f), DT);
        }
        assertTrue(cue != null && cue.active(), "a deliberate W press after idle must rev");
        assertEquals(GroundAutoRevLogic.Kind.LAUNCH, cue.kind());
        assertEquals(GroundAutoRevLogic.LAUNCH_SECONDS, cue.durationSeconds(), 1.0E-5f);
        assertTrue(logic.cooldownSeconds() == 0f);
    }

    @Test
    void quickThrottleTapNeverTriggers() {
        GroundAutoRevLogic logic = new GroundAutoRevLogic();
        for (int tick = 0; tick < 8; tick++) {
            logic.tick(inputs(0f, false, false, false, false, 0f), DT);
        }
        assertFalse(logic.tick(inputs(0f, true, false, false, false, 0f), DT).active(),
                "one 0.05 s tick is below the 0.08 s confirmation window");
        assertFalse(logic.tick(inputs(0f, false, false, false, false, 0f), DT).active());
    }

    @Test
    void briefLiftProducesAShortKickdownAndALongLiftTheHeavyRoar() {
        GroundAutoRevLogic shortLift = new GroundAutoRevLogic();
        hold(shortLift, inputs(12f, true, false, false, false, 0f), 20);
        coast(shortLift, 12f, 12); // 0.60 s
        GroundAutoRevLogic.Cue shortCue = pressUntilActive(shortLift,
                inputs(12f, true, false, false, false, 0f), 4);
        assertTrue(shortCue.active());
        assertEquals(GroundAutoRevLogic.Kind.KICKDOWN_SHORT, shortCue.kind());
        assertEquals(GroundAutoRevLogic.KICKDOWN_SHORT_SECONDS, shortCue.durationSeconds(),
                1.0E-5f);

        GroundAutoRevLogic longLift = new GroundAutoRevLogic();
        hold(longLift, inputs(14f, true, false, false, false, 0f), 20);
        coast(longLift, 14f, 28); // 1.40 s, far beyond the heavy threshold
        GroundAutoRevLogic.Cue longCue = pressUntilActive(longLift,
                inputs(14f, true, false, false, false, 0f), 4);
        assertTrue(longCue.active());
        assertEquals(GroundAutoRevLogic.Kind.KICKDOWN_LONG, longCue.kind());
        assertEquals(GroundAutoRevLogic.KICKDOWN_LONG_SECONDS, longCue.durationSeconds(),
                1.0E-5f);
    }

    @Test
    void brakingThenReapplyingThrottleCountsAsKickdown() {
        GroundAutoRevLogic logic = new GroundAutoRevLogic();
        hold(logic, inputs(14f, true, false, false, false, 0f), 10);
        for (int tick = 0; tick < 6; tick++) { // 0.30 s brake
            logic.tick(inputs(12f, false, true, false, false, 0f), DT);
        }
        for (int tick = 0; tick < 2; tick++) {
            logic.tick(inputs(10f, false, false, false, false, 0f), DT);
        }
        GroundAutoRevLogic.Cue cue = pressUntilActive(logic,
                inputs(10f, true, false, false, false, 0f), 4);
        assertTrue(cue.active());
        assertEquals(GroundAutoRevLogic.Kind.KICKDOWN_SHORT, cue.kind(),
                "a 0.30 s brake is a light lift, not the long downshift");
    }

    @Test
    void releasingAHighSpeedDriftBarksOnce() {
        GroundAutoRevLogic logic = new GroundAutoRevLogic();
        hold(logic, inputs(8f, true, false, false, false, 0f), 4);
        for (int tick = 0; tick < 8; tick++) { // 0.40 s drift
            logic.tick(inputs(8f, true, false, true, true, 0f), DT);
        }
        GroundAutoRevLogic.Cue cue = logic.tick(inputs(8f, true, false, false, true, 0f), DT);
        assertTrue(cue.active());
        assertEquals(GroundAutoRevLogic.Kind.DRIFT_EXIT, cue.kind());
        assertEquals(GroundAutoRevLogic.DRIFT_EXIT_SECONDS, cue.durationSeconds(), 1.0E-5f);
    }

    @Test
    void driftBarkNeedsBothEnoughHoldAndSpeed() {
        GroundAutoRevLogic slow = new GroundAutoRevLogic();
        hold(slow, inputs(3f, true, false, false, false, 0f), 4);
        for (int tick = 0; tick < 8; tick++) {
            slow.tick(inputs(3f, true, false, true, true, 0f), DT);
        }
        assertFalse(slow.tick(inputs(3f, true, false, false, true, 0f), DT).active());

        GroundAutoRevLogic shortHold = new GroundAutoRevLogic();
        hold(shortHold, inputs(8f, true, false, false, false, 0f), 4);
        for (int tick = 0; tick < 3; tick++) {
            shortHold.tick(inputs(8f, true, false, true, true, 0f), DT);
        }
        assertFalse(shortHold.tick(inputs(8f, true, false, false, true, 0f), DT).active());
    }

    @Test
    void midRangeSurgeFiresOncePerAccelerationRunAndRearmsBelow25Percent() {
        GroundAutoRevLogic logic = new GroundAutoRevLogic();
        hold(logic, inputs(5f, true, false, false, false, 0f), 2);
        GroundAutoRevLogic.Cue first = null;
        for (int tick = 0; tick < 60 && (first == null || !first.active()); tick++) {
            float speed = 5f + 0.4f * tick;
            GroundAutoRevLogic.Cue cue = logic.tick(inputs(speed, true, false, false, false, 0f), DT);
            if (cue.active()) {
                first = cue;
            }
        }
        assertTrue(first != null && first.active(), "crossing 48% top speed must surge");
        assertEquals(GroundAutoRevLogic.Kind.MIDRANGE, first.kind());
        assertEquals(GroundAutoRevLogic.MIDRANGE_SECONDS, first.durationSeconds(), 1.0E-5f);

        for (int tick = 0; tick < 100; tick++) {
            logic.tick(inputs(24f, true, false, false, false, 0f), DT);
        }
        // Still above the 25% reset floor: no second surge.
        for (int tick = 0; tick < 60; tick++) {
            float speed = 12f + 0.1f * tick;
            assertFalse(logic.tick(inputs(speed, true, false, false, false, 0f), DT).active());
        }
        for (int tick = 0; tick < 20; tick++) {
            logic.tick(inputs(4f, true, false, false, false, 0f), DT);
        }
        GroundAutoRevLogic.Cue second = null;
        for (int tick = 0; tick < 80 && (second == null || !second.active()); tick++) {
            float speed = 4f + 0.4f * tick;
            GroundAutoRevLogic.Cue cue = logic.tick(inputs(speed, true, false, false, false, 0f), DT);
            if (cue.active()) {
                second = cue;
            }
        }
        assertTrue(second != null && second.active(), "below 25% resets the mid-range latch");
        assertEquals(GroundAutoRevLogic.Kind.MIDRANGE, second.kind());
    }

    @Test
    void launchChargeHoldsThePullAndContinuesBrieflyAfterRelease() {
        GroundAutoRevLogic logic = new GroundAutoRevLogic();
        GroundAutoRevLogic.Cue cue = logic.tick(inputs(0f, true, false, false, false, 0.20f), DT);
        assertTrue(cue.active());
        assertEquals(GroundAutoRevLogic.Kind.LAUNCH, cue.kind());

        for (int tick = 0; tick < 40; tick++) {
            assertTrue(logic.tick(inputs(0f, true, false, false, false, 0.80f), DT).active(),
                    "charging must keep the rev alive beyond its nominal duration");
        }
        assertTrue(logic.tick(inputs(0.5f, true, false, false, false, 0f), DT).active(),
                "releasing the charge keeps a short launch roar");
        boolean finished = false;
        for (int tick = 0; tick < 20; tick++) {
            if (!logic.tick(inputs(1.0f, true, false, false, false, 0f), DT).active()) {
                finished = true;
                break;
            }
        }
        assertTrue(finished);
        assertEquals(GroundAutoRevLogic.LONG_COOLDOWN_SECONDS, logic.cooldownSeconds(), 0.06f);
    }

    @Test
    void shortAndLongCuesUseDifferentCooldowns() {
        GroundAutoRevLogic shortCue = new GroundAutoRevLogic();
        hold(shortCue, inputs(12f, true, false, false, false, 0f), 20);
        coast(shortCue, 12f, 12);
        GroundAutoRevLogic.Cue shortTrigger = pressUntilActive(shortCue,
                inputs(12f, true, false, false, false, 0f), 4);
        drain(shortCue, inputs(12f, true, false, false, false, 0f));
        assertEquals(GroundAutoRevLogic.SHORT_COOLDOWN_SECONDS, shortCue.cooldownSeconds(), 0.06f);

        GroundAutoRevLogic longCue = new GroundAutoRevLogic();
        hold(longCue, inputs(14f, true, false, false, false, 0f), 20);
        coast(longCue, 14f, 28);
        GroundAutoRevLogic.Cue longTrigger = pressUntilActive(longCue,
                inputs(14f, true, false, false, false, 0f), 4);
        drain(longCue, inputs(14f, true, false, false, false, 0f));
        assertEquals(GroundAutoRevLogic.LONG_COOLDOWN_SECONDS, longCue.cooldownSeconds(), 0.06f);
        assertTrue(shortTrigger.durationSeconds() < longTrigger.durationSeconds());
    }

    @Test
    void unhealthyStatesNeverTriggerAndCancelAnActiveCue() {
        GroundAutoRevLogic logic = new GroundAutoRevLogic();
        for (int tick = 0; tick < 8; tick++) {
            logic.tick(inputs(0f, false, false, false, false, 0f), DT);
        }
        assertFalse(logic.tick(new GroundAutoRevLogic.Inputs(0f, TOP_SPEED, true, false, false,
                false, false, true, true, true, false, 0f), DT).active(), "unmanned");
        assertFalse(logic.tick(new GroundAutoRevLogic.Inputs(0f, TOP_SPEED, true, false, false,
                false, false, false, true, true, true, 0f), DT).active(), "engine off");
        assertFalse(logic.tick(new GroundAutoRevLogic.Inputs(0f, TOP_SPEED, true, false, false,
                false, false, true, false, true, true, 0f), DT).active(), "no fuel");
        assertFalse(logic.tick(new GroundAutoRevLogic.Inputs(0f, TOP_SPEED, true, false, false,
                false, false, true, true, false, true, 0f), DT).active(), "airborne");
        assertFalse(logic.tick(new GroundAutoRevLogic.Inputs(0f, TOP_SPEED, true, false, false,
                false, true, true, true, true, true, 0f), DT).active(), "reversing");

        GroundAutoRevLogic active = new GroundAutoRevLogic();
        assertTrue(active.tick(inputs(0f, true, false, false, false, 0.5f), DT).active());
        assertFalse(active.tick(new GroundAutoRevLogic.Inputs(0f, TOP_SPEED, true, false, false,
                false, false, true, true, false, true, 0.5f), DT).active(),
                "leaving the ground must silence the cue");
        assertEquals(GroundAutoRevLogic.Kind.NONE, active.activeKind());
    }

    @Test
    void cooldownBlocksAnImmediateRepeat() {
        GroundAutoRevLogic logic = new GroundAutoRevLogic();
        hold(logic, inputs(12f, true, false, false, false, 0f), 20);
        coast(logic, 12f, 12);
        GroundAutoRevLogic.Cue cue = pressUntilActive(logic,
                inputs(12f, true, false, false, false, 0f), 4);
        assertTrue(cue.active());
        drain(logic, inputs(12f, true, false, false, false, 0f));

        // Release, wait only 0.4 s, and try again: the 2 s cooldown must reject it.
        coast(logic, 12f, 8);
        for (int tick = 0; tick < 4; tick++) {
            assertFalse(logic.tick(inputs(12f, true, false, false, false, 0f), DT).active());
        }
    }

    private static void hold(GroundAutoRevLogic logic, GroundAutoRevLogic.Inputs inputs,
                             int ticks) {
        for (int tick = 0; tick < ticks; tick++) {
            logic.tick(inputs, DT);
        }
    }

    private static void coast(GroundAutoRevLogic logic, float speed, int ticks) {
        for (int tick = 0; tick < ticks; tick++) {
            logic.tick(inputs(speed, false, false, false, false, 0f), DT);
        }
    }

    private static GroundAutoRevLogic.Cue pressUntilActive(GroundAutoRevLogic logic,
                                                            GroundAutoRevLogic.Inputs inputs,
                                                            int maxTicks) {
        for (int tick = 0; tick < maxTicks; tick++) {
            GroundAutoRevLogic.Cue cue = logic.tick(inputs, DT);
            if (cue.active()) {
                return cue;
            }
        }
        return GroundAutoRevLogic.Cue.NONE;
    }

    private static void drain(GroundAutoRevLogic logic, GroundAutoRevLogic.Inputs inputs) {
        for (int tick = 0; tick < 40; tick++) {
            if (!logic.tick(inputs, DT).active()) {
                return;
            }
        }
    }

    private static GroundAutoRevLogic.Inputs inputs(float speed, boolean throttle, boolean brake,
                                                     boolean handbrake, boolean drifting,
                                                     float launchCharge) {
        return new GroundAutoRevLogic.Inputs(speed, TOP_SPEED, throttle, brake, handbrake,
                drifting, false, true, true, true, true, launchCharge);
    }
}