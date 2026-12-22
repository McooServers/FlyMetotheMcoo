package dev.flymetothemcoo.core.render;

/**
 * Pure merge/fallback policy for the buried-vehicle multi-point light sampling.
 *
 * <p>Minecraft extracts one packed light value from the entity's light probe. When a falling
 * block (sand, concrete powder) covers a vehicle, that single probe can sit inside an opaque
 * block and the light engine returns {@code 0}, which renders the whole BBModel black. The
 * renderer samples several points around the vehicle body and feeds the maxima into this class;
 * the class itself stays free of Minecraft types so every branch is unit-testable.</p>
 *
 * <p>Policy:</p>
 * <ul>
 *   <li>anchor visible → pass the vanilla packed light through unchanged (this also keeps dark
 *       caves in air dark; a {@code 0} value is not treated as an error);</li>
 *   <li>anchor occluded and any envelope sample lit → use the brightest sampled point, so a
 *       half-buried car immediately recovers daylight or torch light;</li>
 *   <li>anchor occluded and every envelope sample dark → when all sample blocks occlude, the car
 *       is fully enclosed in solid falling blocks: return the low readable floor, never pure
 *       black;</li>
 *   <li>otherwise keep the vanilla value.</li>
 * </ul>
 */
public final class PackedLightResolver {

    /** Block-light component of the low readable floor for a fully buried vehicle. */
    public static final int MIN_READABLE_BLOCK_LIGHT = 5;

    /** Sky-light component of the low readable floor for a fully buried vehicle. */
    public static final int MIN_READABLE_SKY_LIGHT = 0;

    private static final int BLOCK_SHIFT = 4;
    private static final int SKY_SHIFT = 20;
    private static final int LIGHT_MASK = 15;

    private PackedLightResolver() {
    }

    /**
     * Resolves the packed light used for the whole vehicle model.
     *
     * @param vanillaPackedLight packed light sampled at the vanilla entity probe
     * @param anchorOccluded     {@code true} when the probe block occludes light (solid sand etc.)
     * @param maxBlockLight      brightest block-light value among the envelope samples (0..15)
     * @param maxSkyLight        brightest sky-light value among the envelope samples (0..15)
     * @param fullyEnclosed      {@code true} when every envelope sample position is occluding
     * @return the packed light for the one model draw call
     */
    public static int resolve(int vanillaPackedLight, boolean anchorOccluded,
                              int maxBlockLight, int maxSkyLight, boolean fullyEnclosed) {
        if (!anchorOccluded) {
            return vanillaPackedLight;
        }
        int block = clampLight(maxBlockLight);
        int sky = clampLight(maxSkyLight);
        if (block > 0 || sky > 0) {
            return pack(block, sky);
        }
        if (fullyEnclosed) {
            return floorPackedLight();
        }
        return vanillaPackedLight;
    }

    /** {@return the low readable packed light used when a vehicle is fully buried} */
    public static int floorPackedLight() {
        return pack(MIN_READABLE_BLOCK_LIGHT, MIN_READABLE_SKY_LIGHT);
    }

    /** Packs block/sky light exactly like {@code LightCoordsUtil.pack}. */
    public static int pack(int blockLight, int skyLight) {
        return (clampLight(blockLight) << BLOCK_SHIFT)
                | (clampLight(skyLight) << SKY_SHIFT);
    }

    /** Extracts the block-light component from a packed value. */
    public static int block(int packedLight) {
        return (packedLight >> BLOCK_SHIFT) & LIGHT_MASK;
    }

    /** Extracts the sky-light component from a packed value. */
    public static int sky(int packedLight) {
        return (packedLight >> SKY_SHIFT) & LIGHT_MASK;
    }

    private static int clampLight(int value) {
        return Math.max(0, Math.min(LIGHT_MASK, value));
    }
}
