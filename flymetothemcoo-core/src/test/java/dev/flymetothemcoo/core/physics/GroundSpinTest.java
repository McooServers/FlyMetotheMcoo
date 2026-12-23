package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.*;

import dev.flymetothemcoo.core.VehicleInput;
import org.junit.jupiter.api.Test;

class GroundSpinTest {
    private static final GroundPhysicsConfig STREET = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);

    private static void turn(DriftDynamics d, double speed, boolean enabled, boolean catchSlide) {
        double x = speed, y = 0;
        boolean caught = false;
        for (int t = 0; t < 80 && !d.spinning; t++) {
            if (catchSlide && y > .7 * speed) caught = true;
            d.step(STREET, x, y, caught ? 10 : -40, caught ? 0 : 1, !caught,
                    1, 1, .85, 0, 1, false, enabled);
            // Hold speed constant to isolate yaw dynamics from power and drag.
            double scale = speed / Math.hypot(d.forward, d.side);
            x = d.forward * scale;
            y = d.side * scale;
        }
        if (catchSlide) assertTrue(caught);
    }

    @Test void parkingAndCountersteeringDoNotTriggerSpin() {
        for (double speed : new double[]{.25, 1, 3, 5, 7.9, 8}) {
            var d = new DriftDynamics();
            turn(d, speed, true, false);
            assertFalse(d.spinning);
        }
        var d = new DriftDynamics();
        turn(d, 20, true, true);
        assertFalse(d.spinning);
        var legacy = new DriftDynamics();
        turn(legacy, 20, false, false);
        assertFalse(legacy.spinning);
        assertTrue(Math.abs(Math.atan2(legacy.side, legacy.forward)) <= 1.120001);
    }

    @Test void coastPreservesWorldDirectionUntilRest() {
        var d = new DriftDynamics();
        turn(d, 20, true, false);
        assertTrue(d.spinning);
        double speed = Math.hypot(d.forward, d.side);
        for (int t = 0; t < 100 && d.spinning; t++) {
            double angle = Math.atan2(d.side, d.forward);
            d.coastSpin(d.forward, d.side, 1, 0);
            double next = Math.hypot(d.forward, d.side);
            assertTrue(next < speed);
            if (d.spinning) assertEquals(0, Math.IEEEremainder(Math.atan2(d.side, d.forward)
                    - angle - Math.toRadians(d.rate * .05), 2 * Math.PI), 1e-8);
            speed = next;
        }
        assertFalse(d.spinning);
        assertEquals(0, speed);
        assertEquals(0, d.rate);
    }

    private static void step(GroundPhysicsSolver solver, int tick, float throttle, float steer,
                             boolean foot, boolean hand) {
        solver.step(new VehiclePhysicsInput(new VehicleInput(tick, throttle, steer, 0, foot, hand),
                true, false, false, 64, false, 0, GroundTerrainSample.flat(64), false, true, 0));
    }

    private static GroundPhysicsSolver spin() {
        var car = new GroundPhysicsSolver(STREET, 0, 64, 0, 0);
        car.setDriftSpinEnabled(true);
        for (int t = 0; t < 240; t++) {
            step(car, t, 1, t >= 120 ? -1 : 0, false, t >= 125);
            if (car.groundState().forwardSpeedMps() < -1) {
                assertFalse(car.groundState().reversing());
                assertEquals(0, car.groundState().launchCharge());
                return car;
            }
        }
        throw new AssertionError("did not pass broadside");
    }

    @Test void brakingStopsSoonerAndPowerCannotRestartLaunchDuringSpin() {
        var coast = spin();
        var braking = spin();
        for (int t = 240; t < 245; t++) {
            step(coast, t, 1, -1, false, false);
            step(braking, t, 1, -1, true, false);
            assertEquals(0, braking.groundState().launchCharge());
            assertTrue(braking.speedBlocksPerTick() < coast.speedBlocksPerTick());
        }
        for (int t = 245; t < 350; t++) step(coast, t, 0, 0, false, false);
        assertEquals(0, coast.speedBlocksPerTick(), 1e-6);
        for (int t = 350; t < 370; t++) step(coast, t, 1, 0, false, false);
        assertTrue(coast.groundState().forwardSpeedMps() > 1);
    }

    @Test void ordinaryDrivingIsUnchangedEvenWithServerPermission() {
        for (boolean wheel : new boolean[]{false, true}) {
            var enabled = new GroundPhysicsSolver(STREET, 0, 64, 0, 0);
            var disabled = new GroundPhysicsSolver(STREET, 0, 64, 0, 0);
            enabled.setDriftSpinEnabled(true);
            for (int t = 0; t < 240; t++) {
                var input = new VehiclePhysicsInput(new VehicleInput(t, 1, t >= 120 ? -1 : 0, 0, false, t >= 125),
                        true, false, false, 64, false, 0, GroundTerrainSample.flat(64), wheel, false, 0);
                enabled.step(input);
                disabled.step(input);
                assertEquals(disabled.snapshot(), enabled.snapshot());
                assertEquals(disabled.groundState(), enabled.groundState());
            }
        }
    }

    @Test void collisionClearsRotation() {
        var car = spin();
        car.resolveCollision(car.x(), car.y(), car.z(), 0, 1, 0, true);
        float yaw = car.yaw();
        step(car, 240, 0, 0, false, false);
        assertEquals(yaw, car.yaw(), .001);
        assertFalse(car.groundState().drifting());
    }
}
