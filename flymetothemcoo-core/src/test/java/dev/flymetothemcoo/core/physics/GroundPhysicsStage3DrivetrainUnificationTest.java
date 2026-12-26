package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleInput;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * Stage 3 acceptance: the legacy {@code drivetrain == null} physics fork is gone, every vehicle
 * drives through one calibrated {@link DriveForces} path, spin-out uses the full four-patch model
 * for all packs (LOD only for single-point samples), and the five reference prototypes keep or
 * improve the Stage 2 acceleration / top speed / braking / drift baseline.
 */
class GroundPhysicsStage3DrivetrainUnificationTest {
    private static final double GROUND_Y = 64.0;
    private static final float TICK_SECONDS = 0.05f;

    @Test
    void undeclaredDrivetrainUsesInternalNeutralAwdWithoutPublicExposure() {
        GroundPhysicsConfig legacy = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        assertNull(legacy.drivetrain(), "authored config drivetrain must stay null");

        GroundResolvedConfig resolved = GroundResolvedConfig.resolve(legacy);
        assertFalse(resolved.hasAuthoredDrivetrain());
        assertNotNull(resolved.effectiveDrivetrain());
        assertEquals(DriveLayout.Type.AWD, resolved.effectiveDrivetrain().type());
        assertEquals(0.5f, resolved.effectiveDrivetrain().frontTorqueRatio(), 0f);
        assertEquals(0f, resolved.effectiveDrivetrain().lsdAccel(), 0f);
        assertEquals(0f, resolved.effectiveDrivetrain().lsdCoast(), 0f);
        assertEquals(1.0f, resolved.driveForceScale(), 1.0E-6f,
                "an open layout keeps the neutral 1.0 gain");
        assertTrue(resolved.frictionEnvelope() >= 1.0f);

        GroundPhysicsConfig explicit = withDrivetrain(legacy, DriveLayout.awd(0.5f, 0f, 0f));
        GroundPhysicsSolver inferred = new GroundPhysicsSolver(legacy, 0.0, GROUND_Y, 0.0, 0f);
        GroundPhysicsSolver declared = new GroundPhysicsSolver(explicit, 0.0, GROUND_Y, 0.0, 0f);
        GroundTerrainSample sample = fourWheelFlat();
        for (int tick = 0; tick < 120; tick++) {
            VehiclePhysicsInput input = frame(tick, 0.8f, tick < 60 ? 0.2f : -0.35f,
                    false, false, true, sample);
            inferred.step(input);
            declared.step(input);
            assertSamePhysics(inferred, declared, "inferred-vs-declared tick " + tick);
            assertNull(inferred.config().drivetrain(),
                    "solver.config() must still expose the authored null drivetrain");
            assertFalse(inferred.wheelFeedback().valid(),
                    "public API 1.11 wheel feedback stays gated on an authored drivetrain");
            assertTrue(declared.wheelFeedback().valid(),
                    "an authored AWD layout publishes wheel feedback for the same driving");
        }
    }

    @Test
    void spinUsesFullFourPatchModelForNullDrivetrainAndOnlySinglePointTakesLod() {
        GroundPhysicsConfig legacy = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        GroundPhysicsConfig explicit = withDrivetrain(legacy, DriveLayout.awd(0.5f, 0f, 0f));
        GroundTerrainSample four = fourWheelFlat();
        GroundTerrainSample single = GroundTerrainSample.singlePoint(.6f, GROUND_Y, false);

        Trace fourTrace = spinTrace(legacy, explicit, four);
        assertTrue(fourTrace.sawSpin, "the four-wheel sample must enter the inertial spin phase");
        assertSamePhysics(fourTrace.legacy, fourTrace.declared, "four-wheel spin full model");
        assertFalse(fourTrace.legacy.wheelFeedback().valid());
        assertTrue(fourTrace.declared.wheelFeedback().valid());

        Trace singleTrace = spinTrace(legacy, explicit, single);
        assertSamePhysics(singleTrace.legacy, singleTrace.declared,
                "single-point spin LOD model");

        double fourSpeed = fourTrace.legacy.groundState().forwardSpeedMps();
        double singleSpeed = singleTrace.legacy.groundState().forwardSpeedMps();
        double fourYaw = fourTrace.legacy.yaw();
        double singleYaw = singleTrace.legacy.yaw();
        assertTrue(Math.abs(fourSpeed - singleSpeed) > 0.05
                        || Math.abs(fourYaw - singleYaw) > 0.05,
                "four-patch spin and single-point LOD spin must not be identical");

        // Direct explicit-LOD contract on DriftDynamics.stepSpin: the same valid contact frame
        // switches between full four-patch and simplified fallback solely via the boolean flag.
        DriveForces forces = new DriveForces();
        WheelFeedback tyres = new WheelFeedback();
        DriveLayout layout = DriveLayout.awd(0.5f, 0f, 0f);
        forces.resolve(layout, legacy, four, (float) GROUND_Y, 20f, 6f, 7.5f, 0f, true,
                0f, 0f, 0f, true, 1f);
        tyres.solveContacts(forces, layout, 20, 0, true, false, true, legacy, 8, 2, -0.7);
        assertTrue(tyres.valid());
        DriftDynamics full = new DriftDynamics();
        full.rate = 120.0;
        full.stepSpin(legacy, forces, tyres, 3.0, 10.0, 30.0, 1.0, 0.0, true);
        DriftDynamics lod = new DriftDynamics();
        lod.rate = 120.0;
        lod.stepSpin(legacy, forces, tyres, 3.0, 10.0, 30.0, 1.0, 0.0, false);
        assertTrue(Math.abs(full.rate - lod.rate) > 0.1
                        || Math.abs(full.forward - lod.forward) > 0.05,
                "explicit LOD flag must choose between full and simplified spin models");
    }

    @Test
    void prototypeAccelerationTopSpeedBrakingAndDriftRemainAtOrAboveStage2Baseline() {
        // Baselines measured on the pre-Stage-3 solver (commit a0579f2).
        Prototype[] prototypes = {
                new Prototype("STREET_RWD", streetRwd(), 60, 39, 28.0f, 7.005,
                        40, 26.5551, 3, 64.17, 153.97),
                new Prototype("RACE_RWD", raceRwd(), 52, 34, 36.0f, 8.100,
                        32, 21.3556, 2, 64.17, 88.79),
                new Prototype("OFFROAD_AWD", offroadAwd(), -1, 46, 21.0f, 5.748,
                        34, 17.6748, 3, 64.17, 156.36),
                new Prototype("RACE_NULL", raceNullDrivetrain(), 90, 59, 39.0f, 3.487,
                        27, 17.6836, 2, 64.17, 73.70),
                new Prototype("STREET_NULL", GroundPhysicsConfig.defaultsFor(GroundProfile.STREET),
                        86, 56, 28.0f, 3.683, 40, 26.8667, 3, 64.17, 150.07)};
        GroundTerrainSample flat = fourWheelFlat();
        StringBuilder table = new StringBuilder();
        for (Prototype prototype : prototypes) {
            GroundPhysicsConfig config = prototype.config();
            int to100 = ticksTo(config, 100.0 / 3.6);
            int to60 = ticksTo(config, 60.0 / 3.6);
            if (prototype.accel100Baseline() > 0) {
                assertTrue(to100 <= prototype.accel100Baseline(),
                        prototype.name() + " 0-100 regressed: " + to100 + " > "
                                + prototype.accel100Baseline());
            }
            assertTrue(to60 <= prototype.accel60Baseline(),
                    prototype.name() + " 0-60 regressed: " + to60 + " > "
                            + prototype.accel60Baseline());
            double speed20 = speedAfter(config, flat, 20);
            assertTrue(speed20 >= prototype.speed20Baseline() - 0.002,
                    prototype.name() + " early acceleration regressed at tick 20: " + speed20
                            + " < " + prototype.speed20Baseline());

            GroundPhysicsSolver topSolver = new GroundPhysicsSolver(config, 0.0, GROUND_Y, 0.0, 0f);
            for (int tick = 0; tick < 1200; tick++) {
                topSolver.step(frame(tick, 1f, 0f, false, false, false, flat));
            }
            double top = topSolver.groundState().forwardSpeedMps();
            assertTrue(top >= config.maxForwardSpeed() - 0.05,
                    prototype.name() + " must still reach its top speed: " + top);
            assertTrue(top >= prototype.topSpeedBaseline() - 0.05,
                    prototype.name() + " top speed regressed: " + top);

            BrakeResult brake = brakeFrom100(config, flat);
            assertTrue(brake.ticks() <= prototype.brakeTicksBaseline(),
                    prototype.name() + " brake ticks regressed: " + brake.ticks());
            assertTrue(brake.distance() <= prototype.brakeDistanceBaseline() + 0.001,
                    prototype.name() + " brake distance regressed: " + brake.distance()
                            + " > " + prototype.brakeDistanceBaseline());

            DriftResult drift = driftProbe(config, flat);
            assertTrue(drift.onsetTicks() <= prototype.driftOnsetBaseline(),
                    prototype.name() + " drift onset regressed: " + drift.onsetTicks());
            assertTrue(drift.angle() >= prototype.driftAngleBaseline() - 0.05,
                    prototype.name() + " drift angle regressed: " + drift.angle());
            assertTrue(drift.yaw() >= prototype.driftYawBaseline() - 0.05,
                    prototype.name() + " drift yaw regressed: " + drift.yaw());

            table.append(String.format(Locale.ROOT,
                    "%s 0-100=%s(<=%s) 0-60=%d(<=%d) v20=%.3f(>=%.3f) top=%.2f brake=%d/%.3f "
                            + "drift=%d/%.2f/%.2f%n",
                    prototype.name(), to100 < 0 ? "n/a" : Integer.toString(to100),
                    prototype.accel100Baseline() < 0 ? "n/a"
                            : Integer.toString(prototype.accel100Baseline()),
                    to60, prototype.accel60Baseline(), speed20, prototype.speed20Baseline(),
                    top, brake.ticks(), brake.distance(), drift.onsetTicks(), drift.angle(),
                    drift.yaw()));
        }
        System.out.print("[stage3-ground-ab] " + table);
    }

    @Test
    void frontRearAndAllWheelLayoutsKeepDistinctTractionAndLsdSplitGripAndYaw() {
        GroundPhysicsConfig base = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        GroundTerrainSample lowRear = new GroundTerrainSample(.6f, true,
                (float) GROUND_Y, (float) GROUND_Y, (float) GROUND_Y, (float) GROUND_Y,
                false, 1f, 0.2f);
        double fwd = speedOnLayout(base, DriveLayout.fwd(), lowRear, 8.0);
        double awd = speedOnLayout(base, DriveLayout.awd(0.5f, 0f, 0f), lowRear, 8.0);
        double rwd = speedOnLayout(base, DriveLayout.rwd(), lowRear, 8.0);
        assertTrue(fwd > awd + 0.2 && awd > rwd + 0.1,
                "layout traction must stay distinct on split grip: fwd=" + fwd + " awd=" + awd
                        + " rwd=" + rwd);

        // A locked clutch transfers torque away from a lifted wheel, measurably faster.
        GroundTerrainSample lifted = new GroundTerrainSample(.6f, true,
                63.5f, (float) GROUND_Y, (float) GROUND_Y, (float) GROUND_Y, false);
        double open = speedOnLayout(base, DriveLayout.awd(0.5f, 0f, 0f), lifted, 0.0);
        double locked = speedOnLayout(base, DriveLayout.awd(0.5f, 1f, 0f), lifted, 0.0);
        assertTrue(locked > open + 0.2,
                "LSD lock must deliver more traction: open=" + open + " locked=" + locked);

        // Ice/asphalt split grip across axles still yaws asymmetrically in the drift model.
        GroundTerrainSample frontLow = new GroundTerrainSample(.6f, true,
                (float) GROUND_Y, (float) GROUND_Y, (float) GROUND_Y, (float) GROUND_Y,
                false, 0.2f, 1f);
        GroundTerrainSample rearLow = new GroundTerrainSample(.6f, true,
                (float) GROUND_Y, (float) GROUND_Y, (float) GROUND_Y, (float) GROUND_Y,
                false, 1f, 0.2f);
        GroundPhysicsConfig raceBase = GroundPhysicsConfig.defaultsFor(GroundProfile.RACE);
        GroundPhysicsSolver frontDrift = driftOn(raceBase, frontLow);
        GroundPhysicsSolver rearDrift = driftOn(raceBase, rearLow);
        double frontYaw = Math.abs(frontDrift.yaw());
        double rearYaw = Math.abs(rearDrift.yaw());
        assertTrue(frontYaw > 0.5 && rearYaw > 0.5,
                "split axle grip must yaw: front=" + frontYaw + " rear=" + rearYaw);
        assertTrue(rearYaw > frontYaw + 0.5,
                "rear low grip must rotate more (oversteer): front=" + frontYaw
                        + " rear=" + rearYaw);
        assertTrue(Math.abs(rearDrift.groundState().driftAngleDeg())
                        > Math.abs(frontDrift.groundState().driftAngleDeg()) + 0.5,
                "rear low grip must build more slip angle: front="
                        + frontDrift.groundState().driftAngleDeg() + " rear="
                        + rearDrift.groundState().driftAngleDeg());
    }

    // ---------------------------------------------------------------- helpers

    private static Trace spinTrace(GroundPhysicsConfig legacy, GroundPhysicsConfig explicit,
                                   GroundTerrainSample sample) {
        GroundPhysicsSolver a = new GroundPhysicsSolver(legacy, 0.0, GROUND_Y, 0.0, 0f);
        GroundPhysicsSolver b = new GroundPhysicsSolver(explicit, 0.0, GROUND_Y, 0.0, 0f);
        a.setDriftSpinEnabled(true);
        b.setDriftSpinEnabled(true);
        restoreSpeed(a, 20.0);
        restoreSpeed(b, 20.0);
        boolean sawSpin = false;
        for (int tick = 0; tick < 120; tick++) {
            VehiclePhysicsInput input = tick < 15
                    ? frame(tick, 1f, 0f, false, false, true, sample)
                    : frame(tick, 1f, -1f, false, true, true, sample);
            a.step(input);
            b.step(input);
            assertSamePhysics(a, b, "spin tick " + tick);
            sawSpin |= a.driftSpinning();
        }
        return new Trace(a, b, sawSpin);
    }

    private static void assertSamePhysics(GroundPhysicsSolver left, GroundPhysicsSolver right,
                                          String label) {
        assertEquals(left.x(), right.x(), 1.0E-9, label + " x");
        assertEquals(left.y(), right.y(), 1.0E-9, label + " y");
        assertEquals(left.z(), right.z(), 1.0E-9, label + " z");
        assertEquals(left.yaw(), right.yaw(), 1.0E-5, label + " yaw");
        assertEquals(left.vx(), right.vx(), 1.0E-9, label + " vx");
        assertEquals(left.vz(), right.vz(), 1.0E-9, label + " vz");
        assertEquals(left.groundState(), right.groundState(), label + " state");
    }

    private static void restoreSpeed(GroundPhysicsSolver solver, double speedMps) {
        VehiclePhysicsState base = solver.state();
        solver.restore(new VehiclePhysicsState(base.x(), base.y(), base.z(), 0.0, 0.0,
                speedMps / 20.0, base.yaw(), base.pitch(), base.roll(), base.enginePower(),
                base.engineTarget(), base.engineRotation(), base.fuel(), base.maxFuel(),
                base.health(), base.maxHealth(), true, true, false, base.pressingX(),
                base.pressingY(), base.pressingZ()));
    }

    private static double speedOnLayout(GroundPhysicsConfig base, DriveLayout layout,
                                        GroundTerrainSample sample, double startSpeed) {
        GroundPhysicsSolver solver = new GroundPhysicsSolver(withDrivetrain(base, layout),
                0.0, GROUND_Y, 0.0, 0f);
        if (startSpeed > 0) {
            restoreSpeed(solver, startSpeed);
        }
        for (int tick = 0; tick < 60; tick++) {
            solver.step(frame(tick, 1f, 0f, false, false, false, sample));
        }
        return solver.groundState().forwardSpeedMps();
    }

    private static GroundPhysicsSolver driftOn(GroundPhysicsConfig config,
                                                GroundTerrainSample sample) {
        GroundPhysicsSolver solver = new GroundPhysicsSolver(config, 0.0, GROUND_Y, 0.0, 0f);
        restoreSpeed(solver, 15.0);
        for (int tick = 0; tick < 20; tick++) {
            solver.step(frame(tick, 1f, 0.6f, false, false, true, sample));
        }
        return solver;
    }

    private static int ticksTo(GroundPhysicsConfig config, double targetSpeedMps) {
        GroundPhysicsSolver solver = new GroundPhysicsSolver(config, 0.0, GROUND_Y, 0.0, 0f);
        GroundTerrainSample sample = fourWheelFlat();
        for (int tick = 1; tick <= 2000; tick++) {
            solver.step(frame(tick, 1f, 0f, false, false, false, sample));
            if (solver.groundState().forwardSpeedMps() >= targetSpeedMps) {
                return tick;
            }
        }
        return -1;
    }

    private static double speedAfter(GroundPhysicsConfig config, GroundTerrainSample sample,
                                     int ticks) {
        GroundPhysicsSolver solver = new GroundPhysicsSolver(config, 0.0, GROUND_Y, 0.0, 0f);
        for (int tick = 0; tick < ticks; tick++) {
            solver.step(frame(tick, 1f, 0f, false, false, false, sample));
        }
        return solver.groundState().forwardSpeedMps();
    }

    private static BrakeResult brakeFrom100(GroundPhysicsConfig config, GroundTerrainSample sample) {
        GroundPhysicsSolver solver = new GroundPhysicsSolver(config, 0.0, GROUND_Y, 0.0, 0f);
        restoreSpeed(solver, 100.0 / 3.6);
        double startX = solver.x();
        double startZ = solver.z();
        for (int tick = 0; tick < 400; tick++) {
            solver.step(frame(tick, 0f, 0f, true, false, false, sample));
            if (solver.groundState().forwardSpeedMps() <= 0.01) {
                return new BrakeResult(tick + 1,
                        Math.hypot(solver.x() - startX, solver.z() - startZ));
            }
        }
        return new BrakeResult(9999, Math.hypot(solver.x() - startX, solver.z() - startZ));
    }

    private static DriftResult driftProbe(GroundPhysicsConfig config, GroundTerrainSample sample) {
        GroundPhysicsSolver solver = new GroundPhysicsSolver(config, 0.0, GROUND_Y, 0.0, 0f);
        restoreSpeed(solver, 20.0);
        double yawStart = solver.yaw();
        int onset = 9999;
        double angle = 0;
        for (int tick = 0; tick < 40; tick++) {
            solver.step(frame(tick, 1f, 0.65f, false, true, true, sample));
            angle = Math.abs(solver.groundState().driftAngleDeg());
            if (onset == 9999 && angle >= 5.0) {
                onset = tick + 1;
            }
        }
        double yawDelta = Math.abs(((solver.yaw() - yawStart) % 360 + 540) % 360 - 180);
        return new DriftResult(onset, angle, yawDelta);
    }

    private static VehiclePhysicsInput frame(int tick, float throttle, float steer, boolean brake,
                                             boolean handbrake, boolean drift,
                                             GroundTerrainSample sample) {
        return new VehiclePhysicsInput(
                new VehicleInput(tick, throttle, steer, 0f, brake, handbrake), true,
                false, false, sample.averageHeight(), false, 0f, sample, false, drift, 0f);
    }

    private static GroundTerrainSample fourWheelFlat() {
        return GroundTerrainSample.fourWheel(.6f, (float) GROUND_Y, (float) GROUND_Y,
                (float) GROUND_Y, (float) GROUND_Y, false);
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

    private static GroundPhysicsConfig streetRwd() {
        GroundPhysicsConfig d = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        return new GroundPhysicsConfig(d.profile(), d.stepHeight(), d.maxForwardSpeed(),
                d.maxReverseSpeed(), d.acceleration(), d.braking(), d.engineBraking(),
                d.handbrakeDecel(), d.turnRateMax(), d.turnRateHighSpeedFactor(),
                d.steeringSmoothing(), d.grip(), d.driftGrip(), d.driftYawGain(),
                d.surfaceFrictionSensitivity(), d.suspensionTravel(), d.suspensionStiffness(),
                d.suspensionDamping(), d.bodyPitchFactor(), d.bodyRollFactor(), d.massKg(),
                d.rollingResistance(), d.dragCoefficient(), d.steeringDeadzone(), d.climbSpeed(),
                0.4803f, 3.0475f, 1.6099f, d.maxPitchDeg(), d.maxRollDeg(),
                List.of(new GroundPhysicsConfig.WheelPosition(-0.805f, 0.4803f, 1.6891f),
                        new GroundPhysicsConfig.WheelPosition(0.805f, 0.4803f, 1.6891f),
                        new GroundPhysicsConfig.WheelPosition(-0.805f, 0.4803f, -1.3581f),
                        new GroundPhysicsConfig.WheelPosition(0.805f, 0.4803f, -1.3581f)),
                5.48f, true, 1.5f, 0.38f, d.tireType(), d.tuningBounds(),
                new DriveLayout(DriveLayout.Type.RWD, 0f, 0.25f, 0.10f));
    }

    private static GroundPhysicsConfig raceRwd() {
        GroundPhysicsConfig d = GroundPhysicsConfig.defaultsFor(GroundProfile.RACE);
        return new GroundPhysicsConfig(d.profile(), d.stepHeight(), d.maxForwardSpeed(),
                d.maxReverseSpeed(), d.acceleration(), d.braking(), d.engineBraking(),
                d.handbrakeDecel(), d.turnRateMax(), d.turnRateHighSpeedFactor(),
                d.steeringSmoothing(), d.grip(), d.driftGrip(), d.driftYawGain(),
                d.surfaceFrictionSensitivity(), d.suspensionTravel(), d.suspensionStiffness(),
                d.suspensionDamping(), d.bodyPitchFactor(), d.bodyRollFactor(), d.massKg(),
                d.rollingResistance(), d.dragCoefficient(), d.steeringDeadzone(), d.climbSpeed(),
                0.4803f, 3.0475f, 1.597f, d.maxPitchDeg(), d.maxRollDeg(),
                List.of(new GroundPhysicsConfig.WheelPosition(-0.7985f, 0.4803f, 1.6667f),
                        new GroundPhysicsConfig.WheelPosition(0.7985f, 0.4803f, 1.6667f),
                        new GroundPhysicsConfig.WheelPosition(-0.7985f, 0.4803f, -1.3803f),
                        new GroundPhysicsConfig.WheelPosition(0.7985f, 0.4803f, -1.3803f)),
                5.87f, true, 1.5f, 0.48f, d.tireType(), d.tuningBounds(),
                new DriveLayout(DriveLayout.Type.RWD, 0f, 0.55f, 0.25f));
    }

    private static GroundPhysicsConfig offroadAwd() {
        GroundPhysicsConfig d = GroundPhysicsConfig.defaultsFor(GroundProfile.OFFROAD);
        return new GroundPhysicsConfig(d.profile(), d.stepHeight(), d.maxForwardSpeed(),
                d.maxReverseSpeed(), d.acceleration(), d.braking(), d.engineBraking(),
                d.handbrakeDecel(), d.turnRateMax(), d.turnRateHighSpeedFactor(),
                d.steeringSmoothing(), d.grip(), d.driftGrip(), d.driftYawGain(),
                d.surfaceFrictionSensitivity(), d.suspensionTravel(), d.suspensionStiffness(),
                d.suspensionDamping(), d.bodyPitchFactor(), d.bodyRollFactor(), d.massKg(),
                d.rollingResistance(), d.dragCoefficient(), d.steeringDeadzone(), d.climbSpeed(),
                0.4875f, 3.0472f, 1.0359f, d.maxPitchDeg(), d.maxRollDeg(),
                List.of(new GroundPhysicsConfig.WheelPosition(-0.5174f, 0.4875f, 1.5236f),
                        new GroundPhysicsConfig.WheelPosition(0.5174f, 0.4875f, 1.5236f),
                        new GroundPhysicsConfig.WheelPosition(-0.5174f, 0.4875f, -1.5236f),
                        new GroundPhysicsConfig.WheelPosition(0.5174f, 0.4875f, -1.5236f)),
                4.75f, true, 1.5f, 0.30f, d.tireType(), d.tuningBounds(),
                DriveLayout.awd(0.45f, 0.40f, 0.20f));
    }

    private static GroundPhysicsConfig raceNullDrivetrain() {
        GroundPhysicsConfig d = GroundPhysicsConfig.defaultsFor(GroundProfile.RACE);
        return new GroundPhysicsConfig(d.profile(), d.stepHeight(), 39f, 7f, 7.1f, 21f, 1.65f,
                8.6f, 111f, 0.62f, 0.39f, 0.90f, 0.32f, 1.48f, 0.9f, 0.07f, 0.91f, 0.96f,
                0.19f, 0.21f, 1250f, 0.015f, 0.34f, 0.03f, d.climbSpeed(), 0.471f, 3.48f,
                2.0025f, d.maxPitchDeg(), d.maxRollDeg(),
                List.of(new GroundPhysicsConfig.WheelPosition(-1.00125f, 0.471f, 1.74f),
                        new GroundPhysicsConfig.WheelPosition(1.00125f, 0.471f, 1.74f),
                        new GroundPhysicsConfig.WheelPosition(-1.00125f, 0.471f, -1.74f),
                        new GroundPhysicsConfig.WheelPosition(1.00125f, 0.471f, -1.74f)),
                6.142105f, true, 1.5f, 0.25f, d.tireType(), d.tuningBounds(), null);
    }

    private record Trace(GroundPhysicsSolver legacy, GroundPhysicsSolver declared, boolean sawSpin) {
    }

    private record BrakeResult(int ticks, double distance) {
    }

    private record DriftResult(int onsetTicks, double angle, double yaw) {
    }

    private record Prototype(String name, GroundPhysicsConfig config, int accel100Baseline,
                             int accel60Baseline, float topSpeedBaseline, double speed20Baseline,
                             int brakeTicksBaseline, double brakeDistanceBaseline,
                             int driftOnsetBaseline, double driftAngleBaseline,
                             double driftYawBaseline) {
    }
}
