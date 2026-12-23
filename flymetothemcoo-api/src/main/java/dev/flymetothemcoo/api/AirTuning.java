package dev.flymetothemcoo.api;

/**
 * Immutable five-axis airborne tuning draft (API 1.9 / Phase 7C FR-16).
 *
 * <p>Each axis is a signed offset in {@code [-1, 1]} relative to the pack's stock flight model.
 * The same five slots intentionally drive all three flight families; the physical meaning is
 * profile-specific:</p>
 *
 * <table>
 *   <caption>Profile semantics</caption>
 *   <tr><th>Axis</th><th>AIRPLANE</th><th>HELICOPTER / ROTORCRAFT</th>
 *       <th>SPACESHIP</th></tr>
 *   <tr><td>{@code cruise}</td><td>high-speed low-drag cruise (+) vs short-field
 *       lift/glide (-)</td><td>climb/vertical authority (+) vs forward cruise
 *       boost (-)</td><td>top speed (+) vs acceleration (-)</td></tr>
 *   <tr><td>{@code agility}</td><td>aerobatic roll/yaw authority (+) vs calm cruise
 *       (-)</td><td>tilt response (+) vs attitude damping (-)</td><td>three-axis agility
 *       (+)</td></tr>
 *   <tr><td>{@code braking}</td><td>sharp pitch / strong braking (+)</td><td>lateral
 *       translation / braking authority (+)</td><td>braking and reverse authority
 *       (+)</td></tr>
 *   <tr><td>{@code damping}</td><td>stronger flight-control damping (+)</td><td>stronger
 *       yaw authority (+) vs rotational damping (-)</td><td>strafe and vertical authority
 *       (+)</td></tr>
 *   <tr><td>{@code power}</td><td>aggressive spool/fuel burn (+) vs economical smooth
 *       throttle (-)</td><td>same</td><td>same</td></tr>
 * </table>
 *
 * <p>The canonical constructor rejects non-finite/out-of-range values. Use
 * {@link #sanitize} for arbitrary imported data and {@link #STOCK} for the zero-allocation
 * stock snapshot.</p>
 *
 * @param cruise  high-speed/low-drag cruise offset in {@code [-1, 1]}
 * @param agility aerobatic/agility offset in {@code [-1, 1]}
 * @param braking pitch/braking authority offset in {@code [-1, 1]}
 * @param damping flight-control damping offset in {@code [-1, 1]}
 * @param power   engine power/fuel-burn offset in {@code [-1, 1]}
 * @since 1.9
 */
public record AirTuning(float cruise, float agility, float braking, float damping, float power) {

    /** Every airborne axis at the stock value. */
    public static final AirTuning STOCK = new AirTuning(0f, 0f, 0f, 0f, 0f);

    /** Creates a validated airborne tuning draft. */
    public AirTuning {
        cruise = requireAxis("cruise", cruise);
        agility = requireAxis("agility", agility);
        braking = requireAxis("braking", braking);
        damping = requireAxis("damping", damping);
        power = requireAxis("power", power);
    }

    /**
     * Strict factory identical to the canonical constructor.
     *
     * @param cruise  high-speed/low-drag cruise offset in {@code [-1, 1]}
     * @param agility aerobatic/agility offset in {@code [-1, 1]}
     * @param braking pitch/braking authority offset in {@code [-1, 1]}
     * @param damping flight-control damping offset in {@code [-1, 1]}
     * @param power   engine power/fuel-burn offset in {@code [-1, 1]}
     * @return a validated airborne tuning draft
     */
    public static AirTuning of(float cruise, float agility, float braking, float damping,
                               float power) {
        return new AirTuning(cruise, agility, braking, damping, power);
    }

    /**
     * Lossy repair factory: non-finite axes become zero and finite axes are clamped to
     * {@code [-1, 1]}.
     *
     * @param cruise  high-speed/low-drag cruise offset
     * @param agility aerobatic/agility offset
     * @param braking pitch/braking authority offset
     * @param damping flight-control damping offset
     * @param power   engine power/fuel-burn offset
     * @return a safe airborne tuning draft, never {@code null}
     */
    public static AirTuning sanitize(float cruise, float agility, float braking, float damping,
                                     float power) {
        return new AirTuning(sanitizeAxis(cruise), sanitizeAxis(agility), sanitizeAxis(braking),
                sanitizeAxis(damping), sanitizeAxis(power));
    }

    /**
     * {@return true when every axis is finite and inside {@code [-1, 1]}}
     */
    public boolean hasValidAxes() {
        return validAxis(cruise) && validAxis(agility) && validAxis(braking)
                && validAxis(damping) && validAxis(power);
    }

    /**
     * {@return true when every axis is zero}
     */
    public boolean isStock() {
        return cruise == 0f && agility == 0f && braking == 0f && damping == 0f && power == 0f;
    }

    /**
     * Serializes the axes in server-core order into a fresh array.
     *
     * @return a new five-element array in {@code cruise, agility, braking, damping, power} order
     */
    public float[] toArray() {
        return new float[] {cruise, agility, braking, damping, power};
    }

    /**
     * Builds a draft from a fixed-order array, sanitizing every value.
     *
     * @param values fixed-order source array; {@code null} behaves like an empty array
     * @param offset first index to read
     * @return a safe airborne tuning draft, never {@code null}
     */
    public static AirTuning fromArray(float[] values, int offset) {
        float[] source = values == null ? new float[0] : values;
        return sanitize(at(source, offset, 0), at(source, offset, 1), at(source, offset, 2),
                at(source, offset, 3), at(source, offset, 4));
    }

    private static float at(float[] values, int offset, int index) {
        int source = offset + index;
        return source < 0 || source >= values.length ? 0f : values[source];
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