package dev.flymetothemcoo.adapter262.client.input;

import dev.flymetothemcoo.adapter262.VehicleNetworking.ActuatorActionPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.HornPayload;
import dev.flymetothemcoo.adapter262.client.net.ClientHandshake;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry.ClientProxyState;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol;
import dev.flymetothemcoo.core.actuator.ActuatorFlags;
import dev.flymetothemcoo.core.actuator.DoorRaycast;
import dev.flymetothemcoo.core.input.GroundControlMapper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;

/**
 * Client half of the actuator system: rebindable light/gear shortcuts, authoritative state
 * feedback, and door aiming.
 *
 * <p>Nothing here changes server state directly. Shortcuts and door hits send a request; the
 * server validates owner, riding state, reach and replay before broadcasting the resulting flags,
 * which then drive both the animation and the one-shot overlay message.</p>
 */
public final class ClientActuatorController {
    private static int requestSequence = (int) (System.nanoTime() & 0x3FFFFFFF);

    private ClientActuatorController() {
    }

    public static void register() {
        UseEntityCallback.EVENT.register(ClientActuatorController::onUseEntity);
    }

    public static void tick(Minecraft client) {
        LocalPlayer player = client.player;
        boolean accepts = client.gui.screen() == null && client.isWindowActive();
        while (VehicleKeyBindings.TOGGLE_LIGHTS_KEY.consumeClick()) {
            if (accepts && player != null) {
                toggleLights(player);
            }
        }
        while (VehicleKeyBindings.TOGGLE_LANDING_GEAR_KEY.consumeClick()) {
            if (!accepts || player == null) {
                continue;
            }
            ClientProxyState state = ridingState(player);
            if (GroundControlMapper.hornInsteadOfGear(state != null && !state.config.airplane())) {
                // Ground vehicles repurpose G as the horn; the landing-gear request must never
                // fire for a pack that has no landing gear anyway.
                sendHorn(state);
            } else {
                toggleLandingGear(player);
            }
        }
        // Drain even off-vehicle so a click cannot carry over into a later mount.
        while (VehicleKeyBindings.TOGGLE_AFTERBURNER_KEY.consumeClick()) {
            if (player == null || !VehicleKeyBindings.acceptsPilotInput(client)
                    || (ClientHandshake.features() & VehicleProtocol.FEATURE_AFTERBURNER_KEY) == 0) continue;
            ClientProxyState state = ridingState(player);
            if (state != null && player.getUUID().equals(state.ownerId)) {
                send(state, ActuatorActionPayload.ACTION_TOGGLE_AFTERBURNER, -1);
            }
        }
        if (player != null) {
            updateFeedback(player);
        }
    }

    private static void sendHorn(ClientProxyState state) {
        if (state == null || !ClientHandshake.isOperational()
                || !ClientPlayNetworking.canSend(HornPayload.TYPE)) {
            return;
        }
        ClientPlayNetworking.send(new HornPayload(nextRequestId()));
    }

    private static void toggleLights(LocalPlayer player) {
        ClientProxyState state = ridingState(player);
        if (state == null || !state.actuatorConfig.lights().enabled()) {
            return;
        }
        send(state, ActuatorActionPayload.ACTION_TOGGLE_LIGHTS, -1);
    }

    private static void toggleLandingGear(LocalPlayer player) {
        ClientProxyState state = ridingState(player);
        if (state == null || !state.actuatorConfig.landingGear().enabled()) {
            return;
        }
        send(state, ActuatorActionPayload.ACTION_TOGGLE_GEAR, -1);
    }

    private static ClientProxyState ridingState(LocalPlayer player) {
        Entity vehicle = player.getVehicle();
        if (vehicle == null) {
            return null;
        }
        ClientProxyState state = ClientProxyStateRegistry.get(vehicle);
        return state == null || state.config == null ? null : state;
    }

    private static void updateFeedback(LocalPlayer player) {
        Entity vehicle = player.getVehicle();
        if (vehicle == null) {
            return;
        }
        ClientProxyState state = ClientProxyStateRegistry.get(vehicle);
        if (state == null || !state.hasTelemetry) {
            return;
        }
        if (!state.actuatorFeedbackInitialized) {
            state.actuatorFeedbackInitialized = true;
            state.lastFeedbackFlags = state.actuatorFlags;
            return;
        }
        int changed = state.actuatorFlags ^ state.lastFeedbackFlags;
        if (changed == 0) {
            return;
        }
        state.lastFeedbackFlags = state.actuatorFlags;
        if ((changed & ActuatorFlags.LIGHTS_BIT) != 0) {
            player.sendOverlayMessage(Component.translatable(state.lightsOn()
                    ? "flymetothemcoo.hud.lights_on" : "flymetothemcoo.hud.lights_off"));
        }
        if ((changed & ActuatorFlags.GEAR_BIT) != 0) {
            player.sendOverlayMessage(Component.translatable(state.gearDeployed()
                    ? "flymetothemcoo.hud.gear_deployed"
                    : "flymetothemcoo.hud.gear_retracted"));
        }
    }

    /**
     * Main-hand, non-sneaking right click on a tracked proxy with doors. A hit consumes the
     * interaction so opening a door cannot also mount the vehicle; a miss returns {@code PASS} and
     * keeps vanilla mounting untouched.
     */
    public static InteractionResult onUseEntity(Player player, Level level, InteractionHand hand,
                                               Entity entity, EntityHitResult hitResult) {
        if (!level.isClientSide() || !(player instanceof LocalPlayer localPlayer)) {
            return InteractionResult.PASS;
        }
        if (hand != InteractionHand.MAIN_HAND || player.isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        ClientProxyState state = ClientProxyStateRegistry.get(entity);
        if (state == null || state.config == null || state.actuatorConfig.doorCount() == 0) {
            return InteractionResult.PASS;
        }
        if (!ClientHandshake.isOperational()
                || !ClientPlayNetworking.canSend(ActuatorActionPayload.TYPE)) {
            return InteractionResult.PASS;
        }
        var eye = player.getEyePosition(1.0f);
        var look = player.getLookAngle();
        double entityX = state.hasTelemetry ? state.posX : entity.getX();
        double entityY = state.hasTelemetry ? state.posY : entity.getY();
        double entityZ = state.hasTelemetry ? state.posZ : entity.getZ();
        float yaw = state.hasTelemetry ? state.yaw : entity.getYRot();
        float pitch = state.hasTelemetry ? state.pitch : entity.getXRot();
        float roll = state.hasTelemetry ? state.roll : 0f;
        DoorRaycast.Hit hit = DoorRaycast.pickDoor(state.actuatorConfig.doors(),
                state.doorProgress,
                new float[] {(float) eye.x, (float) eye.y, (float) eye.z},
                new float[] {(float) look.x, (float) look.y, (float) look.z},
                entityX, entityY, entityZ, yaw, pitch, roll, state.config.modelScale());
        if (hit == null) {
            return InteractionResult.PASS;
        }
        send(state, ActuatorActionPayload.ACTION_TOGGLE_DOOR, hit.doorIndex());
        return InteractionResult.SUCCESS;
    }

    private static void send(ClientProxyState state, int action, int targetIndex) {
        if (!ClientHandshake.isOperational()
                || !ClientPlayNetworking.canSend(ActuatorActionPayload.TYPE)) {
            return;
        }
        ClientPlayNetworking.send(new ActuatorActionPayload(entityId(state), action, targetIndex,
                nextRequestId()));
    }

    private static int entityId(ClientProxyState state) {
        // The config payload's entity id is the only stable id owned by this state snapshot.
        return state == null || state.config == null ? -1 : state.config.entityId();
    }

    private static int nextRequestId() {
        requestSequence = (requestSequence + 1) & 0x3FFFFFFF;
        return requestSequence;
    }
}