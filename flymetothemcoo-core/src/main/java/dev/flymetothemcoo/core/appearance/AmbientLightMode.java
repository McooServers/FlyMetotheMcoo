package dev.flymetothemcoo.core.appearance;

import java.util.Locale;

/**
 * Pack/client ambient-light animation modes.
 *
 * <p>The list is deliberately closed and contains <b>no</b> strobe or flicker mode: the platform
 * guarantees a hard {@link VehicleAppearance#MIN_AMBIENT_CYCLE_SECONDS} lower bound so ambient
 * lights can never flash. Unknown wire values and names degrade to {@link #OFF}.</p>
 */
public enum AmbientLightMode {
    OFF(0),
    STATIC(1),
    BREATHE(2),
    RAINBOW(3),
    DUAL_CYCLE(4);

    private final int wireId;

    AmbientLightMode(int wireId) {
        this.wireId = wireId;
    }

    public int wireId() {
        return wireId;
    }

    /** @return the matching mode, or {@link #OFF} for any unknown id */
    public static AmbientLightMode fromWireId(int wireId) {
        for (AmbientLightMode mode : values()) {
            if (mode.wireId == wireId) {
                return mode;
            }
        }
        return OFF;
    }

    /** @return the matching mode, or {@link #OFF} for null/blank/unknown names */
    public static AmbientLightMode fromName(String name) {
        if (name == null || name.isBlank()) {
            return OFF;
        }
        try {
            return valueOf(name.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            return OFF;
        }
    }
}
