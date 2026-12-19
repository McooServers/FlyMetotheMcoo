package dev.flymetothemcoo.core.physics;

/**
 * Server-authoritative zero-sum tuning projection over a pack's {@link GroundPhysicsConfig}.
 *
 * <p>Every axis is clamped to {@code [-1, 1]} and applies a bounded trade-off so tuning reshapes
 * driving character without allowing an all-stats-up vehicle. Stock input (all zeros) returns the
 * original {@code base} instance directly with zero allocation.</p>
 */
public final class GroundTuningMath {
    private GroundTuningMath() {
    }

    public static GroundPhysicsConfig apply(GroundPhysicsConfig base, float gearRatio,
                                            float driftBalance, float brakeBias,
                                            float suspension, float steeringRatio) {
        if (isNeutral(gearRatio) && isNeutral(driftBalance) && isNeutral(brakeBias)
                && isNeutral(suspension) && isNeutral(steeringRatio)) {
            return base;
        }
        GroundTuningBounds bounds = base.tuningBounds();
        float g = bounds.clampGear(gearRatio);
        float d = bounds.clampDrift(driftBalance);
        float b = bounds.clampBrake(brakeBias);
        float s = bounds.clampSuspension(suspension);
        float t = bounds.clampSteering(steeringRatio);
        if (g == 0f && d == 0f && b == 0f && s == 0f && t == 0f) {
            return base;
        }
        // 1. Gear ratio: shorter (-1) boosts acceleration at the cost of top speed; taller (+1) reverses it.
        float maxForwardSpeed = clamp(base.maxForwardSpeed() * (1f + 0.22f * g), 1f, 80f);
        float maxReverseSpeed = clamp(base.maxReverseSpeed() * (1f + 0.14f * g), 0f, 40f);
        float acceleration = clamp(base.acceleration() * (1f - 0.28f * g), 0.5f, 40f);

        // 2. Drift balance: wide spectrum from F1-style adhesion (-1) to deep drift (+1).
        float grip = clamp(base.grip() * (1f - 0.30f * d), 0.05f, 2.5f);
        float driftGrip = clamp(base.driftGrip() * (1f - 0.35f * d), 0.05f, 2.0f);
        float driftYawGain = clamp(base.driftYawGain() * (1f + 0.32f * d), 0.5f, 3f);
        float downforce = d < 0f
                ? clamp(base.downforce() + (-d) * 0.90f, 0f, 4f)
                : clamp(base.downforce() * (1f - 0.60f * d), 0f, 4f);

        // 3. Brake bias: front/stable (-1) strengthens foot braking; rear/handbrake (+1) sharpens initiation.
        float braking = clamp(base.braking() * (1f - 0.22f * b), 0.5f, 60f);
        float handbrakeDecel = clamp(base.handbrakeDecel() * (1f + 0.35f * b), 0f, 60f);

        // 4. Suspension: soft (-1) softens springs and exaggerates pitch/roll; stiff (+1) tightens and flattens.
        float suspensionStiffness = clamp(base.suspensionStiffness() * (1f + 0.40f * s), 0.05f, 1f);
        float suspensionDamping = clamp(base.suspensionDamping() * (1f + 0.35f * s), 0.05f, 1f);
        float bodyPitchFactor = clamp(base.bodyPitchFactor() * (1f - 0.45f * s), 0f, 2f);
        float bodyRollFactor = clamp(base.bodyRollFactor() * (1f - 0.45f * s), 0f, 2f);

        // 5. Steering ratio: highway (-1) calms high-speed steering; agile (+1) sharpens daily and high-speed response.
        float turnRateMax = clamp(base.turnRateMax() * (1f + 0.22f * t), 5f, 360f);
        float turnRateHighSpeedFactor = clamp(base.turnRateHighSpeedFactor() - 0.22f * t, 0f, 0.95f);
        float steeringSmoothing = clamp(base.steeringSmoothing() * (1f + 0.35f * t), 0.01f, 1f);

        return new GroundPhysicsConfig(
                base.profile(), base.stepHeight(), maxForwardSpeed, maxReverseSpeed, acceleration,
                braking, base.engineBraking(), handbrakeDecel, turnRateMax, turnRateHighSpeedFactor,
                steeringSmoothing, grip, driftGrip, driftYawGain, base.surfaceFrictionSensitivity(),
                base.suspensionTravel(), suspensionStiffness, suspensionDamping, bodyPitchFactor,
                bodyRollFactor, base.massKg(), base.rollingResistance(), base.dragCoefficient(),
                base.steeringDeadzone(), base.climbSpeed(), base.wheelRadius(), base.wheelbase(),
                base.trackWidth(), base.maxPitchDeg(), base.maxRollDeg(), base.wheelPositions(),
                base.bodyLength(), base.launchControlEnabled(), base.launchChargeSeconds(),
                base.launchSpeedRatio(), base.tireType(), downforce, bounds, base.wheelWidth(),base.drivetrain());
    }

    private static boolean isNeutral(float value) {
        return !Float.isFinite(value) || value == 0f;
    }

    private static float clamp(float value, float min, float max) {
        return Float.isFinite(value) ? Math.max(min, Math.min(max, value)) : min;
    }
}
