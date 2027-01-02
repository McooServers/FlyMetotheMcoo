package dev.flymetothemcoo.core.physics;

/**
 * Immutable vehicle-local oriented-box envelope used by the server-side vehicle↔vehicle
 * collision pass.
 *
 * <p>Coordinates are in blocks relative to the proxy entity feet position {@code (x, y, z)}:
 * {@code +X} is the vehicle's right side, {@code +Y} points up and {@code +Z} is the forward
 * direction used by both physics solvers. All values are already in world scale: model
 * {@code scale}, {@code yaw_offset} and {@code origin_offset} are baked in by
 * {@link dev.flymetothemcoo.core.pack.BBModelCollisionExtractor} before this record is built.</p>
 *
 * <p>The record clamps every component defensively: malformed packs must never turn into a
 * zero-size or non-finite SAT axis. The minimum half extent keeps the collider meaningful for
 * tiny models, while the hard maximum prevents a broken {@code bbmodel} from producing a
 * kilometre-wide collision volume.</p>
 */
public record VehicleCollisionBox(
        float centerX,
        float centerY,
        float centerZ,
        float halfWidth,
        float halfHeight,
        float halfLength,
        AirHitbox.Roof roof) {

    /** Explicit or fallback boxes have no separately measured roof above the hitbox. */
    public VehicleCollisionBox(float centerX, float centerY, float centerZ,
                               float halfWidth, float halfHeight, float halfLength) {
        this(centerX, centerY, centerZ, halfWidth, halfHeight, halfLength, null);
    }

    /** Smallest accepted half extent; a box is never thinner than half a block. */
    public static final float MIN_HALF_EXTENT = 0.25f;
    /** Largest accepted half extent; protects the SAT from absurd model authoring. */
    public static final float MAX_HALF_EXTENT = 32.0f;
    /** Largest accepted centre offset from the proxy feet. */
    public static final float MAX_CENTER_OFFSET = 16.0f;

    /** Neutral one-block cube centred on the feet; fallback of last resort. */
    public static final VehicleCollisionBox UNIT =
            new VehicleCollisionBox(0f, 0.5f, 0f, 0.5f, 0.5f, 0.5f);

    public VehicleCollisionBox {
        centerX = clampCenter(centerX);
        centerY = clampCenter(centerY);
        centerZ = clampCenter(centerZ);
        halfWidth = clampHalf(halfWidth);
        halfHeight = clampHalf(halfHeight);
        halfLength = clampHalf(halfLength);
    }

    /**
     * Builds a conservative box from the vanilla proxy hitbox and the ground
     * {@code body_length}. Used when a pack has no usable {@code .bbmodel} text or when the
     * optional {@code collision_box} block is absent and extraction fails.
     */
    public static VehicleCollisionBox fallbackFromHitbox(float hitboxWidth, float hitboxHeight,
                                                         float bodyLength) {
        float width = Float.isFinite(hitboxWidth) && hitboxWidth > 0f ? hitboxWidth : 1.0f;
        float height = Float.isFinite(hitboxHeight) && hitboxHeight > 0f ? hitboxHeight : 1.0f;
        float length = Float.isFinite(bodyLength) && bodyLength > 0f
                ? bodyLength : Math.max(width, 1.0f);
        float halfHeight = height * 0.5f;
        return new VehicleCollisionBox(0f, halfHeight, 0f,
                width * 0.5f, halfHeight, length * 0.5f);
    }

    /** @return full box width in blocks */
    public float width() {
        return halfWidth * 2.0f;
    }

    /** @return full box height in blocks */
    public float height() {
        return halfHeight * 2.0f;
    }

    /** @return full box length in blocks */
    public float length() {
        return halfLength * 2.0f;
    }

    private static float clampHalf(float value) {
        if (!Float.isFinite(value)) {
            return MIN_HALF_EXTENT;
        }
        return Math.max(MIN_HALF_EXTENT, Math.min(MAX_HALF_EXTENT, value));
    }

    private static float clampCenter(float value) {
        if (!Float.isFinite(value)) {
            return 0f;
        }
        return Math.max(-MAX_CENTER_OFFSET, Math.min(MAX_CENTER_OFFSET, value));
    }
}
