package dev.flymetothemcoo.api;

/**
 * Server tyre estimate. Slip is positive for wheelspin and negative for braking in either
 * direction. A wheel without contact has neither a lock nor a measurable slip.
 * @since 1.10
 */
public record WheelTelemetry(boolean grounded, boolean driven, boolean locked, float slipRatio) {
    public WheelTelemetry {
        if (!Float.isFinite(slipRatio) || Math.abs(slipRatio) > 1 || !grounded && (locked || slipRatio != 0)) {
            throw new IllegalArgumentException("Invalid tyre feedback");
        }
    }
}
