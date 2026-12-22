package dev.flymetothemcoo.adapter262.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Verifies the block classification used by the loose-surface resistance sampler against the
 * real vanilla block registry. {@link Bootstrap} initializes the block registry but does not load
 * the vanilla datapack block tags, so tag-driven cases are asserted only when the environment has
 * them bound instead of fabricating a global tag hack.
 */
class VehicleGroundRuntimeLooseResistanceTest {
    @BeforeAll
    static void bootstrapGame() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void classifiesGravelAsOne() {
        assertEquals(1f, VehicleGroundRuntime.looseResistance(Blocks.GRAVEL.defaultBlockState()));
    }

    @Test
    void hardenedSurfacesHaveNoLooseResistance() {
        assertEquals(0f, VehicleGroundRuntime.looseResistance(
                Blocks.CONCRETE.white().defaultBlockState()));
        assertEquals(0f, VehicleGroundRuntime.looseResistance(Blocks.STONE.defaultBlockState()));
        assertEquals(0f, VehicleGroundRuntime.looseResistance(Blocks.ICE.defaultBlockState()));
    }

    @Test
    void classifiesTaggedLooseBlocksWhenVanillaTagsAreBound() {
        assumeTrue(Blocks.SAND.defaultBlockState().is(BlockTags.SAND),
                "vanilla block tags are not bound in the unit-test bootstrap");
        assertEquals(1.5f, VehicleGroundRuntime.looseResistance(Blocks.SAND.defaultBlockState()));
        assertEquals(1.5f, VehicleGroundRuntime.looseResistance(
                Blocks.RED_SAND.defaultBlockState()));
        assertEquals(1f, VehicleGroundRuntime.looseResistance(
                Blocks.CONCRETE_POWDER.white().defaultBlockState()));
    }
}
