package dev.flymetothemcoo.api;

import java.util.List;

/**
 * Immutable sample for a tracked proxy, timestamped by the latest server physics tick.
 * Indices 0..3 are FL, FR, RL, RR. Iterate the list to accommodate additional axles.
 * @since 1.9
 */
public record GroundWheelTelemetry(int entityId, long physicsTick, List<WheelTelemetry> wheels) {
    public GroundWheelTelemetry {
        wheels = List.copyOf(wheels);
    }
}
