package dev.flymetothemcoo.core.physics;

import dev.flymetothemcoo.core.VehicleDefinition;

/**
 * Pure, stateless projection from a per-instance {@link VehicleTuning} onto the pack's base
 * {@link GroundPhysicsConfig} (Phase 7B / FR-16).
 *
 * <p>The produced {@code EffectivePhysics} is cached by the server runtime once per instance, so
 * the physics tick never recomputes tuning math. A stock tuning returns the exact {@code base}
 * instance with zero allocation, which is what guarantees the historical handling is bit-for-bit
 * unchanged for every existing vehicle.</p>
 *
 * <p>Only the tunable numeric fields of {@link GroundPhysicsConfig} can ever change. The strict
 * no-touch blacklist ({@code stepHeight}, {@code wheelPositions}, hitbox values, {@code maxHealth},
 * fuel capacity, dimensions, ...) is enforced structurally: the projection copies
 * {@link GroundTuningMath}'s output and only replaces the optional {@link DriveLayout}.</p>
 */
public final class TuningResolver {
    private TuningResolver() {
    }

    /**
     * Resolves the effective ground physics for {@code definition} and {@code tuning}.
     *
     * @return {@code null} when the definition is null or has no ground physics block
     */
    public static GroundPhysicsConfig resolveGround(VehicleDefinition definition,
                                                    VehicleTuning tuning) {
        if (definition == null) {
            return null;
        }
        return resolveGround(definition.groundPhysics(), tuning);
    }

    /**
     * Resolves the effective ground physics for a base config and tuning.
     *
     * @return {@code null} when {@code base} is null; the same reference when the tuning is null or
     *         stock
     */
    public static GroundPhysicsConfig resolveGround(GroundPhysicsConfig base,
                                                    VehicleTuning tuning) {
        if (base == null) {
            return null;
        }
        if (tuning == null || tuning.isStock()) {
            return base;
        }
        VehicleTuning clamped = tuning.clampTo(base.tuningBounds(), base.drivetrain());
        GroundPhysicsConfig resolved = GroundTuningMath.apply(base, clamped.gearRatio(),
                clamped.driftBalance(), clamped.brakeBias(), clamped.suspension(),
                clamped.steeringRatio());
        DriveLayout drivetrain = base.drivetrain();
        if (drivetrain == null) {
            return resolved;
        }
        if (clamped.diffSplit() == 0f && clamped.diffAccel() == 0f
                && clamped.diffCoast() == 0f) {
            return resolved;
        }
        DriveLayout tunedDrivetrain = drivetrain.tune(clamped.diffSplit(), clamped.diffAccel(),
                clamped.diffCoast());
        if (tunedDrivetrain.equals(drivetrain)) {
            return resolved;
        }
        return withDrivetrain(resolved, tunedDrivetrain);
    }

    /** Copies {@code config} and swaps only the drivetrain, keeping the authored tuning bounds. */
    private static GroundPhysicsConfig withDrivetrain(GroundPhysicsConfig config,
                                                      DriveLayout drivetrain) {
        return new GroundPhysicsConfig(
                config.profile(), config.stepHeight(), config.maxForwardSpeed(),
                config.maxReverseSpeed(), config.acceleration(), config.braking(),
                config.engineBraking(), config.handbrakeDecel(), config.turnRateMax(),
                config.turnRateHighSpeedFactor(), config.steeringSmoothing(), config.grip(),
                config.driftGrip(), config.driftYawGain(), config.surfaceFrictionSensitivity(),
                config.suspensionTravel(), config.suspensionStiffness(), config.suspensionDamping(),
                config.bodyPitchFactor(), config.bodyRollFactor(), config.massKg(),
                config.rollingResistance(), config.dragCoefficient(), config.steeringDeadzone(),
                config.climbSpeed(), config.wheelRadius(), config.wheelbase(), config.trackWidth(),
                config.maxPitchDeg(), config.maxRollDeg(), config.wheelPositions(),
                config.bodyLength(), config.launchControlEnabled(), config.launchChargeSeconds(),
                config.launchSpeedRatio(), config.tireType(), config.tuningBounds(), drivetrain);
    }
}
