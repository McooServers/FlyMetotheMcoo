package dev.flymetothemcoo.core.physics;

/**
 * Immutable fixed-wing advanced-tuning request axes (API 1.13 / FR-16).
 *
 * <p>These twelve axes extend the five legacy airborne axes without changing the persisted
 * eight-axis layout: an airplane stores them in slots {@code 0..11} of the same
 * {@link GroundTuningAxes} carrier that ground vehicles use for their professional modules.
 * Slots {@code 12..20} stay zero for airplanes, exactly like slots {@code 5..7} of
 * {@link VehicleTuning} stay zero for every air profile.</p>
 *
 * <p>All values live in the global {@code [-1, 1]} spectrum and are normalized so {@code -0.0f}
 * becomes {@code +0.0f}. Stock is every axis at {@code 0}, which guarantees the historical
 * fixed-wing formulas stay bit-for-bit untouched. The four assist axes are bipolar: {@code -1}
 * disables the assist, {@code 0} preserves the pack value and {@code +1} drives it to full.</p>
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
 */
public record AirAdvancedAxes(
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
    public static final AirAdvancedAxes STOCK = new AirAdvancedAxes(
            0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f);

    /** Lower end of the global spectrum on every axis. */
    public static final AirAdvancedAxes MIN = new AirAdvancedAxes(
            -1f, -1f, -1f, -1f, -1f, -1f, -1f, -1f, -1f, -1f, -1f, -1f);

    /** Upper end of the global spectrum on every axis. */
    public static final AirAdvancedAxes MAX = new AirAdvancedAxes(
            1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f);

    public AirAdvancedAxes {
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

    /** {@return true when every advanced axis is exactly stock} */
    public boolean isStock() {
        return wingCamber == 0f && wingAspect == 0f && knifeEdge == 0f && cornerSpeedBias == 0f
                && highSpeedAuthority == 0f && rollResponse == 0f && pitchResponse == 0f
                && yawResponse == 0f && assistAutoLevel == 0f && assistCoordTurn == 0f
                && assistAutoTrim == 0f && assistAoaCushion == 0f;
    }

    /** {@return true when every numeric axis is finite and inside {@code [-1, 1]}} */
    public boolean hasValidAxes() {
        float[] values = toArray();
        for (float value : values) {
            if (!Float.isFinite(value) || value < -1f || value > 1f) {
                return false;
            }
        }
        return true;
    }

    /** Returns the axis value at {@code index} or {@code 0} when out of range. */
    public float axis(int index) {
        return switch (index) {
            case 0 -> wingCamber;
            case 1 -> wingAspect;
            case 2 -> knifeEdge;
            case 3 -> cornerSpeedBias;
            case 4 -> highSpeedAuthority;
            case 5 -> rollResponse;
            case 6 -> pitchResponse;
            case 7 -> yawResponse;
            case 8 -> assistAutoLevel;
            case 9 -> assistCoordTurn;
            case 10 -> assistAutoTrim;
            case 11 -> assistAoaCushion;
            default -> 0f;
        };
    }

    /** Serializes the axes in fixed codec order into a fresh array. */
    public float[] toArray() {
        return new float[] {
                wingCamber, wingAspect, knifeEdge, cornerSpeedBias, highSpeedAuthority,
                rollResponse, pitchResponse, yawResponse, assistAutoLevel, assistCoordTurn,
                assistAutoTrim, assistAoaCushion};
    }

    /**
     * Builds axes from a fixed-order array, repairing non-finite/out-of-range entries to the legal
     * spectrum. Used by persistence and import paths where a single bad value must not drop the
     * whole vehicle.
     */
    public static AirAdvancedAxes fromArray(float[] values, int offset) {
        float[] safe = new float[AXIS_COUNT];
        for (int index = 0; index < AXIS_COUNT; index++) {
            int source = offset + index;
            safe[index] = values == null || source < 0 || source >= values.length
                    ? 0f : sanitizeAxis(values[source]);
        }
        return new AirAdvancedAxes(
                safe[0], safe[1], safe[2], safe[3], safe[4], safe[5], safe[6], safe[7], safe[8],
                safe[9], safe[10], safe[11]);
    }

    /** Builds a copy with one axis replaced; mainly useful for tests and external editors. */
    public AirAdvancedAxes withAxis(int index, float value) {
        float[] values = toArray();
        if (index >= 0 && index < AXIS_COUNT) {
            values[index] = value;
        }
        return fromArray(values, 0);
    }

    /**
     * Reads the fixed-wing axes from the shared carrier slots {@code 0..11}. Slots {@code 12..20}
     * are ignored so leftover ground data can never leak into a fixed-wing model.
     *
     * @param axes shared tuning carrier; {@code null} maps to {@link GroundTuningAxes#STOCK}
     * @return the fixed-wing axes stored in the carrier, never {@code null}
     */
    public static AirAdvancedAxes fromGroundAxes(GroundTuningAxes axes) {
        GroundTuningAxes value = axes == null ? GroundTuningAxes.STOCK : axes;
        if (value.isStock()) {
            return STOCK;
        }
        return new AirAdvancedAxes(
                value.axis(0), value.axis(1), value.axis(2), value.axis(3), value.axis(4),
                value.axis(5), value.axis(6), value.axis(7), value.axis(8), value.axis(9),
                value.axis(10), value.axis(11));
    }

    /**
     * Writes the fixed-wing axes into slots {@code 0..11} of a shared carrier; slots
     * {@code 12..20} are always zero so a fixed-wing instance never claims a ground module.
     *
     * @return a fresh carrier holding this record's axes, never {@code null}
     */
    public GroundTuningAxes toGroundAxes() {
        if (isStock()) {
            return GroundTuningAxes.STOCK;
        }
        return new GroundTuningAxes(
                wingCamber, wingAspect, knifeEdge, cornerSpeedBias, highSpeedAuthority,
                rollResponse, pitchResponse, yawResponse, assistAutoLevel, assistCoordTurn,
                assistAutoTrim, assistAoaCushion,
                0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f);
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
