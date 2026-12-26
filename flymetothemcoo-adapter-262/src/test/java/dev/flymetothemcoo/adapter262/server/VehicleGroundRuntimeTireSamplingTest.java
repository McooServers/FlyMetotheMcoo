package dev.flymetothemcoo.adapter262.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.physics.AxleGrip;
import dev.flymetothemcoo.core.physics.GroundTerrainSample;
import dev.flymetothemcoo.core.physics.TireType;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Stage 4: near-range four-wheel grip sampling is decoupled from the drift transport flag. */
class VehicleGroundRuntimeTireSamplingTest {
    @BeforeAll
    static void bootstrapGame() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void nearRangeSamplingIsActiveForControlOrMotionRegardlessOfDrift() {
        assertTrue(VehicleGroundRuntime.shouldSampleTireGrips(true, 0.0),
                "a controlled vehicle must sample per-wheel grip even when stationary");
        assertTrue(VehicleGroundRuntime.shouldSampleTireGrips(false, 0.051),
                "a coasting vehicle above the motion threshold must sample per-wheel grip");
        assertFalse(VehicleGroundRuntime.shouldSampleTireGrips(false, 0.05),
                "an unmanned stationary LOD fallback keeps the single centre grip");
    }

    @Test
    void wheelGripsStayIdenticalBeforeAndAfterDriftFlagRelease() {
        BlockState grass = Blocks.GRASS_BLOCK.defaultBlockState();
        float[] heights = {64f, 64f, 64f, 64f};
        BlockState[] supports = {grass, grass, grass, grass};
        float[] gripsBefore = new float[4];
        float[] gripsAfter = new float[4];
        boolean[] dryWheel = {false, false, false, false};

        // Active near-range sampling: hasControl/speed only; there is no drift parameter anymore.
        boolean tiresBefore = VehicleGroundRuntime.shouldSampleTireGrips(true, 20.0);
        boolean tiresAfter = VehicleGroundRuntime.shouldSampleTireGrips(true, 20.0);
        GroundTerrainSample before = VehicleGroundRuntime.assembleFourWheelSample(
                0.6f, heights, supports, 0f, false, TireType.DEFAULT,
                tiresBefore, false, 0f, dryWheel, gripsBefore);
        GroundTerrainSample after = VehicleGroundRuntime.assembleFourWheelSample(
                0.6f, heights, supports, 0f, false, TireType.DEFAULT,
                tiresAfter, false, 0f, dryWheel, gripsAfter);

        assertEquals(0.82f, before.frontGrip(), 1.0E-6f,
                "DEFAULT tyres on grass sample the DIRT surface grip");
        assertEquals(0.82f, before.rearGrip(), 1.0E-6f);
        assertEquals(before, after, "releasing the drift flag must not change sampled grips");
        assertEquals(before.frontGrip(), after.frontGrip(), 1.0E-6f);
        assertEquals(before.rearGrip(), after.rearGrip(), 1.0E-6f);
    }

    @Test
    void wetGripIsAppliedForRainIndependentOfDriftAndCustomTyresSampleToo() {
        BlockState grass = Blocks.GRASS_BLOCK.defaultBlockState();
        float[] heights = {64f, 64f, 64f, 64f};
        BlockState[] supports = {grass, grass, grass, grass};
        float[] grips = new float[4];
        boolean[] allRaining = {true, true, true, true};
        float rain = 0.8f;

        GroundTerrainSample wet = VehicleGroundRuntime.assembleFourWheelSample(
                0.6f, heights, supports, 0f, false, TireType.DEFAULT,
                true, true, rain, allRaining, grips);
        float expectedWet = AxleGrip.wetGrip(0.82f, rain);
        assertEquals(expectedWet, wet.frontGrip(), 1.0E-6f,
                "rain must wet the sampled road grip outside DriftPayload frames too");
        assertEquals(expectedWet, wet.rearGrip(), 1.0E-6f);

        GroundTerrainSample race = VehicleGroundRuntime.assembleFourWheelSample(
                0.6f, heights, supports, 0f, false, TireType.RACE,
                true, false, 0f, new boolean[4], grips);
        assertEquals(0.63f, race.frontGrip(), 1.0E-6f,
                "custom tyres keep their own per-wheel road grip (RACE on grass)");

        GroundTerrainSample parked = VehicleGroundRuntime.assembleFourWheelSample(
                0.6f, heights, supports, 0f, false, TireType.DEFAULT,
                false, false, 0f, new boolean[4], grips);
        assertEquals(GroundTerrainSample.defaultGrip(0.6f), parked.frontGrip(), 1.0E-6f,
                "unmanned stationary LOD retains the centre-friction fallback");
    }
}
