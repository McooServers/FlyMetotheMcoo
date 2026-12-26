package dev.flymetothemcoo.core.physics;

import java.util.List;

/**
 * Immutable, pre-resolved hot-path view of a {@link GroundPhysicsConfig}.
 *
 * <p>The solver only needs the authored config, its non-null effective advanced tuning, the
 * resolved drivetrain layout (with a neutral default for legacy packs), the Stage 3 calibrated
 * drive/friction envelope and the four axle-midpoint geometry anchors while stepping. Resolving
 * those once per config (constructor and {@link GroundPhysicsSolver#reconfigure}) keeps the 20 Hz
 * tick free of list lookups and null checks, and ensures a hot reload of {@code wheelPositions}
 * refreshes the cached anchors immediately.</p>
 *
 * <p>Stage 3 removes the {@code drivetrain == null} physics fork: a pack that never authored
 * {@code ground.drivetrain} resolves to the neutral default AWD ({@code frontTorqueRatio = 0.5},
 * open differential) for every internal force calculation, while
 * {@link GroundPhysicsConfig#drivetrain()} stays {@code null} and
 * {@link #hasAuthoredDrivetrain()} keeps the public API 1.11 wheel-feedback gate unchanged.</p>
 */
final class GroundResolvedConfig {
    /** Neutral internal layout used by legacy packs without an authored drivetrain. */
    private static final DriveLayout DEFAULT_DRIVETRAIN = DriveLayout.awd(0.5f, 0f, 0f);

    /**
     * Calibrated single-track drive envelope gain. The pre-Stage-3 drivetrain overlay added a
     * second 0.50-scaled force layer on top of the scalar model. A clutch-type limited-slip
     * differential is the authored traction envelope that carried that extra torque in the real
     * packs, so the unified path scales its delivered force back to the proven Stage 2 feel; an
     * open/default layout keeps the exact historical 1.0 gain. Derived only from the numeric
     * LSD fields (no vehicle id or profile branch).
     */
    private static final float DRIVE_FORCE_GAIN = 0.60f;

    /** Safety margin applied to the computed tyre friction envelope. */
    private static final float FRICTION_ENVELOPE_MARGIN = 1.12f;

    private final GroundPhysicsConfig raw;
    private final GroundEffectiveTuning effective;
    private final boolean hasAuthoredDrivetrain;
    private final DriveLayout effectiveDrivetrain;
    private final float driveForceScale;
    private final float drivePowerFloor;
    private final float frictionEnvelope;
    private final double frontX;
    private final double frontZ;
    private final double rearX;
    private final double rearZ;

    private GroundResolvedConfig(GroundPhysicsConfig raw) {
        this.raw = raw;
        GroundEffectiveTuning derived = raw.derived();
        this.effective = derived == null ? GroundEffectiveTuning.STOCK : derived;
        this.hasAuthoredDrivetrain = raw.drivetrain() != null;
        this.effectiveDrivetrain = hasAuthoredDrivetrain ? raw.drivetrain() : DEFAULT_DRIVETRAIN;
        this.driveForceScale = computeDriveForceScale(effectiveDrivetrain);
        this.drivePowerFloor = computeDrivePowerFloor(this.driveForceScale);
        this.frictionEnvelope = computeFrictionEnvelope(raw, effectiveDrivetrain);
        List<GroundPhysicsConfig.WheelPosition> positions = raw.wheelPositions();
        this.frontX = (positions.get(0).x() + positions.get(1).x()) * .5;
        this.frontZ = (positions.get(0).z() + positions.get(1).z()) * .5;
        this.rearX = (positions.get(2).x() + positions.get(3).x()) * .5;
        this.rearZ = (positions.get(2).z() + positions.get(3).z()) * .5;
    }

    /**
     * Resolves {@code config} once; {@code null} is rejected with the historical message.
     */
    static GroundResolvedConfig resolve(GroundPhysicsConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("GROUND_INVALID: config must not be null");
        }
        return new GroundResolvedConfig(config);
    }

    /**
     * Clutch-pack traction calibration derived from the effective layout's numeric LSD fields:
     * open layouts stay at 1.0, while a pack with a locking differential receives the calibrated
     * envelope gain (saturating once the combined lock reaches a third).
     */
    private static float computeDriveForceScale(DriveLayout layout) {
        double lock = layout.lsdAccel() + layout.lsdCoast();
        double strength = Math.max(0.0, Math.min(1.0, lock * 3.0));
        return (float) (1.0 + DRIVE_FORCE_GAIN * strength);
    }

    /**
     * Low-power torque floor paired with the drive-force gain: the calibrated pack must not lose
     * its Stage 2 launch response while engine power is still smoothing in, so the floor rises
     * with the same clutch-pack strength (0.15 neutral / 0.75 at full calibration).
     */
    private static float computeDrivePowerFloor(float driveForceScale) {
        return (float) Math.max(0.15, Math.min(0.85, 0.15 + (driveForceScale - 1.0)));
    }

    /**
     * Friction envelope multiplier that guarantees the configured drive acceleration can be
     * delivered on a full-grip road for the resolved axle torque share and dynamic load transfer.
     * Derived only from numeric config fields and the effective layout.
     */
    private static float computeFrictionEnvelope(GroundPhysicsConfig raw, DriveLayout layout) {
        double demand = raw.acceleration();
        double mu = raw.grip() * 1.18;
        double loadFront = Math.max(0.30, Math.min(0.70,
                0.5 - 0.18 * demand / 9.81));
        double frontShare = layout.frontTorqueRatio();
        double frontNeed = frontShare <= 0.0 ? 0.0
                : frontShare * demand / Math.max(1.0E-4, loadFront * 9.81 * mu);
        double rearNeed = frontShare >= 1.0 ? 0.0
                : (1.0 - frontShare) * demand / Math.max(1.0E-4, (1.0 - loadFront) * 9.81 * mu);
        double needed = Math.max(1.0, Math.max(frontNeed, rearNeed) * FRICTION_ENVELOPE_MARGIN);
        if (!Double.isFinite(needed)) {
            return 1.0f;
        }
        return (float) Math.max(1.0, Math.min(3.0, needed));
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

    /**
     * Non-null physical layout for every force/contact path: the authored layout when present,
     * otherwise the neutral default AWD with an open differential.
     */
    DriveLayout effectiveDrivetrain() {
        return effectiveDrivetrain;
    }

    /** Stage 3 calibrated force-to-acceleration gain for the unified single-track path. */
    float driveForceScale() {
        return driveForceScale;
    }

    /** Calibrated tyre friction envelope multiplier fed to {@link DriveForces}. */
    float frictionEnvelope() {
        return frictionEnvelope;
    }

    /** Calibrated low-power drive floor paired with {@link #driveForceScale()}. */
    float drivePowerFloor() {
        return drivePowerFloor;
    }

    /** Compatibility alias for the non-null effective drivetrain. */
    DriveLayout drivetrain() {
        return effectiveDrivetrain;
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
