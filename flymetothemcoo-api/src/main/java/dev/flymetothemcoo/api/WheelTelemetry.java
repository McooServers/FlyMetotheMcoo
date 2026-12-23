package dev.flymetothemcoo.api;

/**
 * Server tyre estimate. Slip is positive for wheelspin and negative for braking in either
 * direction. {@code driven} reports the drivetrain layout connection, not instantaneous drive
 * torque, so it may stay {@code true} while the wheel is airborne; an airborne wheel always has
 * {@code locked == false} and {@code slipRatio == 0}.
 *
 * @param grounded whether the wheel column touches the ground
 * @param driven whether the drivetrain layout connects this wheel to the axle
 * @param locked whether the wheel is locked by the handbrake or a residual locked slide
 * @param slipRatio estimated rim-speed slip in {@code [-1, 1]}; positive wheelspin, negative braking
 * @since 1.11
 */
public record WheelTelemetry(boolean grounded, boolean driven, boolean locked, float slipRatio) {
    /** Validates finite, bounded slip and ensures airborne wheels report zero slip and no lock. */
    public WheelTelemetry {
        if (!Float.isFinite(slipRatio) || Math.abs(slipRatio) > 1
                || (!grounded && (locked || slipRatio != 0))) {
            throw new IllegalArgumentException("Invalid tyre feedback");
        }
    }
}
