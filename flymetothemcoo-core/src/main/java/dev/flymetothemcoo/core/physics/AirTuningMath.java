package dev.flymetothemcoo.core.physics;

import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.ia.VehicleProperties;
import dev.flymetothemcoo.core.ia.VehicleStat;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Server-authoritative zero-sum tuning projection for airborne vehicles (Phase 7C / FR-16).
 *
 * <p>The five base {@link VehicleTuning} axes are reused without changing the persisted eight-axis
 * layout: an air vehicle maps {@code gearRatio/driftBalance/brakeBias/suspension/steeringRatio}
 * onto profile-specific trade-offs and always zeroes the three ground differential axes. Tuning is
 * pure and allocation-conscious: a stock tuning returns the definition's exact
 * {@link VehicleProperties} reference and never rebuilds the stat map.</p>
 *
 * <p>Every mapped value is clamped into its physical safety interval. The projection can only
 * touch numeric IA stats, fuel consumption and the engine spool constant; the strict no-touch
 * blacklist (health, durability, fuel capacity, altitude ceiling, dimensions, hitbox and collision
 * thresholds) is structurally unreachable because those values do not live in this record.</p>
 */
public final class AirTuningMath {
    private AirTuningMath() {
    }

    /** Conservative default sub-range used when a profile has no dedicated template. */
    private static final float DEFAULT_MIN = -0.80f;
    private static final float DEFAULT_MAX = 0.80f;

    /**
     * Returns the built-in default tuning bounds for a flight profile.
     *
     * <p>Packs may override any axis through the optional {@code physics.tuning_bounds} block;
     * {@code [0, 0]} locks one axis while the others stay adjustable. Unknown or blank profiles
     * fall back to the conservative {@code [-0.8, 0.8]} template.</p>
     */
    public static GroundTuningBounds defaultBoundsFor(String flightProfile) {
        String profile = flightProfile == null ? "" : flightProfile.trim().toUpperCase(java.util.Locale.ROOT);
        if ("GYRODYNE".equals(profile)) {
            profile = VehicleDefinition.FLIGHT_PROFILE_ROTORCRAFT;
        } else if ("QUADROCOPTER".equals(profile)) {
            profile = VehicleDefinition.FLIGHT_PROFILE_QUADCOPTER;
        }
        return switch (profile) {
            case VehicleDefinition.FLIGHT_PROFILE_AIRPLANE -> new GroundTuningBounds(
                    -0.70f, 0.80f,
                    -0.60f, 0.65f,
                    -0.70f, 0.75f,
                    -0.70f, 0.70f,
                    -0.75f, 0.70f);
            case VehicleDefinition.FLIGHT_PROFILE_AIRSHIP -> new GroundTuningBounds(
                    -0.60f, 0.60f,
                    -0.50f, 0.55f,
                    -0.60f, 0.60f,
                    -0.60f, 0.60f,
                    -0.55f, 0.55f);
            case VehicleDefinition.FLIGHT_PROFILE_HELICOPTER,
                 VehicleDefinition.FLIGHT_PROFILE_ROTORCRAFT,
                 VehicleDefinition.FLIGHT_PROFILE_QUADCOPTER -> new GroundTuningBounds(
                    -0.70f, 0.70f,
                    -0.70f, 0.70f,
                    -0.70f, 0.70f,
                    -0.80f, 0.80f,
                    -0.70f, 0.70f);
            case VehicleDefinition.FLIGHT_PROFILE_SPACESHIP -> new GroundTuningBounds(
                    -0.80f, 0.80f,
                    -0.70f, 0.70f,
                    -0.75f, 0.75f,
                    -0.70f, 0.70f,
                    -0.80f, 0.80f);
            default -> new GroundTuningBounds(
                    DEFAULT_MIN, DEFAULT_MAX,
                    DEFAULT_MIN, DEFAULT_MAX,
                    DEFAULT_MIN, DEFAULT_MAX,
                    DEFAULT_MIN, DEFAULT_MAX,
                    DEFAULT_MIN, DEFAULT_MAX);
        };
    }

    /**
     * Projects {@code tuning} onto the definition's stock air parameters.
     *
     * @return a stock snapshot (sharing the definition's {@link VehicleProperties}) when
     *         {@code tuning} is null or all-zero, otherwise the tuned effective snapshot
     * @throws IllegalArgumentException when {@code definition} is null
     */
    public static EffectiveAirPhysics apply(VehicleDefinition definition, VehicleTuning tuning) {
        if (definition == null) {
            throw new IllegalArgumentException("AIR_INVALID: definition must not be null");
        }
        VehicleProperties base = definition.iaProperties();
        float fuel = definition.fuelConsumption();
        float reaction = definition.engineReactionSpeed();
        String profile = AirPhysicsSolver.normalizeFlightProfile(definition.flightProfile());
        boolean airplane = VehicleDefinition.FLIGHT_PROFILE_AIRPLANE.equals(profile);
        VehicleTuning baseTuning = tuning == null ? null : tuning.withoutAdvanced();
        AirAdvancedAxes advanced = airplane
                ? AirAdvancedAxes.fromGroundAxes(tuning == null ? null : tuning.advanced())
                : AirAdvancedAxes.STOCK;
        boolean baseStock = baseTuning == null || baseTuning.isStock();
        if (baseStock && advanced.isStock()) {
            return new EffectiveAirPhysics(base, fuel, reaction, definition.aero());
        }
        VehicleTuning clamped = baseStock ? VehicleTuning.STOCK
                : baseTuning.clampTo(definition.airTuningBounds(), null);
        if (clamped.isStock() && advanced.isStock()) {
            return new EffectiveAirPhysics(base, fuel, reaction, definition.aero());
        }
        if (airplane && clamped.isStock()) {
            // Advanced-only fixed-wing tuning: keep the exact IA stat map/fuel references and only
            // reshape the aero coefficients on top of the pack's stock config.
            return new EffectiveAirPhysics(base, fuel, reaction,
                    tuneWingAeroAdvanced(definition.aero(), advanced));
        }
        Map<VehicleStat, Float> values = new LinkedHashMap<>(base.rawValues());
        return switch (profile) {
            case VehicleDefinition.FLIGHT_PROFILE_SPACESHIP ->
                    applySpaceship(base, values, clamped, fuel, reaction);
            case VehicleDefinition.FLIGHT_PROFILE_HELICOPTER,
                 VehicleDefinition.FLIGHT_PROFILE_ROTORCRAFT,
                 VehicleDefinition.FLIGHT_PROFILE_QUADCOPTER ->
                    applyRotor(base, values, clamped, fuel, reaction);
            default -> applyWing(base, values, clamped, fuel, reaction, definition.aero(),
                    advanced);
        };
    }

    // ------------------------------------------------------------- fixed wing

    private static EffectiveAirPhysics applyWing(VehicleProperties base,
                                                 Map<VehicleStat, Float> values,
                                                 VehicleTuning t, float fuel, float reaction,
                                                 FixedWingAeroConfig baseAero,
                                                 AirAdvancedAxes advanced) {
        float a0 = t.gearRatio();
        float a1 = t.driftBalance();
        float a2 = t.brakeBias();
        float a3 = t.suspension();
        float a4 = t.steeringRatio();

        // Axis 0: high-speed low-drag cruise (+) versus short-field lift/glide (-).
        multiply(values, base, VehicleStat.ENGINE_SPEED, 1f + 0.18f * a0, 0.0005f, 0.5f);
        multiply(values, base, VehicleStat.FRICTION, 1f - 0.25f * a0, 0.0001f, 0.9f);
        multiply(values, base, VehicleStat.LIFT, 1f - 0.18f * a0, 0.0f, 2.0f);
        multiply(values, base, VehicleStat.GLIDE_FACTOR, 1f - 0.22f * a0, 0.0f, 1.0f);

        // Axis 1: aerobatic roll/yaw authority (+) versus calm stabilised cruise (-).
        multiply(values, base, VehicleStat.ROLL_FACTOR, 1f + 0.30f * a1, 0.0f, 90f);
        multiply(values, base, VehicleStat.YAW_SPEED, 1f + 0.20f * a1, 0.05f, 45f);
        addClamped(values, base, VehicleStat.STABILIZER, -0.08f * a1, 0.0f, 0.95f);

        // Axis 2: sharp pitch/strong braking (+) versus soft pitch/coasting (-).
        multiply(values, base, VehicleStat.PITCH_SPEED, 1f + 0.18f * a2, 0.05f, 45f);
        // BRAKE_FACTOR is the retained fraction: a smaller value means stronger braking.
        addClamped(values, base, VehicleStat.BRAKE_FACTOR, -0.06f * a2, 0.20f, 1.0f);

        // Axis 3: flight-control damping. Retention stays inside the safe [0.80, 0.998] band.
        multiplyRetention(values, base, VehicleStat.ROTATION_DECAY, 1f + 0.06f * a3);
        multiplyRetention(values, base, VehicleStat.HORIZONTAL_DECAY, 1f + 0.06f * a3);
        multiplyRetention(values, base, VehicleStat.VERTICAL_DECAY, 1f + 0.06f * a3);

        // Axis 4: aggressive spool/fuel burn (+) versus economical smooth throttle (-).
        multiply(values, base, VehicleStat.ACCELERATION, 1f + 0.25f * a4, 0.05f, 20f);
        fuel = Math.max(0f, fuel * (1f + 0.30f * a4));
        reaction = reactionSpeed(base, reaction, a4);
        return new EffectiveAirPhysics(new VehicleProperties(values), fuel, reaction,
                tuneWingAeroAdvanced(tuneWingAero(baseAero, a0, a1, a2, a3, a4), advanced));
    }

    /**
     * Projects the five base tuning axes onto the fixed-wing simcade coefficients.
     *
     * <p>The trade-offs stay zero-sum: a cruise tune trades low-speed lift for top speed, an agile
     * tune trades native stability for response, a braking tune trades pitch softness for stall
     * margin, a damping tune trades rotation freedom for lateral grip, and a power tune trades a
     * small aero reference gain for the mapped fuel burn. Every value is clamped to the same safe
     * interval {@link FixedWingAeroConfig} enforces, so a tuning can never poison the hot solver.</p>
     */
    private static FixedWingAeroConfig tuneWingAero(FixedWingAeroConfig base, float a0, float a1,
                                                    float a2, float a3, float a4) {
        if (base == null) {
            return null;
        }
        Map<String, Float> overrides = new LinkedHashMap<>();
        overrides.put("cl0", clamp(base.cl0() * (1f - 0.05f * a0), 0.05f, 1.5f));
        overrides.put("reference_speed", clamp(
                base.referenceSpeed() * (1f + 0.10f * a0 + 0.04f * a4),
                6f, (float) AirPhysicsSolver.MAX_AIR_SPEED_MPS));
        overrides.put("induced_drag", clamp(base.inducedDrag() * (1f - 0.12f * a0), 0f, 0.5f));
        overrides.put("roll_response", clamp(base.rollResponse() * (1f + 0.35f * a1), 0.01f, 2f));
        overrides.put("yaw_response", clamp(base.yawResponse() * (1f + 0.30f * a1), 0.01f, 2f));
        overrides.put("assist_auto_level", clamp(
                base.assistAutoLevel() * (1f - 0.35f * a1), 0f, 1f));
        overrides.put("assist_auto_trim", clamp(
                base.assistAutoTrim() * (1f - 0.10f * a1), 0f, 1f));
        overrides.put("pitch_response", clamp(
                base.pitchResponse() * (1f + 0.20f * a2), 0.01f, 2f));
        overrides.put("stall_aoa_deg", clamp(base.stallAoaDeg() * (1f + 0.10f * a2), 5f, 45f));
        overrides.put("assist_aoa_cushion", clamp(
                base.assistAoaCushion() * (1f + 0.15f * a2), 0f, 1f));
        overrides.put("angular_damping", clamp(
                base.angularDamping() * (1f + 0.25f * a3), 0.01f, 1.5f));
        overrides.put("side_force_gain", clamp(
                base.sideForceGain() * (1f + 0.15f * a3), 0f, 2f));
        overrides.put("max_lift_g", clamp(base.maxLiftG() * (1f + 0.05f * a4), 0.5f, 15f));
        return base.override(overrides);
    }

    /**
     * Applies the twelve fixed-wing advanced axes on top of a five-axis tuned aero config.
     *
     * <p>Every coefficient is clamped strictly inside {@link FixedWingAeroConfig}'s legal interval
     * before it reaches the canonical constructor, so an arbitrary {@code [-1, 1]} combination can
     * never throw from {@link FixedWingAeroConfig#override(Map)}. A stock advanced set returns the
     * input reference untouched, which is what keeps the historical formulas bit-for-bit stable.</p>
     */
    static FixedWingAeroConfig tuneWingAeroAdvanced(FixedWingAeroConfig base,
                                                    AirAdvancedAxes advanced) {
        if (base == null || advanced == null || advanced.isStock()) {
            return base;
        }
        Map<String, Float> overrides = new LinkedHashMap<>();
        float camber = advanced.wingCamber();
        overrides.put("cl0", clamp(base.cl0() * (1f + 0.35f * camber), 0.05f, 1.8f));
        overrides.put("inverted_lift_ratio",
                clamp(base.invertedLiftRatio() - 0.45f * camber, 0.10f, 1.30f));
        float aspect = advanced.wingAspect();
        overrides.put("lift_slope",
                clamp(base.liftSlope() * (1f + 0.25f * aspect), 0.01f, 0.50f));
        overrides.put("induced_drag",
                clamp(base.inducedDrag() * (1f - 0.35f * aspect), 0f, 0.50f));
        overrides.put("max_lift_g",
                clamp(base.maxLiftG() * (1f - 0.18f * aspect), 0.5f, 15f));
        float knife = advanced.knifeEdge();
        overrides.put("knife_edge_lift", clamp(base.knifeEdgeLift() + 0.45f * knife, 0f, 2f));
        overrides.put("side_force_gain",
                clamp(base.sideForceGain() * (1f + 0.30f * knife), 0f, 2f));
        float cornerBias = advanced.cornerSpeedBias();
        float cornerLower = Math.min(base.referenceSpeed() * 0.95f,
                Math.max(base.stallSpeed() * 1.05f, 3f));
        float cornerUpper = Math.max(cornerLower, base.referenceSpeed() * 1.10f);
        overrides.put("corner_speed",
                clamp(base.cornerSpeed() * (1f + 0.22f * cornerBias), cornerLower, cornerUpper));
        overrides.put("high_speed_authority",
                clamp(base.highSpeedAuthority() + 0.30f * advanced.highSpeedAuthority(),
                        0.15f, 1f));
        overrides.put("roll_response",
                clamp(base.rollResponse() * (1f + 0.45f * advanced.rollResponse()), 0.01f, 2f));
        overrides.put("pitch_response",
                clamp(base.pitchResponse() * (1f + 0.45f * advanced.pitchResponse()), 0.01f, 2f));
        overrides.put("yaw_response",
                clamp(base.yawResponse() * (1f + 0.45f * advanced.yawResponse()), 0.01f, 2f));
        overrides.put("assist_auto_level",
                blendUnit(base.assistAutoLevel(), advanced.assistAutoLevel()));
        overrides.put("assist_coord_turn",
                blendUnit(base.assistCoordTurn(), advanced.assistCoordTurn()));
        overrides.put("assist_auto_trim",
                blendUnit(base.assistAutoTrim(), advanced.assistAutoTrim()));
        overrides.put("assist_aoa_cushion",
                blendUnit(base.assistAoaCushion(), advanced.assistAoaCushion()));
        overrides.put("stall_aoa_deg",
                clamp(base.stallAoaDeg() * (1f - 0.15f * advanced.assistAoaCushion()), 5f, 45f));
        return base.override(overrides);
    }

    /**
     * Bipolar unit blend: {@code -1} reaches exactly {@code 0}, {@code 0} preserves the base value
     * and {@code +1} reaches exactly {@code 1}.
     */
    private static float blendUnit(float base, float axis) {
        if (axis < 0f) {
            return clamp(base * (1f + axis), 0f, 1f);
        }
        return clamp(base + (1f - base) * axis, 0f, 1f);
    }

    // ---------------------------------------------------------------- rotor

    private static EffectiveAirPhysics applyRotor(VehicleProperties base,
                                                  Map<VehicleStat, Float> values,
                                                  VehicleTuning t, float fuel, float reaction) {
        float a0 = t.gearRatio();
        float a1 = t.driftBalance();
        float a2 = t.brakeBias();
        float a3 = t.suspension();
        float a4 = t.steeringRatio();

        // Axis 0: climb/vertical authority (+) versus forward cruise boost (-).
        multiply(values, base, VehicleStat.HELICOPTER_CLIMB_SPEED, 1f + 0.25f * a0, 0.5f, 16f);
        multiply(values, base, VehicleStat.HELICOPTER_DESCENT_SPEED, 1f + 0.18f * a0, 0.5f, 16f);
        multiply(values, base, VehicleStat.VERTICAL_SPEED, 1f + 0.15f * a0, 0.0f, 4f);
        multiply(values, base, VehicleStat.HELICOPTER_FORWARD_BOOST, 1f - 0.20f * a0, 0.1f, 4f);
        multiply(values, base, VehicleStat.ENGINE_SPEED, 1f - 0.10f * a0, 0.0005f, 0.5f);

        // Axis 1: tilt agility (+) versus attitude damping (-).
        multiply(values, base, VehicleStat.HELICOPTER_TILT_RESPONSE, 1f + 0.30f * a1, 0.1f, 4f);
        multiply(values, base, VehicleStat.ROLL_FACTOR, 1f + 0.25f * a1, 0.0f, 90f);
        multiply(values, base, VehicleStat.HELICOPTER_ATTITUDE_DAMPING,
                1f - 0.10f * a1, 0.35f, 0.95f);

        // Axis 2: lateral translation and braking authority.
        multiply(values, base, VehicleStat.HELICOPTER_STRAFE_SPEED, 1f + 0.30f * a2, 0.0f, 1f);
        multiply(values, base, VehicleStat.HELICOPTER_BRAKE_ACCELERATION,
                1f + 0.25f * a2, 2f, 24f);
        multiply(values, base, VehicleStat.PITCH_SPEED, 1f + 0.20f * a2, 0.05f, 45f);

        // Axis 3: yaw authority versus rotational damping.
        multiply(values, base, VehicleStat.YAW_SPEED, 1f + 0.22f * a3, 0.05f, 45f);
        multiplyRetention(values, base, VehicleStat.ROTATION_DECAY, 1f + 0.05f * a3);

        // Axis 4: response/fuel trade-off.
        multiply(values, base, VehicleStat.ACCELERATION, 1f + 0.25f * a4, 0.05f, 20f);
        fuel = Math.max(0f, fuel * (1f + 0.30f * a4));
        reaction = reactionSpeed(base, reaction, a4);
        return new EffectiveAirPhysics(new VehicleProperties(values), fuel, reaction, null);
    }

    // -------------------------------------------------------------- spaceship

    private static EffectiveAirPhysics applySpaceship(VehicleProperties base,
                                                      Map<VehicleStat, Float> values,
                                                      VehicleTuning t, float fuel, float reaction) {
        float a0 = t.gearRatio();
        float a1 = t.driftBalance();
        float a2 = t.brakeBias();
        float a3 = t.suspension();
        float a4 = t.steeringRatio();

        // Axis 0: top speed (+) versus acceleration (-).
        multiply(values, base, VehicleStat.SPACESHIP_FORWARD_SPEED,
                1f + 0.18f * a0, 0.5f, 55f);
        multiply(values, base, VehicleStat.SPACESHIP_ACCELERATION,
                1f - 0.25f * a0, 1f, 100f);

        // Axis 1: three-axis agility versus rotational damping.
        multiply(values, base, VehicleStat.YAW_SPEED, 1f + 0.22f * a1, 0.05f, 45f);
        multiply(values, base, VehicleStat.PITCH_SPEED, 1f + 0.22f * a1, 0.05f, 45f);
        multiply(values, base, VehicleStat.ROLL_FACTOR, 1f + 0.25f * a1, 0.0f, 90f);
        multiplyRetention(values, base, VehicleStat.ROTATION_DECAY, 1f + 0.05f * a1);

        // Axis 2: braking and reverse authority.
        multiply(values, base, VehicleStat.SPACESHIP_BRAKING, 1f + 0.30f * a2, 1f, 100f);
        multiply(values, base, VehicleStat.SPACESHIP_REVERSE_SPEED,
                1f + 0.20f * a2, 0.5f, 55f);

        // Axis 3: strafe and vertical authority.
        multiply(values, base, VehicleStat.SPACESHIP_STRAFE_SPEED,
                1f + 0.25f * a3, 0.5f, 55f);
        multiply(values, base, VehicleStat.SPACESHIP_VERTICAL_SPEED,
                1f + 0.25f * a3, 0.5f, 30f);

        // Axis 4: throttle response versus fuel economy.
        multiply(values, base, VehicleStat.ACCELERATION, 1f + 0.25f * a4, 0.05f, 20f);
        fuel = Math.max(0f, fuel * (1f + 0.30f * a4));
        reaction = reactionSpeed(base, reaction, a4);
        return new EffectiveAirPhysics(new VehicleProperties(values), fuel, reaction, null);
    }

    // ---------------------------------------------------------------- helpers

    private static void multiply(Map<VehicleStat, Float> values, VehicleProperties base,
                                 VehicleStat stat, float factor, float min, float max) {
        float value = base.get(stat) * factor;
        values.put(stat, clamp(value, min, max));
    }

    private static void addClamped(Map<VehicleStat, Float> values, VehicleProperties base,
                                   VehicleStat stat, float delta, float min, float max) {
        values.put(stat, clamp(base.get(stat) + delta, min, max));
    }

    private static void multiplyRetention(Map<VehicleStat, Float> values, VehicleProperties base,
                                          VehicleStat stat, float factor) {
        values.put(stat, clamp(base.get(stat) * factor, 0.80f, 0.998f));
    }

    /**
     * Scales the optional spool constant. A pack that leaves it at zero keeps "automatic" until
     * the pilot actually moves axis 4; then a finite positive value is authored so the tuned
     * response reaches {@code AirPhysicsSolver}.
     */
    private static float reactionSpeed(VehicleProperties base, float configured, float axis) {
        if (configured > 0f) {
            return clamp(configured * (1f + 0.35f * axis), 0f, 1000f);
        }
        // The automatic path already derives its spool from acceleration; a negative axis
        // simply keeps the automatic path, while a positive one adds a bounded explicit value.
        if (axis <= 0f) {
            return 0f;
        }
        float acceleration = Math.max(0.05f, base.get(VehicleStat.ACCELERATION));
        return clamp(Math.min(20f * axis, 120f * acceleration), 0f, 1000f);
    }

    private static float clamp(float value, float min, float max) {
        return Float.isFinite(value) ? Math.max(min, Math.min(max, value)) : min;
    }
}
