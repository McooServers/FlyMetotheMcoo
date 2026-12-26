package dev.flymetothemcoo.api;

/**
 * Immutable fixed-wing aerodynamic telemetry sample (Issue #14, API 1.12).
 *
 * <p>This is a read-only snapshot produced by the server's unified simcade fixed-wing model. The
 * canonical constructor clamps every finite out-of-range component and maps {@code NaN} or either
 * infinity to {@code 0}, so an adapter may render the snapshot without extra defensive checks.
 * Signs follow {@link VehicleAttitude}: positive pitch rate is nose down, positive roll rate is
 * right wing down, positive yaw rate turns right, and a positive load factor is a normal upright
 * load (around {@code 1.0} in level flight, negative when inverted).</p>
 *
 * <p>Snapshots are value objects; query methods return a fresh record and never a live handle into
 * server state. {@code aeroActive} is {@code false} while the aircraft is parked or taxiing, but
 * the sample may still carry true airspeed with zeroed rates and load for a smooth HUD
 * transition.</p>
 *
 * @param airspeed       true airspeed in metres per second, {@code >= 0}
 * @param aoaDeg         signed angle of attack in degrees
 * @param sideslipDeg    signed sideslip angle in degrees
 * @param yawRateDeg     body yaw rate in degrees per second
 * @param pitchRateDeg   body pitch rate in degrees per second (positive = nose down)
 * @param rollRateDeg    body roll rate in degrees per second (positive = right wing down)
 * @param loadFactorG    signed normal load factor in G (level flight is about {@code 1.0})
 * @param stallFactor    progressive stall progress in {@code [0, 1]}
 * @param stalling       whether the wing has exceeded its critical angle of attack
 * @param aeroActive     whether the fixed wing is currently in the simcade airborne aero phase
 * @since 1.12
 */
public record AeroStatus(
        float airspeed,
        float aoaDeg,
        float sideslipDeg,
        float yawRateDeg,
        float pitchRateDeg,
        float rollRateDeg,
        float loadFactorG,
        float stallFactor,
        boolean stalling,
        boolean aeroActive
) {
    /** Clamps every numeric component to its documented finite range. */
    public AeroStatus {
        airspeed = range(airspeed, 0f, 200f);
        aoaDeg = range(aoaDeg, -180f, 180f);
        sideslipDeg = range(sideslipDeg, -180f, 180f);
        yawRateDeg = range(yawRateDeg, -720f, 720f);
        pitchRateDeg = range(pitchRateDeg, -720f, 720f);
        rollRateDeg = range(rollRateDeg, -720f, 720f);
        loadFactorG = range(loadFactorG, -20f, 20f);
        stallFactor = range(stallFactor, 0f, 1f);
    }

    private static float range(float value, float min, float max) {
        return Float.isFinite(value) ? Math.clamp(value, min, max) : 0f;
    }
}
