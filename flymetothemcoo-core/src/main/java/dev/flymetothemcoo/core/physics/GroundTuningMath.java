package dev.flymetothemcoo.core.physics;

/**
 * Server-authoritative zero-sum tuning projection over a pack's {@link GroundPhysicsConfig}.
 *
 * <p>Every axis is clamped to {@code [-1, 1]} and to the vehicle's {@link GroundTuningBounds},
 * then applies a bounded trade-off so tuning reshapes the driving character without allowing an
 * all-stats-up vehicle. Stock input (all zeros) returns the original {@code base} instance
 * directly with zero allocation.</p>
 *
 * <p>The projection only touches fields that already exist in {@link GroundPhysicsConfig}. Every
 * result is clamped to that record's constructor range, so any valid pack baseline combined with
 * any {@code [-1, 1]} input (including a custom pack sub-range) can never trigger
 * {@link IllegalArgumentException}.</p>
 */
public final class GroundTuningMath {
    private GroundTuningMath() {
    }

    /**
     * Applies the five zero-sum tuning axes using {@code base.tuningBounds()} as the clamp range.
     */
    public static GroundPhysicsConfig apply(GroundPhysicsConfig base, float gearRatio,
                                            float driftBalance, float brakeBias,
                                            float suspension, float steeringRatio) {
        return apply(base, base == null ? null : base.tuningBounds(), gearRatio, driftBalance,
                brakeBias, suspension, steeringRatio);
    }

    /**
     * Applies the five zero-sum tuning axes with an explicit clamp range.
     *
     * <p>A {@code null} {@code bounds} falls back to {@code base.tuningBounds()}. Passing
     * {@link GroundTuningBounds#LOCKED} makes every non-zero request collapse to the stock
     * configuration, which is the {@code assertSame} fast path.</p>
     */
    public static GroundPhysicsConfig apply(GroundPhysicsConfig base, GroundTuningBounds bounds,
                                            float gearRatio, float driftBalance, float brakeBias,
                                            float suspension, float steeringRatio) {
        if (base == null) {
            throw new IllegalArgumentException("GROUND_INVALID: base config must not be null");
        }
        if (isNeutral(gearRatio) && isNeutral(driftBalance) && isNeutral(brakeBias)
                && isNeutral(suspension) && isNeutral(steeringRatio)) {
            return base;
        }
        GroundTuningBounds effective = bounds != null ? bounds : base.tuningBounds();
        float g = effective.clampGear(gearRatio);
        float d = effective.clampDrift(driftBalance);
        float b = effective.clampBrake(brakeBias);
        float s = effective.clampSuspension(suspension);
        float t = effective.clampSteering(steeringRatio);
        if (g == 0f && d == 0f && b == 0f && s == 0f && t == 0f) {
            return base;
        }
        // 1. Gear ratio: shorter (-1) boosts acceleration at the cost of top speed; taller (+1)
        // reverses it.
        float maxForwardSpeed = clamp(base.maxForwardSpeed() * (1f + 0.22f * g), 1f, 80f);
        float maxReverseSpeed = clamp(base.maxReverseSpeed() * (1f + 0.14f * g), 0f, 40f);
        float acceleration = clamp(base.acceleration() * (1f - 0.28f * g), 0.5f, 40f);

        // 2. Drift balance: the low end raises mechanical grip and calms yaw; the high end
        // sharpens the rear axle and widens drift authority.
        float grip = clamp(base.grip() * (1f - 0.30f * d), 0.05f, 1f);
        float driftGrip = clamp(base.driftGrip() * (1f - 0.35f * d), 0.05f, 1f);
        float driftYawGain = clamp(base.driftYawGain() * (1f + 0.32f * d), 0.5f, 3f);

        // 3. Brake bias: front/stable (-1) strengthens foot braking; rear/handbrake (+1) sharpens
        // initiation at the cost of foot-brake authority.
        float braking = clamp(base.braking() * (1f - 0.22f * b), 0.5f, 60f);
        float handbrakeDecel = clamp(base.handbrakeDecel() * (1f + 0.35f * b), 0f, 60f);

        // 4. Suspension: soft (-1) softens springs and exaggerates pitch/roll; stiff (+1) tightens
        // and flattens.
        float suspensionStiffness = clamp(base.suspensionStiffness() * (1f + 0.40f * s), 0.05f, 1f);
        float suspensionDamping = clamp(base.suspensionDamping() * (1f + 0.35f * s), 0.05f, 1f);
        float bodyPitchFactor = clamp(base.bodyPitchFactor() * (1f - 0.45f * s), 0f, 2f);
        float bodyRollFactor = clamp(base.bodyRollFactor() * (1f - 0.45f * s), 0f, 2f);

        // 5. Steering ratio: highway (-1) calms high-speed steering; agile (+1) sharpens daily and
        // high-speed response. The smoothing gain is deliberately larger than the top-speed gain:
        // players perceive "steering sensitivity" as how fast the rack bites, not only as the
        // steady-state yaw rate, so +1 must genuinely quicken the turn-in.
        float turnRateMax = clamp(base.turnRateMax() * (1f + 0.22f * t), 5f, 360f);
        float turnRateHighSpeedFactor = clamp(base.turnRateHighSpeedFactor() - 0.22f * t, 0f, 0.95f);
        float steeringSmoothing = clamp(base.steeringSmoothing() * (1f + 0.70f * t), 0.01f, 1f);

        return new GroundPhysicsConfig(
                base.profile(), base.stepHeight(), maxForwardSpeed, maxReverseSpeed, acceleration,
                braking, base.engineBraking(), handbrakeDecel, turnRateMax, turnRateHighSpeedFactor,
                steeringSmoothing, grip, driftGrip, driftYawGain, base.surfaceFrictionSensitivity(),
                base.suspensionTravel(), suspensionStiffness, suspensionDamping, bodyPitchFactor,
                bodyRollFactor, base.massKg(), base.rollingResistance(), base.dragCoefficient(),
                base.steeringDeadzone(), base.climbSpeed(), base.wheelRadius(), base.wheelbase(),
                base.trackWidth(), base.maxPitchDeg(), base.maxRollDeg(), base.wheelPositions(),
                base.bodyLength(), base.launchControlEnabled(), base.launchChargeSeconds(),
                base.launchSpeedRatio(), base.tireType(), effective, base.drivetrain(),
                base.derived(), base.advancedTuning());
    }

    private static boolean isNeutral(float value) {
        return !Float.isFinite(value) || value == 0f;
    }

    private static float clamp(float value, float min, float max) {
        return Float.isFinite(value) ? Math.max(min, Math.min(max, value)) : min;
    }
}
