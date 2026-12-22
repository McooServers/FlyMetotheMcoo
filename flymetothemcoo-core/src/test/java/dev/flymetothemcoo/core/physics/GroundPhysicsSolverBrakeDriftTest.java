package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleInput;
import org.junit.jupiter.api.Test;

/**
 * Space is a stable foot brake and W + Shift is a sustained, linked drift tool.
 *
 * <p>These tests drive the real {@link GroundPhysicsSolver}: the brake probe may never enter
 * reverse, the powered handbrake must retain most of its entry speed for several seconds, and a
 * crawl-speed handbrake pull must not pivot the body on the spot.</p>
 */
class GroundPhysicsSolverBrakeDriftTest {
    private static final double GROUND_Y = 64.0;
    private static final float TICK_SECONDS = 0.05f;

    @Test
    void spaceBrakeStopsQuicklyAndNeverRollsIntoReverse() {
        GroundPhysicsSolver braking = solver(25.0);
        for (int tick = 0; tick < 60; tick++) {
            braking.step(input(tick, 0f, 0f, true, false, false));
        }
        assertEquals(0f, braking.groundState().forwardSpeedMps(), 0.05f);

        GroundPhysicsSolver coasting = solver(25.0);
        for (int tick = 0; tick < 60; tick++) {
            coasting.step(input(tick, 0f, 0f, false, false, false));
        }
        assertTrue(coasting.groundState().forwardSpeedMps() > 5f,
                "coasting must be much slower than the dedicated brake: "
                        + coasting.groundState().forwardSpeedMps());

        for (int tick = 60; tick < 120; tick++) {
            braking.step(input(tick, 0f, 0f, true, false, false));
        }
        assertEquals(0f, braking.groundState().forwardSpeedMps(), 1.0E-3f);
        assertFalse(braking.groundState().reversing(),
                "holding Space must park, never auto-select reverse");
        assertTrue(braking.groundState().braking());
    }

    @Test
    void poweredHandbrakeKeepsMostOfTheEntrySpeedForALongLinkedDrift() {
        GroundPhysicsSolver drift = solver(20.0);
        for (int tick = 0; tick < 30; tick++) {
            drift.step(input(tick, 1f, 0.6f, false, true, true));
        }
        GroundStateSnapshot state = drift.groundState();
        assertTrue(state.forwardSpeedMps() >= 13.0f,
                "W + Shift must keep at least 65% of 20 m/s, got "
                        + state.forwardSpeedMps());
        assertTrue(Math.abs(state.driftAngleDeg()) >= 4f,
                "a real slip angle is required, got " + state.driftAngleDeg());
        assertTrue(Math.abs(drift.yaw()) >= 18f,
                "the drift must rotate the body, yaw=" + drift.yaw());
        assertTrue(state.drifting());

        GroundPhysicsSolver braking = solver(20.0);
        for (int tick = 0; tick < 30; tick++) {
            braking.step(input(tick, 0f, 0.6f, true, false, false));
        }
        assertTrue(drift.groundState().forwardSpeedMps()
                        > braking.groundState().forwardSpeedMps() + 6f,
                "the drift must not scrub like the foot brake");
    }

    @Test
    void nativeHandbrakeWithoutTheDriftChannelStillKeepsMomentumUnderThrottle() {
        GroundPhysicsSolver drift = solver(20.0);
        for (int tick = 0; tick < 30; tick++) {
            drift.step(input(tick, 1f, 0.4f, false, true, false));
        }
        assertTrue(drift.groundState().forwardSpeedMps() >= 14f,
                "the powered handbrake drag must stay light, got "
                        + drift.groundState().forwardSpeedMps());
    }

    @Test
    void liftedThrottleHandbrakeStillSlowsTheCarNaturally() {
        GroundPhysicsSolver handbrake = solver(20.0);
        for (int tick = 0; tick < 30; tick++) {
            handbrake.step(input(tick, 0f, 0f, false, true, true));
        }
        float speed = handbrake.groundState().forwardSpeedMps();
        assertTrue(speed > 4f && speed < 15.5f,
                "a lifted-throttle handbrake pull should slow, not stop instantly: " + speed);
    }

    @Test
    void crawlSpeedHandbrakeCannotSpinTheBodyInPlace() {
        GroundPhysicsSolver solver = solver(0.25);
        for (int tick = 0; tick < 20; tick++) {
            solver.step(input(tick, 0f, 1f, false, true, true));
        }
        assertTrue(Math.abs(solver.yaw()) < 8f,
                "a parking handbrake turn must not pivot the body, yaw=" + solver.yaw());
        assertTrue(Math.abs(solver.groundState().forwardSpeedMps()) < 0.1f);
    }

    @Test
    void bothLaunchGesturesChargeAtStandstillAndFireOnRelease() {
        GroundPhysicsSolver spaceLaunch = solver(0.0);
        for (int tick = 0; tick < 30; tick++) {
            spaceLaunch.step(input(tick, 1f, 0f, true, false, false));
            assertEquals(0f, spaceLaunch.groundState().forwardSpeedMps(), 1.0E-4f,
                    "W + Space launch charge must hold the car still");
        }
        assertEquals(1f, spaceLaunch.groundState().launchCharge(), 0.01f);
        spaceLaunch.step(input(30, 1f, 0f, false, false, false));
        assertTrue(spaceLaunch.groundState().forwardSpeedMps() > 8.5f,
                "Space release must fire the launch: "
                        + spaceLaunch.groundState().forwardSpeedMps());

        GroundPhysicsSolver shiftLaunch = solver(0.0);
        for (int tick = 0; tick < 30; tick++) {
            shiftLaunch.step(input(tick, 1f, 0f, false, true, false));
            assertEquals(0f, shiftLaunch.groundState().forwardSpeedMps(), 1.0E-4f,
                    "W + Shift launch charge must hold the car still");
        }
        assertEquals(1f, shiftLaunch.groundState().launchCharge(), 0.01f);
        shiftLaunch.step(input(30, 1f, 0f, false, false, true));
        assertTrue(shiftLaunch.groundState().forwardSpeedMps() > 8.5f,
                "Shift release must fire the launch: "
                        + shiftLaunch.groundState().forwardSpeedMps());
    }

    private static GroundPhysicsSolver solver(double speedMps) {
        GroundPhysicsSolver solver = new GroundPhysicsSolver(
                GroundPhysicsConfig.defaultsFor(GroundProfile.RACE), 0.0, GROUND_Y, 0.0, 0f);
        VehiclePhysicsState base = solver.state();
        solver.restore(new VehiclePhysicsState(base.x(), base.y(), base.z(), 0.0, 0.0,
                speedMps / 20.0, base.yaw(), base.pitch(), base.roll(), base.enginePower(),
                base.engineTarget(), base.engineRotation(), base.fuel(), base.maxFuel(),
                base.health(), base.maxHealth(), true, true, false, base.pressingX(),
                base.pressingY(), base.pressingZ()));
        return solver;
    }

    private static VehiclePhysicsInput input(int tick, float throttle, float steer, boolean brake,
                                             boolean handbrake, boolean drift) {
        GroundTerrainSample sample = GroundTerrainSample.fourWheel(1f,
                (float) GROUND_Y, (float) GROUND_Y, (float) GROUND_Y, (float) GROUND_Y, false);
        return new VehiclePhysicsInput(
                new VehicleInput(tick, throttle, steer, 0f, brake, handbrake), true,
                false, false, GROUND_Y, false, 0f, sample, false, drift, 0f);
    }

    static float tickSeconds() {
        return TICK_SECONDS;
    }
}