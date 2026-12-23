package dev.flymetothemcoo.core.physics;

import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleInput;
import dev.flymetothemcoo.core.VehicleInstance;
import dev.flymetothemcoo.core.VehicleState;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.ia.InterpolatedFloat;
import dev.flymetothemcoo.core.ia.VehicleProperties;
import dev.flymetothemcoo.core.ia.VehicleStat;
import java.util.Arrays;
import java.util.List;

/**
 * Server-authoritative ground vehicle solver ({@code VEHICLE_PACK_SPEC.md} §9.3).
 *
 * <p>All handling behaviour is configuration driven: the solver never branches on a vehicle id or
 * a profile name, only on the numeric {@link GroundPhysicsConfig}. It models longitudinal
 * throttle/brake/reverse, a handbrake with a purely dissipative drift (no boost, no release
 * acceleration), surface-friction grip, speed-sensitive smoothed steering, four-wheel terrain
 * attitude, dynamic body pitch/roll, suspension travel, wheel spin and real gravity when leaving
 * the support surface.</p>
 *
 * <p>Internal speed math is in metres per second and the authoritative position integrates
 * {@code m/s * 0.05} into blocks/tick, matching the server's 20 Hz tick.</p>
 */
public final class GroundPhysicsSolver implements VehiclePhysicsSolver {
    private static final float TICKS_PER_SECOND = 20.0f;
    private static final float SECONDS_PER_TICK = 0.05f;
    private static final float GRAVITY_PER_TICK = 0.08f;
    private static final float MAX_FALL_SPEED = 1.2f;
    private static final float GROUND_SNAP_MARGIN = 0.08f;
    /**
     * Strict vertical tolerance for snapping feet onto a sampled support surface. It must stay
     * below both a half slab (0.5) and a snow layer (0.125): with {@code stepHeight = 0} the most
     * the body may ever rise from a terrain sample is this margin (0.03), so a no-step vehicle
     * can never "climb" a 0.5 curb through the contact path.
     */
    private static final float CLIMB_MARGIN = 0.03f;
    private static final float MAX_BODY_PITCH_DEG = 6.0f;
    private static final float MAX_BODY_ROLL_DEG = 8.0f;
    private static final float MAX_WHEEL_STEER_DEG = 28.0f;
    private static final float STOP_EPSILON_MPS = 0.08f;
    private static final float REVERSE_STOP_EPSILON_MPS = 0.15f;
    private static final float HANDBRAKE_STOP_EPSILON_MPS = 0.8f;
    private static final float DRIFT_MIN_SPEED_MPS = 3.0f;
    /**
     * Released-handbrake carryover: once a real slide exists, releasing Shift keeps the dynamic
     * axle model alive until the sideways momentum has naturally settled. The forward speed floor
     * also bounds the low-speed cleanup so a parking handbrake can never enter the slide model.
     */
    private static final double DRIFT_CARRY_MIN_FORWARD_MPS = 1.5;
    private static final double DRIFT_CARRY_ENTRY_LATERAL_MPS = 0.45;
    private static final float WATER_SPEED_SCALE = 0.55f;
    private static final float LAUNCH_MAX_ENTRY_SPEED_MPS = 1.2f;
    private static final float LAUNCH_MIN_RELEASE_CHARGE = 0.20f;
    private static final float LAUNCH_CANCEL_SECONDS = 0.15f;
    private static final float LAUNCH_ENGINE_MIN = 0.55f;
    private static final float LAUNCH_ENGINE_BASE = 0.45f;
    private static final float LAUNCH_ENGINE_GAIN = 0.55f;
    private static final float LAUNCH_WHEEL_SPIN_DEG_PER_SECOND = 90.0f;
    /** A: positive steer is a left turn on this platform; D is negative. */
    private static final float TURN_SIGNAL_DEADZONE = 0.1f;
    /** Eight ticks (0.4 s) of extra lamp-on time after the steering input returns to zero. */
    private static final int TURN_SIGNAL_HOLD_TICKS = 8;
    /** Strictly below 20% durability the ground vehicle automatically blinks both hazards. */
    private static final float HAZARD_HEALTH_RATIO = 0.20f;
    /**
     * Opt-in drivetrain blend: only the extra delivered traction beyond the base longitudinal
     * model is stacked, so a declared drivetrain feels sharper without doubling acceleration.
     */
    private static final float DRIVETRAIN_ACCEL_GAIN = 0.50f;
    /**
     * Converts a differential yaw moment (m/s² × block) into a bounded yaw-rate contribution.
     * The result is also scaled by the current forward speed so a stationary vehicle can never
     * spin in place no matter how the LSD is tuned.
     */
    private static final float DRIVETRAIN_YAW_GAIN = 14.0f;
    private static final float DRIVETRAIN_MAX_YAW_RATE_DEG = 40.0f;
    /**
     * Turn-in bite: applying {@code 1-(1-x)^5} makes the first tick of a fresh steering input
     * reach roughly 81-93% of the requested lock instead of the old cubic 63-80%, so the nose
     * bites immediately at every profile and at any speed (including pulling away and braking
     * into a corner). The drift rack keeps the historical cubic curve.
     */
    private static final int TURN_IN_BITE_POWER = 5;
    private static final int SPORT_TURN_IN_POWER = 3;
    /**
     * Releasing the wheel keeps a single tick of rack inertia (50 ms of natural weight), then
     * recentres hard. The old permanent {@code *0.70} damping dragged the rack for 6-10 ticks
     * (300-500 ms) of mushy yaw after the key was already up.
     */
    private static final float RELEASE_INERTIA_RESPONSE = 0.10f;
    private static final float RELEASE_RESPONSE_GAIN = 1.45f;
    private static final float RELEASE_RESPONSE_MIN = 0.48f;
    private static final float RELEASE_RESPONSE_MAX = 0.80f;
    /**
     * Countersteer unwind: a bounded per-tick rack step that still eats the tuned response, so
     * "steering ratio" genuinely sharpens a left-to-right flick. The 0.62 cap keeps the second
     * tick below the historical no-snap ceiling ({@code GroundPhysicsSolverTest#normalReversal…}).
     */
    private static final float UNWIND_RESPONSE_GAIN = 1.45f;
    private static final float UNWIND_STEP_MIN = 0.50f;
    private static final float UNWIND_STEP_MAX = 0.62f;

    private GroundPhysicsConfig config;
    /** Pre-computed advanced coefficients; {@link GroundEffectiveTuning#STOCK} for old packs. */
    private GroundEffectiveTuning effective;
    private final WheelMotion wheels = new WheelMotion();
    private final DriftDynamics drift = new DriftDynamics();
    /** Reused every tick; no allocation on the opt-in drivetrain hot path. */
    private final DriveForces driveForces = new DriveForces();
    private final WheelFeedback feedback = new WheelFeedback();

    public WheelFeedback wheelFeedback() { return feedback; }
    private double drivetrainYawRateDeg;
    private final double frontX, frontZ, rearX, rearZ;
    private final VehicleProperties properties;
    private final GroundSuspensionDynamics suspension;
    private final float fuelCapacity;
    private final float fuelConsumptionPerSecond;
    private final boolean fuelEnabled;
    private final float maxHealth;
    private final float minDurability;
    private double maxAltitudeY;

    private double x;
    private double y;
    private double z;
    private double velocityX;
    private double velocityY;
    private double velocityZ;
    private float yaw;
    private float pitch;
    private float roll;

    private float fuel;
    private float health;
    private float engineTarget;
    private float engineRotation;
    private float lastTickFuelConsumed;
    private double lastTickDistanceMoved;

    private final InterpolatedFloat enginePower = new InterpolatedFloat(8.0f);
    private final InterpolatedFloat pressingX = new InterpolatedFloat(10.0f);
    private final InterpolatedFloat pressingY = new InterpolatedFloat(10.0f);
    private final InterpolatedFloat pressingZ = new InterpolatedFloat(10.0f);

    private float smoothedSteer;
    /** Consecutive released-wheel ticks; the first release tick keeps a natural rack inertia. */
    private int releaseTicks;
    /** Set when the runtime collision guard clipped this tick's rotation (P6-13). */
    private boolean steeringClipped;
    private double lastForwardSpeedMps;
    private float wheelSpinDeg;
    private float wheelSteerDeg;
    private float terrainPitchDeg;
    private float terrainRollDeg;
    private float bodyPitchDynDeg;
    private float bodyRollDynDeg;
    private float suspensionFl;
    private float suspensionFr;
    private float suspensionRl;
    private float suspensionRr;
    private boolean braking;
    private boolean reversing;
    private boolean handbraking;
    private boolean drifting;
    /** Server-side memory that a released handbrake still has real slide momentum to unwind. */
    private boolean driftCarryover;
    private boolean driftSpinEnabled;
    private boolean onGround = true;
    private boolean launching;
    private float launchCharge;
    /** Positive = left indicator, negative = right indicator, zero = off after the hold expires. */
    private int turnSignalTicks;
    private double stepClimbTargetY = Double.NaN;
    private final double[] wheelHeights = new double[4];
    private final double[] wheelHeightsSorted = new double[4];

    public GroundPhysicsSolver(VehicleDefinition definition, VehicleInstance instance) {
        this(definition.groundPhysics() == null
                        ? GroundPhysicsConfig.defaultsFor(GroundProfile.STREET)
                        : definition.groundPhysics(),
                definition.iaProperties(), definition.fuelCapacity(), definition.fuelConsumption(),
                definition.fuelEnabled(), definition.maxHealth(), definition.minDurability(),
                definition.maxAltitudeY(), instance.x(), instance.y(), instance.z(), instance.yaw(),
                instance.pitch(), instance.fuel(), instance.health());
    }

    public GroundPhysicsSolver(GroundPhysicsConfig config, VehicleProperties properties,
                               float fuelCapacity, float fuelConsumptionPerSecond,
                               boolean fuelEnabled, float maxHealth, float minDurability,
                               double maxAltitudeY, double x, double y, double z, float yaw,
                               float pitch, float fuel, float health) {
        if (config == null) {
            throw new IllegalArgumentException("GROUND_INVALID: config must not be null");
        }
        this.config = config;
        this.effective = config.derived() == null ? GroundEffectiveTuning.STOCK : config.derived();
        var positions = config.wheelPositions();
        frontX = (positions.get(0).x() + positions.get(1).x()) * .5;
        frontZ = (positions.get(0).z() + positions.get(1).z()) * .5;
        rearX = (positions.get(2).x() + positions.get(3).x()) * .5;
        rearZ = (positions.get(2).z() + positions.get(3).z()) * .5;
        this.properties = properties == null ? new VehicleProperties(null) : properties;
        this.suspension = new GroundSuspensionDynamics(config);
        this.fuelCapacity = Math.max(1.0f, fuelCapacity);
        this.fuelConsumptionPerSecond = Math.max(0.0f, fuelConsumptionPerSecond);
        this.fuelEnabled = fuelEnabled;
        this.maxHealth = Math.max(1.0f, maxHealth);
        this.minDurability = Math.min(this.maxHealth, Math.max(0.0f, minDurability));
        this.maxAltitudeY = maxAltitudeY;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = wrapDegrees(yaw);
        this.pitch = clamp(pitch, -config.maxPitchDeg(), config.maxPitchDeg());
        this.fuel = clamp(fuel, 0f, this.fuelCapacity);
        this.health = clamp(health, 0f, this.maxHealth);
    }

    /** Convenience constructor for offline tests: no fuel system, full health. */
    public GroundPhysicsSolver(GroundPhysicsConfig config, double x, double y, double z,
                               float yaw) {
        this(config, new VehicleProperties(null), 100f, 0f, false, 100f, 1f, 4096.0,
                x, y, z, yaw, 0f, 100f, 100f);
    }

    /** Server policy, applied before stepping; no client input can enable it. */
    public void setDriftSpinEnabled(boolean enabled) {
        if (!enabled && drift.spinning) resetDrift();
        driftSpinEnabled = enabled;
    }

    @Override
    public VehicleType type() {
        return VehicleType.GROUND;
    }

    @Override
    public void step(VehiclePhysicsInput input) {
        lastTickFuelConsumed = 0f;
        lastTickDistanceMoved = 0.0;
        drivetrainYawRateDeg = 0.0;

        VehicleInput control = input.control() == null ? VehicleInput.idle(0) : input.control();
        float throttle = clamp(control.throttle(), -1f, 1f);
        float rawSteer = clamp(control.steer(), -1f, 1f);
        boolean brakePedal = control.brake();
        boolean handbrakePedal = control.handbrake();
        boolean hasControl = input.hasControl() && !control.advanced();

        GroundTerrainSample sample = input.groundSample();
        float surfaceFriction = sample.surfaceFriction();
        boolean inWater = input.inWater() || sample.inWater();
        GroundEffectiveTuning tuning = effective;

        boolean powered = isPowered();
        boolean linear = input.drift() && hasControl;
        if (linear && Math.abs(throttle) <= .05f) throttle = 0;
        updateEngine(hasControl, powered, throttle, linear);
        float effectivePower = powered ? enginePower.getSmooth() : 0f;

        float steerInput = applyDeadzone(rawSteer, config.steeringDeadzone());
        boolean sport = input.drift() && hasControl && onGround && !inWater && !input.inLava();
        float baseResponse = clamp(config.steeringSmoothing() * tuning.steeringResponseScale(),
                0.01f, 1f);
        float response = baseResponse;
        boolean linearUnwind = false;
        boolean releasing = steerInput == 0f;
        // The crisp rack curve must not vanish while braking into a corner (S pedal), pulling away
        // from rest, or holding either pedal: only airborne/water/lava/reverse keep the old heavy
        // rack. `sport` (drift) retains its historical entry curve.
        if (hasControl && onGround && !inWater && !input.inLava() && !reversing) {
            if (sport) {
                response = turnInResponse(baseResponse, SPORT_TURN_IN_POWER);
            } else if (releasing) {
                response = releaseTicks == 0
                        ? RELEASE_INERTIA_RESPONSE : releaseResponse(baseResponse);
            } else if (steerInput * smoothedSteer < 0) {
                // Unwind the rack at a bounded speed instead of jumping 2*response in one tick.
                linearUnwind = true;
            } else {
                response = turnInResponse(baseResponse, TURN_IN_BITE_POWER);
            }
        }
        releaseTicks = releasing ? Math.min(releaseTicks + 1, 2) : 0;
        if (linearUnwind) {
            float maxStep = clamp(baseResponse * UNWIND_RESPONSE_GAIN,
                    UNWIND_STEP_MIN, UNWIND_STEP_MAX);
            float delta = steerInput - smoothedSteer;
            smoothedSteer += Math.copySign(Math.min(Math.abs(delta), maxStep), delta);
        } else {
            smoothedSteer += (steerInput - smoothedSteer) * response;
        }
        if (steerInput == 0 && Math.abs(smoothedSteer) < (sport ? .0125f : .001f)) smoothedSteer = 0;
        if (steeringClipped) {
            // The collision guard rejected last tick's rotation (the body was up against a wall).
            // Decay the accumulated wheel angle so holding A/D at a corner cannot build a larger
            // turn that snaps loose the moment the body clears the obstacle.
            smoothedSteer *= 0.5f;
            steeringClipped = false;
        }
        updateTurnSignal(hasControl, steerInput);

        double yawRadians = Math.toRadians(yaw);
        double forwardX = -Math.sin(yawRadians);
        double forwardZ = Math.cos(yawRadians);
        double rightX = Math.cos(yawRadians);
        double rightZ = Math.sin(yawRadians);
        double forwardSpeed = (velocityX * forwardX + velocityZ * forwardZ) * TICKS_PER_SECOND;
        double lateralSpeed = (velocityX * rightX + velocityZ * rightZ) * TICKS_PER_SECOND;

        // Continuous work against loose material, including under power. No entry impulse.
        boolean looseSurface = onGround && !inWater && !input.inLava() && sample.looseDrag() > 0;
        if (looseSurface) {
            double scale = sample.speedScale(Math.hypot(forwardSpeed, lateralSpeed), config.tireType());
            forwardSpeed *= scale;
            lateralSpeed *= scale;
        }
        boolean customTires = config.tireType() != TireType.DEFAULT && onGround && !inWater && !input.inLava();
        double frontSurface = clamp((1 - (1 - sample.frontGrip()) * config.surfaceFrictionSensitivity())
                * tuning.frontGripScale(), .12, 1.3);
        double rearSurface = clamp((1 - (1 - sample.rearGrip()) * config.surfaceFrictionSensitivity())
                * tuning.rearGripScale(), .12, 1.3);
        double advancedGripAverage = (tuning.frontGripScale() + tuning.rearGripScale()) * 0.5;
        double surfaceGripMultiplier = clamp(
                sport || customTires || looseSurface ? (frontSurface + rearSurface) * .5
                        : surfaceGripMultiplier(surfaceFriction) * advancedGripAverage,
                .15, 1.3);
        double aeroSpeedFactor = tuning.downforceSpeedFactor(forwardSpeed);
        double aeroGripScale = 1.0 + tuning.downforceTotal() * aeroSpeedFactor * 0.30;
        double tractionScale = Math.max(0.35, surfaceGripMultiplier) * (inWater ? 0.6 : 1.0)
                * (1.0 + tuning.downforceTotal() * aeroSpeedFactor * 0.15);
        if (drift.spinning && !sport) resetDrift();
        boolean spinning = sport && drift.spinning;
        double incomingForward = forwardSpeed;
        double pressure = linear && Float.isFinite(input.brakePressure()) ? clamp(input.brakePressure(), 0, 1) : 0;
        // Brake override for simultaneous throttle. Steering uses actual contact state below.
        boolean inhibitDrive = pressure >= clamp(.55 + .43 * surfaceGripMultiplier, .65, .98);

        braking = false;
        reversing = false;
        handbraking = handbrakePedal;

        // W + Space or W + Shift launch control: hold either brake at a standstill, build charge
        // and spin the rear wheels, then release the brake while still on the throttle to launch.
        // Every value comes from the pack config; nothing branches on a vehicle id.
        boolean launchBrake = handbrakePedal || brakePedal;
        boolean launchRequest = !spinning && config.launchControlEnabled() && onGround && hasControl && powered
                && pressure == 0 && launchBrake && throttle > 0.5f
                && Math.abs(forwardSpeed) < LAUNCH_MAX_ENTRY_SPEED_MPS;
        boolean launchRelease = launching && onGround && hasControl && powered
                && pressure == 0 && !handbrakePedal && !brakePedal && throttle > 0.1f
                && launchCharge >= LAUNCH_MIN_RELEASE_CHARGE;
        if (launchRelease) {
            double launchSpeed = config.maxForwardSpeed() * config.launchSpeedRatio()
                    * launchCharge;
            forwardSpeed = Math.min(config.maxForwardSpeed(),
                    Math.max(forwardSpeed, launchSpeed));
            bodyPitchDynDeg = clamp(bodyPitchDynDeg - 2.0f * launchCharge,
                    -MAX_BODY_PITCH_DEG, MAX_BODY_PITCH_DEG);
            launchCharge = 0f;
            launching = false;
        } else if (launchRequest) {
            launching = true;
            forwardSpeed = 0.0;
            launchCharge = Math.min(1f,
                    launchCharge + SECONDS_PER_TICK / config.launchChargeSeconds());
            engineTarget = Math.max(LAUNCH_ENGINE_MIN,
                    LAUNCH_ENGINE_BASE + LAUNCH_ENGINE_GAIN * launchCharge);
            enginePower.update(engineTarget);
            engineRotation = (engineRotation + enginePower.getSmooth() * 10f) % 1000f;
            wheelSpinDeg += LAUNCH_WHEEL_SPIN_DEG_PER_SECOND * SECONDS_PER_TICK
                    * (0.25f + 0.75f * launchCharge);
            braking = true;
            lastForwardSpeedMps = 0.0;
        } else if (launching) {
            // Releasing the throttle/brake, leaving the ground, cutting fuel or dismounting cancels
            // the charge quickly instead of firing a stale launch on the next shift release.
            launchCharge = Math.max(0f,
                    launchCharge - SECONDS_PER_TICK / LAUNCH_CANCEL_SECONDS);
            if (launchCharge <= 0f) {
                launchCharge = 0f;
                launching = false;
            }
        }

        double footDecel = (brakePedal ? 1 : pressure) * config.braking() * tractionScale;
        // A powered handbrake pull (W + Shift) is a drift tool, not a second brake pedal. It keeps
        // a light tyre-scrub drag instead of scrubbing the whole speed away, while a lifted-throttle
        // handbrake pull keeps the full moderate deceleration used to lock the rear axle.
        boolean poweredHandbrake = handbrakePedal && hasControl && powered && !brakePedal && !inhibitDrive
                && !launchRequest && throttle > 0.05f;
        double handDecel = sport ? AxleGrip.handbrakeLimit(config.grip() * rearSurface, footDecel,
                config.handbrakeDecel()) : config.handbrakeDecel();
        if (sport && !poweredHandbrake) {
            // Lifting the throttle while pulling the handbrake should still slow the car with a
            // healthy, controllable drag instead of the near-free rolling of the powered drift.
            // The extra drag scales with the rear contact patch so a slippery surface still slows
            // less than a gripping one.
            handDecel += config.handbrakeDecel() * 0.35 * rearSurface;
        }
        if (poweredHandbrake) {
            handDecel *= 0.06;
        }
        if (handbrakePedal) {
            forwardSpeed = moveTowardZero(forwardSpeed, handDecel * SECONDS_PER_TICK);
            if (Math.abs(forwardSpeed) < HANDBRAKE_STOP_EPSILON_MPS) {
                forwardSpeed = 0.0;
                braking = true;
            }
        }

        boolean forwardDrive = false;
        double directionalBrake = 0;
        if (hasControl && powered && (!handbrakePedal || poweredHandbrake) && !brakePedal
                && !inhibitDrive) {
            double pedalBrake = config.braking() * SECONDS_PER_TICK * tractionScale * (linear ? Math.abs(throttle) : 1);
            if (throttle > 0.05f) {
                if (forwardSpeed < -REVERSE_STOP_EPSILON_MPS) {
                    directionalBrake = pedalBrake * TICKS_PER_SECOND;
                    braking = true;
                    forwardSpeed = moveTowardZero(forwardSpeed, pedalBrake);
                } else {
                    forwardDrive = true;
                    if (poweredHandbrake) {
                        // Partial drive while the rear tyres are deliberately sliding: enough to
                        // hold a long, linked drift, never enough to overpower the handbrake drag.
                        forwardSpeed += config.acceleration() * throttle * 0.35
                                * Math.max(0.15, effectivePower) * SECONDS_PER_TICK * tractionScale
                                * tuning.torqueCurveFactor(speedRatio(forwardSpeed));
                    } else if (linear) {
                        forwardSpeed = cruise(forwardSpeed, throttle, config.maxForwardSpeed(), tractionScale);
                    } else {
                        forwardSpeed += config.acceleration() * throttle * Math.max(0.15, effectivePower)
                                * SECONDS_PER_TICK * tractionScale
                                * tuning.torqueCurveFactor(speedRatio(forwardSpeed));
                    }
                }
            } else if (throttle < -0.05f) {
                if (forwardSpeed > REVERSE_STOP_EPSILON_MPS) {
                    directionalBrake = pedalBrake * TICKS_PER_SECOND;
                    braking = true;
                    forwardSpeed = moveTowardZero(forwardSpeed, pedalBrake);
                } else {
                    reversing = true;
                    if (linear) {
                        forwardSpeed = -cruise(-forwardSpeed, -throttle, config.maxReverseSpeed(), .65 * tractionScale);
                    } else {
                        forwardSpeed -= config.acceleration() * (-throttle) * 0.65 * Math.max(0.15, effectivePower)
                                * SECONDS_PER_TICK * tractionScale
                                * tuning.torqueCurveFactor(speedRatio(forwardSpeed));
                    }
                }
            }
        }

        if (hasControl && (brakePedal || pressure > 0)) {
            braking = true;
            forwardSpeed = moveTowardZero(forwardSpeed,
                    config.braking() * SECONDS_PER_TICK * tractionScale * (brakePedal ? 1 : pressure));
        }

        boolean coasting = !hasControl || !powered || Math.abs(throttle) < 0.05f;
        if (coasting && !braking) {
            double engineBrake = config.engineBraking();
            double rollingBrake = config.rollingResistance() * 9.81;
            double dragBrake = config.dragCoefficient() * forwardSpeed
                    * Math.abs(forwardSpeed) * 0.0022;
            double deceleration = (engineBrake + rollingBrake + dragBrake) * SECONDS_PER_TICK;
            forwardSpeed = moveTowardZero(forwardSpeed, deceleration);
        }

        // Opposing throttle has already decelerated the car. Do not also request
        // reverse torque from the differential while the car is still moving forward.
        double serviceBrake = footDecel + (sport ? directionalBrake : 0);
        // Phase 7B opt-in: only packs that declare a drivetrain run the four-wheel traction /
        // limited-slip resolver. Old packs keep the exact historical path above with zero cost.
        double spinBrake = Math.max(footDecel, -throttle * config.braking() * tractionScale);
        if (spinning && config.drivetrain() != null) {
            // Positive throttle while sliding backwards is forward torque, not a
            // direction-change brake. Resolve the four patches before integrating yaw.
            float demand = powered && spinBrake == 0 && !handbrakePedal
                    ? config.acceleration() * Math.max(0, throttle) : 0;
            driveForces.resolve(config.drivetrain(), config, sample, (float) y, (float) incomingForward,
                    (float) drift.lateralAcceleration, demand, (float) spinBrake, handbrakePedal,
                    effective.downforceFront(), effective.downforceRear(), effective.lsdPreload(), true);
        } else if (config.drivetrain() != null) {
            forwardSpeed = applyDrivetrainForces(sample, hasControl, powered, throttle,
                    forwardSpeed, serviceBrake, handbrakePedal);
        }

        if (inWater) {
            forwardSpeed *= 0.96;
            lateralSpeed *= 0.90;
        }

        double speedScale = inWater ? WATER_SPEED_SCALE : 1.0;
        forwardSpeed = clamp(forwardSpeed, -config.maxReverseSpeed() * speedScale,
                config.maxForwardSpeed() * speedScale);
        if (Math.abs(forwardSpeed) < STOP_EPSILON_MPS && !forwardDrive && !reversing) {
            forwardSpeed = 0.0;
        }
        if (reversing && forwardSpeed >= 0.0) {
            reversing = false;
        }

        boolean driftCondition = handbrakePedal && onGround
                && Math.abs(forwardSpeed) > DRIFT_MIN_SPEED_MPS
                && Math.abs(rawSteer) > config.steeringDeadzone();
        if (sport && config.drivetrain() != null && sample.hasFourWheelHeights() && driveForces.valid()) {
            feedback.solveContacts(driveForces, config.drivetrain(), spinning ? incomingForward : forwardSpeed,
                    spinning ? spinBrake : serviceBrake,
                    handbrakePedal, launchRequest, spinning, config, lateralSpeed,
                    spinning ? Math.toRadians(drift.rate) : 0,
                    spinning ? Math.toRadians(smoothedSteer * WheelMotion.FULL_LOCK) : 0);
        } else {
            feedback.reset();
        }
        double brakePedalAmount = brakePedal ? 1.0 : sport && directionalBrake > 0 ? Math.abs(throttle) : pressure;
        double lateralGrip = (handbrakePedal ? config.driftGrip() : config.grip())
                * surfaceGripMultiplier * aeroGripScale;
        if (brakePedalAmount > 0.70 && Math.abs(rawSteer) > 0.05) {
            // Over-pressure braking eats lateral capacity: the tyres are busy locking up, so a
            // simultaneous steering input slides instead of carving.
            lateralGrip *= tuning.brakeSlipScale();
        }
        // A handbrake pull at a crawl must never start the full dynamic slide model; a provider's
        // drift request keeps its existing low-speed transition above this threshold.
        boolean dynamic = sport && forwardSpeed > 0 && !launchRequest
                && (!handbrakePedal || forwardSpeed > 1.5);
        // Releasing Shift must not hand a sliding car back to the instant-grip path: the lateral
        // velocity would be erased in one tick (wheel mode) or within three ticks (grip decay).
        // Keep stepping the same axle model while real sideways momentum remains, then let the
        // natural grip recovery unwind it. Braking is deliberately allowed here so Space slows a
        // live slide through the axle model instead of snapping the car straight.
        boolean releasedSlide = driftCarryover && forwardSpeed > DRIFT_CARRY_MIN_FORWARD_MPS
                && onGround && !inWater && !input.inLava() && !launchRequest && !reversing
                && !drift.hasRecovered(lateralSpeed, forwardSpeed, smoothedSteer);
        if (dynamic && (handbrakePedal || Math.abs(lateralSpeed) > DRIFT_CARRY_ENTRY_LATERAL_MPS
                || drift.hasResidualSlide())) {
            driftCarryover = true;
        }
        if (spinning || (!dynamic && releasedSlide)) {
            dynamic = true;
        } else if (!dynamic) {
            driftCarryover = false;
        }
        if (!dynamic) {
            drift.reset();
            lateralSpeed *= Math.exp(-lateralGrip * 12.0 * SECONDS_PER_TICK);
        }
        drifting = driftCondition;

        double speedRatio = clamp(Math.abs(forwardSpeed) / Math.max(1.0E-3,
                config.maxForwardSpeed()), 0.0, 1.0);
        double lowSpeedFactor = Math.abs(forwardSpeed) < 0.15
                ? 0.15 : Math.min(1.0, 0.25 + 0.75 * (Math.abs(forwardSpeed) / 4.0));
        if (handbrakePedal && Math.abs(forwardSpeed) < 0.8) {
            // A locked rear axle at a crawl cannot steer the body by itself; fade the yaw authority
            // to zero so tapping the handbrake while parking never spins the car in place.
            lowSpeedFactor *= clamp(Math.abs(forwardSpeed) / 0.8, 0.0, 1.0);
        }
        double highSpeedFactor = 1.0 - config.turnRateHighSpeedFactor() * speedRatio;
        double directionSign = forwardSpeed < -REVERSE_STOP_EPSILON_MPS ? -1.0 : 1.0;
        double yawRateDeg = -smoothedSteer * config.turnRateMax() * lowSpeedFactor
                * highSpeedFactor * (drifting ? config.driftYawGain() : 1.0) * directionSign;
        // Advanced handling extras: rear-biased braking rotates the nose into the corner, and a
        // front-biased aero package sharpens high-speed turn-in. Both are exactly zero at stock.
        double handlingYawRateDeg = 0.0;
        if (brakePedalAmount > 0.01 && Math.abs(forwardSpeed) > 2.0
                && Math.abs(smoothedSteer) > 0.02) {
            handlingYawRateDeg -= tuning.brakeYawGain() * brakePedalAmount * speedRatio
                    * smoothedSteer;
        }
        handlingYawRateDeg -= tuning.aeroYawGain() * speedRatio * speedRatio
                * smoothedSteer * 0.5;
        yawRateDeg += drivetrainYawRateDeg + handlingYawRateDeg;
        boolean wheelMode = sport || input.wheelSteering() && hasControl && onGround && !inWater && !input.inLava();
        boolean rolling = wheelMode && !drifting && !dynamic;
        wheelSteerDeg = smoothedSteer * (wheelMode ? WheelMotion.FULL_LOCK : MAX_WHEEL_STEER_DEG);
        double driveOverspeed = 0;
        if (dynamic) {
            float driftDrive = poweredHandbrake ? throttle
                    : (forwardDrive ? throttle : 0f);
            double brake = spinBrake;
            if (spinning) {
                reversing = false;
                braking = brake > 0 || handbrakePedal;
                // A spin can never carry a launch charge: clearing it here closes every edge path
                // that could otherwise fire a surprise launchRelease after the slide ends.
                launching = false;
                launchCharge = 0f;
                drift.stepSpin(config, driveForces, feedback, incomingForward, lateralSpeed,
                        wheelSteerDeg, surfaceGripMultiplier * (handbrakePedal ? .5 : 1), brake);
                driveOverspeed = feedback.maxOverspeed();
                yawRateDeg = drift.spinYawRate;
            } else {
                double steeringScale = sport && !handbrakePedal ? feedback.steeringScale() : 1;
                drift.step(config, forwardSpeed, lateralSpeed, wheelSteerDeg, driftDrive,
                        handbrakePedal, frontSurface, rearSurface, highSpeedFactor, brake, handDecel,
                        driftCarryover && !sport, driftSpinEnabled && sport, steeringScale);
                yawRateDeg = drift.rate + drivetrainYawRateDeg + handlingYawRateDeg;
                if (drift.spinning) drift.rate = yawRateDeg;
            }
            wheels.advance(yaw, drift.forward / TICKS_PER_SECOND, rearX, rearZ, yawRateDeg);
            yaw = wrapDegrees((float)(yaw + yawRateDeg / 20));
            double end = Math.toRadians(yaw);
            forwardX = -Math.sin(end);
            forwardZ = Math.cos(end);
            rightX = forwardZ;
            rightZ = -forwardX;
            forwardSpeed = drift.forward;
            lateralSpeed = drift.side;
            drifting = drift.spinning || Math.abs(lateralSpeed) > forwardSpeed * .14;
        } else if (rolling) {
            if (launchRequest) {
                yawRateDeg = -smoothedSteer * Math.min(120, config.turnRateMax() * config.driftYawGain())
                        * (.35 + .65 * launchCharge);
                wheels.advance(yaw, 0, frontX, frontZ, yawRateDeg);
            } else {
                double maxRate = config.turnRateMax() * highSpeedFactor * Math.min(1, surfaceGripMultiplier);
                yawRateDeg = wheels.roll(yaw, forwardSpeed / 20, -wheelSteerDeg, config.wheelbase(),
                        rearX, rearZ, maxRate);
            }
            yaw = wheels.yaw;
            // The wheel solver owns the Ackermann pose; append the small differential yaw only
            // after its own integration so the LSD can bias the nose without breaking geometry.
            yaw = wrapDegrees((float) (yaw
                    + (drivetrainYawRateDeg + handlingYawRateDeg) * SECONDS_PER_TICK));
            lateralSpeed = 0;
        } else {
            yaw = wrapDegrees((float) (yaw + yawRateDeg * SECONDS_PER_TICK));
        }

        feedback.finishMotion(drift.spinning, spinning ? drift.rate : yawRateDeg);
        updateWheelAndBodyDynamics(forwardSpeed, lateralSpeed, yawRateDeg, surfaceGripMultiplier, driveOverspeed);

        velocityX = rolling ? wheels.vx : (forwardX * forwardSpeed + rightX * lateralSpeed) / TICKS_PER_SECOND;
        velocityZ = rolling ? wheels.vz : (forwardZ * forwardSpeed + rightZ * lateralSpeed) / TICKS_PER_SECOND;

        double previousContactY = y;
        updateGroundContact(sample);
        suspension.applyVerticalImpulse(y - previousContactY);
        double previousX = x;
        double previousZ = z;
        x += rolling ? wheels.dx : dynamic ? wheels.dx + (velocityX - wheels.dx) * drift.blend : velocityX;
        z += rolling ? wheels.dz : dynamic ? wheels.dz + (velocityZ - wheels.dz) * drift.blend : velocityZ;
        lastTickDistanceMoved = Math.hypot(x - previousX, z - previousZ);

        updateAttitude(sample);
        updateSuspension(sample);

        if (hasControl) {
            pressingX.update(rawSteer);
            pressingY.update(throttle);
            pressingZ.update(clamp(control.pitch(), -1f, 1f));
        } else {
            pressingX.update(0f);
            pressingY.update(0f);
            pressingZ.update(0f);
        }
    }

    private void updateTurnSignal(boolean hasControl, float steerInput) {
        if (turnSignalTicks > 0) {
            turnSignalTicks--;
        } else if (turnSignalTicks < 0) {
            turnSignalTicks++;
        }
        if (!hasControl) {
            // Unmanned/parked vehicles keep no stale indicator; the hold simply decays to zero.
            return;
        }
        if (steerInput > TURN_SIGNAL_DEADZONE) {
            // GroundControlMapper sends +1 for A, so positive steer is the left indicator.
            turnSignalTicks = TURN_SIGNAL_HOLD_TICKS;
        } else if (steerInput < -TURN_SIGNAL_DEADZONE) {
            turnSignalTicks = -TURN_SIGNAL_HOLD_TICKS;
        }
    }

    private double cruise(double speed, double pedal, double maximum, double traction) {
        double target = maximum * pedal * (1.5 - .5 * pedal);
        if (speed <= target) {
            return Math.min(target, speed + config.acceleration() * pedal * traction
                    * SECONDS_PER_TICK * effective.torqueCurveFactor(speedRatio(speed)));
        }
        double resistance = config.engineBraking() + config.rollingResistance() * 9.81
                + config.dragCoefficient() * speed * speed * .0022;
        return Math.max(target, speed - Math.max(.1, resistance) * SECONDS_PER_TICK);
    }

    /** Absolute forward speed normalized to the configured top speed. */
    private double speedRatio(double speed) {
        return clamp(Math.abs(speed) / Math.max(1.0E-3, config.maxForwardSpeed()), 0.0, 1.0);
    }

    private void updateEngine(boolean hasControl, boolean powered, float throttle, boolean linear) {
        if (!hasControl || !powered) {
            engineTarget = Math.max(0f, engineTarget - 0.08f);
        } else if (Math.abs(throttle) > 0.01f) {
            engineTarget = linear ? Math.abs(throttle) : clamp(engineTarget + 0.1f * Math.abs(throttle), 0f, 1f);
            float burnPerTick = engineTarget * (fuelConsumptionPerSecond / TICKS_PER_SECOND)
                    * properties.get(VehicleStat.FUEL);
            if (fuelEnabled && burnPerTick > 0f) {
                float before = fuel;
                fuel = Math.max(0f, fuel - burnPerTick);
                lastTickFuelConsumed = before - fuel;
            }
        } else {
            engineTarget = linear ? 0 : Math.max(0f, engineTarget - 0.05f);
        }
        enginePower.update(engineTarget);
        engineRotation = (engineRotation + enginePower.getSmooth() * 10f) % 1000f;
    }

    private double surfaceGripMultiplier(float surfaceFriction) {
        double slipFactor = clamp((surfaceFriction - 0.6f) / 0.4f, 0f, 1f);
        double multiplier = 1.0 - slipFactor * config.surfaceFrictionSensitivity()
                * (1.0 - config.grip() * 0.65);
        return clamp(multiplier, 0.15, 1.0);
    }

    /**
     * Phase 7B opt-in traction pass. The four-contact resolver supplies two corrections on top of
     * the historical single-axle longitudinal model:
     *
     * <ul>
     *   <li>a bounded share of its friction-limited delivered force, which makes FWD/RWD/AWD and
     *       the LSD lock settings visibly change acceleration;</li>
     *   <li>a speed-scaled yaw-rate contribution from the differential yaw moment, hard-capped so
     *       a locked rear axle can never spin the vehicle in place or diverge.</li>
     * </ul>
     *
     * @return the updated signed forward speed in m/s
     */
    private double applyDrivetrainForces(GroundTerrainSample sample, boolean hasControl,
                                         boolean powered, float throttle, double forwardSpeed,
                                         double footDecel, boolean handbrakePedal) {
        if (!onGround) {
            return forwardSpeed;
        }
        float demand;
        if (hasControl && powered && !handbrakePedal && footDecel <= 0.01) {
            if (throttle > 0.05f) {
                demand = config.acceleration() * throttle;
            } else if (throttle < -0.05f) {
                demand = config.acceleration() * throttle * 0.65f;
            } else {
                demand = 0f;
            }
        } else {
            demand = 0f;
        }
        double steerRatio = speedRatio(forwardSpeed);
        double highSpeed = 1.0 - config.turnRateHighSpeedFactor() * steerRatio;
        float yawRateRadians = (float) Math.toRadians(
                -smoothedSteer * config.turnRateMax() * 0.35 * highSpeed);
        driveForces.resolve(config.drivetrain(), config, sample, (float) y, (float) forwardSpeed,
                yawRateRadians, demand, (float) Math.max(0.0, footDecel), handbrakePedal,
                effective.downforceFront(), effective.downforceRear(), effective.lsdPreload());
        if (!driveForces.valid()) {
            return forwardSpeed;
        }
        double gain = clamp(driveForces.acceleration() * DRIVETRAIN_ACCEL_GAIN,
                -config.braking(), config.acceleration() * 1.5);
        double updated = forwardSpeed + gain * SECONDS_PER_TICK;
        double speedFactor = Math.min(1.0, Math.abs(updated) / DRIFT_MIN_SPEED_MPS);
        drivetrainYawRateDeg = clamp(driveForces.yawMoment() * DRIVETRAIN_YAW_GAIN,
                -DRIVETRAIN_MAX_YAW_RATE_DEG, DRIVETRAIN_MAX_YAW_RATE_DEG) * speedFactor;
        if (demand == 0f && Math.abs(updated) > 0.2) {
            // A locked coast differential ties both wheels, so its extra drag is measurable while
            // remaining far below the normal rolling-resistance budget.
            updated = moveTowardZero(updated,
                    driveForces.lock() * config.engineBraking() * SECONDS_PER_TICK);
            // A clutch-type coast lock also resists yaw: both output shafts must turn at the same
            // speed, so the car settles into a calmer steady-state corner instead of rotating as
            // freely as an open differential. The effect is zero at stock and bounded.
            if (driveForces.lock() > 0.01 && Math.abs(smoothedSteer) > 0.02) {
                double resistance = smoothedSteer * 12.0 * driveForces.lock() * speedFactor;
                drivetrainYawRateDeg = clamp(drivetrainYawRateDeg + resistance,
                        -DRIVETRAIN_MAX_YAW_RATE_DEG, DRIVETRAIN_MAX_YAW_RATE_DEG);
            }
        }
        return updated;
    }

    private void updateWheelAndBodyDynamics(double forwardSpeed, double lateralSpeed,
                                            double yawRateDeg, double surfaceGripMultiplier, double driveOverspeed) {
        double wheelDistance = (driveOverspeed > 0 ? Math.max(0, forwardSpeed) + driveOverspeed : forwardSpeed)
                * SECONDS_PER_TICK;
        wheelSpinDeg += (float) (wheelDistance / (2.0 * Math.PI * config.wheelRadius()) * 360.0);
        if (surfaceGripMultiplier < 0.8 && Math.abs(forwardSpeed) > 1.0) {
            wheelSpinDeg += (float) (Math.signum(forwardSpeed)
                    * (1.0 - surfaceGripMultiplier) * 120.0 * SECONDS_PER_TICK);
        }

        double longitudinalAcceleration = (forwardSpeed - lastForwardSpeedMps) / SECONDS_PER_TICK;
        lastForwardSpeedMps = forwardSpeed;
        double lateralAcceleration = Math.toRadians(yawRateDeg) * forwardSpeed;
        float bodyPitchTarget = clamp((float) (-longitudinalAcceleration
                * config.bodyPitchFactor() * 0.45), -MAX_BODY_PITCH_DEG, MAX_BODY_PITCH_DEG);
        float bodyRollTarget = clamp((float) (lateralAcceleration
                * config.bodyRollFactor() * 0.35), -MAX_BODY_ROLL_DEG, MAX_BODY_ROLL_DEG);
        // Softer profiles let the load transfer settle over more ticks; RACE stays tight.
        float bodyAlpha = 0.12f + 0.18f * config.suspensionStiffness()
                * effective.springAverageScale();
        bodyPitchDynDeg += (bodyPitchTarget - bodyPitchDynDeg) * bodyAlpha;
        bodyRollDynDeg += (bodyRollTarget - bodyRollDynDeg) * bodyAlpha;
    }

    private void updateGroundContact(GroundTerrainSample sample) {
        double supportY = resolveSupportHeight(sample);
        if (!Double.isFinite(supportY)) {
            supportY = y;
        }
        double heightAboveSupport = y - supportY;
        if (Double.isFinite(stepClimbTargetY)) {
            double rise = Math.min(config.climbSpeed(), Math.max(0.0, stepClimbTargetY - y));
            y += rise;
            velocityY = 0.0;
            onGround = true;
            if (Math.abs(y - stepClimbTargetY) <= 1.0E-4) {
                y = stepClimbTargetY;
                stepClimbTargetY = Double.NaN;
            }
        } else if (heightAboveSupport > GROUND_SNAP_MARGIN) {
            onGround = false;
            velocityY = Math.max(velocityY - GRAVITY_PER_TICK, -MAX_FALL_SPEED);
            y += velocityY;
            if (y <= supportY) {
                y = supportY;
                velocityY = 0.0;
                onGround = true;
            }
        } else if (heightAboveSupport < -(config.stepHeight() + CLIMB_MARGIN)) {
            // The sampled "support" is above the feet by more than the vehicle may ever climb:
            // this is a wall top or high ledge, not a floor. Never pull the body upward onto it;
            // the old code did so unconditionally because y < supportY made the landing branch
            // always true, teleporting a 0.5-step car straight onto a 1.0 (or 10.0) block wall.
            // The horizontal sweep owns keeping the body outside the obstacle.
            onGround = true;
            velocityY = 0.0;
        } else {
            onGround = true;
            velocityY = 0.0;
            double delta = supportY - y;
            if (Math.abs(delta) <= 1.0E-4) {
                y = supportY;
            } else if (delta > 0.0) {
                // A verified step (rise within stepHeight + resolution margin) is authoritative in
                // this same tick, exactly like vanilla Entity#move. Client Y interpolation keeps
                // the visual hull smooth while the server body immediately leaves the side box.
                y = delta <= config.stepHeight() + CLIMB_MARGIN
                        ? supportY
                        : GroundStepResolver.smoothStepArc(y, supportY, config.climbSpeed());
            } else {
                double move = Math.max(-config.climbSpeed(), delta * 0.6);
                y += move;
                if (Math.abs(supportY - y) <= 1.0E-3) {
                    y = supportY;
                }
            }
        }
        if (Double.isFinite(maxAltitudeY) && y > maxAltitudeY) {
            y = maxAltitudeY;
            velocityY = Math.min(velocityY, 0.0);
        }
    }

    private void updateAttitude(GroundTerrainSample sample) {
        float terrainPitchTarget = 0f;
        float terrainRollTarget = 0f;
        if (onGround && sample.hasFourWheelHeights()) {
            double[] heights = sanitizeWheelHeights(sample);
            double front = (heights[0] + heights[1]) * 0.5;
            double rear = (heights[2] + heights[3]) * 0.5;
            double left = (heights[0] + heights[2]) * 0.5;
            double right = (heights[1] + heights[3]) * 0.5;
            terrainPitchTarget = (float) -Math.toDegrees(
                    Math.atan2(front - rear, config.wheelbase()));
            terrainRollTarget = (float) Math.toDegrees(
                    Math.atan2(right - left, config.trackWidth()));
        }
        // P6-14: a critically damped attitude spring replaces the old 7°/tick linear approach.
        // OFFROAD follows the terrain over several ticks instead of snapping the chassis on every
        // block edge; RACE is stiff enough to track almost immediately. The same 7°/tick hard cap
        // remains inside the spring as a safety limit.
        suspension.updateAttitude(terrainPitchTarget, terrainRollTarget,
                config.maxPitchDeg(), config.maxRollDeg());
        terrainPitchDeg = suspension.pitchDeg();
        terrainRollDeg = suspension.rollDeg();
        pitch = clamp(terrainPitchDeg + bodyPitchDynDeg,
                -config.maxPitchDeg(), config.maxPitchDeg());
        roll = clamp(terrainRollDeg + bodyRollDynDeg,
                -config.maxRollDeg(), config.maxRollDeg());
    }

    private void updateSuspension(GroundTerrainSample sample) {
        List<GroundPhysicsConfig.WheelPosition> wheels = config.wheelPositions();
        if (!sample.hasFourWheelHeights()) {
            suspension.relaxWheels();
        } else {
            double[] heights = sanitizeWheelHeights(sample);
            if (!suspension.isSeeded()) {
                suspension.seed(heights, y, wheels);
            }
            suspension.updateWheels(heights, y, wheels);
        }
        suspensionFl = (float) suspension.offset(0);
        suspensionFr = (float) suspension.offset(1);
        suspensionRl = (float) suspension.offset(2);
        suspensionRr = (float) suspension.offset(3);
    }

    private double sanitizedAverageHeight(GroundTerrainSample sample) {
        double[] heights = sanitizeWheelHeights(sample);
        return (heights[0] + heights[1] + heights[2] + heights[3]) * 0.25;
    }

    /**
     * Support surface used by the authoritative feet.
     *
     * <p>Averaging the four wheels can never lift the body onto a step: with only the front axle
     * on the block the mean is a quarter of the step, so the body keeps intersecting the side of
     * the block and the swept resolver reports {@code OVERLAPPING} instead of {@code BLOCKED} —
     * the step resolver is then never reached and the vehicle grinds into the wall. The highest
     * wheel is therefore authoritative whenever its rise stays inside the configured
     * {@code stepHeight} (plus the resolution margin); otherwise the median of the four wheels is
     * used, so a single wheel brushing a wall taller than the vehicle can climb is not mistaken
     * for ground.</p>
     */
    private double resolveSupportHeight(GroundTerrainSample sample) {
        if (!sample.hasFourWheelHeights()) {
            return sample.flHeight();
        }
        double[] heights = sanitizeWheelHeights(sample);
        double highest = heights[0];
        for (int index = 1; index < heights.length; index++) {
            highest = Math.max(highest, heights[index]);
        }
        double riseLimit = config.stepHeight() + CLIMB_MARGIN;
        if (highest - y <= riseLimit) {
            return highest;
        }
        System.arraycopy(heights, 0, wheelHeightsSorted, 0, heights.length);
        Arrays.sort(wheelHeightsSorted);
        // Lower middle value, not the mean of the two middles: an axle pair on the step must
        // never raise the body by half a step while the other pair is still on the ground.
        double lowestMiddle = wheelHeightsSorted[1];
        if (lowestMiddle - y > riseLimit) {
            // Even the most conservative wheel is above the allowed climb: there is no usable
            // support surface under this body (all sampled columns are wall tops). Returning the
            // feet height keeps updateGroundContact from lifting the vehicle at all.
            return y;
        }
        return lowestMiddle;
    }

    private double[] sanitizeWheelHeights(GroundTerrainSample sample) {
        wheelHeights[0] = sample.flHeight();
        wheelHeights[1] = sample.frHeight();
        wheelHeights[2] = sample.rlHeight();
        wheelHeights[3] = sample.rrHeight();
        System.arraycopy(wheelHeights, 0, wheelHeightsSorted, 0, 4);
        Arrays.sort(wheelHeightsSorted);
        // Reference support is the upper middle wheel, not the mean of the two middles. With a
        // wall column reporting NO_SUPPORT (-64) beside two flat wheels (0,0) the mean would be
        // -32 and would then classify the real ground wheels as outliers too, pulling the whole
        // vehicle underground. The upper middle stays on the ground majority in that case and
        // still keeps a genuine axle pair on a climbable step.
        double median = wheelHeightsSorted[2];
        // Only wheel heights within the configured step (plus the strict tolerance) may ever
        // influence the support pose; anything taller is a wall and is flattened to the median so
        // it cannot pitch the nose up or feed an upward snap.
        double threshold = config.stepHeight() + CLIMB_MARGIN;
        for (int index = 0; index < 4; index++) {
            if (Math.abs(wheelHeights[index] - median) > threshold) {
                wheelHeights[index] = median;
            }
        }
        return wheelHeights;
    }

    @Override
    public VehiclePhysicsState state() {
        return new VehiclePhysicsState(x, y, z, velocityX, velocityY, velocityZ, yaw, pitch, roll,
                enginePower.getSmooth(), engineTarget, engineRotation, fuel, fuelCapacity, health,
                maxHealth, onGround, isPowered(), false, pressingX.getSmooth(),
                pressingY.getSmooth(), pressingZ.getSmooth());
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
        pitch = clamp(saved.pitch(), -config.maxPitchDeg(), config.maxPitchDeg());
        roll = clamp(saved.roll(), -config.maxRollDeg(), config.maxRollDeg());
        fuel = clamp(saved.fuel(), 0f, fuelCapacity);
        health = clamp(saved.health(), 0f, maxHealth);
        engineTarget = clamp(saved.engineTarget(), 0f, 1f);
        enginePower.reset(saved.enginePower());
        engineRotation = saved.engineRotation();
        pressingX.reset(saved.pressingX());
        pressingY.reset(saved.pressingY());
        pressingZ.reset(saved.pressingZ());
        onGround = saved.onGround();
        double yawRadians = Math.toRadians(yaw);
        lastForwardSpeedMps = (velocityX * -Math.sin(yawRadians)
                + velocityZ * Math.cos(yawRadians)) * TICKS_PER_SECOND;
        stepClimbTargetY = Double.NaN;
        launching = false;
        launchCharge = 0f;
        turnSignalTicks = 0;
        steeringClipped = false;
        releaseTicks = 0;
        resetDrift();
        suspension.reset();
        suspension.seedAttitude(pitch, roll);
        suspensionFl = 0f;
        suspensionFr = 0f;
        suspensionRl = 0f;
        suspensionRr = 0f;
        terrainPitchDeg = pitch;
        terrainRollDeg = roll;
    }

    @Override
    public void setMaxAltitudeY(double maxAltitudeY) {
        this.maxAltitudeY = maxAltitudeY;
    }

    /** Drops both the axle model and its carryover window after a hard reset or collision stop. */
    private void resetDrift() {
        drift.reset();
        feedback.reset();
        driftCarryover = false;
    }

    /** Test/telemetry hook: true while a released handbrake still drives the dynamic axle model. */
    boolean driftCarryoverActive() {
        return driftCarryover;
    }

    /** Test diagnostic hook: true while the inertial spin-out phase is active. */
    boolean driftSpinning() {
        return drift.spinning;
    }

    @Override
    public void setFuel(float fuel) {
        this.fuel = clamp(fuel, 0f, fuelCapacity);
    }

    @Override
    public void setHealth(float health) {
        this.health = clamp(health, 0f, maxHealth);
    }

    /**
     * Writes back the yaw validated by the runtime collision guard (P6-13). A changed value means
     * the requested rotation was clipped by a wall; the next tick's steering is converged so a
     * held A/D at a corner cannot ratchet up a turn that snaps loose later.
     */
    public void setYaw(float yaw) {
        float wrapped = wrapDegrees(yaw);
        if (Math.abs(wrapped - this.yaw) > 1.0E-4f) {
            this.yaw = wrapped;
            steeringClipped = true;
            resetDrift();
        }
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
        double previousY = y;
        x = resolvedX;
        if (dampVx < 1 || dampVz < 1) resetDrift();
        y = resolvedY;
        z = resolvedZ;
        velocityX *= clamp((float) dampVx, 0f, 1f);
        velocityY *= clamp((float) dampVy, 0f, 1f);
        velocityZ *= clamp((float) dampVz, 0f, 1f);
        if (grounded) {
            velocityY = 0.0;
            onGround = true;
        }
        // P6-14: a runtime step-up/snap is authoritative, but the visual suspension should absorb
        // that vertical jump before the chassis rebounds. Purely visual, never moves the body.
        suspension.applyVerticalImpulse(y - previousY);
    }

    /**
     * Applies a validated vehicle↔vehicle separation to the authoritative pose. This is the only
     * path that lets another vehicle move a parked car: the drive model is reset, all pending
     * launch/drift state is discarded and the injected velocity decays through the next normal
     * friction steps instead of being overwritten by a stale internal forward/lateral speed.
     */
    @Override
    public void applyVehicleCollision(double newX, double newY, double newZ,
                                      double newVx, double newVy, double newVz) {
        if (!Double.isFinite(newX) || !Double.isFinite(newY) || !Double.isFinite(newZ)
                || !Double.isFinite(newVx) || !Double.isFinite(newVy) || !Double.isFinite(newVz)) {
            return;
        }
        double previousY = y;
        x = newX;
        y = newY;
        z = newZ;
        velocityX = newVx;
        velocityY = newVy;
        velocityZ = newVz;
        launching = false;
        launchCharge = 0f;
        braking = false;
        reversing = false;
        handbraking = false;
        resetDrift();
        double yawRadians = Math.toRadians(yaw);
        lastForwardSpeedMps = (velocityX * -Math.sin(yawRadians)
                + velocityZ * Math.cos(yawRadians)) * TICKS_PER_SECOND;
        if (y != previousY) {
            suspension.applyVerticalImpulse(y - previousY);
        }
    }

    /** Starts a cosine-eased climb toward the given support top. */
    public void beginStepClimb(double targetY) {
        if (Double.isFinite(targetY) && targetY > y) {
            stepClimbTargetY = targetY;
        }
    }

    /**
     * Snap the authoritative feet to a verified step top in the same tick the horizontal move is
     * accepted. This mirrors vanilla {@code Entity#move} step-up: the server body must leave the
     * obstacle's side collision box immediately, otherwise the next tick sees the (still low)
     * body overlapping the block, the swept resolver reports {@code OVERLAPPING} and the vehicle
     * is pushed back before it can finish a multi-tick climb. Client-side Y interpolation keeps
     * the rendered hull smooth.
     */
    public void snapToStepTop(double targetY) {
        if (Double.isFinite(targetY) && targetY > y) {
            double rise = targetY - y;
            y = targetY;
            velocityY = 0.0;
            onGround = true;
            stepClimbTargetY = Double.NaN;
            suspension.applyVerticalImpulse(rise);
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

    @Override
    public boolean isPowered() {
        boolean healthOk = minDurability <= 0f ? health > 0f : health > minDurability;
        return healthOk && (!fuelEnabled || fuel > 0f);
    }

    @Override
    public boolean afterburnerActive() {
        // Ground vehicles deliberately have no afterburner/boost path.
        return false;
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
        return engineRotation;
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
        return pressingZ.getSmooth();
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
    public double speedBlocksPerTick() {
        return Math.sqrt(velocityX * velocityX + velocityZ * velocityZ);
    }

    @Override
    public double speedMetersPerSecond() {
        return speedBlocksPerTick() * TICKS_PER_SECOND;
    }

    @Override
    public VehicleState snapshot() {
        return new VehicleState(x, y, z, yaw, pitch, roll, speedMetersPerSecond(), fuel, health,
                fuelCapacity, maxHealth, isPowered());
    }

    /** Full ground telemetry for animation/HUD consumers (P6-2). */
    public GroundStateSnapshot groundState() {
        double forwardSpeed = (velocityX * -Math.sin(Math.toRadians(yaw))
                + velocityZ * Math.cos(Math.toRadians(yaw))) * TICKS_PER_SECOND;
        double rightSpeed = (velocityX * Math.cos(Math.toRadians(yaw))
                + velocityZ * Math.sin(Math.toRadians(yaw))) * TICKS_PER_SECOND;
        float driftAngle = (float) Math.toDegrees(Math.atan2(rightSpeed,
                Math.max(0.5, Math.abs(forwardSpeed))));
        return new GroundStateSnapshot(wheelSpinDeg, wheelSteerDeg, smoothedSteer,
                (float) forwardSpeed, (float) speedMetersPerSecond(), driftAngle, bodyPitchDynDeg,
                bodyRollDynDeg, suspensionFl, suspensionFr, suspensionRl, suspensionRr, braking,
                reversing, handbraking, drifting, onGround, launchCharge,
                turnSignalTicks > 0, turnSignalTicks < 0, health < maxHealth * HAZARD_HEALTH_RATIO);
    }

    /** Resolved configuration (never null). */
    public GroundPhysicsConfig config() {
        return config;
    }

    /**
     * Swaps the effective tuning configuration in place (Phase 7B).
     *
     * <p>The solver's motion state, fuel/health and the current suspension travel are untouched;
     * only the numeric handling coefficients and the suspension spring frequencies are retuned, so
     * applying a new tuning while parked never snaps the chassis. Tuning never changes
     * {@code wheelPositions}, so the cached axle anchors stay valid.</p>
     *
     * @param config the new effective config; null is ignored
     */
    public void reconfigure(GroundPhysicsConfig config) {
        if (config == null) {
            return;
        }
        feedback.reset();
        this.config = config;
        this.effective = config.derived() == null ? GroundEffectiveTuning.STOCK : config.derived();
        suspension.reconfigure(config);
    }

    /** Current launch-control charge in {@code [0, 1]}; zero when no charge is active. */
    public float launchCharge() {
        return launchCharge;
    }

    /** Releases the wheel with a crisp, bounded recentre response. */
    private static float releaseResponse(float baseResponse) {
        return clamp(baseResponse * RELEASE_RESPONSE_GAIN,
                RELEASE_RESPONSE_MIN, RELEASE_RESPONSE_MAX);
    }

    /**
     * {@code 1-(1-x)^power} response curve: higher powers bite harder on the first tick while
     * preserving the same asymptote, so the rack never overshoots the requested lock.
     */
    private static float turnInResponse(float response, int power) {
        float remaining = 1f - clamp(response, 0.01f, 1f);
        float result = 1f;
        for (int i = 0; i < power; i++) {
            result *= remaining;
        }
        return 1f - result;
    }

    private static float applyDeadzone(float steer, float deadzone) {
        float magnitude = Math.abs(steer);
        if (magnitude <= deadzone) {
            return 0f;
        }
        float normalized = (magnitude - deadzone) / Math.max(1.0E-4f, 1f - deadzone);
        return Math.signum(steer) * Math.min(1f, normalized);
    }

    private static double moveTowardZero(double value, double amount) {
        if (value > 0.0) {
            return Math.max(0.0, value - amount);
        }
        if (value < 0.0) {
            return Math.min(0.0, value + amount);
        }
        return 0.0;
    }

    private static double clamp(double value, double min, double max) {
        if (!Double.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }

    private static float clamp(float value, float min, float max) {
        if (!Float.isFinite(value)) {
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
