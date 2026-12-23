package dev.flymetothemcoo.core.physics;

/**
 * Pure-Java per-tick terrain sample consumed by {@link GroundPhysicsSolver}.
 *
 * <p>{@code surfaceFriction} mirrors vanilla {@code Block#getFriction()} (stone/grass {@code 0.6},
 * sand {@code 0.8}, ice {@code 0.98}) and is normalized to {@code [0.4, 1.0]}. The four wheel
 * heights are the collision-top Y of each wheel column; {@code hasFourWheelHeights=false} means
 * the runtime fell back to a single center sample (distant or dormant vehicle).
 * {@code looseDrag} is the mean contact resistance of the four tyres (0 hard/ice,
 * 1 gravel, 1.5 sand), independent of grip.</p>
 */
public record GroundTerrainSample(
        float surfaceFriction,
        boolean hasFourWheelHeights,
        float flHeight,
        float frHeight,
        float rlHeight,
        float rrHeight,
        boolean inWater, float frontGrip, float rearGrip, float looseDrag,
        float flGrip, float frGrip, float rlGrip, float rrGrip) {

    public GroundTerrainSample(float friction, boolean four, float fl, float fr, float rl, float rr,
                               boolean water, float front, float rear, float drag) {
        this(friction, four, fl, fr, rl, rr, water, front, rear, drag, front, front, rear, rear);
    }

    float wheelGrip(int i) {
        float grip = switch (i) {
            case 0 -> flGrip;
            case 1 -> frGrip;
            case 2 -> rlGrip;
            case 3 -> rrGrip;
            default -> throw new IndexOutOfBoundsException(i);
        };
        return Float.isFinite(grip) ? Math.clamp(grip, .1f, 1.1f) : 1;
    }

    public GroundTerrainSample(float friction, boolean four, float fl, float fr, float rl, float rr,
                               boolean water, float front, float rear) {
        this(friction, four, fl, fr, rl, rr, water, front, rear, 0);
    }

    /** Granular rolling loss in one 20 Hz tick. Grip alone cannot distinguish gravel from ice. */
    double speedScale(double speed, TireType tire) {
        if (!(speed > 0) || looseDrag == 0 || inWater) return 1;
        double tireFactor = tire == TireType.OFFROAD ? .52 : tire == TireType.RACE ? 1.12 : 1;
        // Soft start for parking, quadratic granular drag at speed. Limit the loss
        // to 0.95 m/s per tick to avoid a velocity discontinuity on entry.
        double decel = Math.min(19, looseDrag * tireFactor * (.8 * Math.min(1, speed / 4) + .024 * speed * speed));
        return Math.max(0, 1 - decel / (20 * speed));
    }

    public GroundTerrainSample(float friction, boolean four, float fl, float fr, float rl, float rr, boolean water) {
        this(friction, four, fl, fr, rl, rr, water, defaultGrip(friction), defaultGrip(friction));
    }

    public static float defaultGrip(float friction) {
        return Float.isFinite(friction) ? Math.clamp(1 - 2 * (friction - .6f), .15f, 1f) : 1;
    }

    public static final float DEFAULT_SURFACE_FRICTION = 0.6f;
    public static final float MIN_SURFACE_FRICTION = 0.4f;
    public static final float MAX_SURFACE_FRICTION = 1.0f;

    public GroundTerrainSample {
        looseDrag = Float.isFinite(looseDrag) ? Math.clamp(looseDrag, 0, 2) : 0;
        frontGrip = Float.isFinite(frontGrip) ? Math.clamp(frontGrip, .1f, 1.1f) : 1;
        rearGrip = Float.isFinite(rearGrip) ? Math.clamp(rearGrip, .1f, 1.1f) : 1;
        surfaceFriction = Float.isFinite(surfaceFriction)
                ? Math.max(MIN_SURFACE_FRICTION, Math.min(MAX_SURFACE_FRICTION, surfaceFriction))
                : DEFAULT_SURFACE_FRICTION;
        if (!Float.isFinite(flHeight)) {
            flHeight = 0f;
        }
        if (!Float.isFinite(frHeight)) {
            frHeight = 0f;
        }
        if (!Float.isFinite(rlHeight)) {
            rlHeight = 0f;
        }
        if (!Float.isFinite(rrHeight)) {
            rrHeight = 0f;
        }
    }

    /** Single-point flat sample using the default stone/grass friction. */
    public static GroundTerrainSample flat(double groundY) {
        return singlePoint(DEFAULT_SURFACE_FRICTION, groundY, false);
    }

    /** Single-point sample preserving a surface friction and water flag. */
    public static GroundTerrainSample singlePoint(float surfaceFriction, double groundY,
                                                  boolean inWater) {
        return singlePoint(surfaceFriction, groundY, inWater, 0);
    }

    public static GroundTerrainSample singlePoint(float surfaceFriction, double groundY,
                                                  boolean inWater, float looseDrag) {
        float height = Float.isFinite((float) groundY) ? (float) groundY : 0f;
        float grip = defaultGrip(surfaceFriction);
        return new GroundTerrainSample(surfaceFriction, false, height, height, height, height,
                inWater, grip, grip, looseDrag);
    }

    /** Four-wheel sample with the given wheel support heights. */
    public static GroundTerrainSample fourWheel(float surfaceFriction, float flHeight,
                                                float frHeight, float rlHeight, float rrHeight,
                                                boolean inWater) {
        return new GroundTerrainSample(surfaceFriction, true, flHeight, frHeight, rlHeight,
                rrHeight, inWater);
    }

    /** Arithmetic mean of the sampled support heights. */
    public float averageHeight() {
        return (flHeight + frHeight + rlHeight + rrHeight) * 0.25f;
    }

    /** Mean of the two front-wheel heights. */
    public float frontAverage() {
        return (flHeight + frHeight) * 0.5f;
    }

    /** Mean of the two rear-wheel heights. */
    public float rearAverage() {
        return (rlHeight + rrHeight) * 0.5f;
    }

    /** Mean of the two left-row heights (local {@code -X}). */
    public float leftAverage() {
        return (flHeight + rlHeight) * 0.5f;
    }

    /** Mean of the two right-row heights (local {@code +X}). */
    public float rightAverage() {
        return (frHeight + rrHeight) * 0.5f;
    }
}
