package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleInput;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Phase 7B close-out: the opt-in {@link DriveForces} path must react to FWD/RWD/AWD and every
 * differential axis while leaving packs that never declare a drivetrain bit-for-bit unchanged.
 */
class GroundPhysicsSolverDrivetrainTest {

    private static GroundPhysicsSolver approach(DriveLayout layout) {
        var cfg = withDrivetrain(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), layout);
        var car = new GroundPhysicsSolver(cfg, 0, 64, 0, 0);
        for (int i = 0; i < 115; i++) car.step(pedals(i, 1, 0, false, 0));
        assertEquals(28, car.groundState().forwardSpeedMps(), .1);
        return car;
    }

    private static VehiclePhysicsInput pedals(int tick, float gas, float steer, boolean foot, float pressure) {
        return new VehiclePhysicsInput(new VehicleInput(tick, gas, steer, 0, foot, false),
                true, false, false, 64, false, 0, GroundTerrainSample.fourWheel(.6f,64,64,64,64,false),
                false, true, pressure);
    }

    @Test void rollingFrontTyresRetainTurnInUnderLiftAndBraking() {
        for (var layout : List.of(DriveLayout.rwd(), DriveLayout.fwd(), DriveLayout.awd(.5f, 0, 0))) {
            for (int sign : new int[]{-1, 1}) {
                double powered = turnPerMetre(layout, sign, 1, 0);
                for (float pressure : new float[]{0, .3f, .6f}) {
                    double ratio = turnPerMetre(layout, sign, 0, pressure) / powered;
                    assertTrue(ratio > .8 && ratio < 1.2, "curvature ratio=" + ratio + " pressure=" + pressure);
                }
            }
        }
    }

    private static double turnPerMetre(DriveLayout layout, int sign, float gas, float pressure) {
        var car = approach(layout);
        double distance = 0;
        for (int i = 115; i < 125; i++) {
            car.step(pedals(i, gas, sign, false, pressure));
            assertTrue(car.wheelFeedback().valid());
            assertEquals(1, car.wheelFeedback().steeringScale());
            distance += car.speedBlocksPerTick();
        }
        return -sign * car.yaw() / distance;
    }

    @Test void fullBrakeChannelsAgreeAndLockClearsOnRelease() {
        var foot = approach(DriveLayout.rwd());
        var reverse = approach(DriveLayout.rwd());
        var analog = approach(DriveLayout.rwd());
        boolean locked = false;
        for (int i = 115; i < 125; i++) {
            foot.step(pedals(i, 0, -1, true, 0));
            reverse.step(pedals(i, -1, -1, false, 0));
            analog.step(pedals(i, 0, -1, false, 1));
            for (var other : List.of(reverse, analog)) {
                assertEquals(foot.yaw(), other.yaw(), 1e-4);
                assertEquals(foot.groundState().forwardSpeedMps(), other.groundState().forwardSpeedMps(), 1e-4);
                assertFalse(other.groundState().reversing());
            }
            var wheels = foot.wheelFeedback();
            if (i == 115) assertEquals(1, wheels.steeringScale());
            if (wheels.locked(0) || wheels.locked(1)) {
                locked = true;
                assertTrue(wheels.steeringScale() < 1);
            }
        }
        assertTrue(locked);
        for (int i = 125; i < 145; i++) foot.step(pedals(i, 0, -1, false, 0));
        assertEquals(1, foot.wheelFeedback().steeringScale());
    }

    @Test
    void nullDrivetrainKeepsTheHistoricalPathIdenticalTickForTick() {
        GroundPhysicsConfig config = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        GroundPhysicsSolver first = new GroundPhysicsSolver(config, 0.0, 64.0, 0.0, 0f);
        GroundPhysicsSolver second = new GroundPhysicsSolver(config, 0.0, 64.0, 0.0, 0f);

        for (int tick = 0; tick < 120; tick++) {
            VehiclePhysicsInput input = tick < 60 ? input(0.85f, 0f) : input(0.85f, 0.3f);
            first.step(input);
            second.step(input);
            assertEquals(first.x(), second.x(), 0.0, "tick " + tick);
            assertEquals(first.y(), second.y(), 0.0, "tick " + tick);
            assertEquals(first.z(), second.z(), 0.0, "tick " + tick);
            assertEquals(first.yaw(), second.yaw(), 0.0, "tick " + tick);
            assertEquals(first.pitch(), second.pitch(), 0.0, "tick " + tick);
            assertEquals(first.roll(), second.roll(), 0.0, "tick " + tick);
            assertEquals(first.vx(), second.vx(), 0.0, "tick " + tick);
            assertEquals(first.vz(), second.vz(), 0.0, "tick " + tick);
            assertEquals(first.enginePower(), second.enginePower(), 0.0, "tick " + tick);
        }
        assertTrue(first.speedMetersPerSecond() > 1.0, "the baseline car still accelerates");
        assertFalse(config.drivetrain() != null);
    }

    @Test
    void fwdRwdAndAwdAccelerateAndTurnWithoutDivergenceOrNaN() {
        for (DriveLayout layout : List.of(DriveLayout.fwd(), DriveLayout.rwd(),
                DriveLayout.awd(0.4f, 0.2f, 0.3f))) {
            GroundPhysicsConfig config = withDrivetrain(
                    GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), layout);
            GroundPhysicsSolver solver = new GroundPhysicsSolver(config, 0.0, 64.0, 0.0, 0f);
            for (int tick = 0; tick < 160; tick++) {
                solver.step(input(0.9f, tick < 60 ? 0f : 0.4f));
                assertStateFinite(solver, layout.type().name());
            }
            double distance = Math.hypot(solver.x(), solver.z());
            assertTrue(distance > 8.0, layout.type() + " must actually move, moved " + distance);
            assertTrue(Math.abs(solver.yaw()) < 180f, layout.type() + " yaw must stay wrapped");
        }
    }

    @Test
    void differentialTuningProducesReproducibleStepDifferences() {
        GroundPhysicsConfig base = withDrivetrain(
                GroundPhysicsConfig.defaultsFor(GroundProfile.STREET),
                DriveLayout.awd(0.5f, 0.0f, 0.0f));

        double splitLeft = run(base, new VehicleTuning(0f, 0f, 0f, 0f, 0f, -1f, 0f, 0f, ""),
                false, 80);
        double splitRight = run(base, new VehicleTuning(0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, ""),
                false, 80);
        assertTrue(Math.abs(splitRight - splitLeft) > 1.0e-2,
                "diffSplit must change the driven distance");

        double accelOpen = run(base, new VehicleTuning(0f, 0f, 0f, 0f, 0f, 0f, -1f, 0f, ""),
                false, 80);
        double accelLocked = run(base, new VehicleTuning(0f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, ""),
                false, 80);
        assertTrue(accelLocked > accelOpen + 1.0e-2,
                "a locked power-on differential must deliver more traction");

        double coastOpen = run(base, new VehicleTuning(0f, 0f, 0f, 0f, 0f, 0f, 0f, -1f, ""),
                true, 80);
        double coastLocked = run(base, new VehicleTuning(0f, 0f, 0f, 0f, 0f, 0f, 0f, 1f, ""),
                true, 80);
        assertTrue(Math.abs(coastLocked - coastOpen) > 1.0e-3,
                "diffCoast must change the coasting distance");

        double repeat = run(base, new VehicleTuning(0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, ""),
                false, 80);
        assertEquals(splitRight, repeat, 0.0, "the same tuning must be fully deterministic");
    }

    @Test
    void reconfigureSwapsDrivetrainTuningWithoutResettingMotion() {
        GroundPhysicsConfig base = withDrivetrain(
                GroundPhysicsConfig.defaultsFor(GroundProfile.STREET),
                DriveLayout.awd(0.5f, 0f, 0f));
        GroundPhysicsSolver solver = new GroundPhysicsSolver(base, 1.0, 64.0, 2.0, 35f);
        for (int tick = 0; tick < 20; tick++) {
            solver.step(input(0.7f, 0f));
        }
        double x = solver.x();
        double z = solver.z();
        double yaw = solver.yaw();
        GroundPhysicsConfig tuned = TuningResolver.resolveGround(base,
                new VehicleTuning(0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, ""));
        assertNotNull(tuned.drivetrain());
        solver.reconfigure(tuned);
        assertEquals(x, solver.x(), 0.0);
        assertEquals(z, solver.z(), 0.0);
        assertEquals(yaw, solver.yaw(), 0f);
        solver.step(input(0.7f, 0f));
        assertStateFinite(solver, "reconfigured");
        assertTrue(solver.x() != x, "motion continues on the next tick");
    }

    private static double run(GroundPhysicsConfig base, VehicleTuning tuning, boolean coast,
                              int ticks) {
        GroundPhysicsConfig effective = TuningResolver.resolveGround(base, tuning);
        GroundPhysicsSolver solver = new GroundPhysicsSolver(effective, 0.0, 64.0, 0.0, 0f);
        for (int tick = 0; tick < ticks; tick++) {
            boolean accelerate = !coast || tick < 30;
            solver.step(accelerate ? drivetrainInput(0.9f) : drivetrainInput(0f));
        }
        return Math.hypot(solver.x(), solver.z());
    }

    private static void assertStateFinite(GroundPhysicsSolver solver, String label) {
        assertTrue(Double.isFinite(solver.x()), label + " x");
        assertTrue(Double.isFinite(solver.y()), label + " y");
        assertTrue(Double.isFinite(solver.z()), label + " z");
        assertTrue(Float.isFinite(solver.yaw()), label + " yaw");
        assertTrue(Float.isFinite(solver.pitch()), label + " pitch");
        assertTrue(Float.isFinite(solver.roll()), label + " roll");
        assertTrue(Double.isFinite(solver.vx()), label + " vx");
        assertTrue(Double.isFinite(solver.vz()), label + " vz");
        assertTrue(Float.isFinite(solver.enginePower()), label + " engine");
    }

    private static VehiclePhysicsInput input(float throttle, float steer) {
        return input(throttle, steer, GroundTerrainSample.DEFAULT_SURFACE_FRICTION);
    }

    private static VehiclePhysicsInput input(float throttle, float steer, float friction) {
        return new VehiclePhysicsInput(new VehicleInput(1, throttle, steer, 0f, false, false),
                true, false, false, 0.0, false, 0f,
                GroundTerrainSample.singlePoint(friction, 0.0, false), false, false, 0f);
    }

    /**
     * One lifted front wheel creates the asymmetric contact patch a limited-slip differential is
     * designed for; on a perfectly flat sample an open diff already delivers the same per-wheel
     * force and the lock setting would be physically unobservable.
     */
    private static VehiclePhysicsInput drivetrainInput(float throttle) {
        return new VehiclePhysicsInput(new VehicleInput(1, throttle, 0f, 0f, false, false),
                true, false, false, 0.0, false, 0f,
                GroundTerrainSample.fourWheel(0.6f, -1f, 0f, 0f, 0f, false), false, false, 0f);
    }

    private static GroundPhysicsConfig withDrivetrain(GroundPhysicsConfig d, DriveLayout layout) {
        return new GroundPhysicsConfig(d.profile(), d.stepHeight(), d.maxForwardSpeed(),
                d.maxReverseSpeed(), d.acceleration(), d.braking(), d.engineBraking(),
                d.handbrakeDecel(), d.turnRateMax(), d.turnRateHighSpeedFactor(),
                d.steeringSmoothing(), d.grip(), d.driftGrip(), d.driftYawGain(),
                d.surfaceFrictionSensitivity(), d.suspensionTravel(), d.suspensionStiffness(),
                d.suspensionDamping(), d.bodyPitchFactor(), d.bodyRollFactor(), d.massKg(),
                d.rollingResistance(), d.dragCoefficient(), d.steeringDeadzone(), d.climbSpeed(),
                d.wheelRadius(), d.wheelbase(), d.trackWidth(), d.maxPitchDeg(), d.maxRollDeg(),
                d.wheelPositions(), d.bodyLength(), d.launchControlEnabled(),
                d.launchChargeSeconds(), d.launchSpeedRatio(), d.tireType(), d.tuningBounds(),
                layout);
    }
}
