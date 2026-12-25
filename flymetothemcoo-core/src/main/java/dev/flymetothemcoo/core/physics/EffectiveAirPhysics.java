package dev.flymetothemcoo.core.physics;

import dev.flymetothemcoo.core.ia.VehicleProperties;

/**
 * Immutable effective air-physics snapshot after a per-instance {@link VehicleTuning} has been
 * applied (Phase 7C / FR-16 / Issue #14).
 *
 * <p>Only the values the air solver and the payload bridge need are carried: the immutable IA stat
 * map, the fuel-consumption scalar, the engine reaction-speed scalar and the optional fixed-wing
 * aero configuration. Everything that must never be tunable (hitbox, collision thresholds, health,
 * fuel capacity, dimensions and altitude ceiling) deliberately stays on the
 * {@link dev.flymetothemcoo.core.VehicleDefinition}.</p>
 *
 * <p>A stock tuning returns the definition's exact {@link VehicleProperties} reference, so the
 * historical flight model reads the same stat values instance for instance.</p>
 *
 * @param properties          effective IA stat map; never {@code null}
 * @param fuelConsumption     effective fuel consumption in fuel units per second
 * @param engineReactionSpeed effective engine spool time constant; {@code 0} keeps the profile
 *                            default
 * @param aero                tuned fixed-wing aero config, or {@code null} when unchanged/absent
 */
public record EffectiveAirPhysics(VehicleProperties properties, float fuelConsumption,
                                  float engineReactionSpeed, FixedWingAeroConfig aero) {

    /** Compatibility constructor for callers that only project the legacy three values. */
    public EffectiveAirPhysics(VehicleProperties properties, float fuelConsumption,
                               float engineReactionSpeed) {
        this(properties, fuelConsumption, engineReactionSpeed, null);
    }

    public EffectiveAirPhysics {
        properties = properties == null ? new VehicleProperties(null) : properties;
        fuelConsumption = Float.isFinite(fuelConsumption) ? Math.max(0f, fuelConsumption) : 0f;
        engineReactionSpeed = Float.isFinite(engineReactionSpeed)
                ? Math.max(0f, engineReactionSpeed) : 0f;
    }

    /** {@return the effective stat value for {@code stat}} */
    public float get(dev.flymetothemcoo.core.ia.VehicleStat stat) {
        return properties.get(stat);
    }
}
