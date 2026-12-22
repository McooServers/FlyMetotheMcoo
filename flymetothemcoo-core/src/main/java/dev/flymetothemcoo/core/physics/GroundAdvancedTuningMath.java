package dev.flymetothemcoo.core.physics;

/**
 * Pure server-side projection of the advanced ground-tuning axes onto an immutable
 * {@link GroundPhysicsConfig} plus its cached {@link GroundEffectiveTuning}.
 *
 * <p>Like {@link GroundTuningMath}, every request is clamped to the global {@code [-1, 1]}
 * spectrum and to the pack's {@link GroundAdvancedTuningSpec} before any arithmetic. All resulting
 * coefficients are folded into the copy once; the physics tick only reads them. Stock axes return
 * the exact base reference, which is what guarantees old packs keep their historical handling.</p>
 *
 * <p>The blacklist is structural: this class can only copy fields of an existing
 * {@link GroundPhysicsConfig}. It never touches {@code stepHeight}, {@code wheelPositions},
 * {@code bodyLength}, hitbox values, health, fuel capacity or any registry content.</p>
 */
public final class GroundAdvancedTuningMath {
    /** Maximum extra mechanical grip from a favourable camber, as a multiplier delta. */
    public static final float CAMBER_GRIP_GAIN = 0.10f;
    /** Maximum drag added by a fully authored front+rear downforce pair. */
    public static final float AERO_DRAG_GAIN = 0.15f;
    /** Maximum top-speed penalty from a fully authored downforce pair. */
    public static final float AERO_TOP_SPEED_PENALTY = 0.05f;
    /** Peak downforce coefficient per axle at full positive tuning. */
    public static final float DOWNFORCE_AXIS_SCALE = 0.25f;
    /** Display/telemetry baseline front brake share. */
    public static final float STOCK_BRAKE_FRONT_BIAS = 0.55f;
    /** Brake-bias axis travel around the stock front share. */
    public static final float BRAKE_BIAS_AXIS_TRAVEL = 0.15f;
    /** Brake-pressure axis travel around the authored braking acceleration. */
    public static final float BRAKE_PRESSURE_AXIS_TRAVEL = 0.35f;

    private GroundAdvancedTuningMath() {
    }

    /**
     * Applies {@code axes} on top of {@code base}.
     *
     * @return {@code base} when the clamped axes are stock; otherwise a copy carrying the folded
     *         coefficients and the pre-computed {@link GroundEffectiveTuning}
     */
    public static GroundPhysicsConfig apply(GroundPhysicsConfig base, GroundTuningAxes axes) {
        if (base == null) {
            throw new IllegalArgumentException("GROUND_INVALID: base config must not be null");
        }
        if (axes == null || axes.isStock()) {
            return base;
        }
        GroundTuningAxes a = axes.clampTo(base.advancedTuning());
        if (a.isStock()) {
            return base;
        }

        // ---- Tires: pressure trades contact patch against steering response and rolling drag.
        float tireGripFront = 1f + 0.04f * (-a.tirePressureFront())
                - 0.02f * a.tirePressureFront() * a.tirePressureFront();
        float tireGripRear = 1f + 0.04f * (-a.tirePressureRear())
                - 0.02f * a.tirePressureRear() * a.tirePressureRear();
        float pressureRoll = 1f + 0.12f
                * (-(a.tirePressureFront() + a.tirePressureRear()) * 0.5f);

        // ---- Alignment: negative camber buys cornering grip but costs straight-line traction.
        float camberGripFront = 1f + CAMBER_GRIP_GAIN * Math.max(0f, -a.camberFront())
                - 0.06f * Math.max(0f, a.camberFront());
        float camberGripRear = 1f + CAMBER_GRIP_GAIN * Math.max(0f, -a.camberRear())
                - 0.06f * Math.max(0f, a.camberRear());
        float camberAverageMagnitude = (Math.abs(a.camberFront()) + Math.abs(a.camberRear())) * 0.5f;
        float camberAccelPenalty = 1f - 0.04f * camberAverageMagnitude;
        float camberBrakePenalty = 1f - 0.05f * camberAverageMagnitude;

        // ---- Anti-roll bars: average stiffness controls body roll; front/rear balance controls
        // understeer (front stiff) versus oversteer (rear stiff).
        float arbAverage = (a.arbFront() + a.arbRear()) * 0.5f;
        float arbBalance = clamp(a.arbRear() - a.arbFront(), -1f, 1f);
        float arbRollScale = 1f - 0.25f * arbAverage;
        float arbTurnScale = 1f + 0.10f * arbBalance;
        float arbDriftScale = 1f - 0.15f * arbBalance;
        float toeTurnScale = 1f - 0.08f * a.toeFront();

        // ---- Aero: downforce only grows with speed squared in the solver; drag and top speed pay
        // for it immediately and unconditionally.
        float downforceFront = DOWNFORCE_AXIS_SCALE * Math.max(0f, a.downforceFront());
        float downforceRear = DOWNFORCE_AXIS_SCALE * Math.max(0f, a.downforceRear());
        float downforceTotal = downforceFront + downforceRear;
        float aeroYawGain = (downforceFront - downforceRear) * 35f;

        // ---- Brakes: pressure scales deceleration, bias moves the front share and adds yaw only
        // when the rear axle is over-braked. Over-pressure reduces lateral capacity under braking.
        float brakeFrontBias = STOCK_BRAKE_FRONT_BIAS + BRAKE_BIAS_AXIS_TRAVEL * a.brakeFrontBias();
        float brakePressureScale = 1f + BRAKE_PRESSURE_AXIS_TRAVEL * a.brakePressure();
        float brakeYawGain = Math.max(0f, STOCK_BRAKE_FRONT_BIAS - brakeFrontBias) * 55f;
        float brakeSlipScale = 1f - 0.20f * Math.max(0f, a.brakePressure());

        float maxForwardSpeed = clamp(
                base.maxForwardSpeed() * (1f - AERO_TOP_SPEED_PENALTY * downforceTotal), 1f, 80f);
        float maxReverseSpeed = base.maxReverseSpeed();
        float acceleration = clamp(base.acceleration() * camberAccelPenalty, 0.5f, 40f);
        float braking = clamp(base.braking() * camberBrakePenalty * brakePressureScale, 0.5f, 60f);
        float turnRateMax = clamp(base.turnRateMax() * arbTurnScale * toeTurnScale, 5f, 360f);
        float turnRateHighSpeedFactor = clamp(
                base.turnRateHighSpeedFactor() + 0.03f * a.toeRear(), 0f, 0.95f);
        float steeringSmoothing = clamp(base.steeringSmoothing()
                * (1f + 0.10f * a.tirePressureFront() - 0.08f * a.toeFront()), 0.01f, 1f);
        float driftGrip = clamp(base.driftGrip() * arbDriftScale, 0.05f, 1f);
        float driftYawGain = clamp(base.driftYawGain() * (1f - 0.05f * a.toeRear()), 0.5f, 3f);
        float bodyRollFactor = clamp(base.bodyRollFactor() * arbRollScale
                * (1f + 0.10f * a.rideHeightOffset()), 0f, 2f);
        float bodyPitchFactor = clamp(base.bodyPitchFactor()
                * (1f + 0.06f * a.rideHeightOffset()), 0f, 2f);
        float rollingResistance = clamp(base.rollingResistance() * pressureRoll, 0f, 0.2f);
        float dragCoefficient = clamp(
                base.dragCoefficient() + AERO_DRAG_GAIN * downforceTotal, 0f, 2f);

        GroundEffectiveTuning effective = new GroundEffectiveTuning(
                tireGripFront * camberGripFront,
                tireGripRear * camberGripRear,
                pressureRoll,
                1f, // steering smoothing is already folded into the config copy above
                downforceFront,
                downforceRear,
                aeroYawGain,
                brakeFrontBias,
                brakeYawGain,
                brakeSlipScale,
                a.lowEndTorqueBias(),
                1f + 0.35f * a.springFront(),
                1f + 0.35f * a.springRear(),
                1f + 0.35f * a.dampingBumpFront(),
                1f + 0.35f * a.dampingBumpRear(),
                1f + 0.35f * a.dampingReboundFront(),
                1f + 0.35f * a.dampingReboundRear(),
                0.08f * a.rideHeightOffset(),
                Math.max(0f, a.lsdPreload()));

        return new GroundPhysicsConfig(
                base.profile(), base.stepHeight(), maxForwardSpeed, maxReverseSpeed, acceleration,
                braking, base.engineBraking(), base.handbrakeDecel(), turnRateMax,
                turnRateHighSpeedFactor, steeringSmoothing, base.grip(), driftGrip, driftYawGain,
                base.surfaceFrictionSensitivity(), base.suspensionTravel(),
                base.suspensionStiffness(), base.suspensionDamping(), bodyPitchFactor,
                bodyRollFactor, base.massKg(), rollingResistance, dragCoefficient,
                base.steeringDeadzone(), base.climbSpeed(), base.wheelRadius(), base.wheelbase(),
                base.trackWidth(), base.maxPitchDeg(), base.maxRollDeg(), base.wheelPositions(),
                base.bodyLength(), base.launchControlEnabled(), base.launchChargeSeconds(),
                base.launchSpeedRatio(), base.tireType(), base.tuningBounds(), base.drivetrain(),
                effective, base.advancedTuning());
    }

    private static float clamp(float value, float min, float max) {
        return Float.isFinite(value) ? Math.max(min, Math.min(max, value)) : min;
    }
}
