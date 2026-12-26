package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleInput;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * Native-keyboard spin recovery regression for all five ground prototypes.
 *
 * <p>The native keyboard sends {@code DriftPayload} ({@code drift=true, handbrake=true}) while
 * holding Shift and immediately switches back to {@code ControlGroundPayload}
 * ({@code drift=false, handbrake=false}) on release while the throttle stays held. These tests
 * reproduce that channel switch for SPIN entry, backwards slide recovery and ordinary short
 * handbrake drifts.</p>
 */
class GroundSpinRecoveryTest {
    private static final double GROUND_Y = 64.0;
    private static final GroundTerrainSample FLAT = GroundTerrainSample.fourWheel(0.6f,
            64f, 64f, 64f, 64f, false);
    private static final String[] NAMES = {
            "STREET_RWD", "RACE_RWD", "OFFROAD_AWD", "RACE_NULL", "STREET_NULL"};

    private static GroundPhysicsConfig[] configs() {
        return new GroundPhysicsConfig[]{
                streetRwd(), raceRwd(), offroadAwd(), raceNullDrivetrain(),
                GroundPhysicsConfig.defaultsFor(GroundProfile.STREET)};
    }

    private static VehiclePhysicsInput input(int tick, float throttle, float steer,
                                             boolean brake, boolean handbrake, boolean drift) {
        return new VehiclePhysicsInput(new VehicleInput(tick, throttle, steer, 0f, brake, handbrake),
                true, false, false, GROUND_Y, false, 0f, FLAT, false, drift, 0f);
    }

    private static double lateral(GroundPhysicsSolver car) {
        double yaw = Math.toRadians(car.yaw());
        return (car.vx() * Math.cos(yaw) + car.vz() * Math.sin(yaw)) * 20.0;
    }

    private static void accelerate(GroundPhysicsSolver car, int ticks, int seq) {
        for (int t = 0; t < ticks; t++) {
            car.step(input(seq + t, 1f, 0f, false, false, false));
        }
    }

    private static void accelerateTo(GroundPhysicsSolver car, double target, int seq) {
        for (int t = 0; t < 240 && car.groundState().speedMps() < target; t++) {
            car.step(input(seq + t, 1f, 0f, false, false, false));
        }
    }

    private static float wrapDeg(float value) {
        float wrapped = value % 360f;
        if (wrapped >= 180f) wrapped -= 360f;
        if (wrapped < -180f) wrapped += 360f;
        return wrapped;
    }

    private static final class Smoothness {
        double maxYawStep;
        double maxSpeedStep;
        double maxLateralStep;
        double maxImpulse;
        double minForward;
        double maxSpeed;
        boolean sawGrip;
        boolean sawTrackedMode;
        boolean reenteredSpin;
        int exitTick = -1;
        double exitForward;
        double exitSpeed;
        int leftSpinTick = -1;
        double leftSpinForward;
        boolean sawDrift;
        boolean sawZeroCrossing;
    }

    private static Smoothness releaseAndTrack(GroundPhysicsSolver car, int seq, int maxTicks) {
        Smoothness m = new Smoothness();
        float prevYaw = car.yaw();
        double prevSpeed = car.groundState().speedMps();
        double prevLateral = lateral(car);
        double prevForward = car.groundState().forwardSpeedMps();
        double prevVx = car.vx();
        double prevVz = car.vz();
        m.minForward = prevForward;
        m.maxSpeed = prevSpeed;
        for (int dt = 1; dt <= maxTicks; dt++) {
            car.step(input(seq + dt, 1f, 0f, false, false, false));
            GroundStateSnapshot gs = car.groundState();
            double forward = gs.forwardSpeedMps();
            double speed = gs.speedMps();
            double lat = lateral(car);
            double yawStep = Math.abs(wrapDeg(car.yaw() - prevYaw));
            double speedStep = Math.abs(speed - prevSpeed);
            double latStep = Math.abs(lat - prevLateral);
            double impulse = 20.0 * Math.hypot(car.vx() - prevVx, car.vz() - prevVz);
            m.maxYawStep = Math.max(m.maxYawStep, yawStep);
            m.maxSpeedStep = Math.max(m.maxSpeedStep, speedStep);
            m.maxLateralStep = Math.max(m.maxLateralStep, latStep);
            m.maxImpulse = Math.max(m.maxImpulse, impulse);
            m.minForward = Math.min(m.minForward, forward);
            m.maxSpeed = Math.max(m.maxSpeed, speed);
            if (prevForward < 0 && forward >= 0) {
                m.sawZeroCrossing = true;
            }
            String mode = car.handlingMode().name();
            if (!"SPIN".equals(mode) && m.leftSpinTick < 0) {
                m.leftSpinTick = dt;
                m.leftSpinForward = forward;
            }
            if ("SPIN".equals(mode)) {
                if (m.sawTrackedMode) {
                    m.reenteredSpin = true;
                }
            } else {
                m.sawTrackedMode = true;
            }
            if ("DRIFT".equals(mode)) {
                m.sawDrift = true;
            }
            if ("GRIP".equals(mode)) {
                m.sawGrip = true;
                m.exitTick = dt;
                m.exitForward = forward;
                m.exitSpeed = speed;
                break;
            }
            prevYaw = car.yaw();
            prevSpeed = speed;
            prevLateral = lat;
            prevForward = forward;
            prevVx = car.vx();
            prevVz = car.vz();
        }
        return m;
    }

    @Test
    void nativeKeyboardReleaseWhileHoldingThrottleRecoversAllPrototypes() {
        GroundPhysicsConfig[] configs = configs();
        for (int i = 0; i < configs.length; i++) {
            String name = NAMES[i];
            GroundPhysicsSolver car = new GroundPhysicsSolver(configs[i], 0, GROUND_Y, 0, 0f);
            car.setDriftSpinEnabled(true);
            accelerate(car, 120, 0);
            int spinAt = -1;
            for (int t = 0; t < 200; t++) {
                car.step(input(1000 + t, 1f, -1f, false, true, true));
                assertEquals(0f, car.groundState().launchCharge(), 1e-6f, name + " launch charge");
                if (car.driftSpinning()) {
                    spinAt = t;
                    break;
                }
            }
            assertTrue(spinAt >= 0, name + " never entered SPIN");
            assertEquals("SPIN", car.handlingMode().name(), name + " SPIN mode");
            float entryFwd = car.groundState().forwardSpeedMps();
            float entryAngle = Math.abs(car.groundState().driftAngleDeg());
            Smoothness m = releaseAndTrack(car, 2000, 240);
            assertTrue(m.sawGrip, name + " never returned to GRIP");
            assertTrue(m.sawDrift, name + " did not pass through DRIFT recovery");
            assertFalse(m.reenteredSpin, name + " re-entered SPIN during recovery");
            assertTrue(m.exitTick > 0 && m.exitTick <= 75,
                    name + " recovery too slow: " + m.exitTick);
            assertTrue(m.leftSpinTick > 0 && m.leftSpinTick <= 75,
                    name + " SPIN exit too slow: " + m.leftSpinTick);
            assertTrue(m.exitForward > 0.05f, name + " exited without forward speed: " + m.exitForward);
            assertTrue(m.exitSpeed > 0.05f, name + " exited at standstill: " + m.exitSpeed);
            assertTrue(m.maxYawStep < 12.0, name + " yaw jerk " + m.maxYawStep);
            assertTrue(m.maxSpeedStep < 1.2, name + " speed jerk " + m.maxSpeedStep);
            assertTrue(m.maxImpulse < 1.2, name + " velocity impulse " + m.maxImpulse);
            double exitForward = m.exitForward;
            for (int t = 0; t < 60; t++) {
                car.step(input(3000 + t, 1f, 0f, false, false, false));
            }
            double after = car.groundState().forwardSpeedMps();
            assertTrue(after > exitForward + 2.0 && after > 6.0,
                    name + " did not accelerate after recovery: " + exitForward + " -> " + after);
            System.out.println(String.format(Locale.ROOT,
                    "RECOVERY_METRIC scene=holdW pack=%s spin_tick=%d entry_angle=%.1f entry_fwd=%.2f "
                            + "exit_tick=%d exit_fwd=%.2f exit_speed=%.2f spin_exit_tick=%d "
                            + "spin_exit_fwd=%.2f after60_fwd=%.2f "
                            + "max_yaw_step=%.2f max_speed_step=%.2f max_lateral_step=%.2f "
                            + "max_impulse=%.2f min_fwd=%.2f",
                    name, spinAt + 1, entryAngle, entryFwd, m.exitTick, m.exitForward, m.exitSpeed,
                    m.leftSpinTick, m.leftSpinForward, after,
                    m.maxYawStep, m.maxSpeedStep, m.maxLateralStep, m.maxImpulse, m.minForward));
        }
    }

    @Test
    void backwardsSpinReleaseWhileHoldingThrottleRecoversAllPrototypes() {
        GroundPhysicsConfig[] configs = configs();
        for (int i = 0; i < configs.length; i++) {
            String name = NAMES[i];
            GroundPhysicsSolver car = new GroundPhysicsSolver(configs[i], 0, GROUND_Y, 0, 0f);
            car.setDriftSpinEnabled(true);
            accelerate(car, 120, 0);
            int backAt = -1;
            double releaseForward = 0;
            for (int t = 0; t < 240; t++) {
                car.step(input(1000 + t, 1f, -1f, false, true, true));
                if (car.driftSpinning() && car.groundState().forwardSpeedMps() < -1f) {
                    backAt = t;
                    releaseForward = car.groundState().forwardSpeedMps();
                    break;
                }
            }
            assertTrue(backAt >= 0, name + " never reached backwards slip");
            Smoothness m = releaseAndTrack(car, 2000, 300);
            assertTrue(m.sawGrip, name + " never returned to GRIP");
            assertTrue(m.sawZeroCrossing, name + " never decelerated through zero forward speed");
            assertTrue(m.exitTick > 0 && m.exitTick <= 75,
                    name + " backwards recovery too slow: " + m.exitTick);
            assertTrue(m.exitForward > 0.05f, name + " exited backwards: " + m.exitForward);
            assertTrue(m.maxYawStep < 12.0, name + " yaw jerk " + m.maxYawStep);
            assertTrue(m.maxSpeedStep < 1.2, name + " speed jerk " + m.maxSpeedStep);
            assertTrue(m.maxImpulse < 1.2, name + " velocity impulse " + m.maxImpulse);
            double exitForward = m.exitForward;
            for (int t = 0; t < 60; t++) {
                car.step(input(4000 + t, 1f, 0f, false, false, false));
            }
            double after = car.groundState().forwardSpeedMps();
            assertTrue(after > exitForward + 2.0 && after > 6.0,
                    name + " did not recover forwards: " + exitForward + " -> " + after);
            System.out.println(String.format(Locale.ROOT,
                    "RECOVERY_METRIC scene=backwards pack=%s back_tick=%d release_fwd=%.2f "
                            + "exit_tick=%d exit_fwd=%.2f exit_speed=%.2f spin_exit_tick=%d "
                            + "spin_exit_fwd=%.2f after60_fwd=%.2f "
                            + "min_fwd=%.2f max_yaw_step=%.2f max_speed_step=%.2f max_lateral_step=%.2f "
                            + "max_impulse=%.2f",
                    name, backAt + 1, releaseForward, m.exitTick, m.exitForward, m.exitSpeed,
                    m.leftSpinTick, m.leftSpinForward, after,
                    m.minForward, m.maxYawStep, m.maxSpeedStep, m.maxLateralStep, m.maxImpulse));
        }
    }

    @Test
    void shortHandbrakeDriftDoesNotMistriggerSpinAndRecoversSmoothly() {
        GroundPhysicsConfig[] configs = configs();
        for (int i = 0; i < configs.length; i++) {
            String name = NAMES[i];
            GroundPhysicsConfig config = configs[i];
            double[] speeds = {12.0, 16.0, 20.0, config.maxForwardSpeed()};
            for (double target : speeds) {
                if (target > config.maxForwardSpeed()) continue;
                for (int hold : new int[]{25, 30}) {
                    GroundPhysicsSolver car = new GroundPhysicsSolver(config, 0, GROUND_Y, 0, 0f);
                    car.setDriftSpinEnabled(true);
                    accelerateTo(car, target, 0);
                    double speedAtStart = car.groundState().speedMps();
                    double maxAngle = 0;
                    boolean enteredSpin = false;
                    for (int t = 0; t < hold; t++) {
                        car.step(input(1000 + t, 1f, -1f, false, true, true));
                        maxAngle = Math.max(maxAngle,
                                Math.abs(car.groundState().driftAngleDeg()));
                        if (car.driftSpinning() || "SPIN".equals(car.handlingMode().name())) {
                            enteredSpin = true;
                        }
                    }
                    assertFalse(enteredSpin, String.format(Locale.ROOT,
                            "%s speed=%.0f hold=%d mistriggered SPIN angle=%.1f",
                            name, target, hold, maxAngle));
                    assertTrue(maxAngle > 15.0, name + " fixture did not build a slide");
                    Smoothness m = releaseAndTrack(car, 2000, 240);
                    assertTrue(m.sawGrip, name + " short drift never returned to GRIP");
                    assertFalse(m.reenteredSpin,
                            name + " entered SPIN while recovering a short drift");
                    assertTrue(m.exitTick > 0 && m.exitTick <= 60,
                            name + " short drift recovery too slow: " + m.exitTick);
                    assertTrue(m.exitForward > 0.05f,
                            name + " short drift exited without forward speed");
                    assertTrue(m.maxYawStep < 12.0, name + " yaw jerk " + m.maxYawStep);
                    assertTrue(m.maxSpeedStep < 1.2, name + " speed jerk " + m.maxSpeedStep);
                    assertTrue(m.maxLateralStep < 3.5, name + " lateral jerk " + m.maxLateralStep);
                    assertTrue(m.maxImpulse < 5.0, name + " velocity impulse " + m.maxImpulse);
                    double exitForward = m.exitForward;
                    for (int t = 0; t < 40; t++) {
                        car.step(input(3000 + t, 1f, 0f, false, false, false));
                    }
                    double after = car.groundState().forwardSpeedMps();
                    assertTrue(after > 5.0, name + " short drift did not drive away");
                    System.out.println(String.format(Locale.ROOT,
                            "SHORT_METRIC pack=%s speed=%.1f hold=%d max_angle=%.1f "
                                    + "exit_tick=%d exit_fwd=%.2f after40_fwd=%.2f "
                                    + "max_yaw_step=%.2f max_speed_step=%.2f max_lateral_step=%.2f "
                                    + "max_impulse=%.2f",
                            name, speedAtStart, hold, maxAngle, m.exitTick, exitForward, after,
                            m.maxYawStep, m.maxSpeedStep, m.maxLateralStep, m.maxImpulse));
                }
            }
        }
    }

    @Test
    void poweredHandbrakeDriveIsCalibratedAcrossNativeAndPlainTransport() {
        GroundPhysicsConfig[] configs = configs();
        for (int i = 0; i < 3; i++) {
            // The first three prototypes carry LSD calibration (driveForceScale > 1).
            String name = NAMES[i];
            GroundPhysicsConfig config = configs[i];
            GroundPhysicsSolver driftPayload = new GroundPhysicsSolver(config, 0, GROUND_Y, 0, 0f);
            GroundPhysicsSolver plainFrame = new GroundPhysicsSolver(config, 0, GROUND_Y, 0, 0f);
            accelerate(driftPayload, 70, 0);
            accelerate(plainFrame, 70, 0);
            for (int tick = 0; tick < 15; tick++) {
                driftPayload.step(input(100 + tick, 1f, 0.45f, false, true, true));
                plainFrame.step(input(100 + tick, 1f, 0.45f, false, true, false));
                assertEquals(driftPayload.groundState(), plainFrame.groundState(),
                        name + " powered handbrake mismatch at tick " + tick);
                assertEquals(driftPayload.x(), plainFrame.x(), 1.0E-9, name + " x tick " + tick);
                assertEquals(driftPayload.z(), plainFrame.z(), 1.0E-9, name + " z tick " + tick);
                assertEquals(driftPayload.yaw(), plainFrame.yaw(), 1.0E-5f,
                        name + " yaw tick " + tick);
            }
        }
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
}
