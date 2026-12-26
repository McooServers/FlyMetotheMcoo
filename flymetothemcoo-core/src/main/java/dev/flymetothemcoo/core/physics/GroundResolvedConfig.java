package dev.flymetothemcoo.core.physics;

import java.util.List;

/**
 * Immutable, pre-resolved hot-path view of a {@link GroundPhysicsConfig}.
 *
 * <p>The solver only needs the authored config, its non-null effective advanced tuning, the
 * drivetrain capability flag and the four axle-midpoint geometry anchors while stepping. Resolving
 * those once per config (constructor and {@link GroundPhysicsSolver#reconfigure}) keeps the 20 Hz
 * tick free of list lookups and null checks, and ensures a hot reload of {@code wheelPositions}
 * refreshes the cached anchors immediately.</p>
 *
 * <p>Stage 1-2 keeps {@link #drivetrain()} as a direct passthrough of
 * {@code raw().drivetrain()}: packs without an authored drivetrain still see the exact historical
 * {@code null} path; the default-AWD convergence is intentionally left to a later stage.</p>
 */
final class GroundResolvedConfig {
    private final GroundPhysicsConfig raw;
    private final GroundEffectiveTuning effective;
    private final boolean hasAuthoredDrivetrain;
    private final double frontX;
    private final double frontZ;
    private final double rearX;
    private final double rearZ;

    private GroundResolvedConfig(GroundPhysicsConfig raw) {
        this.raw = raw;
        GroundEffectiveTuning derived = raw.derived();
        this.effective = derived == null ? GroundEffectiveTuning.STOCK : derived;
        this.hasAuthoredDrivetrain = raw.drivetrain() != null;
        List<GroundPhysicsConfig.WheelPosition> positions = raw.wheelPositions();
        this.frontX = (positions.get(0).x() + positions.get(1).x()) * .5;
        this.frontZ = (positions.get(0).z() + positions.get(1).z()) * .5;
        this.rearX = (positions.get(2).x() + positions.get(3).x()) * .5;
        this.rearZ = (positions.get(2).z() + positions.get(3).z()) * .5;
    }

    /** Resolves {@code config} once; {@code null} is rejected with the historical message. */
    static GroundResolvedConfig resolve(GroundPhysicsConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("GROUND_INVALID: config must not be null");
        }
        return new GroundResolvedConfig(config);
    }

    GroundPhysicsConfig raw() {
        return raw;
    }

    /** Non-null advanced coefficients; {@link GroundEffectiveTuning#STOCK} when derived is null. */
    GroundEffectiveTuning effective() {
        return effective;
    }

    /** {@return true when the authored config declares a drivetrain layout} */
    boolean hasAuthoredDrivetrain() {
        return hasAuthoredDrivetrain;
    }

    /** Stage 1-2 compatibility passthrough: null stays null for legacy packs. */
    DriveLayout drivetrain() {
        return raw.drivetrain();
    }

    double frontX() {
        return frontX;
    }

    double frontZ() {
        return frontZ;
    }

    double rearX() {
        return rearX;
    }

    double rearZ() {
        return rearZ;
    }
}
