package dev.flymetothemcoo.api;

/**
 * Immutable tyre sample. Contact coordinates (blocks) and unit normal are world-space,
 * usable only while grounded. Steer is positive left, angular velocity in rad/s positive
 * forward. Slip ratio [-1,1] is positive for wheelspin and negative for braking in either
 * direction. Slip angle is positive towards local +X. Grip usage and compression are
 * fractions [0,1]. Load (N) and frictional dissipation (W) are tyre model estimates.
 * @since 1.9
 */
public record WheelTelemetry(int wheelIndex, boolean grounded, boolean driven, boolean locked,
        double contactX, double contactY, double contactZ, float normalX, float normalY, float normalZ,
        float steerAngleDeg, float angularVelocity, float wheelRadius, float wheelWidth,
        float slipRatio, float slipAngleDeg, float gripUsage, float normalLoad,
        float suspensionCompression, float frictionCoefficient, float slipPower) {}
