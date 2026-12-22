package dev.flymetothemcoo.core.physics;

/**
 * Pre-computed effective coefficients for the advanced ground-tuning axes.
 *
 * <p>The server resolves this record once per tuning apply/reload and caches it on the immutable
 * {@link GroundPhysicsConfig#derived()} slot. The 20 Hz solver hot path only reads plain floats:
 * no maps, lists, trigonometry or object allocation per tick. Every neutral value is exactly the
 * historical behaviour ({@code 1} for multiplicative scales, {@code 0} for additive effects), so a
 * config without this record behaves bit-for-bit like the pre-Phase-7 baseline.</p>
 */
public record GroundEffectiveTuning(
        float frontGripScale,
        float rearGripScale,
        float rollResistanceScale,
        float steeringResponseScale,
        float downforceFront,
        float downforceRear,
        float aeroYawGain,
        float brakeFrontBias,
        float brakeYawGain,
        float brakeSlipScale,
        float lowEndTorqueBias,
        float springFrontScale,
        float springRearScale,
        float bumpFrontScale,
        float bumpRearScale,
        float reboundFrontScale,
        float reboundRearScale,
        float rideHeightOffset,
        float lsdPreload) {

    /** Every coefficient at its historical neutral value. */
    public static final GroundEffectiveTuning STOCK = new GroundEffectiveTuning(
            1f, 1f, 1f, 1f, 0f, 0f, 0f, 0.55f, 0f, 1f, 0f,
            1f, 1f, 1f, 1f, 1f, 1f, 0f, 0f);

    public GroundEffectiveTuning {
        frontGripScale = positiveOrDefault(frontGripScale, 1f);
        rearGripScale = positiveOrDefault(rearGripScale, 1f);
        rollResistanceScale = positiveOrDefault(rollResistanceScale, 1f);
        steeringResponseScale = positiveOrDefault(steeringResponseScale, 1f);
        downforceFront = nonNegative(downforceFront);
        downforceRear = nonNegative(downforceRear);
        aeroYawGain = finiteOrZero(aeroYawGain);
        brakeFrontBias = clamp(finiteOrDefault(brakeFrontBias, 0.55f), 0.30f, 0.80f);
        brakeYawGain = nonNegative(brakeYawGain);
        brakeSlipScale = positiveOrDefault(brakeSlipScale, 1f);
        lowEndTorqueBias = clamp(finiteOrZero(lowEndTorqueBias), -1f, 1f);
        springFrontScale = positiveOrDefault(springFrontScale, 1f);
        springRearScale = positiveOrDefault(springRearScale, 1f);
        bumpFrontScale = positiveOrDefault(bumpFrontScale, 1f);
        bumpRearScale = positiveOrDefault(bumpRearScale, 1f);
        reboundFrontScale = positiveOrDefault(reboundFrontScale, 1f);
        reboundRearScale = positiveOrDefault(reboundRearScale, 1f);
        rideHeightOffset = clamp(finiteOrZero(rideHeightOffset), -0.08f, 0.08f);
        lsdPreload = clamp(finiteOrZero(lsdPreload), 0f, 1f);
    }

    /** {@return true when every coefficient is neutral} */
    public boolean isStock() {
        return frontGripScale == 1f && rearGripScale == 1f && rollResistanceScale == 1f
                && steeringResponseScale == 1f && downforceFront == 0f && downforceRear == 0f
                && aeroYawGain == 0f && brakeFrontBias == 0.55f && brakeYawGain == 0f
                && brakeSlipScale == 1f && lowEndTorqueBias == 0f && springFrontScale == 1f
                && springRearScale == 1f && bumpFrontScale == 1f && bumpRearScale == 1f
                && reboundFrontScale == 1f && reboundRearScale == 1f && rideHeightOffset == 0f
                && lsdPreload == 0f;
    }

    /** Sum of both axle downforce coefficients (0 at stock). */
    public float downforceTotal() {
        return downforceFront + downforceRear;
    }

    /** Speed-squared aero factor shared with {@link DriveForces}. */
    public float downforceSpeedFactor(double speedMps) {
        double speed = Double.isFinite(speedMps) ? Math.abs(speedMps) : 0.0;
        return (float) Math.min(2.5, speed * speed / 900.0);
    }

    /** Average spring scale used by the body-attitude low-pass coefficient. */
    public float springAverageScale() {
        return (springFrontScale + springRearScale) * 0.5f;
    }

    /**
     * Multi-segment torque-band factor: positive bias makes the low end punchier and the top end
     * flatter; zero is exactly {@code 1.0} for every speed.
     */
    public float torqueCurveFactor(double speedRatio) {
        if (lowEndTorqueBias == 0f) {
            return 1f;
        }
        double ratio = Double.isFinite(speedRatio)
                ? Math.max(0.0, Math.min(1.0, speedRatio)) : 0.0;
        return 1f + lowEndTorqueBias * (0.55f - 1.1f * (float) ratio);
    }

    private static float finiteOrZero(float value) {
        return Float.isFinite(value) ? value : 0f;
    }

    private static float finiteOrDefault(float value, float fallback) {
        return Float.isFinite(value) ? value : fallback;
    }

    private static float nonNegative(float value) {
        return Float.isFinite(value) ? Math.max(0f, value) : 0f;
    }

    private static float positiveOrDefault(float value, float fallback) {
        return Float.isFinite(value) && value > 0f ? value : fallback;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
