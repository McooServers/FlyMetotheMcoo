package dev.flymetothemcoo.api;

/**
 * Immutable five-axis ground-vehicle tuning draft (API 1.8 / Phase 7B FR-16).
 *
 * <p>All axes live in the global {@code [-1, 1]} spectrum and are offsets relative to the
 * vehicle's stock handling: negative gear ratio is shorter (more acceleration, less top speed),
 * positive drift balance loosens the rear, positive brake bias shifts towards the rear, positive
 * suspension stiffens the chassis and positive steering ratio quickens the response.</p>
 *
 * <p>The canonical constructor rejects non-finite or out-of-range values. Imports from files,
 * clipboard share codes or third-party editors should use {@link #sanitize} first; platform code
 * still clamps the draft to the vehicle's authored {@link GroundTuningBounds} on apply.</p>
 *
 * @param gearRatio     final-drive offset in {@code [-1, 1]}
 * @param driftBalance  grip/drift balance offset in {@code [-1, 1]}
 * @param brakeBias     brake-balance offset in {@code [-1, 1]}
 * @param suspension    suspension-stiffness offset in {@code [-1, 1]}
 * @param steeringRatio steering-ratio offset in {@code [-1, 1]}
 * @since 1.8
 */
public record GroundTuning(float gearRatio, float driftBalance, float brakeBias, float suspension,
                           float steeringRatio) {

    /** Every axis at the stock value. */
    public static final GroundTuning STOCK = new GroundTuning(0f, 0f, 0f, 0f, 0f);

    /** Creates a validated ground tuning draft. */
    public GroundTuning {
        gearRatio = requireAxis("gearRatio", gearRatio);
        driftBalance = requireAxis("driftBalance", driftBalance);
        brakeBias = requireAxis("brakeBias", brakeBias);
        suspension = requireAxis("suspension", suspension);
        steeringRatio = requireAxis("steeringRatio", steeringRatio);
    }

    /**
     * Strict factory; identical to the canonical constructor and kept for readability at call
     * sites that build a draft from trusted values.
     *
     * @return a validated tuning draft
     * @throws IllegalArgumentException when any axis is non-finite or outside {@code [-1, 1]}
     * @since 1.8
     */
    public static GroundTuning of(float gearRatio, float driftBalance, float brakeBias,
                                  float suspension, float steeringRatio) {
        return new GroundTuning(gearRatio, driftBalance, brakeBias, suspension, steeringRatio);
    }

    /**
     * Lossy repair factory for imported third-party data: non-finite axes become zero and finite
     * axes are clamped to {@code [-1, 1]}.
     *
     * @return a safe tuning draft; never {@code null}
     * @since 1.8
     */
    public static GroundTuning sanitize(float gearRatio, float driftBalance, float brakeBias,
                                        float suspension, float steeringRatio) {
        return new GroundTuning(sanitizeAxis(gearRatio), sanitizeAxis(driftBalance),
                sanitizeAxis(brakeBias), sanitizeAxis(suspension), sanitizeAxis(steeringRatio));
    }

    /**
     * {@return true when every axis is explicitly finite and inside {@code [-1, 1]}}
     *
     * <p>The canonical constructor already rejects illegal values; this defensive check keeps
     * future deserialization paths that may bypass the record constructor safe.</p>
     *
     * @since 1.8
     */
    public boolean hasValidAxes() {
        return validAxis(gearRatio) && validAxis(driftBalance) && validAxis(brakeBias)
                && validAxis(suspension) && validAxis(steeringRatio);
    }

    /** {@return true when every axis is zero} */
    public boolean isStock() {
        return gearRatio == 0f && driftBalance == 0f && brakeBias == 0f && suspension == 0f
                && steeringRatio == 0f;
    }

    /**
     * Clamps every axis to {@code bounds}; a {@code null} bounds value behaves like
     * {@link GroundTuningBounds#FULL}.
     *
     * @param bounds allowed range; {@code null} maps to {@link GroundTuningBounds#FULL}
     * @return the clamped draft, or {@code this} when nothing changed
     * @since 1.8
     */
    public GroundTuning clampTo(GroundTuningBounds bounds) {
        GroundTuningBounds effective = bounds == null ? GroundTuningBounds.FULL : bounds;
        return effective.clamp(this);
    }

    private static float requireAxis(String name, float value) {
        if (!Float.isFinite(value) || value < -1f || value > 1f) {
            throw new IllegalArgumentException("TUNING_INVALID: " + name
                    + " must be finite and within [-1, 1], got " + value);
        }
        return value == 0f ? 0f : value;
    }

    private static float sanitizeAxis(float value) {
        if (!Float.isFinite(value)) {
            return 0f;
        }
        float clamped = Math.max(-1f, Math.min(1f, value));
        return clamped == 0f ? 0f : clamped;
    }

    private static boolean validAxis(float value) {
        return Float.isFinite(value) && value >= -1f && value <= 1f;
    }
}
