package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Verifies the roof-safe downward support scan used by the authoritative vehicle physics. */
class GroundScanTest {

    @Test
    void openSkyReturnsHeightmapInOneStep() {
        double top = GroundScan.findSupportTop(128.0, -64, 64, y -> {
            throw new AssertionError("open sky must not scan downward");
        });
        assertEquals(64.0, top, 1.0E-9);
    }

    @Test
    void exactScanProbesSlabTopInsteadOfTheRawIntegerHeightmap() {
        // A half slab in block y=63 has its collision top at 63.5 while the heightmap reports 64.
        double top = GroundScan.findExactSupportTop(63.0, -64, 64,
                y -> y == 63 ? 63.5 : Double.NaN, 1.1);
        assertEquals(63.5, top, 1.0E-9,
                "a 0.5 step must stay a 0.5 step and never become a full block");
    }

    @Test
    void exactScanKeepsFullBlocksAndRoofSafety() {
        assertEquals(64.0, GroundScan.findExactSupportTop(128.0, -64, 64,
                y -> y == 63 ? 64.0 : Double.NaN, 1.1), 1.0E-9);
        Map<Integer, Double> tops = Map.of(63, 64.0, 84, 85.0, 85, 86.0);
        assertEquals(64.0, GroundScan.findExactSupportTop(70.0, -64, 88,
                y -> tops.getOrDefault(y, Double.NaN), 1.1), 1.0E-9,
                "a roof above the ceiling must never become the wheel support");
    }

    @Test
    void overheadRoofIsNeverSelectedAsGround() {
        // Feet at 70, a roof at 85..86 overhead, real floor top at 64.
        Map<Integer, Double> tops = Map.of(63, 64.0, 84, 85.0, 85, 86.0);
        double top = GroundScan.findSupportTop(70.0, -64, 88,
                y -> tops.getOrDefault(y, Double.NaN));
        assertEquals(64.0, top, 1.0E-9);
    }

    @Test
    void firstSupportingSurfaceWinsAndWallsAreSkipped() {
        // A bridge deck at 80 is above the feet and must be ignored; the floor is 65.
        Map<Integer, Double> tops = Map.of(79, 80.0, 64, 65.0);
        double top = GroundScan.findSupportTop(66.0, -64, 90,
                y -> tops.getOrDefault(y, Double.NaN));
        assertEquals(65.0, top, 1.0E-9);
    }

    @Test
    void emptyColumnBelowFallsBackToMinY() {
        double top = GroundScan.findSupportTop(30.0, -64, 90, y -> Double.NaN);
        assertEquals(-64.0, top, 1.0E-9);
    }

    @Test
    void standingOnBlockTopReturnsThatTop() {
        Map<Integer, Double> tops = Map.of(63, 64.0);
        double top = GroundScan.findSupportTop(64.0, -64, 70,
                y -> tops.getOrDefault(y, Double.NaN));
        assertEquals(64.0, top, 1.0E-9);
    }

    /**
     * P6-14: the old scan walked down past the first (highest) solid block and accepted a face
     * that is buried inside a taller stack. For a two-block wall (y=0 and y=1 full blocks) it
     * therefore reported the lower block top 1.0 as a climbable step, and an OFFROAD
     * {@code step_height=1.0} car climbed 0 → 1 → 2 in a single tick.
     */
    @Test
    void buriedFaceInsideATwoBlockWallIsNeverASupportSurface() {
        Map<Integer, Double> twoBlocks = Map.of(1, 2.0, 0, 1.0);
        assertEquals(-64.0, GroundScan.findExactSupportTop(0.0, -64, 3,
                        y -> twoBlocks.getOrDefault(y, Double.NaN), 1.05),
                1.0E-9, "the 1.0 face under the y=1 block is buried, not a step");
        assertEquals(-64.0, GroundScan.findSupportTop(0.0, -64, 3,
                        y -> twoBlocks.getOrDefault(y, Double.NaN), 1.05),
                1.0E-9, "the heuristic scan must agree with the exact scan");
    }

    @Test
    void buriedFaceInsideAOneAndAHalfBlockWallIsNeverASupportSurface() {
        Map<Integer, Double> wall = Map.of(0, 1.5);
        assertEquals(-64.0, GroundScan.findExactSupportTop(0.0, -64, 2,
                y -> wall.getOrDefault(y, Double.NaN), 1.05), 1.0E-9);
    }

    @Test
    void exposedOneBlockStepAndTheUpperRungOfARealLadderStillWin() {
        Map<Integer, Double> oneStep = Map.of(0, 1.0);
        assertEquals(1.0, GroundScan.findExactSupportTop(0.0, -64, 1,
                y -> oneStep.getOrDefault(y, Double.NaN), 1.05), 1.0E-9,
                "a single exposed 1.0 step must stay climbable");

        Map<Integer, Double> upperRung = Map.of(1, 2.0, 0, 2.0);
        assertEquals(2.0, GroundScan.findExactSupportTop(1.0, -64, 3,
                y -> upperRung.getOrDefault(y, Double.NaN), 1.05), 1.0E-9,
                "standing on the 1.0 rung, the adjacent 2.0 ladder column is the next rung");
        assertEquals(-64.0, GroundScan.findExactSupportTop(0.0, -64, 3,
                y -> upperRung.getOrDefault(y, Double.NaN), 1.05), 1.0E-9,
                "a 2.0 column is not a single 1.0 step from the ground");
    }

    /**
     * P6-14: the exact helper the server step probe now calls. A stacked column must report no
     * support while an adjacent exposed step (or the upper rung of a real ladder) still wins.
     */
    @Test
    void highestExposedSupportTopRejectsBuriedFacesAndKeepsRealSteps() {
        Map<Long, Double> wall = new HashMap<>();
        wall.put(columnKey(0, 1, 0), 2.0);
        wall.put(columnKey(0, 0, 0), 1.0);
        assertEquals(Double.NaN, GroundScan.highestExposedSupportTop(0, 0, 0, 0, 1, -64,
                -1.02, 1.02, (x, y, z) -> wall.getOrDefault(columnKey(x, y, z), Double.NaN)),
                1.0E-9, "the 1.0 face under the y=1 block is buried");

        wall.put(columnKey(1, 0, 0), 1.0);
        assertEquals(1.0, GroundScan.highestExposedSupportTop(0, 1, 0, 0, 1, -64,
                -1.02, 1.02, (x, y, z) -> wall.getOrDefault(columnKey(x, y, z), Double.NaN)),
                1.0E-9, "an adjacent exposed 1.0 step is still a legal rung");

        Map<Long, Double> ladder = new HashMap<>();
        ladder.put(columnKey(0, 0, 0), 1.0);
        ladder.put(columnKey(1, 1, 0), 2.0);
        assertEquals(2.0, GroundScan.highestExposedSupportTop(0, 1, 0, 0, 2, -64,
                0.95, 2.02, (x, y, z) -> ladder.getOrDefault(columnKey(x, y, z), Double.NaN)),
                1.0E-9, "standing on the 1.0 rung, the real 2.0 ladder column must be climbable");

        Map<Long, Double> fence = new HashMap<>();
        fence.put(columnKey(0, 0, 0), 1.5);
        assertEquals(Double.NaN, GroundScan.highestExposedSupportTop(0, 0, 0, 0, 1, -64,
                -1.02, 1.02, (x, y, z) -> fence.getOrDefault(columnKey(x, y, z), Double.NaN)),
                1.0E-9, "a 1.5 fence exceeds step_height=1.0");
    }

    @Test
    void coveringSandColumnsHoldTheFeetInsteadOfReportingVoid() {
        // One, two and three layers of fallen sand covering the feet at y=64.
        Map<Integer, Double> oneLayer = Map.of(64, 65.0);
        Map<Integer, Double> twoLayers = Map.of(65, 66.0, 64, 65.0);
        Map<Integer, Double> threeLayers = Map.of(66, 67.0, 65, 66.0, 64, 65.0);
        for (Map<Integer, Double> column : java.util.List.of(oneLayer, twoLayers, threeLayers)) {
            int columnTop = column.keySet().stream().max(Integer::compareTo).orElse(0) + 2;
            assertEquals(64.0, GroundScan.findExactSupportTop(64.0, -64, columnTop,
                            y -> column.getOrDefault(y, Double.NaN), 0.25, true),
                    1.0E-9, "buried sand must hold the current feet height");
            assertEquals(64.0, GroundScan.findSupportTop(64.0, -64, columnTop,
                            y -> column.getOrDefault(y, Double.NaN), 0.25, true),
                    1.0E-9);
        }
    }

    @Test
    void buriedAwareScanStillReportsVoidOverARealCliff() {
        assertEquals(-64.0, GroundScan.findExactSupportTop(64.0, -64, 65,
                y -> Double.NaN, 0.25, true), 1.0E-9);
        assertEquals(-64.0, GroundScan.findSupportTop(64.0, -64, 65,
                y -> Double.NaN, 0.25, true), 1.0E-9);
    }

    @Test
    void buriedAwareScanStillNeverTurnsAWallIntoAStep() {
        Map<Integer, Double> twoBlocks = Map.of(1, 2.0, 0, 1.0);
        assertEquals(-64.0, GroundScan.findExactSupportTop(0.0, -64, 3,
                y -> twoBlocks.getOrDefault(y, Double.NaN), 1.05, true), 1.0E-9,
                "a wall whose bottom starts above the feet stays unsupported");
        assertEquals(-64.0, GroundScan.findSupportTop(0.0, -64, 3,
                y -> twoBlocks.getOrDefault(y, Double.NaN), 1.05, true), 1.0E-9);
    }

    private static long columnKey(int x, int y, int z) {
        return ((long) x << 40) ^ ((long) (y + 1024) << 20) ^ (z + 1024);
    }
}