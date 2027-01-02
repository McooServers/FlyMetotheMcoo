package dev.flymetothemcoo.adapter262.server;

import dev.flymetothemcoo.adapter262.PilotWheelFeedback;
import dev.flymetothemcoo.adapter262.VehicleNetworking;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyAeroParamsPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyConfigPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyFlightLimitsPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyFlightParamsPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyGroundConfigPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyGroundTelemetryPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyModelRenderPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxySoundRevPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyTelemetryPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.HudPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.PilotTelemetryPayload;
import dev.flymetothemcoo.api.FlyMeApi;
import dev.flymetothemcoo.api.AeroStatus;
import dev.flymetothemcoo.api.RotorStatus;
import dev.flymetothemcoo.api.VehicleDestroyedEvent;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import dev.flymetothemcoo.core.InstanceState;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleInput;
import dev.flymetothemcoo.core.VehicleInstance;
import dev.flymetothemcoo.core.VehicleState;
import dev.flymetothemcoo.core.actuator.DoorConfig;
import dev.flymetothemcoo.core.control.NativeShipProcedureCore;
import dev.flymetothemcoo.core.control.VehicleControlBuffer;
import dev.flymetothemcoo.core.physics.AirPhysicsSolver;
import dev.flymetothemcoo.core.physics.EffectiveAirPhysics;
import dev.flymetothemcoo.core.physics.FixedWingAeroState;
import dev.flymetothemcoo.core.physics.GroundPhysicsConfig;
import dev.flymetothemcoo.core.physics.GroundPhysicsSolver;
import dev.flymetothemcoo.core.physics.GroundTerrainSample;
import dev.flymetothemcoo.core.physics.TuningResolver;
import dev.flymetothemcoo.core.physics.VehicleCollisionBox;
import dev.flymetothemcoo.core.physics.VehicleObbCollider;
import dev.flymetothemcoo.core.physics.VehiclePhysicsInput;
import dev.flymetothemcoo.core.physics.VehiclePhysicsSolver;
import dev.flymetothemcoo.core.physics.VehiclePhysicsSolverRegistry;
import dev.flymetothemcoo.core.physics.VehicleTuning;
import dev.flymetothemcoo.core.physics.GroundStateSnapshot;
import dev.flymetothemcoo.core.runtime.VehicleDestroyBroadcastRule;
import java.util.Collection;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import dev.flymetothemcoo.core.physics.TireType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Server-authoritative tick orchestrator for one vehicle instance.
 *
 * <p>This class keeps the lifecycle, control input, physics stepping, telemetry/HUD and alert
 * contracts. The heavy ground/terrain, collision, actuator and payload responsibilities live in
 * dedicated collaborators created once per runtime, which keeps the tick path free of new
 * lambdas, temporary objects or wrapper collections.</p>
 */
public final class VehicleRuntime {
    private static final Logger LOGGER = LoggerFactory.getLogger(FlyMeToTheMcoo.MOD_ID + "/runtime");
    private static final int HUD_INTERVAL = 2;
    private static final int PERSIST_INTERVAL_TICKS = 20;
    /** Eight ticks at 20 Hz = 400 ms between accepted horn requests (anti-spam). */
    private static final int HORN_COOLDOWN_TICKS = 8;
    private static final float ALERT_RATIO = 0.2f;

    private final Entity proxy;
    private final VehicleInstance instance;
    private VehicleDefinition definition;
    /** Cached immutable collision envelope; refreshed on definition/tuning reload. */
    private VehicleCollisionBox collisionBox;
    private final UUID owner;
    private final VehiclePhysicsSolver solver;
    private final VehicleControlBuffer controls;
    private final VehicleCollisionResolver collision;
    private final VehicleGroundRuntime ground;
    private final VehicleRuntimeActuators actuators;
    private final VehicleDestroyBroadcastRule destroyBroadcast;
    /** Effective (tuned) ground config, cached once per instance; null for AIR vehicles. */
    private GroundPhysicsConfig effectiveGroundPhysics;
    /** Effective (tuned) air physics, cached once per instance; null for GROUND vehicles. */
    private EffectiveAirPhysics effectiveAirPhysics;
    /** Adapter-owned public snapshot; the pure core buffer must never depend on the API module. */
    dev.flymetothemcoo.api.ShipProgram shipProgram = dev.flymetothemcoo.api.ShipProgram.IDLE;
    private int telemetryTicker;
    private boolean programSent;
    private boolean rotorSent;
    private boolean aeroSent;
    private int persistTicker;
    private VehicleInput debugInput;
    private int debugTicks;
    private int hornCooldownTicks;
    private boolean dirty;
    /** One-shot guard: an optional wheel frame failure must not flood the log every HUD beat. */
    private boolean wheelFeedbackFailureLogged;
    /** One-shot guard for optional aero telemetry send failures. */
    private boolean aeroFailureLogged;
    /** Preallocated vehicle↔vehicle OBB scratch, reused every server tick. */
    private final VehicleObbCollider.WorldObb collisionObb = new VehicleObbCollider.WorldObb();
    /** True when the authoritative pose changed this tick (solver step or pair separation). */
    private boolean collisionMovedThisTick;
    /** True when this runtime participated in a vehicle↔vehicle contact last tick. */
    private boolean vehicleContactLastTick;
    /** True when this runtime participates in a vehicle↔vehicle contact in the current pass. */
    private boolean vehicleContactThisTick;

    VehicleRuntime(Entity proxy, VehicleInstance instance, VehicleDefinition definition) {
        this.proxy = proxy;
        this.instance = instance;
        this.definition = definition;
        this.collisionBox = definition.effectiveCollisionBox();
        this.owner = instance.owner();
        this.effectiveGroundPhysics = TuningResolver.resolveGround(definition, instance.tuning());
        this.effectiveAirPhysics = TuningResolver.resolveAir(definition, instance.tuning());
        this.controls = new VehicleControlBuffer(instance, definition);
        instance.applyToggleCapabilities(definition);
        if (instance.applyActuatorConfiguration(definition.actuators())) {
            dirty = true;
        }
        this.solver = VehiclePhysicsSolverRegistry.defaults().create(definition, instance);
        // The factory starts from pack defaults. Restore the same effective setup that
        // terrain sampling and telemetry use before the first physics tick.
        if (solver instanceof GroundPhysicsSolver groundSolver && effectiveGroundPhysics != null) {
            groundSolver.reconfigure(effectiveGroundPhysics);
        }
        if (solver instanceof AirPhysicsSolver airSolver && effectiveAirPhysics != null) {
            airSolver.reconfigure(effectiveAirPhysics);
        }
        this.collision = new VehicleCollisionResolver(this);
        this.ground = new VehicleGroundRuntime(this);
        this.actuators = new VehicleRuntimeActuators(this);
        this.destroyBroadcast = new VehicleDestroyBroadcastRule(solver.health(), solver.maxHealth());
    }

    public UUID owner() {
        return owner;
    }

    public Entity proxy() {
        return proxy;
    }

    public VehicleInstance instance() {
        return instance;
    }

    public VehicleDefinition definition() {
        return definition;
    }

    public boolean isDirty() {
        return dirty;
    }

    public void clearDirty() {
        dirty = false;
    }

    public void markDirty() {
        dirty = true;
    }

    VehicleControlBuffer controls() {
        return controls;
    }

    VehiclePhysicsSolver solver() {
        return solver;
    }

    VehicleCollisionResolver collision() {
        return collision;
    }

    VehicleGroundRuntime ground() {
        return ground;
    }

    VehicleRuntimeActuators actuators() {
        return actuators;
    }

    /** Clears the input buffer and the adapter-owned public program snapshot together. */
    void resetControls() {
        controls.reset();
        shipProgram = dev.flymetothemcoo.api.ShipProgram.IDLE;
    }

    void debugInput(VehicleInput input, int ticks) {
        debugInput = input.clamped();
        debugTicks = Math.max(1, ticks);
    }

    void addFuel(float amount) {
        solver.addFuel(amount);
        syncInstance();
        dirty = true;
    }

    void setFuel(float amount) {
        solver.setFuel(amount);
        syncInstance();
        dirty = true;
    }

    void setHealth(float amount) {
        solver.setHealth(amount);
        syncInstance();
        dirty = true;
    }

    void setMaxAltitudeY(double maxAltitudeY) {
        solver.setMaxAltitudeY(maxAltitudeY);
    }

    float enginePower() {
        return solver.enginePower();
    }

    boolean onGround() {
        return solver.onGround();
    }

    double maxAltitudeY() {
        return solver.maxAltitudeY();
    }

    VehicleState snapshot() {
        return solver.snapshot();
    }

    /** Ground-only animation/telemetry snapshot; {@code null} for airborne vehicles. */
    GroundStateSnapshot groundState() {
        return solver instanceof GroundPhysicsSolver groundSolver
                ? groundSolver.groundState() : null;
    }

    /**
     * Effective ground physics after the instance tuning has been applied.
     *
     * @return the cached effective config, or {@code null} for non-ground vehicles
     */
    public GroundPhysicsConfig effectiveGroundPhysics() {
        return effectiveGroundPhysics;
    }

    /**
     * Effective (tuned) air physics after the instance tuning has been applied.
     *
     * @return the cached effective snapshot, or {@code null} for ground vehicles
     */
    public EffectiveAirPhysics effectiveAirPhysics() {
        return effectiveAirPhysics;
    }

    /**
     * Effective IA stat map for every air parameter frame. GROUND vehicles return the authored
     * property map so no existing payload path changes.
     */
    public dev.flymetothemcoo.core.ia.VehicleProperties effectiveAirProperties() {
        return effectiveAirPhysics == null ? definition.iaProperties()
                : effectiveAirPhysics.properties();
    }

    /**
     * Refreshes per-instance physics and any changed proxy dimensions on tuning or pack reload.
     *
     * <p>The running solver swaps to the new coefficients in place and retunes its suspension
     * springs without resetting the current travel, so a parked vehicle with a fresh tuning does
     * not visibly snap. The caller re-broadcasts the config once the proxy is up to date.</p>
     */
    public void refreshEffectivePhysics(VehicleDefinition definition, VehicleTuning tuning) {
        if (definition != null) {
            VehicleDefinition previous = this.definition;
            boolean proxyChanged = !previous.hitbox().equals(definition.hitbox())
                    || !previous.seatCamera().equals(definition.seatCamera())
                    || previous.proxyBaby() != definition.proxyBaby();
            this.definition = definition;
            this.collisionBox = definition.effectiveCollisionBox();
            if (solver instanceof AirPhysicsSolver air) {
                air.configureHitbox(definition);
                if (previous.maxAltitudeY() != definition.maxAltitudeY()) {
                    air.setMaxAltitudeY(definition.maxAltitudeY());
                }
            }
            if (proxyChanged && proxy != null) {
                ProxyEntityAdapter.forType(definition.type()).applyDefinition(proxy, definition, LOGGER);
                // refreshDimensions can move a growing entity. Restore the authoritative
                // origin and the updated, rotated box before the config is broadcast.
                applyToEntity();
            }
        }
        GroundPhysicsConfig effective = TuningResolver.resolveGround(definition, tuning);
        this.effectiveGroundPhysics = effective;
        if (effective != null && solver instanceof GroundPhysicsSolver groundSolver) {
            groundSolver.reconfigure(effective);
        }
        EffectiveAirPhysics effectiveAir = TuningResolver.resolveAir(definition, tuning);
        this.effectiveAirPhysics = effectiveAir;
        if (effectiveAir != null && solver instanceof AirPhysicsSolver airSolver) {
            airSolver.reconfigure(effectiveAir);
        }
    }

    /**
     * Ground-only physics envelope for the public API 1.3 query bridge
     * ({@link dev.flymetothemcoo.api.GroundVehicleParams}). Sent through its own optional payload
     * so the legacy {@code proxy_config} frame stays byte-stable; {@code null} for AIR vehicles.
     */
    ProxyGroundConfigPayload buildGroundConfigPayload() {
        return VehicleRuntimePayloads.buildGroundConfigPayload(this);
    }

    /** Ground-only 10 Hz telemetry; {@code null} for airborne vehicles. */
    ProxyGroundTelemetryPayload buildGroundTelemetryPayload() {
        return VehicleRuntimePayloads.buildGroundTelemetryPayload(this);
    }

    /**
     * Plays the vanilla goat-horn cue for a validated ground pilot. Returns {@code false} when the
     * vehicle is airborne, the player is not the seated pilot, or the 8-tick cooldown is active.
     * The pack's optional {@code sound.horn} OGG binding is a future client-side extension: the
     * vanilla event is deliberately used here so unmodded nearby players hear it too.
     */
    boolean triggerHorn(ServerPlayer player) {
        if (!canTriggerHorn(definition.isGround(), hornCooldownTicks) || !isRidingPilot(player)) {
            return false;
        }
        if (!(proxy.level() instanceof ServerLevel level)) {
            return false;
        }
        hornCooldownTicks = HORN_COOLDOWN_TICKS;
        level.playSound(null, proxy.getX(), proxy.getY(), proxy.getZ(),
                SoundEvents.GOAT_HORN_SOUND_VARIANTS.get(0).value(), SoundSource.NEUTRAL, 1.0f, 1.0f);
        return true;
    }

    ProxyConfigPayload buildConfigPayload() {
        return VehicleRuntimePayloads.buildConfigPayload(this);
    }

    /**
     * Per-entity model orientation/animation overrides. Sent separately from
     * {@code ProxyConfigPayload} so the legacy config frame stays byte-stable for older clients.
     */
    ProxyModelRenderPayload buildModelRenderPayload() {
        return VehicleRuntimePayloads.buildModelRenderPayload(this);
    }

    /**
     * Ground rev-throttle declaration. Sent through its own payload so the strict
     * {@code proxy_config} frame stays byte-identical for older clients; an empty key tells the
     * client that Space is a normal, silent throttle.
     */
    ProxySoundRevPayload buildSoundRevPayload() {
        return VehicleRuntimePayloads.buildSoundRevPayload(this);
    }

    /**
     * Read-only physics parameters for the public {@code FlyMeApi} query bridge. Kept out of
     * {@code ProxyConfigPayload} on purpose so existing v4 clients that decode that frame exactly
     * do not see trailing bytes.
     */
    ProxyFlightParamsPayload buildFlightParamsPayload() {
        return VehicleRuntimePayloads.buildFlightParamsPayload(this);
    }

    /**
     * Static fixed-wing envelope for API 1.12, or {@code null} for non-fixed-wing runtimes.
     * Sent with every config sync so a tuned aero config reaches the client immediately.
     */
    ProxyAeroParamsPayload buildAeroParamsPayload() {
        return VehicleRuntimePayloads.buildAeroParamsPayload(this);
    }

    ProxyFlightLimitsPayload buildFlightLimitsPayload() {
        return VehicleRuntimePayloads.buildFlightLimitsPayload(this);
    }

    static ProxyFlightLimitsPayload flightLimits(int entityId, UUID instanceId, VehicleDefinition def) {
        return VehicleRuntimePayloads.flightLimits(entityId, instanceId, def);
    }

    ProxyTelemetryPayload buildTelemetryPayload() {
        return VehicleRuntimePayloads.buildTelemetryPayload(this);
    }

    int actuatorFlags() {
        return actuators.actuatorFlags();
    }

    boolean isRidingPilot(ServerPlayer player) {
        return player != null && player.getVehicle() == proxy && proxy.getFirstPassenger() == player
                && player.level() == proxy.level() && !proxy.isRemoved() && player.isAlive();
    }

    DoorConfig door(int index) {
        return actuators.door(index);
    }

    boolean isDoorOpen(int index) {
        return actuators.isDoorOpen(index);
    }

    boolean setDoorOpen(int index, boolean open) {
        return actuators.setDoorOpen(index, open);
    }

    boolean toggleDoor(int index) {
        return actuators.toggleDoor(index);
    }

    int closeAllDoors() {
        return actuators.closeAllDoors();
    }

    boolean lightsOn() {
        return actuators.lightsOn();
    }

    boolean setLightsOn(boolean on) {
        return actuators.setLightsOn(on);
    }

    boolean toggleLights() {
        return actuators.toggleLights();
    }

    boolean gearDeployed() {
        return actuators.gearDeployed();
    }

    boolean setGearDeployed(boolean deployed) {
        return actuators.setGearDeployed(deployed);
    }

    boolean toggleGear() {
        return actuators.toggleGear();
    }

    /** Closes every door whose pack config requested it when the owner mounts. */
    int autoCloseDoorsOnMount() {
        return actuators.autoCloseDoorsOnMount();
    }

    /** Closes every door whose pack config requested it on the engine-off -> running edge. */
    int autoCloseDoorsOnEngineStart() {
        return actuators.autoCloseDoorsOnEngineStart();
    }

    boolean isRemoved() {
        return proxy.isRemoved();
    }

    boolean tick() {
        if (proxy.isRemoved()) {
            return false;
        }
        if (!(proxy.level() instanceof ServerLevel level)) {
            return true;
        }
        boolean profiled = VehicleRuntimeProfiler.enabled();
        long phaseStart = profiled ? System.nanoTime() : 0L;

        ServerPlayer pilot = proxy.getFirstPassenger() instanceof ServerPlayer player
                && owner.equals(player.getUUID()) && isRidingPilot(player) ? player : null;

        boolean hasControl = pilot != null || (debugTicks > 0 && debugInput != null);
        VehicleInput input = controls.next(pilot == null ? 0 : PackSyncManager.sessionFeatures(owner));
        if (controls.consumeNeutralized()) {
            shipProgram = dev.flymetothemcoo.api.ShipProgram.IDLE;
        }
        if (debugTicks > 0 && debugInput != null) {
            input = debugInput;
            debugTicks--;
        }

        double groundY = ground.sampleTerrainHeight(level);
        boolean suppressAfterburner = false;
        if (VehicleDefinition.FLIGHT_PROFILE_SPACESHIP.equals(definition.flightProfile())) {
            if (!input.bodyAxes()) {
                // Normal spaceship (legacy control or the native spaceship-axes channel): the
                // server-side state machine owns the program and the takeoff/landing gating.
                double supportY = ground.sampleGroundSupportHeight(level);
                double agl = Double.isFinite(supportY) ? solver.y() - supportY : Double.NaN;
                NativeShipProcedure.Result procedure = NativeShipProcedure.apply(
                        controls.nativeShipMode(), controls.shipProcedureTicks(), input,
                        hasControl, solver.isPowered(),
                        instance.state() == InstanceState.ACTIVE_DISABLED,
                        solver.onGround(), agl);
                input = procedure.input();
                shipProgram = procedure.program();
                controls.setShipProcedureTicks(procedure.ticks());
                controls.setNativeShipMode(procedure.mode());
                suppressAfterburner = procedure.suppressAfterburner();
            } else {
                // Aerobatic body-axis flight: the provider's ShipProgram owns the channel. Clear the
                // native counters so switching back to normal control restarts cleanly with no
                // stale ticks leaking into a takeoff or landing confirmation.
                controls.setShipProcedureTicks(0);
                controls.setNativeShipMode(NativeShipProcedureCore.Mode.NONE);
            }
        }
        GroundTerrainSample groundSample = definition.isGround()
                ? ground.sampleGroundTerrain(level, groundY, hasControl) : null;
        boolean afterburner = !suppressAfterburner && (instance.toggles().afterburner()
                || (pilot != null && controls.shipBoost() && !solver.onGround()));
        VehiclePhysicsInput physicsInput = new VehiclePhysicsInput(
                input,
                hasControl,
                proxy.isInWater(),
                proxy.isInLava(),
                groundY,
                afterburner,
                pilot != null ? pilot.getYHeadRot() : solver.yaw(),
                groundSample, pilot != null && VehicleRuntimeRegistry.wheelSteering(owner),
                pilot != null && controls.drift(), controls.pressure());
        double previousX = solver.x();
        double previousY = solver.y();
        double previousZ = solver.z();
        float previousYaw = solver.yaw();
        float previousPitch = solver.pitch();
        float previousRoll = solver.roll();
        double previousVy = solver.vy();
        boolean wasOnGround = solver.onGround();
        boolean engineWasOff = solver.enginePower() < 0.05f;
        if (solver instanceof GroundPhysicsSolver ground) {
            // Server policy stays stable across transport-channel changes: releasing Shift while
            // already spinning must not reset the handling state or snap back to grip.
            ground.setDriftSpinEnabled(ServerConfig.get().driftSpin());
        }
        if (solver instanceof AirPhysicsSolver air) {
            air.step(physicsInput, ground);
        } else {
            solver.step(physicsInput);
        }
        if (engineWasOff && solver.enginePower() >= 0.05f) {
            actuators.autoCloseDoorsOnEngineStart();
        }
        double fallHeight = ground.updateFallHeight(previousY, wasOnGround);
        collision.resolve(level, previousX, previousY, previousZ, previousYaw, previousPitch, previousRoll, previousVy,
                wasOnGround, fallHeight);
        collisionMovedThisTick = Math.abs(solver.x() - previousX)
                + Math.abs(solver.y() - previousY)
                + Math.abs(solver.z() - previousZ) > 1.0E-6
                || Math.abs(net.minecraft.util.Mth.wrapDegrees(solver.yaw() - previousYaw)) > 1.0E-3
                || Math.abs(net.minecraft.util.Mth.wrapDegrees(solver.pitch() - previousPitch)) > 1.0E-3
                || Math.abs(net.minecraft.util.Mth.wrapDegrees(solver.roll() - previousRoll)) > 1.0E-3;
        if (solver instanceof AirPhysicsSolver air) {
            if (pilot != null) {
                int cut = air.consumeShipThrottleCut();
                if (cut != 0 && ServerPlayNetworking.canSend(pilot, VehicleNetworking.ShipThrottleCut.TYPE)) {
                    ServerPlayNetworking.send(pilot,
                            new VehicleNetworking.ShipThrottleCut(instance.instanceId(), cut > 0));
                }
            } else {
                // No controllable pilot means nobody can receive the cut. Drop any residual wall
                // impact latch so the next rider does not start with a stale throttle cut.
                air.clearShipDriveCut();
            }
        }
        // P6-13: probe only after the collision clamp has produced the real authoritative pose.
        // A high-speed hit against a bank/parapet can project the raw solver position into the
        // water column behind the wall; testing before the clamp would flood a vehicle that never
        // actually reached the water. Air vehicles keep their original buoyancy behaviour.
        boolean submerged = definition.isGround() && solver.health() > 0f
                && ground.groundVehicleSubmerged(level);
        if (submerged) {
            ground.applyWaterDamage(level, pilot);
        }
        collision.tickCooldowns();
        if (hornCooldownTicks > 0) {
            hornCooldownTicks--;
        }
        long entityStart = profiled ? System.nanoTime() : 0L;
        applyToEntity();
        syncInstance();
        // Detect the destruction edge independently of the optional chat switch: the API 1.10
        // lifecycle event must fire even when the server-wide broadcast is disabled, while the
        // chat announcement itself stays strictly gated by that switch.
        boolean destroyedNow = destroyBroadcast.update(true, pilot != null || submerged,
                solver.health(), solver.maxHealth());
        if (destroyedNow) {
            handleDestroyedTransition(true, ServerConfig.get().broadcastVehicleDestroyed(),
                    FlyMeApi.hasRegisteredVehicleDestroyedListener(),
                    pilot == null ? null : () -> broadcastVehicleDestroyed(level, pilot),
                    () -> FlyMeApi.dispatchVehicleDestroyed(
                            buildDestroyedEvent(pilot, submerged)));
        }
        accumulateStats(pilot);
        if (++persistTicker >= PERSIST_INTERVAL_TICKS) {
            persistTicker = 0;
            dirty = true;
        }
        long telemetryStart = profiled ? System.nanoTime() : 0L;
        tickTelemetryAndHud(pilot);
        if (profiled) {
            long end = System.nanoTime();
            VehicleRuntimeProfiler.recordTick(entityStart - phaseStart,
                    telemetryStart - entityStart, end - telemetryStart);
        }
        return true;
    }

    /** Enables the dev-only per-phase profiler used by {@link VehicleBenchmark}. */
    public static void setProfiling(boolean enabled) {
        VehicleRuntimeProfiler.setEnabled(enabled);
    }

    /** Resets accumulated dev-only phase timings. */
    public static void resetProfile() {
        VehicleRuntimeProfiler.reset();
    }

    /** Average microseconds per vehicle-tick for each measured phase. */
    public static String profileSummary() {
        return VehicleRuntimeProfiler.summary();
    }

    private void accumulateStats(ServerPlayer pilot) {
        float fuelConsumed = solver.lastTickFuelConsumed();
        if (fuelConsumed > 0f) {
            instance.stats().addFuelConsumed(fuelConsumed);
        }
        if (pilot != null) {
            instance.setLastUsedAt(System.currentTimeMillis());
            double distance = solver.lastTickDistanceMoved();
            if (distance > 0.0) {
                instance.stats().addDistance(distance);
            }
        }
    }

    void syncInstance() {
        instance.setPosition(solver.x(), solver.y(), solver.z());
        instance.setRotation(solver.yaw(), solver.pitch());
        instance.setFuel(solver.fuel());
        instance.setHealth(solver.health());
    }

    /** Rebuilds the preallocated world OBB from the current authoritative pose. */
    void updateCollisionObb() {
        VehicleCollisionBox box = collisionBox;
        if (definition.isGround()) {
            collisionObb.updateGround(solver.x(), solver.y(), solver.z(), solver.yaw(), box);
        } else {
            collisionObb.updateAir(solver.x(), solver.y(), solver.z(), solver.yaw(),
                    solver.pitch(), solver.roll(), box);
        }
    }

    VehicleObbCollider.WorldObb collisionObb() {
        return collisionObb;
    }

    /**
     * Mass used only for the inverse-mass split of a vehicle↔vehicle separation. Ground packs
     * author kilograms; IA air properties author tonnes, so the air value is converted to kg.
     */
    double collisionMassKg() {
        if (definition.isGround() && effectiveGroundPhysics != null) {
            return Math.max(100.0, effectiveGroundPhysics.massKg());
        }
        float tonnes = definition.iaProperties().get(dev.flymetothemcoo.core.ia.VehicleStat.MASS);
        return Math.max(100.0, (double) tonnes * 1000.0);
    }

    boolean collisionMovedThisTick() {
        return collisionMovedThisTick;
    }

    boolean hadVehicleContactLastTick() {
        return vehicleContactLastTick;
    }

    void markVehicleContactThisTick() {
        vehicleContactThisTick = true;
    }

    /** Copies this pass's contact flag into the previous-tick slot at the end of the pair scan. */
    void finishVehicleCollisionTick() {
        vehicleContactLastTick = vehicleContactThisTick;
        vehicleContactThisTick = false;
    }

    /** Applies a validated pair separation and writes it to the proxy/saved instance. */
    void afterVehicleCollision() {
        collisionMovedThisTick = true;
        applyToEntity();
        syncInstance();
        dirty = true;
    }

    /**
     * Package-private pure decision seam for the destruction edge contract.
     *
     * <p>The chat broadcast and the API lifecycle event intentionally use different gates: a
     * disabled chat switch must never suppress a registered {@code VehicleDestroyedListener}.</p>
     *
     * @param transitioned        whether this tick crossed into the destroyed state
     * @param broadcastEnabled    server chat-broadcast switch
     * @param listenerRegistered  whether any API 1.10 listener is registered
     * @param broadcast           chat broadcast action; {@code null} when there is no pilot
     * @param dispatch            lifecycle-event action
     * @return true when the lifecycle event was dispatched
     */
    static boolean handleDestroyedTransition(boolean transitioned, boolean broadcastEnabled,
                                             boolean listenerRegistered, Runnable broadcast,
                                             Runnable dispatch) {
        if (!transitioned) {
            return false;
        }
        if (broadcastEnabled && broadcast != null) {
            broadcast.run();
        }
        if (!listenerRegistered || dispatch == null) {
            return false;
        }
        dispatch.run();
        return true;
    }

    /**
     * Applies the vehicle-to-vehicle destruction edge after the pair coordinator has damaged this
     * hull. This entry point deliberately does not require a seated pilot: parked and third-party
     * vehicles can be rammed to death, and the server must still announce it once.
     */
    void handleVehicleCollisionDestruction() {
        if (proxy.isRemoved() || !(proxy.level() instanceof ServerLevel level)) {
            return;
        }
        if (!destroyBroadcast.updateOnCollision(solver.health(), solver.maxHealth())) {
            return;
        }
        ServerPlayer pilot = proxy.getFirstPassenger() instanceof ServerPlayer player
                && owner.equals(player.getUUID()) && isRidingPilot(player) ? player : null;
        handleDestroyedTransition(true, ServerConfig.get().broadcastVehicleDestroyed(),
                FlyMeApi.hasRegisteredVehicleDestroyedListener(),
                () -> broadcastVehicleDestroyed(level, pilot),
                () -> FlyMeApi.dispatchVehicleDestroyed(buildDestroyedEvent(pilot, false)));
    }

    private VehicleDestroyedEvent buildDestroyedEvent(ServerPlayer pilot, boolean underwater) {
        return new VehicleDestroyedEvent(instance.instanceId().toString(), definition.id(),
                definition.displayName(), owner,
                pilot == null ? null : pilot.getUUID(),
                pilot == null ? "" : pilot.getName().getString(), underwater);
    }

    /**
     * Announces a destruction to every online player, including vanilla clients.
     *
     * <p>Only vanilla {@link Component}/{@link ChatFormatting} is used so no registry entry or
     * client mod is required. The credited player is the driver when present, otherwise the
     * vehicle owner (online, cached historical name, or a short UUID fallback). The vehicle name
     * prefers the pack's {@code display.name_key} and falls back to the pack's
     * {@code display_name} when the key is missing.</p>
     */
    private void broadcastVehicleDestroyed(ServerLevel level, ServerPlayer pilot) {
        String nameKey = definition.performanceSummary()
                .getOrDefault(VehicleDefinition.NAME_KEY_SUMMARY, "");
        Component playerComponent = destroyedByComponent(level, pilot);
        Component vehicleComponent = Component.translatableWithFallback(
                nameKey.isBlank() ? definition.id() : nameKey, definition.displayName())
                .withStyle(ChatFormatting.GOLD);
        Component message = Component.translatableWithFallback(
                "flymetothemcoo.broadcast.vehicle_destroyed",
                "%s 的载具 [%s] 被摧毁了", playerComponent, vehicleComponent)
                .withStyle(ChatFormatting.RED);
        level.getServer().getPlayerList().broadcastSystemMessage(message, false);
        LOGGER.info("event=broadcast.vehicle_destroyed instance={} def={} player={} pilot={} pos={} {} {}",
                instance.instanceId(), definition.id(), playerComponent.getString(), pilot != null,
                solver.x(), solver.y(), solver.z());
    }

    /**
     * Resolves who should be credited in the destruction announcement.
     *
     * <p>Priority: the current pilot, the owner if online, the server's historical name cache,
     * then a short owner UUID. The fallback branch guarantees a readable name even for test or
     * offline UUIDs, so a collision can never be silently skipped.</p>
     */
    private Component destroyedByComponent(ServerLevel level, ServerPlayer pilot) {
        if (pilot != null) {
            return pilot.getDisplayName().copy().withStyle(ChatFormatting.YELLOW);
        }
        MinecraftServer server = level.getServer();
        if (server != null) {
            ServerPlayer ownerPlayer = server.getPlayerList().getPlayer(owner);
            if (ownerPlayer != null) {
                return ownerPlayer.getDisplayName().copy().withStyle(ChatFormatting.YELLOW);
            }
            try {
                var cached = server.services().nameToIdCache().get(owner);
                if (cached.isPresent() && cached.get().name() != null
                        && !cached.get().name().isBlank()) {
                    return Component.literal(cached.get().name()).withStyle(ChatFormatting.YELLOW);
                }
            } catch (RuntimeException ignored) {
                // A missing profile service must not suppress the announcement; use the UUID.
            }
        }
        String fallback = owner == null ? "其他玩家" : owner.toString();
        if (fallback.length() > 8) {
            fallback = fallback.substring(0, 8);
        }
        return Component.literal(fallback).withStyle(ChatFormatting.YELLOW);
    }

    /**
     * The persisted state a water-damaged GROUND vehicle takes (P6-13). Kept as a rule so the
     * damage path and the contract test can never drift apart.
     */
    static InstanceState waterDamageState() {
        return InstanceState.ACTIVE_DISABLED;
    }

    static float roadGrip(BlockState state, TireType tire) {
        return VehicleGroundRuntime.roadGrip(state, tire);
    }

    private void applyToEntity() {
        // Iron Law 7: all proxy pose writes go through ProxyEntityController.
        ProxyEntityController.applyPose(proxy, solver.x(), solver.y(), solver.z(),
                solver.yaw(), solver.pitch(), solver.roll(),
                solver.vx(), solver.vy(), solver.vz(), solver.onGround());
    }

    /**
     * Builds the current rotor snapshot for the periodic replay channel, or {@code null} when
     * the airframe has no governed rotor.
     *
     * @return a sendable telemetry payload, or {@code null} without a rotor
     */
    VehicleNetworking.RotorTelemetry buildRotorTelemetryPayload() {
        var r = solver instanceof AirPhysicsSolver air ? air.rotorDrive() : null;
        if (r == null) {
            return null;
        }
        return new VehicleNetworking.RotorTelemetry(proxy.getId(), instance.instanceId(),
                new RotorStatus(r.rpm(), r.collective(), r.load(), r.torque(), r.hover(),
                        r.translation(), r.ground(), r.vortex(), r.governor(), r.autorotation()));
    }

    /**
     * Builds the tracking-handshake snapshot and latches the clear-frame obligation, so a rotor
     * that stops before the next 10 Hz tick still sends its explicit {@code null} status.
     *
     * @return a sendable telemetry payload, or {@code null} without a rotor
     */
    VehicleNetworking.RotorTelemetry buildTrackingRotorTelemetryPayload() {
        var packet = buildRotorTelemetryPayload();
        if (packet != null) {
            rotorSent = true;
        }
        return packet;
    }

    /**
     * Builds the current fixed-wing aero snapshot for the optional {@code v4/aero_status}
     * channel, or {@code null} for every non-{@code AIRPLANE} runtime.
     *
     * <p>Parked and taxiing samples keep true airspeed but zero rates, load and stall so the HUD
     * can settle smoothly instead of snapping. The core {@link AeroStatus} canonical constructor
     * applies the final finite/range sanitization.</p>
     *
     * @return a sendable aero telemetry payload, or {@code null} without a fixed wing
     */
    VehicleNetworking.AeroTelemetry buildAeroTelemetryPayload() {
        AeroStatus status = currentAeroStatus();
        return status == null ? null
                : new VehicleNetworking.AeroTelemetry(proxy.getId(), instance.instanceId(), status);
    }

    /**
     * Current fixed-wing snapshot with authoritative ground-speed substitution.
     *
     * <p>The core aero state is reset on touchdown; while grounded we use the authoritative solver
     * velocity so taxi/landing instruments still show true airspeed with zeroed rates and load.</p>
     *
     * @return the sanitized snapshot, or {@code null} for non-airplane runtimes
     */
    private AeroStatus currentAeroStatus() {
        if (!(solver instanceof AirPhysicsSolver air)) {
            return null;
        }
        AeroStatus status = buildAeroStatus(definition.flightProfile(), solver.onGround(),
                air.aeroState());
        if (status == null || !solver.onGround()) {
            return status;
        }
        double vx = solver.vx();
        double vy = solver.vy();
        double vz = solver.vz();
        float groundAirspeed = (float) (Math.sqrt(vx * vx + vy * vy + vz * vz) * 20.0);
        return Float.isFinite(groundAirspeed)
                ? new AeroStatus(groundAirspeed, status.aoaDeg(), status.sideslipDeg(),
                0f, 0f, 0f, 0f, 0f, false, false)
                : status;
    }

    /**
     * Builds the tracking-handshake aero snapshot and latches the clear-frame obligation, so a
     * wing that lands or stops before the next 10 Hz tick still emits its explicit {@code null}
     * status once.
     *
     * @return a sendable aero payload, or {@code null} without a fixed wing
     */
    VehicleNetworking.AeroTelemetry buildTrackingAeroTelemetryPayload() {
        var packet = buildAeroTelemetryPayload();
        if (packet != null) {
            aeroSent = true;
        }
        return packet;
    }

    /**
     * Pure aero-snapshot projection shared with the telemetry contract tests.
     *
     * <p>Only {@code AIRPLANE} runtimes own the unified simcade model. While grounded the sample
     * keeps true airspeed and the latest aerodynamic angles but zeroes the body rates, load and
     * stall state; {@code aeroActive} is true only while airborne.</p>
     *
     * @param flightProfile definition flight profile token
     * @param onGround      authoritative solver ground flag
     * @param aero          reusable fixed-wing aero state, or {@code null}
     * @return the sanitized snapshot, or {@code null} for non-airplane profiles
     */
    static AeroStatus buildAeroStatus(String flightProfile, boolean onGround,
                                      FixedWingAeroState aero) {
        if (!VehicleDefinition.FLIGHT_PROFILE_AIRPLANE.equals(flightProfile) || aero == null) {
            return null;
        }
        float airspeed = aero.airspeedMps();
        float aoa = aero.aoaDeg();
        float sideslip = aero.sideslipDeg();
        if (onGround) {
            return new AeroStatus(airspeed, aoa, sideslip, 0f, 0f, 0f, 0f, 0f, false, false);
        }
        return new AeroStatus(airspeed, aoa, sideslip, aero.yawRateDegPerSec(),
                aero.pitchRateDegPerSec(), aero.rollRateDegPerSec(), aero.loadFactorG(),
                aero.stallFactor(), aero.stalling(), true);
    }

    /**
     * Builds the current {@link ShipProgram} snapshot for the tracking handshake, or {@code null}
     * when no procedure is active.
     *
     * <p>When a viewer starts tracking mid-procedure it would otherwise miss the animated state
     * until the next change. Sending this snapshot on entry and latching {@link #programSent} also
     * guarantees the later "return to IDLE" clear frame is emitted, so the client never keeps a
     * stale takeoff/landing animation.</p>
     *
     * @return a sendable program-state payload, or {@code null} while idle
     */
    VehicleNetworking.ProgramState buildTrackingProgramStatePayload() {
        var program = shipProgram;
        if (program == null || program.phase() == dev.flymetothemcoo.api.ShipProgram.Phase.IDLE) {
            return null;
        }
        programSent = true;
        return new VehicleNetworking.ProgramState(proxy.getId(), instance.instanceId(), program);
    }

    private void tickTelemetryAndHud(ServerPlayer pilot) {
        if (++telemetryTicker % HUD_INTERVAL != 0) {
            return;
        }
        Collection<ServerPlayer> tracking = PlayerLookup.tracking(proxy);
        if (tracking.isEmpty() && pilot == null) {
            return;
        }
        ProxyTelemetryPayload telemetry = buildTelemetryPayload();
        ProxyGroundTelemetryPayload groundTelemetry = buildGroundTelemetryPayload();
        if (pilot != null && solver instanceof GroundPhysicsSolver car && car.wheelFeedback().valid()
                && ServerPlayNetworking.canSend(pilot, PilotWheelFeedback.TYPE)) {
            try {
                ServerPlayNetworking.send(pilot, PilotWheelFeedback.snapshot(instance.instanceId(), proxy.getId(),
                        proxy.level().getGameTime(), car.wheelFeedback()));
            } catch (RuntimeException exception) {
                // Optional channel only: a bad frame must never skip the ground telemetry/HUD below.
                if (!wheelFeedbackFailureLogged) {
                    wheelFeedbackFailureLogged = true;
                    LOGGER.warn("event=wheel_feedback.failed instance={} entity={} error={}",
                            instance.instanceId(), proxy.getId(), exception.toString());
                }
            }
        }
        var r = solver instanceof AirPhysicsSolver air ? air.rotorDrive() : null;
        boolean hasRotor = r != null;
        if (hasRotor || shouldSendRotorClear(hasRotor, rotorSent)) {
            var snapshots = buildRotorTelemetryPayload();
            var packet = snapshots != null ? snapshots
                    : new VehicleNetworking.RotorTelemetry(proxy.getId(), instance.instanceId(), null);
            for (ServerPlayer viewer : tracking) {
                if (viewer != pilot && ServerPlayNetworking.canSend(viewer, packet.type())) {
                    ServerPlayNetworking.send(viewer, packet);
                }
            }
            if (pilot != null && ServerPlayNetworking.canSend(pilot, packet.type())) {
                ServerPlayNetworking.send(pilot, packet);
            }
            rotorSent = snapshots != null;
        }
        // Optional fixed-wing aero telemetry shares the same 10 Hz tick as rotor status. The
        // snapshot is only built for AIRPLANE runtimes; every other profile never emits a frame.
        AeroStatus aeroStatus = currentAeroStatus();
        boolean hasAero = aeroStatus != null;
        if (hasAero || shouldSendAeroClear(hasAero, aeroSent)) {
            try {
                var packet = new VehicleNetworking.AeroTelemetry(proxy.getId(),
                        instance.instanceId(), aeroStatus);
                for (ServerPlayer viewer : tracking) {
                    if (viewer != pilot && ServerPlayNetworking.canSend(viewer, packet.type())) {
                        ServerPlayNetworking.send(viewer, packet);
                    }
                }
                if (pilot != null && ServerPlayNetworking.canSend(pilot, packet.type())) {
                    ServerPlayNetworking.send(pilot, packet);
                }
                aeroSent = hasAero;
            } catch (VirtualMachineError error) {
                throw error;
            } catch (Throwable failure) {
                // Optional channel only: a bad frame must never interrupt rotor/HUD telemetry or
                // the server tick. Keep the latch unchanged so the next 10 Hz beat can retry.
                if (!aeroFailureLogged) {
                    aeroFailureLogged = true;
                    LOGGER.warn("event=aero_telemetry.failed instance={} entity={} error={}",
                            instance.instanceId(), proxy.getId(), failure.toString());
                }
            }
        }
        var program = pilot == null ? dev.flymetothemcoo.api.ShipProgram.IDLE : shipProgram;
        boolean activeProgram = program.phase() != dev.flymetothemcoo.api.ShipProgram.Phase.IDLE;
        if (activeProgram || shouldSendProgramClear(activeProgram, programSent)) {
            var packet = new VehicleNetworking.ProgramState(proxy.getId(),instance.instanceId(),program);
            for (ServerPlayer viewer : tracking) {
                if (viewer != pilot && ServerPlayNetworking.canSend(viewer, packet.type())) {
                    ServerPlayNetworking.send(viewer, packet);
                }
            }
            if (pilot != null && ServerPlayNetworking.canSend(pilot, packet.type())) {
                ServerPlayNetworking.send(pilot, packet);
            }
            programSent = activeProgram;
        }
        boolean combined = pilot != null && ServerPlayNetworking.canSend(pilot, PilotTelemetryPayload.TYPE);
        if (combined || (pilot != null && ServerPlayNetworking.canSend(pilot, HudPayload.TYPE))) {
            VehicleState state = solver.snapshot();
            // The solver keeps a nonzero dummy capacity even without a fuel system.
            // A zero capacity marks unavailable fuel to API 1.2. Preserve the old HUD contract.
            boolean showFuel = !combined || definition.fuelEnabled();
            float throttle = hudThrottle(definition.flightProfile(), solver.onGround(),
                    state.powered(), telemetry.engineTarget(), telemetry.pressingZ());
            HudPayload hud = new HudPayload(
                    (float) state.speed(), showFuel ? state.fuel() : 0f, showFuel ? state.maxFuel() : 0f,
                    state.health(),
                    state.maxHealth(), state.powered(), telemetry.afterburner(), telemetry.lowFuelAlert(),
                    telemetry.lowHealthAlert(), telemetry.flightSimulator(), throttle,
                    (float) state.y());
            if (combined) {
                ServerPlayNetworking.send(pilot, new PilotTelemetryPayload(instance.instanceId(), telemetry, hud));
            } else {
                ServerPlayNetworking.send(pilot, hud);
            }
        }
        for (ServerPlayer viewer : tracking) {
            if (viewer != pilot && ServerPlayNetworking.canSend(viewer, ProxyTelemetryPayload.TYPE)) {
                ServerPlayNetworking.send(viewer, telemetry);
            }
            // Ground telemetry is a separate channel: vanilla clients never receive it because
            // canSend is false, and airborne vehicles never build it at all. The pilot is served
            // exactly once below, like the airborne telemetry frame.
            if (viewer != pilot && groundTelemetry != null
                    && ServerPlayNetworking.canSend(viewer, ProxyGroundTelemetryPayload.TYPE)) {
                ServerPlayNetworking.send(viewer, groundTelemetry);
            }
        }
        if (pilot != null && !combined && ServerPlayNetworking.canSend(pilot, ProxyTelemetryPayload.TYPE)) {
            ServerPlayNetworking.send(pilot, telemetry);
        }
        if (pilot != null && groundTelemetry != null
                && ServerPlayNetworking.canSend(pilot, ProxyGroundTelemetryPayload.TYPE)) {
            ServerPlayNetworking.send(pilot, groundTelemetry);
        }
    }

    boolean lowFuelAlert() {
        return lowFuelAlert(instance.toggles().lowFuelAlert(), definition.fuelEnabled(),
                solver.fuel(), solver.maxFuel());
    }

    boolean lowHealthAlert() {
        return lowHealthAlert(instance.toggles().lowHealthAlert(), solver.health(),
                solver.maxHealth());
    }

    /** Pure low-fuel boundary: toggle, fuel-capability, capacity and the 20% ratio. */
    static boolean lowFuelAlert(boolean toggleEnabled, boolean fuelEnabled, float fuel,
                                float maxFuel) {
        return toggleEnabled && fuelEnabled && maxFuel > 0f && fuel / maxFuel <= ALERT_RATIO;
    }

    /** Pure low-health boundary for the HUD alert channel. */
    static boolean lowHealthAlert(boolean toggleEnabled, float health, float maxHealth) {
        return toggleEnabled && maxHealth > 0f && health / maxHealth <= ALERT_RATIO;
    }

    /**
     * Spaceship HUD throttle contract: grounded, unpowered or zero-target ships show 0 instead of
     * the raw body-axis command; airborne powered ships show the absolute longitudinal input.
     */
    static float hudThrottle(String flightProfile, boolean onGround, boolean powered,
                             float engineTarget, float pressingZ) {
        if (!VehicleDefinition.FLIGHT_PROFILE_SPACESHIP.equals(flightProfile)) {
            return engineTarget;
        }
        return onGround || !powered || engineTarget <= 0f ? 0f : Math.abs(pressingZ);
    }

    /** Rotor clear frame: once a rotor snapshot was sent, its disappearance must send null once. */
    static boolean shouldSendRotorClear(boolean hasRotor, boolean rotorSent) {
        return !hasRotor && rotorSent;
    }

    /** Aero clear frame: a landed/retuned wing emits exactly one null status after its last sample. */
    static boolean shouldSendAeroClear(boolean hasAero, boolean aeroSent) {
        return !hasAero && aeroSent;
    }

    /** Program clear frame: a finished takeoff/landing must reset the client animation to IDLE. */
    static boolean shouldSendProgramClear(boolean activeProgram, boolean programSent) {
        return !activeProgram && programSent;
    }

    /** Horn front gate shared by the runtime and the regression contract test. */
    static boolean canTriggerHorn(boolean groundDefinition, int cooldownTicks) {
        return groundDefinition && cooldownTicks <= 0;
    }

    boolean flightSimulatorActive() {
        return (controls.advanced() || instance.toggles().flightSimulator())
                && !definition.isGround()
                && definition.flightSimulator().supported();
    }
}
