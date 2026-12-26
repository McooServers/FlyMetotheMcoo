package dev.flymetothemcoo.core.physics;

import dev.flymetothemcoo.core.ia.InterpolatedFloat;

/**
 * Pre-allocated mutable hot state for one {@link GroundPhysicsSolver}.
 *
 * <p>Every per-tick scalar (pose, velocity, resources, engine, steering, drift/spin flags, launch
 * charge, lamp state, smoothed input channels and suspension outputs) lives here, together with
 * the reusable wheel-height arrays and the per-tick {@link GroundContactFrame}. Nothing in
 * {@link #beginTick()} allocates; {@link #capturePhysicsState} only allocates its immutable
 * snapshot when an external caller asks for {@code state()}.</p>
 */
final class GroundPhysicsState {
    private static final float TICKS_PER_SECOND = 20.0f;

    double x;
    double y;
    double z;
    double velocityX;
    double velocityY;
    double velocityZ;
    float yaw;
    float pitch;
    float roll;

    float fuel;
    float health;
    float engineTarget;
    float engineRotation;
    float lastTickFuelConsumed;
    double lastTickDistanceMoved;
    final InterpolatedFloat enginePower = new InterpolatedFloat(8.0f);
    final InterpolatedFloat pressingX = new InterpolatedFloat(10.0f);
    final InterpolatedFloat pressingY = new InterpolatedFloat(10.0f);
    final InterpolatedFloat pressingZ = new InterpolatedFloat(10.0f);

    float smoothedSteer;
    int releaseTicks;
    boolean steeringClipped;
    double lastForwardSpeedMps;
    float wheelSpinDeg;
    float wheelSteerDeg;
    float terrainPitchDeg;
    float terrainRollDeg;
    float bodyPitchDynDeg;
    float bodyRollDynDeg;
    float suspensionFl;
    float suspensionFr;
    float suspensionRl;
    float suspensionRr;
    boolean braking;
    boolean reversing;
    boolean handbraking;
    GroundHandlingMode handlingMode = GroundHandlingMode.GRIP;
    boolean drifting;
    /** DRIFT recovery substage: active drift intent is gone and the axle unwind is settling. */
    boolean driftCarryover;
    boolean driftSpinEnabled;
    boolean onGround = true;
    boolean launching;
    float launchCharge;
    int turnSignalTicks;
    double stepClimbTargetY = Double.NaN;
    double drivetrainYawRateDeg;
    double driftYawRateDeg;
    final double[] wheelHeights = new double[4];
    final double[] wheelHeightsSorted = new double[4];
    final GroundContactFrame contactFrame =
            new GroundContactFrame(wheelHeights, wheelHeightsSorted);

    /** Resets the per-tick work accumulators at the top of {@code step()}. */
    void beginTick() {
        lastTickFuelConsumed = 0f;
        lastTickDistanceMoved = 0.0;
        drivetrainYawRateDeg = 0.0;
        driftYawRateDeg = 0.0;
    }

    /** Builds the immutable save/diagnostic snapshot; only called by {@code state()}. */
    VehiclePhysicsState capturePhysicsState(float fuelCapacity, float maxHealth, boolean powered) {
        return new VehiclePhysicsState(x, y, z, velocityX, velocityY, velocityZ, yaw, pitch, roll,
                enginePower.getSmooth(), engineTarget, engineRotation, fuel, fuelCapacity, health,
                maxHealth, onGround, powered, false, pressingX.getSmooth(), pressingY.getSmooth(),
                pressingZ.getSmooth());
    }

    /**
     * Restores every state field owned by this carrier using the exact historical clamping and
     * derived-value rules. The solver separately resets drift, feedback and suspension springs.
     */
    void restorePhysicsState(VehiclePhysicsState saved, GroundResolvedConfig resolved,
                             float fuelCapacity, float maxHealth) {
        GroundPhysicsConfig config = resolved.raw();
        x = saved.x();
        y = saved.y();
        z = saved.z();
        velocityX = saved.velocityX();
        velocityY = saved.velocityY();
        velocityZ = saved.velocityZ();
        yaw = wrapDegrees(saved.yaw());
        pitch = clamp(saved.pitch(), -config.maxPitchDeg(), config.maxPitchDeg());
        roll = clamp(saved.roll(), -config.maxRollDeg(), config.maxRollDeg());
        fuel = clamp(saved.fuel(), 0f, fuelCapacity);
        health = clamp(saved.health(), 0f, maxHealth);
        engineTarget = clamp(saved.engineTarget(), 0f, 1f);
        enginePower.reset(saved.enginePower());
        engineRotation = saved.engineRotation();
        pressingX.reset(saved.pressingX());
        pressingY.reset(saved.pressingY());
        pressingZ.reset(saved.pressingZ());
        onGround = saved.onGround();
        double yawRadians = Math.toRadians(yaw);
        lastForwardSpeedMps = (velocityX * -Math.sin(yawRadians)
                + velocityZ * Math.cos(yawRadians)) * TICKS_PER_SECOND;
        stepClimbTargetY = Double.NaN;
        launching = false;
        launchCharge = 0f;
        turnSignalTicks = 0;
        steeringClipped = false;
        releaseTicks = 0;
    }

    static double clamp(double value, double min, double max) {
        if (!Double.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }

    static float clamp(float value, float min, float max) {
        if (!Float.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }

    static float wrapDegrees(float value) {
        if (!Float.isFinite(value)) {
            return 0f;
        }
        float wrapped = value % 360.0f;
        if (wrapped >= 180.0f) {
            wrapped -= 360.0f;
        }
        if (wrapped < -180.0f) {
            wrapped += 360.0f;
        }
        return wrapped;
    }
}
