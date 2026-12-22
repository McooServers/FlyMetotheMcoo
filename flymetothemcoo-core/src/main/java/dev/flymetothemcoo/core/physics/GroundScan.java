package dev.flymetothemcoo.core.physics;

/**
 * Pure downward support-surface scan shared by {@code VehicleRuntime}.
 *
 * <p>The Minecraft {@code MOTION_BLOCKING_NO_LEAVES} heightmap returns the highest blocking block
 * in the whole column. A roof, bridge, cave ceiling or tree above the vehicle would therefore be
 * mistaken for the ground and teleport the vehicle onto it. This helper keeps the O(1) heightmap
 * answer while the vehicle is above every block in its column, and only walks downward when
 * something is overhead.</p>
 */
public final class GroundScan {

    /** Blocks whose top exceeds the feet by more than this are overhead/walls, not support. */
    public static final double OVERHEAD_MARGIN = 0.25;

    /** Returns the highest collision top of the block at {@code blockY}, or NaN when none. */
    @FunctionalInterface
    public interface SurfaceProbe {
        double solidTopAt(int blockY);
    }

    /** Per-column collision-top lookup used by the server step-surface scan (P6-14). */
    @FunctionalInterface
    public interface ColumnSurfaceProbe {
        double solidTopAt(int blockX, int blockY, int blockZ);
    }

    /**
     * Highest <b>exposed</b> collision top over a block-column area (P6-14).
     *
     * <p>The server step resolver must never use a face that is buried inside a taller column:
     * for a two-block wall ({@code y=0} and {@code y=1} full blocks) the lower top at 1.0 is
     * covered by the block above, and accepting it as a 1.0 step let an OFFROAD car climb the
     * whole wall as 0 → 1 → 2 in one tick. Each column is therefore probed from
     * {@code startY} downward and stops at the first solid block: that block is the column's
     * highest collision surface, so its top is either the exposed support (when inside the band)
     * or the column has no usable support at all.</p>
     *
     * <p>Allocation-free; returns {@link Double#NaN} when no column has an exposed top inside
     * {@code [minY, maxY]}.</p>
     */
    public static double highestExposedSupportTop(int minBlockX, int maxBlockX,
                                                  int minBlockZ, int maxBlockZ,
                                                  int startY, int endY,
                                                  double minY, double maxY,
                                                  ColumnSurfaceProbe probe) {
        if (probe == null || !Double.isFinite(minY) || !Double.isFinite(maxY)
                || maxBlockX < minBlockX || maxBlockZ < minBlockZ || startY < endY) {
            return Double.NaN;
        }
        double highest = Double.NEGATIVE_INFINITY;
        for (int blockX = minBlockX; blockX <= maxBlockX; blockX++) {
            for (int blockZ = minBlockZ; blockZ <= maxBlockZ; blockZ++) {
                for (int blockY = startY; blockY >= endY; blockY--) {
                    double top = probe.solidTopAt(blockX, blockY, blockZ);
                    if (!Double.isFinite(top)) {
                        continue;
                    }
                    if (top <= maxY && top >= minY) {
                        highest = Math.max(highest, top);
                    }
                    break;
                }
            }
        }
        return highest == Double.NEGATIVE_INFINITY ? Double.NaN : highest;
    }

    private GroundScan() {
    }

    /**
     * Finds the supporting surface below {@code feetY} without ever picking an overhead roof.
     *
     * @param feetY       vehicle feet Y (authoritative solver output)
     * @param minY        level minimum build height
     * @param columnTopY  {@code level.getHeight(MOTION_BLOCKING_NO_LEAVES, x, z)} value
     * @param probe       collision-top lookup invoked only for the downward scan
     * @return the support top, or {@code minY} when the column is empty below the vehicle
     */
    public static double findSupportTop(double feetY, int minY, int columnTopY,
                                        SurfaceProbe probe) {
        return findSupportTop(feetY, minY, columnTopY, probe, OVERHEAD_MARGIN, false);
    }

    /**
     * Finds the supporting surface below {@code feetY} while allowing a bounded rise.
     *
     * <p>Used by the four-wheel sampler: a front wheel may already sit on a step up to
     * {@code maxRise} above the current feet. The heightmap fast path is kept whenever the whole
     * column is within reach; only columns with blocks above the allowed rise pay for the exact
     * downward scan, which prevents a roof or bridge from being mistaken for the wheel ground.</p>
     *
     * @param maxRise maximum support height above {@code feetY}, in blocks
     */
public static double findSupportTop(double feetY, int minY, int columnTopY,
                                        SurfaceProbe probe, double maxRise) {
        return findSupportTop(feetY, minY, columnTopY, probe, maxRise, false);
    }

    /**
     * Buried-aware support scan.
     *
     * <p>{@code buriedSupport} distinguishes a solid block that <b>contains the vehicle's feet</b>
     * from a wall whose bottom starts above the feet. The former (sand/concrete powder that fell
     * onto a parked vehicle) must report {@code feetY} as the support so gravity never mistakes the
     * vehicle for being 128 blocks in the air; the latter (a two-block wall in front of a wheel)
     * still reports {@code minY}, preserving the P6-14 anti-climb contract.</p>
     */
    public static double findSupportTop(double feetY, int minY, int columnTopY,
                                        SurfaceProbe probe, double maxRise,
                                        boolean buriedSupport) {
        if (!Double.isFinite(feetY) || !Double.isFinite(maxRise)) {
            return minY;
        }
        double ceiling = feetY + Math.max(0.0, maxRise);
        // Heightmap top is fully within reach: O(1) answer for the common case.
        if (columnTopY <= ceiling) {
            return columnTopY;
        }
        int startY = (int) Math.floor(ceiling);
        for (int y = startY; y >= minY; y--) {
            double top = probe.solidTopAt(y);
            if (!Double.isFinite(top)) {
                continue;
            }
            if (top <= ceiling) {
                return top;
            }
            // P6-14: this is the column's highest solid block, but its top is above the allowed
            // rise. A block layer entirely above the ceiling (`y > ceiling`) is an overhead roof
            // and the scan may continue below it. Otherwise the block spans the ceiling and its
            // lower neighbours are buried inside the same column: returning a face below it is
            // exactly how a two-block wall was mistaken for a one-block step.
            if (y > ceiling) {
                continue;
            }
            if (buriedSupport && coversFeet(y, top, feetY)) {
                // The feet are inside this solid block (a fallen sand column or a vehicle parked
                // in a filled trench). Keep the current feet height: no gravity, no upward snap.
                return feetY;
            }
            return minY;
        }
        return minY;
    }

    /**
     * Exact variant used by the ground four-wheel sampler.
     *
     * <p>{@code MOTION_BLOCKING_NO_LEAVES} returns an integer column top: a half slab in block
     * {@code y} still reports {@code y+1}. The wheel sampler needs the real collision top (0.5),
     * otherwise a 0.5 step looks like a full block and the 0.5→1.0 ladder is misclassified. The
     * heightmap's top block is probed once; only a taller obstacle falls back to the bounded
     * downward scan. Full-cube columns behave exactly like {@link #findSupportTop}: one probe,
     * then the O(1) heightmap answer.</p>
     */
    public static double findExactSupportTop(double feetY, int minY, int columnTopY,
                                              SurfaceProbe probe, double maxRise) {
        return findExactSupportTop(feetY, minY, columnTopY, probe, maxRise, false);
    }

    /**
     * Exact buried-aware variant used by the server terrain/wheel probes.
     *
     * <p>When the first solid block of a column contains {@code feetY}, it is a covering block
     * (fallen sand, powder or backfill) rather than a wall: returning {@code minY} there was the
     * root cause of buried vehicles falling through the world. A block whose bottom is above the
     * feet is still a wall and never a support surface.</p>
     */
    public static double findExactSupportTop(double feetY, int minY, int columnTopY,
                                              SurfaceProbe probe, double maxRise,
                                              boolean buriedSupport) {
        if (!Double.isFinite(feetY) || !Double.isFinite(maxRise)) {
            return minY;
        }
        double ceiling = feetY + Math.max(0.0, maxRise);
        int topBlockY = Math.max(minY, columnTopY - 1);
        double top = probe.solidTopAt(topBlockY);
        if (Double.isFinite(top) && top <= ceiling) {
            return top;
        }
        int startY = Math.min((int) Math.floor(ceiling), topBlockY);
        for (int y = startY; y >= minY; y--) {
            double solidTop = probe.solidTopAt(y);
            if (!Double.isFinite(solidTop)) {
                continue;
            }
            if (solidTop <= ceiling) {
                return solidTop;
            }
            // P6-14: never step over the first solid block of the column. When that block spans
            // the ceiling its lower faces are buried (a 2-block wall / a slab that fills the
            // allowed rise); only a block layer completely above the ceiling is a roof to skip.
            if (y > ceiling) {
                continue;
            }
            if (buriedSupport && coversFeet(y, solidTop, feetY)) {
                // Feet inside the block: hold the current height. This is the BUG 1 fix; it can
                // never lift the vehicle because the returned support is exactly {@code feetY}.
                return feetY;
            }
            return minY;
        }
        return minY;
    }

    /**
     * {@return true when the solid block at {@code blockY} starts at or below the feet but its
     * collision top rises above them, i.e. the feet are embedded in that block}
     */
    private static boolean coversFeet(int blockY, double solidTop, double feetY) {
        return blockY <= feetY && solidTop > feetY;
    }
}