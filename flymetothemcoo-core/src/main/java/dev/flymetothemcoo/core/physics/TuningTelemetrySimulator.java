package dev.flymetothemcoo.core.physics;

import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.ia.VehicleProperties;
import dev.flymetothemcoo.core.ia.VehicleStat;
import dev.flymetothemcoo.core.net.VehicleViews.DefView;
import dev.flymetothemcoo.core.net.VehicleViews.TuningBoundsView;
import dev.flymetothemcoo.core.net.VehicleViews.TuningStockView;
import dev.flymetothemcoo.core.physics.TuningTelemetrySnapshot.CurveSeries;
import dev.flymetothemcoo.core.physics.TuningTelemetrySnapshot.Metrics;
import dev.flymetothemcoo.core.physics.TuningTelemetrySnapshot.WheelBalanceSummary;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pure-Java, side-effect-free telemetry simulator for the professional tuning workshop.
 *
 * <p>It resolves the pack's stock configuration and the player's effective tuning through the same
 * {@link TuningResolver} the server uses, then samples a small analytic model into fixed-size
 * arrays. The GUI only reads the cached snapshot; no solver history is replayed per frame and no
 * Minecraft/Fabric/Gson type is referenced.</p>
 *
 * <p>All metric formulas are deterministic and bounded: a missing/broken value becomes a finite
 * zero, and curves always contain exactly {@link #CURVE_POINTS} points so a renderer can allocate
 * its vertex buffers once.</p>
 */
public final class TuningTelemetrySimulator {

    /** Number of samples in every line chart. */
    public static final int CURVE_POINTS = 28;

    /** 100 km/h in m/s. */
    public static final float ZERO_TO_100_MPS = 100f / 3.6f;

    /** Floor reported when 0-100 km/h cannot be reached within the integration window. */
    public static final float MAX_ZERO_TO_100_SECONDS = 30.0f;

    private static final float TICK_SECONDS = 0.05f;
    private static final float GRAVITY = 9.81f;

    private TuningTelemetrySimulator() {
    }

    /**
     * Builds the complete immutable snapshot for {@code definition} and {@code tuning}.
     *
     * @throws IllegalArgumentException when {@code definition} is null
     */
    public static TuningTelemetrySnapshot simulate(VehicleDefinition definition,
                                                   VehicleTuning tuning) {
        if (definition == null) {
            throw new IllegalArgumentException("TUNING_INVALID: definition must not be null");
        }
        return definition.isGround() ? simulateGround(definition, tuning)
                : simulateAir(definition, tuning);
    }

    /**
     * Client-side overload built from the synced {@link DefView} so the standalone tuning workshop
     * renders live curves and metrics without extra server round trips.
     */
    public static TuningTelemetrySnapshot simulateFromView(DefView def, VehicleTuning tuning) {
        if (def == null) {
            return new TuningTelemetrySnapshot("", true, Metrics.EMPTY, Metrics.EMPTY,
                    CurveSeries.empty("m/s", "m/s\u00B2"), CurveSeries.empty("s", "blocks"),
                    CurveSeries.empty("m/s", "G"), WheelBalanceSummary.EMPTY);
        }
        TuningBoundsView b = def.tuningBounds() == null
                ? TuningBoundsView.LOCKED : def.tuningBounds();
        TuningStockView s = def.stockValues() == null
                ? TuningStockView.EMPTY : def.stockValues();
        GroundTuningBounds bounds = new GroundTuningBounds(
                b.gearMin(), b.gearMax(), b.driftMin(), b.driftMax(),
                b.brakeMin(), b.brakeMax(), b.suspensionMin(), b.suspensionMax(),
                b.steeringMin(), b.steeringMax());
        boolean ground = "GROUND".equals(def.type());
        if (ground) {
            GroundPhysicsConfig d = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
            DriveLayout layout = null;
            if (b.hasDrivetrain()) {
                try {
                    DriveLayout.Type type = DriveLayout.Type.valueOf(b.drivetrainType());
                    float front = type == DriveLayout.Type.AWD
                            ? clamp(b.stockFrontTorqueRatio(), 0.05f, 0.95f)
                            : (type == DriveLayout.Type.FWD ? 1f : 0f);
                    layout = new DriveLayout(type, front, b.stockLsdAccel(), b.stockLsdCoast());
                } catch (IllegalArgumentException ignored) {
                    layout = null;
                }
            }
            float topSpeed = s.maxForwardSpeedMps() > 0f
                    ? clamp(s.maxForwardSpeedMps(), 1f, 80f)
                    : (def.maxSpeed() > 0f ? clamp(def.maxSpeed(), 1f, 80f) : d.maxForwardSpeed());
            float accel = s.accelerationMps2() > 0f
                    ? clamp(s.accelerationMps2(), 0.5f, 40f) : d.acceleration();
            float grip = s.gripG() > 0f ? clamp(s.gripG(), 0.05f, 1f) : d.grip();
            float braking = s.brakingMps2() > 0f
                    ? clamp(s.brakingMps2(), 0.5f, 60f) : d.braking();
            float stiff = s.suspensionStiffness() > 0f
                    ? clamp(s.suspensionStiffness(), 0.05f, 1f) : d.suspensionStiffness();
            float turn = s.turnRateMaxDegPerSec() > 0f
                    ? clamp(s.turnRateMaxDegPerSec(), 5f, 360f) : d.turnRateMax();
            GroundPhysicsConfig synthetic = new GroundPhysicsConfig(
                    d.profile(), d.stepHeight(), topSpeed, d.maxReverseSpeed(), accel, braking,
                    d.engineBraking(), d.handbrakeDecel(), turn, d.turnRateHighSpeedFactor(),
                    d.steeringSmoothing(), grip, d.driftGrip(), d.driftYawGain(),
                    d.surfaceFrictionSensitivity(), d.suspensionTravel(), stiff,
                    d.suspensionDamping(), d.bodyPitchFactor(), d.bodyRollFactor(), d.massKg(),
                    d.rollingResistance(), d.dragCoefficient(), d.steeringDeadzone(),
                    d.climbSpeed(), d.wheelRadius(), d.wheelbase(), d.trackWidth(),
                    d.maxPitchDeg(), d.maxRollDeg(), d.wheelPositions(), d.bodyLength(),
                    d.launchControlEnabled(), d.launchChargeSeconds(), d.launchSpeedRatio(),
                    d.tireType(), bounds, layout, GroundEffectiveTuning.STOCK,
                    GroundAdvancedTuningSpec.FULL);
            VehicleDefinition syntheticDef = new VehicleDefinition(
                    def.id().isBlank() ? "preview:ground" : def.id(), VehicleType.GROUND,
                    def.name(), "", "", new VehicleProperties(Map.of()), true, 100f,
                    Math.max(0f, s.fuelConsumption()), 0, java.util.List.of(),
                    java.util.List.of(), Math.max(1f, def.maxHealth()), 0f, 256.0, 1,
                    "minecraft:minecart", false, "yellow", null, java.util.List.of(), null,
                    "", "", java.util.List.of(), "", "", Map.of(),
                    VehicleDefinition.FLIGHT_PROFILE_GROUND_BASIC, null, null, null,
                    java.util.List.of(), Map.of(), 0f, 0f, java.util.List.of(), 5f, 3f,
                    java.util.List.of(), null, null, null, 0f, synthetic, bounds,
                    java.util.List.of());
            return simulateGround(syntheticDef, tuning);
        }
        String profile = AirPhysicsSolver.normalizeFlightProfile(def.flightProfile());
        Map<VehicleStat, Float> stats = new LinkedHashMap<>();
        float speedBasis = s.maxForwardSpeedMps() > 0f ? s.maxForwardSpeedMps()
                : Math.max(10f, def.maxSpeed());
        if (VehicleDefinition.FLIGHT_PROFILE_SPACESHIP.equals(profile)) {
            stats.put(VehicleStat.SPACESHIP_FORWARD_SPEED, speedBasis);
            stats.put(VehicleStat.SPACESHIP_VERTICAL_SPEED,
                    s.auxiliary() > 0f ? s.auxiliary() : 8f);
            stats.put(VehicleStat.SPACESHIP_BRAKING,
                    s.brakingMps2() > 0f ? s.brakingMps2() : 36f);
            stats.put(VehicleStat.SPACESHIP_ACCELERATION, 42f);
            stats.put(VehicleStat.ROLL_FACTOR,
                    s.turnRateMaxDegPerSec() > 0f ? s.turnRateMaxDegPerSec() : 30f);
            stats.put(VehicleStat.PITCH_SPEED, 3.5f);
            stats.put(VehicleStat.YAW_SPEED, 3.5f);
            stats.put(VehicleStat.ROTATION_DECAY, 0.96f);
        } else if (VehicleDefinition.FLIGHT_PROFILE_HELICOPTER.equals(profile)
                || VehicleDefinition.FLIGHT_PROFILE_ROTORCRAFT.equals(profile)
                || VehicleDefinition.FLIGHT_PROFILE_QUADCOPTER.equals(profile)) {
            stats.put(VehicleStat.HELICOPTER_CLIMB_SPEED, speedBasis);
            stats.put(VehicleStat.HELICOPTER_FORWARD_BOOST, 1.5f);
            stats.put(VehicleStat.HELICOPTER_TILT_RESPONSE,
                    s.auxiliary() > 0f ? s.auxiliary() : 1.0f);
            stats.put(VehicleStat.HELICOPTER_ATTITUDE_DAMPING, 0.90f);
            stats.put(VehicleStat.YAW_SPEED,
                    s.turnRateMaxDegPerSec() > 0f ? s.turnRateMaxDegPerSec() : 4.0f);
            stats.put(VehicleStat.PITCH_SPEED, 3.5f);
            stats.put(VehicleStat.ROLL_FACTOR, 24f);
            stats.put(VehicleStat.ROTATION_DECAY, 0.95f);
        } else {
            stats.put(VehicleStat.ENGINE_SPEED, Math.max(0.01f, speedBasis / 500f));
            stats.put(VehicleStat.ACCELERATION,
                    s.accelerationMps2() > 0f ? s.accelerationMps2() : 1.0f);
            stats.put(VehicleStat.LIFT, 0.18f);
            stats.put(VehicleStat.GLIDE_FACTOR, 0.06f);
            stats.put(VehicleStat.ROLL_FACTOR,
                    s.turnRateMaxDegPerSec() > 0f ? s.turnRateMaxDegPerSec() : 35f);
            stats.put(VehicleStat.PITCH_SPEED,
                    s.brakingMps2() > 0f ? s.brakingMps2() : 3.5f);
            stats.put(VehicleStat.YAW_SPEED, 3.5f);
            stats.put(VehicleStat.ROTATION_DECAY,
                    s.suspensionStiffness() >= 0.80f ? s.suspensionStiffness() : 0.97f);
            stats.put(VehicleStat.STABILIZER, 0.15f);
        }
        FixedWingAeroConfig syntheticAero = VehicleDefinition.FLIGHT_PROFILE_AIRPLANE.equals(profile)
                ? inferFixedWingAeroFromStock(s, Math.max(10f, def.maxSpeed())) : null;
        VehicleDefinition syntheticAir = new VehicleDefinition(
                def.id().isBlank() ? "preview:air" : def.id(), VehicleType.AIR, def.name(),
                "", "", new VehicleProperties(stats), true, 100f,
                Math.max(0f, s.fuelConsumption()), 0, java.util.List.of(), java.util.List.of(),
                Math.max(1f, def.maxHealth()), 0f, 256.0, 1, "minecraft:happy_ghast", true, "red",
                null, java.util.List.of(), null, "", "", java.util.List.of(), "", "", Map.of(),
                profile, null, null, null, java.util.List.of(), Map.of(), 0f, 0f,
                java.util.List.of(), 5f, 3f, java.util.List.of(), null, null, null, 0f, null,
                bounds, java.util.List.of(), java.util.List.of(), java.util.List.of(), null,
                syntheticAero);
        return simulateAir(syntheticAir, tuning);
    }

    /**
     * Infers a representative fixed-wing aero config from the synced stock view when the full
     * {@code VehicleDefinition} is not available on the client.
     *
     * <p>The view's speed/acceleration/turn-rate fields rebuild the same synthetic IA stat map the
     * preview uses, then {@link FixedWingAeroConfig#inferFrom(VehicleProperties)} picks the closest
     * template. The view's {@code gripG} refines {@code max_lift_g} once it exceeds the mechanical
     * grip band, and {@code auxiliary} refines {@code stall_aoa_deg} when it is a legal AoA.</p>
     *
     * @param stock             synced stock physical baseline; {@code null} maps to empty
     * @param fallbackMaxSpeed  speed basis used when the view has no speed
     * @return a valid fixed-wing aero config, never {@code null}
     */
    public static FixedWingAeroConfig inferFixedWingAeroFromStock(TuningStockView stock,
                                                                  float fallbackMaxSpeed) {
        TuningStockView s = stock == null ? TuningStockView.EMPTY : stock;
        float speed = s.maxForwardSpeedMps() > 0f ? s.maxForwardSpeedMps()
                : (Float.isFinite(fallbackMaxSpeed) && fallbackMaxSpeed > 0f
                        ? fallbackMaxSpeed : 20f);
        Map<VehicleStat, Float> stats = new LinkedHashMap<>();
        stats.put(VehicleStat.ENGINE_SPEED, Math.max(0.01f, speed / 500f));
        stats.put(VehicleStat.ACCELERATION,
                s.accelerationMps2() > 0f ? s.accelerationMps2() : 1f);
        stats.put(VehicleStat.LIFT, 0.18f);
        stats.put(VehicleStat.GLIDE_FACTOR, 0.06f);
        stats.put(VehicleStat.ROLL_FACTOR,
                s.turnRateMaxDegPerSec() > 0f ? s.turnRateMaxDegPerSec() : 35f);
        stats.put(VehicleStat.PITCH_SPEED, s.brakingMps2() > 0f ? s.brakingMps2() : 3.5f);
        stats.put(VehicleStat.YAW_SPEED, 3.5f);
        stats.put(VehicleStat.ROTATION_DECAY,
                s.suspensionStiffness() >= 0.80f ? s.suspensionStiffness() : 0.97f);
        stats.put(VehicleStat.STABILIZER, 0.15f);
        FixedWingAeroConfig aero = FixedWingAeroConfig.inferFrom(new VehicleProperties(stats));
        Map<String, Float> overrides = new LinkedHashMap<>();
        if (s.gripG() > 0.5f) {
            overrides.put("max_lift_g", clamp(s.gripG(), 0.5f, 15f));
        }
        if (s.auxiliary() >= 5f && s.auxiliary() <= 45f) {
            overrides.put("stall_aoa_deg", s.auxiliary());
        }
        return overrides.isEmpty() ? aero : aero.override(overrides);
    }

    /** Convenience overload that uses the view's own speed basis as the fallback. */
    public static FixedWingAeroConfig inferFixedWingAeroFromStock(TuningStockView stock) {
        return inferFixedWingAeroFromStock(stock, 0f);
    }

    // ------------------------------------------------------------------ ground

    private static TuningTelemetrySnapshot simulateGround(VehicleDefinition definition,
                                                          VehicleTuning tuning) {
        GroundPhysicsConfig stock = definition.groundPhysics() == null
                ? GroundPhysicsConfig.defaultsFor(GroundProfile.STREET)
                : definition.groundPhysics();
        GroundPhysicsConfig tuned = TuningResolver.resolveGround(stock, tuning);
        if (tuned == null) {
            tuned = stock;
        }
        GroundTuningAxes stockAxes = GroundTuningAxes.STOCK;
        GroundTuningAxes tunedAxes = tuning == null || tuning.advanced() == null
                ? GroundTuningAxes.STOCK : tuning.advanced();
        Metrics stockMetrics = groundMetrics(stock, stockAxes);
        Metrics tunedMetrics = groundMetrics(tuned, tunedAxes);
        return new TuningTelemetrySnapshot(definition.id(), true, stockMetrics, tunedMetrics,
                groundPowerCurve(stock, tuned), groundSuspensionCurve(stock, tuned),
                groundCorneringCurve(stock, tuned), wheelBalance(tuned, tuning));
    }

    private static Metrics groundMetrics(GroundPhysicsConfig config, GroundTuningAxes axes) {
        GroundEffectiveTuning effective = effectiveOf(config);
        float topSpeed = solveTopSpeed(config, effective);
        float zeroTo100 = zeroTo100(config, effective);
        float brakeDistance = brakeDistance(config, topSpeed);
        float lateralG = maxLateralG(config, effective);
        return new Metrics(topSpeed, zeroTo100, brakeDistance, lateralG,
                handlingBalance(axes), 0f, 0f, 0f, 0f, 0f);
    }

    /**
     * Normalized cornering balance: positive = oversteer (loose rear), negative = understeer
     * (pushed nose). Each professional module contributes a bounded amount so no single slider can
     * dominate the whole balance.
     */
    private static float handlingBalance(GroundTuningAxes axes) {
        if (axes == null || axes.isStock()) {
            return 0f;
        }
        float arb = clamp(axes.arbRear() - axes.arbFront(), -1f, 1f) * 0.35f;
        float camber = clamp(axes.camberRear() - axes.camberFront(), -1f, 1f) * 0.15f;
        float toe = (-axes.toeFront() - axes.toeRear() * 0.8f) * 0.10f;
        float aero = clamp(axes.downforceFront() - axes.downforceRear(), -1f, 1f) * 0.20f;
        return clamp(arb + camber + toe + aero, -1f, 1f);
    }

    private static CurveSeries groundPowerCurve(GroundPhysicsConfig stock,
                                                GroundPhysicsConfig tuned) {
        GroundEffectiveTuning stockEffective = effectiveOf(stock);
        GroundEffectiveTuning tunedEffective = effectiveOf(tuned);
        float xMax = Math.max(1f, Math.max(solveTopSpeed(stock, stockEffective),
                solveTopSpeed(tuned, tunedEffective)));
        float[] stockY = new float[CURVE_POINTS];
        float[] tunedY = new float[CURVE_POINTS];
        for (int index = 0; index < CURVE_POINTS; index++) {
            float speed = xMax * index / (CURVE_POINTS - 1f);
            stockY[index] = accelAt(speed, stock, stockEffective);
            tunedY[index] = accelAt(speed, tuned, tunedEffective);
        }
        return curve("m/s", "m/s\u00B2", 0f, xMax, stockY, tunedY);
    }

    private static CurveSeries groundSuspensionCurve(GroundPhysicsConfig stock,
                                                     GroundPhysicsConfig tuned) {
        return curve("s", "blocks", 0f, 2.0f,
                suspensionStepResponse(stock), suspensionStepResponse(tuned));
    }

    private static CurveSeries groundCorneringCurve(GroundPhysicsConfig stock,
                                                     GroundPhysicsConfig tuned) {
        GroundEffectiveTuning stockEffective = effectiveOf(stock);
        GroundEffectiveTuning tunedEffective = effectiveOf(tuned);
        float xMax = Math.max(1f, Math.max(stock.maxForwardSpeed(), tuned.maxForwardSpeed()));
        float[] stockY = new float[CURVE_POINTS];
        float[] tunedY = new float[CURVE_POINTS];
        for (int index = 0; index < CURVE_POINTS; index++) {
            float speed = xMax * index / (CURVE_POINTS - 1f);
            stockY[index] = lateralGAt(speed, stock, stockEffective);
            tunedY[index] = lateralGAt(speed, tuned, tunedEffective);
        }
        return curve("m/s", "G", 0f, xMax, stockY, tunedY);
    }

    private static WheelBalanceSummary wheelBalance(GroundPhysicsConfig effectiveConfig,
                                                     VehicleTuning tuning) {
        GroundTuningAxes axes = tuning == null || tuning.advanced() == null
                ? GroundTuningAxes.STOCK : tuning.advanced();
        // Use the resolved (tuned) layout, never the stock one: an AWD front-torque slider must be
        // visible in the four-wheel diagram while the user drags it without applying first.
        DriveLayout layout = effectiveConfig == null ? null : effectiveConfig.drivetrain();
        if (layout == null) {
            float frontBrake = TuningReadouts.brakeFrontPercent(axes.brakeFrontBias());
            return new WheelBalanceSummary(0f, 0f, frontBrake, 100f - frontBrake,
                    TuningReadouts.camberDegrees(axes.camberFront()),
                    TuningReadouts.camberDegrees(axes.camberRear()),
                    TuningReadouts.arbStiffness(axes.arbFront()),
                    TuningReadouts.arbStiffness(axes.arbRear()), "");
        }
        float frontDrive = switch (layout.type()) {
            case FWD -> 100f;
            case RWD -> 0f;
            case AWD -> layout.frontTorqueRatio() * 100f;
        };
        float frontBrake = TuningReadouts.brakeFrontPercent(axes.brakeFrontBias());
        return new WheelBalanceSummary(frontDrive, 100f - frontDrive, frontBrake,
                100f - frontBrake, TuningReadouts.camberDegrees(axes.camberFront()),
                TuningReadouts.camberDegrees(axes.camberRear()),
                TuningReadouts.arbStiffness(axes.arbFront()),
                TuningReadouts.arbStiffness(axes.arbRear()), layout.type().name());
    }

    private static float[] suspensionStepResponse(GroundPhysicsConfig config) {
        // Drive the real production suspension integrator with a 0.25-block bump so the chart
        // matches the solver's front/rear springs and bump/rebound split exactly.
        GroundSuspensionDynamics dynamics = new GroundSuspensionDynamics(config);
        var wheels = config.wheelPositions();
        dynamics.seed(new double[] {0.0, 0.0, 0.0, 0.0}, 0.0, wheels);
        float[] ticks = new float[40];
        double[] bump = {0.25, 0.25, 0.25, 0.25};
        for (int tick = 0; tick < ticks.length; tick++) {
            ticks[tick] = (float) dynamics.offset(0);
            dynamics.updateWheels(bump, 0.0, wheels);
        }
        return resample(ticks);
    }

    private static float accelAt(float speed, GroundPhysicsConfig config,
                                 GroundEffectiveTuning effective) {
        double ratio = clamp(speed / Math.max(1.0E-3f, config.maxForwardSpeed()), 0f, 1f);
        double drive = config.acceleration() * effective.torqueCurveFactor(ratio);
        double resistance = config.engineBraking() + config.rollingResistance() * GRAVITY
                + config.dragCoefficient() * speed * speed * 0.0022;
        return finite(drive - resistance);
    }

    private static float solveTopSpeed(GroundPhysicsConfig config,
                                       GroundEffectiveTuning effective) {
        double maximum = Math.max(0.1f, config.maxForwardSpeed());
        if (accelAt((float) maximum, config, effective) >= 0f) {
            return (float) maximum;
        }
        double low = 0.0;
        double high = maximum;
        for (int iteration = 0; iteration < 24; iteration++) {
            double middle = (low + high) * 0.5;
            if (accelAt((float) middle, config, effective) >= 0f) {
                low = middle;
            } else {
                high = middle;
            }
        }
        return (float) Math.max(1.0, low);
    }

    private static float zeroTo100(GroundPhysicsConfig config,
                                   GroundEffectiveTuning effective) {
        double speed = 0.0;
        double time = 0.0;
        while (speed < ZERO_TO_100_MPS && time < MAX_ZERO_TO_100_SECONDS) {
            float acceleration = accelAt((float) speed, config, effective);
            if (acceleration <= 0f) {
                break;
            }
            speed += acceleration * TICK_SECONDS;
            time += TICK_SECONDS;
        }
        return speed >= ZERO_TO_100_MPS ? (float) time : MAX_ZERO_TO_100_SECONDS;
    }

    private static float brakeDistance(GroundPhysicsConfig config, float topSpeed) {
        double speed = Math.min(ZERO_TO_100_MPS, Math.max(0.0f, topSpeed));
        double deceleration = Math.max(0.5, config.braking());
        return (float) (speed * speed / (2.0 * deceleration));
    }

    private static float maxLateralG(GroundPhysicsConfig config,
                                     GroundEffectiveTuning effective) {
        return lateralGAt(20f, config, effective);
    }

    private static float lateralGAt(float speed, GroundPhysicsConfig config,
                                    GroundEffectiveTuning effective) {
        double averageGrip = (effective.frontGripScale() + effective.rearGripScale()) * 0.5;
        double aero = effective.downforceTotal() * effective.downforceSpeedFactor(speed) * 0.5;
        return (float) Math.max(0.0, Math.min(2.5, config.grip() * averageGrip + aero));
    }

    // --------------------------------------------------------------------- air

    private static TuningTelemetrySnapshot simulateAir(VehicleDefinition definition,
                                                       VehicleTuning tuning) {
        EffectiveAirPhysics stock = TuningResolver.resolveAir(definition, null);
        EffectiveAirPhysics tuned = TuningResolver.resolveAir(definition, tuning);
        if (stock == null) {
            stock = new EffectiveAirPhysics(definition.iaProperties(), definition.fuelConsumption(),
                    definition.engineReactionSpeed());
        }
        if (tuned == null) {
            tuned = stock;
        }
        FixedWingAeroConfig stockAero = stock.aero();
        FixedWingAeroConfig tunedAero = tuned.aero();
        boolean fixedWing = stockAero != null && tunedAero != null;
        return new TuningTelemetrySnapshot(definition.id(), false,
                airMetrics(definition, stock), airMetrics(definition, tuned),
                fixedWing ? fixedWingLiftCurve(stockAero, tunedAero)
                        : airPowerCurve(definition, stock, tuned),
                fixedWing ? fixedWingAttitudeCurve(stockAero, tunedAero)
                        : airAttitudeCurve(stock, tuned),
                fixedWing ? fixedWingEnvelopeCurve(stockAero, tunedAero)
                        : airEnvelopeCurve(definition, stock, tuned),
                WheelBalanceSummary.EMPTY);
    }

    private static Metrics airMetrics(VehicleDefinition definition,
                                      EffectiveAirPhysics effective) {
        VehicleProperties properties = effective.properties();
        String profile = AirPhysicsSolver.normalizeFlightProfile(definition.flightProfile());
        float cruise;
        float climb;
        if (VehicleDefinition.FLIGHT_PROFILE_SPACESHIP.equals(profile)) {
            cruise = properties.get(VehicleStat.SPACESHIP_FORWARD_SPEED);
            climb = properties.get(VehicleStat.SPACESHIP_VERTICAL_SPEED);
        } else if (VehicleDefinition.FLIGHT_PROFILE_HELICOPTER.equals(profile)
                || VehicleDefinition.FLIGHT_PROFILE_ROTORCRAFT.equals(profile)
                || VehicleDefinition.FLIGHT_PROFILE_QUADCOPTER.equals(profile)) {
            cruise = Math.max(5f, properties.get(VehicleStat.HELICOPTER_FORWARD_BOOST) * 10f);
            climb = properties.get(VehicleStat.HELICOPTER_CLIMB_SPEED);
        } else {
            cruise = Math.max(5f, properties.get(VehicleStat.ENGINE_SPEED) * 500f);
            climb = properties.get(VehicleStat.LIFT) * 100f;
        }
        float fuelEfficiency = 1f / (1f + Math.max(0f, effective.fuelConsumption()));
        float stallSpeed = 0f;
        float cornerSpeed = 0f;
        float stallAoa = 0f;
        float maxLift = 0f;
        float invertedLift = 0f;
        float aeroAssist = 0f;
        FixedWingAeroConfig aero = effective.aero();
        if (aero != null) {
            stallSpeed = aero.stallSpeed();
            cornerSpeed = aero.cornerSpeed();
            stallAoa = aero.stallAoaDeg();
            maxLift = aero.maxLiftG();
            invertedLift = aero.invertedLiftRatio();
            aeroAssist = (aero.assistAutoLevel() + aero.assistCoordTurn()
                    + aero.assistAutoTrim() + aero.assistAoaCushion()) * 0.25f;
        }
        return new Metrics(0f, 0f, 0f, 0f, 0f, cruise, climb,
                properties.get(VehicleStat.ROLL_FACTOR),
                properties.get(VehicleStat.PITCH_SPEED), fuelEfficiency,
                stallSpeed, cornerSpeed, stallAoa, maxLift, invertedLift, aeroAssist);
    }

    private static CurveSeries airPowerCurve(VehicleDefinition definition,
                                             EffectiveAirPhysics stock,
                                             EffectiveAirPhysics tuned) {
        float xMax = Math.max(5f, airMetrics(definition, stock).cruiseSpeedMps());
        float[] stockY = new float[CURVE_POINTS];
        float[] tunedY = new float[CURVE_POINTS];
        for (int index = 0; index < CURVE_POINTS; index++) {
            float ratio = index / (CURVE_POINTS - 1f);
            stockY[index] = airThrustAt(stock, ratio);
            tunedY[index] = airThrustAt(tuned, ratio);
        }
        return curve("m/s", "index", 0f, xMax, stockY, tunedY);
    }

    private static float airThrustAt(EffectiveAirPhysics effective, float speedRatio) {
        VehicleProperties properties = effective.properties();
        double engine = properties.get(VehicleStat.ENGINE_SPEED) * 500.0;
        double acceleration = Math.max(0.05, properties.get(VehicleStat.ACCELERATION));
        return finite((engine + properties.get(VehicleStat.LIFT) * 10.0)
                * acceleration * (1.0 - speedRatio));
    }

    private static CurveSeries airAttitudeCurve(EffectiveAirPhysics stock,
                                                EffectiveAirPhysics tuned) {
        return curve("s", "normalized", 0f, 2.0f,
                attitudeResponse(stock), attitudeResponse(tuned));
    }

    private static float[] attitudeResponse(EffectiveAirPhysics effective) {
        float decay = clamp(effective.properties().get(VehicleStat.ROTATION_DECAY), 0.80f, 0.998f);
        float[] ticks = new float[40];
        double value = 1.0;
        for (int tick = 0; tick < ticks.length; tick++) {
            ticks[tick] = (float) value;
            value *= decay;
        }
        return resample(ticks);
    }

    private static CurveSeries airEnvelopeCurve(VehicleDefinition definition,
                                                EffectiveAirPhysics stock,
                                                EffectiveAirPhysics tuned) {
        float xMax = Math.max(5f, airMetrics(definition, stock).cruiseSpeedMps());
        float[] stockY = new float[CURVE_POINTS];
        float[] tunedY = new float[CURVE_POINTS];
        for (int index = 0; index < CURVE_POINTS; index++) {
            float ratio = index / (CURVE_POINTS - 1f);
            stockY[index] = airLiftEnvelope(stock, ratio);
            tunedY[index] = airLiftEnvelope(tuned, ratio);
        }
        return curve("m/s", "lift", 0f, xMax, stockY, tunedY);
    }

    private static float airLiftEnvelope(EffectiveAirPhysics effective, float speedRatio) {
        VehicleProperties properties = effective.properties();
        double lift = properties.get(VehicleStat.LIFT) * 10.0
                + properties.get(VehicleStat.ROLL_FACTOR) * 0.35 * speedRatio
                + properties.get(VehicleStat.STABILIZER) * 5.0;
        return finite(lift);
    }

    // ---------------------------------------------------- fixed-wing telemetry

    /**
     * Lift Curve {@code CL(AoA)} sampled with the exact post-stall cosine blend of
     * {@link FixedWingAeroModel}: linear region, positive stall, negative inverted stall and the
     * template's post-stall floor.
     */
    private static CurveSeries fixedWingLiftCurve(FixedWingAeroConfig stock,
                                                  FixedWingAeroConfig tuned) {
        float[] stockY = new float[CURVE_POINTS];
        float[] tunedY = new float[CURVE_POINTS];
        for (int index = 0; index < CURVE_POINTS; index++) {
            float alpha = -10f + 45f * index / (CURVE_POINTS - 1f);
            stockY[index] = liftCoefficientAt(stock, alpha);
            tunedY[index] = liftCoefficientAt(tuned, alpha);
        }
        return curve("\u00B0", "CL", -10f, 35f, stockY, tunedY);
    }

    private static float liftCoefficientAt(FixedWingAeroConfig config, float alpha) {
        double positiveStall = config.stallAoaDeg();
        double negativeStall = -positiveStall * FixedWingAeroModel.NEGATIVE_STALL_RATIO;
        double stallFactor;
        if (alpha > positiveStall) {
            stallFactor = smoothStep((alpha - positiveStall) / (positiveStall * 1.10f));
        } else if (alpha < negativeStall) {
            stallFactor = smoothStep((negativeStall - alpha) / (positiveStall * 0.80f));
        } else {
            stallFactor = 0.0;
        }
        double linearCl = alpha >= 0f
                ? config.cl0() + config.liftSlope() * alpha
                : config.cl0() + config.liftSlope() * config.invertedLiftRatio() * alpha;
        if (stallFactor <= 0.0) {
            return (float) linearCl;
        }
        double peak = alpha >= 0f
                ? config.cl0() + config.liftSlope() * positiveStall
                : config.cl0() + config.liftSlope() * config.invertedLiftRatio() * negativeStall;
        double floor = peak * config.postStallLiftFloor();
        double ease = 0.5 - 0.5 * Math.cos(Math.PI * stallFactor);
        return (float) (linearCl + (floor - linearCl) * ease);
    }

    /**
     * Attitude Step Response: a 40-tick (2 s) step-and-release driven by the roll/pitch response,
     * angular damping and auto-level assist. Moving any of those sliders visibly moves the curve.
     */
    private static CurveSeries fixedWingAttitudeCurve(FixedWingAeroConfig stock,
                                                      FixedWingAeroConfig tuned) {
        return curve("s", "norm", 0f, 2.0f,
                wingAttitudeResponse(stock), wingAttitudeResponse(tuned));
    }

    private static float[] wingAttitudeResponse(FixedWingAeroConfig config) {
        float response = clamp(config.rollResponse() * 0.55f + config.pitchResponse() * 0.45f,
                0.01f, 2f);
        float approach = clamp(0.12f + response * 0.55f, 0.08f, 0.95f);
        float damping = clamp(config.angularDamping(), 0.01f, 1.5f);
        float autoLevel = clamp(config.assistAutoLevel(), 0f, 1f);
        float[] ticks = new float[40];
        double omega = 0.0;
        for (int tick = 0; tick < ticks.length; tick++) {
            if (tick < 10) {
                double target = 1.0 + 0.35 * response;
                omega += (target - omega) * approach;
            } else {
                omega *= 1.0 - damping * 0.25;
                omega *= 1.0 - autoLevel * 0.12;
            }
            ticks[tick] = (float) omega;
        }
        return resample(ticks);
    }

    /**
     * Turn Load Envelope {@code G(Airspeed)}: available lift from dynamic pressure over the stall
     * speed, capped by the structural {@code max_lift_g}, then reduced by the high-speed authority
     * taper and induced drag. This keeps every aero coefficient visible in the chart.
     */
    private static CurveSeries fixedWingEnvelopeCurve(FixedWingAeroConfig stock,
                                                      FixedWingAeroConfig tuned) {
        float xMax = Math.max(1f, Math.max(stock.referenceSpeed(), tuned.referenceSpeed()) * 1.15f);
        float[] stockY = new float[CURVE_POINTS];
        float[] tunedY = new float[CURVE_POINTS];
        for (int index = 0; index < CURVE_POINTS; index++) {
            float speed = xMax * index / (CURVE_POINTS - 1f);
            stockY[index] = loadFactorAt(speed, stock);
            tunedY[index] = loadFactorAt(speed, tuned);
        }
        return curve("m/s", "G", 0f, xMax, stockY, tunedY);
    }

    private static float loadFactorAt(float speed, FixedWingAeroConfig config) {
        if (!(speed > 0f)) {
            return 0f;
        }
        double stall = Math.max(1f, config.stallSpeed());
        double q = (speed / stall) * (speed / stall);
        double maxCl = config.cl0() + config.liftSlope() * config.stallAoaDeg();
        double clRef = Math.max(FixedWingAeroModel.REFERENCE_CL, config.cl0());
        double available = q * (maxCl / clRef);
        double instantaneous = Math.min(config.maxLiftG(), available);
        double cornerRatio = speed / Math.max(1f, config.cornerSpeed());
        double highSpeed = cornerRatio <= 1.0 ? 1.0
                : 1.0 - (1.0 - config.highSpeedAuthority())
                        * smoothStep((cornerRatio - 1.0) / 1.5);
        double inducedPenalty = 1.0 / (1.0 + config.inducedDrag()
                * Math.max(0.0, available - 1.0) * 0.6);
        return (float) Math.max(0.0, instantaneous * highSpeed * inducedPenalty);
    }

    private static float smoothStep(double value) {
        double t = Math.max(0.0, Math.min(1.0, value));
        return (float) (t * t * (3.0 - 2.0 * t));
    }

    // ----------------------------------------------------------------- helpers

    private static GroundEffectiveTuning effectiveOf(GroundPhysicsConfig config) {
        return config.derived() == null ? GroundEffectiveTuning.STOCK : config.derived();
    }

    private static CurveSeries curve(String xUnit, String yUnit, float xMin, float xMax,
                                     float[] stockY, float[] tunedY) {
        float yMin = Float.POSITIVE_INFINITY;
        float yMax = Float.NEGATIVE_INFINITY;
        for (int index = 0; index < stockY.length && index < tunedY.length; index++) {
            yMin = Math.min(yMin, Math.min(stockY[index], tunedY[index]));
            yMax = Math.max(yMax, Math.max(stockY[index], tunedY[index]));
        }
        if (!Float.isFinite(yMin)) {
            yMin = 0f;
        }
        if (!Float.isFinite(yMax)) {
            yMax = 1f;
        }
        if (yMax <= yMin) {
            yMax = yMin + 1f;
        }
        return new CurveSeries(xUnit, yUnit, xMin, xMax, yMin, yMax, stockY, tunedY);
    }

    /** Linearly resamples a 40-tick trace down to exactly {@link #CURVE_POINTS} points. */
    private static float[] resample(float[] ticks) {
        float[] result = new float[CURVE_POINTS];
        int last = Math.max(1, ticks.length - 1);
        for (int index = 0; index < CURVE_POINTS; index++) {
            int source = Math.round(index * last / (CURVE_POINTS - 1f));
            result[index] = ticks[Math.min(last, Math.max(0, source))];
        }
        return result;
    }

    private static float finite(double value) {
        return Float.isFinite((float) value) ? (float) value : 0f;
    }

    private static float clamp(float value, float min, float max) {
        return Float.isFinite(value) ? Math.max(min, Math.min(max, value)) : min;
    }
}
