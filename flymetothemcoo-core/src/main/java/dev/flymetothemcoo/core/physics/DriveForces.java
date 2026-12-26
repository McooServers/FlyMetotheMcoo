package dev.flymetothemcoo.core.physics;

/**
 * Pure-Java four-wheel traction distribution and differential force resolver.
 *
 * <p>This is the opt-in advanced-driving foundation extracted for Phase 7B. It maps a driver's
 * longitudinal demand onto four contact patches, models open and clutch-type limited-slip
 * differentials per axle, and reports per-wheel forces plus the yaw moment around the centre of
 * mass. It is deliberately self-contained: it does not reference {@code WheelDynamics} telemetry,
 * GUI state or a running {@link GroundPhysicsSolver}; callers only need a {@link DriveLayout}, the
 * immutable {@link GroundPhysicsConfig} and an existing {@link GroundTerrainSample}.</p>
 *
 * <p>Units match the rest of the ground core: forces are per unit vehicle mass (m/s²), distances
 * are blocks and yaw rates are radians per second. All arrays are owned by the resolver and reused
 * by every {@link #resolve} call, so the hot path is allocation-free. Inputs are sanitized
 * ({@code NaN}/infinity become neutral values); a computation that still ends up non-finite clears
 * every output and marks {@link #valid()} false instead of leaking bad values into the solver.</p>
 */
public final class DriveForces {

    /** Four wheels in the pack's FL, FR, RL, RR order. */
    public static final int WHEEL_COUNT = 4;

    /** Two axles: index 0 = front, index 1 = rear. */
    public static final int AXLE_COUNT = 2;

    private static final double GRAVITY = 9.81;

    private final float[] capacity = new float[WHEEL_COUNT];
    private final float[] request = new float[WHEEL_COUNT];
    private final float[] delivered = new float[WHEEL_COUNT];
    private final float[] lateral = new float[AXLE_COUNT];
    private float lock;
    private float acceleration;
    private float yawMoment;
    private boolean valid;

    /**
     * Resolves one tick of traction forces.
     *
     * @param setup       drivetrain layout and LSD settings
     * @param config      validated vehicle ground configuration
     * @param terrain     existing per-tick terrain sample (front/rear grip and wheel heights)
     * @param feetY       authoritative vehicle feet height
     * @param speed       signed forward speed (m/s)
     * @param yawRateRadians signed yaw rate (rad/s)
     * @param demand      driver longitudinal acceleration demand (m/s², signed)
     * @param brake       foot-brake deceleration budget (m/s², non-negative)
     * @param handbrake   whether the handbrake locks the rear axle lateral capacity
     * @param downforce   optional aerodynamic downforce coefficient; pass {@code 0} when unused
     */
    public void resolve(DriveLayout setup, GroundPhysicsConfig config, GroundTerrainSample terrain,
                        float feetY, float speed, float yawRateRadians, float demand, float brake,
                        boolean handbrake, float downforce) {
        resolve(setup, config, terrain, feetY, speed, yawRateRadians, demand, brake, handbrake,
                downforce, 0f, 0f);
    }

    /**
     * Advanced variant carrying independent front/rear downforce and a clutch preload.
     *
     * <p>The preload is a low-load baseline lock that exists even when the driver is neither on
     * power nor coasting. Front/rear downforce shifts the axle load split but never increases the
     * total normal load coefficient beyond the configured friction envelope.</p>
     */
    public void resolve(DriveLayout setup, GroundPhysicsConfig config, GroundTerrainSample terrain,
                        float feetY, float speed, float yawRateRadians, float demand, float brake,
                        boolean handbrake, float downforceFront, float downforceRear,
                         float preload) {
        resolve(setup, config, terrain, feetY, speed, finiteOrZero(speed) * finiteOrZero(yawRateRadians),
                demand, brake, handbrake, downforceFront, downforceRear, preload, false);
    }

    void resolve(DriveLayout setup, GroundPhysicsConfig config, GroundTerrainSample terrain,
                 float feetY, float speed, float lateralAccel, float demand, float brake,
                 boolean handbrake, float downforceFront, float downforceRear, float preload, boolean spinning) {
        resolve(setup, config, terrain, feetY, speed, lateralAccel, demand, brake, handbrake,
                downforceFront, downforceRear, preload, spinning, 1f);
    }

    /**
     * Solver-internal variant with the Stage 3 calibrated friction envelope multiplier. Public
     * overloads keep the exact historical envelope ({@code 1.0}) so direct callers are unchanged.
     */
    void resolve(DriveLayout setup, GroundPhysicsConfig config, GroundTerrainSample terrain,
                 float feetY, float speed, float lateralAccel, float demand, float brake,
                 boolean handbrake, float downforceFront, float downforceRear, float preload,
                 boolean spinning, float frictionEnvelope) {
        resolve(setup, config, terrain, feetY, speed, lateralAccel, demand, brake, handbrake,
                downforceFront, downforceRear, preload, spinning, frictionEnvelope, false);
    }

    /**
     * Full solver-internal variant: adds an airborne contact override so legacy airborne
     * throttle response keeps working while still resolving through the one force model.
     */
    void resolve(DriveLayout setup, GroundPhysicsConfig config, GroundTerrainSample terrain,
                 float feetY, float speed, float lateralAccel, float demand, float brake,
                 boolean handbrake, float downforceFront, float downforceRear, float preload,
                 boolean spinning, float frictionEnvelope, boolean forceAllContact) {
        if (setup == null || config == null || terrain == null) {
            throw new IllegalArgumentException("GROUND_INVALID: drivetrain inputs must not be null");
        }
        float safeFeetY = finiteOrZero(feetY);
        float safeSpeed = finiteOrZero(speed);
        // During a spin the body can turn while travelling almost straight.
        // Use the previous patch acceleration instead of speed times yaw rate.
        float lateralAcceleration = finiteOrZero(lateralAccel);
        float safeDemand = finiteOrZero(demand);
        float safeBrake = Math.max(0f, finiteOrZero(brake));
        float safeDownforceFront = Math.max(0f, finiteOrZero(downforceFront));
        float safeDownforceRear = Math.max(0f, finiteOrZero(downforceRear));
        float safePreload = (float) clamp(finiteOrZero(preload), 0f, 1f);
        float safeEnvelope = Float.isFinite(frictionEnvelope) && frictionEnvelope > 0f
                ? frictionEnvelope : 1f;
        float speedFactor = (float) Math.min(2.5, safeSpeed * safeSpeed / 900.0);

        float baseLock = Math.abs(safeDemand) > 0.01f ? setup.lsdAccel() : setup.lsdCoast();
        lock = Math.max(baseLock, safePreload);

        double loadFront = clamp(0.5
                - 0.18 * (safeDemand - Math.signum(safeSpeed) * safeBrake) / GRAVITY
                + 0.10 * (safeDownforceFront - safeDownforceRear) * speedFactor, 0.3, 0.7);
        double loadOutside = clamp(
                0.5 + 0.25 * lateralAcceleration / GRAVITY, 0.08, 0.92);
        double mu = ((spinning ? config.driftGrip() : config.grip() * 1.18)
                + (safeDownforceFront + safeDownforceRear) * speedFactor) * safeEnvelope;

        double weightSum = 0.0;
        for (int wheel = 0; wheel < WHEEL_COUNT; wheel++) {
            double height = wheelHeight(terrain, wheel);
            boolean contact = forceAllContact || !terrain.hasFourWheelHeights()
                    || height >= safeFeetY - config.suspensionTravel() - 0.1
                    && height <= safeFeetY + config.stepHeight() + 0.05;
            double axleLoad = wheel < 2 ? loadFront : 1.0 - loadFront;
            double sideLoad = wheel % 2 == 0 ? 1.0 - loadOutside : loadOutside;
            capacity[wheel] = (float) (contact ? axleLoad * sideLoad : 0.0);
            weightSum += capacity[wheel];
        }
        for (int wheel = 0; wheel < WHEEL_COUNT; wheel++) {
            float surfaceGrip = spinning ? terrain.wheelGrip(wheel) : wheel < 2 ? terrain.frontGrip() : terrain.rearGrip();
            double gripFactor = clamp(1.0
                    - (1.0 - surfaceGrip) * config.surfaceFrictionSensitivity(), 0.12, 1.1);
            capacity[wheel] = (float) (capacity[wheel] * GRAVITY * mu * gripFactor
                    / Math.max(0.01, weightSum));
        }

        double accelerationSum = 0.0;
        double yawMomentSum = 0.0;
        for (int axle = 0; axle < AXLE_COUNT; axle++) {
            int first = axle * 2;
            double driveShare = axle == 0 ? setup.frontTorqueRatio() : 1.0 - setup.frontTorqueRatio();
            double half = Math.abs(safeDemand) * driveShare * 0.5;
            double weak = Math.min(capacity[first], capacity[first + 1]);
            // An open differential supplies equal torque to both wheels. A clutch transfers
            // unused torque from the slipping side to the gripping side, but never more than the
            // driver's request.
            double transfer = lock * Math.max(0.0, half - weak)
                    * Math.signum(capacity[first] - capacity[first + 1]);
            float axleLateral = 0f;
            for (int wheel = first; wheel <= first + 1; wheel++) {
                double torque = half + (wheel == first ? transfer : -transfer);
                request[wheel] = (float) Math.copySign(torque, safeDemand);
                double available = capacity[wheel];
                double open = Math.min(half, weak);
                double force = Math.min(available,
                        Math.min(torque, open + lock * (half - open) * 2.0));
                delivered[wheel] = (float) Math.copySign(force, safeDemand);
                accelerationSum += delivered[wheel];
                yawMomentSum += delivered[wheel] * config.wheelPositions().get(wheel).x();
                double longitudinal = delivered[wheel]
                        - Math.signum(safeSpeed) * safeBrake * (axle == 0 ? 0.3 : 0.2);
                axleLateral += (float) Math.sqrt(Math.max(0.0,
                        available * available - longitudinal * longitudinal));
            }
            if (handbrake && axle == 1) {
                axleLateral = 0f;
            }
            double axleLoad = axle == 0 ? loadFront : 1.0 - loadFront;
            lateral[axle] = (float) (axleLateral / Math.max(0.1, axleLoad));
        }

        acceleration = (float) accelerationSum;
        yawMoment = (float) yawMomentSum;
        valid = allFinite();
        if (!valid) {
            clear();
        }
    }

    /** Per-wheel available longitudinal capacity (m/s², per unit mass). */
    public float capacity(int wheel) {
        return wheel >= 0 && wheel < WHEEL_COUNT ? capacity[wheel] : 0f;
    }

    /** Per-wheel torque request before the friction limit (m/s², signed). */
    public float request(int wheel) {
        return wheel >= 0 && wheel < WHEEL_COUNT ? request[wheel] : 0f;
    }

    /** Per-wheel delivered longitudinal force after the friction limit (m/s², signed). */
    public float delivered(int wheel) {
        return wheel >= 0 && wheel < WHEEL_COUNT ? delivered[wheel] : 0f;
    }

    /** Per-axle remaining lateral capacity, normalized by that axle's load share. */
    public float lateral(int axle) {
        return axle >= 0 && axle < AXLE_COUNT ? lateral[axle] : 0f;
    }

    /** Active differential lock ratio for this tick. */
    public float lock() {
        return lock;
    }

    /** Total delivered longitudinal acceleration (m/s², signed). */
    public float acceleration() {
        return acceleration;
    }

    /** Delivered yaw moment around the centre of mass (m/s² × block, signed). */
    public float yawMoment() {
        return yawMoment;
    }

    /** Whether the last {@link #resolve} produced only finite outputs. */
    public boolean valid() {
        return valid;
    }

    private static double wheelHeight(GroundTerrainSample terrain, int wheel) {
        return switch (wheel) {
            case 0 -> terrain.flHeight();
            case 1 -> terrain.frHeight();
            case 2 -> terrain.rlHeight();
            default -> terrain.rrHeight();
        };
    }

    private boolean allFinite() {
        if (!Float.isFinite(lock) || !Float.isFinite(acceleration) || !Float.isFinite(yawMoment)) {
            return false;
        }
        for (int wheel = 0; wheel < WHEEL_COUNT; wheel++) {
            if (!Float.isFinite(capacity[wheel]) || !Float.isFinite(request[wheel])
                    || !Float.isFinite(delivered[wheel])) {
                return false;
            }
        }
        for (int axle = 0; axle < AXLE_COUNT; axle++) {
            if (!Float.isFinite(lateral[axle])) {
                return false;
            }
        }
        return true;
    }

    private void clear() {
        lock = 0f;
        acceleration = 0f;
        yawMoment = 0f;
        for (int wheel = 0; wheel < WHEEL_COUNT; wheel++) {
            capacity[wheel] = 0f;
            request[wheel] = 0f;
            delivered[wheel] = 0f;
        }
        for (int axle = 0; axle < AXLE_COUNT; axle++) {
            lateral[axle] = 0f;
        }
    }

    private static float finiteOrZero(float value) {
        return Float.isFinite(value) ? value : 0f;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
