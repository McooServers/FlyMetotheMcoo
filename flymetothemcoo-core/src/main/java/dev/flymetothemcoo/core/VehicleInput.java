package dev.flymetothemcoo.core;

/**
 * One throttled control sample from the client. Values are always clamped and validated again on
 * the server; the client never sends positions or state. Legacy steering is left-positive.
 * Advanced yaw and roll are right-positive and never feed the legacy steering channel.
 */
public record VehicleInput(int seq, float throttle, float steer, float pitch, boolean brake,
                           float yaw, float roll, boolean advanced, boolean bodyAxes,
                           boolean rotorAxes, float lateral, boolean spaceshipAxes, float longitudinal,
                           boolean handbrake, boolean shipCoast) {
    /** Preserve the original constructor and default all existing controls to powered tracking. */
    public VehicleInput(int seq, float throttle, float steer, float pitch, boolean brake,
                        float yaw, float roll, boolean advanced, boolean bodyAxes,
                        boolean rotorAxes, float lateral, boolean spaceshipAxes, float longitudinal,
                        boolean handbrake) {
        this(seq, throttle, steer, pitch, brake, yaw, roll, advanced, bodyAxes, rotorAxes, lateral,
                spaceshipAxes, longitudinal, handbrake, false);
    }

    /** Mark only pure rotational body-axis ship frames for coast. */
    public VehicleInput coastSpaceship() {
        if (!spaceshipAxes || !bodyAxes || throttle != 0 || lateral != 0 || longitudinal != 0) return this;
        return new VehicleInput(seq, throttle, steer, pitch, brake, yaw, roll, advanced, bodyAxes,
                rotorAxes, lateral, spaceshipAxes, longitudinal, handbrake, true);
    }

    public static final float MAX_AXIS = 1f;

    /** Source-compatible constructor for the pre-handbrake 13-component payload. */
    public VehicleInput(int seq, float throttle, float steer, float pitch, boolean brake,
                        float yaw, float roll, boolean advanced, boolean bodyAxes,
                        boolean rotorAxes, float lateral, boolean spaceshipAxes,
                        float longitudinal) {
        this(seq, throttle, steer, pitch, brake, yaw, roll, advanced, bodyAxes, rotorAxes, lateral,
                spaceshipAxes, longitudinal, false);
    }

    public VehicleInput(int seq, float throttle, float steer, float pitch, boolean brake) {
        this(seq, throttle, steer, pitch, brake,
                0f, 0f, false, false, false, 0f, false, 0f, false);
    }

    /** Legacy-control sample with an explicit handbrake bit. */
    public VehicleInput(int seq, float throttle, float steer, float pitch, boolean brake,
                        boolean handbrake) {
        this(seq, throttle, steer, pitch, brake,
                0f, 0f, false, false, false, 0f, false, 0f, handbrake);
    }

    public static VehicleInput axes(int seq, float throttle, float yaw, float pitch, float roll,
                                    boolean brake) {
        return new VehicleInput(seq, throttle, 0f, pitch, brake, yaw, roll, true, false, false, 0f,
                false, 0f, false);
    }

    public static VehicleInput collective(int seq, float collective, float yaw, float pitch, float roll) {
        // Rotor frames have no wheel brake. Reserve this internal flag for the negotiated absolute channel.
        return new VehicleInput(seq, collective, 0f, pitch, true, yaw, roll, true, true, true,
                0f, false, 0f, false);
    }

    public static VehicleInput rotor(int seq, float throttle, float yaw, float pitch, float roll,
                                     float lateral) {
        return new VehicleInput(seq, throttle, 0f, pitch, false, yaw, roll, true, true, true,
                lateral, false, 0f, false);
    }

    public static VehicleInput spaceship(int seq, float throttle, float yaw, float pitch, float roll,
                                          float longitudinal) {
        return spaceship(seq, throttle, yaw, pitch, roll, longitudinal, 0f, true);
    }

    public static VehicleInput spaceship(int seq, float throttle, float yaw, float pitch, float roll,
                                          float longitudinal, float lateral, boolean bodyAxes) {
        return new VehicleInput(seq, throttle, 0f, pitch, false, yaw, roll, true, bodyAxes, false,
                lateral, true, longitudinal, false);
    }

    /** Body-axis ship frames use the brake bit to brake only the ground-normal component. */
    public VehicleInput retainShipFlight() {
        if (!spaceshipAxes || !bodyAxes) return this;
        return new VehicleInput(seq, throttle, steer, pitch, true, yaw, roll, advanced, bodyAxes,
                rotorAxes, lateral, spaceshipAxes, longitudinal, handbrake, shipCoast);
    }

    /** Apply the per-session interpretation after server validation of the existing axes payload. */
    public VehicleInput withBodyAxes() {
        return advanced && !bodyAxes && !spaceshipAxes
                ? new VehicleInput(seq, throttle, steer, pitch, brake, yaw, roll, true, true, false,
                        0f, false, 0f, handbrake)
                : this;
    }

    /** Returns a copy with the handbrake bit replaced; all other channels are preserved. */
    public VehicleInput withHandbrake(boolean handbrake) {
        return new VehicleInput(seq, throttle, steer, pitch, brake, yaw, roll, advanced, bodyAxes,
                rotorAxes, lateral, spaceshipAxes, longitudinal, handbrake, shipCoast);
    }

    /**
     * Returns a copy whose {@code seq} and every control-channel <em>flag</em> ({@code advanced},
     * {@code spaceshipAxes}, {@code bodyAxes}, {@code rotorAxes}) are preserved while every motion
     * axis (throttle/steer/pitch/yaw/roll/lateral/longitudinal), plus {@code brake} and
     * {@code handbrake}, is zeroed.
     *
     * <p>Used by the native spaceship takeoff/landing confirmation state machine while it holds the
     * vehicle stationary: unlike {@link #idle(int)}, flipping the channel flags off would make the
     * solver rebuild its control mode every tick and cause thrust/attitude jitter. Preserving them
     * keeps a single stable control interpretation while still commanding no motion.</p>
     *
     * @return a stationary sample that keeps the negotiated channel flags
     */
    public VehicleInput holdAxes() {
        return new VehicleInput(seq, 0f, 0f, 0f, false, 0f, 0f, advanced, bodyAxes,
                rotorAxes, 0f, spaceshipAxes, 0f, false);
    }

    public static VehicleInput idle(int seq) {
        return new VehicleInput(seq, 0f, 0f, 0f, false);
    }

    public VehicleInput clamped() {
        return advanced
                ? new VehicleInput(seq, clamp(throttle), 0f, clamp(pitch), brake,
                        clamp(yaw), clamp(roll), true, bodyAxes, rotorAxes, clamp(lateral),
                        spaceshipAxes, clamp(longitudinal), handbrake, shipCoast)
                : new VehicleInput(seq, clamp(throttle), clamp(steer), clamp(pitch), brake,
                        handbrake);
    }

    public boolean isIdle() {
        return throttle == 0f && steer == 0f && pitch == 0f && yaw == 0f && roll == 0f
                && lateral == 0f && longitudinal == 0f && !brake && !handbrake && !shipCoast;
    }

    private static float clamp(float value) {
        if (!Float.isFinite(value)) {
            return 0f;
        }
        return Math.max(-MAX_AXIS, Math.min(MAX_AXIS, value));
    }
}
