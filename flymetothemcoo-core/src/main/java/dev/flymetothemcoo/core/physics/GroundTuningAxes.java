package dev.flymetothemcoo.core.physics;

/**
 * Immutable advanced ground-tuning request axes (Phase 7 Step 2 / FR-16).
 *
 * <p>All values live in the global {@code [-1, 1]} spectrum and are module-ordered: tires,
 * gearing, alignment, anti-roll bars, springs, damping, ride height, aerodynamics, brakes and the
 * limited-slip preload. Stock is every axis at {@code 0}; a value of {@code 0} is guaranteed to
 * leave the historical solver formulas untouched.</p>
 *
 * <p>The record is deliberately separate from {@link VehicleTuning}'s legacy eight axes so every
 * existing eight-axis constructor and getter keeps working unchanged. The canonical constructor
 * rejects non-finite or out-of-range values; {@link #fromArray(float[], int)} offers a lossy repair
 * path for persisted/imported data.</p>
 */
public record GroundTuningAxes(
        float tirePressureFront,
        float tirePressureRear,
        float lowEndTorqueBias,
        float camberFront,
        float camberRear,
        float toeFront,
        float toeRear,
        float arbFront,
        float arbRear,
        float springFront,
        float springRear,
        float dampingBumpFront,
        float dampingBumpRear,
        float dampingReboundFront,
        float dampingReboundRear,
        float rideHeightOffset,
        float downforceFront,
        float downforceRear,
        float brakeFrontBias,
        float brakePressure,
        float lsdPreload) {

    /** Number of advanced axes carried by this record. */
    public static final int AXIS_COUNT = 21;

    /** Every axis at the stock value. */
    public static final GroundTuningAxes STOCK = new GroundTuningAxes(
            0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f,
            0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f);

    /** Lower end of the global spectrum on every axis. */
    public static final GroundTuningAxes MIN = new GroundTuningAxes(
            -1f, -1f, -1f, -1f, -1f, -1f, -1f, -1f, -1f, -1f, -1f,
            -1f, -1f, -1f, -1f, -1f, -1f, -1f, -1f, -1f, -1f);

    /** Upper end of the global spectrum on every axis. */
    public static final GroundTuningAxes MAX = new GroundTuningAxes(
            1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f,
            1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f);

    public GroundTuningAxes {
        tirePressureFront = requireAxis("tire_pressure_front", tirePressureFront);
        tirePressureRear = requireAxis("tire_pressure_rear", tirePressureRear);
        lowEndTorqueBias = requireAxis("low_end_torque_bias", lowEndTorqueBias);
        camberFront = requireAxis("camber_front", camberFront);
        camberRear = requireAxis("camber_rear", camberRear);
        toeFront = requireAxis("toe_front", toeFront);
        toeRear = requireAxis("toe_rear", toeRear);
        arbFront = requireAxis("arb_front", arbFront);
        arbRear = requireAxis("arb_rear", arbRear);
        springFront = requireAxis("spring_front", springFront);
        springRear = requireAxis("spring_rear", springRear);
        dampingBumpFront = requireAxis("damping_bump_front", dampingBumpFront);
        dampingBumpRear = requireAxis("damping_bump_rear", dampingBumpRear);
        dampingReboundFront = requireAxis("damping_rebound_front", dampingReboundFront);
        dampingReboundRear = requireAxis("damping_rebound_rear", dampingReboundRear);
        rideHeightOffset = requireAxis("ride_height_offset", rideHeightOffset);
        downforceFront = requireAxis("downforce_front", downforceFront);
        downforceRear = requireAxis("downforce_rear", downforceRear);
        brakeFrontBias = requireAxis("brake_front_bias", brakeFrontBias);
        brakePressure = requireAxis("brake_pressure", brakePressure);
        lsdPreload = requireAxis("lsd_preload", lsdPreload);
    }

    /** {@return true when every advanced axis is exactly stock} */
    public boolean isStock() {
        return tirePressureFront == 0f && tirePressureRear == 0f && lowEndTorqueBias == 0f
                && camberFront == 0f && camberRear == 0f && toeFront == 0f && toeRear == 0f
                && arbFront == 0f && arbRear == 0f && springFront == 0f && springRear == 0f
                && dampingBumpFront == 0f && dampingBumpRear == 0f
                && dampingReboundFront == 0f && dampingReboundRear == 0f
                && rideHeightOffset == 0f && downforceFront == 0f && downforceRear == 0f
                && brakeFrontBias == 0f && brakePressure == 0f && lsdPreload == 0f;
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
            case 0 -> tirePressureFront;
            case 1 -> tirePressureRear;
            case 2 -> lowEndTorqueBias;
            case 3 -> camberFront;
            case 4 -> camberRear;
            case 5 -> toeFront;
            case 6 -> toeRear;
            case 7 -> arbFront;
            case 8 -> arbRear;
            case 9 -> springFront;
            case 10 -> springRear;
            case 11 -> dampingBumpFront;
            case 12 -> dampingBumpRear;
            case 13 -> dampingReboundFront;
            case 14 -> dampingReboundRear;
            case 15 -> rideHeightOffset;
            case 16 -> downforceFront;
            case 17 -> downforceRear;
            case 18 -> brakeFrontBias;
            case 19 -> brakePressure;
            case 20 -> lsdPreload;
            default -> 0f;
        };
    }

    /** Serializes the axes in fixed codec order into a fresh array. */
    public float[] toArray() {
        return new float[] {
                tirePressureFront, tirePressureRear, lowEndTorqueBias, camberFront, camberRear,
                toeFront, toeRear, arbFront, arbRear, springFront, springRear,
                dampingBumpFront, dampingBumpRear, dampingReboundFront, dampingReboundRear,
                rideHeightOffset, downforceFront, downforceRear, brakeFrontBias, brakePressure,
                lsdPreload};
    }

    /**
     * Builds axes from a fixed-order array, repairing non-finite/out-of-range entries to the legal
     * spectrum. Used by persistence and import paths where a single bad value must not drop the
     * whole vehicle.
     */
    public static GroundTuningAxes fromArray(float[] values, int offset) {
        float[] safe = new float[AXIS_COUNT];
        for (int index = 0; index < AXIS_COUNT; index++) {
            int source = offset + index;
            safe[index] = values == null || source < 0 || source >= values.length
                    ? 0f : sanitizeAxis(values[source]);
        }
        return new GroundTuningAxes(
                safe[0], safe[1], safe[2], safe[3], safe[4], safe[5], safe[6], safe[7], safe[8],
                safe[9], safe[10], safe[11], safe[12], safe[13], safe[14], safe[15], safe[16],
                safe[17], safe[18], safe[19], safe[20]);
    }

    /** Clamps every axis into {@code spec}'s per-axis window. */
    public GroundTuningAxes clampTo(GroundAdvancedTuningSpec spec) {
        GroundAdvancedTuningSpec effective = spec == null
                ? GroundAdvancedTuningSpec.FULL : spec;
        float[] value = toArray();
        float[] minimum = effective.min().toArray();
        float[] maximum = effective.max().toArray();
        for (int index = 0; index < AXIS_COUNT; index++) {
            value[index] = Math.max(minimum[index], Math.min(maximum[index], value[index]));
        }
        return fromArray(value, 0);
    }

    /** Builds a copy with one axis replaced; mainly useful for tests and external editors. */
    public GroundTuningAxes withAxis(int index, float value) {
        float[] values = toArray();
        if (index >= 0 && index < AXIS_COUNT) {
            values[index] = value;
        }
        return fromArray(values, 0);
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
