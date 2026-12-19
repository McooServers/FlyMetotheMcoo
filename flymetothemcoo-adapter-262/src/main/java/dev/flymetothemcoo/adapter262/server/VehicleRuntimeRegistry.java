package dev.flymetothemcoo.adapter262.server;

import dev.flymetothemcoo.adapter262.VehicleNetworking;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyRemovePayload;
import dev.flymetothemcoo.adapter262.store.VehicleStore;
import dev.flymetothemcoo.adapter262.store.VehicleStoreManager;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import dev.flymetothemcoo.core.InstanceState;
import dev.flymetothemcoo.core.ProxyTags;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleInput;
import dev.flymetothemcoo.core.VehicleInstance;
import dev.flymetothemcoo.core.control.NativeShipProcedureCore;
import dev.flymetothemcoo.core.control.VehicleControlBuffer;
import dev.flymetothemcoo.core.runtime.FailureLogGate;
import dev.flymetothemcoo.core.runtime.RuntimeTickIsolation;
import dev.flymetothemcoo.core.security.VehicleRequestGate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Routing and orchestration façade for all live {@link VehicleRuntime} instances.
 *
 * <p>Transport (S2C sends) lives in {@link VehicleRuntimeTransport}; world scanning, proxy lookup
 * and tick-failure recovery live in {@link VehicleRuntimeReconciler}. This class keeps every
 * original public / package-private entry point and delegates to the same collaborators so the
 * command, event and network handlers remain untouched.</p>
 */
public final class VehicleRuntimeRegistry {
    private static final Logger LOGGER = LoggerFactory.getLogger(
            FlyMeToTheMcoo.MOD_ID + "/physics");
    private static final int SCAN_INTERVAL = 20;
    private static final int SAVE_INTERVAL = 100;
    private static final Map<UUID, VehicleRuntime> RUNTIMES = new HashMap<>();
    private static final Set<UUID> WHEEL_STEERING = new HashSet<>();
    private static final FailureLogGate FAILURE_LOG_GATE = new FailureLogGate();
    private static final RuntimeTickIsolation<VehicleRuntime, VehicleStore> TICK_ISOLATION =
            new RuntimeTickIsolation<>(
                    VehicleRuntimeRegistry::tickRuntime,
                    VehicleRuntimeRegistry::persistRuntime,
                    VehicleRuntimeRegistry::reportRuntimeFailure);
    private static int tickCounter;
    private static volatile long lastTickNanos;

    private VehicleRuntimeRegistry() {
    }

    /** Shared dedup gate for transport, scan and tick-loop failures. */
    static FailureLogGate failureLogGate() {
        return FAILURE_LOG_GATE;
    }

    static boolean wheelSteering(UUID owner) {
        return WHEEL_STEERING.contains(owner);
    }

    /** Per-connection preference mutation, separated from the packet rate gate for testing. */
    static void setWheelSteering(UUID owner, boolean enabled) {
        if (enabled) {
            WHEEL_STEERING.add(owner);
        } else {
            WHEEL_STEERING.remove(owner);
        }
    }

    public static void register() {
        ServerPlayNetworking.registerGlobalReceiver(VehicleNetworking.DriftPayload.TYPE,
                (payload, context) -> context.server().execute(() ->
                        handleInput(context.player(), payload.frame().instanceId(),
                                payload.frame().toInput(), true, 0)));
        ServerPlayNetworking.registerGlobalReceiver(VehicleNetworking.PedalPayload.TYPE,
                (payload, context) -> context.server().execute(() ->
                        handleInput(context.player(), payload.frame().instanceId(),
                                payload.frame().toInput(), true, payload.pressure())));
        ServerPlayNetworking.registerGlobalReceiver(VehicleNetworking.GroundTuningPayload.TYPE,
                (payload, context) -> context.server().execute(() ->
                        handleGroundTuning(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(VehicleNetworking.DifferentialPayload.TYPE,
                (payload, context) -> context.server().execute(() -> {
                    var player=context.player();
                    var d=payload.offsets();
                    if (!VehicleService.requestGate().allowControlPacket(player.getUUID()) || !d.valid()) return;
                    Entity proxy=player.getVehicle();
                    var car=proxy!=null && ProxyTags.isProxy(proxy.entityTags()) ? find(proxy) : null;
                    if (car!=null && car.isRidingPilot(player) && car.owner().equals(player.getUUID())
                            && car.instance().instanceId().equals(payload.instanceId())
                            && car.solver() instanceof dev.flymetothemcoo.core.physics.GroundPhysicsSolver ground) {
                        ground.setDifferential(d.front(),d.accel(),d.coast());
                    }
                }));
        ServerPlayNetworking.registerGlobalReceiver(VehicleNetworking.WheelSteeringPayload.TYPE,
                (payload, context) -> context.server().execute(() ->
                        handleWheelSteering(context.player(), payload.enabled())));
        ServerPlayNetworking.registerGlobalReceiver(VehicleNetworking.ControlPayload.TYPE,
                (payload, context) -> context.server().execute(() ->
                        handleInput(context.player(), null, payload.toInput())));
        ServerPlayNetworking.registerGlobalReceiver(VehicleNetworking.ControlAxesPayload.TYPE,
                (payload, context) -> context.server().execute(() ->
                        handleInput(context.player(), payload.instanceId(), payload.toInput())));
        ServerPlayNetworking.registerGlobalReceiver(VehicleNetworking.CollectiveControl.TYPE,
                (payload, context) -> context.server().execute(() -> {
                    var a = payload.axes();
                    // Channel-boundary validation: never rely on downstream clamping for a
                    // privileged absolute collective frame.
                    if (payload.hasValidAxes()) handleInput(context.player(),a.instanceId(),
                            VehicleInput.collective(a.seq(),a.throttle(),a.yaw(),a.pitch(),a.roll()));
                }));
        ServerPlayNetworking.registerGlobalReceiver(
                VehicleNetworking.ControlRotorAxesPayload.TYPE,
                (payload, context) -> context.server().execute(() ->
                        handleInput(context.player(), payload.axes().instanceId(), payload.toInput())));
        ServerPlayNetworking.registerGlobalReceiver(
                VehicleNetworking.ControlSpaceshipAxesPayload.TYPE,
                (payload, context) -> context.server().execute(() ->
                        handleInput(context.player(), payload.axes().instanceId(), payload.toInput())));
        ServerPlayNetworking.registerGlobalReceiver(VehicleNetworking.ProgramControl.TYPE,
                (p, context) -> context.server().execute(() ->
                        handleInput(context.player(), p.frame().axes().instanceId(),
                                p.frame().toInput(), false, 0, p.boost(), p.program())));
        ServerPlayNetworking.registerGlobalReceiver(VehicleNetworking.ShipBoostPayload.TYPE,
                (payload, context) -> context.server().execute(() ->
                        handleInput(context.player(), payload.frame().axes().instanceId(),
                                payload.frame().toInput(), false, 0, true)));
        ServerPlayNetworking.registerGlobalReceiver(VehicleNetworking.ControlGroundPayload.TYPE,
                (payload, context) -> context.server().execute(() ->
                        handleInput(context.player(), payload.instanceId(), payload.toInput())));
        ServerPlayNetworking.registerGlobalReceiver(VehicleNetworking.HornPayload.TYPE,
                (payload, context) -> context.server().execute(() ->
                        handleHorn(context.player())));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            WHEEL_STEERING.remove(handler.getPlayer().getUUID());
            VehicleRuntime runtime = current(handler.getPlayer());
            if (runtime != null) {
                runtime.resetControls();
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(VehicleNetworking.DismountPayload.TYPE,
                (payload, context) -> context.server().execute(() ->
                        handleDismount(context.player())));
        ServerPlayNetworking.registerGlobalReceiver(
                dev.flymetothemcoo.adapter262.VehicleNetworking.ActuatorActionPayload.TYPE,
                (payload, context) -> context.server().execute(() ->
                        ActuatorRequestHandler.handle(context.player(), payload)));

        EntityTrackingEvents.START_TRACKING.register((trackedEntity, player) -> {
            VehicleRuntime runtime = find(trackedEntity);
            if (runtime != null) {
                VehicleRuntimeTransport.sendConfigAndTelemetry(player, runtime);
            }
        });

        EntityTrackingEvents.STOP_TRACKING.register((trackedEntity, player) ->
                VehicleRuntimeTransport.notifyTrackingStopped(player, trackedEntity));

        ServerTickEvents.START_SERVER_TICK.register(VehicleRuntimeRegistry::tickServer);
        ServerLifecycleEvents.SERVER_STOPPED.register(VehicleStoreManager::clear);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> clearServerState());
        LOGGER.info("Authoritative IA runtime registered (20 Hz input, 10 Hz HUD/telemetry, SavedData persistence).");
    }

    /**
     * Clears per-server state on stop. Runtime proxies belong to the stopping level and must not
     * keep the server or its entities reachable from this static registry (integrated-server
     * sessions open and close a server per world).
     */
    static void clearServerState() {
        RUNTIMES.clear();
        WHEEL_STEERING.clear();
        tickCounter = 0;
        lastTickNanos = 0L;
    }

    /**
     * Wheel steering is a per-connection preference rather than a vehicle command, but it shares
     * the control packet budget so a modified client cannot spam preference toggles (iron rule 6).
     */
    private static void handleWheelSteering(ServerPlayer player, boolean enabled) {
        VehicleRequestGate gate = VehicleService.requestGate();
        UUID sender = player.getUUID();
        if (!gate.allowControlPacket(sender)) {
            if (gate.shouldLogControlRateLimit(sender)) {
                LOGGER.warn("event=net.rate_wheel_steering player={} channel=wheel_steering limit={}/s",
                        player.getScoreboardName(), VehicleRequestGate.CONTROL_PACKETS_PER_SECOND);
            }
            return;
        }
        setWheelSteering(sender, enabled);
    }

    /** Applies zero-sum ground handling tuning only for the mounted ground vehicle owner. */
    private static void handleGroundTuning(ServerPlayer player,
                                           VehicleNetworking.GroundTuningPayload payload) {
        VehicleRequestGate gate = VehicleService.requestGate();
        UUID sender = player.getUUID();
        if (!gate.allowControlPacket(sender)) {
            if (gate.shouldLogControlRateLimit(sender)) {
                LOGGER.warn("event=net.rate_ground_tuning player={} channel=ground_tuning limit={}/s",
                        player.getScoreboardName(), VehicleRequestGate.CONTROL_PACKETS_PER_SECOND);
            }
            return;
        }
        if (payload == null || !payload.hasValidValues()) {
            return;
        }
        Entity vehicle = player.getVehicle();
        VehicleRuntime runtime = vehicle != null && ProxyTags.isProxy(vehicle.entityTags())
                ? find(vehicle) : null;
        if (runtime == null || !runtime.definition().isGround() || !runtime.isRidingPilot(player)
                || !runtime.owner().equals(sender)
                || !runtime.instance().instanceId().equals(payload.instanceId())) {
            return;
        }
        runtime.setGroundTuning(payload.gearRatio(), payload.driftBalance(), payload.brakeBias(),
                payload.suspension(), payload.steeringRatio());
    }

    /**
     * Channel-boundary pressure validation: finite [0,1], and positive brake pressure must never
     * accompany a reverse throttle command.
     */
    static boolean isValidPressure(float pressure, VehicleInput input) {
        return pressure >= 0 && pressure <= 1 && !(pressure > 0 && input.throttle() < 0);
    }

    /** Provider-owned ship programs require both the spaceship channel and body axes. */
    static boolean ownsProviderProgram(boolean spaceshipAxes, boolean bodyAxes) {
        return spaceshipAxes && bodyAxes;
    }

    public static VehicleRuntime attach(Entity proxy, VehicleInstance instance, VehicleDefinition definition) {
        VehicleRuntime existing = RUNTIMES.get(proxy.getUUID());
        if (existing != null) {
            return existing;
        }
        ProxyEntityAdapter.forType(definition.type()).applyDefinition(proxy, definition, LOGGER);
        VehicleRuntime runtime = new VehicleRuntime(proxy, instance, definition);
        RUNTIMES.put(proxy.getUUID(), runtime);
        Set<ServerPlayer> recipients = new java.util.LinkedHashSet<>(PlayerLookup.tracking(proxy));
        if (proxy.level() instanceof ServerLevel level && level.getServer() != null) {
            ServerPlayer ownerPlayer = level.getServer().getPlayerList().getPlayer(instance.owner());
            if (ownerPlayer != null && ownerPlayer.level() == level) {
                recipients.add(ownerPlayer);
            }
        }
        for (ServerPlayer viewer : recipients) {
            VehicleRuntimeTransport.sendConfigAndTelemetry(viewer, runtime);
        }
        return runtime;
    }

    /**
     * Re-sends the per-entity config after a toggle changes so the client flight-sim gate and
     * camera/config state stay consistent without waiting for a re-track.
     */
    public static void broadcastConfig(VehicleRuntime runtime) {
        VehicleRuntimeTransport.broadcastConfig(runtime);
    }

    public static VehicleRuntime find(Entity proxy) {
        return proxy == null ? null : RUNTIMES.get(proxy.getUUID());
    }

    public static VehicleRuntime current(ServerPlayer player) {
        Entity vehicle = player.getVehicle();
        return vehicle == null ? null : find(vehicle);
    }

    public static void despawn(Entity proxy) {
        despawn(proxy, ProxyRemovePayload.REASON_DESPAWN);
    }

    public static void despawn(Entity proxy, int reason) {
        if (proxy == null) {
            return;
        }
        proxy.ejectPassengers();
        VehicleRuntimeTransport.notifyRemoved(proxy, reason);
        RUNTIMES.remove(proxy.getUUID());
        proxy.discard();
    }

    public static Entity findProxyByInstance(ServerLevel level, UUID instanceId) {
        return VehicleRuntimeReconciler.findProxyByInstance(level, instanceId);
    }

    /** Every proxy entity (possibly duplicates across dimensions) carrying {@code instanceId}. */
    public static List<Entity> findAllProxiesByInstance(MinecraftServer server, UUID instanceId) {
        return VehicleRuntimeReconciler.findAllProxiesByInstance(server, instanceId);
    }

    /** Every proxy entity owned by {@code owner} across all loaded levels. */
    public static List<Entity> findAllProxiesByOwner(MinecraftServer server, UUID owner) {
        return VehicleRuntimeReconciler.findAllProxiesByOwner(server, owner);
    }

    /**
     * Stores an instance and removes every proxy/entity that represents it, across all dimensions.
     * This is the single cleanup path for GUI storage, admin commands, auto-store and scan repair.
     */
    public static void storeVehicle(ServerLevel level, VehicleInstance instance) {
        if (instance == null) {
            return;
        }
        MinecraftServer server = level == null ? null : level.getServer();
        Set<UUID> removed = new HashSet<>();
        for (Entity proxy : VehicleRuntimeReconciler.findAllProxiesByInstance(
                server, instance.instanceId())) {
            removeStoredProxy(proxy, removed);
        }
        // Snapshot the matching runtimes first: removeStoredProxy mutates RUNTIMES and an
        // active iterator over the same map would throw ConcurrentModificationException.
        List<VehicleRuntime> tracked = new ArrayList<>();
        for (VehicleRuntime runtime : RUNTIMES.values()) {
            if (runtime.instance().instanceId().equals(instance.instanceId())) {
                tracked.add(runtime);
            }
        }
        for (VehicleRuntime runtime : tracked) {
            removeStoredProxy(runtime.proxy(), removed);
        }
        instance.setState(InstanceState.STORED);
        if (server != null) {
            VehicleStore store = VehicleStoreManager.get(server);
            if (store != null) {
                store.put(instance);
            }
        }
    }

    /**
     * Stores every ACTIVE/ACTIVE_DISABLED instance owned by the player and sweeps any remaining
     * proxy entity owned by that player, including stale duplicates in other dimensions.
     */
    public static void storeAllActiveForOwner(MinecraftServer server, VehicleStore store,
                                              UUID owner) {
        if (server == null || store == null || owner == null) {
            return;
        }
        for (VehicleInstance instance : store.ownedBy(owner)) {
            if (instance.state() == InstanceState.ACTIVE
                    || instance.state() == InstanceState.ACTIVE_DISABLED) {
                try {
                    storeVehicle(server.overworld(), instance);
                } catch (VirtualMachineError error) {
                    throw error;
                } catch (Throwable failure) {
                    LOGGER.error(
                            "event=runtime.store_failed instance={} def={} owner={} action=continue",
                            instance.instanceId(), instance.definitionId(), owner, failure);
                }
            }
        }
        Set<UUID> removed = new HashSet<>();
        for (Entity proxy : VehicleRuntimeReconciler.findAllProxiesByOwner(server, owner)) {
            try {
                removeStoredProxy(proxy, removed);
            } catch (VirtualMachineError error) {
                throw error;
            } catch (Throwable failure) {
                LOGGER.error(
                        "event=runtime.store_proxy_failed entity={} owner={} action=continue",
                        proxy.getUUID(), owner, failure);
            }
        }
        for (VehicleRuntime runtime : new ArrayList<>(RUNTIMES.values())) {
            if (runtime.owner().equals(owner)) {
                try {
                    removeStoredProxy(runtime.proxy(), removed);
                } catch (VirtualMachineError error) {
                    throw error;
                } catch (Throwable failure) {
                    LOGGER.error(
                            "event=runtime.store_proxy_failed entity={} owner={} action=continue",
                            runtime.proxy().getUUID(), owner, failure);
                }
            }
        }
    }

    static void removeStoredProxy(Entity proxy, Set<UUID> removed) {
        if (proxy == null || !removed.add(proxy.getUUID())) {
            return;
        }
        proxy.ejectPassengers();
        VehicleRuntimeTransport.notifyRemoved(proxy, ProxyRemovePayload.REASON_STORE);
        RUNTIMES.remove(proxy.getUUID());
        proxy.discard();
    }

    private static void handleDismount(ServerPlayer player) {
        Entity vehicle = player.getVehicle();
        if (vehicle == null || !ProxyTags.isProxy(vehicle.entityTags())) {
            return;
        }
        VehicleRuntime runtime = find(vehicle);
        if (runtime == null || !runtime.owner().equals(player.getUUID())) {
            return;
        }
        runtime.resetControls();
        player.stopRiding();
        // The side-step dismount must never inherit the vehicle's upward motion; otherwise the
        // client still feels a bounce even though the returned point is at the hull bottom.
        net.minecraft.world.phys.Vec3 movement = player.getDeltaMovement();
        if (movement.y > 0.0) {
            player.setDeltaMovement(movement.x, 0.0, movement.z);
        }
    }

    /**
     * Ground horn request. The shared control budget stops spam before the per-vehicle 8-tick
     * cooldown; the runtime then re-validates owner and pilot seat before the world sound plays.
     */
    private static void handleHorn(ServerPlayer player) {
        VehicleRequestGate gate = VehicleService.requestGate();
        UUID sender = player.getUUID();
        if (!gate.allowControlPacket(sender)) {
            if (gate.shouldLogControlRateLimit(sender)) {
                LOGGER.warn("event=net.rate_horn player={} channel=horn limit={}/s",
                        player.getScoreboardName(), VehicleRequestGate.CONTROL_PACKETS_PER_SECOND);
            }
            return;
        }
        Entity vehicle = player.getVehicle();
        VehicleRuntime runtime = vehicle != null && ProxyTags.isProxy(vehicle.entityTags())
                ? find(vehicle) : null;
        if (runtime == null || !runtime.owner().equals(sender)) {
            return;
        }
        runtime.triggerHorn(player);
    }

    private static void handleInput(ServerPlayer player, UUID instanceId, VehicleInput input) {
        handleInput(player, instanceId, input, false, 0);
    }

    private static void handleInput(ServerPlayer player, UUID instanceId, VehicleInput input,
                                    boolean drift, float pressure) {
        handleInput(player, instanceId, input, drift, pressure, false);
    }

    private static void handleInput(ServerPlayer player, UUID instanceId, VehicleInput input,
                                    boolean drift, float pressure, boolean boost) {
        handleInput(player, instanceId, input, drift, pressure, boost,
                dev.flymetothemcoo.api.ShipProgram.IDLE);
    }

    private static void handleInput(ServerPlayer player, UUID instanceId, VehicleInput input,
                                    boolean drift, float pressure, boolean boost,
                                    dev.flymetothemcoo.api.ShipProgram program) {
        VehicleRequestGate gate = VehicleService.requestGate();
        UUID sender = player.getUUID();
        if (!gate.allowControlPacket(sender)) {
            if (gate.shouldLogControlRateLimit(sender)) {
                LOGGER.warn("event=net.rate_control player={} channel=control limit={}/s",
                        player.getScoreboardName(), VehicleRequestGate.CONTROL_PACKETS_PER_SECOND);
            }
            return;
        }
        Entity vehicle = player.getVehicle();
        VehicleRuntime runtime = vehicle != null && ProxyTags.isProxy(vehicle.entityTags())
                ? find(vehicle) : null;
        if (drift && (runtime == null || !runtime.definition().isGround())) return;
        if (!isValidPressure(pressure, input)) return;
        VehicleControlBuffer.Result result = runtime == null ? VehicleControlBuffer.Result.NOT_PILOT
                : runtime.controls().submit(sender, runtime.isRidingPilot(player),
                        PackSyncManager.sessionFeatures(sender), instanceId, input);
        if (result == VehicleControlBuffer.Result.ACCEPTED) {
            runtime.controls().setDrift(drift);
            runtime.controls().setPressure(pressure);
            runtime.controls().setShipBoost(
                    boost && input.spaceshipAxes() && input.longitudinal() > 0);
            if (ownsProviderProgram(input.spaceshipAxes(), input.bodyAxes())) {
                // Aerobatic spaceship: the provider-owned ProgramControl is authoritative, and the
                // native procedure must not interfere. A switch clears the native counters cleanly.
                runtime.shipProgram = program;
                runtime.controls().setShipProcedureTicks(0);
                runtime.controls().setNativeShipMode(NativeShipProcedureCore.Mode.NONE);
            } else if (!VehicleDefinition.FLIGHT_PROFILE_SPACESHIP.equals(
                    runtime.definition().flightProfile())) {
                // Non-spaceship profiles have no native takeoff/landing procedure; stay idle.
                runtime.shipProgram = dev.flymetothemcoo.api.ShipProgram.IDLE;
            }
            // Normal spaceship (native spaceship-axes or legacy input): leave program ownership to
            // VehicleRuntime's native state machine so this path can no longer overwrite it.
        }
        if (result != VehicleControlBuffer.Result.ACCEPTED && gate.shouldLogControlRateLimit(sender)) {
            LOGGER.warn("event=net.reject_control player={} advanced={} reason={}",
                    player.getScoreboardName(), input.advanced(), result);
        }
    }

    private static void tickServer(MinecraftServer server) {
        long startNanos = System.nanoTime();
        try {
            tickCounter++;
            VehicleStore store = acquireStore(server);
            if (store != null && tickCounter % SAVE_INTERVAL == 0) {
                try {
                    store.setDirty();
                } catch (VirtualMachineError error) {
                    throw error;
                } catch (Throwable failure) {
                    logInfrastructureFailure("store.dirty", failure);
                }
            }
            // A missing store is not a valid reason to run the scan: the scan treats a null store
            // as "orphan proxy" and would discard live proxies. Skip it and retry next interval.
            if (store != null && tickCounter % SCAN_INTERVAL == 0) {
                try {
                    VehicleRuntimeReconciler.scan(server, store);
                } catch (VirtualMachineError error) {
                    throw error;
                } catch (Throwable failure) {
                    logInfrastructureFailure("scan", failure);
                }
            }
            Iterator<VehicleRuntime> iterator = RUNTIMES.values().iterator();
            List<VehicleRuntime> isolated = TICK_ISOLATION.run(iterator, store);
            isolateRuntimes(isolated);
        } catch (VirtualMachineError error) {
            throw error;
        } catch (Throwable failure) {
            logInfrastructureFailure("tick.loop", failure);
        } finally {
            lastTickNanos = System.nanoTime() - startNanos;
        }
    }

    private static VehicleStore acquireStore(MinecraftServer server) {
        try {
            return VehicleStoreManager.get(server);
        } catch (VirtualMachineError error) {
            throw error;
        } catch (Throwable failure) {
            logInfrastructureFailure("store.acquire", failure);
            return null;
        }
    }

    private static boolean tickRuntime(VehicleRuntime runtime, VehicleStore store) {
        return runtime.tick();
    }

    private static void persistRuntime(VehicleRuntime runtime, VehicleStore store) {
        if (store != null && runtime.isDirty()) {
            store.put(runtime.instance());
            runtime.clearDirty();
        }
    }

    private static void reportRuntimeFailure(VehicleRuntime runtime, Throwable failure) {
        UUID instanceId = runtime.instance().instanceId();
        if (FAILURE_LOG_GATE.markReported(instanceId)) {
            LOGGER.error("event=runtime.tick_failed instance={} def={} owner={} action=store",
                    instanceId, runtime.definition().id(), runtime.owner(), failure);
        } else {
            LOGGER.debug("event=runtime.tick_failed instance={} repeat=true", instanceId);
        }
    }

    private static void logInfrastructureFailure(String phase, Throwable failure) {
        String key = "runtime:" + phase;
        if (FAILURE_LOG_GATE.markReported(key)) {
            LOGGER.error("event=runtime.tick_loop_failed phase={} action=continue", phase, failure);
        } else {
            LOGGER.debug("event=runtime.tick_loop_failed phase={} repeat=true", phase);
        }
    }

    private static void isolateRuntimes(List<VehicleRuntime> isolated) {
        if (isolated == null) {
            return;
        }
        for (VehicleRuntime runtime : isolated) {
            try {
                VehicleRuntimeReconciler.cleanupIsolatedRuntime(runtime);
            } catch (VirtualMachineError error) {
                throw error;
            } catch (Throwable failure) {
                logInfrastructureFailure("isolate", failure);
            }
        }
    }

    /** Last measured duration of {@link #tickServer(MinecraftServer)} in nanoseconds. */
    public static long lastTickNanos() {
        return lastTickNanos;
    }

    /** Number of currently managed vehicle runtimes. */
    public static int runtimeCount() {
        return RUNTIMES.size();
    }
}
