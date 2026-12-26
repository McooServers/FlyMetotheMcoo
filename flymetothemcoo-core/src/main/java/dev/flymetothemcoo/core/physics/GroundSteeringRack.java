package dev.flymetothemcoo.core.physics;

/**
 * Steering-rack input shaping: deadzone, crisp turn-in curve, release inertia/recentre,
 * bounded countersteer unwind and collision-clipped decay.
 *
 * <p>The rack applies a faster {@link #DRIFT_TURN_IN_POWER}-order turn-in response while
 * physical drift intent is active and the {@link #TURN_IN_BITE_POWER}-order curve otherwise
 * (one shared rack input for every handling mode). Every float operation keeps the exact
 * historical order so {@code GroundSteeringCrispnessTest} and the golden trajectories stay
 * bit-compatible.</p>
 */
final class GroundSteeringRack {
    private static final int TURN_IN_BITE_POWER = 5;
    /** Turn-in curve power for the active drift rack; faster bite than the grip curve. */
    private static final int DRIFT_TURN_IN_POWER = 3;
    private static final float RELEASE_INERTIA_RESPONSE = 0.10f;
    private static final float RELEASE_RESPONSE_GAIN = 1.45f;
    private static final float RELEASE_RESPONSE_MIN = 0.48f;
    private static final float RELEASE_RESPONSE_MAX = 0.80f;
    private static final float UNWIND_RESPONSE_GAIN = 1.45f;
    private static final float UNWIND_STEP_MIN = 0.50f;
    private static final float UNWIND_STEP_MAX = 0.62f;

    private float steerInput;

    /** Deadzone-shaped steering request for this tick (read by the lamp projector). */
    float steerInput() {
        return steerInput;
    }

    void update(GroundPhysicsState state, GroundResolvedConfig resolved,
                VehiclePhysicsInput input, float rawSteer, boolean hasControl, boolean inWater,
                boolean driftAssist) {
        GroundPhysicsConfig config = resolved.raw();
        GroundEffectiveTuning tuning = resolved.effective();
        steerInput = applyDeadzone(rawSteer, config.steeringDeadzone());
        float baseResponse = clamp(config.steeringSmoothing() * tuning.steeringResponseScale(),
                0.01f, 1f);
        float response = baseResponse;
        boolean linearUnwind = false;
        boolean releasing = steerInput == 0f;
        if (hasControl && state.onGround && !inWater && !input.inLava() && !state.reversing) {
            if (driftAssist) {
                response = turnInResponse(baseResponse, DRIFT_TURN_IN_POWER);
            } else if (releasing) {
                response = state.releaseTicks == 0
                        ? RELEASE_INERTIA_RESPONSE : releaseResponse(baseResponse);
            } else if (steerInput * state.smoothedSteer < 0) {
                linearUnwind = true;
            } else {
                response = turnInResponse(baseResponse, TURN_IN_BITE_POWER);
            }
        }
        state.releaseTicks = releasing ? Math.min(state.releaseTicks + 1, 2) : 0;
        if (linearUnwind) {
            float maxStep = clamp(baseResponse * UNWIND_RESPONSE_GAIN,
                    UNWIND_STEP_MIN, UNWIND_STEP_MAX);
            float delta = steerInput - state.smoothedSteer;
            state.smoothedSteer += Math.copySign(Math.min(Math.abs(delta), maxStep), delta);
        } else {
            state.smoothedSteer += (steerInput - state.smoothedSteer) * response;
        }
        if (steerInput == 0 && Math.abs(state.smoothedSteer) < (driftAssist ? .0125f : .001f)) {
            state.smoothedSteer = 0;
        }
        if (state.steeringClipped) {
            state.smoothedSteer *= 0.5f;
            state.steeringClipped = false;
        }
    }

    private static float releaseResponse(float baseResponse) {
        return clamp(baseResponse * RELEASE_RESPONSE_GAIN,
                RELEASE_RESPONSE_MIN, RELEASE_RESPONSE_MAX);
    }

    private static float turnInResponse(float response, int power) {
        float remaining = 1f - clamp(response, 0.01f, 1f);
        float result = 1f;
        for (int i = 0; i < power; i++) {
            result *= remaining;
        }
        return 1f - result;
    }

    private static float applyDeadzone(float steer, float deadzone) {
        float magnitude = Math.abs(steer);
        if (magnitude <= deadzone) {
            return 0f;
        }
        float normalized = (magnitude - deadzone) / Math.max(1.0E-4f, 1f - deadzone);
        return Math.signum(steer) * Math.min(1f, normalized);
    }

    private static float clamp(float value, float min, float max) {
        if (!Float.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }
}
