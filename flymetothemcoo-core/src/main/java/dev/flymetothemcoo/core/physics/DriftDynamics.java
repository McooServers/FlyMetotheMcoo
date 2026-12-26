package dev.flymetothemcoo.core.physics;

/**
 * Arcade axle model for the DRIFT/SPIN handling states. Speeds are in m/s and {@link #rate} is
 * in degrees/s.
 *
 * <p><b>Local axis sign convention (no calculation changes):</b> authored
 * {@link GroundPhysicsConfig.WheelPosition} coordinates use {@code +X = vehicle right} and
 * {@code +Z = forward} (canonical wheel order FL, FR, RL, RR). This model's velocity basis
 * {@code (forward, side)} has {@code +X = vehicle left} and {@code +Z = forward}:
 * {@link #stepSpin} flips pack X via {@code x = -patch.x()}, so {@code side} is positive toward
 * local +X (left). Positive yaw rate / {@code omega} turns right (clockwise from above),
 * matching the solver's {@code yaw += rate * dt}. {@link WheelFeedback#solveContacts} consumes
 * the pack X value directly ({@code rolling -= omega * patch.x()}) with the same positive-right
 * omega. The sign flip is therefore confined to this class and never changes the meaning of
 * authored wheel positions.</p>
 */
final class DriftDynamics {
    private static final double SPIN_ANGLE = Math.toRadians(78);
    private static final double MIN_SPIN_SPEED = 8.0;
    /**
     * Sustained oversteer beyond {@code SPIN_ANGLE} required before locking into SPIN. Short
     * handbrake drifts and immediate countersteer stay in DRIFT instead of latching a spin.
     */
    private static final double SPIN_ONSET_SECONDS = 0.85;
    /** Slip-angle ceiling when SPIN is not allowed on this tick. */
    private static final double NON_SPIN_BETA_LIMIT = 1.12;
    /** Released slides above this slip angle unwind at a bounded rate instead of snapping. */
    private static final double RELEASED_BETA_SMOOTH_LIMIT = 0.15;
    /** Maximum slip-angle unwind rate (rad/s) while a released slide settles. */
    private static final double RELEASED_BETA_UNWIND_RATE = 0.8;
    double blend;
    double forward, side, rate, spinYawRate, lateralAcceleration;
    boolean spinning;
    private double release, reversal, previousSteer, spinOnset;
    private final AxleGrip axles = new AxleGrip();

    void reset() {
        spinning = false;
        rate = spinYawRate = lateralAcceleration = release = blend = reversal = previousSteer = 0;
        spinOnset = 0;
        forward = side = 0;
    }

    /** Integrate one 20 Hz spin step. Local X points left; yaw rate is degrees/s. */
    void stepSpin(GroundPhysicsConfig c, DriveForces forces, WheelFeedback tyres,
                  double longitudinal, double lateral, double angle, double grip, double brake) {
        stepSpin(c, forces, tyres, longitudinal, lateral, angle, grip, brake, tyres.valid());
    }

    /**
     * Stage 3 explicit-LOD spin integration: the full four-patch model runs whenever four-wheel
     * terrain samples are available (regardless of whether a drivetrain was authored), while a
     * single-point sample takes the lightweight inertial-slide fallback.
     */
    void stepSpin(GroundPhysicsConfig c, DriveForces forces, WheelFeedback tyres,
                  double longitudinal, double lateral, double angle, double grip, double brake,
                  boolean fourWheelContactModel) {
        double omega = Math.toRadians(rate);
        forward = longitudinal;
        side = lateral;
        boolean fullContactModel = fourWheelContactModel && tyres.valid();
        if (!fullContactModel) {
            // Single-point LOD fallback: keep the inertial slide to rest.
            double speed = Math.hypot(forward, side);
            double loss = (9.81 * Math.max(.15, grip) + brake) * .05;
            double remaining = Math.max(0, speed - loss);
            double scale = remaining < .1 ? 0 : remaining / speed;
            omega *= scale;
            rotateVelocity(omega * .05, forward * scale, side * scale);
        } else {
            double rack = Math.toRadians(angle);
            double cos = Math.cos(rack), sin = Math.sin(rack);
            // DriveForces is already divided by mass. Approximate Izz/m using a
            // uniform body, with a contact footprint floor for short visual footprints.
            double inertia = Math.max((c.wheelbase() * c.wheelbase() + c.trackWidth() * c.trackWidth()) * .225,
                    (c.bodyLength() * c.bodyLength() + c.trackWidth() * c.trackWidth()) / 12);
            double centre = centreZ(c);
            double dt = 1.0 / 80;
            double rotation = 0;
            for (int sub = 0; sub < 4; sub++) {
                double thrust = 0, traverse = 0, moment = 0;
                for (int i = 0; i < 4; i++) {
                    if (!tyres.grounded(i)) continue;
                    var patch = c.wheelPositions().get(i);
                    // Pack X points right. In this velocity basis X points left.
                    double x = -patch.x(), z = patch.z() - centre;
                    double u = forward + omega * x, v = side - omega * z;
                    double cs = i < 2 ? cos : 1, sn = i < 2 ? sin : 0;
                    double rolling = u * cs + v * sn, sliding = v * cs - u * sn;
                    // Reserve part of the patch budget for dissipative yaw scrub.
                    // Scale rolling resistance with rotational speed (reference 1 m/s).
                    double radius = Math.hypot(x, z);
                    double budget = forces.capacity(i);
                    // A zero or non-finite budget must not divide into the scrub/drive
                    // ratios; skip the patch instead of poisoning the whole step with NaN.
                    if (budget <= 0 || !Double.isFinite(budget)) continue;
                    // A driven tyre regains lateral reserve as its rim speed matches
                    // the ground. Keep sliding grip at large angles and under lock.
                    if (tyres.driven(i) && !tyres.locked(i)) {
                        double rollingGrip = Math.max(0, c.grip() / c.driftGrip() - 1);
                        double recovery = Math.max(0, 1 - Math.abs(tyres.slip(i)) / .4)
                                * Math.max(0, 1 - Math.abs(sliding) / (.5 + .55 * Math.abs(rolling)));
                        budget *= 1 + rollingGrip * recovery;
                    }
                    double scrub = Math.min(budget * .2, Math.abs(omega) * radius * c.rollingResistance() * 9.81 * .25);
                    double capacity = budget - scrub;
                    double drive = Math.max(0, forces.delivered(i)) * (capacity / budget);
                    double along, across;
                    if (tyres.locked(i)) {
                        double scale = -capacity / Math.max(.5, Math.hypot(rolling, sliding));
                        along = rolling * scale;
                        across = sliding * scale;
                    } else {
                        // Absolute rolling speed keeps lateral friction opposed to slip
                        // through broadside, including when a front wheel rolls backwards.
                        along = drive * (1 - .25 * Math.max(0, tyres.slip(i)));
                        along -= Math.clamp(rolling / .5, -1, 1) * brake * (i < 2 ? .3 : .2);
                        along = Math.clamp(along, -capacity, capacity);
                        double available = Math.sqrt(Math.max(0, capacity * capacity - along * along));
                        across = -available * Math.tanh(sliding / (.5 + .2 * Math.abs(rolling)));
                    }
                    double f = along * cs - across * sn, l = along * sn + across * cs;
                    thrust += f;
                    traverse += l;
                    moment += x * f - z * l;
                    moment -= Math.copySign(scrub * radius, omega);
                }
                lateralAcceleration = traverse;
                omega += moment * dt / inertia;
                rotation += omega * dt;
                rotateVelocity(omega * dt, forward + thrust * dt, side + traverse * dt);
            }
            // The solver advances heading once, using the mean rate for this tick.
            spinYawRate = Math.toDegrees(rotation * 20);
            double speed = Math.hypot(forward, side);
            double drag = forces.acceleration() > 0 ? .08 * speed
                    : c.engineBraking() + c.rollingResistance() * 9.81;
            double remaining = Math.min(c.maxForwardSpeed(), Math.max(0, speed - drag * .05));
            double scale = speed == 0 ? 0 : remaining / speed;
            forward *= scale;
            side *= scale;
        }
        rate = Math.toDegrees(omega);
        if (!fullContactModel) {
            spinYawRate = rate;
            lateralAcceleration = 0;
        }
        // Permit a small rolling slip under traction control while moving.
        if (tyres.maxOverspeed() < Math.max(.1, forward * .05) && Math.abs(side) < .35 && Math.abs(rate) < 5
                && forward >= -.1) {
            spinning = false;
            lateralAcceleration = 0;
            release = reversal = previousSteer = 0;
            spinOnset = 0;
        }
        blend = 1;
    }

    // The load model assumes an even static axle split. Wheel positions are
    // model-relative, so use the axle midpoint as the matching mass centre.
    static double centreZ(GroundPhysicsConfig c) {
        var p = c.wheelPositions();
        return (p.get(0).z() + p.get(1).z() + p.get(2).z() + p.get(3).z()) * .25;
    }

    private void rotateVelocity(double delta, double u, double v) {
        double cos = Math.cos(delta), sin = Math.sin(delta);
        forward = u * cos - v * sin;
        side = u * sin + v * cos;
    }

    /** True while the rear axle still carries real sideways momentum worth carrying over. */
    boolean hasResidualSlide() {
        return Math.abs(side) > .35 || Math.abs(rate) > .5 || release > .05;
    }

    /**
     * True once a released slide has settled into the chassis. Countersteer keeps the axle
     * unloaded on purpose, so it counts as an active drift rather than a recovery.
     */
    boolean hasRecovered(double lateral, double speed, double steer) {
        double beta = Math.atan2(lateral, Math.max(.5, Math.abs(speed)));
        boolean counter = steer * beta > .012;
        return !counter && Math.abs(lateral) <= .35
                && Math.abs(Math.toDegrees(beta)) < 2
                && release < .05 && blend < .08;
    }

    void step(GroundPhysicsConfig c, double speed, double lateral, double angle, double drive,
              boolean handbrake, double frontSurface, double rearSurface, double speedFactor,
              double footDecel, double handDecel) {
        step(c, speed, lateral, angle, drive, handbrake, frontSurface, rearSurface, speedFactor,
                footDecel, handDecel, false);
    }

    /**
     * @param released true when the handbrake has been released but the solver still carries the
     *                 slide; grip then rebuilds faster than a still-linked drift.
     */
    void step(GroundPhysicsConfig c, double speed, double lateral, double angle, double drive,
              boolean handbrake, double frontSurface, double rearSurface, double speedFactor,
              double footDecel, double handDecel, boolean released) {
        step(c, speed, lateral, angle, drive, handbrake, frontSurface, rearSurface,
                speedFactor, footDecel, handDecel, released, false);
    }

    void step(GroundPhysicsConfig c, double speed, double lateral, double angle, double drive,
              boolean handbrake, double frontSurface, double rearSurface, double speedFactor,
              double footDecel, double handDecel, boolean released, boolean allowSpin) {
        step(c, speed, lateral, angle, drive, handbrake, frontSurface, rearSurface, speedFactor,
                footDecel, handDecel, released, allowSpin, 1);
    }

    void step(GroundPhysicsConfig c, double speed, double lateral, double angle, double drive,
              boolean handbrake, double frontSurface, double rearSurface, double speedFactor,
              double footDecel, double handDecel, boolean released, boolean allowSpin, double steeringScale) {
        double limit = c.turnRateMax() * speedFactor;
        double steer = angle / WheelMotion.FULL_LOCK;
        double roadGrip = c.grip() * 1.18;
        double frontGrip = roadGrip * frontSurface;
        double rearGrip = c.driftGrip() * rearSurface;
        double axle = c.wheelbase() * .5;
        double beta = Math.atan2(lateral, speed);
        // Briefly resist a second slide on rapid steering reversal. Preserve the initial catch.
        if (handbrake) reversal = 0;
        else if (steer * previousSteer < 0) reversal = Math.min(1, Math.abs(steer - previousSteer) * 1.6);
        else reversal *= .84;
        previousSteer = steer;
        // Cap the full-lock rate before scaling by steering input. Otherwise even a
        // small stick movement reaches the yaw limit at highway speeds.
        double fullLock = Math.tan(Math.toRadians(WheelMotion.FULL_LOCK));
        double travel = Math.tan(Math.toRadians(angle)) / fullLock;
        double lockRate = speed * fullLock / c.wheelbase();
        double moving = Math.clamp(speed / 10, 0, 1);
        travel *= 1 + .55 * moving * (1 - Math.abs(travel));
        double requestedYaw = -travel * Math.min(lockRate, Math.toRadians(limit));
        double intent = Math.clamp((Math.abs(steer) - .34) / .46, 0, 1);
        intent *= intent * (3 - 2 * intent);
        double fullResponse = Math.clamp(-travel * lockRate, -Math.toRadians(limit), Math.toRadians(limit));
        requestedYaw += (fullResponse - requestedYaw) * intent;
        // Apply lock after the speed cap, otherwise even a partially locked axle can
        // saturate the high-speed yaw command and mask the loss of steering.
        requestedYaw *= steeringScale;
        double demand = speed * Math.abs(requestedYaw);
        axles.resolve(frontGrip, roadGrip * rearSurface, drive * c.acceleration(),
                footDecel, handbrake ? handDecel : 0);
        double frontResponse = axles.frontResponse(demand);
        double rearSlip = axles.rearSlip(demand * frontResponse);
        // The lateral demand is v² / radius. Scale the transition by available axle load.
        double utilization = demand / (9.81 * Math.max(.05, roadGrip * rearSurface));
        double weight = utilization * utilization;
        double cornering = weight / (1 + weight);
        double tractionUse = Math.min(1, drive * c.acceleration() / Math.max(.1, 4.905 * roadGrip * rearSurface));
        // Rolling front wheels still steer on lift-off. Keep the friction circle for
        // rear breakaway, but don't require a powered slide to reach normal turn-in.
        double rollingResponse = handbrake || released ? 0 : Math.min(1, frontGrip);
        double target = handbrake ? 1 : rearSlip * cornering * (.45 + .55 * tractionUse);
        // A sliding rear axle cannot regain all its grip just because the rack is centered.
        double slide = Math.clamp((Math.abs(beta) - .06) / .26, 0, 1);
        if (!handbrake) {
            target *= Math.max(slide, intent);
        }
        blend = handbrake ? 1 : Math.max(slide, Math.max(release, cornering));
        // With the rear axle saturated, a small steering correction still has little
        // lateral energy. Keep the car tracking until a sustained turn builds load.
        double cornerLoad = Math.clamp(demand / (9.81 * Math.max(.15, frontGrip)), 0, 1);
        double stability = handbrake ? 0 : (1 - slide) * (1 - cornerLoad
                * Math.min(1, Math.abs(steer) * 2.5) * (.5 + .5 * tractionUse));
        target *= 1 - stability;
        boolean counter = steer * beta > .012;
        // A released handbrake rebuilds grip in roughly half a second; a still-requested drift
        // keeps the original slower recovery so a flick can stay linked.
        double recovery = released
                ? (counter ? 5.0 : 6.0 / (1 + .5 * slide))
                : (counter ? 3.5 : 2.5 / (1 + 2 * slide));
        recovery *= Math.sqrt(rearSurface);
        double dt = 1.0 / 80;
        // Unwinding the rack must not zero the angular velocity as lateral demand falls.
        double previous = Math.toRadians(rate);
        boolean unwind = !counter && !handbrake && previous * requestedYaw >= 0
                && Math.abs(requestedYaw) < Math.abs(previous);
        double carry = unwind ? Math.max(blend, moving) : blend;
        double omega = previous * carry + requestedYaw * (1 - carry);
        double sum = 0;
        double magnitude = Math.min(c.maxForwardSpeed(), Math.hypot(speed, lateral));
        // A parking turn, launch or reversing manoeuvre cannot start a spin.
        boolean committed = allowSpin && !released && !counter && magnitude > MIN_SPIN_SPEED
                && (handbrake || drive > .55) && speed > 0;
        double powerSlide = committed ? Math.clamp((Math.abs(beta) - .45) / .4, 0, 1)
                * Math.clamp((magnitude - MIN_SPIN_SPEED) / 5, 0, 1)
                * Math.clamp((roadGrip * rearSurface - rearGrip) / .45, 0, 1) : 0;
        target = Math.max(target, powerSlide);
        for (int i = 0; i < 4; i++) {
            release += (target - release) * dt * (handbrake ? 55 : target > release ? 18 : recovery);
            double front = Math.atan2(lateral - omega * axle, speed) - Math.toRadians(angle * steeringScale);
            double rear = Math.atan2(lateral + omega * axle, speed);
            double grip = roadGrip * rearSurface * (1 - release) + rearGrip * release;
            double frontForce = -frontGrip * Math.tanh(front * 3);
            double rearForce = -grip * Math.tanh(rear * 3);
            // Front saturation widens the turn. A sliding rear axle still lets the body yaw.
            double responseGrip = frontResponse + (1 - frontResponse) * release * frontSurface;
            double yawTarget = requestedYaw * Math.max(responseGrip, rollingResponse);
            // Axle torque sustains oversteer after the initiating input. Countersteer unloads it.
            yawTarget += (rearForce - frontForce) * release * c.driftYawGain() * .65;
            if (powerSlide > 0) {
                double oversteer = (rearForce - frontForce) * c.driftYawGain() * 1.25
                        - steer * Math.toRadians(limit);
                yawTarget += powerSlide * release * (oversteer - yawTarget);
            }
            if (handbrake) yawTarget *= c.driftYawGain();
            double cap = Math.toRadians(limit * (1 + (handbrake ? .65 : .32) * release));
            double response = handbrake ? 22 : counter ? 16 : 18 - 13 * slide * (1 - Math.abs(steer));
            if (unwind) {
                response = released ? 14 - 4 * moving : Math.min(response, 13 - 5.5 * moving);
            }
            if (steer * beta <= 0 && !handbrake) {
                double buffer = reversal * (1 - slide);
                response *= 1 - .35 * buffer;
                yawTarget *= 1 - .65 * buffer;
            }
            omega += (Math.clamp(yawTarget, -cap, cap) - omega) * dt * response;
            sum += omega;
            double damping = .45 * frontGrip + 7 * grip * (1 - .86 * release);
            damping += 6 * rearSurface * stability;
            if (!counter && (!released || !unwind)) {
                damping *= 1 - .42 * slide * (1 - Math.abs(steer));
            }
            double resistance = powerSlide == 0 ? beta
                    : beta - powerSlide * (beta - Math.clamp(beta, -.85, .85));
            double oldBeta = beta;
            beta += ((omega + (frontForce + rearForce) * .18) * blend - resistance * damping) * dt;
            double bound = !allowSpin ? NON_SPIN_BETA_LIMIT : powerSlide > 0 ? Math.PI / 2
                    : Math.min(Math.PI, Math.max(NON_SPIN_BETA_LIMIT, Math.abs(oldBeta)));
            double previousMagnitude = Math.abs(oldBeta);
            if (released && drive > 0.05 && previousMagnitude > RELEASED_BETA_SMOOTH_LIMIT) {
                // Unwinding a powered released slide must not snap its heading/velocity in one
                // tick: bound both growth and the magnitude decay rate through DRIFT recovery.
                double sign = Math.signum(beta == 0.0 ? oldBeta : beta);
                double minimumMagnitude = Math.max(0.0,
                        previousMagnitude - RELEASED_BETA_UNWIND_RATE * dt);
                double unwound = Math.min(previousMagnitude,
                        Math.max(Math.abs(beta), minimumMagnitude));
                beta = sign * unwound;
            } else {
                beta = Math.clamp(beta, -bound, bound);
            }
            double speedLoss = handbrake ? (drive > .05 ? .03 * rearSurface : .25 * rearSurface) : 0;
            double slipDrag = drive > .05 ? .26 : .32;
            magnitude *= Math.exp(-dt * Math.abs(beta) * (slipDrag + speedLoss));
            speed = magnitude * Math.cos(beta);
            lateral = magnitude * Math.sin(beta);
        }
        boolean highOversteer = powerSlide > 0 && Math.abs(beta) >= SPIN_ANGLE
                && omega * beta > 0;
        if (highOversteer) {
            spinOnset += dt * 4;
            if (spinOnset >= SPIN_ONSET_SECONDS) {
                spinning = true;
                spinOnset = 0;
            }
        } else {
            spinOnset = 0;
        }
        forward = speed;
        side = lateral;
        rate = Math.toDegrees(unwind ? omega : sum / 4);
        if (angle == 0 && Math.abs(side) < .015 && Math.abs(rate) < .15) {
            side = rate = 0;
        }
    }
}
