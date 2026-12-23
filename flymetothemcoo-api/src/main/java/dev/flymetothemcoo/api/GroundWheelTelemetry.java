package dev.flymetothemcoo.api;

import java.util.List;

/**
 * Immutable pilot sample in FL, FR, RL, RR order. Yaw rate follows Minecraft degrees per
 * second. Spinning indicates the server's inertial spin-out phase, not driven-wheel slip.
 *
 * @param entityId proxy entity id that carries the vehicle
 * @param physicsTick server world {@code gameTime}; a different epoch from
 *                    {@link GroundVehicleStatus#serverTick()}, only suitable for this channel's
 *                    monotonicity and interval comparisons
 * @param spinning whether the server is in the inertial spin-out phase
 * @param yawRateDegPerSec yaw rate in degrees per second
 * @param wheels exactly four entries in FL, FR, RL, RR order
 * @since 1.11
 */
public record GroundWheelTelemetry(int entityId, long physicsTick, boolean spinning,
                                   float yawRateDegPerSec, List<WheelTelemetry> wheels) {
    /** Validates the sample invariants and defensively copies the four-wheel list. */
    public GroundWheelTelemetry {
        if (wheels == null) throw new IllegalArgumentException("Invalid ground feedback");
        try {
            wheels = List.copyOf(wheels);
        } catch (NullPointerException nullWheel) {
            throw new IllegalArgumentException("Invalid ground feedback", nullWheel);
        }
        if (physicsTick < 0 || wheels.size() != 4 || !Float.isFinite(yawRateDegPerSec)) {
            throw new IllegalArgumentException("Invalid ground feedback");
        }
    }
}
