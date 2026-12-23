package dev.flymetothemcoo.api;

/**
 * Immutable per-vehicle airborne tuning capability ranges (API 1.9 / Phase 7C FR-16).
 *
 * <p>Every axis is a closed {@code [min, max]} pair inside the global {@code [-1, 1]} spectrum and
 * must satisfy {@code min <= max}. {@link #FULL} opens the complete spectrum; {@link #LOCKED}
 * disables tuning on every axis. Packs may author narrower per-profile ranges and the platform
 * enforces them server-side on every apply.</p>
 *
 * @param cruiseMin  most lift/glide-biased cruise setting
 * @param cruiseMax  most high-speed-cruise-biased setting
 * @param agilityMin calmest allowed agility setting
 * @param agilityMax most agile allowed setting
 * @param brakingMin softest allowed pitch/braking setting
 * @param brakingMax sharpest allowed pitch/braking setting
 * @param dampingMin lowest allowed damping / translation setting
 * @param dampingMax highest allowed damping / translation setting
 * @param powerMin   most economical throttle setting
 * @param powerMax   most aggressive throttle setting
 * @since 1.9
 */
public record AirTuningBounds(float cruiseMin, float cruiseMax,
                              float agilityMin, float agilityMax,
                              float brakingMin, float brakingMax,
                              float dampingMin, float dampingMax,
                              float powerMin, float powerMax) {

    /** Full unconstrained spectrum across all five axes. */
    public static final AirTuningBounds FULL = new AirTuningBounds(
            -1f, 1f, -1f, 1f, -1f, 1f, -1f, 1f, -1f, 1f);

    /** Every axis locked at stock; airborne tuning is not available for this vehicle. */
    public static final AirTuningBounds LOCKED = new AirTuningBounds(
            0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f);

    /** Creates validated airborne tuning bounds. */
    public AirTuningBounds {
        requireAxis("cruise", cruiseMin, cruiseMax);
        requireAxis("agility", agilityMin, agilityMax);
        requireAxis("braking", brakingMin, brakingMax);
        requireAxis("damping", dampingMin, dampingMax);
        requireAxis("power", powerMin, powerMax);
    }

    /**
     * Clamps every axis of {@code tuning} to this range.
     *
     * @param tuning a tuning draft; {@code null} maps to {@link AirTuning#STOCK}
     * @return the clamped immutable draft, or {@code tuning} when nothing changed
     */
    public AirTuning clamp(AirTuning tuning) {
        AirTuning value = tuning == null ? AirTuning.STOCK : tuning;
        float c = clamp(value.cruise(), cruiseMin, cruiseMax);
        float a = clamp(value.agility(), agilityMin, agilityMax);
        float b = clamp(value.braking(), brakingMin, brakingMax);
        float d = clamp(value.damping(), dampingMin, dampingMax);
        float p = clamp(value.power(), powerMin, powerMax);
        if (c == value.cruise() && a == value.agility() && b == value.braking()
                && d == value.damping() && p == value.power()) {
            return value;
        }
        return new AirTuning(c, a, b, d, p);
    }

    /** {@return true when at least one axis has a non-zero tuning window} */
    public boolean tunable() {
        return cruiseMin != cruiseMax || agilityMin != agilityMax
                || brakingMin != brakingMax || dampingMin != dampingMax
                || powerMin != powerMax;
    }

    private static float clamp(float value, float min, float max) {
        if (!Float.isFinite(value)) {
            return Math.max(min, Math.min(max, 0f));
        }
        return Math.max(min, Math.min(max, value));
    }

    private static void requireAxis(String name, float min, float max) {
        if (!Float.isFinite(min) || !Float.isFinite(max)
                || min < -1f || max > 1f || min > max) {
            throw new IllegalArgumentException("TUNING_INVALID: " + name
                    + " bounds must be finite with -1 <= min <= max <= 1, got ["
                    + min + ", " + max + "]");
        }
    }
}