package dev.flymetothemcoo.core.physics;

/**
 * Opt-in drivetrain layout and limited-slip differential configuration.
 *
 * <p>This is the Phase 7B advanced-driving foundation: a pack may declare an optional
 * {@code ground.drivetrain} block to describe a front-wheel drive, rear-wheel drive or
 * all-wheel drive chassis and its clutch-type limited-slip differential. Existing packs that do
 * not declare the block keep {@code null} and the historical solver behaviour unchanged.</p>
 *
 * <p>{@link Type#FWD} and {@link Type#RWD} use fixed torque shares of {@code 1.0} and {@code 0.0};
 * only {@link Type#AWD} accepts an adjustable {@code frontTorqueRatio} inside
 * {@code [0.05, 0.95]} (the interval keeps both axles physically driven). Both LSD coefficients are
 * in {@code [0, 1]}: {@code lsdAccel} controls torque transfer under power and {@code lsdCoast}
 * controls transfer while coasting.</p>
 *
 * @param type             drivetrain layout
 * @param frontTorqueRatio share of drive torque sent to the front axle
 * @param lsdAccel         0 = open differential, 1 = fully locked under power
 * @param lsdCoast         0 = open differential, 1 = fully locked while coasting
 */
public record DriveLayout(Type type, float frontTorqueRatio, float lsdAccel, float lsdCoast) {

    /** Supported drivetrain layouts. */
    public enum Type {
        /** Front-wheel drive: the front axle receives all drive torque. */
        FWD,
        /** Rear-wheel drive: the rear axle receives all drive torque. */
        RWD,
        /** All-wheel drive: both axles receive torque according to {@code frontTorqueRatio}. */
        AWD
    }

    /** Smallest adjustable AWD front torque share; keeps the rear axle driven. */
    public static final float MIN_AWD_FRONT_TORQUE_RATIO = 0.05f;

    /** Largest adjustable AWD front torque share; keeps the front axle driven. */
    public static final float MAX_AWD_FRONT_TORQUE_RATIO = 0.95f;

    /** Front share step applied per unit of tuning split offset. */
    public static final float TUNE_FRONT_SHARE_STEP = 0.20f;

    /** LSD lock step applied per unit of tuning accel/coast offset. */
    public static final float TUNE_LSD_STEP = 0.35f;

    public DriveLayout {
        if (type == null) {
            throw new IllegalArgumentException("GROUND_INVALID: drivetrain.layout must not be null");
        }
        requireLsd("lsd_accel", lsdAccel);
        requireLsd("lsd_coast", lsdCoast);
        switch (type) {
            case FWD -> {
                if (frontTorqueRatio != 1f) {
                    throw new IllegalArgumentException(
                            "GROUND_INVALID: FWD requires front_torque_ratio = 1");
                }
            }
            case RWD -> {
                if (frontTorqueRatio != 0f) {
                    throw new IllegalArgumentException(
                            "GROUND_INVALID: RWD requires front_torque_ratio = 0");
                }
            }
            case AWD -> {
                if (!Float.isFinite(frontTorqueRatio)
                        || frontTorqueRatio < MIN_AWD_FRONT_TORQUE_RATIO
                        || frontTorqueRatio > MAX_AWD_FRONT_TORQUE_RATIO) {
                    throw new IllegalArgumentException(
                            "GROUND_INVALID: AWD front_torque_ratio must be within ["
                                    + MIN_AWD_FRONT_TORQUE_RATIO + ", "
                                    + MAX_AWD_FRONT_TORQUE_RATIO + "], got " + frontTorqueRatio);
                }
            }
        }
    }

    /** Stock front-wheel drive with an open differential. */
    public static DriveLayout fwd() {
        return new DriveLayout(Type.FWD, 1f, 0f, 0f);
    }

    /** Stock rear-wheel drive with an open differential. */
    public static DriveLayout rwd() {
        return new DriveLayout(Type.RWD, 0f, 0f, 0f);
    }

    /** Stock AWD with the given front torque share and an open differential. */
    public static DriveLayout awd(float frontTorqueRatio) {
        return new DriveLayout(Type.AWD, frontTorqueRatio, 0f, 0f);
    }

    /** AWD with the given front torque share and LSD settings. */
    public static DriveLayout awd(float frontTorqueRatio, float lsdAccel, float lsdCoast) {
        return new DriveLayout(Type.AWD, frontTorqueRatio, lsdAccel, lsdCoast);
    }

    /**
     * Defensive validity check. The canonical constructor already rejects illegal values, but the
     * explicit {@link Float#isFinite} checks make this safe for future deserialization paths that
     * may bypass the record constructor.
     */
    public boolean valid() {
        if (type == null || !Float.isFinite(frontTorqueRatio) || !Float.isFinite(lsdAccel)
                || !Float.isFinite(lsdCoast)) {
            return false;
        }
        if (lsdAccel < 0f || lsdAccel > 1f || lsdCoast < 0f || lsdCoast > 1f) {
            return false;
        }
        return switch (type) {
            case FWD -> frontTorqueRatio == 1f;
            case RWD -> frontTorqueRatio == 0f;
            case AWD -> frontTorqueRatio >= MIN_AWD_FRONT_TORQUE_RATIO
                    && frontTorqueRatio <= MAX_AWD_FRONT_TORQUE_RATIO;
        };
    }

    /** {@return true when the front axle receives any drive torque} */
    public boolean frontDriven() {
        return type != Type.RWD;
    }

    /** {@return true when the rear axle receives any drive torque} */
    public boolean rearDriven() {
        return type != Type.FWD;
    }

    /**
     * Applies bounded tuning offsets.
     *
     * <p>Only {@link Type#AWD} shifts {@code frontTorqueRatio}; FWD/RWD keep their fixed 0/1 split
     * because moving torque to a non-driven axle would silently change the drivetrain type. LSD
     * offsets are clamped to {@code [0, 1]} for every layout. Non-finite offsets are treated as
     * neutral, and an all-zero call returns {@code this} with zero allocation.</p>
     *
     * @param splitOffset  AWD front torque share offset in {@code [-1, 1]}
     * @param accelOffset  power-on LSD lock offset in {@code [-1, 1]}
     * @param coastOffset  coast LSD lock offset in {@code [-1, 1]}
     */
    public DriveLayout tune(float splitOffset, float accelOffset, float coastOffset) {
        float split = finiteOrZero(splitOffset);
        float accel = finiteOrZero(accelOffset);
        float coast = finiteOrZero(coastOffset);
        if (split == 0f && accel == 0f && coast == 0f) {
            return this;
        }
        float front = type == Type.AWD
                ? clamp(frontTorqueRatio + TUNE_FRONT_SHARE_STEP * split,
                        MIN_AWD_FRONT_TORQUE_RATIO, MAX_AWD_FRONT_TORQUE_RATIO)
                : frontTorqueRatio;
        return new DriveLayout(type, front,
                clamp(lsdAccel + TUNE_LSD_STEP * accel, 0f, 1f),
                clamp(lsdCoast + TUNE_LSD_STEP * coast, 0f, 1f));
    }

    private static float finiteOrZero(float value) {
        return Float.isFinite(value) ? value : 0f;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static void requireLsd(String name, float value) {
        if (!Float.isFinite(value) || value < 0f || value > 1f) {
            throw new IllegalArgumentException("GROUND_INVALID: drivetrain." + name
                    + " must be finite and within [0, 1], got " + value);
        }
    }
}
