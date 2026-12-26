package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleInput;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.actuator.ActuatorConfig;
import dev.flymetothemcoo.core.ia.AfterburnerConfig;
import dev.flymetothemcoo.core.ia.BoundingBoxDescriptor;
import dev.flymetothemcoo.core.ia.SeatCameraConfig;
import dev.flymetothemcoo.core.ia.VehicleProperties;
import dev.flymetothemcoo.core.ia.VehicleStat;
import dev.flymetothemcoo.core.render.RenderConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Deterministic real-physics audit of every public tuning axis.
 *
 * <p>Unlike {@link TuningTelemetrySimulator}, every probe here resolves the tuning through
 * {@link TuningResolver} and then advances the real {@link GroundPhysicsSolver} or
 * {@link AirPhysicsSolver} for many ticks. Each axis is isolated (the other 28 / 4 / 11 axes are
 * zero) and min / stock / max are compared in an ordinary driving scenario and, where relevant, in
 * the dynamic drift scenario. The fixed-wing advanced block additionally audits all twelve
 * {@link AirAdvancedAxes} through inverted flight, high-G pull-out, knife edge, corner-speed,
 * high-speed authority and the four assist guard rails. The test prints a Markdown-ready evidence
 * table and fails if any axis produces less than the documented perceptibility threshold.</p>
 */
class TuningAllAxesPhysicsAuditTest {
    private static final double GROUND_Y = 64.0;
    private static final float TOP_SPEED_RATIO = 0.48f;
    private static final float TICK_SECONDS = 0.05f;
    private static final double MIN_RELATIVE = 0.02;
    private static final double MIN_ABSOLUTE_HEIGHT = 0.02;

    @Test
    void all29GroundAxesChangeRealPhysicsAndArePerceptible() {
        List<AxisCase> cases = groundCases();
        List<String> failures = new ArrayList<>();
        println("| axis | probe | min | stock | max | delta | note |");
        println("| :--- | :--- | ---: | ---: | ---: | ---: | :--- |");
        for (AxisCase axisCase : cases) {
            GroundPhysicsConfig base = baseConfig(axisCase.drivetrain());
            double min = probeGround(base, axisCase.axis(), axisCase.probe(), valueFor(axisCase.axis(), -1));
            double stock = probeGround(base, axisCase.axis(), axisCase.probe(), 0f);
            double max = probeGround(base, axisCase.axis(), axisCase.probe(), valueFor(axisCase.axis(), 1));
            double delta = Math.abs(max - min);
            double relative = delta / Math.max(1.0E-4, Math.abs(stock));
            boolean pass = relative >= axisCase.minRelative()
                    || delta >= axisCase.minAbsolute();
            pass &= directionOk(axisCase.direction(), min, stock, max);
            println(String.format(Locale.ROOT,
                    "| %s | %s | %.4f | %.4f | %.4f | %.3f%% | %s |",
                    axisCase.label(), axisCase.probe(), min, stock, max, relative * 100.0,
                    pass ? "PASS" : "FAIL"));
            if (!pass) {
                failures.add(axisCase.label() + " (" + axisCase.probe() + " min=" + min
                        + " stock=" + stock + " max=" + max + ")");
            }
        }
        assertTrue(failures.isEmpty(), "weak or unwired ground axes: " + failures);
    }

    @Test
    void allFifteenAirborneProfileAxesChangeRealPhysicsAndArePerceptible() {
        List<String> failures = new ArrayList<>();
        println("| profile.axis | probe | min | stock | max | delta | note |");
        println("| :--- | :--- | ---: | ---: | ---: | ---: | :--- |");
        for (String profile : List.of(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE,
                VehicleDefinition.FLIGHT_PROFILE_HELICOPTER,
                VehicleDefinition.FLIGHT_PROFILE_SPACESHIP)) {
            for (int axis = 0; axis < 5; axis++) {
                AirProbe probe = airProbe(profile, axis);
                double min = probeAir(profile, axis, probe, -1f);
                double stock = probeAir(profile, axis, probe, 0f);
                double max = probeAir(profile, axis, probe, 1f);
                double delta = Math.abs(max - min);
                double relative = delta / Math.max(1.0E-4, Math.abs(stock));
                boolean pass = relative >= MIN_RELATIVE || delta >= 0.01;
                println(String.format(Locale.ROOT,
                        "| %s.%d | %s | %.4f | %.4f | %.4f | %.3f%% | %s |",
                        profile, axis, probe, min, stock, max, relative * 100.0,
                        pass ? "PASS" : "FAIL"));
                if (!pass) {
                    failures.add(profile + "." + axis + " (" + probe + " min=" + min
                            + " stock=" + stock + " max=" + max + ")");
                }
            }
        }
        assertTrue(failures.isEmpty(), "weak or unwired air axes: " + failures);
    }

    @Test
    void allTwelveFixedWingAdvancedAxesChangeRealPhysicsAndArePerceptible() {
        List<String> failures = new ArrayList<>();
        println("| air_adv.axis | probe | min | stock | max | delta | note |");
        println("| :--- | :--- | ---: | ---: | ---: | ---: | :--- |");
        for (AdvancedAxisCase axisCase : advancedCases()) {
            double min = probeAdvancedAir(axisCase.axis(), -1f);
            double stock = probeAdvancedAir(axisCase.axis(), 0f);
            double max = probeAdvancedAir(axisCase.axis(), 1f);
            double delta = Math.abs(max - min);
            double relative = delta / Math.max(1.0E-4, Math.abs(stock));
            boolean pass = relative >= axisCase.minRelative()
                    || delta >= axisCase.minAbsolute();
            pass &= directionOk(axisCase.direction(), min, stock, max);
            println(String.format(Locale.ROOT,
                    "| air_adv.%d:%s | %s | %.4f | %.4f | %.4f | %.3f%% | %s |",
                    axisCase.axis(), axisCase.name(), axisCase.probe(), min, stock, max,
                    relative * 100.0, pass ? "PASS" : "FAIL"));
            if (!pass) {
                failures.add("air_adv." + axisCase.axis() + ":" + axisCase.name()
                        + " (" + axisCase.probe() + " min=" + min + " stock=" + stock
                        + " max=" + max + ")");
            }
        }
        assertTrue(failures.isEmpty(), "weak or unwired fixed-wing advanced axes: " + failures);
    }

    @Test
    void officialFixedWingPresetsProduceDistinctFiniteFlightTrajectories() {
        List<OfficialTuningPresets.TuningPreset> presets =
                OfficialTuningPresets.forVehicle(VehicleType.AIR,
                        VehicleDefinition.FLIGHT_PROFILE_AIRPLANE);
        assertEquals(List.of("air_cruise", "air_aerobatic", "air_stol", "air_racer"),
                presets.stream().map(OfficialTuningPresets.TuningPreset::id).toList());
        VehicleDefinition definition = airDefinition(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE);
        List<String> ids = new ArrayList<>();
        List<double[]> trajectories = new ArrayList<>();
        List<EffectiveAirPhysics> resolved = new ArrayList<>();
        for (OfficialTuningPresets.TuningPreset preset : presets) {
            EffectiveAirPhysics effective = TuningResolver.resolveAir(definition, preset.tuning());
            resolved.add(effective);
            double[] trajectory = presetTrajectory(effective);
            for (double value : trajectory) {
                assertTrue(Double.isFinite(value),
                        preset.id() + " produced a non-finite trajectory value");
            }
            ids.add(preset.id());
            trajectories.add(trajectory);
        }
        for (int i = 0; i < trajectories.size(); i++) {
            for (int j = i + 1; j < trajectories.size(); j++) {
                double[] left = trajectories.get(i);
                double[] right = trajectories.get(j);
                double distance = 0.0;
                for (int index = 0; index < left.length; index++) {
                    distance += Math.abs(left[index] - right[index]);
                }
                assertTrue(distance > 1.0E-3,
                        ids.get(i) + " and " + ids.get(j) + " fly identical trajectories");
            }
        }
        double aerobaticInverted = advancedInvertedLift(resolved.get(1));
        double cruiseInverted = advancedInvertedLift(resolved.get(0));
        assertTrue(aerobaticInverted > cruiseInverted,
                "air_aerobatic must retain inverted lift better than air_cruise: "
                        + aerobaticInverted + " vs " + cruiseInverted);
        double aerobaticRoll = advancedRollPulse(resolved.get(1));
        double cruiseRoll = advancedRollPulse(resolved.get(0));
        assertTrue(aerobaticRoll > cruiseRoll,
                "air_aerobatic must roll faster than air_cruise: "
                        + aerobaticRoll + " vs " + cruiseRoll);
        double racerTopSpeed = presetTopSpeed(resolved.get(3));
        double stolTopSpeed = presetTopSpeed(resolved.get(2));
        assertTrue(racerTopSpeed > stolTopSpeed,
                "air_racer must have a higher top speed than air_stol: "
                        + racerTopSpeed + " vs " + stolTopSpeed);
    }

    @Test
    void stockTuningStillReturnsTheHistoricalConfigReference() {
        GroundPhysicsConfig ground = GroundPhysicsConfig.defaultsFor(GroundProfile.RACE);
        assertEquals(ground, TuningResolver.resolveGround(ground, VehicleTuning.STOCK));
        VehicleDefinition air = airDefinition(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE);
        assertSame(air.iaProperties(), TuningResolver.resolveAir(air, VehicleTuning.STOCK)
                .properties());
    }

    // ------------------------------------------------------------- ground harness

    private static List<AxisCase> groundCases() {
        List<AxisCase> cases = new ArrayList<>();
        cases.add(new AxisCase("gearRatio", 0, false, GroundProbe.ACCEL_80, Direction.MIN_GREATER,
                0.05, 0));
        cases.add(new AxisCase("driftBalance", 1, false, GroundProbe.DRIFT_ANGLE,
                Direction.MAX_GREATER, 0.02, 1.0));
        cases.add(new AxisCase("brakeBias", 2, false, GroundProbe.BRAKE_40,
                Direction.MIN_LESS, 0.02, 0));
        cases.add(new AxisCase("suspension", 3, false, GroundProbe.BODY_ROLL,
                Direction.MIN_GREATER, 0.05, 0.5));
        cases.add(new AxisCase("steeringRatio", 4, false, GroundProbe.CORNER_YAW,
                Direction.MAX_GREATER, 0.05, 2.0));

        cases.add(new AxisCase("diffSplit", 5, true, GroundProbe.DRIVETRAIN_ACCEL,
                Direction.MAX_GREATER, 0.02, 0));
        cases.add(new AxisCase("diffAccel", 6, true, GroundProbe.DRIVETRAIN_YAW_ACCEL,
                Direction.NONE, 0.02, 0.5));
        cases.add(new AxisCase("diffCoast", 7, true, GroundProbe.DRIVETRAIN_YAW_COAST,
                Direction.MIN_GREATER, 0.02, 0.5));

        cases.add(new AxisCase("tirePressureFront", 8, false, GroundProbe.CORNER_YAW,
                Direction.MAX_GREATER, 0.02, 1.0));
        cases.add(new AxisCase("tirePressureRear", 9, false, GroundProbe.HIGH_SPEED_YAW,
                Direction.MIN_GREATER, 0.02, 1.0));
        cases.add(new AxisCase("lowEndTorque", 10, false, GroundProbe.ACCEL_20,
                Direction.MAX_GREATER, 0.05, 0));
        cases.add(new AxisCase("camberFront", 11, false, GroundProbe.CORNER_YAW,
                Direction.MIN_GREATER, 0.02, 1.0));
        cases.add(new AxisCase("camberRear", 12, false, GroundProbe.CORNER_YAW,
                Direction.MAX_GREATER, 0.02, 1.0));
        cases.add(new AxisCase("toeFront", 13, false, GroundProbe.CORNER_YAW,
                Direction.MIN_GREATER, 0.02, 1.0));
        cases.add(new AxisCase("toeRear", 14, false, GroundProbe.HIGH_SPEED_YAW,
                Direction.MIN_GREATER, 0.02, 1.0));
        cases.add(new AxisCase("arbFront", 15, false, GroundProbe.BODY_ROLL,
                Direction.MIN_GREATER, 0.03, 0.4));
        cases.add(new AxisCase("arbRear", 16, false, GroundProbe.CORNER_YAW,
                Direction.MAX_GREATER, 0.03, 1.0));
        cases.add(new AxisCase("springFront", 17, false, GroundProbe.BUMP_FRONT,
                Direction.MAX_GREATER, 0.02, 0.002));
        cases.add(new AxisCase("springRear", 18, false, GroundProbe.BUMP_REAR,
                Direction.MAX_GREATER, 0.02, 0.002));
        cases.add(new AxisCase("bumpFront", 19, false, GroundProbe.BUMP_FRONT,
                Direction.MIN_GREATER, 0.02, 0.002));
        cases.add(new AxisCase("bumpRear", 20, false, GroundProbe.BUMP_REAR,
                Direction.MIN_GREATER, 0.02, 0.002));
        cases.add(new AxisCase("reboundFront", 21, false, GroundProbe.REBOUND_FRONT,
                Direction.MAX_GREATER, 0.02, 0.002));
        cases.add(new AxisCase("reboundRear", 22, false, GroundProbe.REBOUND_REAR,
                Direction.MAX_GREATER, 0.02, 0.002));
        cases.add(new AxisCase("rideHeight", 23, false, GroundProbe.STATIC_HEIGHT,
                Direction.MIN_GREATER, 0, MIN_ABSOLUTE_HEIGHT));
        cases.add(new AxisCase("downforceFront", 24, false, GroundProbe.HIGH_SPEED_YAW,
                Direction.MAX_GREATER, 0.02, 1.0));
        cases.add(new AxisCase("downforceRear", 25, false, GroundProbe.HIGH_SPEED_YAW,
                Direction.MIN_GREATER, 0.02, 1.0));
        cases.add(new AxisCase("brakeFrontBias", 26, false, GroundProbe.BRAKE_40,
                Direction.MAX_LESS, 0.02, 0));
        cases.add(new AxisCase("brakePressure", 27, false, GroundProbe.BRAKE_40,
                Direction.MAX_LESS, 0.05, 0));
        cases.add(new AxisCase("lsdPreload", 28, true, GroundProbe.COAST_SPEED,
                Direction.MAX_LESS, 0.03, 0));
        return cases;
    }

    /**
     * Maps the public 29-axis order to a core tuning. Indices 0-4 are the five base axes, 5-7 the
     * differential offsets and 8-28 the 21 advanced axes in {@link GroundTuningAxes} order.
     */
    private static VehicleTuning tuning(float[] axes) {
        return new VehicleTuning(axes[0], axes[1], axes[2], axes[3], axes[4],
                axes[5], axes[6], axes[7], "", GroundTuningAxes.fromArray(axes, 8));
    }

    private static float valueFor(int axis, int sign) {
        // Downforce front/rear and LSD preload are physically non-negative.
        if (axis == 24 || axis == 25 || axis == 28) {
            return sign < 0 ? 0f : 1f;
        }
        return sign < 0 ? -1f : 1f;
    }

    private static GroundPhysicsConfig baseConfig(boolean drivetrain) {
        GroundPhysicsConfig base = GroundPhysicsConfig.defaultsFor(GroundProfile.RACE);
        return drivetrain
                ? withDrivetrain(base, DriveLayout.awd(0.5f, 0.2f, 0.2f))
                : base;
    }

    private static double probeGround(GroundPhysicsConfig base, int axisIndex, GroundProbe probe,
                                      float axisValue) {
        float[] axes = new float[29];
        axes[axisIndex] = axisValue;
        GroundPhysicsConfig effectiveBase = isSuspensionProbe(probe)
                ? GroundPhysicsConfig.defaultsFor(GroundProfile.OFFROAD) : base;
        GroundPhysicsConfig resolved = TuningResolver.resolveGround(effectiveBase, tuning(axes));
        return switch (probe) {
            case ACCEL_80 -> starting(resolved, 0.0, 80, 1f, 0f, false, false, false, flat());
            case ACCEL_20 -> starting(resolved, 0.0, 20, 1f, 0f, false, false, false, flat());
            case BRAKE_40 -> starting(resolved, 22.0, 40, 0f, 0f, true, false, false, flat());
            case CORNER_YAW -> yawProbe(resolved, 15.0, 30, 1f, 1f, false);
            case HIGH_SPEED_YAW -> yawProbe(resolved, 24.0, 30, 1f, 0.6f, false);
            case BODY_ROLL -> bodyRollProbe(resolved);
            case DRIFT_ANGLE -> driftProbe(resolved, true);
            case DRIFT_SPEED -> driftProbe(resolved, false);
            case BRAKE_TURN_YAW -> yawProbe(resolved, 16.0, 20, 0f, 0.6f, true);
            case BUMP_FRONT -> bumpProbe(resolved, 0, false);
            case REBOUND_FRONT -> bumpProbe(resolved, 0, true);
            case BUMP_REAR -> bumpProbe(resolved, 2, false);
            case REBOUND_REAR -> bumpProbe(resolved, 2, true);
            case STATIC_HEIGHT -> staticHeightProbe(resolved);
            case DRIVETRAIN_ACCEL -> drivetrainAccelProbe(resolved);
            case DRIVETRAIN_YAW_ACCEL -> drivetrainYawProbe(resolved, true);
            case DRIVETRAIN_YAW_COAST -> drivetrainYawProbe(resolved, false);
            case COAST_SPEED -> starting(resolved, 15.0, 60, 0f, 0f, false, false, false, flat());
        };
    }

    private static double yawProbe(GroundPhysicsConfig config, double speed, int ticks,
                                   float throttle, float steer, boolean brake) {
        GroundPhysicsSolver solver = solver(config, speed);
        for (int tick = 0; tick < ticks; tick++) {
            stepGround(solver, tick, throttle, steer, brake, false, false, flat(), false);
        }
        return Math.abs(solver.yaw());
    }

    private static double bodyRollProbe(GroundPhysicsConfig config) {
        GroundPhysicsSolver solver = solver(config, 15.0);
        double peak = 0;
        for (int tick = 0; tick < 30; tick++) {
            stepGround(solver, tick, 1f, 1f, false, false, false, flat(), false);
            peak = Math.max(peak, Math.abs(solver.roll()));
        }
        return peak;
    }

    private static double driftProbe(GroundPhysicsConfig config, boolean angle) {
        GroundPhysicsSolver solver = solver(config, 20.0);
        for (int tick = 0; tick < 30; tick++) {
            stepGround(solver, tick, 1f, 0.6f, false, true, true, flat(), false);
        }
        return angle ? Math.abs(solver.groundState().driftAngleDeg())
                : Math.abs(solver.groundState().forwardSpeedMps());
    }

    private static double starting(GroundPhysicsConfig config, double speed, int ticks,
                                   float throttle, float steer, boolean brake, boolean handbrake,
                                   boolean drift, GroundTerrainSample sample) {
        GroundPhysicsSolver solver = solver(config, speed);
        for (int tick = 0; tick < ticks; tick++) {
            stepGround(solver, tick, throttle, steer, brake, handbrake, drift, sample, false);
        }
        return solver.speedMetersPerSecond();
    }

    private static double bumpProbe(GroundPhysicsConfig config, int wheel, boolean rebound) {
        // The solver's step resolver snaps the body onto a raised wheel, so a terrain bump never
        // strokes the spring in the full vehicle loop. Feed the real suspension dynamics directly
        // with a compression stroke; TuningResolver has already baked every advanced coefficient
        // into `config.derived()`.
        GroundSuspensionDynamics dynamics = new GroundSuspensionDynamics(config);
        double[] flat = {GROUND_Y, GROUND_Y, GROUND_Y, GROUND_Y};
        dynamics.seed(flat, GROUND_Y, config.wheelPositions());
        double[] bump = flat.clone();
        bump[wheel] = GROUND_Y + 0.30;
        double peak = 0;
        for (int tick = 0; tick < 6; tick++) {
            dynamics.updateWheels(bump, GROUND_Y, config.wheelPositions());
            peak = Math.max(peak, dynamics.offset(wheel));
        }
        double settle = 0;
        for (int tick = 0; tick < 30; tick++) {
            dynamics.updateWheels(flat, GROUND_Y, config.wheelPositions());
            settle += Math.abs(dynamics.offset(wheel));
        }
        return rebound ? settle : peak;
    }

    private static boolean isSuspensionProbe(GroundProbe probe) {
        return probe == GroundProbe.BUMP_FRONT || probe == GroundProbe.BUMP_REAR
                || probe == GroundProbe.REBOUND_FRONT || probe == GroundProbe.REBOUND_REAR;
    }

    private static double staticHeightProbe(GroundPhysicsConfig config) {
        GroundPhysicsSolver solver = new GroundPhysicsSolver(config, 0.0, GROUND_Y, 0.0, 0f);
        for (int tick = 0; tick < 12; tick++) {
            stepGround(solver, tick, 0f, 0f, false, false, false, flat(), false);
        }
        return solver.groundState().suspensionFl();
    }

    private static double drivetrainAccelProbe(GroundPhysicsConfig config) {
        GroundPhysicsSolver solver = solver(config, 8.0);
        GroundTerrainSample lowRear = lowRearGrip();
        for (int tick = 0; tick < 40; tick++) {
            stepGround(solver, tick, 1f, 0f, false, false, false, lowRear, false);
        }
        return solver.speedMetersPerSecond();
    }

    private static double drivetrainYawProbe(GroundPhysicsConfig config, boolean power) {
        GroundPhysicsSolver solver = solver(config, 10.0);
        GroundTerrainSample lowRear = lowRearGrip();
        for (int tick = 0; tick < 30; tick++) {
            stepGround(solver, tick, power ? 1f : 0f, 0.7f, false, false, false, lowRear, false);
        }
        return Math.abs(solver.yaw());
    }

    private static double wheelOffset(GroundPhysicsSolver solver, int wheel) {
        GroundStateSnapshot state = solver.groundState();
        return switch (wheel) {
            case 0 -> state.suspensionFl();
            case 1 -> state.suspensionFr();
            case 2 -> state.suspensionRl();
            default -> state.suspensionRr();
        };
    }

    private static GroundPhysicsSolver solver(GroundPhysicsConfig config, double speed) {
        GroundPhysicsSolver solver = new GroundPhysicsSolver(config, 0.0, GROUND_Y, 0.0, 0f);
        if (speed > 0) {
            VehiclePhysicsState base = solver.state();
            solver.restore(new VehiclePhysicsState(base.x(), base.y(), base.z(), 0.0, 0.0,
                    speed / 20.0, base.yaw(), base.pitch(), base.roll(), base.enginePower(),
                    base.engineTarget(), base.engineRotation(), base.fuel(), base.maxFuel(),
                    base.health(), base.maxHealth(), true, true, false, base.pressingX(),
                    base.pressingY(), base.pressingZ()));
        }
        return solver;
    }

    private static void stepGround(GroundPhysicsSolver solver, int tick, float throttle,
                                   float steer, boolean brake, boolean handbrake, boolean drift,
                                   GroundTerrainSample sample, boolean wheelSteering) {
        solver.step(new VehiclePhysicsInput(
                new VehicleInput(tick, throttle, steer, 0f, brake, handbrake), true,
                false, false, GROUND_Y, false, 0f, sample, wheelSteering, drift, 0f));
    }

    private static GroundTerrainSample flat() {
        return GroundTerrainSample.fourWheel(1f, (float) GROUND_Y, (float) GROUND_Y,
                (float) GROUND_Y, (float) GROUND_Y, false);
    }

    private static GroundTerrainSample lowRearGrip() {
        return new GroundTerrainSample(1f, true, (float) GROUND_Y, (float) GROUND_Y,
                (float) GROUND_Y, (float) GROUND_Y, false, 1f, 0.2f);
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

    private static boolean directionOk(Direction direction, double min, double stock,
                                       double max) {
        return switch (direction) {
            case NONE -> true;
            case MIN_GREATER -> min > max;
            case MAX_GREATER -> max > min;
            case MIN_LESS -> min < max;
            case MAX_LESS -> max < min;
        };
    }

    private enum Direction {NONE, MIN_GREATER, MAX_GREATER, MIN_LESS, MAX_LESS}

    private enum GroundProbe {
        ACCEL_80, ACCEL_20, BRAKE_40, CORNER_YAW, HIGH_SPEED_YAW, BODY_ROLL, DRIFT_ANGLE,
        DRIFT_SPEED, BRAKE_TURN_YAW, BUMP_FRONT, BUMP_REAR, REBOUND_FRONT, REBOUND_REAR,
        STATIC_HEIGHT, DRIVETRAIN_ACCEL, DRIVETRAIN_YAW_ACCEL, DRIVETRAIN_YAW_COAST, COAST_SPEED
    }

    private record AxisCase(String label, int axis, boolean drivetrain, GroundProbe probe,
                            Direction direction, double minRelative, double minAbsolute) {
    }

    // --------------------------------------------------------------- air harness

    private static AirProbe airProbe(String profile, int axis) {
        return switch (profile) {
            case VehicleDefinition.FLIGHT_PROFILE_AIRPLANE -> switch (axis) {
                case 0 -> AirProbe.AIRPLANE_CRUISE;
                case 1 -> AirProbe.AIRPLANE_AGILITY;
                case 2 -> AirProbe.AIRPLANE_BRAKE;
                case 3 -> AirProbe.AIRPLANE_DAMPING;
                default -> AirProbe.AIRPLANE_POWER;
            };
            case VehicleDefinition.FLIGHT_PROFILE_HELICOPTER -> switch (axis) {
                case 0 -> AirProbe.HELI_CLIMB;
                case 1 -> AirProbe.HELI_TILT;
                case 2 -> AirProbe.HELI_PITCH;
                case 3 -> AirProbe.HELI_YAW;
                default -> AirProbe.HELI_POWER;
            };
            default -> switch (axis) {
                case 0 -> AirProbe.SHIP_SPEED;
                case 1 -> AirProbe.SHIP_AGILITY;
                case 2 -> AirProbe.SHIP_BRAKE;
                case 3 -> AirProbe.SHIP_VERTICAL;
                default -> AirProbe.SHIP_POWER;
            };
        };
    }

    private static double probeAir(String profile, int axisIndex, AirProbe probe, float axisValue) {
        VehicleTuning tuning = airTuning(axisValue, axisIndex, profile);
        VehicleDefinition definition = airDefinition(profile);
        EffectiveAirPhysics effective = TuningResolver.resolveAir(definition, tuning);
        return switch (probe) {
            case AIRPLANE_CRUISE -> airSpeed(profile, effective,
                    vehicleState(0.0, 100.0, 0.5, false), 60, 1f, 0f, 0f, false, 64.0);
            case AIRPLANE_AGILITY -> airYaw(profile, effective,
                    vehicleState(0.0, 100.0, 0.5, false), 30, 1f, 1f, 0f, false, 64.0);
            case AIRPLANE_BRAKE -> airSpeed(profile, effective,
                    vehicleState(0.0, 100.0, 1.0, false), 30, 0f, 0f, 0f, true, 64.0);
            case AIRPLANE_DAMPING -> airRollDamping(profile, effective);
            case AIRPLANE_POWER -> airSpeed(profile, effective,
                    vehicleState(0.0, 64.0, 0.0, true), 40, 1f, 0f, 0f, false, 64.0);
            case HELI_CLIMB -> airVerticalSpeed(profile, effective,
                    vehicleState(0.0, 100.0, 0.0, false), 60, 1f);
            case HELI_TILT -> airRoll(profile, effective,
                    vehicleState(0.0, 100.0, 0.0, false), 8);
            case HELI_PITCH -> airStrafe(profile, effective,
                    vehicleState(0.0, 100.0, 0.0, false), 30);
            case HELI_YAW -> airYaw(profile, effective,
                    vehicleState(0.0, 100.0, 0.2, false), 30, 1f, 1f, 0f, false, 64.0);
            case HELI_POWER -> airFuelBurn(profile, effective, 40, false);
            case SHIP_SPEED -> shipSpeed(profile, effective, true, 100);
            case SHIP_AGILITY -> shipYaw(profile, effective);
            case SHIP_BRAKE -> shipBrake(profile, effective);
            case SHIP_VERTICAL -> shipVertical(profile, effective);
            case SHIP_POWER -> airFuelBurn(profile, effective, 40, true);
        };
    }

    private static VehicleTuning airTuning(float axisValue, int axisIndex, String profile) {
        float[] axes = new float[5];
        if (axisIndex >= 0 && axisIndex < 5) {
            axes[axisIndex] = axisValue;
        }
        return new VehicleTuning(axes[0], axes[1], axes[2], axes[3], axes[4],
                0f, 0f, 0f, "");
    }

    private static VehiclePhysicsState vehicleState(double x, double y, double speed,
                                                    boolean onGround) {
        return new VehiclePhysicsState(x, y, 0.0, 0.0, 0.0, speed, 0f, 0f, 0f, 1f, 1f, 0f,
                100f, 100f, 100f, 100f, onGround, true, false, 0f, 0f, 0f);
    }

    private static double airSpeed(String profile, EffectiveAirPhysics effective,
                                   VehiclePhysicsState start, int ticks, float throttle,
                                   float steer, float pitch, boolean brake, double groundY) {
        AirPhysicsSolver solver = airSolver(profile, effective, start.y(), groundY);
        solver.restore(start);
        for (int tick = 0; tick < ticks; tick++) {
            solver.step(new VehiclePhysicsInput(
                    new VehicleInput(tick, throttle, steer, pitch, brake), true,
                    false, false, groundY, false, 0f));
        }
        return solver.speedMetersPerSecond();
    }

    private static double airYaw(String profile, EffectiveAirPhysics effective,
                                 VehiclePhysicsState start, int ticks, float throttle,
                                 float steer, float pitch, boolean brake, double groundY) {
        AirPhysicsSolver solver = airSolver(profile, effective, start.y(), groundY);
        solver.restore(start);
        for (int tick = 0; tick < ticks; tick++) {
            solver.step(new VehiclePhysicsInput(
                    new VehicleInput(tick, throttle, steer, pitch, brake), true,
                    false, false, groundY, false, 0f));
        }
        return Math.abs(solver.yaw());
    }

    /**
     * Measures how much roll rate survives a fixed pulse, so the damping tuning axis is audited
     * against the real fixed-wing angular integrator rather than a proxy speed reading.
     */
    private static double airRollDamping(String profile, EffectiveAirPhysics effective) {
        AirPhysicsSolver solver = airSolver(profile, effective, 100.0, 64.0);
        solver.restore(vehicleState(0.0, 100.0, 0.6, false));
        for (int tick = 0; tick < 10; tick++) {
            solver.step(new VehiclePhysicsInput(VehicleInput.axes(tick, 0f, 0f, 0f, 1f, false)
                    .withBodyAxes(), true, false, false, 64.0, false, 0f));
        }
        for (int tick = 10; tick < 20; tick++) {
            solver.step(new VehiclePhysicsInput(VehicleInput.axes(tick, 0f, 0f, 0f, 0f, false)
                    .withBodyAxes(), true, false, false, 64.0, false, 0f));
        }
        return Math.abs(solver.aeroState().rollRateDegPerSec());
    }

    private static double airPitch(String profile, EffectiveAirPhysics effective,
                                   VehiclePhysicsState start, int ticks, float throttle,
                                   float pitch) {
        AirPhysicsSolver solver = airSolver(profile, effective, start.y(), 100.0);
        solver.restore(start);
        for (int tick = 0; tick < ticks; tick++) {
            solver.step(new VehiclePhysicsInput(
                    new VehicleInput(tick, throttle, 0f, pitch, false), true,
                    false, false, 100.0, false, 0f));
        }
        return Math.abs(solver.pitch());
    }

    private static double airVerticalSpeed(String profile, EffectiveAirPhysics effective,
                                           VehiclePhysicsState start, int ticks, float throttle) {
        AirPhysicsSolver solver = airSolver(profile, effective, start.y(), 64.0);
        solver.restore(start);
        for (int tick = 0; tick < ticks; tick++) {
            solver.step(new VehiclePhysicsInput(
                    new VehicleInput(tick, throttle, 0f, 0f, false), true,
                    false, false, 64.0, false, 0f));
        }
        return Math.abs(solver.vy() * 20.0);
    }

    private static double airStrafe(String profile, EffectiveAirPhysics effective,
                                    VehiclePhysicsState start, int ticks) {
        AirPhysicsSolver solver = airSolver(profile, effective, start.y(), 64.0);
        solver.restore(start);
        for (int tick = 0; tick < ticks; tick++) {
            solver.step(new VehiclePhysicsInput(
                    VehicleInput.rotor(tick, 1f, 0f, 0f, 0.7f, 1f), true,
                    false, false, 64.0, false, 0f));
        }
        return Math.hypot(solver.vx(), solver.vz()) * 20.0;
    }

    private static double airRoll(String profile, EffectiveAirPhysics effective,
                                  VehiclePhysicsState start, int ticks) {
        AirPhysicsSolver solver = airSolver(profile, effective, start.y(), 64.0);
        solver.restore(start);
        for (int tick = 0; tick < ticks; tick++) {
            solver.step(new VehiclePhysicsInput(
                    VehicleInput.rotor(tick, 1f, 0f, 0f, 1f, 0f), true,
                    false, false, 64.0, false, 0f));
        }
        return Math.abs(solver.roll());
    }

    private static double airFuelBurn(String profile, EffectiveAirPhysics effective, int ticks,
                                      boolean spaceship) {
        AirPhysicsSolver solver = new AirPhysicsSolver(effective.properties(), profile, 100f,
                Math.max(0.0001f, effective.fuelConsumption()), true, 100f, 1f, 512.0,
                0.0, 100.0, 0.0, 0f, 0f, 100f, 100f, AfterburnerConfig.DISABLED);
        solver.restore(vehicleState(0.0, 100.0, 0.0, false));
        float before = solver.fuel();
        for (int tick = 0; tick < ticks; tick++) {
            VehicleInput control = spaceship
                    ? VehicleInput.spaceship(tick, 1f, 0f, 0f, 0f, 1f)
                    : new VehicleInput(tick, 1f, 0f, 0f, false);
            solver.step(new VehiclePhysicsInput(control, true, false, false, 64.0, false, 0f));
        }
        return before - solver.fuel();
    }

    private static double shipSpeed(String profile, EffectiveAirPhysics effective,
                                    boolean forward, int ticks) {
        AirPhysicsSolver solver = airSolver(profile, effective, 100.0, 64.0);
        solver.restore(vehicleState(0.0, 100.0, 0.0, false));
        for (int tick = 0; tick < ticks; tick++) {
            solver.step(new VehiclePhysicsInput(VehicleInput.spaceship(tick, 0f, 0f, 0f, 0f,
                    forward ? 1f : -1f), true, false, false, 64.0, false, 0f));
        }
        return solver.speedMetersPerSecond();
    }

    private static double shipYaw(String profile, EffectiveAirPhysics effective) {
        AirPhysicsSolver solver = airSolver(profile, effective, 100.0, 64.0);
        solver.restore(vehicleState(0.0, 100.0, 0.2, false));
        for (int tick = 0; tick < 30; tick++) {
            solver.step(new VehiclePhysicsInput(VehicleInput.spaceship(tick, 0f, 1f, 0f, 0f, 0f),
                    true, false, false, 64.0, false, 0f));
        }
        return Math.abs(solver.yaw());
    }

    private static double shipBrake(String profile, EffectiveAirPhysics effective) {
        AirPhysicsSolver solver = airSolver(profile, effective, 100.0, 64.0);
        solver.restore(vehicleState(0.0, 100.0, 1.0, false));
        for (int tick = 0; tick < 30; tick++) {
            solver.step(new VehiclePhysicsInput(VehicleInput.spaceship(tick, 0f, 0f, 0f, 0f, -1f),
                    true, false, false, 64.0, false, 0f));
        }
        return solver.speedMetersPerSecond();
    }

    private static double shipVertical(String profile, EffectiveAirPhysics effective) {
        AirPhysicsSolver solver = airSolver(profile, effective, 100.0, 64.0);
        solver.restore(vehicleState(0.0, 100.0, 0.0, false));
        for (int tick = 0; tick < 40; tick++) {
            solver.step(new VehiclePhysicsInput(VehicleInput.spaceship(tick, 1f, 0f, 0f, 0f,
                    0f, 1f, true), true, false, false, 64.0, false, 0f));
        }
        return Math.hypot(solver.vx(), solver.vy()) * 20.0;
    }

    private static AirPhysicsSolver airSolver(String profile, EffectiveAirPhysics effective,
                                              double startY, double groundY) {
        AirPhysicsSolver solver = new AirPhysicsSolver(effective.properties(), profile, 100f, 0f,
                false, 100f, 1f, 512.0, 0.0, startY, 0.0, 0f, 0f, 100f, 100f,
                AfterburnerConfig.DISABLED);
        solver.setAeroConfig(effective.aero());
        return solver;
    }

    // ------------------------------------------------ fixed-wing advanced harness

    private static List<AdvancedAxisCase> advancedCases() {
        List<AdvancedAxisCase> cases = new ArrayList<>();
        cases.add(new AdvancedAxisCase(0, "wingCamber", "invertedLiftY40",
                Direction.MIN_GREATER, 0.02, 0.5));
        cases.add(new AdvancedAxisCase(1, "wingAspect", "peakLoadFactorG",
                Direction.MIN_GREATER, 0.02, 0.10));
        cases.add(new AdvancedAxisCase(2, "knifeEdge", "knifeEdgeY30",
                Direction.MAX_GREATER, 0.02, 0.10));
        cases.add(new AdvancedAxisCase(3, "cornerSpeedBias", "lowSpeedPitchRate",
                Direction.MIN_GREATER, 0.02, 0.05));
        cases.add(new AdvancedAxisCase(4, "highSpeedAuthority", "highSpeedRoll15",
                Direction.MAX_GREATER, 0.02, 1.0));
        cases.add(new AdvancedAxisCase(5, "rollResponse", "rollPulse5",
                Direction.MAX_GREATER, 0.02, 0.50));
        cases.add(new AdvancedAxisCase(6, "pitchResponse", "pitchPulse5",
                Direction.MAX_GREATER, 0.02, 0.50));
        cases.add(new AdvancedAxisCase(7, "yawResponse", "yawPulse5",
                Direction.MAX_GREATER, 0.02, 0.50));
        cases.add(new AdvancedAxisCase(8, "assistAutoLevel", "remainingRoll20",
                Direction.MIN_GREATER, 0.02, 0.50));
        cases.add(new AdvancedAxisCase(9, "assistCoordTurn", "yaw20",
                Direction.MAX_GREATER, 0.02, 0.50));
        cases.add(new AdvancedAxisCase(10, "assistAutoTrim", "sinkRate30",
                Direction.MAX_GREATER, 0.02, 0.02));
        cases.add(new AdvancedAxisCase(11, "assistAoaCushion", "peakAoa20",
                Direction.MIN_GREATER, 0.02, 0.50));
        return cases;
    }

    private static VehicleTuning advancedAirTuning(int axisIndex, float axisValue) {
        float[] axes = new float[AirAdvancedAxes.AXIS_COUNT];
        if (axisIndex >= 0 && axisIndex < axes.length) {
            axes[axisIndex] = axisValue;
        }
        return new VehicleTuning(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, "",
                AirAdvancedAxes.fromArray(axes, 0).toGroundAxes());
    }

    private static double probeAdvancedAir(int axisIndex, float axisValue) {
        VehicleDefinition definition = airDefinition(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE);
        EffectiveAirPhysics effective = TuningResolver.resolveAir(definition,
                advancedAirTuning(axisIndex, axisValue));
        return switch (axisIndex) {
            case 0 -> advancedInvertedLift(effective);
            case 1 -> advancedPeakLoadFactor(effective);
            case 2 -> advancedKnifeEdgeAltitude(effective);
            case 3 -> advancedCornerSpeedPitchRate(effective);
            case 4 -> advancedHighSpeedRoll(effective);
            case 5 -> advancedRollPulse(effective);
            case 6 -> advancedPitchPulse(effective);
            case 7 -> advancedYawPulse(effective);
            case 8 -> advancedAutoLevel(effective);
            case 9 -> advancedCoordTurn(effective);
            case 10 -> advancedAutoTrim(effective);
            case 11 -> advancedAoaCushion(effective);
            default -> throw new IllegalArgumentException("unknown advanced axis " + axisIndex);
        };
    }

    /**
     * Inverted cruise at the reference speed: a symmetric wing (camber -1) must retain far more
     * lift than a high-camber cruise wing (camber +1), so the final altitude is higher.
     */
    private static double advancedInvertedLift(EffectiveAirPhysics effective) {
        AirPhysicsSolver solver = airSolver(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, effective,
                150.0, 64.0);
        solver.restore(flightState(150.0, 15.0, -10f, 180f));
        for (int tick = 0; tick < 40; tick++) {
            stepFixedWing(solver, tick,
                    VehicleInput.axes(tick, 0.5f, 0f, 0f, 0f, false).withBodyAxes(), 64.0);
        }
        return solver.y();
    }

    /**
     * High-speed 60-degree banked pull: the low-aspect fighter wing (aspect -1) raises the lift
     * ceiling, so its peak load factor is higher than the efficient glider wing (+1).
     */
    private static double advancedPeakLoadFactor(EffectiveAirPhysics effective) {
        AirPhysicsSolver solver = airSolver(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, effective,
                300.0, 64.0);
        // 20 m/s with 8 m/s of sink (about 11 degrees AoA) and a 60-degree bank plus full pull:
        // the low-aspect fighter wing reaches a much higher lift ceiling than the glider wing.
        solver.restore(flightState(300.0, 0.0, -8.0, 20.0, 0f, 60f));
        double peak = 0.0;
        for (int tick = 0; tick < 8; tick++) {
            stepFixedWing(solver, tick,
                    VehicleInput.axes(tick, 0.8f, 0f, -1f, 0f, false).withBodyAxes(), 64.0);
            peak = Math.max(peak, Math.abs(solver.aeroState().loadFactorG()));
        }
        return peak;
    }

    /** 90-degree knife-edge glide: stronger fin lift (knife +1) must lose less altitude. */
    private static double advancedKnifeEdgeAltitude(EffectiveAirPhysics effective) {
        AirPhysicsSolver solver = airSolver(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, effective,
                200.0, 64.0);
        solver.restore(flightState(200.0, 15.0, 0f, 90f));
        for (int tick = 0; tick < 30; tick++) {
            stepFixedWing(solver, tick,
                    VehicleInput.axes(tick, 0.5f, 0f, 0f, 0f, false).withBodyAxes(), 64.0);
        }
        return solver.y();
    }

    /**
     * Low-speed turn authority at 0.70 x reference speed: lowering the corner speed (-1) puts the
     * aircraft at its best turn point, so the achieved pitch rate is higher than with a raised
     * corner speed (+1).
     */
    private static double advancedCornerSpeedPitchRate(EffectiveAirPhysics effective) {
        AirPhysicsSolver solver = airSolver(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, effective,
                150.0, 64.0);
        solver.restore(flightState(150.0, 10.5, 0f, 0f));
        double peak = 0.0;
        for (int tick = 0; tick < 10; tick++) {
            stepFixedWing(solver, tick,
                    VehicleInput.axes(tick, 0.8f, 0f, -1f, 0f, false).withBodyAxes(), 64.0);
            peak = Math.max(peak, Math.abs(solver.aeroState().omegaPitchDegPerTick()));
        }
        return peak;
    }

    /** Full roll at 1.4 x reference speed: crisper high-speed authority (+1) must bank further. */
    private static double advancedHighSpeedRoll(EffectiveAirPhysics effective) {
        AirPhysicsSolver solver = airSolver(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, effective,
                200.0, 64.0);
        solver.restore(flightState(200.0, 21.0, 0f, 0f));
        for (int tick = 0; tick < 15; tick++) {
            stepFixedWing(solver, tick,
                    VehicleInput.axes(tick, 0.8f, 0f, 0f, 1f, false).withBodyAxes(), 64.0);
        }
        return Math.abs(solver.roll());
    }

    /** Five-tick full-roll pulse from level flight; higher response must bank further. */
    private static double advancedRollPulse(EffectiveAirPhysics effective) {
        AirPhysicsSolver solver = airSolver(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, effective,
                150.0, 64.0);
        solver.restore(flightState(150.0, 15.0, 0f, 0f));
        for (int tick = 0; tick < 5; tick++) {
            stepFixedWing(solver, tick,
                    VehicleInput.axes(tick, 0.8f, 0f, 0f, 1f, false).withBodyAxes(), 64.0);
        }
        return Math.abs(solver.roll());
    }

    /** Five-tick full pitch pulse from level flight; higher response must pitch further. */
    private static double advancedPitchPulse(EffectiveAirPhysics effective) {
        AirPhysicsSolver solver = airSolver(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, effective,
                150.0, 64.0);
        solver.restore(flightState(150.0, 15.0, 0f, 0f));
        for (int tick = 0; tick < 5; tick++) {
            stepFixedWing(solver, tick,
                    VehicleInput.axes(tick, 0.8f, 0f, -1f, 0f, false).withBodyAxes(), 64.0);
        }
        return Math.abs(solver.pitch());
    }

    /** Five-tick full yaw pulse in body axes; higher response must yaw further. */
    private static double advancedYawPulse(EffectiveAirPhysics effective) {
        AirPhysicsSolver solver = airSolver(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, effective,
                150.0, 64.0);
        solver.restore(flightState(150.0, 15.0, 0f, 0f));
        for (int tick = 0; tick < 5; tick++) {
            stepFixedWing(solver, tick,
                    VehicleInput.axes(tick, 0.8f, 1f, 0f, 0f, false).withBodyAxes(), 64.0);
        }
        return Math.abs(solver.yaw());
    }

    /** Native-mode hands-off recovery from a 35-degree bank; full auto-level recovers fastest. */
    private static double advancedAutoLevel(EffectiveAirPhysics effective) {
        AirPhysicsSolver solver = airSolver(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, effective,
                150.0, 64.0);
        solver.restore(flightState(150.0, 15.0, 0f, 35f));
        for (int tick = 0; tick < 20; tick++) {
            stepFixedWing(solver, tick, new VehicleInput(tick, 0.5f, 0f, 0f, false), 64.0);
        }
        return Math.abs(solver.roll());
    }

    /** Native-mode 40-degree bank, stick centered; full coordination must turn noticeably faster. */
    private static double advancedCoordTurn(EffectiveAirPhysics effective) {
        AirPhysicsSolver solver = airSolver(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, effective,
                150.0, 64.0);
        solver.restore(flightState(150.0, 15.0, 0f, 40f));
        for (int tick = 0; tick < 20; tick++) {
            stepFixedWing(solver, tick, new VehicleInput(tick, 0.5f, 0f, 0f, false), 64.0);
        }
        return Math.abs(solver.yaw());
    }

    /** Native-mode hands-off cruise at 0.85 x reference speed; full auto-trim must reduce sink. */
    private static double advancedAutoTrim(EffectiveAirPhysics effective) {
        AirPhysicsSolver solver = airSolver(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, effective,
                100.0, 64.0);
        solver.restore(flightState(100.0, 12.75, 0f, 0f));
        for (int tick = 0; tick < 30; tick++) {
            stepFixedWing(solver, tick, new VehicleInput(tick, 0.6f, 0f, 0f, false), 64.0);
        }
        return solver.vy() * 20.0;
    }

    /**
     * Native-mode slow flight at 0.55 x reference speed, full pull for 20 ticks. Turning the AoA
     * cushion off (axis -1, which also widens the stall margin) must allow a higher peak AoA.
     */
    private static double advancedAoaCushion(EffectiveAirPhysics effective) {
        AirPhysicsSolver solver = airSolver(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, effective,
                150.0, 64.0);
        // 0.55 x reference speed (8.25 m/s) entering at 5 degrees of AoA, full pull for 20 ticks:
        // the +1 guard engages before the stall while -1 removes the cushion and widens the margin.
        solver.restore(flightState(150.0, 8.25, -5f, 0f));
        double peak = 0.0;
        for (int tick = 0; tick < 20; tick++) {
            stepFixedWing(solver, tick, new VehicleInput(tick, 0.8f, 0f, -1f, false), 64.0);
            peak = Math.max(peak, Math.abs(solver.aeroState().aoaDeg()));
        }
        return peak;
    }

    private static VehiclePhysicsState flightState(double y, double speedMps, float pitch,
                                                   float roll) {
        return flightState(y, 0.0, 0.0, speedMps, pitch, roll);
    }

    private static VehiclePhysicsState flightState(double y, double vxMps, double vyMps,
                                                   double vzMps, float pitch, float roll) {
        return new VehiclePhysicsState(0.0, y, 0.0, vxMps / 20.0, vyMps / 20.0, vzMps / 20.0,
                0f, pitch, roll, 1f, 1f, 0f, 100f, 100f, 100f, 100f, false, true, false,
                0f, 0f, 0f);
    }

    private static void stepFixedWing(AirPhysicsSolver solver, int tick, VehicleInput control,
                                      double groundY) {
        solver.step(new VehiclePhysicsInput(control, true, false, false, groundY, false, 0f));
    }

    private static double[] presetTrajectory(EffectiveAirPhysics effective) {
        AirPhysicsSolver solver = airSolver(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, effective,
                140.0, 64.0);
        solver.restore(flightState(140.0, 15.0, 0f, 0f));
        for (int tick = 0; tick < 60; tick++) {
            stepFixedWing(solver, tick, new VehicleInput(tick, 1f, 0.35f, 0f, false), 64.0);
        }
        return new double[] {solver.x(), solver.y(), solver.z(), solver.yaw(), solver.pitch(),
                solver.roll(), solver.speedMetersPerSecond()};
    }

    private static double presetTopSpeed(EffectiveAirPhysics effective) {
        AirPhysicsSolver solver = airSolver(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, effective,
                160.0, 64.0);
        solver.restore(flightState(160.0, 10.0, 0f, 0f));
        for (int tick = 0; tick < 160; tick++) {
            stepFixedWing(solver, tick, new VehicleInput(tick, 1f, 0f, 0f, false), 64.0);
        }
        return solver.speedMetersPerSecond();
    }

    private record AdvancedAxisCase(int axis, String name, String probe, Direction direction,
                                    double minRelative, double minAbsolute) {
    }

    private static VehicleDefinition airDefinition(String flightProfile) {
        return new VehicleDefinition("example:audit", VehicleType.AIR, "Audit", "", "",
                airProperties(), false, 100f, 1f, 0, List.of(), List.of(), 100f, 1f, 256.0, 1,
                "minecraft:happy_ghast", false, "red",
                BoundingBoxDescriptor.computeUnified(List.of(), 0f, 0f, 1.75f, 0.85f),
                List.of(), SeatCameraConfig.airDefault(), "author", "license",
                List.of("vanilla_furnace_fuel"), "example", "", Map.of(), flightProfile,
                AfterburnerConfig.DISABLED, null, null, List.of(), null, 0f, 0f,
                VehicleDefinition.DEFAULT_ALLOWED_DIMENSIONS,
                VehicleDefinition.DEFAULT_COLLISION_SAFE_SPEED,
                VehicleDefinition.DEFAULT_COLLISION_DAMAGE_SCALE, List.of(), null,
                ActuatorConfig.NONE, RenderConfig.DEFAULT, 0f, null, GroundTuningBounds.FULL,
                List.of());
    }

    private static VehicleProperties airProperties() {
        return new VehicleProperties(Map.ofEntries(
                Map.entry(VehicleStat.ENGINE_SPEED, 0.03f),
                Map.entry(VehicleStat.FRICTION, 0.01f),
                Map.entry(VehicleStat.LIFT, 0.15f),
                Map.entry(VehicleStat.GLIDE_FACTOR, 0.05f),
                Map.entry(VehicleStat.ROLL_FACTOR, 30f),
                Map.entry(VehicleStat.YAW_SPEED, 5f),
                Map.entry(VehicleStat.PITCH_SPEED, 4f),
                Map.entry(VehicleStat.STABILIZER, 0.1f),
                Map.entry(VehicleStat.BRAKE_FACTOR, 0.95f),
                Map.entry(VehicleStat.ACCELERATION, 1f),
                Map.entry(VehicleStat.ROTATION_DECAY, 0.97f),
                Map.entry(VehicleStat.HORIZONTAL_DECAY, 0.97f),
                Map.entry(VehicleStat.VERTICAL_DECAY, 0.97f),
                Map.entry(VehicleStat.HELICOPTER_CLIMB_SPEED, 8f),
                Map.entry(VehicleStat.HELICOPTER_DESCENT_SPEED, 6f),
                Map.entry(VehicleStat.VERTICAL_SPEED, 0.15f),
                Map.entry(VehicleStat.HELICOPTER_FORWARD_BOOST, 1f),
                Map.entry(VehicleStat.HELICOPTER_TILT_RESPONSE, 0.8f),
                Map.entry(VehicleStat.HELICOPTER_ATTITUDE_DAMPING, 0.6f),
                Map.entry(VehicleStat.HELICOPTER_STRAFE_SPEED, 0.5f),
                Map.entry(VehicleStat.HELICOPTER_BRAKE_ACCELERATION, 8f),
                Map.entry(VehicleStat.SPACESHIP_FORWARD_SPEED, 40f),
                Map.entry(VehicleStat.SPACESHIP_ACCELERATION, 40f),
                Map.entry(VehicleStat.SPACESHIP_BRAKING, 40f),
                Map.entry(VehicleStat.SPACESHIP_REVERSE_SPEED, 10f),
                Map.entry(VehicleStat.SPACESHIP_STRAFE_SPEED, 20f),
                Map.entry(VehicleStat.SPACESHIP_VERTICAL_SPEED, 15f)));
    }

    private static void println(String line) {
        System.out.println("[TUNING-AUDIT] " + line);
    }

    private enum AirProbe {
        AIRPLANE_CRUISE, AIRPLANE_AGILITY, AIRPLANE_BRAKE, AIRPLANE_DAMPING, AIRPLANE_POWER,
        HELI_CLIMB, HELI_TILT, HELI_PITCH, HELI_YAW, HELI_POWER,
        SHIP_SPEED, SHIP_AGILITY, SHIP_BRAKE, SHIP_VERTICAL, SHIP_POWER
    }
}