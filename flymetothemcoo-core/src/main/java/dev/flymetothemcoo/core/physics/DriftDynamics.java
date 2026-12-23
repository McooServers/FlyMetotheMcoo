package dev.flymetothemcoo.core.physics;

/** Arcade axle model. Local +X is left, positive yaw turns right. Speeds in m/s. */
final class DriftDynamics {
    private static final double SPIN_ANGLE = Math.toRadians(78);
    private static final double MIN_SPIN_SPEED = 8.0;
    double blend;
    double forward, side, rate;
    boolean spinning;
    private double rearOverspeed;
    private double release, reversal, previousSteer;
    private final AxleGrip axles = new AxleGrip();

    void reset() {
        spinning = false;
        rearOverspeed = 0;
        rate = release = blend = reversal = previousSteer = 0;
        forward = side = 0;
    }

    // Both rear tyres have already broken traction. Integrate excess rim speed
    // separately from translation using the same effective mass as WheelFeedback.
    double spinRearWheels(boolean connected, double drive, double rearGrip, double brake) {
        if (!connected) return rearOverspeed = 0;
        double resistance = .5 * 9.81 * rearGrip + .4 * brake;
        rearOverspeed = Math.clamp(rearOverspeed + (drive - resistance) / (2 * .015 * 20), 0, 20);
        if (rearOverspeed < .1 && drive <= resistance) rearOverspeed = 0;
        return rearOverspeed;
    }

    // Rotate the body under the world-space momentum. Neither throttle nor
    // steering can inject energy once the spin has started.
    void coastSpin(double longitudinal, double lateral, double grip, double brake) {
        double remaining = Math.max(0, Math.hypot(longitudinal, lateral)
                - .05 * (9.81 * Math.max(.15, grip) + brake));
        if (remaining < .1) {
            if (rearOverspeed > 0) forward = side = rate = 0;
            else reset();
            blend = 1;
            return;
        }
        rate *= Math.exp(-.05 * (1.4 * Math.max(.15, grip) + brake * .04));
        double beta = Math.atan2(lateral, longitudinal) + Math.toRadians(rate * .05);
        forward = remaining * Math.cos(beta);
        side = remaining * Math.sin(beta);
        blend = 1;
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
            double bound = !allowSpin ? 1.12 : powerSlide > 0 ? Math.PI / 2
                    : Math.min(Math.PI, Math.max(1.12, Math.abs(oldBeta)));
            beta = Math.clamp(beta, -bound, bound);
            if (powerSlide > 0 && Math.abs(beta) >= SPIN_ANGLE && omega * beta > 0) spinning = true;
            double speedLoss = handbrake ? (drive > .05 ? .03 * rearSurface : .25 * rearSurface) : 0;
            double slipDrag = drive > .05 ? .26 : .32;
            magnitude *= Math.exp(-dt * Math.abs(beta) * (slipDrag + speedLoss));
            speed = magnitude * Math.cos(beta);
            lateral = magnitude * Math.sin(beta);
        }
        forward = speed;
        side = lateral;
        rate = Math.toDegrees(unwind ? omega : sum / 4);
        if (angle == 0 && Math.abs(side) < .015 && Math.abs(rate) < .15) {
            side = rate = 0;
        }
    }
}
