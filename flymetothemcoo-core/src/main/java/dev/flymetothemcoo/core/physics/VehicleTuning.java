package dev.flymetothemcoo.core.physics;

/**
 * Immutable per-instance ground vehicle tuning (Phase 7B / FR-16).
 *
 * <p>Eight zero-sum axes live inside the global {@code [-1, 1]} spectrum. The five base axes
 * reshape the stock handling envelope through {@link GroundTuningMath}; the three optional
 * differential axes only apply when the pack declares an opt-in {@link DriveLayout} drivetrain.
 * All values are validated strictly: non-finite values and out-of-range numbers are rejected by
 * the canonical constructor, while {@link #sanitize} offers a lossy repair path for persisted or
 * imported data.</p>
 *
 * <p>{@code -0.0f} is normalized to {@code +0.0f} in every constructor so record equality and
 * NBT sparse storage never treat two visually identical stock values as different.</p>
 *
 * @param gearRatio     final-drive offset: negative = shorter (more acceleration, less top speed)
 * @param driftBalance  grip/drift balance: negative = stable grip, positive = loose rear
 * @param brakeBias     brake balance: negative = front/foot bias, positive = rear/handbrake bias
 * @param suspension    suspension stiffness: negative = soft, positive = stiff
 * @param steeringRatio steering ratio: negative = calm highway steering, positive = agile
 * @param diffSplit     AWD front torque share offset (AWD only)
 * @param diffAccel     power-on LSD lock offset (any declared drivetrain)
 * @param diffCoast     coast LSD lock offset (any declared drivetrain)
 * @param presetName    optional human-readable preset name (control characters stripped)
 */
public record VehicleTuning(
        float gearRatio,
        float driftBalance,
        float brakeBias,
        float suspension,
        float steeringRatio,
        float diffSplit,
        float diffAccel,
        float diffCoast,
        String presetName) {

    /** Longest persisted display name, in characters. */
    public static final int MAX_PRESET_NAME_CHARS = 48;

    /** All eight axes at the stock value and an empty name. */
    public static final VehicleTuning STOCK =
            new VehicleTuning(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, "");

    public VehicleTuning {
        gearRatio = requireAxis("gear_ratio", gearRatio);
        driftBalance = requireAxis("drift_balance", driftBalance);
        brakeBias = requireAxis("brake_bias", brakeBias);
        suspension = requireAxis("suspension", suspension);
        steeringRatio = requireAxis("steering_ratio", steeringRatio);
        diffSplit = requireAxis("diff_split", diffSplit);
        diffAccel = requireAxis("diff_accel", diffAccel);
        diffCoast = requireAxis("diff_coast", diffCoast);
        presetName = normalizeName(presetName);
    }

    /**
     * Repairs arbitrary imported values instead of rejecting them: non-finite axes become zero and
     * finite axes are clamped to {@code [-1, 1]}. The preset name is normalized exactly like the
     * canonical constructor.
     */
    public static VehicleTuning sanitize(float gearRatio, float driftBalance, float brakeBias,
                                         float suspension, float steeringRatio, float diffSplit,
                                         float diffAccel, float diffCoast, String presetName) {
        return new VehicleTuning(
                sanitizeAxis(gearRatio), sanitizeAxis(driftBalance), sanitizeAxis(brakeBias),
                sanitizeAxis(suspension), sanitizeAxis(steeringRatio), sanitizeAxis(diffSplit),
                sanitizeAxis(diffAccel), sanitizeAxis(diffCoast), presetName);
    }

    /** {@return true when every axis is finite and inside the global {@code [-1, 1]} spectrum} */
    public boolean hasValidAxes() {
        return validAxis(gearRatio) && validAxis(driftBalance) && validAxis(brakeBias)
                && validAxis(suspension) && validAxis(steeringRatio) && validAxis(diffSplit)
                && validAxis(diffAccel) && validAxis(diffCoast);
    }

    /** {@return true when all eight numeric axes are zero (the preset name is ignored)} */
    public boolean isStock() {
        return gearRatio == 0f && driftBalance == 0f && brakeBias == 0f && suspension == 0f
                && steeringRatio == 0f && diffSplit == 0f && diffAccel == 0f && diffCoast == 0f;
    }

    /**
     * Clamps the five base axes to the vehicle's authored bounds and enforces drivetrain
     * capability invariants: no drivetrain zeroes every differential axis, and a non-AWD layout
     * zeroes {@code diffSplit}.
     *
     * @return the normalized tuning; {@code this} when nothing changed
     */
    public VehicleTuning clampTo(GroundTuningBounds bounds, DriveLayout drivetrain) {
        GroundTuningBounds effectiveBounds = bounds == null ? GroundTuningBounds.FULL : bounds;
        float g = effectiveBounds.clampGear(gearRatio);
        float d = effectiveBounds.clampDrift(driftBalance);
        float b = effectiveBounds.clampBrake(brakeBias);
        float s = effectiveBounds.clampSuspension(suspension);
        float t = effectiveBounds.clampSteering(steeringRatio);
        float split = drivetrain == null ? 0f : diffSplit;
        float accel = drivetrain == null ? 0f : diffAccel;
        float coast = drivetrain == null ? 0f : diffCoast;
        if (drivetrain == null || drivetrain.type() != DriveLayout.Type.AWD) {
            split = 0f;
        }
        if (g == gearRatio && d == driftBalance && b == brakeBias && s == suspension
                && t == steeringRatio && split == diffSplit && accel == diffAccel
                && coast == diffCoast) {
            return this;
        }
        return new VehicleTuning(g, d, b, s, t, split, accel, coast, presetName);
    }

    /**
     * Normalizes a preset name: control characters are removed and the result is capped at
     * {@link #MAX_PRESET_NAME_CHARS} characters and trimmed.
     */
    public static String normalizeName(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder(Math.min(raw.length(), MAX_PRESET_NAME_CHARS));
        int kept = 0;
        for (int index = 0; index < raw.length() && kept < MAX_PRESET_NAME_CHARS; index++) {
            char c = raw.charAt(index);
            if (Character.isISOControl(c)) {
                continue;
            }
            builder.append(c);
            kept++;
        }
        return builder.toString().trim();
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
        return Math.max(-1f, Math.min(1f, value)) == 0f ? 0f
                : Math.max(-1f, Math.min(1f, value));
    }

    private static boolean validAxis(float value) {
        return Float.isFinite(value) && value >= -1f && value <= 1f;
    }
}
