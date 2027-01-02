package dev.flymetothemcoo.core.physics;

import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleInput;
import dev.flymetothemcoo.core.VehicleInstance;
import dev.flymetothemcoo.core.VehicleState;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.ia.AfterburnerConfig;
import dev.flymetothemcoo.core.ia.InterpolatedFloat;
import dev.flymetothemcoo.core.ia.VehicleProperties;
import dev.flymetothemcoo.core.ia.VehicleStat;
import java.util.Locale;

/**
 * Immersive Aircraft 26.2 physics port for the {@code AIR} flight profiles.
 *
 * <p>Equations and constants are ported from IA 26.2 {@code VehicleEntity},
 * {@code InventoryVehicleEntity}, {@code EngineVehicle}, {@code AircraftEntity},
 * {@code AirplaneEntity}, {@code Rotorcraft}, {@code AirshipEntity}, {@code GyrodyneEntity} and
 * {@code QuadrocopterEntity} (GPL-3.0). The platform only generalises data-driven differences:
 * {@code flight_profile} selects the control equations, {@code properties} supplies every numeric
 * coefficient, and no branch ever inspects {@code definition.id()} (Iron Rule 3).</p>
 *
 * <p>The eagerly computed direction fields and scalar arithmetic keep {@link #step} allocation
 * free; only the immutable input record and explicit {@link #state()} snapshots are objects.</p>
 */
public final class AirPhysicsSolver implements VehiclePhysicsSolver {
    public static final float ENGINE_THRUST_SCALE = 1.25f;
    public static final float ENGINE_SPEED_TO_MAX_SPEED = 500.0f;
    public static final float BASE_GRAVITY = -0.04f;
    public static final float WIND_CLEAR_WEATHER = 0.015f;
    public static final float MAX_PITCH_DEGREES = 75.0f;

    private static final float DEFAULT_ENGINE_REACTION_SPEED = 20.0f;
    private static final float AIRSHIP_ENGINE_REACTION_SPEED = 50.0f;
    private static final float MIN_ACCELERATION = 0.05f;
    private static final float TICKS_PER_SECOND = 20.0f;

    /** Platform-wide authoritative air-speed ceiling (m/s) shared by every {@code AIR} profile. */
    public static final double MAX_AIR_SPEED_MPS = 55.0;
    /** The same ceiling expressed in blocks per tick ({@code 2.75}), used before integration. */
    public static final double MAX_AIR_SPEED_BLOCKS_PER_TICK =
            MAX_AIR_SPEED_MPS / TICKS_PER_SECOND;
    private static final float WATER_ENGINE_DERATE = 0.1f;
    private static final float WATER_GRAVITY_SCALE = 0.25f;
    private static final float LAVA_GRAVITY_SCALE = 0.125f;
    private static final float WATER_BUOYANCY_GRAVITY = 0.04f;
    private static final float GROUND_THRUST_SCALE = 0.75f;
    private static final float WIND_OFFSET_STRENGTH = 0.005f;
    private static final float GYRODYNE_ENGINE_SPOOL_STEP = 0.05f;
    private static final float GYRODYNE_ENGINE_DECAY = 0.035f;
    private static final float GYRODYNE_LAUNCH_IMPULSE = 0.25f;
    private static final float QUADCOPTER_MAX_HEAD_YAW_ERROR = 60.0f;
    private static final float QUADCOPTER_INPUT_STEPS = 5.0f;
    private static final float DEFAULT_INPUT_STEPS = 10.0f;
    private static final float HELICOPTER_HORIZONTAL_POWER_THRESHOLD = 0.8f;
    private static final double HELICOPTER_LATERAL_SPEED_MPS = 6.0;
    private static final double HELICOPTER_LATERAL_ACCEL = 0.045;
    private static final int HELICOPTER_LATERAL_BRAKE_TICKS = 8;
    private static final float HELICOPTER_GROUND_PITCH_RECOVERY = 0.8f;
    /** Horizontal speed (m/s) at which the helicopter reaches its full speed-linked attitude. */
    private static final float HELICOPTER_ATTITUDE_SPEED_MPS = 26.0f;
    private static final float HELICOPTER_HOVER_PITCH_DEGREES = 24.0f;
    private static final float HELICOPTER_SPEED_PITCH_BONUS_DEGREES = 21.0f;
    private static final float HELICOPTER_MIN_ROLL_DEGREES = 22.0f;
    private static final float HELICOPTER_SPEED_ROLL_BONUS_DEGREES = 24.0f;
    private static final float HELICOPTER_MAX_ATTITUDE_DEGREES = AdvancedControls.ROTOR_LIMIT;
    private static final float HELICOPTER_PITCH_FOLLOW = 0.20f;
    private static final float HELICOPTER_BRAKE_TILT = 15f;
    private static final double HELICOPTER_LONGITUDINAL_BRAKE_SCALE = 0.85;
    private static final float HELICOPTER_BRAKE_TILT_SPEED_MPS = 16f;
    private static final float HELICOPTER_SETTLE_SPEED_MPS = 3f;
    private static final float HELICOPTER_HOVER_BANK = 14f;
    private static final float HELICOPTER_HOVER_YAW_SHARE = 0.22f;
    private static final float HELICOPTER_TURN_BLEND_START_MPS = 4f;
    private static final float HELICOPTER_TURN_BLEND_END_MPS = 18f;
    private static final float HELICOPTER_PITCH_RETURN = 0.12f;
    private static final float HELICOPTER_ROLL_FOLLOW = 0.22f;
    /** Coasting retention floor: keeps high-speed momentum when no forward/back input is held. */
    private static final float HELICOPTER_AIR_RETENTION = 0.968f;
    private static final float DEGREES_TO_RADIANS = (float) (Math.PI / 180.0);
    /**
     * Maximum change of the configured ground-taxi forward speed per tick
     * (0.02 blocks/tick = 0.4 m/s per tick, i.e. 8 m/s²). The configured steady speed is reached
     * in about 12 ticks and never overshoots.
     */
    private static final double GROUND_TAXI_ACCEL = 0.02;
    private static final double RUNWAY_COAST_BRAKE = 0.25;
    private static final float ROTATION_PITCH = -6f;

    private VehicleProperties properties;
    private RotorDrive rotorDrive;
    public RotorDrive rotorDrive() { return rotorDrive; }
    private final WheelMotion wheels = new WheelMotion();
    private final String flightProfile;
    /** Raw caller token; null/unknown profiles must not silently gain advanced controls. */
    private final String configuredProfileToken;
    private boolean supportsAdvanced;
    private final float fuelCapacity;
    private float fuelConsumptionPerSecond;
    private final float blocksPerFuel;
    private final boolean fuelEnabled;
    private final float maxHealth;
    private final float minDurability;
    private final AfterburnerConfig afterburner;
    private float configuredEngineReactionSpeed;
    /** {@code physics.ground_taxi_speed} in m/s, or a negative value when not configured. */
    private float groundTaxiSpeedMps;
    private double rotationSpeed;
    private double takeoffAcceleration;
    private double landingDeceleration;
    private boolean helicopterAutoThrottle;
    private float helicopterSpinUpTicks;
    private float helicopterTiltResponse;
    private float helicopterStrafeSpeed;
    private float helicopterForwardBoost;
    private HelicopterAssist helicopterAssist;
    private SpaceshipLimits spaceshipLimits;

    private double maxAltitudeY;
    private double x;
    private double y;
    private double z;
    private double velocityX;
    private double velocityY;
    private double velocityZ;

    private float yaw;
    private float pitch;
    private AircraftAttitude bodyAttitude;
    private int lateralBrakeTicks;
    private float roll;
    private boolean advanced;
    // The block sweep can reject rotation after the velocity integrator has run.
    private float previousYaw;
    private float previousPitch;
    private float previousRoll;
    private AircraftAttitude previousBodyAttitude;

    /** Immutable fixed-wing simcade configuration; inferred for legacy packs. */
    private FixedWingAeroConfig aeroConfig;
    private float hitboxWidth;
    private float hitboxHeight;
    private AirHitbox.Roof roof;
    /** Reusable fixed-wing rate/telemetry state: zero allocation in the 20 Hz hot path. */
    private final FixedWingAeroState aeroState = new FixedWingAeroState();
    /** Explicit assist override used by tests; {@code null} follows {@code !advanced}. */
    private Boolean aeroAssistOverride;

    private double lastY;
    private boolean lastYInitialized;
    private boolean onGround = true;
    private boolean retainShipFlight;
    private float shipDrive;
    private int blockedDrive, pendingCut;

    public int consumeShipThrottleCut() {
        int direction = pendingCut;
        pendingCut = 0;
        return direction;
    }

    /**
     * Clears the one-shot wall-impact throttle cut and every derived drive latch. Called when a
     * ship session ends without a valid pilot, so a later rider never inherits a stale cut.
     */
    public void clearShipDriveCut() {
        blockedDrive = 0;
        pendingCut = 0;
        shipDrive = 0f;
    }
    private float inWaterLevel;

    private float engineTarget;
    private final InterpolatedFloat enginePower = new InterpolatedFloat(20.0f);
    private final InterpolatedFloat engineRotation = new InterpolatedFloat(5.0f);
    private final InterpolatedFloat pressingX;
    private final InterpolatedFloat pressingY;
    private final InterpolatedFloat pressingZ;

    private float fuel;
    private float health;
    private int tickCount;
    private float lastRawPitch;
    private float lastTickFuelConsumed;
    private double lastTickDistanceMoved;
    private boolean afterburnerActive;

    private double forwardX;
    private double forwardY;
    private double forwardZ;
    private double rightX;
    private double rightZ;
    private double topX;
    private double topY;
    private double topZ;

    public AirPhysicsSolver(VehicleDefinition definition, VehicleInstance instance) {
        this(definition.iaProperties(), definition.flightProfile(), definition.fuelCapacity(),
                definition.fuelConsumption(), definition.fuelEnabled(), definition.maxHealth(),
                definition.minDurability(), definition.maxAltitudeY(), instance.x(), instance.y(),
                instance.z(), instance.yaw(), instance.pitch(), instance.fuel(), instance.health(),
                definition.afterburner(), definition.blocksPerFuel(),
                definition.engineReactionSpeed());
        this.aeroConfig = definition.aero();
        configureHitbox(definition);
    }

    /** Also called on pack reload. Standalone simulations without a definition use a point. */
    public void configureHitbox(VehicleDefinition definition) {
        hitboxWidth = definition.hitbox().width();
        hitboxHeight = definition.hitbox().height();
        roof = definition.collisionBox() == null ? null : definition.collisionBox().roof();
    }

    public AirPhysicsSolver(VehicleProperties properties, String flightProfile, float fuelCapacity,
                            float fuelConsumptionPerSecond, boolean fuelEnabled, float maxHealth,
                            float minDurability, double maxAltitudeY, double x, double y, double z,
                            float yaw, float pitch, float fuel, float health,
                            AfterburnerConfig afterburner) {
        this(properties, flightProfile, fuelCapacity, fuelConsumptionPerSecond, fuelEnabled,
                maxHealth, minDurability, maxAltitudeY, x, y, z, yaw, pitch, fuel, health,
                afterburner, 0f, 0f);
    }

    public AirPhysicsSolver(VehicleProperties properties, String flightProfile, float fuelCapacity,
                            float fuelConsumptionPerSecond, boolean fuelEnabled, float maxHealth,
                            float minDurability, double maxAltitudeY, double x, double y, double z,
                            float yaw, float pitch, float fuel, float health,
                            AfterburnerConfig afterburner, float blocksPerFuel) {
        this(properties, flightProfile, fuelCapacity, fuelConsumptionPerSecond, fuelEnabled,
                maxHealth, minDurability, maxAltitudeY, x, y, z, yaw, pitch, fuel, health,
                afterburner, blocksPerFuel, 0f);
    }

    public AirPhysicsSolver(VehicleProperties properties, String flightProfile, float fuelCapacity,
                            float fuelConsumptionPerSecond, boolean fuelEnabled, float maxHealth,
                            float minDurability, double maxAltitudeY, double x, double y, double z,
                            float yaw, float pitch, float fuel, float health,
                            AfterburnerConfig afterburner, float blocksPerFuel,
                            float engineReactionSpeed) {
        this.properties = properties == null ? new VehicleProperties(null) : properties;
        this.flightProfile = normalizeFlightProfile(flightProfile);
        this.configuredProfileToken = flightProfile;
        this.fuelCapacity = Math.max(1.0f, fuelCapacity);
        this.blocksPerFuel = Float.isFinite(blocksPerFuel) && blocksPerFuel > 0f ? blocksPerFuel : 0f;
        this.fuelEnabled = fuelEnabled;
        this.maxHealth = Math.max(1.0f, maxHealth);
        this.minDurability = Math.min(this.maxHealth, Math.max(0.0f, minDurability));
        this.afterburner = afterburner == null ? AfterburnerConfig.DISABLED : afterburner;
        refreshDerivedProperties(this.properties, fuelConsumptionPerSecond, engineReactionSpeed);
        this.aeroConfig = FixedWingAeroConfig.inferFrom(this.properties);
        this.maxAltitudeY = maxAltitudeY;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = wrapDegrees(yaw);
        this.pitch = clamp(pitch, -MAX_PITCH_DEGREES, MAX_PITCH_DEGREES);
        this.fuel = clamp(fuel, 0f, this.fuelCapacity);
        this.health = clamp(health, 0f, this.maxHealth);
        this.lastY = y;
        this.lastYInitialized = true;
        float inputSteps = isQuadcopter() ? QUADCOPTER_INPUT_STEPS : DEFAULT_INPUT_STEPS;
        this.pressingX = new InterpolatedFloat(inputSteps);
        this.pressingY = new InterpolatedFloat(inputSteps);
        this.pressingZ = new InterpolatedFloat(inputSteps);
    }

    /**
     * Rebuilds every property-derived cache without touching the authoritative motion state.
     * Used by the server runtime when a tuning is applied or a pack is hot-reloaded: position,
     * attitude, velocity, fuel and health stay exactly where they were.
     *
     * @param effectiveProperties tuned IA stat map; null is ignored
     * @param fuelConsumption      tuned fuel consumption in fuel units per second
     * @param engineReactionSpeed  tuned engine spool constant; {@code 0} keeps the profile default
     */
    public void reconfigure(VehicleProperties effectiveProperties, float fuelConsumption,
                            float engineReactionSpeed) {
        if (effectiveProperties == null) {
            return;
        }
        refreshDerivedProperties(effectiveProperties, fuelConsumption, engineReactionSpeed);
    }

    /**
     * Applies a fully resolved tuning snapshot (Phase 7C / Issue #14): IA stats, fuel consumption,
     * engine spool and the fixed-wing aero configuration all swap in place. A tuning without an
     * explicit aero config falls back to the inferred one for the tuned stats.
     */
    public void reconfigure(EffectiveAirPhysics effective) {
        if (effective == null) {
            return;
        }
        reconfigure(effective.properties(), effective.fuelConsumption(),
                effective.engineReactionSpeed());
        this.aeroConfig = effective.aero() != null ? effective.aero()
                : FixedWingAeroConfig.inferFrom(effective.properties());
        this.aeroState.reset();
    }

    /** Replaces the fixed-wing aero configuration without touching motion state (tests/reload). */
    public void setAeroConfig(FixedWingAeroConfig config) {
        if (config != null) {
            this.aeroConfig = config;
            this.aeroState.reset();
        }
    }

    /** @return the read-only fixed-wing rate/telemetry state for HUD and tests */
    public FixedWingAeroState aeroState() {
        return aeroState;
    }

    /**
     * Forces the native-mode assist guard rails on or off for deterministic tests.
     * Passing {@code null} restores the default automatic rule ({@code !advanced}).
     */
    public void setAeroAssistEnabled(Boolean enabled) {
        this.aeroAssistOverride = enabled;
    }

    private boolean aeroAssistActive() {
        return !advanced && (aeroAssistOverride == null || aeroAssistOverride);
    }

    private void refreshDerivedProperties(VehicleProperties effective, float fuelConsumption,
                                          float engineReactionSpeed) {
        this.properties = effective;
        this.supportsAdvanced = AdvancedControls.supported(this.configuredProfileToken,
                effective.get(VehicleStat.YAW_SPEED), effective.get(VehicleStat.PITCH_SPEED),
                effective.get(VehicleStat.ROLL_FACTOR));
        this.fuelConsumptionPerSecond = Math.max(0f, fuelConsumption);
        this.configuredEngineReactionSpeed = Float.isFinite(engineReactionSpeed)
                ? Math.max(0f, engineReactionSpeed) : 0f;
        float configuredTaxiSpeed = effective.get(VehicleStat.GROUND_TAXI_SPEED);
        this.groundTaxiSpeedMps = Float.isFinite(configuredTaxiSpeed) && configuredTaxiSpeed >= 0f
                ? Math.min(20f, configuredTaxiSpeed) : -1f;
        double engineSpeed = effective.get(VehicleStat.ENGINE_SPEED);
        double lift = effective.get(VehicleStat.LIFT);
        double liftReference = lift > 0.0 ? 2.1 / lift : 0.0;
        this.rotationSpeed = clamp(Math.max(engineSpeed * ENGINE_SPEED_TO_MAX_SPEED * 0.7,
                liftReference), 8.0, 35.0) / TICKS_PER_SECOND;
        this.takeoffAcceleration = runwayAcceleration(VehicleStat.TAKEOFF_ROLL_DISTANCE);
        this.landingDeceleration = runwayAcceleration(VehicleStat.LANDING_BRAKE_DISTANCE);
        this.helicopterAutoThrottle = effective.get(VehicleStat.HELICOPTER_AUTO_THROTTLE) >= 0.5f;
        float spinUpSeconds = effective.get(VehicleStat.HELICOPTER_SPIN_UP_SECONDS);
        this.helicopterSpinUpTicks = Float.isFinite(spinUpSeconds)
                ? Math.max(1f, Math.min(600f, spinUpSeconds * TICKS_PER_SECOND)) : 50f;
        this.helicopterTiltResponse = tiltResponse(effective);
        float strafe = effective.get(VehicleStat.HELICOPTER_STRAFE_SPEED);
        this.helicopterStrafeSpeed = Float.isFinite(strafe)
                ? Math.max(0f, Math.min(1f, strafe)) : 0f;
        float forward = effective.get(VehicleStat.HELICOPTER_FORWARD_BOOST);
        this.helicopterForwardBoost = Float.isFinite(forward)
                ? Math.max(0.1f, Math.min(4f, forward)) : 1f;
        this.helicopterAssist = isHelicopter() ? new HelicopterAssist(effective) : null;
        this.spaceshipLimits = isSpaceship() ? new SpaceshipLimits(
                spaceshipStat(VehicleStat.SPACESHIP_FORWARD_SPEED, .5f, 55f),
                spaceshipStat(VehicleStat.SPACESHIP_REVERSE_SPEED, .5f, 55f),
                spaceshipStat(VehicleStat.SPACESHIP_STRAFE_SPEED, .5f, 55f),
                spaceshipStat(VehicleStat.SPACESHIP_VERTICAL_SPEED, .5f, 30f),
                spaceshipStat(VehicleStat.SPACESHIP_ACCELERATION, 1f, 100f),
                spaceshipStat(VehicleStat.SPACESHIP_BRAKING, 1f, 100f)) : null;
    }

    public static String normalizeFlightProfile(String value) {
        String normalized = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case VehicleDefinition.FLIGHT_PROFILE_AIRSHIP -> VehicleDefinition.FLIGHT_PROFILE_AIRSHIP;
            case VehicleDefinition.FLIGHT_PROFILE_ROTORCRAFT, "GYRODYNE" ->
                    VehicleDefinition.FLIGHT_PROFILE_ROTORCRAFT;
            case VehicleDefinition.FLIGHT_PROFILE_QUADCOPTER, "QUADROCOPTER" ->
                    VehicleDefinition.FLIGHT_PROFILE_QUADCOPTER;
            case VehicleDefinition.FLIGHT_PROFILE_HELICOPTER ->
                    VehicleDefinition.FLIGHT_PROFILE_HELICOPTER;
            case VehicleDefinition.FLIGHT_PROFILE_SPACESHIP ->
                    VehicleDefinition.FLIGHT_PROFILE_SPACESHIP;
            default -> VehicleDefinition.FLIGHT_PROFILE_AIRPLANE;
        };
    }

    public String flightProfile() {
        return flightProfile;
    }

    @Override
    public VehicleType type() {
        return VehicleType.AIR;
    }

    @Override
    public void step(VehiclePhysicsInput input) {
        step(input, null);
    }

    /** The adapter can supply additional support columns for a displaced, inverted roof. */
    public void step(VehiclePhysicsInput input, AirHitbox.SupportProbe terrain) {
        lastTickFuelConsumed = 0f;
        lastTickDistanceMoved = 0.0;
        previousYaw = yaw;
        previousPitch = pitch;
        previousRoll = roll;
        previousBodyAttitude = bodyAttitude;

        VehicleInput control = input.control();
        float throttle = clamp(control.throttle(), -1f, 1f);
        float pitchInput = clamp(control.pitch(), -1f, 1f);
        boolean hasControl = input.hasControl() && (!control.advanced() || supportsAdvanced);
        boolean nextAdvanced = hasControl && control.advanced();
        boolean bodyAxes = nextAdvanced && control.bodyAxes() && !onGround
                && (isAirplane() || (isHelicopter() && control.rotorAxes())
                    || (isSpaceship() && control.spaceshipAxes()));
        if (bodyAxes && bodyAttitude == null) {
            if (spaceshipLimits != null) pitch = roll = 0;
            bodyAttitude = AircraftAttitude.from(yaw, pitch, roll);
        } else if (!bodyAxes) {
            bodyAttitude = null;
            lateralBrakeTicks = 0;
        }
        if (advanced != nextAdvanced) {
            // Switching modes must not carry stick history into automatic bank, taxi or lift.
            pressingX.reset(0f);
            pressingY.reset(0f);
            pressingZ.reset(0f);
            lastRawPitch = 0f;
            advanced = nextAdvanced;
        }
        boolean inWater = input.inWater();
        boolean inLava = input.inLava();
        // Issue #14: the unified fixed-wing model owns every airborne tick. Ground, water and
        // lava handling stay on the historical IA path so taxi/takeoff/landing never regress.
        boolean fixedWingFlight = isAirplane() && !onGround && !inWater && !inLava;

        if (!Double.isFinite(velocityX) || !Double.isFinite(velocityY)
                || !Double.isFinite(velocityZ)) {
            velocityX = 0.0;
            velocityY = 0.0;
            velocityZ = 0.0;
        }
        // 1. Engine power, rotation and fuel burn (EngineVehicle.tick).
        boolean powered = isPowered();
        boolean governed = isHelicopter() && nextAdvanced && control.rotorAxes() && control.brake() && !inWater && !inLava;
        if (governed) {
            if (rotorDrive == null) rotorDrive = new RotorDrive(enginePower.getSmooth());
            throttle = Math.max(0f,throttle);
            rotorDrive.tick(powered,throttle,Math.hypot(velocityX,velocityZ)*20,velocityY*20,y-input.groundY(),onGround);
            engineTarget = powered ? 1 : 0;
        } else rotorDrive = null;
        boolean spaceshipFlight = spaceshipLimits != null && hasControl && powered && !inWater && !inLava;
        float requestedDrive = control.spaceshipAxes() ? control.longitudinal() : control.pitch();
        if (!spaceshipFlight || requestedDrive * blockedDrive <= 0) blockedDrive = 0;
        retainShipFlight = spaceshipFlight && bodyAxes && control.brake();
        if (!hasControl || !powered) {
            engineTarget = 0f;
        }
        if (spaceshipLimits != null) {
            engineTarget = spaceshipFlight && (!onGround || throttle > 0f) ? 1f : 0f;
        }
        float acceleration = Math.max(MIN_ACCELERATION, properties.get(VehicleStat.ACCELERATION));
        enginePower.setSteps(engineReactionSpeed() / acceleration);
        if (governed) enginePower.reset(rotorDrive.rpm());
        else enginePower.update(engineTarget * (inWater ? WATER_ENGINE_DERATE : 1.0f));
        float effectivePower = powered ? enginePower.getSmooth() : 0f;
        engineRotation.update((engineRotation.getValue() + (governed ? rotorDrive.rpm() : effectivePower)) % 1000.0f);

        if (isAirplane() && hasControl && powered && throttle != 0f) {
            engineTarget = clamp(engineTarget + 0.1f * throttle, 0f, 1f);
        }
        boolean onRunway = onGround && !inWater && !inLava && Double.isFinite(input.groundY());
        boolean taxi = onRunway && isAirplane() && input.wheelSteering() && hasControl;
        double brakeStrength = 0.0;
        boolean takeoffRoll = false;
        if (onRunway && (takeoffAcceleration > 0.0 || landingDeceleration > 0.0)) {
            double requestedBrake = !hasControl || !powered || control.brake() ? 1.0 : Math.max(0f, -throttle);
            takeoffRoll = takeoffAcceleration > 0.0 && engineTarget == 1f && requestedBrake == 0.0;
            if (landingDeceleration > 0.0) {
                brakeStrength = requestedBrake;
                // Keep passive rollout gentler than active braking and hand low speed back to taxi.
                double taxiLimit = (groundTaxiSpeedMps >= 0f ? groundTaxiSpeedMps : 5f) / TICKS_PER_SECOND;
                if (brakeStrength == 0.0 && engineTarget < 1f
                        && velocityX * velocityX + velocityZ * velocityZ > taxiLimit * taxiLimit) {
                    brakeStrength = RUNWAY_COAST_BRAKE;
                }
            }
        }
        boolean calibratedRoll = takeoffRoll || brakeStrength > 0.0;

        boolean assist = helicopterAssist != null && hasControl && !advanced && powered
                && !inWater && !inLava && effectivePower >= HELICOPTER_HORIZONTAL_POWER_THRESHOLD;
        boolean assistAirborne = assist && !onGround;
        if (helicopterAssist != null && !assistAirborne) {
            helicopterAssist.reset();
        }
        // 2. Roll interpolation and immersion.
        if (spaceshipLimits == null && !assistAirborne && !bodyAxes && !fixedWingFlight) {
            updateRoll(control);
        }
        if (inWater) {
            inWaterLevel = Math.min(1.0f, inWaterLevel + 0.05f);
        } else {
            inWaterLevel = Math.max(0.0f, inWaterLevel - 0.05f);
        }

        // 3. Afterburner state (FR-02 / §4.5.2). Fuel is burned after the distance is known.
        afterburnerActive = blockedDrive == 0 && !takeoffRoll && afterburner.enabled() && input.afterburnerActive() && powered
                && effectivePower > 0f;
        float speedMultiplier = afterburnerActive ? afterburner.speedMultiplier() : 1f;
        float fuelMultiplier = afterburnerActive ? afterburner.fuelMultiplier() : 1f;

        // 4. Velocity, lift, glide, friction, wind (AircraftEntity + profile overrides).
        boolean lateralManeuver = bodyAxes && control.rotorAxes()
                && effectivePower >= HELICOPTER_HORIZONTAL_POWER_THRESHOLD
                && (control.lateral() != 0 || lateralBrakeTicks > 0);
        if (governed) {
            updateGovernedRotor(control);
        } else if (spaceshipFlight && effectivePower > 0f) {
            updateSpaceship(control, throttle, effectivePower, speedMultiplier);
        } else {
            shipDrive = 0f;
            if (fixedWingFlight) {
                updateFixedWingAir(control, throttle, pitchInput, effectivePower, speedMultiplier,
                        hasControl);
            } else {
                updateVelocity(inWater, inLava, spaceshipLimits == null ? effectivePower : 0f,
                        assist, lateralManeuver, calibratedRoll);
            }
        }

        // 5. Pilot controller.
        if (hasControl && spaceshipLimits == null && !governed && !fixedWingFlight) {
            if (assist) {
                updateAssistedHelicopter(control, throttle, pitchInput, effectivePower, speedMultiplier);
            } else {
                updateController(control, throttle, pitchInput, powered, effectivePower,
                        speedMultiplier, input.pilotHeadYaw(), calibratedRoll, taxi);
            }
        }
        if (takeoffRoll) {
            applyTakeoffRoll(effectivePower, pitchInput);
        } else if (brakeStrength > 0.0) {
            double speed = Math.sqrt(velocityX * velocityX + velocityZ * velocityZ);
            double deceleration = landingDeceleration * brakeStrength;
            double retention = speed > deceleration ? 1.0 - deceleration / speed : 0.0;
            velocityX *= retention;
            velocityZ *= retention;
            velocityY = Math.min(0.0, velocityY);
        }

        // 6. Absolute Y ceiling (D17) and integration.
        double previousX = x;
        double previousY = y;
        double previousZ = z;
        if (y > maxAltitudeY - 1.0 && velocityY > 0.0) {
            velocityY *= Math.max(0.0, maxAltitudeY - y);
        }
        // Platform-wide hard ceiling: no dive, boost or wind may push any AIR profile past
        // 55 m/s, which keeps server chunk streaming ahead of the vehicle.
        double currentSpeed = speedBlocksPerTick();
        if (currentSpeed > MAX_AIR_SPEED_BLOCKS_PER_TICK) {
            double capScale = MAX_AIR_SPEED_BLOCKS_PER_TICK / currentSpeed;
            velocityX *= capScale;
            velocityY *= capScale;
            velocityZ *= capScale;
        }
        if (taxi) {
            double heading = Math.toRadians(yaw);
            double travel = -Math.sin(heading) * velocityX + Math.cos(heading) * velocityZ;
            if ((control.brake() || throttle < 0) && Math.abs(travel) < .005) travel = 0;
            float steer = advanced ? control.yaw() : -pressingX.getSmooth();
            double rate = Math.max(0, properties.get(VehicleStat.YAW_SPEED));
            wheels.roll(yaw, travel, WheelMotion.FULL_LOCK * clamp(steer, -1f, 1f),
                    4, 0, -1, rate * TICKS_PER_SECOND);
            yaw = wheels.yaw;
            velocityX = wheels.vx;
            velocityZ = wheels.vz;
        }
        if (spaceshipLimits != null && onGround) velocityX = velocityZ = 0;
        x += taxi ? wheels.dx : velocityX;
        y += velocityY;
        z += taxi ? wheels.dz : velocityZ;

        if (y >= maxAltitudeY) {
            y = maxAltitudeY;
            if (velocityY > 0.0) {
                velocityY = 0.0;
            }
            if (bodyAttitude == null && pitch < 0.0f) {
                pitch *= 0.85f;
            }
        }

        resolveSupport(input.groundY(), terrain, previousY, throttle);

        double deltaX = x - previousX;
        double deltaY = y - previousY;
        double deltaZ = z - previousZ;
        lastTickDistanceMoved = Math.sqrt(deltaX * deltaX + deltaY * deltaY + deltaZ * deltaZ);

        // 6b. Fuel burn by distance travelled (FR-02 / §4.5.2), after integration so the exact
        // blocks-per-fuel ratio is used instead of IA's per-second fuel stat.
        if (fuelEnabled && powered && engineTarget > 0f) {
            float burnPerTick;
            if (blocksPerFuel > 0f) {
                float distanceBurn = (float) (lastTickDistanceMoved / blocksPerFuel) * fuelMultiplier;
                float idleBurn = 0.0002f * engineTarget * fuelMultiplier;
                burnPerTick = Math.max(distanceBurn, idleBurn);
            } else {
                burnPerTick = engineTarget * (fuelConsumptionPerSecond / TICKS_PER_SECOND)
                        * properties.get(VehicleStat.FUEL) * fuelMultiplier;
            }
            float before = fuel;
            fuel = Math.max(0f, fuel - burnPerTick);
            lastTickFuelConsumed = before - fuel;
        }

        // 7. Smoothed input feedback for next tick and BBAnimationVariables.
        if (hasControl) {
            // Keep the left-positive convention of the animation telemetry.
            pressingX.update(clamp(advanced ? -control.yaw() : control.steer(), -1f, 1f));
            pressingY.update(throttle);
            pressingZ.update(pitchInput);
            lastRawPitch = pitchInput;
        } else {
            pressingX.update(0f);
            pressingY.update(0f);
            pressingZ.update(0f);
            lastRawPitch = 0f;
        }
        tickCount++;
    }

    private void resolveSupport(double ground, AirHitbox.SupportProbe terrain, double previousY,
                                float throttle) {
        double floor = minimumOriginY(ground, terrain, previousY, yaw, pitch, roll);
        boolean rotated = pitch != previousPitch || roll != previousRoll || yaw != previousYaw;
        // A powered ship holds world Y while its nose levels. Follow only the loss of
        // clearance on the same support, never a disappearing floor or a released launch.
        boolean settling = rotated && spaceshipLimits != null && onGround
                && throttle <= 0 && velocityY <= 0 && previousY > floor;
        if (settling || (rotated && floor > maxAltitudeY)) {
            double oldFloor = minimumOriginY(ground, terrain, previousY, previousYaw, previousPitch, previousRoll);
            settling = settling && Math.abs(previousY - oldFloor) <= SweptBlockCollision.MOVE_EPSILON;
            if (floor > maxAltitudeY && oldFloor <= maxAltitudeY) {
                rejectRotation();
                floor = oldFloor;
            }
        }
        if (Double.isFinite(floor) && (y <= floor || settling)) {
            y = Math.min(floor, maxAltitudeY);
            velocityY = y >= maxAltitudeY ? 0 : Math.max(0, velocityY);
            contactGround();
        } else {
            onGround = false;
        }
    }

    private double minimumOriginY(double ground, AirHitbox.SupportProbe terrain, double previousY,
                                  float testYaw, float testPitch, float testRoll) {
        if (roof == null || terrain == null || !AirHitbox.inverted(testPitch, testRoll)) {
            return ground + AirHitbox.clearance(hitboxWidth, hitboxHeight, roof, testPitch, testRoll);
        }
        double body = ground + AirHitbox.clearance(hitboxWidth, hitboxHeight, null, testPitch, testRoll);
        return Math.max(body, roof.minimumOriginY(terrain, x, previousY, z,
                testYaw, testPitch, testRoll, previousPitch, previousRoll));
    }

    /** Revert this tick's rotation when the body cannot fit below the altitude limit. */
    public void rejectRotation() {
        yaw = previousYaw;
        pitch = previousPitch;
        roll = previousRoll;
        bodyAttitude = previousBodyAttitude;
        if (isAirplane()) aeroState.reset();
    }

    private void updateRoll(VehicleInput control) {
        if (onGround) {
            roll *= 0.9f;
        } else if (advanced) {
            float rate = AdvancedControls.rollRate(properties.get(VehicleStat.ROLL_FACTOR));
            float bank = roll + rate * clamp(control.roll(), -1f, 1f);
            float limit = AdvancedControls.rollLimit(flightProfile);
            roll = isAirplane() ? wrapDegrees(bank) : clamp(bank, -limit, limit);
        } else if (isHelicopter()) {
            // Speed-linked bank: a slow hover stays restrained, while a fast run leans hard into
            // the turn. The sign remains exactly -pressingX (positive steer banks left).
            float maxHeliRoll = helicopterRollLimit(properties, helicopterTiltResponse, speedRatio());
            float targetRoll = -pressingX.getSmooth() * maxHeliRoll * (1.0f - inWaterLevel);
            roll += (targetRoll - roll) * HELICOPTER_ROLL_FOLLOW;
        } else {
            roll = -pressingX.getSmooth() * properties.get(VehicleStat.ROLL_FACTOR)
                    * (1.0f - inWaterLevel);
        }
    }

    /**
     * Issue #14 fixed-wing airborne path: engine thrust plus the unified simcade aero model.
     * Ground/taxi/runway logic never reaches this method.
     */
    private void updateFixedWingAir(VehicleInput control, float throttle, float pitchInput,
                                    float effectivePower, float speedMultiplier,
                                    boolean hasControl) {
        boolean assist = hasControl && aeroAssistActive();
        float brakeStrength = Math.max(0f, -throttle);
        if (control.brake()) {
            brakeStrength = 1f;
        }
        if (brakeStrength > 0f) {
            float keep = 1f + brakeStrength * (properties.get(VehicleStat.BRAKE_FACTOR) - 1f);
            velocityX *= keep;
            velocityY *= keep;
            velocityZ *= keep;
        }

        computeForwardDirection();
        float engineSpeed = properties.get(VehicleStat.ENGINE_SPEED) * speedMultiplier;
        float thrust = (float) (Math.pow(effectivePower, 2.0) * engineSpeed * ENGINE_THRUST_SCALE);
        float maxSpeed = (float) Math.min(engineSpeed * ENGINE_SPEED_TO_MAX_SPEED,
                MAX_AIR_SPEED_MPS);
        if (maxSpeed > 0f) {
            double forwardSpeedMps = Math.max(0.0, velocityX * forwardX + velocityY * forwardY
                    + velocityZ * forwardZ) * TICKS_PER_SECOND;
            thrust *= (float) clamp((1.0 - forwardSpeedMps / maxSpeed) / 0.25, 0.0, 1.0);
        }

        double windX = 0.0;
        double windZ = 0.0;
        float windStat = properties.get(VehicleStat.WIND);
        if (Float.isFinite(windStat) && windStat != 0f) {
            float mass = Math.max(0.1f, properties.get(VehicleStat.MASS));
            double windStrength = windStat * 0.015;
            windX = cosNoise(tickCount / 20.0 / mass) * windStrength;
            windZ = cosNoise(tickCount / 21.0 / mass) * windStrength;
        }

        // Native steering is left-positive; the aero model uses right-positive roll/yaw axes.
        float controlledPitch = hasControl ? clamp(pitchInput, -1f, 1f) : 0f;
        float rollInput = !hasControl ? 0f
                : advanced ? clamp(control.roll(), -1f, 1f) : clamp(-control.steer(), -1f, 1f);
        float yawInput = !hasControl ? 0f
                : advanced ? clamp(control.yaw(), -1f, 1f) : clamp(-control.steer(), -1f, 1f);
        double maxYawRate = rateStat(VehicleStat.YAW_SPEED, aeroConfig.yawResponse() * 2.5);
        double maxPitchRate = rateStat(VehicleStat.PITCH_SPEED,
                aeroConfig.pitchResponse() * 5.0);
        double maxRollRate = rollRateStat(aeroConfig);
        FixedWingAeroModel.step(aeroConfig, aeroState, velocityX, velocityY, velocityZ,
                yaw, pitch, roll, controlledPitch, yawInput, rollInput, thrust,
                assist, windX, 0.0, windZ, maxYawRate, maxPitchRate, maxRollRate);

        double yawStep = aeroState.omegaYawDegPerTick();
        double pitchStep = aeroState.omegaPitchDegPerTick();
        double rollStep = aeroState.omegaRollDegPerTick();
        if (bodyAttitude != null) {
            bodyAttitude = bodyAttitude.step(yawStep, pitchStep, rollStep);
            var attitude = bodyAttitude.angles(yaw, pitch, roll);
            yaw = attitude.yaw();
            // Body-axis mode deliberately allows pitch past vertical (Jagger / aerobatics).
            pitch = attitude.pitch();
            roll = attitude.roll();
        } else {
            yaw = wrapDegrees((float) (yaw + yawStep));
            pitch = clamp((float) (pitch + pitchStep), -MAX_PITCH_DEGREES, MAX_PITCH_DEGREES);
            roll = wrapDegrees((float) (roll + rollStep));
        }
        computeForwardDirection();
        velocityX += aeroState.accelX();
        velocityY += aeroState.accelY();
        velocityZ += aeroState.accelZ();
        lastY = y;
        lastYInitialized = true;
    }

    /**
     * Reads a pack-declared maximum angular rate, falling back to the aero template only when the
     * legacy stat is missing or unusable. The value mirrors the same pack field reported by
     * {@link AdvancedControls} to external flight-control providers.
     */
    private double rateStat(VehicleStat stat, double fallback) {
        float value = properties.get(stat);
        return Float.isFinite(value) && value > 0f ? value : fallback;
    }

    /** Pack {@code rollFactor} converted to degrees per tick, matching the Jagger capability. */
    private double rollRateStat(FixedWingAeroConfig config) {
        float rollFactor = properties.get(VehicleStat.ROLL_FACTOR);
        if (!Float.isFinite(rollFactor) || rollFactor <= 0f) {
            return config.rollResponse() * 8.0;
        }
        return AdvancedControls.rollRate(rollFactor);
    }

    private void updateVelocity(boolean inWater, boolean inLava, float effectivePower, boolean assist,
                                boolean lateralManeuver, boolean calibratedRoll) {
        computeForwardDirection();

        // Glide bonus from altitude loss (AircraftEntity + AirplaneEntity clamp).
        double difference = lastY - y;
        float glideFactor = properties.get(VehicleStat.GLIDE_FACTOR);
        if (!calibratedRoll && lastYInitialized && glideFactor > 0f && difference != 0.0) {
            double gravity = vehicleGravity(effectivePower, inWater);
            double limit = Math.max(0.0, -gravity) * Math.abs(forwardY);
            double rawGlide = difference * glideFactor * (1.0 - Math.abs(forwardY));
            double glide = isAirplane() ? clamp(rawGlide, -limit, limit) : rawGlide;
            velocityX += forwardX * glide;
            velocityY += forwardY * glide;
            velocityZ += forwardZ * glide;
        }
        lastY = y;
        lastYInitialized = true;

        // Convert power to the flight direction (profile-specific).
        // Assisted flight corrects each horizontal component in the helicopter's own frame.
        if (!calibratedRoll && !isQuadcopter() && !isSpaceship() && (!assist || onGround)) {
            convertPower(lateralManeuver);
        }

        // Friction, gravity and wind (InventoryVehicleEntity.applyFriction + AircraftEntity).
        applyFriction(inWater, inLava, effectivePower, assist, calibratedRoll);

        if (onGround) {
            if (isHelicopter()) {
                pitch *= HELICOPTER_GROUND_PITCH_RECOVERY;
            } else {
                float groundPitch = properties.get(VehicleStat.GROUND_PITCH);
                pitch = clamp((pitch + groundPitch) * 0.9f - groundPitch,
                        -MAX_PITCH_DEGREES, MAX_PITCH_DEGREES);
            }
        } else if (!inWater) {
            float wind = (float) ((WIND_CLEAR_WEATHER + speedBlocksPerTick())
                    * properties.get(VehicleStat.WIND));
            float mass = Math.max(0.1f, properties.get(VehicleStat.MASS));
            float windX = (float) (cosNoise(tickCount / 20.0 / mass) * wind);
            float windZ = (float) (cosNoise(tickCount / 21.0 / mass) * wind);
            if (bodyAttitude != null) {
                stepBodyAttitude(windZ, windX, 0);
            } else {
                pitch = clamp(pitch + windX, -MAX_PITCH_DEGREES, MAX_PITCH_DEGREES);
                yaw = wrapDegrees(yaw + windZ);
            }
            velocityX += windX * WIND_OFFSET_STRENGTH;
            velocityZ += windZ * WIND_OFFSET_STRENGTH;
        }
    }

    private void convertPower(boolean lateralManeuver) {
        double horizontalSpeed = isAirplane()
                ? speedBlocksPerTick() : Math.sqrt(velocityX * velocityX + velocityZ * velocityZ);
        if (horizontalSpeed <= 1.0E-7) {
            return;
        }
        if (isAirplane()) {
            double normalX = velocityX / horizontalSpeed;
            double normalY = velocityY / horizontalSpeed;
            double normalZ = velocityZ / horizontalSpeed;
            double dragAlign = Math.abs(forwardX * normalX + forwardY * normalY
                    + forwardZ * normalZ);
            float liftFactor = (float) (properties.get(VehicleStat.LIFT) * liftEfficiency(1.0));
            double liftedX = normalX + (forwardX - normalX) * liftFactor;
            double liftedY = normalY + (forwardY - normalY) * liftFactor;
            double liftedZ = normalZ + (forwardZ - normalZ) * liftFactor;
            float friction = properties.get(VehicleStat.FRICTION);
            double scale = horizontalSpeed * (dragAlign * friction + (1.0 - friction));
            velocityX = liftedX * scale;
            velocityY = liftedY * scale;
            velocityZ = liftedZ * scale;
        } else {
            double normalX = velocityX / horizontalSpeed;
            double normalZ = velocityZ / horizontalSpeed;
            double dragAlign = Math.abs(forwardX * normalX + forwardZ * normalZ);
            // The legacy flight model redirects drift toward the nose. Keep drag, but suspend
            // that redirection while a helicopter pilot deliberately translates across it.
            float liftFactor = lateralManeuver ? 0f : properties.get(VehicleStat.LIFT);
            double liftedX = normalX + (forwardX - normalX) * liftFactor;
            double liftedZ = normalZ + (forwardZ - normalZ) * liftFactor;
            float friction = properties.get(VehicleStat.FRICTION);
            double scale = horizontalSpeed * (dragAlign * friction + (1.0 - friction));
            velocityX = liftedX * scale;
            velocityZ = liftedZ * scale;
        }
    }

    private void applyFriction(boolean inWater, boolean inLava, float effectivePower, boolean assist,
                               boolean calibratedRoll) {
        float decay = 1.0f - properties.get(VehicleStat.FRICTION);
        float gravity = vehicleGravity(effectivePower, inWater);
        if (inLava) {
            gravity *= LAVA_GRAVITY_SCALE;
            decay = properties.get(VehicleStat.LAVA_FRICTION);
        } else if (inWater) {
            gravity *= WATER_GRAVITY_SCALE;
            decay = properties.get(VehicleStat.WATER_FRICTION);
        } else if (onGround) {
            decay = computeGroundDecay(gravity);
        }

        float horizontalDecay = properties.get(VehicleStat.HORIZONTAL_DECAY);
        float verticalDecay = properties.get(VehicleStat.VERTICAL_DECAY);
        float effectiveHorizontalRetention = calibratedRoll ? 1f : decay * horizontalDecay;
        if (isHelicopter() && !onGround && !inWater && !inLava && (assist || lastRawPitch == 0f)) {
            // Preserve inertia during the transition from drive to braking. The assisted
            // controller uses pack drag to set its commanded speed and corrects each axis.
            effectiveHorizontalRetention = Math.max(effectiveHorizontalRetention,
                    HELICOPTER_AIR_RETENTION);
        }
        velocityX = velocityX * effectiveHorizontalRetention;
        // The assisted vertical controller supplies damping while keeping the shared gravity.
        velocityY = velocityY * (assist ? decay : decay * verticalDecay) + gravity;
        velocityZ = velocityZ * effectiveHorizontalRetention;

        float rotationFactor = decay * properties.get(VehicleStat.ROTATION_DECAY);
        pressingX.decay(0f, 1f - rotationFactor);
        pressingZ.decay(0f, 1f - rotationFactor);
    }

    private void updateController(VehicleInput control, float throttleInput, float pitchInput,
                                  boolean powered, float effectivePower, float speedMultiplier,
                                  float pilotHeadYaw, boolean calibratedRoll, boolean taxi) {
        if (isQuadcopter()) {
            updateQuadcopterController(powered, effectivePower, speedMultiplier, pilotHeadYaw);
            return;
        }

        if (bodyAttitude != null) {
            stepBodyAttitude(properties.get(VehicleStat.YAW_SPEED) * clamp(control.yaw(), -1f, 1f),
                    properties.get(VehicleStat.PITCH_SPEED) * pitchInput,
                    AdvancedControls.rollRate(properties.get(VehicleStat.ROLL_FACTOR))
                            * clamp(control.roll(), -1f, 1f));
        } else if (advanced) {
            if (!taxi) {
                yaw = wrapDegrees(yaw + properties.get(VehicleStat.YAW_SPEED)
                        * clamp(control.yaw(), -1f, 1f));
            }
            if (!onGround) {
                float limit = AdvancedControls.pitchLimit(flightProfile);
                pitch = clamp(pitch + properties.get(VehicleStat.PITCH_SPEED) * pitchInput,
                        -limit, limit);
            }
            if (!isAirplane()) {
                computeForwardDirection();
            }
        } else {
            updateSimpleAttitude(taxi);
        }

        if (isAirplane()) {
            if (!calibratedRoll) {
                updateAirplaneController(throttleInput, pitchInput, control.brake(), effectivePower, speedMultiplier);
            }
        } else if (isAirship()) {
            updateAirshipController(powered, effectivePower, speedMultiplier);
        } else if (isRotorcraft()) {
            updateRotorcraftController(throttleInput, pitchInput, powered, effectivePower, speedMultiplier);
        } else if (isHelicopter()) {
            updateHelicopterController(throttleInput, pitchInput, control.lateral(), powered,
                    effectivePower, speedMultiplier);
        }
    }

    private void stepBodyAttitude(float yawStep, float pitchStep, float rollStep) {
        if (yawStep == 0 && pitchStep == 0 && rollStep == 0) return;
        bodyAttitude = bodyAttitude.step(yawStep, pitchStep, rollStep);
        var attitude = bodyAttitude.angles(yaw, pitch, roll);
        yaw = attitude.yaw();
        pitch = attitude.pitch();
        roll = attitude.roll();
    }

    private record SpaceshipLimits(float forward, float reverse, float strafe, float vertical, float acceleration,
                                   float braking) {}

    private float spaceshipStat(VehicleStat stat, float min, float max) {
        float value = properties.get(stat);
        return Float.isFinite(value) ? clamp(value, min, max) : stat.defaultValue();
    }

    private void updateSpaceship(VehicleInput control, float vertical, float power, float boost) {
        float yawRate = properties.get(VehicleStat.YAW_SPEED);
        if (bodyAttitude != null) {
            stepBodyAttitude(yawRate * control.yaw(), properties.get(VehicleStat.PITCH_SPEED) * control.pitch(),
                    AdvancedControls.rollRate(properties.get(VehicleStat.ROLL_FACTOR)) * control.roll());
        } else {
            float turn = advanced ? control.yaw() : -control.steer();
            yaw = wrapDegrees(yaw + yawRate * turn);
            // Attitude cues are independent of the horizontal travel basis below.
            float nose = onGround ? 0 : -6 * vertical;
            float bankTarget = onGround ? 0 : clamp(12 * turn + 6 * control.lateral(), -12f, 12f);
            pitch += (nose - pitch) * .28f;
            roll += (bankTarget - roll) * .28f;
            if (Math.abs(pitch) < .005f) pitch = 0;
            if (Math.abs(roll) < .005f) roll = 0;
        }

        float drive = onGround || blockedDrive != 0 ? 0f : control.spaceshipAxes() ? control.longitudinal() : control.pitch();
        shipDrive = drive;
        // updateSpaceship runs only on powered flight. Leave world velocity untouched;
        // the outer tick still integrates movement and enforces altitude and collisions.
        if (control.shipCoast() && bodyAttitude != null && !onGround && control.spaceshipAxes()
                && control.longitudinal() == 0 && control.throttle() == 0 && control.lateral() == 0) return;
        double forwardLimit = Math.min(MAX_AIR_SPEED_MPS, spaceshipLimits.forward() * boost);
        double longitudinal = drive * (drive >= 0f ? forwardLimit : spaceshipLimits.reverse()) / TICKS_PER_SECOND;
        double bearing = Math.toRadians(yaw);
        double elevation = bodyAttitude == null ? 0.0 : Math.toRadians(pitch);
        double bank = bodyAttitude == null ? 0.0 : Math.toRadians(roll);
        double lateral = onGround ? 0.0 : control.lateral() * spaceshipLimits.strafe() / TICKS_PER_SECOND;
        double sinHeading = Math.sin(bearing), cosHeading = Math.cos(bearing);
        double sinPitch = Math.sin(elevation), cosPitch = Math.cos(elevation);
        double sinRoll = Math.sin(bank), cosRoll = Math.cos(bank);
        // Rotate local (-right, up, forward) by RY(-yaw) RX(pitch) RZ(roll).
        // Ordinary flight and grounded launch use zero bank and elevation above.
        double lift = vertical * spaceshipLimits.vertical() / TICKS_PER_SECOND;
        double localX = -lateral * cosRoll - lift * sinRoll;
        double localY = lift * cosRoll - lateral * sinRoll;
        double horizontal = longitudinal * cosPitch + localY * sinPitch;
        double targetX = cosHeading * localX - sinHeading * horizontal;
        double targetZ = sinHeading * localX + cosHeading * horizontal;
        double targetY = localY * cosPitch - longitudinal * sinPitch;
        double requestedSpeed = Math.sqrt(targetX * targetX + targetY * targetY + targetZ * targetZ);
        double cap = MAX_AIR_SPEED_BLOCKS_PER_TICK;
        double authority = (requestedSpeed > cap ? cap / requestedSpeed : 1.0) * power;
        double dx = targetX * authority - velocityX;
        double dy = targetY * authority - velocityY;
        double dz = targetZ * authority - velocityZ;
        boolean braking = velocityX * dx + velocityY * dy + velocityZ * dz < 0;
        double change = (braking ? spaceshipLimits.braking() : spaceshipLimits.acceleration()) * power
                / (TICKS_PER_SECOND * TICKS_PER_SECOND);
        if (bodyAttitude != null && drive > .1f && !onGround) {
            double speed = Math.hypot(velocityX, velocityZ) * TICKS_PER_SECOND;
            double turn = Math.min(1, Math.hypot(control.yaw(), control.pitch()));
            change *= 1 - .18 * turn * Math.min(1, speed / forwardLimit);
        }
        double difference = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double scale = difference > change ? change / difference : 1.0;
        velocityX += dx * scale;
        velocityY += dy * scale;
        velocityZ += dz * scale;
    }

    private void updateSimpleAttitude(boolean taxi) {
        if (!taxi) {
            yaw = wrapDegrees(yaw - properties.get(VehicleStat.YAW_SPEED) * pressingX.getSmooth());
        }
        if (isHelicopter()) {
            // Helicopters own their pitch response: the stabilizer must not pin the nose at the
            // old ~10 degree plateau, and the target itself grows with horizontal speed.
            if (!onGround) {
                updateHelicopterAttitude();
            }
        } else {
            if (!onGround) {
                pitch = clamp(pitch + properties.get(VehicleStat.PITCH_SPEED)
                                * pressingZ.getSmooth(),
                        -MAX_PITCH_DEGREES, MAX_PITCH_DEGREES);
            }
            pitch *= 1.0f - properties.getAdditive(VehicleStat.STABILIZER);
        }
    }

    private void updateAirplaneController(float throttleInput, float pitchInput, boolean brake,
                                          float effectivePower, float speedMultiplier) {
        float brakeStrength = Math.max(0f, -throttleInput);
        if (brake) {
            brakeStrength = 1f;
        }
        if (brakeStrength > 0f) {
            float keep = 1f + brakeStrength * (properties.get(VehicleStat.BRAKE_FACTOR) - 1f);
            velocityX *= keep;
            velocityY *= keep;
            velocityZ *= keep;
        }

        computeForwardDirection();
        float engineSpeed = properties.get(VehicleStat.ENGINE_SPEED) * speedMultiplier;
        float thrust = (float) (Math.pow(effectivePower, 2.0) * engineSpeed * ENGINE_THRUST_SCALE);
        // Taper thrust against the platform ceiling instead of hitting a hard wall at 55 m/s.
        float maxSpeed = Math.min(engineSpeed * ENGINE_SPEED_TO_MAX_SPEED,
                (float) MAX_AIR_SPEED_MPS);
        if (maxSpeed > 0f) {
            double forwardSpeed = Math.max(0.0, velocityX * forwardX + velocityY * forwardY
                    + velocityZ * forwardZ) * TICKS_PER_SECOND;
            thrust *= (float) clamp((1.0 - forwardSpeed / maxSpeed) / 0.25, 0.0, 1.0);
        }
        if (onGround) {
            thrust *= GROUND_THRUST_SCALE;
        }
        if (onGround && engineTarget < 1f) {
            if (groundTaxiSpeedMps >= 0f) {
                // Pack-driven ground taxi: converge exactly to ground_taxi_speed (m/s), so
                // groundFriction no longer shifts the steady state. The raw pitch axis is used
                // (not the smoothed pressingZ) to remove any controller-rate dependent falloff.
                applyGroundTaxi(pitchInput);
                thrust = 0f;
            } else {
                thrust = properties.get(VehicleStat.PUSH_SPEED)
                        / (1f + (float) speedBlocksPerTick() * 5f)
                        * pressingZ.getSmooth() * (1f - effectivePower);
            }
        }
        velocityX += forwardX * thrust;
        velocityY += forwardY * thrust;
        velocityZ += forwardZ * thrust;
    }

    private double runwayAcceleration(VehicleStat stat) {
        float distance = properties.get(stat);
        return isAirplane() && distance >= 1f && distance <= 1024f
                ? rotationSpeed * rotationSpeed / (2.0 * distance) : 0.0;
    }

    private void applyTakeoffRoll(float effectivePower, float pitchInput) {
        double heading = yaw * DEGREES_TO_RADIANS;
        double headingX = -Math.sin(heading);
        double headingZ = Math.cos(heading);
        double forwardSpeed = velocityX * headingX + velocityZ * headingZ;
        if (forwardSpeed < rotationSpeed) {
            double thrust = effectivePower * effectivePower * properties.get(VehicleStat.ENGINE_SPEED)
                    * ENGINE_THRUST_SCALE * GROUND_THRUST_SCALE;
            double acceleration = Math.min(takeoffAcceleration, Math.max(0.0, thrust));
            forwardSpeed = Math.min(rotationSpeed, forwardSpeed + acceleration);
        }
        velocityX = headingX * forwardSpeed;
        velocityZ = headingZ * forwardSpeed;
        velocityY = Math.min(0.0, velocityY);
        if (forwardSpeed >= rotationSpeed && pitchInput <= 0f && y < maxAltitudeY) {
            pitch = ROTATION_PITCH;
            velocityY = forwardSpeed * Math.tan(-pitch * DEGREES_TO_RADIANS);
        }
    }

    private void updateAirshipController(boolean powered, float effectivePower, float speedMultiplier) {
        if (powered) {
            engineTarget = 1f;
        }
        velocityY += effectivePower * properties.get(VehicleStat.VERTICAL_SPEED)
                * pressingY.getSmooth() * speedMultiplier;

        float thrust = (float) (Math.pow(effectivePower, 5.0)
                * properties.get(VehicleStat.ENGINE_SPEED)) * pressingZ.getSmooth() * speedMultiplier;
        velocityX += forwardX * thrust;
        velocityZ += forwardZ * thrust;
    }

    /** Use the raw collective in advanced mode so releasing it immediately removes the input. */
    private void updateGovernedRotor(VehicleInput input) {
        RotorDrive r = rotorDrive;
        float authority = Math.min(1f,r.rpm()*r.rpm()*1.15f);
        if (bodyAttitude != null) {
            stepBodyAttitude(properties.get(VehicleStat.YAW_SPEED)*authority*clamp(input.yaw()+r.reaction(),-1f,1f),
                    properties.get(VehicleStat.PITCH_SPEED)*authority*input.pitch(),
                    AdvancedControls.rollRate(properties.get(VehicleStat.ROLL_FACTOR))*authority*input.roll());
        } else {
            // Ground absolute-collective frames still own heading: apply the same governed
            // authority as the airborne path instead of silently dropping the yaw axis.
            yaw = wrapDegrees(yaw + properties.get(VehicleStat.YAW_SPEED)*authority
                    *clamp(input.yaw()+r.reaction(),-1f,1f));
            pitch *= HELICOPTER_GROUND_PITCH_RECOVERY;
        }
        computeTopDirection();
        double thrust = -BASE_GRAVITY * r.liftRatio();
        double retention = onGround ? .65 : Math.clamp(1-properties.get(VehicleStat.FRICTION),.94,.99);
        velocityX = velocityX*retention + (onGround ? 0 : topX*thrust);
        velocityZ = velocityZ*retention + (onGround ? 0 : topZ*thrust);
        double climb = clamp(properties.get(VehicleStat.HELICOPTER_CLIMB_SPEED),.5,16)/20;
        double descent = clamp(properties.get(VehicleStat.HELICOPTER_DESCENT_SPEED),.5,16)/20;
        double drag = velocityY > 0 ? .008/climb : .04/descent;
        boolean normalFlow = topY > 0 && r.governor() && r.vortex() < .001;
        if (!normalFlow) drag = .06;
        // Scale net acceleration and damping together, preserving hover and terminal speeds.
        double response = normalFlow ? 1 + .2 * topY * r.rpm() * r.rpm() : 1;
        velocityY = Math.min(climb,velocityY+response*(BASE_GRAVITY+topY*thrust-drag*velocityY));
        lastY = y;
        lastYInitialized = true;
    }

    private void applyRotorLift(float throttleInput, float effectivePower, float speedMultiplier) {
        float collective = advanced ? throttleInput : pressingY.getSmooth();
        float liftPower = effectivePower * properties.get(VehicleStat.VERTICAL_SPEED)
                * collective * speedMultiplier;
        if (liftPower != 0f) {
            computeTopDirection();
            velocityX += topX * liftPower;
            velocityY += topY * liftPower;
            velocityZ += topZ * liftPower;
        }
    }

    private void updateRotorcraftController(float throttleInput, float pitchInput, boolean powered,
                                            float effectivePower, float speedMultiplier) {
        if (powered && engineTarget < 1f) {
            // Preserve IA spin-up and launch without demanding a nose-down rotation to start.
            float spoolInput = advanced ? throttleInput : lastRawPitch;
            engineTarget = clamp(engineTarget + spoolInput * GYRODYNE_ENGINE_SPOOL_STEP
                    - GYRODYNE_ENGINE_DECAY, 0f, 1f);
            if (engineTarget == 1f && onGround) {
                velocityY += GYRODYNE_LAUNCH_IMPULSE;
            }
        }

        applyRotorLift(throttleInput, effectivePower, speedMultiplier);

        float thrust = (float) (Math.pow(effectivePower, 2.0)
                * properties.get(VehicleStat.ENGINE_SPEED)
                * Math.sin(pitch * DEGREES_TO_RADIANS)) * speedMultiplier;
        if (advanced && !onGround && roll != 0f) {
            // Apply the gyrodyne's existing tilt response along the lateral axis as well.
            computeRightDirection();
            float lateral = (float) (Math.pow(effectivePower, 2.0)
                    * properties.get(VehicleStat.ENGINE_SPEED)
                    * -Math.sin(roll * DEGREES_TO_RADIANS)) * speedMultiplier;
            velocityX += rightX * lateral;
            velocityZ += rightZ * lateral;
        }
        if (onGround && engineTarget < 1f) {
            if (groundTaxiSpeedMps >= 0f) {
                applyGroundTaxi(pitchInput);
                thrust = 0f;
            } else {
                float pushZ = pressingZ.getSmooth();
                thrust = properties.get(VehicleStat.PUSH_SPEED)
                        / (1f + (float) speedBlocksPerTick() * 5f)
                        * pushZ * (pushZ > 0f ? 1f : 0.5f) * effectivePower;
            }
        }
        velocityX += forwardX * thrust;
        velocityZ += forwardZ * thrust;
    }

    /**
     * Helicopter attitude: the nose follows the pilot's longitudinal input, but the maximum
     * deflection opens up with horizontal speed (restrained hover, aggressive high-speed run).
     * A first-order follow keeps the hull heavy instead of snapping between extremes.
     */
    private void updateHelicopterAttitude() {
        float maxHeliPitch = helicopterPitchLimit(helicopterTiltResponse, speedRatio());
        float targetPitch = pressingZ.getSmooth() * maxHeliPitch;
        float follow = pressingZ.getSmooth() == 0f
                ? HELICOPTER_PITCH_RETURN : HELICOPTER_PITCH_FOLLOW;
        pitch = clamp(pitch + (targetPitch - pitch) * follow,
                -MAX_PITCH_DEGREES, MAX_PITCH_DEGREES);
    }

    /**
     * Helicopter profile: the rotor maintains working RPM whenever a pilot is in control, vertical
     * thrust follows the collective along the body top axis, and horizontal translation unlocks
     * only at high power so the hover remains stable and controllable.
     */
    private void updateHelicopterController(float throttleInput, float pitchInput, float lateralInput, boolean powered,
                                            float effectivePower, float speedMultiplier) {
        if (powered) {
            updateHelicopterPower();
        }
        applyRotorLift(throttleInput, effectivePower, speedMultiplier);
        if (effectivePower >= HELICOPTER_HORIZONTAL_POWER_THRESHOLD) {
            if (onGround && groundTaxiSpeedMps >= 0f) {
                // A configured taxi speed owns ground translation. With 0.0 m/s the rotor must
                // not creep forward on the ground even at working RPM.
                applyGroundTaxi(pitchInput);
            } else if (bodyAttitude != null) {
                applyHelicopterBodyTranslation(lateralInput, effectivePower, speedMultiplier);
            } else {
                applyHelicopterTranslation(effectivePower, speedMultiplier);
            }
        } else {
            lateralBrakeTicks = 0;
        }
    }

    private void applyHelicopterBodyTranslation(float lateralInput, float power, float speedMultiplier) {
        computeForwardDirection();
        computeRightDirection();
        computeTopDirection();
        // Project the rotor disc normal. Its components stay continuous through inverted pitch/roll.
        double forwardTilt = topX * forwardX + topZ * forwardZ;
        double rightTilt = -topX * rightX - topZ * rightZ;
        double forward = power * power * properties.get(VehicleStat.ENGINE_SPEED)
                * forwardTilt * speedMultiplier * helicopterForwardBoost * (0.7 + 0.3 * Math.abs(forwardTilt));
        double right = helicopterStrafeSpeed * rightTilt * power * speedMultiplier
                * (0.75 + 0.25 * Math.abs(rightTilt));
        velocityX += forwardX * forward - rightX * right;
        velocityZ += forwardZ * forward - rightZ * right;
        if (lateralInput != 0) {
            lateralBrakeTicks = HELICOPTER_LATERAL_BRAKE_TICKS;
        } else if (Math.abs(rightTilt) > 0.15) {
            // Significant bank owns lateral motion again once the translation key is released.
            lateralBrakeTicks = 0;
        } else if (lateralBrakeTicks > 0) {
            lateralBrakeTicks--;
        }
        if (lateralInput != 0 || lateralBrakeTicks > 0) {
            double speed = -(rightX * velocityX + rightZ * velocityZ);
            double target = lateralInput * HELICOPTER_LATERAL_SPEED_MPS / TICKS_PER_SECOND;
            double step = clamp(target - speed, -HELICOPTER_LATERAL_ACCEL, HELICOPTER_LATERAL_ACCEL);
            velocityX -= rightX * step;
            velocityZ -= rightZ * step;
        }
    }

    private void applyHelicopterTranslation(float effectivePower, float speedMultiplier) {
        // Advanced flight uses the actual disc tilt, keeping yaw independent of strafe.
        float sinPitch = (float) Math.sin(pitch * DEGREES_TO_RADIANS);
        float longitudinal = advanced && !onGround ? sinPitch : pressingZ.getSmooth();
        float lateral = advanced ? (float) -Math.sin(roll * DEGREES_TO_RADIANS)
                : pressingX.getSmooth();
        float pitchCooperation = 0.7f + 0.3f * Math.abs(sinPitch);
        float forwardThrust = (float) (Math.pow(effectivePower, 2.0)
                * properties.get(VehicleStat.ENGINE_SPEED))
                * longitudinal * speedMultiplier * helicopterForwardBoost
                * pitchCooperation;
        velocityX += forwardX * forwardThrust;
        velocityZ += forwardZ * forwardThrust;
        if (helicopterStrafeSpeed > 0f && lateral != 0f) {
            computeRightDirection();
            // Banking into the turn loads the rotor disc, so strafe authority grows with
            // the current roll instead of feeling like a flat lateral slide.
            float bankAuthority = 0.75f + 0.25f
                    * Math.min(1f, Math.abs(roll) / HELICOPTER_MAX_ATTITUDE_DEGREES);
            float strafeThrust = helicopterStrafeSpeed * lateral
                    * effectivePower * speedMultiplier * bankAuthority;
            velocityX += rightX * strafeThrust;
            velocityZ += rightZ * strafeThrust;
        }
    }

    private void updateHelicopterPower() {
        // Governed rotor RPM builds independently of the pilot's collective.
        engineTarget = helicopterAutoThrottle
                ? clamp(engineTarget + 1f / helicopterSpinUpTicks, 0f, 1f) : 1f;
    }

    private void updateAssistedHelicopter(VehicleInput control, float throttle, float pitchInput,
                                          float effectivePower, float speedMultiplier) {
        updateHelicopterPower();
        if (onGround) {
            updateSimpleAttitude(false);
            if (groundTaxiSpeedMps >= 0f) {
                applyGroundTaxi(pitchInput);
            } else {
                applyHelicopterTranslation(effectivePower, speedMultiplier);
            }
        } else {
            updateAssistedHorizontal(control.steer(), pitchInput, effectivePower, speedMultiplier);
        }
        computeTopDirection();
        velocityY += helicopterAssist.verticalStep(velocityY, throttle,
                Math.max(0.0, topY) * effectivePower, TICKS_PER_SECOND);
    }

    private void updateAssistedHorizontal(float steer, float pitchInput, float effectivePower,
                                          float speedMultiplier) {
        steer = clamp(steer, -1f, 1f);
        double forwardSpeed = velocityX * forwardX + velocityZ * forwardZ;
        double forwardMps = Math.abs(forwardSpeed) * TICKS_PER_SECOND;
        float blend = (float) clamp((forwardMps - HELICOPTER_TURN_BLEND_START_MPS)
                / (HELICOPTER_TURN_BLEND_END_MPS - HELICOPTER_TURN_BLEND_START_MPS), 0.0, 1.0);
        blend *= blend * (3f - 2f * blend); // zero slope at the two transition speeds
        float yawShare = helicopterStrafeSpeed > 0f
                ? HELICOPTER_HOVER_YAW_SHARE + (1f - HELICOPTER_HOVER_YAW_SHARE) * blend : 1f;
        yaw = wrapDegrees(yaw + helicopterAssist.updateYawRate(
                -steer * properties.get(VehicleStat.YAW_SPEED) * yawShare));
        computeForwardDirection();
        computeRightDirection();
        forwardSpeed = velocityX * forwardX + velocityZ * forwardZ;
        double lateralSpeed = velocityX * rightX + velocityZ * rightZ;

        float maxPitch = helicopterPitchLimit(helicopterTiltResponse, speedRatio());
        float maxRoll = helicopterRollLimit(properties, helicopterTiltResponse, speedRatio());
        if (helicopterStrafeSpeed > 0f) {
            float hoverBank = Math.min(maxRoll, HELICOPTER_HOVER_BANK);
            maxRoll = hoverBank + (maxRoll - hoverBank) * blend;
        }
        double drive = effectivePower * effectivePower * Math.max(0f, properties.get(VehicleStat.ENGINE_SPEED))
                * speedMultiplier * helicopterForwardBoost;
        // Preserve the former full-input cruise equilibrium as a reference for the speed loop.
        // The legacy stick was filtered once by air drag and again by the input smoother.
        double airRetention = clamp(1.0 - properties.get(VehicleStat.FRICTION), 0.0, 1.0);
        double drag = Math.max(0.025, 1.0 - airRetention * properties.get(VehicleStat.HORIZONTAL_DECAY));
        double rotationRetention = Math.clamp(airRetention * properties.get(VehicleStat.ROTATION_DECAY), 0.0, 1.0);
        double cruiseInput = rotationRetention / (DEFAULT_INPUT_STEPS
                - (DEFAULT_INPUT_STEPS - 1.0) * rotationRetention);
        float pitchTarget = pitchInput != 0f ? (float) (pitchInput * maxPitch * cruiseInput)
                : drive > 0.0 ? -brakeTilt(forwardSpeed) : 0f;
        float rollTarget = steer != 0f ? -steer * maxRoll
                : helicopterStrafeSpeed > 0f ? brakeTilt(lateralSpeed) : 0f;
        pitch = helicopterAssist.updatePitch(pitch, pitchTarget, pitchInput != 0f);
        roll = helicopterAssist.updateRoll(roll, rollTarget, steer != 0f);

        double cruiseAuthority = 0.7 + 0.3 * Math.sin(maxPitch * cruiseInput * DEGREES_TO_RADIANS);
        double forwardTarget = pitchInput * Math.min(MAX_AIR_SPEED_BLOCKS_PER_TICK,
                drive * cruiseInput * cruiseAuthority / drag);
        double strafe = helicopterStrafeSpeed * effectivePower * speedMultiplier * (1.0 - 0.7 * blend);
        double lateralTarget = steer * Math.min(MAX_AIR_SPEED_BLOCKS_PER_TICK, strafe * 0.9 / drag);
        double forwardStep = assistedAxisStep(forwardSpeed, forwardTarget, drive, pitch,
                helicopterAssist.pitchReference(), HELICOPTER_LONGITUDINAL_BRAKE_SCALE);
        double lateralStep = assistedAxisStep(lateralSpeed, lateralTarget, strafe, -roll,
                -helicopterAssist.rollReference(), 1.0);
        velocityX += forwardX * forwardStep + rightX * lateralStep;
        velocityZ += forwardZ * forwardStep + rightZ * lateralStep;
    }

    private double assistedAxisStep(double speed, double target, double thrust, float tilt,
                                    float brakeTilt, double brakeScale) {
        if (thrust <= 0.0) {
            return 0.0;
        }
        if (target == 0.0) {
            // Apply braking as the shaped release command tilts against the motion. The actual
            // attitude follows this reference, so the brake builds and washes out continuously
            // instead of stepping to the configured limit on the first released tick.
            double tiltAuthority = clamp(-Math.signum(speed) * brakeTilt / HELICOPTER_BRAKE_TILT,
                    0.0, 1.0);
            // Wash the braking tilt out near hover while damping the last of the drift.
            double hoverDamping = 1.0 - Math.min(1.0, Math.abs(speed) * TICKS_PER_SECOND
                    / HELICOPTER_SETTLE_SPEED_MPS);
            return helicopterAssist.brakeStep(speed,
                    Math.max(tiltAuthority, hoverDamping) * brakeScale, TICKS_PER_SECOND);
        }
        double authority = 0.7 + 0.3 * Math.abs(Math.sin(tilt * DEGREES_TO_RADIANS));
        return HelicopterAssist.velocityStep(speed, target, thrust * authority);
    }

    private static float brakeTilt(double speed) {
        double mps = speed * TICKS_PER_SECOND;
        double washout = clamp(Math.abs(mps) - HELICOPTER_SETTLE_SPEED_MPS, 0.0, 1.0);
        return (float) (clamp(mps / HELICOPTER_BRAKE_TILT_SPEED_MPS, -1.0, 1.0)
                * HELICOPTER_BRAKE_TILT * washout);
    }

    /**
     * Converges the horizontal forward speed onto {@code ground_taxi_speed} (blocks/second)
     * without overshoot. Unlike IA's legacy {@code pushSpeed / (1 + speed * 5)} formula, the
     * steady state is independent of {@code groundFriction}, {@code horizontalDecay} and the
     * input smoothing constant, so a pack can request an exact m/s value.
     */
    private void applyGroundTaxi(float pitchInput) {
        computeForwardDirection();
        double targetTick = (groundTaxiSpeedMps / TICKS_PER_SECOND)
                * clamp(pitchInput, -1f, 1f);
        double forwardSpeed = velocityX * forwardX + velocityZ * forwardZ;
        double correction = targetTick - forwardSpeed;
        if (Math.abs(correction) > 1.0E-7) {
            double step = clamp(correction, -GROUND_TAXI_ACCEL, GROUND_TAXI_ACCEL);
            velocityX += forwardX * step;
            velocityZ += forwardZ * step;
        }
    }

    private void updateQuadcopterController(boolean powered, float effectivePower,
                                            float speedMultiplier, float pilotHeadYaw) {
        if (powered) {
            engineTarget = 1f;
        }
        if (!onGround) {
            pitch = clamp(pitch + properties.get(VehicleStat.PITCH_SPEED) * pressingZ.getSmooth(),
                    -MAX_PITCH_DEGREES, MAX_PITCH_DEGREES);
        }
        pitch *= 1.0f - properties.getAdditive(VehicleStat.STABILIZER);

        float headYawDifference = wrapDegrees(pilotHeadYaw - yaw)
                * properties.get(VehicleStat.YAW_SPEED);
        if (Math.abs(headYawDifference) < QUADCOPTER_MAX_HEAD_YAW_ERROR) {
            yaw = wrapDegrees(yaw + headYawDifference);
        }

        velocityY += effectivePower * properties.get(VehicleStat.VERTICAL_SPEED)
                * pressingY.getSmooth() * speedMultiplier;

        float thrust = (float) (Math.pow(effectivePower, 5.0)
                * properties.get(VehicleStat.ENGINE_SPEED)) * speedMultiplier;
        computeRightDirection();
        computeForwardDirection();
        float lateral = thrust * pressingX.getSmooth();
        velocityX += rightX * lateral;
        velocityZ += rightZ * lateral;
        float forward = thrust * pressingZ.getSmooth();
        velocityX += forwardX * forward;
        velocityY += forwardY * forward;
        velocityZ += forwardZ * forward;
    }

    private void computeForwardDirection() {
        if (isAirplane()) {
            float yawRadians = yaw * DEGREES_TO_RADIANS;
            float pitchRadians = pitch * DEGREES_TO_RADIANS;
            float cosPitch = (float) Math.cos(pitchRadians);
            forwardX = -Math.sin(yawRadians) * cosPitch;
            forwardY = -Math.sin(pitchRadians);
            forwardZ = Math.cos(yawRadians) * cosPitch;
        } else {
            // Rotorcraft.getForwardDirection(): yaw-only horizontal vector.
            float yawRadians = yaw * DEGREES_TO_RADIANS;
            forwardX = -Math.sin(yawRadians);
            forwardY = 0.0;
            forwardZ = Math.cos(yawRadians);
        }
    }

    private void computeRightDirection() {
        if (isAirplane()) {
            float yawRadians = yaw * DEGREES_TO_RADIANS;
            float rollRadians = roll * DEGREES_TO_RADIANS;
            float cosYaw = (float) Math.cos(yawRadians);
            rightX = Math.cos(rollRadians) * cosYaw;
            rightZ = Math.sin(yawRadians);
        } else {
            float yawRadians = yaw * DEGREES_TO_RADIANS;
            rightX = Math.cos(yawRadians);
            rightZ = Math.sin(yawRadians);
        }
    }

    private void computeTopDirection() {
        float yawRadians = yaw * DEGREES_TO_RADIANS;
        float pitchRadians = pitch * DEGREES_TO_RADIANS;
        float rollRadians = roll * DEGREES_TO_RADIANS;
        double sinYaw = Math.sin(yawRadians);
        double cosYaw = Math.cos(yawRadians);
        double sinPitch = Math.sin(pitchRadians);
        double cosPitch = Math.cos(pitchRadians);
        double sinRoll = Math.sin(rollRadians);
        double cosRoll = Math.cos(rollRadians);
        if (advanced || isHelicopter()) {
            // IA VehicleEntity.getVehicleNormalTransform applied to (0, 1, 0). Independent
            // bank must rotate with the heading, including at +/-90 degrees of yaw.
            topX = -cosYaw * sinRoll - sinYaw * sinPitch * cosRoll;
            topY = cosPitch * cosRoll;
            topZ = -sinYaw * sinRoll + cosYaw * sinPitch * cosRoll;
            return;
        }
        topX = -cosRoll * sinYaw * sinPitch - sinRoll * cosPitch;
        topY = -sinRoll * sinYaw * sinPitch + cosRoll * cosPitch;
        topZ = cosYaw * sinPitch;
    }

    private float vehicleGravity(float effectivePower, boolean inWater) {
        if (isAirplane()) {
            computeForwardDirection();
            double lift = liftEfficiency(1.0 - Math.abs(forwardY));
            return (float) ((1.0 - lift) * BASE_GRAVITY);
        }
        if (inWater && (isAirship() || isQuadcopter())) {
            // IA AirshipEntity/QuadrocopterEntity: positive buoyancy while touching water.
            return WATER_BUOYANCY_GRAVITY;
        }
        return (1f - effectivePower) * BASE_GRAVITY;
    }

    private double liftEfficiency(double speedFactor) {
        double speed = speedBlocksPerTick();
        if (speed <= 1.0E-7) {
            return 0.0;
        }
        double dot = forwardX * velocityX + forwardY * velocityY + forwardZ * velocityZ;
        double forwardSpeed = Math.max(0.0, dot);
        double alignment = clamp(dot / speed, 0.0, 1.0);
        return Math.min(1.0, forwardSpeed * properties.get(VehicleStat.LIFT) * 10.0 * speedFactor)
                * alignment;
    }

    private float computeGroundDecay(float gravity) {
        float normalizedGravity = Math.max(0f, Math.min(1f, gravity / BASE_GRAVITY));
        float upgrade = Math.min(1f, properties.get(VehicleStat.ACCELERATION) * 0.5f);
        return (properties.get(VehicleStat.GROUND_FRICTION) * normalizedGravity
                + (1f - normalizedGravity)) * (1f - upgrade) + upgrade;
    }

    private float engineReactionSpeed() {
        if (configuredEngineReactionSpeed > 0f) {
            return configuredEngineReactionSpeed;
        }
        return isAirship() ? AIRSHIP_ENGINE_REACTION_SPEED : DEFAULT_ENGINE_REACTION_SPEED;
    }

    private boolean isAirplane() {
        return VehicleDefinition.FLIGHT_PROFILE_AIRPLANE.equals(flightProfile);
    }

    private boolean isAirship() {
        return VehicleDefinition.FLIGHT_PROFILE_AIRSHIP.equals(flightProfile);
    }

    private boolean isRotorcraft() {
        return VehicleDefinition.FLIGHT_PROFILE_ROTORCRAFT.equals(flightProfile);
    }

    private boolean isQuadcopter() {
        return VehicleDefinition.FLIGHT_PROFILE_QUADCOPTER.equals(flightProfile);
    }

    private boolean isHelicopter() {
        return VehicleDefinition.FLIGHT_PROFILE_HELICOPTER.equals(flightProfile);
    }

    private boolean isSpaceship() {
        return VehicleDefinition.FLIGHT_PROFILE_SPACESHIP.equals(flightProfile);
    }

@Override
    public double speedBlocksPerTick() {
        return Math.sqrt(velocityX * velocityX + velocityY * velocityY + velocityZ * velocityZ);
    }

    private static float tiltResponse(VehicleProperties properties) {
        float tilt = properties.get(VehicleStat.HELICOPTER_TILT_RESPONSE);
        return Float.isFinite(tilt) ? clamp(tilt, 0.1f, 4f) : 1f;
    }

    private static float helicopterPitchLimit(float tilt, float speedRatio) {
        return clamp((HELICOPTER_HOVER_PITCH_DEGREES
                        + HELICOPTER_SPEED_PITCH_BONUS_DEGREES * speedRatio) * tilt,
                HELICOPTER_HOVER_PITCH_DEGREES, HELICOPTER_MAX_ATTITUDE_DEGREES);
    }

    private static float helicopterRollLimit(VehicleProperties properties, float tilt, float speedRatio) {
        return clamp(Math.max(properties.get(VehicleStat.ROLL_FACTOR) * tilt, HELICOPTER_MIN_ROLL_DEGREES)
                + HELICOPTER_SPEED_ROLL_BONUS_DEGREES * speedRatio, 0f, HELICOPTER_MAX_ATTITUDE_DEGREES);
    }

    /** Largest simple-mode pitch target over the full speed range. */
    public static float simplePitchLimit(String profile, VehicleProperties properties) {
        return VehicleDefinition.FLIGHT_PROFILE_HELICOPTER.equals(profile)
                ? helicopterPitchLimit(tiltResponse(properties), 1f) : MAX_PITCH_DEGREES;
    }

    /** Largest automatic banking target over the full speed range. */
    public static float simpleRollLimit(String profile, VehicleProperties properties) {
        return VehicleDefinition.FLIGHT_PROFILE_HELICOPTER.equals(profile)
                ? helicopterRollLimit(properties, tiltResponse(properties), 1f)
                : Math.abs(properties.get(VehicleStat.ROLL_FACTOR));
    }

    /** Normalised horizontal airspeed used by the helicopter's speed-linked attitude curve. */
    private float speedRatio() {
        double horizontalSpeedMps = Math.sqrt(velocityX * velocityX + velocityZ * velocityZ)
                * TICKS_PER_SECOND;
        return (float) clamp(horizontalSpeedMps / HELICOPTER_ATTITUDE_SPEED_MPS, 0.0, 1.0);
    }

    @Override
    public double speedMetersPerSecond() {
        return speedBlocksPerTick() * TICKS_PER_SECOND;
    }

    @Override
    public VehiclePhysicsState state() {
        return new VehiclePhysicsState(x, y, z, velocityX, velocityY, velocityZ, yaw, pitch, roll,
                enginePower.getSmooth(), engineTarget, engineRotation.getValue(), fuel, fuelCapacity,
                health, maxHealth, onGround, isPowered(), afterburnerActive,
                pressingX.getSmooth(), pressingY.getSmooth(), pressingZ.getSmooth());
    }

    @Override
    public void restore(VehiclePhysicsState saved) {
        if (saved == null) {
            return;
        }
        x = saved.x();
        y = saved.y();
        z = saved.z();
        velocityX = saved.velocityX();
        velocityY = saved.velocityY();
        velocityZ = saved.velocityZ();
        yaw = wrapDegrees(saved.yaw());
        pitch = clamp(saved.pitch(), -MAX_PITCH_DEGREES, MAX_PITCH_DEGREES);
        roll = saved.roll();
        advanced = false;
        bodyAttitude = null;
        lateralBrakeTicks = 0;
        lastRawPitch = 0f;
        if (helicopterAssist != null) {
            helicopterAssist.reset();
        }
        onGround = saved.onGround();
        retainShipFlight = false;
        blockedDrive = pendingCut = 0;
        shipDrive = 0f;
        fuel = clamp(saved.fuel(), 0f, fuelCapacity);
        health = clamp(saved.health(), 0f, maxHealth);
        engineTarget = clamp(saved.engineTarget(), 0f, 1f);
        enginePower.reset(saved.enginePower());
        rotorDrive = null;
        engineRotation.reset(saved.engineRotation());
        pressingX.reset(saved.pressingX());
        pressingY.reset(saved.pressingY());
        pressingZ.reset(saved.pressingZ());
        aeroState.reset();
        lastY = y;
        lastYInitialized = true;
    }

    @Override
    public void setMaxAltitudeY(double maxAltitudeY) {
        this.maxAltitudeY = maxAltitudeY;
    }

    @Override
    public void setFuel(float fuel) {
        this.fuel = clamp(fuel, 0f, fuelCapacity);
    }

    @Override
    public void setHealth(float health) {
        this.health = clamp(health, 0f, maxHealth);
    }

    @Override
    public void addFuel(float amount) {
        if (amount > 0f) {
            fuel = Math.min(fuelCapacity, fuel + amount);
        }
    }

    @Override
    public void resolveCollision(double resolvedX, double resolvedY, double resolvedZ,
                                 double dampVx, double dampVy, double dampVz, boolean grounded) {
        if (!Double.isFinite(resolvedX) || !Double.isFinite(resolvedY)
                || !Double.isFinite(resolvedZ)) {
            return;
        }
        x = resolvedX;
        y = Math.min(resolvedY, maxAltitudeY);
        z = resolvedZ;
        if (spaceshipLimits != null && shipDrive != 0 && (dampVx == 0 || dampVz == 0)) {
            blockedDrive = pendingCut = shipDrive > 0 ? 1 : -1;
            shipDrive = 0;
            afterburnerActive = false;
        }
        velocityX *= clamp(dampVx, 0.0, 1.0);
        velocityY *= clamp(dampVy, 0.0, 1.0);
        if (y >= maxAltitudeY) velocityY = Math.min(0, velocityY);
        velocityZ *= clamp(dampVz, 0.0, 1.0);
        if (grounded) contactGround();
        lastY = y;
        lastYInitialized = true;
    }

    /**
     * Applies a validated vehicle↔vehicle separation to the airborne pose. The full 3D velocity
     * is replaced so a parked or low-speed aircraft is actually pushed by the impact instead of
     * having the old internal power state overwrite the separation next tick.
     */
    @Override
    public void applyVehicleCollision(double newX, double newY, double newZ,
                                      double newVx, double newVy, double newVz) {
        if (!Double.isFinite(newX) || !Double.isFinite(newY) || !Double.isFinite(newZ)
                || !Double.isFinite(newVx) || !Double.isFinite(newVy) || !Double.isFinite(newVz)) {
            return;
        }
        x = newX;
        y = Math.min(newY, maxAltitudeY);
        z = newZ;
        velocityX = newVx;
        velocityY = y >= maxAltitudeY ? Math.min(0, newVy) : newVy;
        velocityZ = newVz;
        lastY = y;
        lastYInitialized = true;
    }

    private void contactGround() {
        onGround = !retainShipFlight;
        if (retainShipFlight) velocityY = Math.max(0, velocityY);
        else if (spaceshipLimits != null) velocityX = velocityZ = 0;
        if (isAirplane()) {
            // Fixed-wing rotational momentum never survives a touchdown.
            aeroState.reset();
        }
    }

    @Override
    public float applyDamage(float amount) {
        if (!Float.isFinite(amount) || amount <= 0f) {
            return 0f;
        }
        float before = health;
        health = Math.max(minDurability, health - amount);
        return before - health;
    }

    public void setPosition(double x, double y, double z) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.lastY = y;
        this.lastYInitialized = true;
    }

    public void stop() {
        rotorDrive = null;
        if (helicopterAssist != null) {
            helicopterAssist.reset();
        }
        aeroState.reset();
        velocityX = 0.0;
        velocityY = 0.0;
        velocityZ = 0.0;
        clearShipDriveCut();
    }

    @Override
    public boolean isPowered() {
        boolean healthOk = minDurability <= 0f ? health > 0f : health > minDurability;
        return healthOk && (!fuelEnabled || fuel > 0f);
    }

    @Override
    public boolean afterburnerActive() {
        return afterburnerActive;
    }

    @Override
    public float lastTickFuelConsumed() {
        return lastTickFuelConsumed;
    }

    @Override
    public double lastTickDistanceMoved() {
        return lastTickDistanceMoved;
    }

    @Override
    public double x() {
        return x;
    }

    @Override
    public double y() {
        return y;
    }

    @Override
    public double z() {
        return z;
    }

    @Override
    public double vx() {
        return velocityX;
    }

    @Override
    public double vy() {
        return velocityY;
    }

    @Override
    public double vz() {
        return velocityZ;
    }

    @Override
    public float yaw() {
        return yaw;
    }

    @Override
    public float pitch() {
        return pitch;
    }

    @Override
    public float roll() {
        return roll;
    }

    @Override
    public float enginePower() {
        return enginePower.getSmooth();
    }

    @Override
    public float engineTarget() {
        return engineTarget;
    }

    @Override
    public float engineRotation() {
        return engineRotation.getValue();
    }

    @Override
    public float pressingX() {
        return pressingX.getSmooth();
    }

    @Override
    public float pressingY() {
        return pressingY.getSmooth();
    }

    @Override
    public float pressingZ() {
        return spaceshipLimits != null ? (onGround ? 0f : shipDrive) : pressingZ.getSmooth();
    }

    @Override
    public boolean onGround() {
        return onGround;
    }

    @Override
    public float fuel() {
        return fuel;
    }

    @Override
    public float maxFuel() {
        return fuelCapacity;
    }

    @Override
    public float health() {
        return health;
    }

    @Override
    public float maxHealth() {
        return maxHealth;
    }

    @Override
    public double maxAltitudeY() {
        return maxAltitudeY;
    }

    @Override
    public VehicleState snapshot() {
        return new VehicleState(x, y, z, yaw, pitch, roll, speedMetersPerSecond(), fuel, health,
                fuelCapacity, maxHealth, isPowered());
    }

    public double[] forwardDirection() {
        computeForwardDirection();
        return new double[] {forwardX, forwardY, forwardZ};
    }

    private static double cosNoise(double time) {
        double value = 0.0;
        for (int layer = 0; layer < 5; layer++) {
            value += Math.cos(time);
            time *= 1.3;
        }
        return value;
    }

    private static float clamp(float value, float min, float max) {
        if (!Float.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }

    private static double clamp(double value, double min, double max) {
        if (!Double.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }

    private static float wrapDegrees(float value) {
        if (!Float.isFinite(value)) {
            return 0f;
        }
        float wrapped = value % 360.0f;
        if (wrapped >= 180.0f) {
            wrapped -= 360.0f;
        }
        if (wrapped < -180.0f) {
            wrapped += 360.0f;
        }
        return wrapped;
    }
}
