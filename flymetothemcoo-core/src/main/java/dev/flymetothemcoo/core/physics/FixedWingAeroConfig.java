package dev.flymetothemcoo.core.physics;

import dev.flymetothemcoo.core.ia.VehicleProperties;
import dev.flymetothemcoo.core.ia.VehicleStat;
import java.util.Map;

/**
 * Immutable fixed-wing simcade aero configuration (Issue #14).
 *
 * <p>The first nineteen components are the handling templates; the last three are the
 * aerodynamic speed references. A value of {@code <= 0} for any speed reference means "derive it
 * automatically", which keeps hand-authored packs terse while the canonical constructor still
 * normalises every instance to a positive, finite, physically sane triple.</p>
 *
 * <p>All ranges are validated eagerly so a broken pack is isolated by the loader instead of
 * producing NaN in the server tick. Coefficients use degrees, blocks/tick and blocks/tick&sup2;
 * consistently with {@link AirPhysicsSolver}.</p>
 */
public record FixedWingAeroConfig(
        float cl0,
        float liftSlope,
        float invertedLiftRatio,
        float maxLiftG,
        float stallAoaDeg,
        float postStallLiftFloor,
        float stallNoseDrop,
        float inducedDrag,
        float sideForceGain,
        float knifeEdgeLift,
        float highSpeedAuthority,
        float rollResponse,
        float pitchResponse,
        float yawResponse,
        float angularDamping,
        float assistAutoTrim,
        float assistCoordTurn,
        float assistAutoLevel,
        float assistAoaCushion,
        float referenceSpeed,
        float stallSpeed,
        float cornerSpeed) {

    /** Default reference speed (m/s) used when a caller passes an automatic value without stats. */
    public static final float DEFAULT_REFERENCE_SPEED = 15.0f;
    /** Stall speed is normally 45% of the reference speed. */
    public static final float DEFAULT_STALL_RATIO = 0.45f;
    /** Corner speed (best turn rate) is normally 90% of the reference speed. */
    public static final float DEFAULT_CORNER_RATIO = 0.90f;

    /** Minimum physical reference speed in m/s (below this the wing cannot carry its own weight). */
    public static final float MIN_REFERENCE_SPEED = 6.0f;
    /** Maximum reference speed in m/s (the platform-wide air ceiling). */
    public static final float MAX_REFERENCE_SPEED = (float) AirPhysicsSolver.MAX_AIR_SPEED_MPS;

    /** JSON field names accepted in {@code physics.aero}, in template declaration order. */
    public static final String[] FIELD_NAMES = {
            "cl0", "lift_slope", "inverted_lift_ratio", "max_lift_g", "stall_aoa_deg",
            "post_stall_lift_floor", "stall_nose_drop", "induced_drag", "side_force_gain",
            "knife_edge_lift", "high_speed_authority", "roll_response", "pitch_response",
            "yaw_response", "angular_damping", "assist_auto_trim", "assist_coord_turn",
            "assist_auto_level", "assist_aoa_cushion", "reference_speed", "stall_speed",
            "corner_speed"
    };

    public FixedWingAeroConfig {
        cl0 = requireRange("cl0", cl0, 0.01f, 2.0f);
        liftSlope = requireRange("lift_slope", liftSlope, 0.01f, 0.50f);
        invertedLiftRatio = requireRange("inverted_lift_ratio", invertedLiftRatio, 0.0f, 1.50f);
        maxLiftG = requireRange("max_lift_g", maxLiftG, 0.5f, 15.0f);
        stallAoaDeg = requireRange("stall_aoa_deg", stallAoaDeg, 5.0f, 45.0f);
        postStallLiftFloor = requireRange("post_stall_lift_floor", postStallLiftFloor, 0.05f, 1.0f);
        stallNoseDrop = requireRange("stall_nose_drop", stallNoseDrop, 0.0f, 2.0f);
        inducedDrag = requireRange("induced_drag", inducedDrag, 0.0f, 0.50f);
        sideForceGain = requireRange("side_force_gain", sideForceGain, 0.0f, 2.0f);
        knifeEdgeLift = requireRange("knife_edge_lift", knifeEdgeLift, 0.0f, 2.0f);
        highSpeedAuthority = requireRange("high_speed_authority", highSpeedAuthority, 0.10f, 1.0f);
        rollResponse = requireRange("roll_response", rollResponse, 0.01f, 2.0f);
        pitchResponse = requireRange("pitch_response", pitchResponse, 0.01f, 2.0f);
        yawResponse = requireRange("yaw_response", yawResponse, 0.01f, 2.0f);
        angularDamping = requireRange("angular_damping", angularDamping, 0.01f, 1.5f);
        assistAutoTrim = requireRange("assist_auto_trim", assistAutoTrim, 0.0f, 1.0f);
        assistCoordTurn = requireRange("assist_coord_turn", assistCoordTurn, 0.0f, 1.0f);
        assistAutoLevel = requireRange("assist_auto_level", assistAutoLevel, 0.0f, 1.0f);
        assistAoaCushion = requireRange("assist_aoa_cushion", assistAoaCushion, 0.0f, 1.0f);
        referenceSpeed = normalizeReferenceSpeed(referenceSpeed);
        stallSpeed = normalizeStallSpeed(stallSpeed, referenceSpeed);
        cornerSpeed = normalizeCornerSpeed(cornerSpeed, referenceSpeed, stallSpeed);
    }

    /** Builds the exact template defaults with automatic speed references. */
    public static FixedWingAeroConfig template(FixedWingAeroProfile profile) {
        FixedWingAeroProfile value = profile == null ? FixedWingAeroProfile.CRUISER : profile;
        return new FixedWingAeroConfig(
                value.cl0(), value.liftSlope(), value.invertedLiftRatio(), value.maxLiftG(),
                value.stallAoaDeg(), value.postStallLiftFloor(), value.stallNoseDrop(),
                value.inducedDrag(), value.sideForceGain(), value.knifeEdgeLift(),
                value.highSpeedAuthority(), value.rollResponse(), value.pitchResponse(),
                value.yawResponse(), value.angularDamping(), value.assistAutoTrim(),
                value.assistCoordTurn(), value.assistAutoLevel(), value.assistAoaCushion(),
                0f, 0f, 0f);
    }

    /**
     * Builds a template whose speed references follow the pack's {@code engineSpeed}, so a jet
     * that only writes {@code "profile":"JET"} still gets a jet-appropriate reference/stall/corner
     * triple instead of the generic 15 m/s fallback.
     */
    public static FixedWingAeroConfig template(FixedWingAeroProfile profile,
                                               VehicleProperties properties) {
        FixedWingAeroConfig base = template(profile);
        VehicleProperties stats = properties == null ? new VehicleProperties(null) : properties;
        float engineSpeed = stats.get(VehicleStat.ENGINE_SPEED);
        if (Float.isFinite(engineSpeed) && engineSpeed > 0f) {
            base = base.withReferenceSpeed(clamp(
                    engineSpeed * AirPhysicsSolver.ENGINE_SPEED_TO_MAX_SPEED,
                    MIN_REFERENCE_SPEED, MAX_REFERENCE_SPEED));
        }
        float declaredStall = stats.get(VehicleStat.STALL_SPEED);
        if (Float.isFinite(declaredStall) && declaredStall > 0f) {
            base = base.override(Map.of("stall_speed", declaredStall));
        }
        return base;
    }

    /**
     * Infers a complete config for a legacy fixed-wing pack from its IA stats.
     *
     * <p>{@code engineSpeed * 500} is the pack's designed top speed in m/s, so it is the natural
     * aerodynamic reference. A declared {@code limits.stall_speed} wins when it is physically
     * consistent; otherwise a 45% ratio is used.</p>
     */
    public static FixedWingAeroConfig inferFrom(VehicleProperties properties) {
        VehicleProperties stats = properties == null ? new VehicleProperties(null) : properties;
        FixedWingAeroProfile profile = FixedWingAeroProfile.infer(stats);
        float engineSpeed = stats.get(VehicleStat.ENGINE_SPEED);
        if (!Float.isFinite(engineSpeed) || engineSpeed <= 0f) {
            engineSpeed = 0.03f;
        }
        float referenceSpeed = clamp(engineSpeed * AirPhysicsSolver.ENGINE_SPEED_TO_MAX_SPEED,
                MIN_REFERENCE_SPEED, MAX_REFERENCE_SPEED);
        float declaredStall = stats.get(VehicleStat.STALL_SPEED);
        float stallSpeed = Float.isFinite(declaredStall) && declaredStall > 0f
                && declaredStall < referenceSpeed
                ? declaredStall : referenceSpeed * DEFAULT_STALL_RATIO;
        float cornerSpeed = Math.min(referenceSpeed, Math.max(stallSpeed * 1.15f,
                referenceSpeed * DEFAULT_CORNER_RATIO));
        return new FixedWingAeroConfig(
                profile.cl0(), profile.liftSlope(), profile.invertedLiftRatio(), profile.maxLiftG(),
                profile.stallAoaDeg(), profile.postStallLiftFloor(), profile.stallNoseDrop(),
                profile.inducedDrag(), profile.sideForceGain(), profile.knifeEdgeLift(),
                profile.highSpeedAuthority(), profile.rollResponse(), profile.pitchResponse(),
                profile.yawResponse(), profile.angularDamping(), profile.assistAutoTrim(),
                profile.assistCoordTurn(), profile.assistAutoLevel(), profile.assistAoaCushion(),
                referenceSpeed, stallSpeed, cornerSpeed);
    }

    /**
     * Returns a copy with JSON-named values applied on top of this config (pack loading path).
     * Unknown entries are ignored by the caller; values are validated by the canonical constructor.
     */
    public FixedWingAeroConfig override(Map<String, Float> values) {
        if (values == null || values.isEmpty()) {
            return this;
        }
        return new FixedWingAeroConfig(
                value(values, "cl0", cl0),
                value(values, "lift_slope", liftSlope),
                value(values, "inverted_lift_ratio", invertedLiftRatio),
                value(values, "max_lift_g", maxLiftG),
                value(values, "stall_aoa_deg", stallAoaDeg),
                value(values, "post_stall_lift_floor", postStallLiftFloor),
                value(values, "stall_nose_drop", stallNoseDrop),
                value(values, "induced_drag", inducedDrag),
                value(values, "side_force_gain", sideForceGain),
                value(values, "knife_edge_lift", knifeEdgeLift),
                value(values, "high_speed_authority", highSpeedAuthority),
                value(values, "roll_response", rollResponse),
                value(values, "pitch_response", pitchResponse),
                value(values, "yaw_response", yawResponse),
                value(values, "angular_damping", angularDamping),
                value(values, "assist_auto_trim", assistAutoTrim),
                value(values, "assist_coord_turn", assistCoordTurn),
                value(values, "assist_auto_level", assistAutoLevel),
                value(values, "assist_aoa_cushion", assistAoaCushion),
                value(values, "reference_speed", referenceSpeed),
                value(values, "stall_speed", stallSpeed),
                value(values, "corner_speed", cornerSpeed));
    }

    /** @return a copy with a different reference speed, keeping stall/corner proportions sane */
    public FixedWingAeroConfig withReferenceSpeed(float newReferenceSpeed) {
        float reference = normalizeReferenceSpeed(newReferenceSpeed);
        float ratio = referenceSpeed > 0f ? reference / referenceSpeed : 1f;
        return new FixedWingAeroConfig(cl0, liftSlope, invertedLiftRatio, maxLiftG, stallAoaDeg,
                postStallLiftFloor, stallNoseDrop, inducedDrag, sideForceGain, knifeEdgeLift,
                highSpeedAuthority, rollResponse, pitchResponse, yawResponse, angularDamping,
                assistAutoTrim, assistCoordTurn, assistAutoLevel, assistAoaCushion,
                reference, stallSpeed * ratio, cornerSpeed * ratio);
    }

    /** @return true when this config is safe to feed into the hot aero solver */
    public boolean isValid() {
        try {
            new FixedWingAeroConfig(cl0, liftSlope, invertedLiftRatio, maxLiftG, stallAoaDeg,
                    postStallLiftFloor, stallNoseDrop, inducedDrag, sideForceGain, knifeEdgeLift,
                    highSpeedAuthority, rollResponse, pitchResponse, yawResponse, angularDamping,
                    assistAutoTrim, assistCoordTurn, assistAutoLevel, assistAoaCushion,
                    referenceSpeed, stallSpeed, cornerSpeed);
            return true;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private static float value(Map<String, Float> values, String key, float fallback) {
        Float value = values.get(key);
        return value == null ? fallback : value;
    }

    private static float normalizeReferenceSpeed(float value) {
        if (!Float.isFinite(value) || value <= 0f) {
            return DEFAULT_REFERENCE_SPEED;
        }
        if (value < MIN_REFERENCE_SPEED || value > MAX_REFERENCE_SPEED) {
            throw new IllegalArgumentException("PHYSICS_INVALID: physics.aero.reference_speed"
                    + " must be within [" + MIN_REFERENCE_SPEED + ", " + MAX_REFERENCE_SPEED
                    + "] m/s but was " + value);
        }
        return value;
    }

    private static float normalizeStallSpeed(float value, float referenceSpeed) {
        float upper = referenceSpeed * 0.95f;
        if (!Float.isFinite(value) || value <= 0f) {
            return Math.min(upper, referenceSpeed * DEFAULT_STALL_RATIO);
        }
        if (value < 1.0f || value >= upper) {
            throw new IllegalArgumentException("PHYSICS_INVALID: physics.aero.stall_speed must be"
                    + " positive and below the reference speed (0.95 x " + referenceSpeed
                    + ") but was " + value);
        }
        return value;
    }

    private static float normalizeCornerSpeed(float value, float referenceSpeed, float stallSpeed) {
        float lower = Math.min(referenceSpeed * 0.95f, Math.max(stallSpeed * 1.05f, 3.0f));
        float upper = Math.max(lower, referenceSpeed * 1.10f);
        if (!Float.isFinite(value) || value <= 0f) {
            return clamp(referenceSpeed * DEFAULT_CORNER_RATIO, lower, upper);
        }
        if (value < lower || value > upper) {
            throw new IllegalArgumentException("PHYSICS_INVALID: physics.aero.corner_speed must be"
                    + " within [" + lower + ", " + upper + "] m/s but was " + value);
        }
        return value;
    }

    private static float requireRange(String field, float value, float min, float max) {
        if (!Float.isFinite(value) || value < min || value > max) {
            throw new IllegalArgumentException("PHYSICS_INVALID: physics.aero." + field
                    + " must be finite and within [" + min + ", " + max + "] but was " + value);
        }
        return value;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
