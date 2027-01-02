package dev.flymetothemcoo.adapter262.client;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.flymetothemcoo.adapter262.VehicleNetworking;
import dev.flymetothemcoo.adapter262.client.camera.CameraPolicyResolver;
import dev.flymetothemcoo.adapter262.client.camera.MouseFlight;
import dev.flymetothemcoo.adapter262.client.compat.McooFlightSimCompat;
import dev.flymetothemcoo.adapter262.client.config.ClientSettings;
import dev.flymetothemcoo.adapter262.client.gui.preview.ModelPreviewPipRenderer;
import dev.flymetothemcoo.adapter262.client.hiore.HiOreSupport;
import dev.flymetothemcoo.adapter262.client.hud.VehicleHud;
import dev.flymetothemcoo.adapter262.client.hud.VehicleHudState;
import dev.flymetothemcoo.adapter262.client.input.ClientActuatorController;
import dev.flymetothemcoo.adapter262.client.input.VehicleDismountController;
import dev.flymetothemcoo.adapter262.client.input.VehicleInputSender;
import dev.flymetothemcoo.adapter262.client.input.VehicleKeyBindings;
import dev.flymetothemcoo.adapter262.client.net.ClientGuiState;
import dev.flymetothemcoo.adapter262.client.net.ClientHandshake;
import dev.flymetothemcoo.adapter262.client.net.ClientLegacyPayloads;
import dev.flymetothemcoo.adapter262.client.net.T5TrafficProbe;
import dev.flymetothemcoo.adapter262.client.render.ProxyModelRenderer;
import dev.flymetothemcoo.adapter262.client.render.VehicleLightRenderer;
import dev.flymetothemcoo.adapter262.client.state.ClientAudioReloadListener;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry;
import dev.flymetothemcoo.adapter262.proxy.ProxyClientHooks;
import dev.flymetothemcoo.api.CameraFollowOptions;
import dev.flymetothemcoo.api.CameraOverrideHandle;
import dev.flymetothemcoo.api.AeroParams;
import dev.flymetothemcoo.api.AeroStatus;
import dev.flymetothemcoo.api.FlightControlCapabilities;
import dev.flymetothemcoo.api.FlyMeApi;
import dev.flymetothemcoo.api.GroundVehicleParams;
import dev.flymetothemcoo.api.GroundVehicleStatus;
import dev.flymetothemcoo.api.GroundWheelTelemetry;
import dev.flymetothemcoo.api.VehicleAttitude;
import dev.flymetothemcoo.api.VehicleFlightParams;
import dev.flymetothemcoo.api.VehicleStatus;
import dev.flymetothemcoo.api.internal.ClientQueryBackend;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import java.util.Optional;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.PictureInPictureRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.HappyGhastRenderer;
import net.minecraft.client.renderer.entity.MinecartRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.entity.EntityTypes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Client entrypoint: renderer replacement, IA camera/MouseFlight, HUD, and HiOre-backed Garage.
 * Production launches register no development listeners or demo screens.
 */
public final class FlyMeToTheMcooClient implements ClientModInitializer {
    /**
     * Root of the client-only command tree. It must stay distinct from
     * {@link FlyMeToTheMcoo#MOD_ID}: registering a client-side root with the same literal as the
     * server administration root makes Brigadier resolve it locally and reject every server
     * subcommand before it reaches the network.
     */
    public static final String CLIENT_COMMAND_ROOT = "fmtm";

    private static final Logger LOGGER = LoggerFactory.getLogger(FlyMeToTheMcoo.MOD_ID + "/client");

    @Override
    public void onInitializeClient() {
        ClientSettings.load();
        ClientLegacyPayloads.register();
        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(
                Identifier.fromNamespaceAndPath(FlyMeToTheMcoo.MOD_ID, "client_audio_reset"),
                new ClientAudioReloadListener());
        VehicleKeyBindings.init();
        VehicleLightRenderer.init();
        EntityRenderers.register(EntityTypes.HAPPY_GHAST, context ->
                new ProxyModelRenderer<>(context, new HappyGhastRenderer(context)));
        EntityRenderers.register(EntityTypes.MINECART, context ->
                new ProxyModelRenderer<>(context, new MinecartRenderer(context, ModelLayers.MINECART)));

        if (HiOreSupport.isAvailable()) {
            PictureInPictureRendererRegistry.register(context -> new ModelPreviewPipRenderer());
            HiOreSupport.registerModSwitcher();
        }

        MouseFlight.init();
        ProxyClientHooks.setManagedProxyPredicate(ClientProxyStateRegistry::isManagedProxy);
        ProxyClientHooks.setSuppressSeatYawRotation((proxy, passenger) ->
                passenger.level().isClientSide()
                        && passenger == Minecraft.getInstance().player
                        && CameraPolicyResolver.suppressSeatYaw(proxy));

        ClientProxyStateRegistry.register();
        FlyMeApi.bindClientQueryBackend(new ClientQueryBridge());
        ClientPlayNetworking.registerGlobalReceiver(VehicleNetworking.ShipThrottleCut.TYPE,
                (payload, context) -> context.client().execute(() ->
                        dev.flymetothemcoo.adapter262.client.compat.McooFlightSimCompat.cutShipThrottle(
                                payload.instanceId().toString(),payload.forward())));
        ClientPlayNetworking.registerGlobalReceiver(VehicleNetworking.HudPayload.TYPE,
                (payload, context) -> context.client().execute(() -> {
                    T5TrafficProbe.onHudReceived();
                    VehicleHudState.accept(payload);
                }));
        HudElementRegistry.addLast(
                Identifier.fromNamespaceAndPath(FlyMeToTheMcoo.MOD_ID, "vehicle_hud"),
                new VehicleHud());
        ClientTickEvents.END_CLIENT_TICK.register(MouseFlight::tick);
        ClientTickEvents.END_CLIENT_TICK.register(VehicleKeyBindings::tick);
        ClientTickEvents.END_CLIENT_TICK.register(ClientActuatorController::tick);
        ClientTickEvents.END_CLIENT_TICK.register(VehicleDismountController::tick);
        ClientTickEvents.END_CLIENT_TICK.register(VehicleInputSender::tick);
        ClientActuatorController.register();
        if (T5TrafficProbe.enabled()) {
            ClientTickEvents.END_CLIENT_TICK.register(T5TrafficProbe::tick);
        }
        ClientGuiState.register();

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            var root = ClientCommands.literal(CLIENT_COMMAND_ROOT)
                    .then(ClientCommands.literal("garage").executes(context ->
                            HiOreSupport.openGarageFromCommand(Minecraft.getInstance())))
                    .then(ClientCommands.literal("unlockall").executes(context ->
                            forwardAdminCommand("unlockall")))
                    .then(ClientCommands.literal("restore").executes(context ->
                            forwardAdminCommand("restore")))
                    .then(ClientCommands.literal("mouseflight")
                            .executes(context -> setMouseFlight("toggle"))
                            .then(ClientCommands.argument("mode", StringArgumentType.word())
                                    .executes(context -> setMouseFlight(
                                            StringArgumentType.getString(context, "mode")))))
                    .then(ClientCommands.literal("hud")
                            .then(ClientCommands.literal("reset").executes(context -> setHudOffset(0, 0)))
                            .then(ClientCommands.literal("offset")
                                    .then(ClientCommands.argument("x", IntegerArgumentType.integer(0, ClientSettings.HUD_OFFSET_LIMIT))
                                            .then(ClientCommands.argument("y", IntegerArgumentType.integer(0, ClientSettings.HUD_OFFSET_LIMIT))
                                                    .executes(context -> setHudOffset(
                                                            IntegerArgumentType.getInteger(context, "x"),
                                                            IntegerArgumentType.getInteger(context, "y"))))))
                            .then(ClientCommands.literal("topleft").executes(context ->
                                    setHudCorner(VehicleHudState.Corner.TOP_LEFT)))
                            .then(ClientCommands.literal("topright").executes(context ->
                                    setHudCorner(VehicleHudState.Corner.TOP_RIGHT)))
                            .then(ClientCommands.literal("bottomleft").executes(context ->
                                    setHudCorner(VehicleHudState.Corner.BOTTOM_LEFT)))
                            .then(ClientCommands.literal("bottomright").executes(context ->
                                    setHudCorner(VehicleHudState.Corner.BOTTOM_RIGHT)))
                            .then(ClientCommands.literal("off").executes(context ->
                                    setHudCorner(VehicleHudState.Corner.OFF))));
            dispatcher.register(root);
        });

        if (!HiOreSupport.isAvailable()) {
            LOGGER.warn("HiOre not detected: Garage/3D preview GUI disabled; driving, HUD and world "
                    + "vehicle rendering remain active.");
        }
        LOGGER.info("Fly Me to the Mcoo client initialized (IA camera/MouseFlight + BBModel).");
    }

    private static int forwardAdminCommand(String command) {
        var connection = Minecraft.getInstance().getConnection();
        if (connection == null) {
            return 0;
        }
        // Send the fixed server command through the vanilla command channel. The server's
        // /flymetothemcoo dispatcher owns the OP check and all SavedData mutations.
        connection.sendCommand(FlyMeToTheMcoo.MOD_ID + " " + command);
        return 1;
    }

    private static int setHudOffset(int x, int y) {
        ClientSettings.get().setHudOffset(x, y);
        return 1;
    }

    private static int setHudCorner(VehicleHudState.Corner corner) {
        ClientSettings settings = ClientSettings.get();
        if (corner != VehicleHudState.Corner.OFF) {
            settings.setHudCorner(corner);
        }
        boolean enabled = corner != VehicleHudState.Corner.OFF;
        if (settings.hudEnabled() != enabled) settings.setHudEnabled(enabled);
        return 1;
    }

    private static int setMouseFlight(String mode) {
        Minecraft client = Minecraft.getInstance();
        boolean next = switch (mode) {
            case "on" -> true;
            case "off" -> false;
            default -> !MouseFlight.isRequested();
        };
        MouseFlight.forceSetEnabled(client, next);
        if (client.player != null) {
            client.player.sendOverlayMessage(Component.literal(
                    "MouseFlight -> " + (MouseFlight.isRequested() ? "ON" : "OFF")));
        }
        LOGGER.info("[mouseflight] enabled={} targetYaw={} targetPitch={}",
                MouseFlight.isEnabled(), MouseFlight.targetYaw(), MouseFlight.targetPitch());
        return 1;
    }

    /**
     * Bridges the public, Minecraft-free {@link FlyMeApi} read-only queries to the client mirror.
     * The registry clears its tracked states on disconnect, so queries naturally become empty.
     */
    private static final class ClientQueryBridge implements ClientQueryBackend {
        @Override public boolean aeroAvailable() {
            return ClientHandshake.aeroTelemetryNegotiated();
        }
        @Override public Optional<AeroStatus> currentAeroStatus() {
            return ClientProxyStateRegistry.currentAeroStatus();
        }
        @Override public Optional<AeroStatus> aeroStatus(String instanceId) {
            return ClientProxyStateRegistry.aeroStatus(instanceId);
        }
        @Override public Optional<AeroParams> currentAeroParams() {
            return ClientProxyStateRegistry.currentAeroParams();
        }
        @Override public Optional<AeroParams> aeroParams(String instanceId) {
            return ClientProxyStateRegistry.aeroParams(instanceId);
        }
        @Override public boolean shipCoastAvailable() {
            return Minecraft.getInstance().getConnection() != null
                    && ClientPlayNetworking.canSend(VehicleNetworking.ShipCoastPayload.TYPE);
        }
        @Override public boolean collectiveAvailable() {
            return Minecraft.getInstance().getConnection() != null && ClientPlayNetworking.canSend(VehicleNetworking.CollectiveControl.TYPE);
        }
        @Override public Optional<dev.flymetothemcoo.api.RotorStatus> rotorStatus(String id) {
            return ClientProxyStateRegistry.rotorStatus(id);
        }
        @Override public Optional<dev.flymetothemcoo.api.ShipProgram> shipProgram(String id) {
            return ClientProxyStateRegistry.shipProgram(id);
        }
        @Override public Optional<dev.flymetothemcoo.api.EngineStatus> engineStatus(String id) {
            return ClientProxyStateRegistry.engineStatus(id);
        }
        @Override
        public Optional<VehicleStatus> currentVehicleStatus() {
            return VehicleHudState.currentStatus();
        }

        @Override
        public void setVehicleHudPanelVisible(boolean visible) {
            VehicleHudState.setPanelVisible(visible);
        }

        @Override
        public Optional<FlightControlCapabilities> currentControlCapabilities() {
            return VehicleInputSender.currentCapabilities(Minecraft.getInstance());
        }

        @Override
        public Optional<CameraOverrideHandle> requestCameraOverride(
                String ownerId, String instanceId, CameraFollowOptions options) {
            Optional<CameraOverrideHandle> flight =
                    McooFlightSimCompat.requestCameraOverride(ownerId, instanceId, options);
            return flight.isPresent() ? flight
                    : McooFlightSimCompat.requestGroundCameraOverride(ownerId, instanceId, options);
        }

        @Override
        public Optional<GroundVehicleStatus> currentGroundStatus() {
            return ClientProxyStateRegistry.currentGroundStatus();
        }

        @Override
        public Optional<GroundVehicleStatus> groundStatus(String instanceId) {
            return ClientProxyStateRegistry.groundStatus(instanceId);
        }

        @Override
        public Optional<GroundWheelTelemetry> groundWheelTelemetry(int entityId) {
            return ClientProxyStateRegistry.groundWheelTelemetry(entityId);
        }

        @Override
        public Optional<GroundVehicleParams> currentGroundParams() {
            return ClientProxyStateRegistry.currentGroundParams();
        }

        @Override
        public Optional<GroundVehicleParams> groundParams(String instanceId) {
            return ClientProxyStateRegistry.groundParams(instanceId);
        }

        @Override
        public Optional<dev.flymetothemcoo.api.VehicleAppearance> currentVehicleAppearance() {
            return ClientProxyStateRegistry.currentVehicleAppearance();
        }

        @Override
        public Optional<dev.flymetothemcoo.api.VehicleAppearance> vehicleAppearance(
                String instanceId) {
            return ClientProxyStateRegistry.vehicleAppearance(instanceId);
        }

        @Override
        public boolean otherCustomLightsHidden() {
            return ClientSettings.get().hideOtherCustomLights();
        }

        @Override
        public boolean toggleCurrentAmbientLight() {
            return VehicleInputSender.toggleCurrentAmbientLight(Minecraft.getInstance());
        }

        @Override
        public boolean toggleCurrentSmokeTrail() {
            return VehicleInputSender.toggleCurrentSmokeTrail(Minecraft.getInstance());
        }

        @Override
        public Optional<VehicleAttitude> currentVehicleAttitude() {
            return ClientProxyStateRegistry.currentVehicleAttitude();
        }

        @Override
        public Optional<VehicleAttitude> vehicleAttitude(String instanceId) {
            return ClientProxyStateRegistry.vehicleAttitude(instanceId);
        }

        @Override
        public Optional<VehicleFlightParams> currentVehicleFlightParams() {
            return ClientProxyStateRegistry.currentVehicleFlightParams();
        }

        @Override
        public Optional<VehicleFlightParams> vehicleFlightParams(String instanceId) {
            return ClientProxyStateRegistry.vehicleFlightParams(instanceId);
        }
    }
}
