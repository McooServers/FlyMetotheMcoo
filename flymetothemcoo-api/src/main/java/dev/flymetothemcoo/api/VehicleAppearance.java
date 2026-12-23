package dev.flymetothemcoo.api;

import java.util.Objects;

/**
 * Immutable player-authored visual appearance of one vehicle instance (API 1.10).
 *
 * <p>Every field is normalized in the constructor, so a malformed network frame, a hand-edited
 * save or an arbitrary third-party editor value can never leak out-of-range colours, a non-finite
 * cycle time, or a disabled ambient light that claims a non-zero alpha. The colour value
 * {@link #STOCK_COLOR} ({@code -1}) means "keep the pack's factory colour" for the primary and
 * accent light slots; every other value is masked to 24-bit RGB.</p>
 *
 * <p>The class is a {@code final class} rather than a record so future minor versions can add
 * fields and accessors without breaking binary compatibility for existing consumers.</p>
 *
 * <p>{@link #resolveAmbientRgb(double)} and {@link #resolveAmbientAlpha(double)} are pure-Java
 * implementations of the platform's synchronized colour math. A companion HUD or a custom world
 * renderer that samples them is guaranteed to produce the same RGB/alpha values as the native
 * underglow pass, so third-party effects stay perfectly in sync with the platform.</p>
 *
 * @since 1.10
 */
public final class VehicleAppearance {
    /** Sentinel meaning "keep the pack-authored colour" for primary/accent light slots. */
    public static final int STOCK_COLOR = -1;
    /** Default primary ambient colour used when the pack does not author one. */
    public static final int DEFAULT_AMBIENT_PRIMARY = 0x38BDF8;
    /** Default secondary ambient colour used when the pack does not author one. */
    public static final int DEFAULT_AMBIENT_SECONDARY = 0xA855F7;
    /** Default performance-smoke colour (white). */
    public static final int DEFAULT_SMOKE_RGB = 0xFFFFFF;
    /** Hard anti-flicker lower bound, enforced on both the client and the server. */
    public static final float MIN_CYCLE_SECONDS = 2.0f;
    /** Upper bound of the ambient animation cycle. */
    public static final float MAX_CYCLE_SECONDS = 8.0f;
    /** Default ambient animation cycle in seconds. */
    public static final float DEFAULT_CYCLE_SECONDS = 4.0f;
    /** The stock factory appearance: no custom light or smoke colours and ambient disabled. */
    public static final VehicleAppearance DEFAULT = new VehicleAppearance(
            STOCK_COLOR, STOCK_COLOR, false, AmbientLightMode.OFF,
            DEFAULT_AMBIENT_PRIMARY, DEFAULT_AMBIENT_SECONDARY,
            DEFAULT_CYCLE_SECONDS, false, DEFAULT_SMOKE_RGB);

    private static final double TWO_PI = Math.PI * 2.0;

    private final int primaryLightRgb;
    private final int accentLightRgb;
    private final boolean ambientEnabled;
    private final AmbientLightMode ambientMode;
    private final int ambientPrimaryRgb;
    private final int ambientSecondaryRgb;
    private final float ambientCycleSeconds;
    private final boolean smokeEnabled;
    private final int smokeRgb;

    /**
     * Creates a normalized immutable appearance.
     *
     * @param primaryLightRgb    signed primary light colour; {@code -1} keeps the pack colour,
     *                           every other value is masked to 24-bit RGB
     * @param accentLightRgb     signed accent light colour; {@code -1} keeps the pack colour,
     *                           every other value is masked to 24-bit RGB
     * @param ambientEnabled     whether the chassis ambient light is enabled
     * @param ambientMode        animation mode; {@code null} becomes {@link AmbientLightMode#OFF}
     * @param ambientPrimaryRgb  primary ambient colour, masked to 24-bit RGB
     * @param ambientSecondaryRgb secondary ambient colour, masked to 24-bit RGB
     * @param ambientCycleSeconds animation cycle in seconds; non-finite becomes
     *                           {@link #DEFAULT_CYCLE_SECONDS} and finite values are clamped to
     *                           {@code [MIN_CYCLE_SECONDS, MAX_CYCLE_SECONDS]}
     * @param smokeEnabled       whether the performance smoke trail is enabled
     * @param smokeRgb           smoke tint, masked to 24-bit RGB
     * @since 1.10
     */
    public VehicleAppearance(int primaryLightRgb, int accentLightRgb, boolean ambientEnabled,
                             AmbientLightMode ambientMode, int ambientPrimaryRgb,
                             int ambientSecondaryRgb, float ambientCycleSeconds,
                             boolean smokeEnabled, int smokeRgb) {
        this.primaryLightRgb = normalizeOptionalRgb(primaryLightRgb);
        this.accentLightRgb = normalizeOptionalRgb(accentLightRgb);
        this.ambientMode = ambientMode == null ? AmbientLightMode.OFF : ambientMode;
        this.ambientEnabled = this.ambientMode == AmbientLightMode.OFF ? false : ambientEnabled;
        this.ambientPrimaryRgb = normalizeRgb(ambientPrimaryRgb);
        this.ambientSecondaryRgb = normalizeRgb(ambientSecondaryRgb);
        this.ambientCycleSeconds = normalizeCycleSeconds(ambientCycleSeconds);
        this.smokeEnabled = smokeEnabled;
        this.smokeRgb = normalizeRgb(smokeRgb);
    }

    /** {@return the normalized primary light colour, or {@link #STOCK_COLOR}} */
    public int primaryLightRgb() {
        return primaryLightRgb;
    }

    /** {@return the normalized accent light colour, or {@link #STOCK_COLOR}} */
    public int accentLightRgb() {
        return accentLightRgb;
    }

    /** {@return true when the primary light overrides the pack-authored colour} */
    public boolean hasCustomPrimaryLight() {
        return primaryLightRgb != STOCK_COLOR;
    }

    /** {@return true when the accent light overrides the pack-authored colour} */
    public boolean hasCustomAccentLight() {
        return accentLightRgb != STOCK_COLOR;
    }

    /** {@return whether the chassis ambient light is enabled} */
    public boolean ambientEnabled() {
        return ambientEnabled;
    }

    /** {@return the ambient animation mode, never {@code null}} */
    public AmbientLightMode ambientMode() {
        return ambientMode;
    }

    /** {@return the normalized primary ambient colour in 24-bit RGB} */
    public int ambientPrimaryRgb() {
        return ambientPrimaryRgb;
    }

    /** {@return the normalized secondary ambient colour in 24-bit RGB} */
    public int ambientSecondaryRgb() {
        return ambientSecondaryRgb;
    }

    /** {@return the ambient animation cycle in seconds, clamped to the platform bounds} */
    public float ambientCycleSeconds() {
        return ambientCycleSeconds;
    }

    /** {@return whether the performance smoke trail is enabled} */
    public boolean smokeEnabled() {
        return smokeEnabled;
    }

    /** {@return the normalized smoke tint in 24-bit RGB} */
    public int smokeRgb() {
        return smokeRgb;
    }

    /** {@return true when every field equals {@link #DEFAULT}} */
    public boolean isDefault() {
        return DEFAULT.equals(this);
    }

    /**
     * Applies the platform's per-type capability constraints: {@code GROUND} vehicles can never
     * enable performance smoke, and {@code AIR} vehicles can never enable chassis ambient light.
     * Every other field is preserved, so sanitizing an already-valid appearance returns
     * {@code this}.
     *
     * @param airborne {@code true} for an AIR vehicle, {@code false} for a GROUND vehicle
     * @return an appearance that satisfies the vehicle type's capability set
     * @since 1.10
     */
    public VehicleAppearance sanitize(boolean airborne) {
        boolean stripSmoke = !airborne && smokeEnabled;
        boolean stripAmbient = airborne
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
     * Resolves the current ambient colour with the platform's synchronized animation math.
     *
     * @param timeSeconds world time in seconds; non-finite values behave like {@code 0}
     * @return a 24-bit RGB value; {@code 0} when ambient light is off
     * @since 1.10
     */
    public int resolveAmbientRgb(double timeSeconds) {
        if (ambientMode == AmbientLightMode.OFF) {
            return 0;
        }
        double time = Double.isFinite(timeSeconds) ? timeSeconds : 0.0;
        return switch (ambientMode) {
            case OFF -> 0;
            case STATIC, BREATHING -> ambientPrimaryRgb & 0xFFFFFF;
            case RAINBOW -> {
                double cycle = cycleSeconds();
                double hue = (time / cycle) % 1.0;
                if (hue < 0.0) {
                    hue += 1.0;
                }
                yield hsvToRgb((float) hue, 0.85f, 1.0f);
            }
            case DUAL_ALTERNATE -> {
                double cycle = cycleSeconds();
                float factor = (float) (0.5 - 0.5 * Math.cos(TWO_PI * time / cycle));
                yield lerpRgb(ambientPrimaryRgb, ambientSecondaryRgb, factor);
            }
        };
    }

    /**
     * Resolves the current ambient opacity multiplier with the platform's synchronized math.
     *
     * @param timeSeconds world time in seconds; non-finite values behave like {@code 0}
     * @return {@code 0} when disabled; {@code 0.35..1.0} for {@link AmbientLightMode#BREATHING};
     *         {@code 1.0} otherwise
     * @since 1.10
     */
    public float resolveAmbientAlpha(double timeSeconds) {
        if (!ambientEnabled || ambientMode == AmbientLightMode.OFF) {
            return 0f;
        }
        if (ambientMode != AmbientLightMode.BREATHING) {
            return 1f;
        }
        double time = Double.isFinite(timeSeconds) ? timeSeconds : 0.0;
        double cycle = cycleSeconds();
        float wave = (float) (0.5 - 0.5 * Math.cos(TWO_PI * time / cycle));
        return 0.35f + 0.65f * wave;
    }

    /**
     * Returns a copy with a different primary light colour.
     *
     * @param rgb signed primary light colour, or {@link #STOCK_COLOR}
     * @return the copied appearance
     * @since 1.10
     */
    public VehicleAppearance withPrimaryLightRgb(int rgb) {
        return new VehicleAppearance(rgb, accentLightRgb, ambientEnabled, ambientMode,
                ambientPrimaryRgb, ambientSecondaryRgb, ambientCycleSeconds, smokeEnabled,
                smokeRgb);
    }

    /**
     * Returns a copy with a different accent light colour.
     *
     * @param rgb signed accent light colour, or {@link #STOCK_COLOR}
     * @return the copied appearance
     * @since 1.10
     */
    public VehicleAppearance withAccentLightRgb(int rgb) {
        return new VehicleAppearance(primaryLightRgb, rgb, ambientEnabled, ambientMode,
                ambientPrimaryRgb, ambientSecondaryRgb, ambientCycleSeconds, smokeEnabled,
                smokeRgb);
    }

    /**
     * Returns a copy with a different ambient-light configuration.
     *
     * @param enabled         whether ambient light is enabled
     * @param mode            animation mode; {@code null} becomes {@link AmbientLightMode#OFF}
     * @param primaryRgb      primary ambient colour
     * @param secondaryRgb    secondary ambient colour
     * @param cycleSeconds    animation cycle in seconds, normalized by the constructor
     * @return the copied appearance
     * @since 1.10
     */
    public VehicleAppearance withAmbient(boolean enabled, AmbientLightMode mode, int primaryRgb,
                                         int secondaryRgb, float cycleSeconds) {
        return new VehicleAppearance(primaryLightRgb, accentLightRgb, enabled, mode, primaryRgb,
                secondaryRgb, cycleSeconds, smokeEnabled, smokeRgb);
    }

    /**
     * Returns a copy with a different performance-smoke configuration.
     *
     * @param enabled whether the smoke trail is enabled
     * @param rgb     smoke tint in 24-bit RGB
     * @return the copied appearance
     * @since 1.10
     */
    public VehicleAppearance withSmoke(boolean enabled, int rgb) {
        return new VehicleAppearance(primaryLightRgb, accentLightRgb, ambientEnabled, ambientMode,
                ambientPrimaryRgb, ambientSecondaryRgb, ambientCycleSeconds, enabled, rgb);
    }

    private static int normalizeOptionalRgb(int value) {
        return value < 0 ? STOCK_COLOR : value & 0xFFFFFF;
    }

    private static int normalizeRgb(int value) {
        return value < 0 ? 0 : value & 0xFFFFFF;
    }

    private static float normalizeCycleSeconds(float value) {
        if (!Float.isFinite(value)) {
            return DEFAULT_CYCLE_SECONDS;
        }
        return Math.max(MIN_CYCLE_SECONDS, Math.min(MAX_CYCLE_SECONDS, value));
    }

    private double cycleSeconds() {
        if (!Float.isFinite(ambientCycleSeconds)
                || ambientCycleSeconds < MIN_CYCLE_SECONDS) {
            return MIN_CYCLE_SECONDS;
        }
        return Math.min(MAX_CYCLE_SECONDS, ambientCycleSeconds);
    }

    private static int lerpRgb(int fromRgb, int toRgb, float t) {
        float factor = Float.isFinite(t) ? Math.max(0f, Math.min(1f, t)) : 0f;
        int red = Math.round(red(fromRgb) + (red(toRgb) - red(fromRgb)) * factor);
        int green = Math.round(green(fromRgb) + (green(toRgb) - green(fromRgb)) * factor);
        int blue = Math.round(blue(fromRgb) + (blue(toRgb) - blue(fromRgb)) * factor);
        return (red << 16) | (green << 8) | blue;
    }

    private static int hsvToRgb(float hue, float saturation, float value) {
        if (!Float.isFinite(hue) || !Float.isFinite(saturation) || !Float.isFinite(value)) {
            return 0;
        }
        float h = hue % 1f;
        if (h < 0f) {
            h += 1f;
        }
        float s = Math.max(0f, Math.min(1f, saturation));
        float v = Math.max(0f, Math.min(1f, value));
        float scaled = h * 6f;
        int sector = (int) Math.floor(scaled) % 6;
        float fraction = scaled - (float) Math.floor(scaled);
        float p = v * (1f - s);
        float q = v * (1f - s * fraction);
        float t = v * (1f - s * (1f - fraction));
        float red;
        float green;
        float blue;
        switch (sector) {
            case 0 -> {
                red = v;
                green = t;
                blue = p;
            }
            case 1 -> {
                red = q;
                green = v;
                blue = p;
            }
            case 2 -> {
                red = p;
                green = v;
                blue = t;
            }
            case 3 -> {
                red = p;
                green = q;
                blue = v;
            }
            case 4 -> {
                red = t;
                green = p;
                blue = v;
            }
            default -> {
                red = v;
                green = p;
                blue = q;
            }
        }
        return pack(red, green, blue);
    }

    private static int pack(float red, float green, float blue) {
        return (channel(red) << 16) | (channel(green) << 8) | channel(blue);
    }

    private static int channel(float value) {
        if (!Float.isFinite(value)) {
            return 0;
        }
        return Math.max(0, Math.min(255, Math.round(value * 255f)));
    }

    private static int red(int rgb) {
        return (rgb >> 16) & 0xFF;
    }

    private static int green(int rgb) {
        return (rgb >> 8) & 0xFF;
    }

    private static int blue(int rgb) {
        return rgb & 0xFF;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof VehicleAppearance that)) {
            return false;
        }
        return primaryLightRgb == that.primaryLightRgb
                && accentLightRgb == that.accentLightRgb
                && ambientEnabled == that.ambientEnabled
                && ambientMode == that.ambientMode
                && ambientPrimaryRgb == that.ambientPrimaryRgb
                && ambientSecondaryRgb == that.ambientSecondaryRgb
                && Float.compare(ambientCycleSeconds, that.ambientCycleSeconds) == 0
                && smokeEnabled == that.smokeEnabled
                && smokeRgb == that.smokeRgb;
    }

    @Override
    public int hashCode() {
        return Objects.hash(primaryLightRgb, accentLightRgb, ambientEnabled, ambientMode,
                ambientPrimaryRgb, ambientSecondaryRgb, ambientCycleSeconds, smokeEnabled,
                smokeRgb);
    }

    @Override
    public String toString() {
        return "VehicleAppearance{primaryLightRgb=" + primaryLightRgb + ", accentLightRgb="
                + accentLightRgb + ", ambientEnabled=" + ambientEnabled + ", ambientMode="
                + ambientMode + ", ambientPrimaryRgb=" + ambientPrimaryRgb
                + ", ambientSecondaryRgb=" + ambientSecondaryRgb + ", ambientCycleSeconds="
                + ambientCycleSeconds + ", smokeEnabled=" + smokeEnabled + ", smokeRgb="
                + smokeRgb + "}";
    }
}
