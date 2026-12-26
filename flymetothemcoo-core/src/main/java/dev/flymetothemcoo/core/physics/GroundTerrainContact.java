package dev.flymetothemcoo.core.physics;

import java.util.Arrays;
import java.util.List;

/**
 * Terrain contact and body dynamics: one per-tick filtered four-wheel frame, support-height
 * resolution, ground snapping/falling/step arc, step-top snap, terrain attitude and suspension
 * coordination plus wheel spin / dynamic body pitch-roll filters.
 *
 * <p>Stage 2 deduplication: the original solver sanitized and sorted the four wheel heights three
 * times per tick (support height, attitude, suspension). All three only depend on the immutable
 * {@link GroundTerrainSample} and the configured step height, so a single reusable
 * {@link GroundContactFrame} is built at the start of {@link #updateGroundContact} and reused. The
 * sanitized values, comparisons and arithmetic are unchanged.</p>
 */
final class GroundTerrainContact {
    private static final float SECONDS_PER_TICK = 0.05f;
    private static final float GRAVITY_PER_TICK = 0.08f;
    private static final float MAX_FALL_SPEED = 1.2f;
    private static final float GROUND_SNAP_MARGIN = 0.08f;
    /**
     * Strict vertical tolerance for snapping feet onto a sampled support surface. It must stay
     * below both a half slab (0.5) and a snow layer (0.125): with {@code stepHeight = 0} the most
     * the body may ever rise from a terrain sample is this margin (0.03), so a no-step vehicle
     * can never "climb" a 0.5 curb through the contact path.
     */
    private static final float CLIMB_MARGIN = 0.03f;
    private static final float MAX_BODY_PITCH_DEG = 6.0f;
    private static final float MAX_BODY_ROLL_DEG = 8.0f;

    private final GroundSuspensionDynamics suspension;

    GroundTerrainContact(GroundSuspensionDynamics suspension) {
        this.suspension = suspension;
    }

    GroundSuspensionDynamics suspension() {
        return suspension;
    }

    void updateGroundContact(GroundPhysicsState state, GroundResolvedConfig resolved,
                             GroundTerrainSample sample, double maxAltitudeY) {
        GroundPhysicsConfig config = resolved.raw();
        prepareContactFrame(state, resolved, sample);
        double previousY = state.y;
        double supportY = resolveSupportHeight(state, resolved, sample);
        if (!Double.isFinite(supportY)) {
            supportY = state.y;
        }
        double heightAboveSupport = state.y - supportY;
        if (Double.isFinite(state.stepClimbTargetY)) {
            double rise = Math.min(config.climbSpeed(),
                    Math.max(0.0, state.stepClimbTargetY - state.y));
            state.y += rise;
            state.velocityY = 0.0;
            state.onGround = true;
            if (Math.abs(state.y - state.stepClimbTargetY) <= 1.0E-4) {
                state.y = state.stepClimbTargetY;
                state.stepClimbTargetY = Double.NaN;
            }
        } else if (heightAboveSupport > GROUND_SNAP_MARGIN) {
            state.onGround = false;
            state.velocityY = Math.max(state.velocityY - GRAVITY_PER_TICK, -MAX_FALL_SPEED);
            state.y += state.velocityY;
            if (state.y <= supportY) {
                state.y = supportY;
                state.velocityY = 0.0;
                state.onGround = true;
            }
        } else if (heightAboveSupport < -(config.stepHeight() + CLIMB_MARGIN)) {
            // The sampled "support" is above the feet by more than the vehicle may ever climb:
            // this is a wall top or high ledge, not a floor. Never pull the body upward onto it;
            // the old code did so unconditionally because y < supportY made the landing branch
            // always true, teleporting a 0.5-step car straight onto a 1.0 (or 10.0) block wall.
            // The horizontal sweep owns keeping the body outside the obstacle.
            state.onGround = true;
            state.velocityY = 0.0;
        } else {
            state.onGround = true;
            state.velocityY = 0.0;
            double delta = supportY - state.y;
            if (Math.abs(delta) <= 1.0E-4) {
                state.y = supportY;
            } else if (delta > 0.0) {
                // A verified step (rise within stepHeight + resolution margin) is authoritative in
                // this same tick, exactly like vanilla Entity#move. Client Y interpolation keeps
                // the visual hull smooth while the server body immediately leaves the side box.
                state.y = delta <= config.stepHeight() + CLIMB_MARGIN
                        ? supportY
                        : GroundStepResolver.smoothStepArc(state.y, supportY, config.climbSpeed());
            } else {
                double move = Math.max(-config.climbSpeed(), delta * 0.6);
                state.y += move;
                if (Math.abs(supportY - state.y) <= 1.0E-3) {
                    state.y = supportY;
                }
            }
        }
        if (Double.isFinite(maxAltitudeY) && state.y > maxAltitudeY) {
            state.y = maxAltitudeY;
            state.velocityY = Math.min(state.velocityY, 0.0);
        }
        suspension.applyVerticalImpulse(state.y - previousY);
    }

    void snapToStepTop(GroundPhysicsState state, double targetY) {
        if (Double.isFinite(targetY) && targetY > state.y) {
            double rise = targetY - state.y;
            state.y = targetY;
            state.velocityY = 0.0;
            state.onGround = true;
            state.stepClimbTargetY = Double.NaN;
            suspension.applyVerticalImpulse(rise);
        }
    }

    private void prepareContactFrame(GroundPhysicsState state, GroundResolvedConfig resolved,
                                     GroundTerrainSample sample) {
        GroundContactFrame frame = state.contactFrame;
        if (!sample.hasFourWheelHeights()) {
            frame.clear();
            return;
        }
        double[] heights = state.wheelHeights;
        double[] sorted = state.wheelHeightsSorted;
        heights[0] = sample.flHeight();
        heights[1] = sample.frHeight();
        heights[2] = sample.rlHeight();
        heights[3] = sample.rrHeight();
        System.arraycopy(heights, 0, sorted, 0, 4);
        Arrays.sort(sorted);
        // Reference support is the upper middle wheel, not the mean of the two middles. With a
        // wall column reporting NO_SUPPORT (-64) beside two flat wheels (0,0) the mean would be
        // -32 and would then classify the real ground wheels as outliers too, pulling the whole
        // vehicle underground. The upper middle stays on the ground majority in that case and
        // still keeps a genuine axle pair on a climbable step.
        double median = sorted[2];
        // Only wheel heights within the configured step (plus the strict tolerance) may ever
        // influence the support pose; anything taller is a wall and is flattened to the median so
        // it cannot pitch the nose up or feed an upward snap.
        double threshold = resolved.raw().stepHeight() + CLIMB_MARGIN;
        for (int index = 0; index < 4; index++) {
            if (Math.abs(heights[index] - median) > threshold) {
                heights[index] = median;
            }
        }
        // Keep a sorted copy of the sanitized frame for the median-based support fallback.
        System.arraycopy(heights, 0, sorted, 0, 4);
        Arrays.sort(sorted);
        frame.markFourWheel();
    }

    /**
     * Support surface used by the authoritative feet.
     *
     * <p>Averaging the four wheels can never lift the body onto a step: with only the front axle
     * on the block the mean is a quarter of the step, so the body keeps intersecting the side of
     * the block and the swept resolver reports {@code OVERLAPPING} instead of {@code BLOCKED} —
     * the step resolver is then never reached and the vehicle grinds into the wall. The highest
     * wheel is therefore authoritative whenever its rise stays inside the configured
     * {@code stepHeight} (plus the resolution margin); otherwise the median of the four wheels is
     * used, so a single wheel brushing a wall taller than the vehicle can climb is not mistaken
     * for ground.</p>
     */
    private double resolveSupportHeight(GroundPhysicsState state, GroundResolvedConfig resolved,
                                        GroundTerrainSample sample) {
        if (!sample.hasFourWheelHeights()) {
            return sample.flHeight();
        }
        double[] heights = state.wheelHeights;
        double highest = heights[0];
        for (int index = 1; index < heights.length; index++) {
            highest = Math.max(highest, heights[index]);
        }
        double riseLimit = resolved.raw().stepHeight() + CLIMB_MARGIN;
        if (highest - state.y <= riseLimit) {
            return highest;
        }
        // Lower middle value, not the mean of the two middles: an axle pair on the step must
        // never raise the body by half a step while the other pair is still on the ground.
        double lowestMiddle = state.wheelHeightsSorted[1];
        if (lowestMiddle - state.y > riseLimit) {
            // Even the most conservative wheel is above the allowed climb: there is no usable
            // support surface under this body (all sampled columns are wall tops). Returning the
            // feet height keeps updateGroundContact from lifting the vehicle at all.
            return state.y;
        }
        return lowestMiddle;
    }

    void updateAttitude(GroundPhysicsState state, GroundResolvedConfig resolved,
                        GroundTerrainSample sample) {
        GroundPhysicsConfig config = resolved.raw();
        float terrainPitchTarget = 0f;
        float terrainRollTarget = 0f;
        if (state.onGround && sample.hasFourWheelHeights()) {
            double[] heights = state.wheelHeights;
            double front = (heights[0] + heights[1]) * 0.5;
            double rear = (heights[2] + heights[3]) * 0.5;
            double left = (heights[0] + heights[2]) * 0.5;
            double right = (heights[1] + heights[3]) * 0.5;
            terrainPitchTarget = (float) -Math.toDegrees(
                    Math.atan2(front - rear, config.wheelbase()));
            terrainRollTarget = (float) Math.toDegrees(
                    Math.atan2(right - left, config.trackWidth()));
        }
        // P6-14: a critically damped attitude spring replaces the old 7°/tick linear approach.
        // OFFROAD follows the terrain over several ticks instead of snapping the chassis on every
        // block edge; RACE is stiff enough to track almost immediately. The same 7°/tick hard cap
        // remains inside the spring as a safety limit.
        suspension.updateAttitude(terrainPitchTarget, terrainRollTarget,
                config.maxPitchDeg(), config.maxRollDeg());
        state.terrainPitchDeg = suspension.pitchDeg();
        state.terrainRollDeg = suspension.rollDeg();
        state.pitch = clamp(state.terrainPitchDeg + state.bodyPitchDynDeg,
                -config.maxPitchDeg(), config.maxPitchDeg());
        state.roll = clamp(state.terrainRollDeg + state.bodyRollDynDeg,
                -config.maxRollDeg(), config.maxRollDeg());
    }

    void updateSuspension(GroundPhysicsState state, GroundResolvedConfig resolved,
                          GroundTerrainSample sample) {
        GroundPhysicsConfig config = resolved.raw();
        List<GroundPhysicsConfig.WheelPosition> wheels = config.wheelPositions();
        if (!sample.hasFourWheelHeights()) {
            suspension.relaxWheels();
        } else {
            double[] heights = state.wheelHeights;
            if (!suspension.isSeeded()) {
                suspension.seed(heights, state.y, wheels);
            }
            suspension.updateWheels(heights, state.y, wheels);
        }
        state.suspensionFl = (float) suspension.offset(0);
        state.suspensionFr = (float) suspension.offset(1);
        state.suspensionRl = (float) suspension.offset(2);
        state.suspensionRr = (float) suspension.offset(3);
    }

    void updateWheelAndBodyDynamics(GroundPhysicsState state, GroundResolvedConfig resolved,
                                    double forwardSpeed, double yawRateDeg,
                                    double surfaceGripMultiplier, double driveOverspeed) {
        GroundPhysicsConfig config = resolved.raw();
        GroundEffectiveTuning effective = resolved.effective();
        double wheelDistance = (driveOverspeed > 0
                ? Math.max(0, forwardSpeed) + driveOverspeed : forwardSpeed)
                * SECONDS_PER_TICK;
        state.wheelSpinDeg += (float) (wheelDistance
                / (2.0 * Math.PI * config.wheelRadius()) * 360.0);
        if (surfaceGripMultiplier < 0.8 && Math.abs(forwardSpeed) > 1.0) {
            state.wheelSpinDeg += (float) (Math.signum(forwardSpeed)
                    * (1.0 - surfaceGripMultiplier) * 120.0 * SECONDS_PER_TICK);
        }

        double longitudinalAcceleration = (forwardSpeed - state.lastForwardSpeedMps)
                / SECONDS_PER_TICK;
        state.lastForwardSpeedMps = forwardSpeed;
        double lateralAcceleration = Math.toRadians(yawRateDeg) * forwardSpeed;
        float bodyPitchTarget = clamp((float) (-longitudinalAcceleration
                * config.bodyPitchFactor() * 0.45), -MAX_BODY_PITCH_DEG, MAX_BODY_PITCH_DEG);
        float bodyRollTarget = clamp((float) (lateralAcceleration
                * config.bodyRollFactor() * 0.35), -MAX_BODY_ROLL_DEG, MAX_BODY_ROLL_DEG);
        // Softer profiles let the load transfer settle over more ticks; RACE stays tight.
        float bodyAlpha = 0.12f + 0.18f * config.suspensionStiffness()
                * effective.springAverageScale();
        state.bodyPitchDynDeg += (bodyPitchTarget - state.bodyPitchDynDeg) * bodyAlpha;
        state.bodyRollDynDeg += (bodyRollTarget - state.bodyRollDynDeg) * bodyAlpha;
    }

    private static float clamp(float value, float min, float max) {
        if (!Float.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }
}
