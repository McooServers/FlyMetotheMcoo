package dev.flymetothemcoo.adapter262.client.render;

import dev.flymetothemcoo.core.render.PackedLightResolver;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Multi-point vehicle envelope light sampler for the client proxy renderer.
 *
 * <p>Vanilla samples one packed-light value at the entity's light probe. A sand/concrete-powder
 * block that lands on a vehicle can bury that probe in an opaque block and return {@code 0},
 * blacking out the whole BBModel even when the roof or one side is still exposed. This sampler
 * keeps the vanilla value on the fast path and only probes six fixed envelope points when the
 * anchor block occludes light. All mutable positions are reused, so the hot render path performs
 * no heap allocation. The merge/fallback decision itself lives in pure
 * {@link PackedLightResolver}.</p>
 */
public final class VehicleLightSampler {
    private static final int SAMPLE_COUNT = 6;
    private static final double TOP_NEAR = 0.25;
    private static final double TOP_FAR = 1.0;
    private static final double SIDE_MARGIN = 0.35;
    private static final double SIDE_HEIGHT_FRACTION = 0.65;

    private final BlockPos.MutableBlockPos anchorPos = new BlockPos.MutableBlockPos();
    private final BlockPos.MutableBlockPos samplePos = new BlockPos.MutableBlockPos();
    private int maxBlockLight;
    private int maxSkyLight;
    private int occludedSamples;

    /**
     * Resolves the packed light for one proxy draw.
     *
     * @param entity            proxy entity being rendered
     * @param vanillaPackedLight light sampled by {@code EntityRenderer} at the probe
     * @return packed light for the BBModel
     */
    public int resolve(Entity entity, int vanillaPackedLight) {
        if (entity == null) {
            return vanillaPackedLight;
        }
        Level level = entity.level();
        if (level == null) {
            return vanillaPackedLight;
        }
        // Mirrors Entity#getLightProbePosition (eye position) without allocating a Vec3/BlockPos
        // on the per-entity hot path.
        anchorPos.set(entity.getX(), entity.getEyeY(), entity.getZ());
        if (!occludes(level.getBlockState(anchorPos))) {
            return vanillaPackedLight;
        }
        AABB box = entity.getBoundingBox();
        double centerX = (box.minX + box.maxX) * 0.5;
        double centerZ = (box.minZ + box.maxZ) * 0.5;
        double sideY = box.minY + (box.maxY - box.minY) * SIDE_HEIGHT_FRACTION;
        maxBlockLight = 0;
        maxSkyLight = 0;
        occludedSamples = 0;

        sample(level, centerX, box.maxY + TOP_NEAR, centerZ);
        sample(level, centerX, box.maxY + TOP_FAR, centerZ);
        sample(level, centerX, sideY, box.minZ - SIDE_MARGIN);
        sample(level, centerX, sideY, box.maxZ + SIDE_MARGIN);
        sample(level, box.minX - SIDE_MARGIN, sideY, centerZ);
        sample(level, box.maxX + SIDE_MARGIN, sideY, centerZ);

        return PackedLightResolver.resolve(vanillaPackedLight, true,
                maxBlockLight, maxSkyLight, occludedSamples >= SAMPLE_COUNT);
    }

    private void sample(Level level, double x, double y, double z) {
        samplePos.set(x, y, z);
        if (occludes(level.getBlockState(samplePos))) {
            occludedSamples++;
        }
        int packedLight = LightCoordsUtil.getLightCoords(level, samplePos);
        maxBlockLight = Math.max(maxBlockLight, LightCoordsUtil.block(packedLight));
        maxSkyLight = Math.max(maxSkyLight, LightCoordsUtil.sky(packedLight));
    }

    private static boolean occludes(BlockState state) {
        return state != null && (state.isSolidRender() || state.canOcclude());
    }
}
