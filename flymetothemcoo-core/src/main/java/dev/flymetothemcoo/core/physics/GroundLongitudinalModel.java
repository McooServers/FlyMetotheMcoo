package dev.flymetothemcoo.core.physics;

import dev.flymetothemcoo.core.ia.VehicleProperties;
import dev.flymetothemcoo.core.ia.VehicleStat;

/**
 * Longitudinal ground model: engine/fuel smoothing, launch control, throttle/reverse/brake/
 * handbrake/coast forces, the opt-in drivetrain traction overlay, water drag, speed clamp and
 * standstill convergence.
 *
 * <p>All results are written to pre-allocated scratch fields so the 20 Hz tick stays
 * allocation-free. Launch control and the drivetrain overlay intentionally keep the exact
 * Stage 1-2 historical formulas (including the {@code 0.50} drivetrain acceleration blend and the
 * null-drivetrain legacy path).</p>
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
    private static final float DRIVETRAIN_ACCEL_GAIN = 0.50f;
    private static final float DRIVETRAIN_YAW_GAIN = 14.0f;
    private static final float DRIVETRAIN_MAX_YAW_RATE_DEG = 40.0f;

    /** Reused every tick; no allocation on the opt-in drivetrain hot path. */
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
                boolean brakePedal, boolean handbrakePedal, boolean sport, boolean spinning,
                boolean inWater, float brakePressure, double forwardSpeed, double lateralSpeed,
                double surfaceGripMultiplier, double tractionScale, double rearSurface) {
        GroundPhysicsConfig config = resolved.raw();
        GroundEffectiveTuning tuning = resolved.effective();
        float effectivePower = powered ? state.enginePower.getSmooth() : 0f;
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
        // Every value comes from the pack config; nothing branches on a vehicle id.
        boolean launchBrake = handbrakePedal || brakePedal;
        boolean launchRequest = !spinning && config.launchControlEnabled() && state.onGround
                && hasControl && powered && pressure == 0 && launchBrake && throttle > 0.5f
                && Math.abs(forwardSpeed) < LAUNCH_MAX_ENTRY_SPEED_MPS;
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
        double handDecel = sport ? AxleGrip.handbrakeLimit(config.grip() * rearSurface, footDecel,
                config.handbrakeDecel()) : config.handbrakeDecel();
        if (sport && !poweredHandbrake) {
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
        double directionalBrake = 0;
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
                    if (poweredHandbrake) {
                        // Partial drive while the rear tyres are deliberately sliding: enough to
                        // hold a long, linked drift, never enough to overpower the handbrake drag.
                        forwardSpeed += config.acceleration() * throttle * 0.35
                                * Math.max(0.15, effectivePower) * SECONDS_PER_TICK * tractionScale
                                * tuning.torqueCurveFactor(speedRatio(config, forwardSpeed));
                    } else if (linear) {
                        forwardSpeed = cruise(config, tuning, forwardSpeed, throttle,
                                config.maxForwardSpeed(), tractionScale);
                    } else {
                        forwardSpeed += config.acceleration() * throttle * Math.max(0.15, effectivePower)
                                * SECONDS_PER_TICK * tractionScale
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
                    if (linear) {
                        forwardSpeed = -cruise(config, tuning, -forwardSpeed, -throttle,
                                config.maxReverseSpeed(), .65 * tractionScale);
                    } else {
                        forwardSpeed -= config.acceleration() * (-throttle) * 0.65
                                * Math.max(0.15, effectivePower) * SECONDS_PER_TICK * tractionScale
                                * tuning.torqueCurveFactor(speedRatio(config, forwardSpeed));
                    }
                }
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

        // Opposing throttle has already decelerated the car. Do not also request
        // reverse torque from the differential while the car is still moving forward.
        double serviceBrake = footDecel + (sport ? directionalBrake : 0);
        // Phase 7B opt-in: only packs that declare a drivetrain run the four-wheel traction /
        // limited-slip resolver. Old packs keep the exact historical path above with zero cost.
        double spinBrake = Math.max(footDecel, -throttle * config.braking() * tractionScale);
        if (spinning && resolved.drivetrain() != null) {
            // Positive throttle while sliding backwards is forward torque, not a
            // direction-change brake. Resolve the four patches before integrating yaw.
            float demand = powered && spinBrake == 0 && !handbrakePedal
                    ? config.acceleration() * Math.max(0, throttle) : 0;
            driveForces.resolve(resolved.drivetrain(), config, sample, (float) state.y,
                    (float) incomingForward,
                    driftLateralAcceleration, demand, (float) spinBrake, handbrakePedal,
                    tuning.downforceFront(), tuning.downforceRear(), tuning.lsdPreload(), true);
        } else if (resolved.drivetrain() != null) {
            forwardSpeed = applyDrivetrainForces(state, resolved, sample, hasControl, powered,
                    throttle, forwardSpeed, serviceBrake, handbrakePedal);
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

    private double applyDrivetrainForces(GroundPhysicsState state, GroundResolvedConfig resolved,
                                         GroundTerrainSample sample, boolean hasControl,
                                         boolean powered, float throttle, double forwardSpeed,
                                         double footDecel, boolean handbrakePedal) {
        GroundPhysicsConfig config = resolved.raw();
        GroundEffectiveTuning effective = resolved.effective();
        if (!state.onGround) {
            return forwardSpeed;
        }
        float demand;
        if (hasControl && powered && !handbrakePedal && footDecel <= 0.01) {
            if (throttle > 0.05f) {
                demand = config.acceleration() * throttle;
            } else if (throttle < -0.05f) {
                demand = config.acceleration() * throttle * 0.65f;
            } else {
                demand = 0f;
            }
        } else {
            demand = 0f;
        }
        double steerRatio = speedRatio(config, forwardSpeed);
        double highSpeed = 1.0 - config.turnRateHighSpeedFactor() * steerRatio;
        float yawRateRadians = (float) Math.toRadians(
                -state.smoothedSteer * config.turnRateMax() * 0.35 * highSpeed);
        driveForces.resolve(config.drivetrain(), config, sample, (float) state.y,
                (float) forwardSpeed, yawRateRadians, demand,
                (float) Math.max(0.0, footDecel), handbrakePedal,
                effective.downforceFront(), effective.downforceRear(), effective.lsdPreload());
        if (!driveForces.valid()) {
            return forwardSpeed;
        }
        double gain = clamp(driveForces.acceleration() * DRIVETRAIN_ACCEL_GAIN,
                -config.braking(), config.acceleration() * 1.5);
        double updated = forwardSpeed + gain * SECONDS_PER_TICK;
        double speedFactor = Math.min(1.0, Math.abs(updated) / DRIFT_MIN_SPEED_MPS);
        state.drivetrainYawRateDeg = clamp(
                driveForces.yawMoment() * DRIVETRAIN_YAW_GAIN,
                -DRIVETRAIN_MAX_YAW_RATE_DEG, DRIVETRAIN_MAX_YAW_RATE_DEG) * speedFactor;
        if (demand == 0f && Math.abs(updated) > 0.2) {
            // A locked coast differential ties both wheels, so its extra drag is measurable while
            // remaining far below the normal rolling-resistance budget.
            updated = moveTowardZero(updated,
                    driveForces.lock() * config.engineBraking() * SECONDS_PER_TICK);
            // A clutch-type coast lock also resists yaw: both output shafts must turn at the same
            // speed, so the car settles into a calmer steady-state corner instead of rotating as
            // freely as an open differential. The effect is zero at stock and bounded.
            if (driveForces.lock() > 0.01 && Math.abs(state.smoothedSteer) > 0.02) {
                double resistance = state.smoothedSteer * 12.0 * driveForces.lock() * speedFactor;
                state.drivetrainYawRateDeg = clamp(
                        state.drivetrainYawRateDeg + resistance,
                        -DRIVETRAIN_MAX_YAW_RATE_DEG, DRIVETRAIN_MAX_YAW_RATE_DEG);
            }
        }
        return updated;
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
