package dev.flymetothemcoo.api;

/**
 * Immutable advanced ground-vehicle tuning draft (API 1.9 / Phase 7 Step 2 FR-16).
 *
 * <p>This record mirrors the platform's full 21-axis advanced tuning module in the same order as
 * the server core, so a third-party editor can expose every axis without touching core types.
 * {@code downforceFront}, {@code downforceRear} and {@code lsdPreload} are physically
 * non-negative and live in {@code [0, 1]}; the other eighteen axes are signed offsets in
 * {@code [-1, 1]}. Stock is every axis at {@code 0}.</p>
 *
 * <p>The canonical constructor rejects non-finite or out-of-range values. Imports from files,
 * clipboard share codes or third-party editors should use {@link #sanitize} or
 * {@link #fromArray(float[], int)} first; the server still clamps each axis to the vehicle's
 * authored advanced window on apply.</p>
 *
 * @param tirePressureFront front tyre pressure offset in {@code [-1, 1]}
 * @param tirePressureRear  rear tyre pressure offset in {@code [-1, 1]}
 * @param lowEndTorque      low-end torque bias in {@code [-1, 1]}
 * @param camberFront       front camber offset in {@code [-1, 1]}
 * @param camberRear        rear camber offset in {@code [-1, 1]}
 * @param toeFront          front toe offset in {@code [-1, 1]}
 * @param toeRear           rear toe offset in {@code [-1, 1]}
 * @param arbFront          front anti-roll-bar stiffness in {@code [-1, 1]}
 * @param arbRear           rear anti-roll-bar stiffness in {@code [-1, 1]}
 * @param springFront       front spring stiffness in {@code [-1, 1]}
 * @param springRear        rear spring stiffness in {@code [-1, 1]}
 * @param bumpFront         front compression damping in {@code [-1, 1]}
 * @param bumpRear          rear compression damping in {@code [-1, 1]}
 * @param reboundFront      front rebound damping in {@code [-1, 1]}
 * @param reboundRear       rear rebound damping in {@code [-1, 1]}
 * @param rideHeight        static ride-height offset in {@code [-1, 1]}
 * @param downforceFront    front downforce in {@code [0, 1]} (negative values are invalid)
 * @param downforceRear     rear downforce in {@code [0, 1]} (negative values are invalid)
 * @param brakeFrontBias    front/rear brake-bias offset in {@code [-1, 1]}
 * @param brakePressure     brake-pressure offset in {@code [-1, 1]}
 * @param lsdPreload        limited-slip preload in {@code [0, 1]}
 * @since 1.9
 */
public record GroundAdvancedTuning(
        float tirePressureFront,
        float tirePressureRear,
        float lowEndTorque,
        float camberFront,
        float camberRear,
        float toeFront,
        float toeRear,
        float arbFront,
        float arbRear,
        float springFront,
        float springRear,
        float bumpFront,
        float bumpRear,
        float reboundFront,
        float reboundRear,
        float rideHeight,
        float downforceFront,
        float downforceRear,
        float brakeFrontBias,
        float brakePressure,
        float lsdPreload) {

    /** Number of advanced axes carried by this record. */
    public static final int AXIS_COUNT = 21;

    /** Every advanced axis at the stock value. */
    public static final GroundAdvancedTuning STOCK = new GroundAdvancedTuning(
            0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f);

    /** Creates a validated 21-axis advanced tuning draft. */
    public GroundAdvancedTuning {
        tirePressureFront = requireSigned("tirePressureFront", tirePressureFront);
        tirePressureRear = requireSigned("tirePressureRear", tirePressureRear);
        lowEndTorque = requireSigned("lowEndTorque", lowEndTorque);
        camberFront = requireSigned("camberFront", camberFront);
        camberRear = requireSigned("camberRear", camberRear);
        toeFront = requireSigned("toeFront", toeFront);
        toeRear = requireSigned("toeRear", toeRear);
        arbFront = requireSigned("arbFront", arbFront);
        arbRear = requireSigned("arbRear", arbRear);
        springFront = requireSigned("springFront", springFront);
        springRear = requireSigned("springRear", springRear);
        bumpFront = requireSigned("bumpFront", bumpFront);
        bumpRear = requireSigned("bumpRear", bumpRear);
        reboundFront = requireSigned("reboundFront", reboundFront);
        reboundRear = requireSigned("reboundRear", reboundRear);
        rideHeight = requireSigned("rideHeight", rideHeight);
        downforceFront = requireNonNegative("downforceFront", downforceFront);
        downforceRear = requireNonNegative("downforceRear", downforceRear);
        brakeFrontBias = requireSigned("brakeFrontBias", brakeFrontBias);
        brakePressure = requireSigned("brakePressure", brakePressure);
        lsdPreload = requireNonNegative("lsdPreload", lsdPreload);
    }

    /**
     * Strict factory identical to the canonical constructor.
     *
     * @param tirePressureFront front tyre pressure offset in {@code [-1, 1]}
     * @param tirePressureRear  rear tyre pressure offset in {@code [-1, 1]}
     * @param lowEndTorque      low-end torque bias in {@code [-1, 1]}
     * @param camberFront       front camber offset in {@code [-1, 1]}
     * @param camberRear        rear camber offset in {@code [-1, 1]}
     * @param toeFront          front toe offset in {@code [-1, 1]}
     * @param toeRear           rear toe offset in {@code [-1, 1]}
     * @param arbFront          front anti-roll-bar stiffness in {@code [-1, 1]}
     * @param arbRear           rear anti-roll-bar stiffness in {@code [-1, 1]}
     * @param springFront       front spring stiffness in {@code [-1, 1]}
     * @param springRear        rear spring stiffness in {@code [-1, 1]}
     * @param bumpFront         front compression damping in {@code [-1, 1]}
     * @param bumpRear          rear compression damping in {@code [-1, 1]}
     * @param reboundFront      front rebound damping in {@code [-1, 1]}
     * @param reboundRear       rear rebound damping in {@code [-1, 1]}
     * @param rideHeight        static ride-height offset in {@code [-1, 1]}
     * @param downforceFront    front downforce in {@code [0, 1]}
     * @param downforceRear     rear downforce in {@code [0, 1]}
     * @param brakeFrontBias    front/rear brake-bias offset in {@code [-1, 1]}
     * @param brakePressure     brake-pressure offset in {@code [-1, 1]}
     * @param lsdPreload        limited-slip preload in {@code [0, 1]}
     * @return a validated advanced tuning draft
     */
    public static GroundAdvancedTuning of(
            float tirePressureFront, float tirePressureRear, float lowEndTorque,
            float camberFront, float camberRear, float toeFront, float toeRear,
            float arbFront, float arbRear, float springFront, float springRear,
            float bumpFront, float bumpRear, float reboundFront, float reboundRear,
            float rideHeight, float downforceFront, float downforceRear,
            float brakeFrontBias, float brakePressure, float lsdPreload) {
        return new GroundAdvancedTuning(tirePressureFront, tirePressureRear, lowEndTorque,
                camberFront, camberRear, toeFront, toeRear, arbFront, arbRear, springFront,
                springRear, bumpFront, bumpRear, reboundFront, reboundRear, rideHeight,
                downforceFront, downforceRear, brakeFrontBias, brakePressure, lsdPreload);
    }

    /**
     * Lossy repair factory for imported data: non-finite axes become zero, signed axes are
     * clamped to {@code [-1, 1]} and the three non-negative axes are clamped to {@code [0, 1]}.
     *
     * @return a safe advanced tuning draft, never {@code null}
     */
    public static GroundAdvancedTuning sanitize(
            float tirePressureFront, float tirePressureRear, float lowEndTorque,
            float camberFront, float camberRear, float toeFront, float toeRear,
            float arbFront, float arbRear, float springFront, float springRear,
            float bumpFront, float bumpRear, float reboundFront, float reboundRear,
            float rideHeight, float downforceFront, float downforceRear,
            float brakeFrontBias, float brakePressure, float lsdPreload) {
        return new GroundAdvancedTuning(
                sanitizeSigned(tirePressureFront), sanitizeSigned(tirePressureRear),
                sanitizeSigned(lowEndTorque), sanitizeSigned(camberFront),
                sanitizeSigned(camberRear), sanitizeSigned(toeFront), sanitizeSigned(toeRear),
                sanitizeSigned(arbFront), sanitizeSigned(arbRear), sanitizeSigned(springFront),
                sanitizeSigned(springRear), sanitizeSigned(bumpFront), sanitizeSigned(bumpRear),
                sanitizeSigned(reboundFront), sanitizeSigned(reboundRear),
                sanitizeSigned(rideHeight), sanitizeNonNegative(downforceFront),
                sanitizeNonNegative(downforceRear), sanitizeSigned(brakeFrontBias),
                sanitizeSigned(brakePressure), sanitizeNonNegative(lsdPreload));
    }

    /** {@return true when every axis is exactly stock} */
    public boolean isStock() {
        for (float value : toArray()) {
            if (value != 0f) {
                return false;
            }
        }
        return true;
    }

    /** {@return true when every axis is finite and inside its documented window} */
    public boolean hasValidAxes() {
        float[] values = toArray();
        for (int index = 0; index < values.length; index++) {
            if (!Float.isFinite(values[index]) || !insideWindow(index, values[index])) {
                return false;
            }
        }
        return true;
    }

    /**
     * Returns the axis value at {@code index}.
     *
     * @param index zero-based axis index
     * @return the axis value, or {@code 0} when the index is out of range
     */
    public float axis(int index) {
        return switch (index) {
            case 0 -> tirePressureFront;
            case 1 -> tirePressureRear;
            case 2 -> lowEndTorque;
            case 3 -> camberFront;
            case 4 -> camberRear;
            case 5 -> toeFront;
            case 6 -> toeRear;
            case 7 -> arbFront;
            case 8 -> arbRear;
            case 9 -> springFront;
            case 10 -> springRear;
            case 11 -> bumpFront;
            case 12 -> bumpRear;
            case 13 -> reboundFront;
            case 14 -> reboundRear;
            case 15 -> rideHeight;
            case 16 -> downforceFront;
            case 17 -> downforceRear;
            case 18 -> brakeFrontBias;
            case 19 -> brakePressure;
            case 20 -> lsdPreload;
            default -> 0f;
        };
    }

    /**
     * Serializes the axes in fixed server-core order into a fresh array.
     *
     * @return a new 21-element array in server-core axis order
     */
    public float[] toArray() {
        return new float[] {tirePressureFront, tirePressureRear, lowEndTorque, camberFront,
                camberRear, toeFront, toeRear, arbFront, arbRear, springFront, springRear,
                bumpFront, bumpRear, reboundFront, reboundRear, rideHeight, downforceFront,
                downforceRear, brakeFrontBias, brakePressure, lsdPreload};
    }

    /**
     * Builds axes from a fixed-order array, repairing illegal entries to the documented window.
     * A {@code null} array or a short range fills the missing values with stock.
     *
     * @param values fixed-order source array; {@code null} behaves like an empty array
     * @param offset first index to read
     * @return a safe advanced tuning draft, never {@code null}
     */
    public static GroundAdvancedTuning fromArray(float[] values, int offset) {
        float[] source = values == null ? new float[0] : values;
        return sanitize(
                at(source, offset, 0), at(source, offset, 1), at(source, offset, 2),
                at(source, offset, 3), at(source, offset, 4), at(source, offset, 5),
                at(source, offset, 6), at(source, offset, 7), at(source, offset, 8),
                at(source, offset, 9), at(source, offset, 10), at(source, offset, 11),
                at(source, offset, 12), at(source, offset, 13), at(source, offset, 14),
                at(source, offset, 15), at(source, offset, 16), at(source, offset, 17),
                at(source, offset, 18), at(source, offset, 19), at(source, offset, 20));
    }

    /**
     * Builds a copy with one axis replaced; other axes are preserved.
     *
     * @param index zero-based axis index
     * @param value replacement value
     * @return a new advanced tuning draft
     */
    public GroundAdvancedTuning withAxis(int index, float value) {
        float[] values = toArray();
        if (index >= 0 && index < AXIS_COUNT) {
            values[index] = value;
        }
        return fromArray(values, 0);
    }

    private static boolean insideWindow(int index, float value) {
        boolean nonNegative = index == 16 || index == 17 || index == 20;
        return nonNegative ? value >= 0f && value <= 1f : value >= -1f && value <= 1f;
    }

    private static float at(float[] values, int offset, int index) {
        int source = offset + index;
        return source < 0 || source >= values.length ? 0f : values[source];
    }

    private static float requireSigned(String name, float value) {
        if (!Float.isFinite(value) || value < -1f || value > 1f) {
            throw new IllegalArgumentException("TUNING_INVALID: " + name
                    + " must be finite and within [-1, 1], got " + value);
        }
        return value == 0f ? 0f : value;
    }

    private static float requireNonNegative(String name, float value) {
        if (!Float.isFinite(value) || value < 0f || value > 1f) {
            throw new IllegalArgumentException("TUNING_INVALID: " + name
                    + " must be finite and within [0, 1], got " + value);
        }
        return value == 0f ? 0f : value;
    }

    private static float sanitizeSigned(float value) {
        if (!Float.isFinite(value)) {
            return 0f;
        }
        float clamped = Math.max(-1f, Math.min(1f, value));
        return clamped == 0f ? 0f : clamped;
    }

    private static float sanitizeNonNegative(float value) {
        if (!Float.isFinite(value)) {
            return 0f;
        }
        float clamped = Math.max(0f, Math.min(1f, value));
        return clamped == 0f ? 0f : clamped;
    }
}