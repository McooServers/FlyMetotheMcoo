package dev.flymetothemcoo.core.physics;

/** Arcade axle model. Local +X is left, positive yaw turns right. Speeds in m/s. */
final class DriftDynamics {
    private static final double SPIN_ANGLE = Math.toRadians(78);
    private static final double MIN_SPIN_SPEED = 8.0;
    double blend;
    double forward, side, rate;
    boolean spinning;
    private double release, reversal, previousSteer;
    private final AxleGrip axles = new AxleGrip();

    void reset() {
        spinning = false;
        rate = release = blend = reversal = previousSteer = 0;
        forward = side = 0;
    }

    /** Integrate one 20 Hz spin step. Local X points left; yaw rate is degrees/s. */
    void stepSpin(GroundPhysicsConfig c, DriveForces forces, WheelFeedback tyres,
                  double longitudinal, double lateral, double angle, double grip, double brake) {
        double dt = .05;
        double rack = Math.toRadians(angle);
        double thrust = 0, traverse = 0, moment = 0;
        for (int i = 0; i < 4; i++) {
            if (!tyres.grounded(i) || !tyres.driven(i) || tyres.locked(i)) continue;
            // Slip costs efficiency, but a spinning tyre still pushes against the road.
            double force = Math.max(0, forces.delivered(i)) * (1 - .25 * Math.max(0, tyres.slip(i)));
            double along = i < 2 ? force * Math.cos(rack) : force;
            thrust += along;
            if (i < 2) traverse += force * Math.sin(rack);
            moment += along * c.wheelPositions().get(i).x();
        }
        double limit = c.turnRateMax();
        double turn = Math.clamp(-Math.toDegrees(longitudinal * Math.tan(rack) / c.wheelbase()), -limit, limit);
        double steering = turn * tyres.frontAuthority();
        double target = steering + Math.clamp(moment * 14, -40, 40);
        double response = (1.4 + 3 * Math.abs(angle / WheelMotion.FULL_LOCK)) * Math.max(.15, grip);
        rate += (target - rate) * (1 - Math.exp(-dt * (response + brake * .04)));

        // Rotate the incoming world velocity into the new body frame exactly once.
        // Lateral force at the front contact turns the path even with no throttle.
        // Cap the path rotation by available lateral acceleration; it does no work.
        double maxPathRate = Math.toDegrees(9.81 * grip / Math.max(1, Math.hypot(longitudinal, lateral)));
        double pathRate = Math.clamp(steering, -maxPathRate, maxPathRate);
        double delta = Math.toRadians((rate - pathRate) * dt), cos = Math.cos(delta), sin = Math.sin(delta);
        forward = longitudinal * cos - lateral * sin;
        side = longitudinal * sin + lateral * cos;
        double speed = Math.hypot(forward, side);
        double scrub = 9.81 * Math.max(.15, grip);
        if (thrust > 0) {
            // Scrub opposes lateral sliding. Applying a full g against longitudinal
            // motion here would erase each small engine impulse near zero speed.
            side -= Math.copySign(Math.min(Math.abs(side), scrub * dt), side);
            // The rolling axle resists backwards travel while the driven wheels
            // turn forwards. The drag impulse cannot carry the car through zero.
            double resistance = forward < 0 ? Math.min(.45 * -forward, scrub * .55) : -.08 * forward;
            forward += (thrust + resistance) * dt;
            side += traverse * dt;
            double cap = Math.min(1, c.maxForwardSpeed() / Math.max(.01, Math.hypot(forward, side)));
            forward *= cap;
            side *= cap;
        } else {
            double drag = forward > 0 && tyres.valid() ? Math.min(scrub,
                    c.engineBraking() + c.rollingResistance() * 9.81 + Math.abs(side)) : scrub;
            double remaining = Math.max(0, speed - (drag + brake) * dt);
            double scale = remaining < .1 ? 0 : remaining / speed;
            forward *= scale;
            side *= scale;
            if (scale == 0) rate = 0;
        }
        // A recovered rolling car should hand back to the normal solver while it
        // is still moving. TCS need not cut torque all the way to zero.
        if (tyres.maxOverspeed() < .1 && Math.abs(side) < .35 && Math.abs(rate - target) < 5) {
            spinning = false;
            release = reversal = previousSteer = 0;
        }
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
