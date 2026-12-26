package dev.flymetothemcoo.core.physics;

/**
 * Explicit ground handling state selected by physical driving intent (Stage 4).
 *
 * <p>{@link #GRIP} is the low-slip steering path (normal bicycle yaw or optional Ackermann
 * wheel rolling). {@link #DRIFT} is the shared {@link DriftDynamics} axle model entered by a
 * physical handbrake pull or a provider drift request, and includes the built-in recovery stage
 * toward grip. {@link #SPIN} is the four-patch inertial spin-out phase, gated by the server
 * {@code driftSpinEnabled} policy and returning smoothly to drift or grip.</p>
 */
enum GroundHandlingMode {
    GRIP,
    DRIFT,
    SPIN
}
