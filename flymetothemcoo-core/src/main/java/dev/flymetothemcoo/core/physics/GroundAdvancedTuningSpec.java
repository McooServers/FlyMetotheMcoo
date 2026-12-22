package dev.flymetothemcoo.core.physics;

/**
 * Per-vehicle allowed window for the advanced ground-tuning axes.
 *
 * <p>The global {@code [-1, 1]} spectrum is the outer safety envelope; this spec is the inner
 * pack-authored envelope. Packs that do not author advanced bounds inherit {@link #FULL}, so every
 * existing vehicle stays behaviour-identical while a future pack can narrow an individual axis
 * with the same {@code [min, max]} shape used by {@link GroundTuningBounds}.</p>
 *
 * @param min lower bound per axis
 * @param max upper bound per axis
 */
public record GroundAdvancedTuningSpec(GroundTuningAxes min, GroundTuningAxes max) {

    /** Complete spectrum: every axis may move across {@code [-1, 1]}. */
    public static final GroundAdvancedTuningSpec FULL =
            new GroundAdvancedTuningSpec(GroundTuningAxes.MIN, GroundTuningAxes.MAX);

    /** Every axis locked at stock. */
    public static final GroundAdvancedTuningSpec LOCKED =
            new GroundAdvancedTuningSpec(GroundTuningAxes.STOCK, GroundTuningAxes.STOCK);

    public GroundAdvancedTuningSpec {
        min = min == null ? GroundTuningAxes.MIN : min;
        max = max == null ? GroundTuningAxes.MAX : max;
        float[] minimum = min.toArray();
        float[] maximum = max.toArray();
        for (int index = 0; index < GroundTuningAxes.AXIS_COUNT; index++) {
            if (minimum[index] > maximum[index]) {
                throw new IllegalArgumentException(
                        "GROUND_INVALID: advanced tuning bounds min > max on axis " + index);
            }
        }
    }

    /** {@return true when at least one axis has a non-zero window} */
    public boolean tunable() {
        return !min.equals(max);
    }
}
