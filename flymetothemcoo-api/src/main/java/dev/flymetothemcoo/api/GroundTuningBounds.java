package dev.flymetothemcoo.api;

/**
 * Immutable per-vehicle tuning capability ranges (API 1.8 / Phase 7B FR-16).
 *
 * <p>Every axis is a closed {@code [min, max]} pair inside the global {@code [-1, 1]} spectrum and
 * must satisfy {@code min <= max}. {@link #FULL} opens the complete spectrum; {@link #LOCKED}
 * disables tuning on every axis. Packs may author narrower ranges and the platform enforces them
 * server-side on every apply.</p>
 *
 * @param gearMin       shortest allowed gear-ratio offset
 * @param gearMax       tallest allowed gear-ratio offset
 * @param driftMin      most grip-biased allowed drift balance
 * @param driftMax      most drift-biased allowed drift balance
 * @param brakeMin      most front/stable allowed brake bias
 * @param brakeMax      most rear/handbrake allowed brake bias
 * @param suspensionMin softest allowed suspension setting
 * @param suspensionMax stiffest allowed suspension setting
 * @param steeringMin   calmest allowed steering ratio
 * @param steeringMax   most agile allowed steering ratio
 * @since 1.8
 */
public record GroundTuningBounds(float gearMin, float gearMax, float driftMin, float driftMax,
                                 float brakeMin, float brakeMax, float suspensionMin,
                                 float suspensionMax, float steeringMin, float steeringMax) {

    /** Full unconstrained spectrum across all five axes. */
    public static final GroundTuningBounds FULL = new GroundTuningBounds(
            -1f, 1f, -1f, 1f, -1f, 1f, -1f, 1f, -1f, 1f);

    /** Every axis locked at stock; tuning is not available for this vehicle. */
    public static final GroundTuningBounds LOCKED = new GroundTuningBounds(
            0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f);

    /** Creates validated ground tuning bounds. */
    public GroundTuningBounds {
        requireAxis("gear", gearMin, gearMax);
        requireAxis("drift", driftMin, driftMax);
        requireAxis("brake", brakeMin, brakeMax);
        requireAxis("suspension", suspensionMin, suspensionMax);
        requireAxis("steering", steeringMin, steeringMax);
    }

    /**
     * Clamps every axis of {@code tuning} to this range.
     *
     * @param tuning a tuning draft; {@code null} maps to {@link GroundTuning#STOCK}
     * @return the clamped immutable draft, or {@code tuning} when nothing changed
     * @since 1.8
     */
    public GroundTuning clamp(GroundTuning tuning) {
        GroundTuning value = tuning == null ? GroundTuning.STOCK : tuning;
        float gear = clamp(value.gearRatio(), gearMin, gearMax);
        float drift = clamp(value.driftBalance(), driftMin, driftMax);
        float brake = clamp(value.brakeBias(), brakeMin, brakeMax);
        float suspensionValue = clamp(value.suspension(), suspensionMin, suspensionMax);
        float steering = clamp(value.steeringRatio(), steeringMin, steeringMax);
        if (gear == value.gearRatio() && drift == value.driftBalance()
                && brake == value.brakeBias() && suspensionValue == value.suspension()
                && steering == value.steeringRatio()) {
            return value;
        }
        return new GroundTuning(gear, drift, brake, suspensionValue, steering);
    }

    /** {@return true when at least one axis has a non-zero tuning window} */
    public boolean tunable() {
        return gearMin != gearMax || driftMin != driftMax || brakeMin != brakeMax
                || suspensionMin != suspensionMax || steeringMin != steeringMax;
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
