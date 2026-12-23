package dev.flymetothemcoo.api;

import java.util.List;

/**
 * Immutable pilot sample in FL, FR, RL, RR order. Yaw rate follows Minecraft degrees per
 * second. Spinning indicates the server's inertial spin-out phase, not driven-wheel slip.
 * @since 1.10
 */
public record GroundWheelTelemetry(int entityId, long physicsTick, boolean spinning,
                                   float yawRateDegPerSec, List<WheelTelemetry> wheels) {
    public GroundWheelTelemetry {
        wheels = List.copyOf(wheels);
        if (physicsTick < 0 || wheels.size() != 4 || !Float.isFinite(yawRateDegPerSec)) {
            throw new IllegalArgumentException("Invalid ground feedback");
        }
    }
}
