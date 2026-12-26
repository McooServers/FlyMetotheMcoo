package dev.flymetothemcoo.core.physics;

import dev.flymetothemcoo.core.VehicleDefinition;

/**
 * Pure, stateless projection from a per-instance {@link VehicleTuning} onto the pack's base
 * physics (Phase 7B / 7C / FR-16).
 *
 * <p>The produced effective config is cached by the server runtime once per instance, so the
 * physics tick never recomputes tuning math. A stock tuning returns the exact {@code base}
 * instance / property map with zero allocation, which is what guarantees the historical handling
 * is bit-for-bit unchanged for every existing vehicle.</p>
 *
 * <p>Only the tunable numeric fields of {@link GroundPhysicsConfig} or the airborne IA stat map
 * can ever change. The strict no-touch blacklist ({@code stepHeight}, {@code wheelPositions},
 * hitbox values, {@code maxHealth}, fuel capacity, dimensions, ...) is enforced structurally: the
 * ground projection copies {@link GroundTuningMath}'s output and only replaces the optional
 * {@link DriveLayout}; the air projection can only emit {@link EffectiveAirPhysics}.</p>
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
        // Derive non-stock tuning from a clean base semantic: any cached derived coefficients on
        // an already-resolved config are stripped so they can never leak into the new result when
        // the requested advanced axes are stock (or stale when they change). The stock exact
        // reference fast path above stays untouched.
        GroundPhysicsConfig cleanBase = base.derived() == null ? base : withoutDerived(base);
        VehicleTuning clamped = tuning.clampTo(cleanBase.tuningBounds(),
                cleanBase.advancedTuning(), cleanBase.drivetrain());
        GroundPhysicsConfig resolved = GroundTuningMath.apply(cleanBase, clamped.gearRatio(),
                clamped.driftBalance(), clamped.brakeBias(), clamped.suspension(),
                clamped.steeringRatio());
        DriveLayout drivetrain = cleanBase.drivetrain();
        if (drivetrain != null && (clamped.diffSplit() != 0f || clamped.diffAccel() != 0f
                || clamped.diffCoast() != 0f)) {
            DriveLayout tunedDrivetrain = drivetrain.tune(clamped.diffSplit(),
                    clamped.diffAccel(), clamped.diffCoast());
            if (!tunedDrivetrain.equals(drivetrain)) {
                resolved = withDrivetrain(resolved, tunedDrivetrain);
            }
        }
        if (!clamped.advanced().isStock()) {
            resolved = GroundAdvancedTuningMath.apply(resolved, clamped.advanced());
        }
        return resolved;
    }

    /**
     * Resolves the effective air physics for {@code definition} and {@code tuning} (Phase 7C).
     *
     * @return {@code null} when {@code definition} is null; a stock snapshot sharing the
     *         definition's exact property map when the tuning is null/stock
     */
    public static EffectiveAirPhysics resolveAir(VehicleDefinition definition,
                                                 VehicleTuning tuning) {
        if (definition == null || definition.isGround()) {
            return null;
        }
        // Fixed-wing airplanes reuse advanced slots 0..11 for their twelve aero axes; every other
        // air profile keeps stripping them so a ground preset cannot force the air projection out
        // of its zero-allocation stock fast path.
        boolean airplane = VehicleDefinition.FLIGHT_PROFILE_AIRPLANE.equals(
                AirPhysicsSolver.normalizeFlightProfile(definition.flightProfile()));
        return AirTuningMath.apply(definition,
                tuning == null || airplane ? tuning : tuning.withoutAdvanced());
    }

    /** Copies {@code config} with cached derived coefficients cleared (all other fields intact). */
    private static GroundPhysicsConfig withoutDerived(GroundPhysicsConfig config) {
        return new GroundPhysicsConfig(
                config.profile(), config.stepHeight(), config.maxForwardSpeed(),
                config.maxReverseSpeed(), config.acceleration(), config.braking(),
                config.engineBraking(), config.handbrakeDecel(), config.turnRateMax(),
                config.turnRateHighSpeedFactor(), config.steeringSmoothing(), config.grip(),
                config.driftGrip(), config.driftYawGain(), config.surfaceFrictionSensitivity(),
                config.suspensionTravel(), config.suspensionStiffness(), config.suspensionDamping(),
                config.bodyPitchFactor(), config.bodyRollFactor(), config.massKg(),
                config.rollingResistance(), config.dragCoefficient(), config.steeringDeadzone(),
                config.climbSpeed(), config.wheelRadius(), config.wheelbase(),
                config.trackWidth(), config.maxPitchDeg(), config.maxRollDeg(),
                config.wheelPositions(), config.bodyLength(), config.launchControlEnabled(),
                config.launchChargeSeconds(), config.launchSpeedRatio(), config.tireType(),
                config.tuningBounds(), config.drivetrain(), null, config.advancedTuning());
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
                config.launchSpeedRatio(), config.tireType(), config.tuningBounds(), drivetrain,
                config.derived(), config.advancedTuning());
    }
}
