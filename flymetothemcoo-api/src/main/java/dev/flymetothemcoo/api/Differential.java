package dev.flymetothemcoo.api;

/**
 * Immutable differential snapshot with two explicit semantic families (API 1.8 / FR-16).
 *
 * <p><strong>Stock values</strong> ({@link #stock}) are absolute authored configuration:
 * {@code split} is the AWD front torque share in {@code [0, 1]}, while {@code accel} and
 * {@code coast} are LSD lock factors in {@code [0, 1]} ({@code 0} = open, {@code 1} = fully
 * locked).</p>
 *
 * <p><strong>Offset values</strong> ({@link #offset}) are per-instance tuning deltas in
 * {@code [-1, 1]}, interpreted relative to the stock configuration. The platform adds them to the
 * authored drivetrain values and clamps the final result server-side.</p>
 *
 * @param split AWD front torque share for stock values, or its offset for offset values
 * @param accel power-on LSD lock for stock values, or its offset for offset values
 * @param coast coasting LSD lock for stock values, or its offset for offset values
 * @since 1.8
 */
public record Differential(float split, float accel, float coast) {

    /** All zeros: an open differential in stock semantics, or no change in offset semantics. */
    public static final Differential ZERO = new Differential(0f, 0f, 0f);

    /** Creates an immutable differential snapshot after validating every component. */
    public Differential {
        requireFinite("split", split);
        requireFinite("accel", accel);
        requireFinite("coast", coast);
    }

    /**
     * Builds an absolute stock snapshot.
     *
     * @param split AWD front torque share in {@code [0, 1]}
     * @param accel power-on LSD lock in {@code [0, 1]}
     * @param coast coasting LSD lock in {@code [0, 1]}
     * @return the validated stock snapshot
     * @throws IllegalArgumentException when any value is non-finite or outside {@code [0, 1]}
     * @since 1.8
     */
    public static Differential stock(float split, float accel, float coast) {
        requireUnit("split", split);
        requireUnit("accel", accel);
        requireUnit("coast", coast);
        return new Differential(split, accel, coast);
    }

    /**
     * Builds a tuning offset relative to the stock snapshot.
     *
     * @param split front torque share offset in {@code [-1, 1]}
     * @param accel power-on LSD lock offset in {@code [-1, 1]}
     * @param coast coasting LSD lock offset in {@code [-1, 1]}
     * @return the validated offset snapshot
     * @throws IllegalArgumentException when any value is non-finite or outside {@code [-1, 1]}
     * @since 1.8
     */
    public static Differential offset(float split, float accel, float coast) {
        requireSignedUnit("split", split);
        requireSignedUnit("accel", accel);
        requireSignedUnit("coast", coast);
        return new Differential(split, accel, coast);
    }

    /** {@return true when every component is explicitly finite} */
    public boolean hasFiniteValues() {
        return Float.isFinite(split) && Float.isFinite(accel) && Float.isFinite(coast);
    }

    /** {@return true when every component is zero} */
    public boolean isZero() {
        return split == 0f && accel == 0f && coast == 0f;
    }

    private static void requireFinite(String name, float value) {
        if (!Float.isFinite(value)) {
            throw new IllegalArgumentException("DIFFERENTIAL_INVALID: " + name
                    + " must be finite, got " + value);
        }
    }

    private static void requireUnit(String name, float value) {
        requireFinite(name, value);
        if (value < 0f || value > 1f) {
            throw new IllegalArgumentException("DIFFERENTIAL_INVALID: " + name
                    + " must be within [0, 1], got " + value);
        }
    }

    private static void requireSignedUnit(String name, float value) {
        requireFinite(name, value);
        if (value < -1f || value > 1f) {
            throw new IllegalArgumentException("DIFFERENTIAL_INVALID: " + name
                    + " must be within [-1, 1], got " + value);
        }
    }
}
