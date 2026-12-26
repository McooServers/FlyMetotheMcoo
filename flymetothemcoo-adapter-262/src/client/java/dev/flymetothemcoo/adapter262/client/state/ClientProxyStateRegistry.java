package dev.flymetothemcoo.adapter262.client.state;

import dev.flymetothemcoo.adapter262.PilotWheelFeedback;
import dev.flymetothemcoo.adapter262.VehicleNetworking.AeroTelemetry;
import dev.flymetothemcoo.adapter262.VehicleNetworking.PilotTelemetryPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyAeroParamsPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyAppearancePayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyConfigPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyFlightLimitsPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyFlightParamsPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyGroundConfigPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyGroundTelemetryPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyModelRenderPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxySoundRevPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyTelemetryPayload;
import dev.flymetothemcoo.adapter262.client.audio.DynamicOggSoundEngine;
import dev.flymetothemcoo.adapter262.client.compat.McooFlightSimCompat;
import dev.flymetothemcoo.adapter262.client.config.ClientSettings;
import dev.flymetothemcoo.adapter262.client.hud.VehicleHudState;
import dev.flymetothemcoo.adapter262.client.net.ClientModelCache;
import dev.flymetothemcoo.adapter262.client.net.T5TrafficProbe;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBModelLoader;
import dev.flymetothemcoo.api.AeroParams;
import dev.flymetothemcoo.api.AeroStatus;
import dev.flymetothemcoo.api.EngineStatus;
import dev.flymetothemcoo.api.GroundVehicleParams;
import dev.flymetothemcoo.api.GroundVehicleStatus;
import dev.flymetothemcoo.api.GroundWheelTelemetry;
import dev.flymetothemcoo.api.VehicleAttitude;
import dev.flymetothemcoo.api.VehicleFlightParams;
import dev.flymetothemcoo.adapter262.client.render.WingWake;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import dev.flymetothemcoo.core.ProxyModelRegistry;
import dev.flymetothemcoo.core.appearance.VehicleAppearance;
import dev.flymetothemcoo.core.net.GroundTelemetrySmoother;
import dev.flymetothemcoo.core.physics.AircraftAttitude;
import dev.flymetothemcoo.core.physics.GroundProfile;
import dev.flymetothemcoo.core.physics.GroundVisualSuspension;
import dev.flymetothemcoo.core.actuator.ActuatorConfig;
import dev.flymetothemcoo.core.actuator.ActuatorFlags;
import dev.flymetothemcoo.core.actuator.DoorAnimator;
import dev.flymetothemcoo.core.actuator.LandingGearAnimator;
import dev.flymetothemcoo.core.ia.InterpolatedFloat;
import dev.flymetothemcoo.core.ia.GroundEngineSoundState;
import dev.flymetothemcoo.core.net.VehiclePoseBuffer;
import dev.flymetothemcoo.core.render.RenderConfig;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Client-side mirror of active proxy configuration, entity-to-definition model bindings, and
 * smoothed flight telemetry. Populated strictly from server payloads; never exists on vanilla clients.
 *
 * <p>API projection, payload application and tick orchestration live in
 * {@link ClientProxyApiMapper}, {@link ClientProxyPacketApplier} and {@link ClientProxyTickSupport};
 * this class owns the state table, network registration and all compatibility entry points.</p>
 */
public final class ClientProxyStateRegistry {
    private static final Logger LOGGER = LoggerFactory.getLogger(FlyMeToTheMcoo.MOD_ID + "/proxy_state");
    private static final Map<Integer, ClientProxyState> STATES = new ConcurrentHashMap<>();
    private static final ProxyModelRegistry MODEL_REGISTRY = new ProxyModelRegistry();
    private static int clientTick;

    private ClientProxyStateRegistry() {
    }

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(PilotWheelFeedback.TYPE,
                (p, context) -> context.client().execute(() -> {
                    var state = STATES.get(p.frame().entityId());
                    if (state != null && p.instanceId().equals(state.controlId)) {
                        state.wheelFrame = p.frame();
                        state.wheelTick = clientTick;
                    }
                }));
        ClientPlayNetworking.registerGlobalReceiver(dev.flymetothemcoo.adapter262.VehicleNetworking.RotorTelemetry.TYPE,
                (p, context) -> context.client().execute(() -> {
                    var s = STATES.get(p.entityId());
                    if (s != null && s.config != null && p.instanceId().toString().equals(s.config.instanceId())) {
                        s.rotor = p.status();
                        s.rotorTick = clientTick;
                    }
                }));
        ClientPlayNetworking.registerGlobalReceiver(AeroTelemetry.TYPE,
                (p, context) -> context.client().execute(() -> onAeroTelemetry(p)));
        ClientPlayNetworking.registerGlobalReceiver(ProxyConfigPayload.TYPE,
                (payload, context) -> context.client().execute(() -> onConfig(context.client(), payload)));
        ClientPlayNetworking.registerGlobalReceiver(ProxyAppearancePayload.TYPE,
                (payload, context) -> context.client().execute(() -> onAppearance(payload)));
        ClientPlayNetworking.registerGlobalReceiver(dev.flymetothemcoo.adapter262.VehicleNetworking.ProgramState.TYPE,
                (p, context) -> context.client().execute(() -> {
                    var s = STATES.get(p.entityId());
                    if (s != null && s.config != null && p.instanceId().toString().equals(s.config.instanceId())) {
                        s.program = p.program();
                        s.programAnimation.accept(s.program, clientTick + (double) partialTick(context.client()));
                    }
                }));
        ClientPlayNetworking.registerGlobalReceiver(ProxyTelemetryPayload.TYPE,
                (payload, context) -> context.client().execute(() -> onTelemetry(context.client(), payload)));
        ClientPlayNetworking.registerGlobalReceiver(ProxyGroundTelemetryPayload.TYPE,
                (payload, context) -> context.client().execute(() -> onGroundTelemetry(payload)));
        ClientPlayNetworking.registerGlobalReceiver(ProxyGroundConfigPayload.TYPE,
                (payload, context) -> context.client().execute(() -> onGroundConfig(payload)));
        ClientPlayNetworking.registerGlobalReceiver(PilotTelemetryPayload.TYPE,
                (payload, context) -> context.client().execute(() -> onPilotTelemetry(context.client(), payload)));
        ClientPlayNetworking.registerGlobalReceiver(ProxyFlightLimitsPayload.TYPE,
                (payload, context) -> context.client().execute(() -> {
                    ClientProxyState state = STATES.get(payload.entityId());
                    if (state != null && payload.instanceId().equals(state.controlId)) {
                        state.flightLimits = payload;
                    }
                }));
        ClientPlayNetworking.registerGlobalReceiver(ProxyFlightParamsPayload.TYPE,
                (payload, context) -> context.client().execute(() -> onFlightParams(payload)));
        ClientPlayNetworking.registerGlobalReceiver(ProxyAeroParamsPayload.TYPE,
                (payload, context) -> context.client().execute(() -> onAeroParams(payload)));
        ClientPlayNetworking.registerGlobalReceiver(ProxyModelRenderPayload.TYPE,
                (payload, context) -> context.client().execute(() -> onModelRender(payload)));
        ClientPlayNetworking.registerGlobalReceiver(ProxySoundRevPayload.TYPE,
                (payload, context) -> context.client().execute(() -> onSoundRev(payload)));
        ClientPlayNetworking.registerGlobalReceiver(
                dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyRemovePayload.TYPE,
                (payload, context) -> context.client().execute(() -> remove(payload.entityId())));
        ClientTickEvents.START_CLIENT_TICK.register(ClientProxyTickSupport::tickClient);
        ClientTickEvents.END_CLIENT_TICK.register(ClientProxyTickSupport::tickEffects);
        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register((client, level) -> clearLevel());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            clearLevel();
            ClientModelCache.clear(client);
            BBModelLoader.clearMissing();
            VehicleEngineSoundController.stopAll(client);
            DynamicOggSoundEngine.stopAll(client);
            VehicleTrailController.clear();
            VehicleMountSoundController.reset();
        });
    }

    /** Current client tick counter shared by freshness gates, local steering lead and animation. */
    public static int clientTick() {
        return clientTick;
    }

    static int advanceClientTick() {
        return ++clientTick;
    }

    /** Package-private live view for the tick support and effect controllers; never mutated by them. */
    static Map<Integer, ClientProxyState> activeStates() {
        return STATES;
    }

    static void unbindModel(int entityId) {
        MODEL_REGISTRY.unbind(entityId);
    }

    private static float partialTick(Minecraft client) {
        return ClientProxyApiMapper.partialTick(client);
    }

    static void clearLevel() {
        STATES.clear();
        MODEL_REGISTRY.clear();
        VehicleHudState.clear();
        McooFlightSimCompat.reset();
        dev.flymetothemcoo.adapter262.client.compat.GroundControlProviderBridge.reset();
    }

    public static ClientProxyState get(Entity entity) {
        if (entity == null || STATES.isEmpty()) {
            return null;
        }
        Integer id = safeEntityId(entity);
        return id == null ? null : STATES.get(id);
    }

    public static boolean isManagedProxy(Entity entity) {
        if (entity == null || STATES.isEmpty()) {
            return false;
        }
        Integer id = safeEntityId(entity);
        return id != null && STATES.containsKey(id);
    }

    /** True once a managed proxy received its first authoritative position telemetry. */
    public static boolean isPositionManaged(Entity entity) {
        ClientProxyState state = get(entity);
        return state != null && state.posInitialized;
    }

    public static Optional<Identifier> resolveModelId(Entity entity) {
        Integer id = safeEntityId(entity);
        if (id == null) {
            return Optional.empty();
        }
        return MODEL_REGISTRY.resolveModelFile(id,
                        ClientModelCache::modelFileOf,
                        file -> BBModelLoader.isAvailable(ClientModelCache.resolveIdentifier(file)))
                .map(ClientModelCache::resolveIdentifier);
    }

    public static Optional<String> definitionOf(Entity entity) {
        Integer id = safeEntityId(entity);
        return id == null ? Optional.empty() : MODEL_REGISTRY.definitionOf(id);
    }

    /**
     * MC 26.2 throws {@link IllegalStateException} when {@code Entity#getId()} is called during
     * {@code recreateFromPacket -> snapTo -> setOldPosAndRot} before the entity ID is assigned.
     */
    private static Integer safeEntityId(Entity entity) {
        if (entity == null) {
            return null;
        }
        try {
            return entity.getId();
        } catch (IllegalStateException unassigned) {
            return null;
        }
    }

    public static int boundModelCount() {
        return MODEL_REGISTRY.size();
    }

    public static Map<Integer, ProxyModelRegistry.Binding> modelBindingsSnapshot() {
        return MODEL_REGISTRY.snapshot();
    }

    /** Immutable view for the opt-in Phase 3 probe; never used on the render hot path. */
    public static Map<Integer, ClientProxyState> stateSnapshot() {
        return Map.copyOf(STATES);
    }

    public static ClientProxyState currentPilot() {
        return ClientProxyApiMapper.currentPilot();
    }

    public static Optional<VehicleAttitude> currentVehicleAttitude() {
        return ClientProxyApiMapper.currentVehicleAttitude();
    }

    public static Optional<VehicleAttitude> vehicleAttitude(String instanceId) {
        return ClientProxyApiMapper.vehicleAttitude(instanceId);
    }

    public static Optional<VehicleFlightParams> currentVehicleFlightParams() {
        return ClientProxyApiMapper.currentVehicleFlightParams();
    }

    public static Optional<VehicleFlightParams> vehicleFlightParams(String instanceId) {
        return ClientProxyApiMapper.vehicleFlightParams(instanceId);
    }

    public static Optional<GroundVehicleStatus> currentGroundStatus() {
        return ClientProxyApiMapper.currentGroundStatus();
    }

    /**
     * Returns the latest pilot-only four-wheel sample for a proxy entity.
     *
     * <p>Must be called on the client thread. Only the local player who is the first passenger
     * (driver) of that proxy may read the frame; a non-driver passenger never sees stale driving
     * data. Samples older than 6 client ticks, a negative age after a tick reset, or a state whose
     * regular telemetry is no longer live all return empty. The returned frame is immutable.</p>
     *
     * @param entityId proxy entity id that carries the vehicle
     * @return the latest complete sample, or empty when not driving, stale or unknown
     */
    public static Optional<GroundWheelTelemetry> groundWheelTelemetry(int entityId) {
        var player = Minecraft.getInstance().player;
        var state = STATES.get(entityId);
        if (state == null || state.wheelFrame == null || player == null
                || player.getVehicle() == null || player.getVehicle().getId() != entityId
                || player.getVehicle().getFirstPassenger() != player) {
            return Optional.empty();
        }
        int age = clientTick - state.wheelTick;
        if (age < 0 || age > 6 || !state.hasLiveTelemetry()) return Optional.empty();
        return Optional.of(state.wheelFrame);
    }

    public static Optional<GroundVehicleStatus> groundStatus(String instanceId) {
        return ClientProxyApiMapper.groundStatus(instanceId);
    }

    public static Optional<GroundVehicleParams> currentGroundParams() {
        return ClientProxyApiMapper.currentGroundParams();
    }

    public static Optional<GroundVehicleParams> groundParams(String instanceId) {
        return ClientProxyApiMapper.groundParams(instanceId);
    }

    public static Optional<dev.flymetothemcoo.api.VehicleAppearance> currentVehicleAppearance() {
        return ClientProxyApiMapper.currentVehicleAppearance();
    }

    public static Optional<dev.flymetothemcoo.api.VehicleAppearance> vehicleAppearance(
            String instanceId) {
        return ClientProxyApiMapper.vehicleAppearance(instanceId);
    }

    public static Optional<dev.flymetothemcoo.api.RotorStatus> rotorStatus(String id) {
        return ClientProxyApiMapper.rotorStatus(id);
    }

    public static Optional<AeroStatus> currentAeroStatus() {
        return ClientProxyApiMapper.currentAeroStatus();
    }

    public static Optional<AeroStatus> aeroStatus(String id) {
        return ClientProxyApiMapper.aeroStatus(id);
    }

    public static Optional<AeroParams> currentAeroParams() {
        return ClientProxyApiMapper.currentAeroParams();
    }

    public static Optional<AeroParams> aeroParams(String id) {
        return ClientProxyApiMapper.aeroParams(id);
    }

    public static Optional<dev.flymetothemcoo.api.ShipProgram> shipProgram(String id) {
        return ClientProxyApiMapper.shipProgram(id);
    }

    public static Optional<EngineStatus> engineStatus(String id) {
        return ClientProxyApiMapper.engineStatus(id);
    }

    static Optional<GroundVehicleStatus> groundStatusOf(ClientProxyState state, float partialTick) {
        return ClientProxyApiMapper.groundStatusOf(state, partialTick);
    }

    static Optional<GroundVehicleParams> groundParamsOf(ClientProxyState state) {
        return ClientProxyApiMapper.groundParamsOf(state);
    }

    /**
     * Logs near→far / far→near LOD transitions once per change (never per frame). Called by the
     * world renderer with the pack's synced {@code lod_distance}.
     */
    public static void noteLodState(Entity entity, boolean far, double distanceToCameraSq,
                                    float lodDistance) {
        ClientProxyState state = get(entity);
        if (state == null) {
            return;
        }
        Boolean previous = state.lastLodFar;
        if (previous != null && previous == far) {
            return;
        }
        state.lastLodFar = far;
        LOGGER.info("[lod] entityId={} def={} far={} distance={} threshold={}",
                entity.getId(), MODEL_REGISTRY.definitionOf(entity.getId()).orElse("?"), far,
                String.format(java.util.Locale.ROOT, "%.2f", Math.sqrt(distanceToCameraSq)),
                String.format(java.util.Locale.ROOT, "%.2f", lodDistance));
    }

    static void remove(int entityId) {
        ClientProxyState removed = STATES.remove(entityId);
        if (removed != null) {
            VehicleHudState.clearInstance(entityId, removed.controlId);
        }
        MODEL_REGISTRY.unbind(entityId);
        VehicleEngineSoundController.stopEntity(entityId);
    }

    static void onConfig(Minecraft client, ProxyConfigPayload payload) {
        ClientProxyState state = STATES.computeIfAbsent(payload.entityId(), id -> new ClientProxyState());
        if (state.config != null && !state.config.instanceId().equals(payload.instanceId())) {
            VehicleHudState.clearInstance(payload.entityId(), state.controlId);
            state = new ClientProxyState();
            STATES.put(payload.entityId(), state);
        }
        ClientProxyPacketApplier.applyConfig(state, payload);
        MODEL_REGISTRY.bind(payload.entityId(), payload.definitionId(), payload.modelFile());
        if (client != null && client.level != null) {
            Entity entity = client.level.getEntity(payload.entityId());
            if (entity != null) {
                ClientProxyPacketApplier.applyConfigToEntity(entity, payload);
            }
        }
    }

    private static void onPilotTelemetry(Minecraft client, PilotTelemetryPayload frame) {
        ProxyTelemetryPayload pose = frame.telemetry();
        ClientProxyState state = STATES.get(pose.entityId());
        if (state == null || !frame.instanceId().equals(state.controlId)
                || pose.serverTick() < state.poseBuffer.latestServerTick()) {
            return;
        }
        onTelemetry(client, pose);
        if (state == currentPilot()) {
            T5TrafficProbe.onHudReceived();
            VehicleHudState.acceptPilot(state, frame);
        }
    }

    static void onTelemetry(Minecraft client, ProxyTelemetryPayload payload) {
        T5TrafficProbe.onTelemetryReceived();
        ClientProxyState state = STATES.computeIfAbsent(payload.entityId(), id -> new ClientProxyState());
        ClientProxyPacketApplier.applyTelemetry(state, payload);
    }

    static void onGroundTelemetry(ProxyGroundTelemetryPayload payload) {
        ClientProxyState state = STATES.get(payload.entityId());
        if (state != null) {
            ClientProxyPacketApplier.applyGroundTelemetry(state, payload);
        }
    }

    /** Fixed-wing aero snapshot or the explicit clear frame; instance-matched like rotor status. */
    static void onAeroTelemetry(AeroTelemetry payload) {
        ClientProxyState state = STATES.get(payload.entityId());
        if (state != null && state.config != null
                && payload.instanceId().toString().equals(state.config.instanceId())) {
            ClientProxyPacketApplier.applyAeroTelemetry(state, payload.status());
        }
    }

    private static void onFlightParams(ProxyFlightParamsPayload payload) {
        ClientProxyState state = STATES.computeIfAbsent(payload.entityId(),
                id -> new ClientProxyState());
        state.flightParams = payload;
    }

    /** Static aero envelope or the explicit clear frame; a {@code null} params clears it. */
    static void onAeroParams(ProxyAeroParamsPayload payload) {
        ClientProxyState state = STATES.computeIfAbsent(payload.entityId(),
                id -> new ClientProxyState());
        applyAeroParams(state, payload);
    }

    /** Pure apply seam: the receiver and unit tests share the exact cache semantics. */
    static void applyAeroParams(ClientProxyState state, ProxyAeroParamsPayload payload) {
        if (state == null) {
            return;
        }
        state.aeroParams = payload == null ? null : payload.params();
    }

    /** Optional GROUND-only envelope; AIR vehicles never receive this channel. */
    private static void onGroundConfig(ProxyGroundConfigPayload payload) {
        ClientProxyState state = STATES.computeIfAbsent(payload.entityId(),
                id -> new ClientProxyState());
        state.groundConfig = payload;
        // A definition/config switch starts a new heave timeline instead of replaying the old one.
        state.visualSuspension.reset();
    }

    private static void onModelRender(ProxyModelRenderPayload payload) {
        ClientProxyState state = STATES.computeIfAbsent(payload.entityId(),
                id -> new ClientProxyState());
        state.modelRender = payload;
    }

    private static void onSoundRev(ProxySoundRevPayload payload) {
        ClientProxyState state = STATES.computeIfAbsent(payload.entityId(),
                id -> new ClientProxyState());
        state.revConfig = payload;
    }

    /** Authoritative appearance snapshot; applied at tracking start and on every hot toggle. */
    private static void onAppearance(ProxyAppearancePayload payload) {
        ClientProxyState state = STATES.computeIfAbsent(payload.entityId(),
                id -> new ClientProxyState());
        state.appearance = payload.appearance();
        state.ownerId = payload.ownerId();
    }

    static void applyConfig(ClientProxyState state, ProxyConfigPayload payload) {
        ClientProxyPacketApplier.applyConfig(state, payload);
    }

    static void applyTelemetry(ClientProxyState state, ProxyTelemetryPayload payload) {
        ClientProxyPacketApplier.applyTelemetry(state, payload);
    }

    static void applyGroundTelemetry(ClientProxyState state, ProxyGroundTelemetryPayload payload) {
        ClientProxyPacketApplier.applyGroundTelemetry(state, payload);
    }

    static void syncPose(ClientProxyState state) {
        ClientProxyPacketApplier.syncPose(state);
    }

    static void snapActuatorProgress(ClientProxyState state) {
        ClientProxyPacketApplier.snapActuatorProgress(state);
    }

    static void tickActuatorProgress(ClientProxyState state) {
        ClientProxyPacketApplier.tickActuatorProgress(state);
    }

    public static final class ClientProxyState {
        public ProxyConfigPayload config;
        public WingWake wingWake;
        public VehicleAppearance appearance = VehicleAppearance.DEFAULT;
        public UUID ownerId;
        /** AIR-only performance smoke ribbon state; null for GROUND vehicles. */
        public dev.flymetothemcoo.adapter262.client.render.VehicleSmokeTrail smokeTrail;
        public boolean hasTelemetry;
        public UUID controlId;
        int telemetryTick;

        /**
         * Local preference gate for custom lights/underglow/smoke. When the player opts into
         * hiding other players' customization, their own vehicle stays fully visible.
         */
        public boolean shouldRenderCustomLights(Minecraft client) {
            if (!ClientSettings.get().hideOtherCustomLights()) {
                return true;
            }
            return client != null && client.player != null && ownerId != null
                    && ownerId.equals(client.player.getUUID());
        }

        /** Allow jitter in the 10 Hz feed, never fly indefinitely on a frozen pose. */
        public boolean hasLiveTelemetry() {
            return controlId != null && hasTelemetry && clientTick - telemetryTick <= 10;
        }

        /** Ground telemetry shares the same jitter window but has its own 10 Hz arrival counter. */
        public boolean hasLiveGroundTelemetry() {
            return hasGroundTelemetry && clientTick - groundTelemetryTick <= 10;
        }

        public boolean hasLiveProfile() {
            return hasLiveTelemetry() && flightParams != null && !flightParams.flightProfile().isBlank();
        }
        public int missingTicks;
        /** Last logged LOD side; null until the first render. */
        public Boolean lastLodFar;

        /** Authoritative server-tick pose timeline with jitter-tolerant replay scheduling. */
        public final VehiclePoseBuffer poseBuffer = new VehiclePoseBuffer();

        /** Mirrors {@link #poseBuffer}; set true on the first telemetry packet. */
        public boolean posInitialized;
        public double posX;
        public double posY;
        public double posZ;
        public double prevPosX;
        public double prevPosY;
        public double prevPosZ;

        public float yaw;
        public float prevYaw;
        public float pitch;
        public float prevPitch;
        public float roll;
        public float prevRoll;

        public float enginePower;
        public float engineTarget;
        /** Previous-tick smoothed power; drives the authentic spin-up volume swell. */
        public float prevEnginePower;
        /** Decaying turbo-spin swell; increases only while power rises. */
        public float engineSpinUpStrength;
        /** Accumulator that turns throttle into IA's pleasant 4-5 pulse-per-second rhythm. */
        public float engineSoundTimer;
        /** True after the startup cue fired; reset once the target drops back to idle. */
        public boolean wasEngineActive;
        /** Latch that keeps a ground engine running between throttle taps (P6-4). */
        public final GroundEngineSoundState groundEngineSound = new GroundEngineSoundState();
        public float targetPressingX;
        public float targetPressingY;
        public float targetPressingZ;
        dev.flymetothemcoo.api.RotorStatus rotor;
        int rotorTick;
        /** Latest fixed-wing aero snapshot; {@code null} after the explicit clear frame. */
        public dev.flymetothemcoo.api.AeroStatus aero;
        int aeroTick;
        private GroundWheelTelemetry wheelFrame;
        private int wheelTick;
        public dev.flymetothemcoo.api.RotorStatus liveRotor() {
            return rotor != null && hasLiveTelemetry() && clientTick - rotorTick <= 10
                    && "HELICOPTER".equals(ClientProxyApiMapper.flightProfileOf(this)) ? rotor : null;
        }
        /**
         * Fresh fixed-wing snapshot for the public API and instruments, independent of whether the
         * wing is currently airborne ({@code aeroActive} may be false while taxiing).
         */
        public dev.flymetothemcoo.api.AeroStatus liveAeroStatus() {
            return aero != null && hasLiveTelemetry() && clientTick - aeroTick <= 10
                    && dev.flymetothemcoo.core.VehicleDefinition.FLIGHT_PROFILE_AIRPLANE
                    .equals(ClientProxyApiMapper.flightProfileOf(this)) ? aero : null;
        }
        /** Fresh snapshot that is also in the airborne simcade phase; used by HUD and wing wakes. */
        public dev.flymetothemcoo.api.AeroStatus liveAeroFlightStatus() {
            var snapshot = liveAeroStatus();
            return snapshot != null && snapshot.aeroActive() ? snapshot : null;
        }
        public dev.flymetothemcoo.api.ShipProgram program = dev.flymetothemcoo.api.ShipProgram.IDLE;
        private final ShipProgramAnimation programAnimation = new ShipProgramAnimation();
        public float programProgress(float partialTick) {
            return programAnimation.sample(clientTick + (double) partialTick);
        }
        public dev.flymetothemcoo.api.ShipProgram shipProgram() {
            return "SPACESHIP".equals(ClientProxyApiMapper.flightProfileOf(this))
                    ? program.resolved(onGround) : dev.flymetothemcoo.api.ShipProgram.IDLE;
        }
        public float vx;
        public float vy;
        public float vz;
        public boolean onGround = true;
        public boolean afterburner;
        public boolean lowFuelAlert;
        public boolean lowHealthAlert;
        public boolean flightSimulator;
        public int actuatorFlags;
        /** Latest ground state flags; false/true defaults match an unloaded ground vehicle. */
        public boolean hasGroundTelemetry;
        /** Client tick of the latest ground telemetry frame, for the 10-tick freshness gate. */
        public int groundTelemetryTick;
        public boolean groundBraking;
        public boolean groundHandbraking;
        public boolean groundReversing;
        public boolean groundDrifting;
        public boolean groundOnGround = true;
        /** Server-authoritative launch-control charge 0..1 (P6-7 batch 13). */
        public float groundLaunchCharge;
        /** API 1.3 ground provider's rev request for the current client tick. */
        public boolean groundProviderRevving;
        /** Latest forward throttle actually sent for this ground vehicle (native or provider). */
        public float localThrottle;
        /**
         * Latest steering request the local player sent for this proxy. Purely a visual
         * feed-forward channel: it is never networked back and never touches authority.
         */
        public float localGroundSteer;
        /** Client tick of the last {@link #localGroundSteer} write; stale after one tick. */
        public int localGroundSteerTick = -1000;
        /** Purely visual local rack position, sampled by the renderer for the local driver. */
        public float visualLocalSteer;
        public float prevVisualLocalSteer;
        /** True while this proxy is the local player's own ground vehicle. */
        public boolean localDriverActive;
        /** Automatic sports-car rev scheduler (launch / kickdown / drift exit / mid-range). */
        public final dev.flymetothemcoo.core.ia.GroundAutoRevLogic autoRev =
                new dev.flymetothemcoo.core.ia.GroundAutoRevLogic();
        /** Automatic turn/hazard signal bits (P6-8 batch 14). */
        public boolean groundTurnLeft;
        public boolean groundTurnRight;
        public boolean groundHazard;
        /** Continuous 10 Hz ground channels with wheel-spin angular extrapolation. */
        public final GroundTelemetrySmoother groundTelemetry = new GroundTelemetrySmoother();
        /** P6-14: purely visual heave absorber; never writes the authoritative entity pose. */
        public final GroundVisualSuspension visualSuspension = new GroundVisualSuspension();
        /** Read-only flight parameters synchronized by {@code proxy_flight_params}. */
        public ProxyFlightParamsPayload flightParams;
        /** Static fixed-wing envelope synchronized by {@code proxy_aero_params}; null clears. */
        public AeroParams aeroParams;
        /** Read-only ground envelope synchronized by {@code proxy_ground_config} (GROUND only). */
        public ProxyGroundConfigPayload groundConfig;
        /** Orientation/animation overrides; defaults keep legacy packs untouched. */
        public ProxyModelRenderPayload modelRender = ProxyModelRenderPayload.DEFAULT;
        /** Optional Space throttle-blip (P6-5 batch 11); empty disables it per pack. */
        public ProxySoundRevPayload revConfig = ProxySoundRevPayload.NONE;
        /** Tap/hold rev state machine (P6-7 batch 13); one per tracked vehicle. */
        public final dev.flymetothemcoo.core.ia.GroundRevTrigger revTrigger =
                new dev.flymetothemcoo.core.ia.GroundRevTrigger();
        ProxyFlightLimitsPayload flightLimits;
        /** Parsed actuator/render declarations; rebuilt only when a new config payload arrives. */
        public ActuatorConfig actuatorConfig = ActuatorConfig.NONE;
        public RenderConfig renderConfig = RenderConfig.DEFAULT;

        public boolean actuatorInitialized;
        public final float[] doorProgress = new float[ActuatorFlags.DOOR_COUNT];
        public final float[] prevDoorProgress = new float[ActuatorFlags.DOOR_COUNT];
        /** 0 = none, {@link DoorAnimator#OPENING}/{@link DoorAnimator#CLOSING} for audio. */
        public final int[] doorSoundEvents = new int[ActuatorFlags.DOOR_COUNT];
        public final LandingGearAnimator.State gearAnimation = new LandingGearAnimator.State();
        public float prevGearProgress;
        public float prevHatchProgress;
        public boolean gearMoving;

        /** Terrain/near-ground context for taxi and landing lights. */
        public final ClientLightState lightState = new ClientLightState();

        /** First authoritative sample seeds feedback without showing a bogus toggle message. */
        public boolean actuatorFeedbackInitialized;
        public int lastFeedbackFlags;

        public boolean isDoorOpen(int index) {
            return ActuatorFlags.isDoorOpen(actuatorFlags, index);
        }

        public boolean lightsOn() {
            return ActuatorFlags.lightsOn(actuatorFlags);
        }

        public boolean gearDeployed() {
            return ActuatorFlags.gearDeployed(actuatorFlags);
        }

        public final InterpolatedFloat engineRotation = new InterpolatedFloat(5.0f);
        public final InterpolatedFloat pressingInterpolatedX = new InterpolatedFloat(6.0f);
        public final InterpolatedFloat pressingInterpolatedY = new InterpolatedFloat(6.0f);
        public final InterpolatedFloat pressingInterpolatedZ = new InterpolatedFloat(6.0f);

        public float yaw(float partialTicks) {
            var pose = blendNearPole(partialTicks);
            if (pose != null) return pose.yaw();
            return Mth.wrapDegrees(Mth.rotLerp(partialTicks, prevYaw, yaw));
        }

        public float pitch(float partialTicks) {
            var pose = blendNearPole(partialTicks);
            if (pose != null) return pose.pitch();
            return Mth.wrapDegrees(Mth.rotLerp(partialTicks, prevPitch, pitch));
        }

        public float roll(float partialTicks) {
            var pose = blendNearPole(partialTicks);
            if (pose != null) return pose.roll();
            // Shortest arc, matching the replay buffer: a bank crossing +-180 degrees must not
            // spin 360 degrees through zero between two ticks.
            return Mth.wrapDegrees(Mth.rotLerp(partialTicks, prevRoll, roll));
        }

        private AircraftAttitude.Angles blendNearPole(float t) {
            return AircraftAttitude.nearEulerPole(prevYaw, prevPitch, prevRoll, yaw, pitch, roll)
                    ? AircraftAttitude.blend(prevYaw, prevPitch, prevRoll, yaw, pitch, roll, t) : null;
        }

        public double posX(float partialTicks) {
            return Mth.lerp(partialTicks, prevPosX, posX);
        }

        public double posY(float partialTicks) {
            return Mth.lerp(partialTicks, prevPosY, posY);
        }

        public double posZ(float partialTicks) {
            return Mth.lerp(partialTicks, prevPosZ, posZ);
        }

        /**
         * P6-14: rendered/camera heave offset. AIR vehicles, missing telemetry and the first
         * ground frame return zero, so a flying model or a player standing near a proxy is never
         * affected and flat ground renders exactly on the authoritative feet.
         */
        public float visualSuspensionOffset(float partialTick) {
            if (config == null || config.airplane() || !hasGroundTelemetry
                    || !groundTelemetry.isInitialized()) {
                return 0f;
            }
            return visualSuspension.offset(partialTick);
        }

        /** Profile personality for the visual absorber; missing config uses the STREET fallback. */
        GroundProfile groundVisualProfile() {
            if (groundConfig == null) {
                return GroundProfile.STREET;
            }
            return switch (groundConfig.groundProfile()) {
                case "OFFROAD" -> GroundProfile.OFFROAD;
                case "RACE" -> GroundProfile.RACE;
                default -> GroundProfile.STREET;
            };
        }
    }
}
