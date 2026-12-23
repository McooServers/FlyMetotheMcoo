package dev.flymetothemcoo.core.appearance;

/**
 * Shared color math for world rendering and the advanced customization GUI preview.
 *
 * <p>All methods are pure and total: {@code NaN}/{@code Infinity} inputs degrade to safe values
 * instead of propagating into vertex colors. Ambient animation is continuous everywhere; the
 * {@code BREATHE} alpha never reaches zero and {@code DUAL_CYCLE} uses a raised cosine, so there
 * are no visible hard cuts (and no strobe capability at all).</p>
 */
public final class AppearanceColorMath {
    private static final double TWO_PI = Math.PI * 2.0;

    private AppearanceColorMath() {
    }

    /**
     * Resolves the current ambient color.
     *
     * @return a 24-bit RGB value; {@code 0} when ambient light is off
     */
    public static int resolveAmbientRgb(VehicleAppearance appearance, double timeSeconds) {
        if (appearance == null || appearance.ambientMode() == AmbientLightMode.OFF) {
            return 0;
        }
        double time = finiteOrZero(timeSeconds);
        return switch (appearance.ambientMode()) {
            case OFF -> 0;
            case STATIC, BREATHE -> appearance.ambientPrimaryRgb() & 0xFFFFFF;
            case RAINBOW -> {
                double cycle = cycleSeconds(appearance);
                double hue = (time / cycle) % 1.0;
                if (hue < 0.0) {
                    hue += 1.0;
                }
                yield hsvToRgb((float) hue, 0.85f, 1.0f);
            }
            case DUAL_CYCLE -> {
                double cycle = cycleSeconds(appearance);
                float factor = (float) (0.5 - 0.5 * Math.cos(TWO_PI * time / cycle));
                yield lerpRgb(appearance.ambientPrimaryRgb(), appearance.ambientSecondaryRgb(),
                        factor);
            }
        };
    }

    /**
     * Resolves the current ambient opacity multiplier.
     *
     * @return {@code 0} when disabled; {@code 0.35..1.0} for {@code BREATHE}; {@code 1.0} otherwise
     */
    public static float resolveAmbientAlpha(VehicleAppearance appearance, double timeSeconds) {
        if (appearance == null || !appearance.ambientEnabled()
                || appearance.ambientMode() == AmbientLightMode.OFF) {
            return 0f;
        }
        if (appearance.ambientMode() != AmbientLightMode.BREATHE) {
            return 1f;
        }
        double time = finiteOrZero(timeSeconds);
        double cycle = cycleSeconds(appearance);
        float wave = (float) (0.5 - 0.5 * Math.cos(TWO_PI * time / cycle));
        return 0.35f + 0.65f * wave;
    }

    public static int red(int rgb) {
        return (rgb >> 16) & 0xFF;
    }

    public static int green(int rgb) {
        return (rgb >> 8) & 0xFF;
    }

    public static int blue(int rgb) {
        return rgb & 0xFF;
    }

    /** Packs three channels, clamping non-finite or out-of-range values. */
    public static int pack(float red, float green, float blue) {
        return (channel(red) << 16) | (channel(green) << 8) | channel(blue);
    }

    /** Linear interpolation between two 24-bit colors; {@code t} is clamped to {@code [0,1]}. */
    public static int lerpRgb(int fromRgb, int toRgb, float t) {
        float factor = Float.isFinite(t) ? Math.max(0f, Math.min(1f, t)) : 0f;
        int red = Math.round(red(fromRgb) + (red(toRgb) - red(fromRgb)) * factor);
        int green = Math.round(green(fromRgb) + (green(toRgb) - green(fromRgb)) * factor);
        int blue = Math.round(blue(fromRgb) + (blue(toRgb) - blue(fromRgb)) * factor);
        return (red << 16) | (green << 8) | blue;
    }

    /**
     * HSV to packed RGB. Hue wraps, saturation/value are clamped; non-finite inputs become black.
     */
    public static int hsvToRgb(float hue, float saturation, float value) {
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

    private static int channel(float value) {
        if (!Float.isFinite(value)) {
            return 0;
        }
        return Math.max(0, Math.min(255, Math.round(value * 255f)));
    }

    private static double cycleSeconds(VehicleAppearance appearance) {
        float cycle = appearance.ambientCycleSeconds();
        if (!Float.isFinite(cycle) || cycle < VehicleAppearance.MIN_AMBIENT_CYCLE_SECONDS) {
            return VehicleAppearance.MIN_AMBIENT_CYCLE_SECONDS;
        }
        return Math.min(VehicleAppearance.MAX_AMBIENT_CYCLE_SECONDS, cycle);
    }

    private static double finiteOrZero(double value) {
        return Double.isFinite(value) ? value : 0.0;
    }
}
