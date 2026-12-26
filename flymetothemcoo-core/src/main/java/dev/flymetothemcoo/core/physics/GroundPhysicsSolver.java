package dev.flymetothemcoo.core.physics;

import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleInput;
import dev.flymetothemcoo.core.VehicleInstance;
import dev.flymetothemcoo.core.VehicleState;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.ia.VehicleProperties;

/**
 * Server-authoritative ground vehicle solver ({@code VEHICLE_PACK_SPEC.md} §9.3).
 *
 * <p>Stage 1-2: thin orchestration shell and compatibility facade over seven single-direction
 * package-private collaborators: {@link GroundResolvedConfig}, {@link GroundPhysicsState},
 * {@link GroundSteeringRack}, {@link GroundLongitudinalModel}, {@link GroundAxleDynamics},
 * {@link GroundTerrainContact} and {@link GroundTelemetryProjector}. All handling is config
 * driven; no branch checks a vehicle id or profile name. Internal speed math is in metres per
 * second and the authoritative position integrates {@code m/s * 0.05} into blocks/tick.</p>
 */
public final class GroundPhysicsSolver implements VehiclePhysicsSolver {
    private static final float TICKS_PER_SECOND = 20.0f;

    private GroundResolvedConfig resolved;
    private final GroundPhysicsState state = new GroundPhysicsState();
    private final VehicleProperties properties;
    private final GroundSuspensionDynamics suspension;
    private final GroundTerrainContact contact;
    private final GroundSteeringRack steeringRack = new GroundSteeringRack();
    private final GroundLongitudinalModel longitudinal = new GroundLongitudinalModel();
    private final GroundAxleDynamics axle = new GroundAxleDynamics();
    private final GroundTelemetryProjector telemetry = new GroundTelemetryProjector();
    private final float fuelCapacity;
    private final float fuelConsumptionPerSecond;
    private final boolean fuelEnabled;
    private final float maxHealth;
    private final float minDurability;
    private double maxAltitudeY;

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
        this.resolved = GroundResolvedConfig.resolve(config);
        this.properties = properties == null ? new VehicleProperties(null) : properties;
        this.suspension = new GroundSuspensionDynamics(config);
        this.contact = new GroundTerrainContact(suspension);
        this.fuelCapacity = Math.max(1.0f, fuelCapacity);
        this.fuelConsumptionPerSecond = Math.max(0.0f, fuelConsumptionPerSecond);
        this.fuelEnabled = fuelEnabled;
        this.maxHealth = Math.max(1.0f, maxHealth);
        this.minDurability = Math.min(this.maxHealth, Math.max(0.0f, minDurability));
        this.maxAltitudeY = maxAltitudeY;
        state.x = x;
        state.y = y;
        state.z = z;
        state.yaw = GroundPhysicsState.wrapDegrees(yaw);
        state.pitch = GroundPhysicsState.clamp(pitch,
                -config.maxPitchDeg(), config.maxPitchDeg());
        state.fuel = GroundPhysicsState.clamp(fuel, 0f, this.fuelCapacity);
        state.health = GroundPhysicsState.clamp(health, 0f, this.maxHealth);
    }

    /** Convenience constructor for offline tests: no fuel system, full health. */
    public GroundPhysicsSolver(GroundPhysicsConfig config, double x, double y, double z,
                               float yaw) {
        this(config, new VehicleProperties(null), 100f, 0f, false, 100f, 1f, 4096.0,
                x, y, z, yaw, 0f, 100f, 100f);
    }

    /** Server policy, applied before stepping; no client input can enable it. */
    public void setDriftSpinEnabled(boolean enabled) {
        if (!enabled && (axle.driftSpinning()
                || state.handlingMode == GroundHandlingMode.SPIN)) {
            resetDrift();
        }
        state.driftSpinEnabled = enabled;
    }

    @Override
    public VehicleType type() {
        return VehicleType.GROUND;
    }

    @Override
    public void step(VehiclePhysicsInput input) {
        state.beginTick();
        VehicleInput control = input.control() == null ? VehicleInput.idle(0) : input.control();
        float throttle = GroundPhysicsState.clamp(control.throttle(), -1f, 1f);
        float rawSteer = GroundPhysicsState.clamp(control.steer(), -1f, 1f);
        boolean brakePedal = control.brake();
        boolean handbrakePedal = control.handbrake();
        boolean hasControl = input.hasControl() && !control.advanced();

        GroundTerrainSample sample = input.groundSample();
        float surfaceFriction = sample.surfaceFriction();
        boolean inWater = input.inWater() || sample.inWater();
        GroundResolvedConfig resolved = this.resolved;
        GroundPhysicsConfig config = resolved.raw();
        GroundEffectiveTuning tuning = resolved.effective();

        double yawRadians = Math.toRadians(state.yaw);
        double forwardX = -Math.sin(yawRadians);
        double forwardZ = Math.cos(yawRadians);
        double rightX = Math.cos(yawRadians);
        double rightZ = Math.sin(yawRadians);
        double forwardSpeed = (state.velocityX * forwardX + state.velocityZ * forwardZ)
                * TICKS_PER_SECOND;
        double lateralSpeed = (state.velocityX * rightX + state.velocityZ * rightZ)
                * TICKS_PER_SECOND;

        boolean groundedDriving = state.onGround && !inWater && !input.inLava();
        boolean driftAssist = hasControl && groundedDriving
                && (input.drift() || handbrakePedal);

        boolean powered = isPowered();
        boolean linear = input.drift() && hasControl;
        if (linear && Math.abs(throttle) <= .05f) throttle = 0;
        longitudinal.updateEngine(state, resolved, properties, hasControl, powered, throttle,
                linear, fuelEnabled, fuelConsumptionPerSecond);

        steeringRack.update(state, resolved, input, rawSteer, hasControl, inWater, driftAssist);
        telemetry.updateTurnSignal(state, hasControl, steeringRack.steerInput());

        // Continuous work against loose material, including under power. No entry impulse.
        boolean looseSurface = state.onGround && !inWater && !input.inLava()
                && sample.looseDrag() > 0;
        if (looseSurface) {
            double scale = sample.speedScale(Math.hypot(forwardSpeed, lateralSpeed),
                    config.tireType());
            forwardSpeed *= scale;
            lateralSpeed *= scale;
        }
        boolean customTires = config.tireType() != TireType.DEFAULT && state.onGround
                && !inWater && !input.inLava();
        double frontSurface = GroundPhysicsState.clamp((1 - (1 - sample.frontGrip())
                * config.surfaceFrictionSensitivity()) * tuning.frontGripScale(), .12, 1.3);
        double rearSurface = GroundPhysicsState.clamp((1 - (1 - sample.rearGrip())
                * config.surfaceFrictionSensitivity()) * tuning.rearGripScale(), .12, 1.3);
        double advancedGripAverage = (tuning.frontGripScale() + tuning.rearGripScale()) * 0.5;
        // One grip formula for both transport channels: the drift flag never switches it.
        double surfaceGripMultiplier = GroundPhysicsState.clamp(
                customTires || looseSurface ? (frontSurface + rearSurface) * .5
                        : GroundAxleDynamics.surfaceGripMultiplier(config, surfaceFriction)
                                * advancedGripAverage,
                .15, 1.3);
        double aeroSpeedFactor = tuning.downforceSpeedFactor(forwardSpeed);
        double aeroGripScale = 1.0 + tuning.downforceTotal() * aeroSpeedFactor * 0.30;
        double tractionScale = Math.max(0.35, surfaceGripMultiplier) * (inWater ? 0.6 : 1.0)
                * (1.0 + tuning.downforceTotal() * aeroSpeedFactor * 0.15);
        boolean spinning = state.handlingMode == GroundHandlingMode.SPIN
                && axle.driftSpinning();
        boolean driftIntent = hasControl && groundedDriving
                && ((input.drift() && forwardSpeed > 0
                        && (!handbrakePedal || forwardSpeed > 1.5))
                    || (handbrakePedal && forwardSpeed > 1.5));
        boolean driftHandling = driftIntent
                || state.handlingMode != GroundHandlingMode.GRIP;

        longitudinal.update(state, resolved, sample, axle.lateralAcceleration(),
                hasControl, powered, throttle, linear, brakePedal, handbrakePedal,
                driftHandling, spinning, inWater, input.brakePressure(), forwardSpeed,
                lateralSpeed, surfaceGripMultiplier, tractionScale, rearSurface);

        axle.update(state, resolved, sample, longitudinal.driveForces(), rawSteer, hasControl,
                brakePedal, handbrakePedal, input.wheelSteering(), inWater, input.inLava(),
                input.drift(), spinning, longitudinal.launchRequest(),
                longitudinal.forwardDrive(), longitudinal.poweredHandbrake(),
                longitudinal.forwardSpeed(), longitudinal.lateralSpeed(),
                longitudinal.incomingForward(), longitudinal.serviceBrake(),
                longitudinal.spinBrake(), longitudinal.directionalBrake(),
                longitudinal.handDecel(), longitudinal.pressure(), throttle, frontSurface,
                rearSurface, surfaceGripMultiplier, aeroGripScale);

        contact.updateWheelAndBodyDynamics(state, resolved, axle.forwardSpeed(),
                axle.yawRateDeg(), surfaceGripMultiplier, axle.driveOverspeed());
        contact.updateGroundContact(state, resolved, sample, maxAltitudeY);
        axle.integratePosition(state);
        contact.updateAttitude(state, resolved, sample);
        contact.updateSuspension(state, resolved, sample);

        if (hasControl) {
            state.pressingX.update(rawSteer);
            state.pressingY.update(throttle);
            state.pressingZ.update(GroundPhysicsState.clamp(control.pitch(), -1f, 1f));
        } else {
            state.pressingX.update(0f);
            state.pressingY.update(0f);
            state.pressingZ.update(0f);
        }
    }

    @Override
    public VehiclePhysicsState state() {
        return state.capturePhysicsState(fuelCapacity, maxHealth, isPowered());
    }

    @Override
    public void restore(VehiclePhysicsState saved) {
        if (saved == null) return;
        state.restorePhysicsState(saved, resolved, fuelCapacity, maxHealth);
        axle.resetDrift(state);
        suspension.reset();
        suspension.seedAttitude(state.pitch, state.roll);
        state.suspensionFl = 0f;
        state.suspensionFr = 0f;
        state.suspensionRl = 0f;
        state.suspensionRr = 0f;
        state.terrainPitchDeg = state.pitch;
        state.terrainRollDeg = state.roll;
    }

    @Override
    public void setMaxAltitudeY(double maxAltitudeY) {
        this.maxAltitudeY = maxAltitudeY;
    }

    /** Drops the axle model, recovery stage and returns handling to GRIP after a reset. */
    private void resetDrift() {
        axle.resetDrift(state);
    }

    /** Test/telemetry hook: true while DRIFT (active or recovering) or SPIN owns the axle model. */
    boolean driftCarryoverActive() {
        return state.handlingMode != GroundHandlingMode.GRIP;
    }

    /** Test diagnostic hook: true while the inertial spin-out phase is active. */
    boolean driftSpinning() {
        return axle.driftSpinning();
    }

    /** Test/telemetry hook for the explicit Stage 4 handling state. */
    GroundHandlingMode handlingMode() {
        return state.handlingMode;
    }

    /** Test diagnostic hook for the resolved hot-path config and cached geometry anchors. */
    GroundResolvedConfig resolvedConfig() {
        return resolved;
    }

    /** Test diagnostic hook for the suspension dynamics helper. */
    GroundSuspensionDynamics suspension() {
        return suspension;
    }

    @Override
    public void setFuel(float fuel) {
        state.fuel = GroundPhysicsState.clamp(fuel, 0f, fuelCapacity);
    }

    @Override
    public void setHealth(float health) {
        state.health = GroundPhysicsState.clamp(health, 0f, maxHealth);
    }

    /**
     * Writes back the yaw validated by the runtime collision guard (P6-13). A changed value means
     * the requested rotation was clipped by a wall; the next tick's steering is converged so a
     * held A/D at a corner cannot ratchet up a turn that snaps loose later.
     */
    public void setYaw(float yaw) {
        float wrapped = GroundPhysicsState.wrapDegrees(yaw);
        if (Math.abs(wrapped - state.yaw) > 1.0E-4f) {
            state.yaw = wrapped;
            state.steeringClipped = true;
            resetDrift();
        }
    }

    @Override
    public void addFuel(float amount) {
        if (amount > 0f) {
            state.fuel = Math.min(fuelCapacity, state.fuel + amount);
        }
    }

    @Override
    public void resolveCollision(double resolvedX, double resolvedY, double resolvedZ,
                                 double dampVx, double dampVy, double dampVz, boolean grounded) {
        if (!Double.isFinite(resolvedX) || !Double.isFinite(resolvedY)
                || !Double.isFinite(resolvedZ)) {
            return;
        }
        double previousY = state.y;
        state.x = resolvedX;
        if (dampVx < 1 || dampVz < 1) resetDrift();
        state.y = resolvedY;
        state.z = resolvedZ;
        state.velocityX *= GroundPhysicsState.clamp((float) dampVx, 0f, 1f);
        state.velocityY *= GroundPhysicsState.clamp((float) dampVy, 0f, 1f);
        state.velocityZ *= GroundPhysicsState.clamp((float) dampVz, 0f, 1f);
        if (grounded) {
            state.velocityY = 0.0;
            state.onGround = true;
        }
        // P6-14: a runtime step-up/snap is authoritative, but the visual suspension should absorb
        // that vertical jump before the chassis rebounds. Purely visual, never moves the body.
        suspension.applyVerticalImpulse(state.y - previousY);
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
        double previousY = state.y;
        state.x = newX;
        state.y = newY;
        state.z = newZ;
        state.velocityX = newVx;
        state.velocityY = newVy;
        state.velocityZ = newVz;
        state.launching = false;
        state.launchCharge = 0f;
        state.braking = false;
        state.reversing = false;
        state.handbraking = false;
        resetDrift();
        double yawRadians = Math.toRadians(state.yaw);
        state.lastForwardSpeedMps = (state.velocityX * -Math.sin(yawRadians)
                + state.velocityZ * Math.cos(yawRadians)) * TICKS_PER_SECOND;
        if (state.y != previousY) {
            suspension.applyVerticalImpulse(state.y - previousY);
        }
    }

    /** Starts a cosine-eased climb toward the given support top. */
    public void beginStepClimb(double targetY) {
        if (Double.isFinite(targetY) && targetY > state.y) {
            state.stepClimbTargetY = targetY;
        }
    }

    /**
     * Snap the authoritative feet to a verified step top in the same tick the horizontal move is
     * accepted. Mirrors vanilla {@code Entity#move} step-up so the server body leaves the side box
     * immediately; client Y interpolation keeps the rendered hull smooth.
     */
    public void snapToStepTop(double targetY) {
        contact.snapToStepTop(state, targetY);
    }

    @Override
    public float applyDamage(float amount) {
        if (!Float.isFinite(amount) || amount <= 0f) return 0f;
        float before = state.health;
        state.health = Math.max(minDurability, state.health - amount);
        return before - state.health;
    }

    @Override
    public boolean isPowered() {
        boolean healthOk = minDurability <= 0f ? state.health > 0f
                : state.health > minDurability;
        return healthOk && (!fuelEnabled || state.fuel > 0f);
    }

    @Override public boolean afterburnerActive() { return false; }
    @Override public float lastTickFuelConsumed() { return state.lastTickFuelConsumed; }
    @Override public double lastTickDistanceMoved() { return state.lastTickDistanceMoved; }
    @Override public double x() { return state.x; }
    @Override public double y() { return state.y; }
    @Override public double z() { return state.z; }
    @Override public double vx() { return state.velocityX; }
    @Override public double vy() { return state.velocityY; }
    @Override public double vz() { return state.velocityZ; }
    @Override public float yaw() { return state.yaw; }
    @Override public float pitch() { return state.pitch; }
    @Override public float roll() { return state.roll; }
    @Override public float enginePower() { return state.enginePower.getSmooth(); }
    @Override public float engineTarget() { return state.engineTarget; }
    @Override public float engineRotation() { return state.engineRotation; }
    @Override public float pressingX() { return state.pressingX.getSmooth(); }
    @Override public float pressingY() { return state.pressingY.getSmooth(); }
    @Override public float pressingZ() { return state.pressingZ.getSmooth(); }
    @Override public boolean onGround() { return state.onGround; }
    @Override public float fuel() { return state.fuel; }
    @Override public float maxFuel() { return fuelCapacity; }
    @Override public float health() { return state.health; }
    @Override public float maxHealth() { return maxHealth; }
    @Override public double maxAltitudeY() { return maxAltitudeY; }

    @Override
    public double speedBlocksPerTick() {
        return Math.sqrt(state.velocityX * state.velocityX
                + state.velocityZ * state.velocityZ);
    }

    @Override
    public double speedMetersPerSecond() {
        return speedBlocksPerTick() * TICKS_PER_SECOND;
    }

    @Override
    public VehicleState snapshot() {
        return new VehicleState(state.x, state.y, state.z, state.yaw, state.pitch, state.roll,
                speedMetersPerSecond(), state.fuel, state.health, fuelCapacity, maxHealth,
                isPowered());
    }

    /** Full ground telemetry for animation/HUD consumers (P6-2). */
    public GroundStateSnapshot groundState() {
        return telemetry.buildGroundStateSnapshot(state, maxHealth);
    }

    /** Resolved configuration (never null). */
    public GroundPhysicsConfig config() {
        return resolved.raw();
    }

    /**
     * Swaps the effective tuning configuration in place (Phase 7B). Motion, fuel/health and the
     * current suspension state are preserved; cached axle geometry anchors and suspension
     * travel/springs are refreshed immediately so hot reloads of {@code wheelPositions} or
     * {@code suspensionTravel} take effect without teleporting the body (Stage 2).
     *
     * @param config the new effective config; null is ignored
     */
    public void reconfigure(GroundPhysicsConfig config) {
        if (config == null) return;
        axle.resetFeedback();
        this.resolved = GroundResolvedConfig.resolve(config);
        suspension.reconfigure(config);
    }

    /** Current launch-control charge in {@code [0, 1]}; zero when no charge is active. */
    public float launchCharge() {
        return state.launchCharge;
    }

    /** Current wheel feedback channel (read-only pilot telemetry). */
    public WheelFeedback wheelFeedback() {
        return axle.feedback();
    }
}
