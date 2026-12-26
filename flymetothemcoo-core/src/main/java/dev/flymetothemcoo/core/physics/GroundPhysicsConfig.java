package dev.flymetothemcoo.core.physics;

import java.util.ArrayList;
import java.util.List;

/**
 * Immutable, fully validated ground physics configuration.
 *
 * <p>All speeds are metres per second, accelerations metres per second squared, distances blocks
 * and angles degrees. Values are validated strictly: {@code NaN}, infinities and out-of-range
 * numbers are rejected instead of silently clamped, so a malformed pack fails as one isolated
 * package instead of producing an unstable vehicle at runtime.</p>
 *
 * <p>Wheel order is {@code FL, FR, RL, RR}. Vehicle-forward is local {@code +Z}; local {@code +X}
 * is the wheel row labelled "right" in the pack schema. Defaults place the front axle at
 * {@code +wheelbase/2} and the rear axle at {@code -wheelbase/2}.</p>
 */
public record GroundPhysicsConfig(
        GroundProfile profile,
        float stepHeight,
        float maxForwardSpeed,
        float maxReverseSpeed,
        float acceleration,
        float braking,
        float engineBraking,
        float handbrakeDecel,
        float turnRateMax,
        float turnRateHighSpeedFactor,
        float steeringSmoothing,
        float grip,
        float driftGrip,
        float driftYawGain,
        float surfaceFrictionSensitivity,
        float suspensionTravel,
        float suspensionStiffness,
        float suspensionDamping,
        float bodyPitchFactor,
        float bodyRollFactor,
        float massKg,
        float rollingResistance,
        float dragCoefficient,
        float steeringDeadzone,
        float climbSpeed,
        float wheelRadius,
        float wheelbase,
        float trackWidth,
        float maxPitchDeg,
        float maxRollDeg,
        List<WheelPosition> wheelPositions,
        float bodyLength,
        boolean launchControlEnabled,
        float launchChargeSeconds,
        float launchSpeedRatio,
        TireType tireType,
        GroundTuningBounds tuningBounds,
        DriveLayout drivetrain,
        GroundEffectiveTuning derived,
        GroundAdvancedTuningSpec advancedTuning) {

    public GroundPhysicsConfig(GroundProfile profile, float stepHeight, float maxForwardSpeed,
            float maxReverseSpeed, float acceleration, float braking, float engineBraking,
            float handbrakeDecel, float turnRateMax, float turnRateHighSpeedFactor,
            float steeringSmoothing, float grip, float driftGrip, float driftYawGain,
            float surfaceFrictionSensitivity, float suspensionTravel, float suspensionStiffness,
            float suspensionDamping, float bodyPitchFactor, float bodyRollFactor, float massKg,
            float rollingResistance, float dragCoefficient, float steeringDeadzone, float climbSpeed,
            float wheelRadius, float wheelbase, float trackWidth, float maxPitchDeg, float maxRollDeg,
            List<WheelPosition> wheelPositions, float bodyLength, boolean launchControlEnabled,
            float launchChargeSeconds, float launchSpeedRatio) {
        this(profile, stepHeight, maxForwardSpeed, maxReverseSpeed, acceleration, braking, engineBraking,
                handbrakeDecel, turnRateMax, turnRateHighSpeedFactor, steeringSmoothing, grip, driftGrip,
                driftYawGain, surfaceFrictionSensitivity, suspensionTravel, suspensionStiffness,
                suspensionDamping, bodyPitchFactor, bodyRollFactor, massKg, rollingResistance,
                dragCoefficient, steeringDeadzone, climbSpeed, wheelRadius, wheelbase, trackWidth,
                maxPitchDeg, maxRollDeg, wheelPositions, bodyLength, launchControlEnabled,
                launchChargeSeconds, launchSpeedRatio, TireType.DEFAULT);
    }

    public GroundPhysicsConfig(GroundProfile profile, float stepHeight, float maxForwardSpeed,
            float maxReverseSpeed, float acceleration, float braking, float engineBraking,
            float handbrakeDecel, float turnRateMax, float turnRateHighSpeedFactor,
            float steeringSmoothing, float grip, float driftGrip, float driftYawGain,
            float surfaceFrictionSensitivity, float suspensionTravel, float suspensionStiffness,
            float suspensionDamping, float bodyPitchFactor, float bodyRollFactor, float massKg,
            float rollingResistance, float dragCoefficient, float steeringDeadzone, float climbSpeed,
            float wheelRadius, float wheelbase, float trackWidth, float maxPitchDeg, float maxRollDeg,
            List<WheelPosition> wheelPositions, float bodyLength, boolean launchControlEnabled,
            float launchChargeSeconds, float launchSpeedRatio, TireType tireType) {
        this(profile, stepHeight, maxForwardSpeed, maxReverseSpeed, acceleration, braking, engineBraking,
                handbrakeDecel, turnRateMax, turnRateHighSpeedFactor, steeringSmoothing, grip, driftGrip,
                driftYawGain, surfaceFrictionSensitivity, suspensionTravel, suspensionStiffness,
                suspensionDamping, bodyPitchFactor, bodyRollFactor, massKg, rollingResistance,
                dragCoefficient, steeringDeadzone, climbSpeed, wheelRadius, wheelbase, trackWidth,
                maxPitchDeg, maxRollDeg, wheelPositions, bodyLength, launchControlEnabled,
                launchChargeSeconds, launchSpeedRatio, tireType,
                GroundTuningBounds.defaultsFor(profile), null);
    }

    /**
     * Legacy 38-component constructor kept for every pre-Phase-7-Step-2 call site: derived
     * coefficients and advanced bounds default to {@code null}, which the resolver treats as the
     * exact historical stock behaviour.
     */
    public GroundPhysicsConfig(GroundProfile profile, float stepHeight, float maxForwardSpeed,
            float maxReverseSpeed, float acceleration, float braking, float engineBraking,
            float handbrakeDecel, float turnRateMax, float turnRateHighSpeedFactor,
            float steeringSmoothing, float grip, float driftGrip, float driftYawGain,
            float surfaceFrictionSensitivity, float suspensionTravel, float suspensionStiffness,
            float suspensionDamping, float bodyPitchFactor, float bodyRollFactor, float massKg,
            float rollingResistance, float dragCoefficient, float steeringDeadzone, float climbSpeed,
            float wheelRadius, float wheelbase, float trackWidth, float maxPitchDeg, float maxRollDeg,
            List<WheelPosition> wheelPositions, float bodyLength, boolean launchControlEnabled,
            float launchChargeSeconds, float launchSpeedRatio, TireType tireType,
            GroundTuningBounds tuningBounds, DriveLayout drivetrain) {
        this(profile, stepHeight, maxForwardSpeed, maxReverseSpeed, acceleration, braking,
                engineBraking, handbrakeDecel, turnRateMax, turnRateHighSpeedFactor,
                steeringSmoothing, grip, driftGrip, driftYawGain, surfaceFrictionSensitivity,
                suspensionTravel, suspensionStiffness, suspensionDamping, bodyPitchFactor,
                bodyRollFactor, massKg, rollingResistance, dragCoefficient, steeringDeadzone,
                climbSpeed, wheelRadius, wheelbase, trackWidth, maxPitchDeg, maxRollDeg,
                wheelPositions, bodyLength, launchControlEnabled, launchChargeSeconds,
                launchSpeedRatio, tireType, tuningBounds, drivetrain, null, null);
    }

    public static final float DEFAULT_STEERING_DEADZONE = 0.03f;
    public static final float DEFAULT_CLIMB_SPEED = 0.28f;
    public static final float DEFAULT_WHEEL_RADIUS = 0.45f;
    public static final float DEFAULT_WHEELBASE = 2.6f;
    public static final float DEFAULT_TRACK_WIDTH = 1.5f;
    public static final float DEFAULT_MAX_PITCH_DEG = 32.0f;
    public static final float DEFAULT_MAX_ROLL_DEG = 26.0f;
    public static final float DEFAULT_LAUNCH_CHARGE_SECONDS = 1.5f;
    /** Upper bound for {@code body_length}; keeps a malformed pack from scanning a huge footprint. */
    public static final float MAX_BODY_LENGTH = 16.0f;
    public static final float STREET_LAUNCH_SPEED_RATIO = 0.38f;
    public static final float RACE_LAUNCH_SPEED_RATIO = 0.48f;
    public static final float OFFROAD_LAUNCH_SPEED_RATIO = 0.30f;

    /**
     * One wheel position in vehicle-local space (blocks).
     *
     * <p>Signs shared with the ground solver and {@link DriftDynamics}: {@code +X} is the
     * vehicle's right side (FL/RL use negative X, FR/RR positive X in the canonical FL, FR, RL,
     * RR order), {@code +Z} points forward and {@code +Y} points up. {@link DriftDynamics} flips
     * X into its internal left-positive velocity basis; the authored values are never
     * reinterpreted.</p>
     */
    public record WheelPosition(float x, float y, float z) {
        public WheelPosition {
            requireRange("wheelPositions.x", x, -32f, 32f);
            requireRange("wheelPositions.y", y, -32f, 32f);
            requireRange("wheelPositions.z", z, -32f, 32f);
        }
    }

    public GroundPhysicsConfig {
        if (profile == null) {
            throw new IllegalArgumentException("GROUND_INVALID: profile must not be null");
        }
        if (tuningBounds == null) {
            tuningBounds = GroundTuningBounds.defaultsFor(profile);
        }
        requireRange("stepHeight", stepHeight, 0f, 1.5f);
        requireRange("maxForwardSpeed", maxForwardSpeed, 1f, 80f);
        requireRange("maxReverseSpeed", maxReverseSpeed, 0f, 40f);
        requireRange("acceleration", acceleration, 0.5f, 40f);
        requireRange("braking", braking, 0.5f, 60f);
        requireRange("engineBraking", engineBraking, 0f, 20f);
        requireRange("handbrakeDecel", handbrakeDecel, 0f, 60f);
        requireRange("turnRateMax", turnRateMax, 5f, 360f);
        requireRange("turnRateHighSpeedFactor", turnRateHighSpeedFactor, 0f, 0.95f);
        requireRange("steeringSmoothing", steeringSmoothing, 0.01f, 1f);
        requireRange("grip", grip, 0.05f, 1f);
        requireRange("driftGrip", driftGrip, 0.05f, 1f);
        requireRange("driftYawGain", driftYawGain, 0.5f, 3f);
        requireRange("surfaceFrictionSensitivity", surfaceFrictionSensitivity, 0f, 1.5f);
        requireRange("suspensionTravel", suspensionTravel, 0f, 1f);
        requireRange("suspensionStiffness", suspensionStiffness, 0.05f, 1f);
        requireRange("suspensionDamping", suspensionDamping, 0.05f, 1f);
        requireRange("bodyPitchFactor", bodyPitchFactor, 0f, 2f);
        requireRange("bodyRollFactor", bodyRollFactor, 0f, 2f);
        requireRange("massKg", massKg, 100f, 10000f);
        requireRange("rollingResistance", rollingResistance, 0f, 0.2f);
        requireRange("dragCoefficient", dragCoefficient, 0f, 2f);
        requireRange("steeringDeadzone", steeringDeadzone, 0f, 0.5f);
        requireRange("climbSpeed", climbSpeed, 0.02f, 1f);
        requireRange("wheelRadius", wheelRadius, 0.1f, 2f);
        requireRange("wheelbase", wheelbase, 0.5f, 10f);
        requireRange("trackWidth", trackWidth, 0.5f, 10f);
        requireRange("maxPitchDeg", maxPitchDeg, 1f, 89f);
        requireRange("maxRollDeg", maxRollDeg, 1f, 89f);
        requireRange("launchChargeSeconds", launchChargeSeconds, 0.3f, 5.0f);
        requireRange("launchSpeedRatio", launchSpeedRatio, 0.0f, 0.7f);
        if (wheelPositions == null || wheelPositions.size() != 4) {
            throw new IllegalArgumentException(
                    "GROUND_INVALID: wheelPositions must contain exactly 4 [x,y,z] arrays");
        }
        List<WheelPosition> copy = new ArrayList<>(4);
        for (WheelPosition wheel : wheelPositions) {
            if (wheel == null) {
                throw new IllegalArgumentException("GROUND_INVALID: wheelPositions must not contain null");
            }
            copy.add(wheel);
        }
        wheelPositions = List.copyOf(copy);
        requireRange("bodyLength", bodyLength, 0f, MAX_BODY_LENGTH);
        if (bodyLength <= 0f) {
            // A pack that does not author body_length still gets a footprint long enough to cover
            // its own axles plus the wheel radius: third-party bodies never poke their wheels into
            // a wall before the collision footprint touches it.
            float axleExtent = 0f;
            for (WheelPosition wheel : wheelPositions) {
                axleExtent = Math.max(axleExtent, Math.abs(wheel.z()));
            }
            bodyLength = Math.min(MAX_BODY_LENGTH,
                    Math.max(1.0f, axleExtent * 2f + wheelRadius * 2f));
        }
    }

    /** Returns the built-in default template for {@code profile}. */
    public static GroundPhysicsConfig defaultsFor(GroundProfile profile) {
        if (profile == null) {
            throw new IllegalArgumentException("GROUND_INVALID: profile must not be null");
        }
        return switch (profile) {
            case STREET -> create(profile, 0.5f, 28.0f, 8.0f, 7.5f, 14.0f, 1.6f, 11.0f,
                    90.0f, 0.55f, 0.35f, 0.90f, 0.52f, 1.25f, 0.85f, 0.14f, 0.55f, 0.78f,
                    0.45f, 0.55f, 1300f, 0.018f, 0.42f, STREET_LAUNCH_SPEED_RATIO);
            case RACE -> create(profile, 0.0f, 36.0f, 9.0f, 9.5f, 17.0f, 2.0f, 10.0f,
                    105.0f, 0.60f, 0.42f, 0.88f, 0.34f, 1.45f, 1.0f, 0.08f, 0.85f, 0.92f,
                    0.35f, 0.40f, 1150f, 0.015f, 0.35f, RACE_LAUNCH_SPEED_RATIO);
            case OFFROAD -> create(profile, 1.0f, 21.0f, 7.5f, 5.8f, 12.5f, 1.8f, 12.0f,
                    78.0f, 0.48f, 0.28f, 0.82f, 0.48f, 1.18f, 0.45f, 0.36f, 0.28f, 0.66f,
                    0.36f, 0.42f, 1650f, 0.025f, 0.55f, OFFROAD_LAUNCH_SPEED_RATIO);
        };
    }

    private static GroundPhysicsConfig create(GroundProfile profile, float stepHeight,
                                              float maxForwardSpeed, float maxReverseSpeed,
                                              float acceleration, float braking, float engineBraking,
                                              float handbrakeDecel, float turnRateMax,
                                              float turnRateHighSpeedFactor, float steeringSmoothing,
                                              float grip, float driftGrip, float driftYawGain,
                                              float surfaceFrictionSensitivity, float suspensionTravel,
                                              float suspensionStiffness, float suspensionDamping,
                                              float bodyPitchFactor, float bodyRollFactor,
                                              float massKg, float rollingResistance,
                                              float dragCoefficient, float launchSpeedRatio) {
        float halfTrack = DEFAULT_TRACK_WIDTH * 0.5f;
        float halfWheelbase = DEFAULT_WHEELBASE * 0.5f;
        return new GroundPhysicsConfig(profile, stepHeight, maxForwardSpeed, maxReverseSpeed,
                acceleration, braking, engineBraking, handbrakeDecel, turnRateMax,
                turnRateHighSpeedFactor, steeringSmoothing, grip, driftGrip, driftYawGain,
                surfaceFrictionSensitivity, suspensionTravel, suspensionStiffness,
                suspensionDamping, bodyPitchFactor, bodyRollFactor,
                massKg, rollingResistance, dragCoefficient, DEFAULT_STEERING_DEADZONE,
                DEFAULT_CLIMB_SPEED, DEFAULT_WHEEL_RADIUS, DEFAULT_WHEELBASE, DEFAULT_TRACK_WIDTH,
                DEFAULT_MAX_PITCH_DEG, DEFAULT_MAX_ROLL_DEG,
                List.of(new WheelPosition(-halfTrack, 0f, halfWheelbase),
                        new WheelPosition(halfTrack, 0f, halfWheelbase),
                        new WheelPosition(-halfTrack, 0f, -halfWheelbase),
                        new WheelPosition(halfTrack, 0f, -halfWheelbase)),
                0f, true, DEFAULT_LAUNCH_CHARGE_SECONDS, launchSpeedRatio);
    }

    private static void requireRange(String name, float value, float min, float max) {
        if (!Float.isFinite(value) || value < min || value > max) {
            throw new IllegalArgumentException("GROUND_INVALID: " + name + " must be finite and within ["
                    + min + ", " + max + "], got " + value);
        }
    }
}
