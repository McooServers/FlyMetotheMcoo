package dev.flymetothemcoo.core.appearance;

import java.util.Locale;

/**
 * Optional pack-authored override that maps one light definition onto the player-customisable
 * primary/accent color slots.
 *
 * <p>{@link #NONE} explicitly locks a light to its factory color (useful for safety lights that
 * must never be recolored). A blank or missing {@code custom_slot} yields {@code null} so
 * {@link LightSlotClassifier} can run its automatic classification instead.</p>
 */
public enum LightCustomSlot {
    NONE,
    PRIMARY,
    ACCENT;

    /**
     * Parses a pack value.
     *
     * @return {@code null} when the value is null/blank; otherwise the explicit slot
     * @throws IllegalArgumentException with a {@code LIGHTS_INVALID} prefix for unknown values
     */
    public static LightCustomSlot fromName(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "none" -> NONE;
            case "primary" -> PRIMARY;
            case "accent" -> ACCENT;
            default -> throw new IllegalArgumentException(
                    "LIGHTS_INVALID: custom_slot must be none/primary/accent, got: " + raw);
        };
    }
}
