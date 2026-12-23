package dev.flymetothemcoo.core.appearance;

import dev.flymetothemcoo.core.VehicleType;

/**
 * Player-authored visual appearance of one vehicle instance.
 *
 * <p>Every field is normalized in the compact constructor, so a malformed network frame or a
 * hand-edited save can never leak out-of-range colors, a non-finite cycle time, or a disabled
 * ambient light that claims a non-zero alpha. {@code -1} light colors mean "keep the pack's
 * factory color".</p>
 */
public record VehicleAppearance(
        int primaryLightRgb,
        int accentLightRgb,
        boolean ambientEnabled,
        AmbientLightMode ambientMode,
        int ambientPrimaryRgb,
        int ambientSecondaryRgb,
        float ambientCycleSeconds,
        boolean smokeEnabled,
        int smokeRgb) {

    /** Sentinel meaning "keep the pack-authored color" for primary/accent light slots. */
    public static final int DEFAULT_RGB = -1;
    public static final int DEFAULT_AMBIENT_PRIMARY_RGB = 0x38BDF8;
    public static final int DEFAULT_AMBIENT_SECONDARY_RGB = 0xA855F7;
    public static final int DEFAULT_SMOKE_RGB = 0xFFFFFF;
    /** Hard anti-flicker lower bound, enforced on both the client and the server. */
    public static final float MIN_AMBIENT_CYCLE_SECONDS = 2.0f;
    public static final float MAX_AMBIENT_CYCLE_SECONDS = 8.0f;
    public static final float DEFAULT_AMBIENT_CYCLE_SECONDS = 4.0f;

    public static final VehicleAppearance DEFAULT = new VehicleAppearance(
            DEFAULT_RGB, DEFAULT_RGB, false, AmbientLightMode.OFF,
            DEFAULT_AMBIENT_PRIMARY_RGB, DEFAULT_AMBIENT_SECONDARY_RGB,
            DEFAULT_AMBIENT_CYCLE_SECONDS, false, DEFAULT_SMOKE_RGB);

    public VehicleAppearance {
        primaryLightRgb = normalizeOptionalRgb(primaryLightRgb);
        accentLightRgb = normalizeOptionalRgb(accentLightRgb);
        ambientMode = ambientMode == null ? AmbientLightMode.OFF : ambientMode;
        if (ambientMode == AmbientLightMode.OFF) {
            ambientEnabled = false;
        }
        ambientPrimaryRgb = normalizeRgb(ambientPrimaryRgb);
        ambientSecondaryRgb = normalizeRgb(ambientSecondaryRgb);
        ambientCycleSeconds = normalizeCycleSeconds(ambientCycleSeconds);
        smokeRgb = normalizeRgb(smokeRgb);
    }

    /** @return true when every field equals {@link #DEFAULT} (the save stays sparse) */
    public boolean isDefault() {
        return DEFAULT.equals(this);
    }

    /**
     * Applies the platform's per-type capability constraints: GROUND vehicles can never enable
     * performance smoke, and AIR vehicles (airplanes, helicopters, rotorcraft, spaceships) can
     * never enable chassis ambient light. Every other field is preserved, so sanitizing an
     * already-valid appearance is a no-op that returns {@code this}.
     *
     * @return an appearance that satisfies the vehicle type's capability set
     */
    public VehicleAppearance sanitize(VehicleType type) {
        boolean stripSmoke = type == VehicleType.GROUND && smokeEnabled;
        boolean stripAmbient = type == VehicleType.AIR
                && (ambientEnabled || ambientMode != AmbientLightMode.OFF);
        if (!stripSmoke && !stripAmbient) {
            return this;
        }
        return new VehicleAppearance(primaryLightRgb, accentLightRgb,
                stripAmbient ? false : ambientEnabled,
                stripAmbient ? AmbientLightMode.OFF : ambientMode,
                ambientPrimaryRgb, ambientSecondaryRgb, ambientCycleSeconds,
                stripSmoke ? false : smokeEnabled, smokeRgb);
    }

    /**
     * Toggles the ambient lights. Turning them on while the mode is {@link AmbientLightMode#OFF}
     * promotes the mode to {@link AmbientLightMode#STATIC}, so the first key press always shows
     * something.
     */
    public VehicleAppearance withAmbientEnabled(boolean enabled) {
        AmbientLightMode mode = ambientMode;
        if (enabled && mode == AmbientLightMode.OFF) {
            mode = AmbientLightMode.STATIC;
        }
        return new VehicleAppearance(primaryLightRgb, accentLightRgb, enabled, mode,
                ambientPrimaryRgb, ambientSecondaryRgb, ambientCycleSeconds, smokeEnabled,
                smokeRgb);
    }

    public VehicleAppearance withSmokeEnabled(boolean enabled) {
        return new VehicleAppearance(primaryLightRgb, accentLightRgb, ambientEnabled, ambientMode,
                ambientPrimaryRgb, ambientSecondaryRgb, ambientCycleSeconds, enabled, smokeRgb);
    }

    private static int normalizeOptionalRgb(int value) {
        return value < 0 ? DEFAULT_RGB : value & 0xFFFFFF;
    }

    private static int normalizeRgb(int value) {
        return value < 0 ? 0 : value & 0xFFFFFF;
    }

    private static float normalizeCycleSeconds(float value) {
        if (!Float.isFinite(value)) {
            return DEFAULT_AMBIENT_CYCLE_SECONDS;
        }
        return Math.max(MIN_AMBIENT_CYCLE_SECONDS,
                Math.min(MAX_AMBIENT_CYCLE_SECONDS, value));
    }
}
