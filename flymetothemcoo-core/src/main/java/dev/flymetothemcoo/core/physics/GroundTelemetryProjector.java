package dev.flymetothemcoo.core.physics;

/**
 * Turn-signal/hazard lamp state and read-only ground telemetry projection.
 *
 * <p>Lamp state is updated once per tick without allocation; {@link #buildGroundStateSnapshot}
 * allocates its immutable {@link GroundStateSnapshot} only when an external caller asks for
 * {@code groundState()}, never on the {@code step()} hot path.</p>
 */
final class GroundTelemetryProjector {
    private static final float TICKS_PER_SECOND = 20.0f;
    /** A: positive steer is a left turn on this platform; D is negative. */
    private static final float TURN_SIGNAL_DEADZONE = 0.1f;
    /** Eight ticks (0.4 s) of extra lamp-on time after the steering input returns to zero. */
    private static final int TURN_SIGNAL_HOLD_TICKS = 8;
    /** Strictly below 20% durability the ground vehicle automatically blinks both hazards. */
    private static final float HAZARD_HEALTH_RATIO = 0.20f;

    void updateTurnSignal(GroundPhysicsState state, boolean hasControl, float steerInput) {
        if (state.turnSignalTicks > 0) {
            state.turnSignalTicks--;
        } else if (state.turnSignalTicks < 0) {
            state.turnSignalTicks++;
        }
        if (!hasControl) {
            // Unmanned/parked vehicles keep no stale indicator; the hold simply decays to zero.
            return;
        }
        if (steerInput > TURN_SIGNAL_DEADZONE) {
            // GroundControlMapper sends +1 for A, so positive steer is the left indicator.
            state.turnSignalTicks = TURN_SIGNAL_HOLD_TICKS;
        } else if (steerInput < -TURN_SIGNAL_DEADZONE) {
            state.turnSignalTicks = -TURN_SIGNAL_HOLD_TICKS;
        }
    }

    GroundStateSnapshot buildGroundStateSnapshot(GroundPhysicsState state, float maxHealth) {
        double forwardSpeed = (state.velocityX * -Math.sin(Math.toRadians(state.yaw))
                + state.velocityZ * Math.cos(Math.toRadians(state.yaw))) * TICKS_PER_SECOND;
        double rightSpeed = (state.velocityX * Math.cos(Math.toRadians(state.yaw))
                + state.velocityZ * Math.sin(Math.toRadians(state.yaw))) * TICKS_PER_SECOND;
        float driftAngle = (float) Math.toDegrees(Math.atan2(rightSpeed,
                Math.max(0.5, Math.abs(forwardSpeed))));
        return new GroundStateSnapshot(state.wheelSpinDeg, state.wheelSteerDeg, state.smoothedSteer,
                (float) forwardSpeed, (float) speedMetersPerSecond(state), driftAngle,
                state.bodyPitchDynDeg, state.bodyRollDynDeg, state.suspensionFl,
                state.suspensionFr, state.suspensionRl, state.suspensionRr, state.braking,
                state.reversing, state.handbraking, state.drifting, state.onGround,
                state.launchCharge, state.turnSignalTicks > 0, state.turnSignalTicks < 0,
                state.health < maxHealth * HAZARD_HEALTH_RATIO);
    }

    private static double speedMetersPerSecond(GroundPhysicsState state) {
        return Math.sqrt(state.velocityX * state.velocityX + state.velocityZ * state.velocityZ)
                * TICKS_PER_SECOND;
    }
}
