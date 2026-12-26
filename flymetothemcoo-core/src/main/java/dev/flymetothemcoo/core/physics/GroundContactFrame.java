package dev.flymetothemcoo.core.physics;

/**
 * Reusable per-tick four-wheel contact frame.
 *
 * <p>The solver used to sanitize and sort the four sampled wheel heights three separate times per
 * tick (support height, terrain attitude and suspension travel). All three consumers only depend
 * on the immutable {@link GroundTerrainSample} and the configured step height, never on the
 * evolving body pose, so one filtered frame can be built at the start of
 * {@link GroundTerrainContact#updateGroundContact} and shared for the rest of the tick. The backing
 * arrays are owned by {@link GroundPhysicsState} so the frame is allocation-free.</p>
 */
final class GroundContactFrame {
    private final double[] heights;
    private final double[] sorted;
    private boolean fourWheel;

    GroundContactFrame(double[] heights, double[] sorted) {
        this.heights = heights;
        this.sorted = sorted;
    }

    void clear() {
        fourWheel = false;
    }

    void markFourWheel() {
        fourWheel = true;
    }

    boolean hasFourWheel() {
        return fourWheel;
    }

    /** Sanitized wheel heights in FL, FR, RL, RR order. */
    double[] heights() {
        return heights;
    }

    /** Sorted copy of the sanitized wheel heights (lower-middle and median lookups). */
    double[] sorted() {
        return sorted;
    }

    double height(int index) {
        return heights[index];
    }

    double sortedAt(int index) {
        return sorted[index];
    }
}
