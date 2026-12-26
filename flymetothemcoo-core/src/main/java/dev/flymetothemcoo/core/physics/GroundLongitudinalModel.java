package dev.flymetothemcoo.core.physics;

import dev.flymetothemcoo.core.ia.VehicleProperties;
import dev.flymetothemcoo.core.ia.VehicleStat;

/**
 * Longitudinal ground model: engine/fuel smoothing, launch control, throttle/reverse/brake/
 * handbrake/coast forces, the unified four-wheel drive / LSD traction path, water drag, speed
 * clamp and standstill convergence.
 *
 * <p>Every vehicle uses one drivetrain force path: throttle acceleration is always resolved
 * through {@link DriveForces} with the resolved
 * {@link GroundResolvedConfig#effectiveDrivetrain()} layout and calibrated friction envelope.
 * All results are written to pre-allocated scratch fields so the 20 Hz tick stays
 * allocation-free.</p>
 */
final class GroundLongitudinalModel {
    private static final float TICKS_PER_SECOND = 20.0f;
    private static final float SECONDS_PER_TICK = 0.05f;
    private static final float STOP_EPSILON_MPS = 0.08f;
    private static final float REVERSE_STOP_EPSILON_MPS = 0.15f;
    private static final float HANDBRAKE_STOP_EPSILON_MPS = 0.8f;
    private static final float DRIFT_MIN_SPEED_MPS = 3.0f;
    private static final float WATER_SPEED_SCALE = 0.55f;
    private static final float LAUNCH_MAX_ENTRY_SPEED_MPS = 1.2f;
    private static final float LAUNCH_MIN_RELEASE_CHARGE = 0.20f;
    private static final float LAUNCH_CANCEL_SECONDS = 0.15f;
    private static final float LAUNCH_ENGINE_MIN = 0.55f;
    private static final float LAUNCH_ENGINE_BASE = 0.45f;
    private static final float LAUNCH_ENGINE_GAIN = 0.55f;
    private static final float LAUNCH_WHEEL_SPIN_DEG_PER_SECOND = 90.0f;
    private static final float MAX_BODY_PITCH_DEG = 6.0f;
    private static final float DRIVETRAIN_YAW_GAIN = 14.0f;
    private static final float DRIVETRAIN_MAX_YAW_RATE_DEG = 40.0f;

    /** Reused every tick; no allocation on the hot path. */
    private final DriveForces driveForces = new DriveForces();

    private double forwardSpeed;
    private double lateralSpeed;
    private double incomingForward;
    private double pressure;
    private double serviceBrake;
    private double spinBrake;
    private double handDecel;
    private double directionalBrake;
    private boolean forwardDrive;
    private boolean poweredHandbrake;
    private boolean launchRequest;

    DriveForces driveForces() {
        return driveForces;
    }

    double forwardSpeed() {
        return forwardSpeed;
    }

    double lateralSpeed() {
        return lateralSpeed;
    }

    double incomingForward() {
        return incomingForward;
    }

    double pressure() {
        return pressure;
    }

    double serviceBrake() {
        return serviceBrake;
    }

    double spinBrake() {
        return spinBrake;
    }

    double handDecel() {
        return handDecel;
    }

    double directionalBrake() {
        return directionalBrake;
    }

    boolean forwardDrive() {
        return forwardDrive;
    }

    boolean poweredHandbrake() {
        return poweredHandbrake;
    }

    boolean launchRequest() {
        return launchRequest;
    }

    void updateEngine(GroundPhysicsState state, GroundResolvedConfig resolved,
                      VehicleProperties properties, boolean hasControl, boolean powered,
                      float throttle, boolean linear, boolean fuelEnabled,
                      float fuelConsumptionPerSecond) {
        if (!hasControl || !powered) {
            state.engineTarget = Math.max(0f, state.engineTarget - 0.08f);
        } else if (Math.abs(throttle) > 0.01f) {
            state.engineTarget = linear ? Math.abs(throttle)
                    : clamp(state.engineTarget + 0.1f * Math.abs(throttle), 0f, 1f);
            float burnPerTick = state.engineTarget
                    * (fuelConsumptionPerSecond / TICKS_PER_SECOND)
                    * properties.get(VehicleStat.FUEL);
            if (fuelEnabled && burnPerTick > 0f) {
                float before = state.fuel;
                state.fuel = Math.max(0f, state.fuel - burnPerTick);
                state.lastTickFuelConsumed = before - state.fuel;
            }
        } else {
            state.engineTarget = linear ? 0 : Math.max(0f, state.engineTarget - 0.05f);
        }
        state.enginePower.update(state.engineTarget);
        state.engineRotation = (state.engineRotation + state.enginePower.getSmooth() * 10f) % 1000f;
    }

    void update(GroundPhysicsState state, GroundResolvedConfig resolved,
                GroundTerrainSample sample, float driftLateralAcceleration,
                boolean hasControl, boolean powered, float throttle, boolean linear,
                boolean brakePedal, boolean handbrakePedal, boolean driftHandling,
                boolean spinning, boolean driftRequest, double spinRateDeg, boolean inWater,
                float brakePressure, double forwardSpeed, double lateralSpeed,
                double surfaceGripMultiplier, double tractionScale, double rearSurface) {
        GroundPhysicsConfig config = resolved.raw();
        GroundEffectiveTuning tuning = resolved.effective();
        float effectivePower = powered ? state.enginePower.getSmooth() : 0f;
        float drivePower = Math.max(resolved.drivePowerFloor(), effectivePower);
        incomingForward = forwardSpeed;
        pressure = linear && Float.isFinite(brakePressure)
                ? clamp(brakePressure, 0, 1) : 0;
        // Brake override for simultaneous throttle. Steering uses actual contact state below.
        boolean inhibitDrive = pressure >= clamp(.55 + .43 * surfaceGripMultiplier, .65, .98);

        state.braking = false;
        state.reversing = false;
        state.handbraking = handbrakePedal;

        // W + Space or W + Shift launch control: hold either brake at a standstill, build charge
        // and spin the rear wheels, then release the brake while still on the throttle to launch.
        // Every value comes from the pack config; nothing branches on a vehicle id. Entry uses the
        // total planar speed so a sideways slide whose forward projection crosses zero cannot
        // hijack the launch-control hold mid-drift.
        boolean launchBrake = handbrakePedal || brakePedal;
        boolean launchRequest = !spinning && config.launchControlEnabled() && state.onGround
                && hasControl && powered && pressure == 0 && launchBrake && throttle > 0.5f
                && Math.hypot(forwardSpeed, lateralSpeed) < LAUNCH_MAX_ENTRY_SPEED_MPS;
        boolean launchRelease = state.launching && state.onGround && hasControl && powered
                && pressure == 0 && !handbrakePedal && !brakePedal && throttle > 0.1f
                && state.launchCharge >= LAUNCH_MIN_RELEASE_CHARGE;
        if (launchRelease) {
            double launchSpeed = config.maxForwardSpeed() * config.launchSpeedRatio()
                    * state.launchCharge;
            forwardSpeed = Math.min(config.maxForwardSpeed(),
                    Math.max(forwardSpeed, launchSpeed));
            state.bodyPitchDynDeg = clamp(state.bodyPitchDynDeg - 2.0f * state.launchCharge,
                    -MAX_BODY_PITCH_DEG, MAX_BODY_PITCH_DEG);
            state.launchCharge = 0f;
            state.launching = false;
        } else if (launchRequest) {
            state.launching = true;
            forwardSpeed = 0.0;
            state.launchCharge = Math.min(1f,
                    state.launchCharge + SECONDS_PER_TICK / config.launchChargeSeconds());
            state.engineTarget = Math.max(LAUNCH_ENGINE_MIN,
                    LAUNCH_ENGINE_BASE + LAUNCH_ENGINE_GAIN * state.launchCharge);
            state.enginePower.update(state.engineTarget);
            state.engineRotation = (state.engineRotation
                    + state.enginePower.getSmooth() * 10f) % 1000f;
            state.wheelSpinDeg += LAUNCH_WHEEL_SPIN_DEG_PER_SECOND * SECONDS_PER_TICK
                    * (0.25f + 0.75f * state.launchCharge);
            state.braking = true;
            state.lastForwardSpeedMps = 0.0;
        } else if (state.launching) {
            // Releasing the throttle/brake, leaving the ground, cutting fuel or dismounting cancels
            // the charge quickly instead of firing a stale launch on the next shift release.
            state.launchCharge = Math.max(0f,
                    state.launchCharge - SECONDS_PER_TICK / LAUNCH_CANCEL_SECONDS);
            if (state.launchCharge <= 0f) {
                state.launchCharge = 0f;
                state.launching = false;
            }
        }
        this.launchRequest = launchRequest;

        double footDecel = (brakePedal ? 1 : pressure) * config.braking() * tractionScale;
        // A powered handbrake pull (W + Shift) is a drift tool, not a second brake pedal. It keeps
        // a light tyre-scrub drag instead of scrubbing the whole speed away, while a lifted-throttle
        // handbrake pull keeps the full moderate deceleration used to lock the rear axle.
        boolean poweredHandbrake = handbrakePedal && hasControl && powered && !brakePedal
                && !inhibitDrive && !launchRequest && throttle > 0.05f;
        double handDecel = driftHandling ? AxleGrip.handbrakeLimit(config.grip() * rearSurface,
                footDecel, config.handbrakeDecel()) : config.handbrakeDecel();
        if (driftHandling && !poweredHandbrake) {
            // Lifting the throttle while pulling the handbrake should still slow the car with a
            // healthy, controllable drag instead of the near-free rolling of the powered drift.
            // The extra drag scales with the rear contact patch so a slippery surface still slows
            // less than a gripping one.
            handDecel += config.handbrakeDecel() * 0.35 * rearSurface;
        }
        if (poweredHandbrake) {
            handDecel *= 0.06;
        }
        if (handbrakePedal) {
            forwardSpeed = moveTowardZero(forwardSpeed, handDecel * SECONDS_PER_TICK);
            if (Math.abs(forwardSpeed) < HANDBRAKE_STOP_EPSILON_MPS) {
                forwardSpeed = 0.0;
                state.braking = true;
            }
        }

        boolean forwardDrive = false;
        boolean driveActive = false;
        double directionalBrake = 0;
        double driveDemand = 0;
        if (hasControl && powered && (!handbrakePedal || poweredHandbrake) && !brakePedal
                && !inhibitDrive) {
            double pedalBrake = config.braking() * SECONDS_PER_TICK * tractionScale
                    * (linear ? Math.abs(throttle) : 1);
            if (throttle > 0.05f) {
                if (forwardSpeed < -REVERSE_STOP_EPSILON_MPS) {
                    directionalBrake = pedalBrake * TICKS_PER_SECOND;
                    state.braking = true;
                    forwardSpeed = moveTowardZero(forwardSpeed, pedalBrake);
                } else {
                    forwardDrive = true;
                    driveActive = true;
                    if (poweredHandbrake) {
                        // Partial drive while the rear tyres are deliberately sliding: enough to
                        // hold a long, linked drift, never enough to overpower the handbrake drag.
                        // The drift scrub path keeps its low-power floor so linked slides keep
                        // the calibrated feel on the single-track drivetrain path.
                        driveDemand = config.acceleration() * throttle * 0.35
                                * Math.max(0.15f, effectivePower) * tractionScale
                                * tuning.torqueCurveFactor(speedRatio(config, forwardSpeed));
                    } else if (linear) {
                        double desired = cruise(config, tuning, forwardSpeed, throttle,
                                config.maxForwardSpeed(), tractionScale);
                        driveDemand = (desired - forwardSpeed) / SECONDS_PER_TICK;
                    } else {
                        driveDemand = config.acceleration() * throttle
                                * drivePower * tractionScale
                                * tuning.torqueCurveFactor(speedRatio(config, forwardSpeed));
                    }
                }
            } else if (throttle < -0.05f) {
                if (forwardSpeed > REVERSE_STOP_EPSILON_MPS) {
                    directionalBrake = pedalBrake * TICKS_PER_SECOND;
                    state.braking = true;
                    forwardSpeed = moveTowardZero(forwardSpeed, pedalBrake);
                } else {
                    state.reversing = true;
                    driveActive = true;
                    if (linear) {
                        double desired = -cruise(config, tuning, -forwardSpeed, -throttle,
                                config.maxReverseSpeed(), .65 * tractionScale);
                        driveDemand = (desired - forwardSpeed) / SECONDS_PER_TICK;
                    } else {
                        driveDemand = -config.acceleration() * (-throttle) * 0.65
                                * drivePower * tractionScale
                                * tuning.torqueCurveFactor(speedRatio(config, forwardSpeed));
                    }
                }
            }
        }

        // Opposing throttle has already decelerated the car. Do not also request
        // reverse torque from the differential while the car is still moving forward.
        double serviceBrake = footDecel + (driftHandling ? directionalBrake : 0);
        double spinBrake = Math.max(footDecel, -throttle * config.braking() * tractionScale);

        // Single-track drivetrain path. Every vehicle (authored layout or legacy default AWD)
        // resolves one DriveForces request; the calibrated envelope covers the requested
        // acceleration and the drive scale maps delivered force back to acceleration.
        if (spinning) {
            float demand;
            if (driftRequest) {
                demand = powered && spinBrake == 0 && !handbrakePedal
                        ? config.acceleration() * Math.max(0, throttle) : 0f;
                driveForces.resolve(resolved.effectiveDrivetrain(), config, sample, (float) state.y,
                        (float) incomingForward, driftLateralAcceleration, demand, (float) spinBrake,
                        handbrakePedal, tuning.downforceFront(), tuning.downforceRear(),
                        tuning.lsdPreload(), true, 1f, false);
            } else {
                // Native keyboard release: the drift request is gone while the throttle stays
                // held. Converge the SPIN drive demand inside the current recovery contact budget
                // so the lateral friction circle is restored, excessSpeed drains, and the car
                // settles through SPIN -> DRIFT -> GRIP without a hard reset.
                boolean tractive = powered && spinBrake == 0 && !handbrakePedal && throttle > 0.05f;
                float envelope = resolved.frictionEnvelope();
                double fraction = spinRecoveryFraction(lateralSpeed, spinRateDeg);
                if (tractive) {
                    // Probe the recovery contact budget first, then request only a safe fraction
                    // of it so lateral grip remains available while the slide settles.
                    driveForces.resolve(resolved.effectiveDrivetrain(), config, sample,
                            (float) state.y, (float) incomingForward, driftLateralAcceleration,
                            0f, (float) spinBrake, handbrakePedal, tuning.downforceFront(),
                            tuning.downforceRear(), tuning.lsdPreload(), false, envelope, false);
                    double budget = spinRecoveryBudget(resolved.effectiveDrivetrain());
                    demand = (float) (budget * fraction * clamp(throttle, 0f, 1f));
                } else {
                    demand = 0f;
                }
                driveForces.resolve(resolved.effectiveDrivetrain(), config, sample, (float) state.y,
                        (float) incomingForward, driftLateralAcceleration, demand, (float) spinBrake,
                        handbrakePedal, tuning.downforceFront(), tuning.downforceRear(),
                        tuning.lsdPreload(), false, envelope, false);
                if (demand > 0f) {
                    // Positive drive shifts load off the driven front axle of AWD/FWD cars, so
                    // verify the request against the final resolved capacities and converge once.
                    for (int attempt = 0; attempt < 2; attempt++) {
                        double ratio = spinRecoveryRequestRatio(resolved.effectiveDrivetrain());
                        if (ratio <= fraction + 1.0E-4 || ratio <= 0.0) {
                            break;
                        }
                        demand *= (float) (fraction / ratio);
                        driveForces.resolve(resolved.effectiveDrivetrain(), config, sample,
                                (float) state.y, (float) incomingForward,
                                driftLateralAcceleration, demand, (float) spinBrake, handbrakePedal,
                                tuning.downforceFront(), tuning.downforceRear(),
                                tuning.lsdPreload(), false, envelope, false);
                    }
                }
            }
            state.drivetrainYawRateDeg = 0.0;
        } else {
            double scale = resolved.driveForceScale();
            // Linear cruise/target requests are speed deltas; invert the output gain so the
            // delivered acceleration reproduces the configured cruise profile exactly. A powered
            // handbrake request carries the same calibrated 0.35 drive budget and must not receive
            // an extra LSD drive-force multiplication.
            float forceDemand = (float) (linear || poweredHandbrake
                    ? driveDemand / scale : driveDemand);
            double steerRatio = speedRatio(config, forwardSpeed);
            double highSpeed = 1.0 - config.turnRateHighSpeedFactor() * steerRatio;
            double yawRateRadians = Math.toRadians(
                    -state.smoothedSteer * config.turnRateMax() * 0.35 * highSpeed);
            boolean grounded = state.onGround;
            driveForces.resolve(resolved.effectiveDrivetrain(), config, sample, (float) state.y,
                    (float) forwardSpeed, (float) (forwardSpeed * yawRateRadians),
                    driveActive ? forceDemand : 0f, (float) Math.max(0.0, serviceBrake),
                    handbrakePedal, tuning.downforceFront(), tuning.downforceRear(),
                    tuning.lsdPreload(), false, resolved.frictionEnvelope(), !grounded);
            if (driveActive && driveForces.valid()) {
                forwardSpeed += driveForces.acceleration() * scale * SECONDS_PER_TICK;
            }
        }

        if (hasControl && (brakePedal || pressure > 0)) {
            state.braking = true;
            forwardSpeed = moveTowardZero(forwardSpeed,
                    config.braking() * SECONDS_PER_TICK * tractionScale
                            * (brakePedal ? 1 : pressure));
        }

        boolean coasting = !hasControl || !powered || Math.abs(throttle) < 0.05f;
        if (coasting && !state.braking) {
            double engineBrake = config.engineBraking();
            double rollingBrake = config.rollingResistance() * 9.81;
            double dragBrake = config.dragCoefficient() * forwardSpeed
                    * Math.abs(forwardSpeed) * 0.0022;
            double deceleration = (engineBrake + rollingBrake + dragBrake) * SECONDS_PER_TICK;
            forwardSpeed = moveTowardZero(forwardSpeed, deceleration);
        }

        if (!spinning && state.onGround && driveForces.valid()) {
            // The differential only locks while coasting, braking or holding the handbrake;
            // a clean throttle drive keeps it in its power-on (lsdAccel) state. While the
            // handbrake drags a powered slide, the clutch pack is in its coast-lock state, so
            // the handbrake pull cannot be overridden by the power-on transfer bias.
            boolean lockEngaged = !driveActive || handbrakePedal || serviceBrake > 0.01;
            double lock = driveForces.lock();
            if (handbrakePedal && driveActive) {
                lock = Math.max(resolved.effectiveDrivetrain().lsdCoast(), tuning.lsdPreload());
            }
            if (lockEngaged && Math.abs(forwardSpeed) > 0.2) {
                // A locked coast differential ties both wheels, so its extra drag is measurable
                // while remaining far below the normal rolling-resistance budget.
                forwardSpeed = moveTowardZero(forwardSpeed,
                        lock * config.engineBraking() * SECONDS_PER_TICK);
            }
            double speedFactor = Math.min(1.0, Math.abs(forwardSpeed) / DRIFT_MIN_SPEED_MPS);
            double drivetrainYaw = clamp(driveForces.yawMoment() * DRIVETRAIN_YAW_GAIN,
                    -DRIVETRAIN_MAX_YAW_RATE_DEG, DRIVETRAIN_MAX_YAW_RATE_DEG) * speedFactor;
            double lockYaw = 0.0;
            if (lockEngaged && Math.abs(forwardSpeed) > 0.2 && lock > 0.01
                    && Math.abs(state.smoothedSteer) > 0.02) {
                // A clutch-type lock also resists yaw: both output shafts must turn at the same
                // speed, so the car settles into a calmer steady-state corner instead of
                // rotating as freely as an open differential. Zero at stock and bounded.
                lockYaw = state.smoothedSteer * 12.0 * lock * speedFactor;
                drivetrainYaw = clamp(drivetrainYaw + lockYaw,
                        -DRIVETRAIN_MAX_YAW_RATE_DEG, DRIVETRAIN_MAX_YAW_RATE_DEG);
            }
            state.drivetrainYawRateDeg = drivetrainYaw;
            // The drift model owns the lateral axle yaw; only the genuine LSD lock torque is
            // forwarded once so it never double-counts the steering load-transfer yaw moment.
            state.driftYawRateDeg = lockYaw;
        }

        if (inWater) {
            forwardSpeed *= 0.96;
            lateralSpeed *= 0.90;
        }

        double speedScale = inWater ? WATER_SPEED_SCALE : 1.0;
        forwardSpeed = clamp(forwardSpeed, -config.maxReverseSpeed() * speedScale,
                config.maxForwardSpeed() * speedScale);
        if (Math.abs(forwardSpeed) < STOP_EPSILON_MPS && !forwardDrive && !state.reversing) {
            forwardSpeed = 0.0;
        }
        if (state.reversing && forwardSpeed >= 0.0) {
            state.reversing = false;
        }

        this.forwardSpeed = forwardSpeed;
        this.lateralSpeed = lateralSpeed;
        this.serviceBrake = serviceBrake;
        this.spinBrake = spinBrake;
        this.handDecel = handDecel;
        this.directionalBrake = directionalBrake;
        this.forwardDrive = forwardDrive;
        this.poweredHandbrake = poweredHandbrake;
    }

    /**
     * Maximum total drive demand (m/s²) that keeps every driven wheel's requested force within its
     * current recovery contact capacity under the already-resolved {@link DriveForces} state.
     */
    private double spinRecoveryBudget(DriveLayout layout) {
        double frontShare = layout.frontTorqueRatio();
        double budget = Double.POSITIVE_INFINITY;
        if (frontShare > 0) {
            double weak = Math.min(driveForces.capacity(0), driveForces.capacity(1));
            budget = Math.min(budget, 2.0 * weak / frontShare);
        }
        double rearShare = 1.0 - frontShare;
        if (rearShare > 0) {
            double weak = Math.min(driveForces.capacity(2), driveForces.capacity(3));
            budget = Math.min(budget, 2.0 * weak / rearShare);
        }
        return Double.isFinite(budget) && budget > 0 ? budget : 0.0;
    }

    /** Maximum per-wheel request-to-capacity ratio across the driven axles. */
    private double spinRecoveryRequestRatio(DriveLayout layout) {
        double ratio = 0.0;
        if (layout.frontTorqueRatio() > 0) {
            ratio = Math.max(ratio, spinRecoveryRequestRatio(0));
            ratio = Math.max(ratio, spinRecoveryRequestRatio(1));
        }
        if (layout.frontTorqueRatio() < 1f) {
            ratio = Math.max(ratio, spinRecoveryRequestRatio(2));
            ratio = Math.max(ratio, spinRecoveryRequestRatio(3));
        }
        return ratio;
    }

    private double spinRecoveryRequestRatio(int wheel) {
        double capacity = driveForces.capacity(wheel);
        if (!(capacity > 0.0) || !Double.isFinite(capacity)) {
            return 0.0;
        }
        return Math.abs(driveForces.request(wheel)) / capacity;
    }

    /**
     * Traction-control fraction for SPIN recovery without a drift request. While the car is still
     * sliding sideways or rotating fast only the base tractive assist is allowed so almost the
     * whole tyre friction circle stays available for lateral recovery; once the slide and yaw rate
     * settle the assist ramps up smoothly so a backwards slide can be pulled through zero and the
     * car driven forward again.
     */
    private static double spinRecoveryFraction(double lateral, double rateDeg) {
        double lateralSlip = clamp((Math.abs(lateral) - 0.35) / 8.0, 0.0, 1.0);
        double yawSlip = clamp((Math.abs(rateDeg) - 5.0) / 120.0, 0.0, 1.0);
        double settled = 1.0 - Math.max(lateralSlip, yawSlip);
        double gate = settled * settled * (3.0 - 2.0 * settled);
        return 0.30 + 0.65 * gate;
    }

    private double cruise(GroundPhysicsConfig config, GroundEffectiveTuning tuning, double speed,
                          double pedal, double maximum, double traction) {
        double target = maximum * pedal * (1.5 - .5 * pedal);
        if (speed <= target) {
            return Math.min(target, speed + config.acceleration() * pedal * traction
                    * SECONDS_PER_TICK * tuning.torqueCurveFactor(speedRatio(config, speed)));
        }
        double resistance = config.engineBraking() + config.rollingResistance() * 9.81
                + config.dragCoefficient() * speed * speed * .0022;
        return Math.max(target, speed - Math.max(.1, resistance) * SECONDS_PER_TICK);
    }

    /** Absolute forward speed normalized to the configured top speed. */
    private static double speedRatio(GroundPhysicsConfig config, double speed) {
        return clamp(Math.abs(speed) / Math.max(1.0E-3, config.maxForwardSpeed()), 0.0, 1.0);
    }

    private static double moveTowardZero(double value, double amount) {
        if (value > 0.0) {
            return Math.max(0.0, value - amount);
        }
        if (value < 0.0) {
            return Math.min(0.0, value + amount);
        }
        return 0.0;
    }

    private static double clamp(double value, double min, double max) {
        if (!Double.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }

    private static float clamp(float value, float min, float max) {
        if (!Float.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }
}
