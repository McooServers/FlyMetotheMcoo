package dev.flymetothemcoo.core.physics;

/**
 * Per-vehicle allowed tuning bounds inside the global {@code [-1, 1]} zero-sum spectrum.
 *
 * <p>Each ground profile defines a default sub-range (for example, {@link GroundProfile#OFFROAD}
 * keeps {@code suspension} in the soft end of the spectrum while {@link GroundProfile#RACE}
 * reserves the stiff end), and packs may override any axis in {@code ground.tuning_bounds}.</p>
 *
 * <p>Every axis is a closed {@code [min, max]} pair validated strictly: values must be finite and
 * inside {@code [-1, 1]}, and {@code min <= max}. {@link #FULL} leaves the complete spectrum open,
 * while {@link #LOCKED} disables tuning on every axis for a specific vehicle.</p>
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
 */
public record GroundTuningBounds(
        float gearMin, float gearMax,
        float driftMin, float driftMax,
        float brakeMin, float brakeMax,
        float suspensionMin, float suspensionMax,
        float steeringMin, float steeringMax) {

    /** Full unconstrained spectrum across all five axes. */
    public static final GroundTuningBounds FULL = new GroundTuningBounds(
            -1f, 1f, -1f, 1f, -1f, 1f, -1f, 1f, -1f, 1f);

    /** Every axis locked at the stock value; the vehicle rejects all tuning in {@code [-1, 1]}. */
    public static final GroundTuningBounds LOCKED = new GroundTuningBounds(
            0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f);

    public GroundTuningBounds {
        requireAxis("gear_ratio", gearMin, gearMax);
        requireAxis("drift_balance", driftMin, driftMax);
        requireAxis("brake_bias", brakeMin, brakeMax);
        requireAxis("suspension", suspensionMin, suspensionMax);
        requireAxis("steering_ratio", steeringMin, steeringMax);
    }

    /** Returns the built-in default tuning sub-range for {@code profile}; null maps to {@link #FULL}. */
    public static GroundTuningBounds defaultsFor(GroundProfile profile) {
        if (profile == null) {
            return FULL;
        }
        return switch (profile) {
            case STREET -> new GroundTuningBounds(
                    -0.70f, 0.70f,
                    -0.60f, 0.65f,
                    -0.70f, 0.70f,
                    -0.75f, 0.70f,
                    -0.70f, 0.70f);
            case RACE -> new GroundTuningBounds(
                    -0.60f, 0.90f,
                    -0.90f, 0.25f,
                    -0.90f, 0.30f,
                    0.00f, 0.95f,
                    -0.60f, 0.80f);
            case OFFROAD -> new GroundTuningBounds(
                    -1.00f, 0.25f,
                    -0.40f, 0.50f,
                    -0.60f, 0.60f,
                    -1.00f, 0.20f,
                    -0.60f, 0.50f);
        };
    }

    /** Clamps {@code value} to the gear-ratio axis. */
    public float clampGear(float value) {
        return clamp(value, gearMin, gearMax);
    }

    /** Clamps {@code value} to the drift-balance axis. */
    public float clampDrift(float value) {
        return clamp(value, driftMin, driftMax);
    }

    /** Clamps {@code value} to the brake-bias axis. */
    public float clampBrake(float value) {
        return clamp(value, brakeMin, brakeMax);
    }

    /** Clamps {@code value} to the suspension axis. */
    public float clampSuspension(float value) {
        return clamp(value, suspensionMin, suspensionMax);
    }

    /** Clamps {@code value} to the steering-ratio axis. */
    public float clampSteering(float value) {
        return clamp(value, steeringMin, steeringMax);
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
            throw new IllegalArgumentException("GROUND_INVALID: tuning_bounds." + name
                    + " must be finite with -1 <= min <= max <= 1, got [" + min + ", " + max + "]");
        }
    }
}
