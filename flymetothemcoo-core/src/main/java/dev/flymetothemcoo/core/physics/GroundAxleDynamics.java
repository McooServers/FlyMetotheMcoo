package dev.flymetothemcoo.core.physics;

/**
 * Lateral axle dynamics and motion dispatch: explicit {@link GroundHandlingMode} state machine
 * (GRIP / DRIFT / SPIN), grip decay, DRIFT recovery, dynamic/rolling/normal yaw integration,
 * inertial spin-out, world-velocity composition and position increments.
 *
 * <p>Stage 4 makes the handling model physical-intent driven: a grounded, non-water, non-launch
 * handbrake pull or a provider drift request enters the same {@link DriftDynamics} axle model,
 * regardless of whether the transport frame is a {@code DriftPayload} or a plain
 * {@code ControlGroundPayload}. Releasing the intent carries the slide through an internal
 * recovery substage and reverse-flag changes never switch the grip formula mid-slide. GRIP keeps
 * ordinary steering and optional Ackermann wheel rolling as one low-slip control path where the
 * {@code wheelSteering} switch only selects the rolling path and front lock angle.</p>
 */
final class GroundAxleDynamics {
    private static final float TICKS_PER_SECOND = 20.0f;
    private static final float SECONDS_PER_TICK = 0.05f;
    private static final float MAX_WHEEL_STEER_DEG = 28.0f;
    private static final float REVERSE_STOP_EPSILON_MPS = 0.15f;
    private static final float DRIFT_MIN_SPEED_MPS = 3.0f;
    private static final double DRIFT_CARRY_MIN_FORWARD_MPS = 1.5;
    private static final double DRIFT_CARRY_ENTRY_LATERAL_MPS = 0.45;
    private static final double DRIFT_HANDBRAKE_MIN_FORWARD_MPS = 1.5;

    private final WheelMotion wheels = new WheelMotion();
    private final DriftDynamics drift = new DriftDynamics();
    /** Internal four-patch contact state used by spin and steering scale for every vehicle. */
    private final WheelFeedback internalFeedback = new WheelFeedback();
    /** Public API 1.11 feedback projection, gated on an authored drivetrain. */
    private final WheelFeedback feedback = new WheelFeedback();

    private double forwardSpeed;
    private double lateralSpeed;
    private double yawRateDeg;
    private double driveOverspeed;
    private boolean rolling;
    private boolean dynamic;

    WheelFeedback feedback() {
        return feedback;
    }

    double forwardSpeed() {
        return forwardSpeed;
    }

    double lateralSpeed() {
        return lateralSpeed;
    }

    double yawRateDeg() {
        return yawRateDeg;
    }

    double driveOverspeed() {
        return driveOverspeed;
    }

    boolean driftSpinning() {
        return drift.spinning;
    }

    double spinRateDeg() {
        return drift.rate;
    }

    float lateralAcceleration() {
        return (float) drift.lateralAcceleration;
    }

    /** Drops the axle model, its DRIFT recovery substage and returns handling to GRIP. */
    void resetDrift(GroundPhysicsState state) {
        drift.reset();
        internalFeedback.reset();
        feedback.reset();
        state.driftCarryover = false;
        state.handlingMode = GroundHandlingMode.GRIP;
        state.drifting = false;
    }

    void resetFeedback() {
        internalFeedback.reset();
        feedback.reset();
    }

    void update(GroundPhysicsState state, GroundResolvedConfig resolved,
                GroundTerrainSample sample, DriveForces driveForces, float rawSteer,
                boolean hasControl, boolean brakePedal, boolean handbrakePedal,
                boolean wheelSteering, boolean inWater, boolean inLava, boolean driftRequest,
                boolean spinning, boolean launchRequest, boolean forwardDrive,
                boolean poweredHandbrake, double forwardSpeed, double lateralSpeed,
                double incomingForward, double serviceBrake, double spinBrake,
                double directionalBrake, double handDecel, double pressure, float throttle,
                double frontSurface, double rearSurface, double surfaceGripMultiplier,
                double aeroGripScale) {
        GroundPhysicsConfig config = resolved.raw();
        GroundEffectiveTuning tuning = resolved.effective();
        double yawRadians = Math.toRadians(state.yaw);
        double forwardX = -Math.sin(yawRadians);
        double forwardZ = Math.cos(yawRadians);
        double rightX = Math.cos(yawRadians);
        double rightZ = Math.sin(yawRadians);

        boolean driftCondition = handbrakePedal && state.onGround
                && Math.abs(forwardSpeed) > DRIFT_MIN_SPEED_MPS
                && Math.abs(rawSteer) > config.steeringDeadzone();

        // Unified physical drift intent: either the driver physically pulls the handbrake or a
        // provider requests the drift model. The transport drift flag is an intent input only and
        // never selects a different grip formula on its own. A sideways slide with the handbrake
        // still held is judged by total speed so the DRIFT/SPIN model does not drop the car back
        // to GRIP just because the forward velocity projection passes through zero.
        boolean groundedContext = state.onGround && !inWater && !inLava;
        double slideSpeed = Math.hypot(forwardSpeed, lateralSpeed);
        boolean stillMovingForHandbrake = forwardSpeed > -REVERSE_STOP_EPSILON_MPS
                && slideSpeed > DRIFT_HANDBRAKE_MIN_FORWARD_MPS;
        boolean requestIntent = driftRequest && hasControl && groundedContext && !launchRequest
                && (forwardSpeed > 0 || (handbrakePedal && stillMovingForHandbrake))
                && (!handbrakePedal || stillMovingForHandbrake);
        boolean handbrakeIntent = hasControl && groundedContext && handbrakePedal
                && !launchRequest && stillMovingForHandbrake;
        boolean activeDrift = !spinning && (requestIntent || handbrakeIntent);
        boolean dynamicThisTick;
        boolean recovering = false;
        if (spinning) {
            dynamicThisTick = true;
            state.driftCarryover = true;
        } else {
            if (activeDrift && (handbrakePedal
                    || Math.abs(lateralSpeed) > DRIFT_CARRY_ENTRY_LATERAL_MPS
                    || drift.hasResidualSlide())) {
                state.driftCarryover = true;
            }
            boolean releasedSlide = state.driftCarryover
                    && Math.hypot(forwardSpeed, lateralSpeed) > DRIFT_CARRY_MIN_FORWARD_MPS
                    && groundedContext && !launchRequest && !state.reversing
                    && !drift.hasRecovered(lateralSpeed, forwardSpeed, state.smoothedSteer);
            dynamicThisTick = activeDrift || releasedSlide;
            recovering = dynamicThisTick && !activeDrift;
            if (!dynamicThisTick) {
                state.driftCarryover = false;
            }
        }
        if (spinning) {
            state.handlingMode = GroundHandlingMode.SPIN;
        } else if (dynamicThisTick) {
            state.handlingMode = GroundHandlingMode.DRIFT;
        } else {
            state.handlingMode = GroundHandlingMode.GRIP;
        }

        boolean solveContacts = dynamicThisTick && sample.hasFourWheelHeights()
                && driveForces.valid();
        if (solveContacts) {
            solveFeedback(internalFeedback, driveForces, resolved.effectiveDrivetrain(),
                    spinning ? incomingForward : forwardSpeed,
                    spinning ? spinBrake : serviceBrake,
                    handbrakePedal, launchRequest, spinning, config, lateralSpeed,
                    spinning ? Math.toRadians(drift.rate) : 0,
                    spinning ? Math.toRadians(state.smoothedSteer * WheelMotion.FULL_LOCK) : 0);
            if (resolved.hasAuthoredDrivetrain()) {
                solveFeedback(feedback, driveForces, resolved.effectiveDrivetrain(),
                        spinning ? incomingForward : forwardSpeed,
                        spinning ? spinBrake : serviceBrake,
                        handbrakePedal, launchRequest, spinning, config, lateralSpeed,
                        spinning ? Math.toRadians(drift.rate) : 0,
                        spinning ? Math.toRadians(state.smoothedSteer * WheelMotion.FULL_LOCK) : 0);
            } else {
                feedback.reset();
            }
        } else {
            internalFeedback.reset();
            feedback.reset();
        }
        double brakePedalAmount = brakePedal ? 1.0
                : dynamicThisTick && directionalBrake > 0 ? Math.abs(throttle) : pressure;
        double lateralGrip = (handbrakePedal ? config.driftGrip() : config.grip())
                * surfaceGripMultiplier * aeroGripScale;
        if (brakePedalAmount > 0.70 && Math.abs(rawSteer) > 0.05) {
            // Over-pressure braking eats lateral capacity: the tyres are busy locking up, so a
            // simultaneous steering input slides instead of carving.
            lateralGrip *= tuning.brakeSlipScale();
        }
        if (!dynamicThisTick) {
            drift.reset();
            lateralSpeed *= Math.exp(-lateralGrip * 12.0 * SECONDS_PER_TICK);
        }
        state.drifting = driftCondition;

        double speedRatio = clamp(Math.abs(forwardSpeed) / Math.max(1.0E-3,
                config.maxForwardSpeed()), 0.0, 1.0);
        double lowSpeedFactor = Math.abs(forwardSpeed) < 1.0E-6 ? 0.0
                : Math.abs(forwardSpeed) < 0.15
                ? 0.15 : Math.min(1.0, 0.25 + 0.75 * (Math.abs(forwardSpeed) / 4.0));
        if (handbrakePedal && Math.abs(forwardSpeed) < 0.8) {
            // A locked rear axle at a crawl cannot steer the body by itself; fade the yaw authority
            // to zero so tapping the handbrake while parking never spins the car in place.
            lowSpeedFactor *= clamp(Math.abs(forwardSpeed) / 0.8, 0.0, 1.0);
        }
        double highSpeedFactor = 1.0 - config.turnRateHighSpeedFactor() * speedRatio;
        double directionSign = forwardSpeed < -REVERSE_STOP_EPSILON_MPS ? -1.0 : 1.0;
        double yawRateDeg = -state.smoothedSteer * config.turnRateMax() * lowSpeedFactor
                * highSpeedFactor * (state.drifting ? config.driftYawGain() : 1.0) * directionSign;
        // Advanced handling extras: rear-biased braking rotates the nose into the corner, and a
        // front-biased aero package sharpens high-speed turn-in. Both are exactly zero at stock.
        double handlingYawRateDeg = 0.0;
        if (brakePedalAmount > 0.01 && Math.abs(forwardSpeed) > 2.0
                && Math.abs(state.smoothedSteer) > 0.02) {
            handlingYawRateDeg -= tuning.brakeYawGain() * brakePedalAmount * speedRatio
                    * state.smoothedSteer;
        }
        handlingYawRateDeg -= tuning.aeroYawGain() * speedRatio * speedRatio
                * state.smoothedSteer * 0.5;
        yawRateDeg += state.drivetrainYawRateDeg + handlingYawRateDeg;

        // GRIP low-slip path: ordinary steering or optional Ackermann rolling. wheelSteering only
        // selects rolling and the front lock angle; DRIFT/SPIN own the full-lock drift axle model.
        boolean wheelMode = wheelSteering && hasControl && state.onGround && !inWater && !inLava;
        boolean rolling = !dynamicThisTick && wheelMode && !state.drifting;
        boolean fullLock = dynamicThisTick || wheelMode;
        state.wheelSteerDeg = state.smoothedSteer
                * (fullLock ? WheelMotion.FULL_LOCK : MAX_WHEEL_STEER_DEG);
        double driveOverspeed = 0;
        if (dynamicThisTick) {
            if (spinning) {
                state.reversing = false;
                state.braking = spinBrake > 0 || handbrakePedal;
                // A spin can never carry a launch charge: clearing it here closes every edge path
                // that could otherwise fire a surprise launchRelease after the slide ends.
                state.launching = false;
                state.launchCharge = 0f;
                drift.stepSpin(config, driveForces, internalFeedback, incomingForward,
                        lateralSpeed, state.wheelSteerDeg,
                        surfaceGripMultiplier * (handbrakePedal ? .5 : 1),
                        spinBrake, sample.hasFourWheelHeights());
                driveOverspeed = internalFeedback.maxOverspeed();
                yawRateDeg = drift.spinYawRate;
            } else {
                float driftDrive = poweredHandbrake ? throttle
                        : (forwardDrive ? throttle : 0f);
                double steeringScale = handbrakePedal ? 1
                        : internalFeedback.steeringScale();
                drift.step(config, forwardSpeed, lateralSpeed, state.wheelSteerDeg, driftDrive,
                        handbrakePedal, frontSurface, rearSurface, highSpeedFactor, spinBrake,
                        handDecel, recovering, state.driftSpinEnabled && requestIntent,
                        steeringScale);
                if (recovering && driftDrive <= 0.05f && drift.forward > forwardSpeed) {
                    // Grip recovery may rotate sideways momentum back along the nose, but with no
                    // throttle it must never add forward speed beyond the coasting budget.
                    drift.forward = forwardSpeed;
                }
                // DriftDynamics owns the lateral yaw rate and already models the tyre slip;
                // only the genuine LSD lock torque is added once, never the steering-derived
                // drivetrain yaw moment that would double-count the same cornering demand.
                yawRateDeg = drift.rate + state.driftYawRateDeg + handlingYawRateDeg;
                if (drift.spinning) drift.rate = yawRateDeg;
            }
            wheels.advance(state.yaw, drift.forward / TICKS_PER_SECOND, resolved.rearX(),
                    resolved.rearZ(), yawRateDeg);
            state.yaw = wrapDegrees((float) (state.yaw + yawRateDeg / 20));
            double end = Math.toRadians(state.yaw);
            forwardX = -Math.sin(end);
            forwardZ = Math.cos(end);
            rightX = forwardZ;
            rightZ = -forwardX;
            forwardSpeed = drift.forward;
            lateralSpeed = drift.side;
            state.drifting = drift.spinning || Math.abs(lateralSpeed) > forwardSpeed * .14;
            if (drift.spinning) {
                state.handlingMode = GroundHandlingMode.SPIN;
            } else if (spinning) {
                // Natural spin exit: enter DRIFT recovery so the slide settles smoothly.
                state.handlingMode = GroundHandlingMode.DRIFT;
                state.driftCarryover = true;
            } else {
                state.handlingMode = GroundHandlingMode.DRIFT;
            }
        } else if (rolling) {
            if (launchRequest) {
                yawRateDeg = -state.smoothedSteer
                        * Math.min(120, config.turnRateMax() * config.driftYawGain())
                        * (.35 + .65 * state.launchCharge);
                wheels.advance(state.yaw, 0, resolved.frontX(), resolved.frontZ(), yawRateDeg);
            } else {
                double maxRate = config.turnRateMax() * highSpeedFactor
                        * Math.min(1, surfaceGripMultiplier);
                yawRateDeg = wheels.roll(state.yaw, forwardSpeed / 20, -state.wheelSteerDeg,
                        config.wheelbase(), resolved.rearX(), resolved.rearZ(), maxRate);
            }
            state.yaw = wheels.yaw;
            // The wheel solver owns the Ackermann pose exactly; the separate differential yaw
            // moment is reserved for non-geometric modes so wheel-steering radius stays pure.
            state.yaw = wrapDegrees((float) (state.yaw
                    + handlingYawRateDeg * SECONDS_PER_TICK));
            lateralSpeed = 0;
        } else {
            state.yaw = wrapDegrees((float) (state.yaw + yawRateDeg * SECONDS_PER_TICK));
        }

        feedback.finishMotion(drift.spinning, spinning ? drift.rate : yawRateDeg);
        internalFeedback.finishMotion(drift.spinning, spinning ? drift.rate : yawRateDeg);
        state.velocityX = rolling ? wheels.vx
                : (forwardX * forwardSpeed + rightX * lateralSpeed) / TICKS_PER_SECOND;
        state.velocityZ = rolling ? wheels.vz
                : (forwardZ * forwardSpeed + rightZ * lateralSpeed) / TICKS_PER_SECOND;
        this.forwardSpeed = forwardSpeed;
        this.lateralSpeed = lateralSpeed;
        this.yawRateDeg = yawRateDeg;
        this.driveOverspeed = driveOverspeed;
        this.rolling = rolling;
        this.dynamic = dynamicThisTick;
    }

    private static void solveFeedback(WheelFeedback target, DriveForces forces, DriveLayout layout,
                                      double speed, double brake, boolean hand, boolean launch,
                                      boolean spin, GroundPhysicsConfig config, double lateral,
                                      double omega, double rack) {
        target.solveContacts(forces, layout, speed, brake, hand, launch, spin, config,
                lateral, omega, rack);
    }

    /** Applies the horizontal displacement for the tick after terrain contact has run. */
    void integratePosition(GroundPhysicsState state) {
        double previousX = state.x;
        double previousZ = state.z;
        state.x += rolling ? wheels.dx
                : dynamic ? wheels.dx + (state.velocityX - wheels.dx) * drift.blend : state.velocityX;
        state.z += rolling ? wheels.dz
                : dynamic ? wheels.dz + (state.velocityZ - wheels.dz) * drift.blend : state.velocityZ;
        state.lastTickDistanceMoved = Math.hypot(state.x - previousX, state.z - previousZ);
    }

    static double surfaceGripMultiplier(GroundPhysicsConfig config, float surfaceFriction) {
        double slipFactor = clamp((surfaceFriction - 0.6f) / 0.4f, 0f, 1f);
        double multiplier = 1.0 - slipFactor * config.surfaceFrictionSensitivity()
                * (1.0 - config.grip() * 0.65);
        return clamp(multiplier, 0.15, 1.0);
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

    private static float wrapDegrees(float value) {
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
