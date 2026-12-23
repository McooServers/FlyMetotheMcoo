package dev.flymetothemcoo.api;

/**
 * Ambient-light animation mode exposed to companion mods (API 1.10).
 *
 * <p>The set is deliberately closed and contains <b>no</b> strobe or flicker mode: the platform
 * enforces {@link VehicleAppearance#MIN_CYCLE_SECONDS} so ambient lights can never flash. Unknown
 * names and {@code null} values degrade to {@link #OFF}.</p>
 *
 * @since 1.10
 */
public enum AmbientLightMode {
    /** Ambient light is disabled. */
    OFF,
    /** A single constant colour. */
    STATIC,
    /** A smooth raised-cosine breathing pulse between 35% and 100% opacity. */
    BREATHING,
    /** A continuous rainbow hue sweep around the colour wheel. */
    RAINBOW,
    /** A smooth raised-cosine blend between the primary and secondary ambient colours. */
    DUAL_ALTERNATE
}
