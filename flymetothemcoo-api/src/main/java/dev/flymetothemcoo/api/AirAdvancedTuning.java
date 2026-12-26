package dev.flymetothemcoo.api;

/**
 * Immutable twelve-axis fixed-wing advanced tuning draft (API 1.13).
 *
 * <p>These axes extend the five {@link AirTuning} axes without changing any existing wire or
 * persistence layout: a fixed-wing airplane stores them in slots {@code 0..11} of the same shared
 * tuning carrier the ground professional modules use, exactly like {@link AirTuning} reuses the
 * five legacy handling slots. Every axis is a signed offset in {@code [-1, 1]} and {@code 0}
 * preserves the pack's stock value.</p>
 *
 * <table>
 *   <caption>Axis semantics</caption>
 *   <tr><th>Axis</th><th>Negative</th><th>Positive</th></tr>
 *   <tr><td>{@code wingCamber}</td><td>symmetric aerobatic inverted-flight wing</td>
 *       <td>high-camber cruise lift</td></tr>
 *   <tr><td>{@code wingAspect}</td><td>low-aspect high-G dogfighter</td>
 *       <td>high-aspect efficient glider/cruiser</td></tr>
 *   <tr><td>{@code knifeEdge}</td><td>looser lateral weathercock</td>
 *       <td>stronger knife-edge lift and fin side force</td></tr>
 *   <tr><td>{@code cornerSpeedBias}</td><td>lower best-turn corner speed</td>
 *       <td>higher corner speed</td></tr>
 *   <tr><td>{@code highSpeedAuthority}</td><td>calmer high-speed stick</td>
 *       <td>crisper high-speed authority</td></tr>
 *   <tr><td>{@code rollResponse}</td><td>softer roll response</td>
 *       <td>sharper roll response</td></tr>
 *   <tr><td>{@code pitchResponse}</td><td>softer pitch response</td>
 *       <td>sharper pitch response</td></tr>
 *   <tr><td>{@code yawResponse}</td><td>softer yaw response</td>
 *       <td>sharper yaw response</td></tr>
 *   <tr><td>{@code assistAutoLevel}</td><td>disable (0)</td><td>full (1)</td></tr>
 *   <tr><td>{@code assistCoordTurn}</td><td>disable (0)</td><td>full (1)</td></tr>
 *   <tr><td>{@code assistAutoTrim}</td><td>disable (0)</td><td>full (1)</td></tr>
 *   <tr><td>{@code assistAoaCushion}</td><td>disable plus a wider stall AoA margin</td>
 *       <td>strong soft AoA guard</td></tr>
 * </table>
 *
 * <p>The canonical constructor rejects non-finite/out-of-range values. Use
 * {@link #sanitize} for arbitrary imported data and {@link #STOCK} for the zero-allocation stock
 * snapshot.</p>
 *
 * @param wingCamber         positive = high-camber cruise lift, negative = symmetric aerobatic wing
 * @param wingAspect         positive = high-aspect efficient glider, negative = low-aspect fighter
 * @param knifeEdge          positive = stronger knife-edge lift and fin side force
 * @param cornerSpeedBias    negative = lower best-turn corner speed, positive = higher corner speed
 * @param highSpeedAuthority negative = calmer high-speed stick, positive = crisper authority
 * @param rollResponse       independent roll response multiplier
 * @param pitchResponse      independent pitch response multiplier
 * @param yawResponse        independent yaw response multiplier
 * @param assistAutoLevel    bipolar blend of the auto-level assist
 * @param assistCoordTurn    bipolar blend of the coordinated-turn assist
 * @param assistAutoTrim     bipolar blend of the auto-trim assist
 * @param assistAoaCushion   bipolar blend of the AoA cushion; negative also widens the stall margin
 * @since 1.13
 */
public record AirAdvancedTuning(
        float wingCamber,
        float wingAspect,
        float knifeEdge,
        float cornerSpeedBias,
        float highSpeedAuthority,
        float rollResponse,
        float pitchResponse,
        float yawResponse,
        float assistAutoLevel,
        float assistCoordTurn,
        float assistAutoTrim,
        float assistAoaCushion) {

    /** Number of advanced axes carried by this record. */
    public static final int AXIS_COUNT = 12;

    /** Every axis at the stock value. */
    public static final AirAdvancedTuning STOCK = new AirAdvancedTuning(
            0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f);

    /** Creates a validated fixed-wing advanced tuning draft. */
    public AirAdvancedTuning {
        wingCamber = requireAxis("wing_camber", wingCamber);
        wingAspect = requireAxis("wing_aspect", wingAspect);
        knifeEdge = requireAxis("knife_edge", knifeEdge);
        cornerSpeedBias = requireAxis("corner_speed_bias", cornerSpeedBias);
        highSpeedAuthority = requireAxis("high_speed_authority", highSpeedAuthority);
        rollResponse = requireAxis("roll_response", rollResponse);
        pitchResponse = requireAxis("pitch_response", pitchResponse);
        yawResponse = requireAxis("yaw_response", yawResponse);
        assistAutoLevel = requireAxis("assist_auto_level", assistAutoLevel);
        assistCoordTurn = requireAxis("assist_coord_turn", assistCoordTurn);
        assistAutoTrim = requireAxis("assist_auto_trim", assistAutoTrim);
        assistAoaCushion = requireAxis("assist_aoa_cushion", assistAoaCushion);
    }

    /**
     * Strict factory identical to the canonical constructor.
     *
     * @param wingCamber         positive = high-camber cruise lift, negative = symmetric wing
     * @param wingAspect         positive = high-aspect glider, negative = low-aspect fighter
     * @param knifeEdge          positive = stronger knife-edge lift
     * @param cornerSpeedBias    negative = lower corner speed, positive = higher corner speed
     * @param highSpeedAuthority negative = calmer high-speed stick, positive = crisper authority
     * @param rollResponse       independent roll response multiplier
     * @param pitchResponse      independent pitch response multiplier
     * @param yawResponse        independent yaw response multiplier
     * @param assistAutoLevel    bipolar blend of the auto-level assist
     * @param assistCoordTurn    bipolar blend of the coordinated-turn assist
     * @param assistAutoTrim     bipolar blend of the auto-trim assist
     * @param assistAoaCushion   bipolar blend of the AoA cushion
     * @return a validated fixed-wing advanced tuning draft
     * @since 1.13
     */
    public static AirAdvancedTuning of(float wingCamber, float wingAspect, float knifeEdge,
                                       float cornerSpeedBias, float highSpeedAuthority,
                                       float rollResponse, float pitchResponse, float yawResponse,
                                       float assistAutoLevel, float assistCoordTurn,
                                       float assistAutoTrim, float assistAoaCushion) {
        return new AirAdvancedTuning(wingCamber, wingAspect, knifeEdge, cornerSpeedBias,
                highSpeedAuthority, rollResponse, pitchResponse, yawResponse, assistAutoLevel,
                assistCoordTurn, assistAutoTrim, assistAoaCushion);
    }

    /**
     * Lossy repair factory: non-finite axes become zero and finite axes are clamped to
     * {@code [-1, 1]}.
     *
     * @param wingCamber         high-camber cruise lift offset
     * @param wingAspect         wing-aspect offset
     * @param knifeEdge          knife-edge lift offset
     * @param cornerSpeedBias    corner-speed offset
     * @param highSpeedAuthority high-speed authority offset
     * @param rollResponse       roll response offset
     * @param pitchResponse      pitch response offset
     * @param yawResponse        yaw response offset
     * @param assistAutoLevel    auto-level blend
     * @param assistCoordTurn    coordinated-turn blend
     * @param assistAutoTrim     auto-trim blend
     * @param assistAoaCushion   AoA cushion blend
     * @return a safe fixed-wing advanced tuning draft, never {@code null}
     * @since 1.13
     */
    public static AirAdvancedTuning sanitize(float wingCamber, float wingAspect, float knifeEdge,
                                             float cornerSpeedBias, float highSpeedAuthority,
                                             float rollResponse, float pitchResponse,
                                             float yawResponse, float assistAutoLevel,
                                             float assistCoordTurn, float assistAutoTrim,
                                             float assistAoaCushion) {
        return new AirAdvancedTuning(
                sanitizeAxis(wingCamber), sanitizeAxis(wingAspect), sanitizeAxis(knifeEdge),
                sanitizeAxis(cornerSpeedBias), sanitizeAxis(highSpeedAuthority),
                sanitizeAxis(rollResponse), sanitizeAxis(pitchResponse), sanitizeAxis(yawResponse),
                sanitizeAxis(assistAutoLevel), sanitizeAxis(assistCoordTurn),
                sanitizeAxis(assistAutoTrim), sanitizeAxis(assistAoaCushion));
    }

    /**
     * {@return true when every axis is finite and inside {@code [-1, 1]}}
     *
     * @since 1.13
     */
    public boolean hasValidAxes() {
        float[] values = toArray();
        for (float value : values) {
            if (!Float.isFinite(value) || value < -1f || value > 1f) {
                return false;
            }
        }
        return true;
    }

    /**
     * {@return true when every axis is zero}
     *
     * @since 1.13
     */
    public boolean isStock() {
        return wingCamber == 0f && wingAspect == 0f && knifeEdge == 0f && cornerSpeedBias == 0f
                && highSpeedAuthority == 0f && rollResponse == 0f && pitchResponse == 0f
                && yawResponse == 0f && assistAutoLevel == 0f && assistCoordTurn == 0f
                && assistAutoTrim == 0f && assistAoaCushion == 0f;
    }

    /**
     * Serializes the axes in server-core order into a fresh array.
     *
     * @return a new twelve-element array in declaration order
     * @since 1.13
     */
    public float[] toArray() {
        return new float[] {
                wingCamber, wingAspect, knifeEdge, cornerSpeedBias, highSpeedAuthority,
                rollResponse, pitchResponse, yawResponse, assistAutoLevel, assistCoordTurn,
                assistAutoTrim, assistAoaCushion};
    }

    /**
     * Builds a draft from a fixed-order array, sanitizing every value.
     *
     * @param values fixed-order source array; {@code null} behaves like an empty array
     * @param offset first index to read
     * @return a safe fixed-wing advanced tuning draft, never {@code null}
     * @since 1.13
     */
    public static AirAdvancedTuning fromArray(float[] values, int offset) {
        float[] source = values == null ? new float[0] : values;
        return sanitize(at(source, offset, 0), at(source, offset, 1), at(source, offset, 2),
                at(source, offset, 3), at(source, offset, 4), at(source, offset, 5),
                at(source, offset, 6), at(source, offset, 7), at(source, offset, 8),
                at(source, offset, 9), at(source, offset, 10), at(source, offset, 11));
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
}
