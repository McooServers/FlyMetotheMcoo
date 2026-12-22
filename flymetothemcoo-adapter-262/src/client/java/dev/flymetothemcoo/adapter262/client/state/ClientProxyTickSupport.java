package dev.flymetothemcoo.adapter262.client.state;

import dev.flymetothemcoo.adapter262.client.audio.DynamicOggSoundEngine;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry.ClientProxyState;
import dev.flymetothemcoo.adapter262.proxy.EntityProxyAccess;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/**
 * Client-tick orchestration for tracked proxies: pose replay, actuator smoothing and effect
 * controller fan-out. Extracted from {@link ClientProxyStateRegistry} without changing tick order.
 */
final class ClientProxyTickSupport {
    /** Local-driver rack follow rate per 20 Hz tick; fast enough to lead the 10 Hz telemetry. */
    private static final float VISUAL_LOCAL_STEER_ALPHA = 0.65f;

    private ClientProxyTickSupport() {
    }

    /** Detect dimension/world swaps so loop audio never survives into the next level. */
    private static Level lastLevel;

    static void tickClient(Minecraft client) {
        ClientProxyStateRegistry.advanceClientTick();
        if (client.level == null) {
            lastLevel = null;
            ClientProxyStateRegistry.clearLevel();
            return;
        }
        if (client.level != lastLevel) {
            lastLevel = client.level;
            VehicleEngineSoundController.stopAll(client);
            DynamicOggSoundEngine.stopAll(client);
        }
        Iterator<Map.Entry<Integer, ClientProxyState>> iterator =
                ClientProxyStateRegistry.activeStates().entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Integer, ClientProxyState> entry = iterator.next();
            Entity entity = client.level.getEntity(entry.getKey());
            ClientProxyState state = entry.getValue();
            if (entity == null || entity.isRemoved()) {
                if (state.missingTicks++ > 40) {
                    iterator.remove();
                    ClientProxyStateRegistry.unbindModel(entry.getKey());
                }
                continue;
            }
            state.missingTicks = 0;
            state.lightState.tick(client, entity);
            state.groundTelemetry.tick();

            // Local driver fast lane: replay the player's own ground vehicle 80 ms closer to the
            // server clock, and give the wheel/rack visuals one tick of local input lead. Remote
            // proxies, spectators and aircraft keep the original 3-tick replay and pure telemetry.
            boolean localGroundDriver = client.player != null && client.player.getVehicle() == entity
                    && state.config != null && !state.config.airplane();
            state.localDriverActive = localGroundDriver;
            state.poseBuffer.setLowLatency(localGroundDriver);
            state.prevVisualLocalSteer = state.visualLocalSteer;
            boolean localSteerFresh = localGroundDriver
                    && ClientProxyStateRegistry.clientTick() - state.localGroundSteerTick <= 1;
            float visualTarget = localSteerFresh ? state.localGroundSteer : 0f;
            state.visualLocalSteer += (visualTarget - state.visualLocalSteer)
                    * VISUAL_LOCAL_STEER_ALPHA;

            if (state.config != null && !((EntityProxyAccess) entity).flyme$hasCustomDimensions()) {
                ClientProxyPacketApplier.applyConfigToEntity(entity, state.config);
            }

            if (state.hasTelemetry) {
                ClientProxyPacketApplier.tickActuatorProgress(state);
                // Replay the authoritative pose timeline; prevYaw/pitch/roll come from the buffer
                // so partial-tick lerp stays correct across jittered packet arrivals.
                state.poseBuffer.stepClientTick();
                ClientProxyPacketApplier.syncPose(state);
                ClientProxyPacketApplier.updateGroundVisualSuspension(state);
                state.engineRotation.update((state.engineRotation.getValue() + state.enginePower) % 1000.0f);
                state.pressingInterpolatedX.update(state.targetPressingX);
                state.pressingInterpolatedY.update(state.targetPressingY);
                state.pressingInterpolatedZ.update(state.targetPressingZ);
                // The only writer of the entity pose: never race un-smoothed raw telemetry in.
                // Position is written before ClientLevel ticks entities, so positionRider and the
                // camera see the smoothed pose for this tick.
                if (state.posInitialized) {
                    // Camera lerps xo/yo/zo; EntityRenderer.extractRenderState lerps xOld/yOld/zOld.
                    // MC 26.2 reads BOTH pairs, so restoring only xo made the model freeze at the
                    // new position every tick while the camera glided (visible 20 Hz tearing).
                    entity.xo = state.prevPosX;
                    entity.yo = state.prevPosY;
                    entity.zo = state.prevPosZ;
                    entity.xOld = state.prevPosX;
                    entity.yOld = state.prevPosY;
                    entity.zOld = state.prevPosZ;
                    entity.setPos(state.posX, state.posY, state.posZ);
                    entity.setDeltaMovement(0.0, 0.0, 0.0);
                    entity.setNoGravity(true);
                    if (entity.getInterpolation() != null
                            && entity.getInterpolation().hasActiveInterpolation()) {
                        // Vanilla tracks HappyGhast at 6.67 Hz; its 3-tick lerp would fight the
                        // authoritative 20 Hz smoothed position and re-introduce the stutter.
                        entity.getInterpolation().cancel();
                    }
                }
                entity.yRotO = state.prevYaw;
                entity.setYRot(state.yaw);
                entity.xRotO = state.prevPitch;
                entity.setXRot(state.pitch);
                ((EntityProxyAccess) entity).flyme$setFlightAttitude(state.yaw, state.pitch, state.roll);
            } else {
                state.yaw = entity.getYRot();
                state.pitch = entity.getXRot();
            }
        }
    }

    /** Vehicle trails, engine audio and saddle transitions; runs after entity ticks. */
    static void tickEffects(Minecraft client) {
        if (client.level == null) {
            VehicleEngineSoundController.stopAll(client);
            DynamicOggSoundEngine.stopAll(client);
            VehicleTrailController.clear();
            VehicleMountSoundController.reset();
            return;
        }
        Map<Integer, ClientProxyState> states = ClientProxyStateRegistry.activeStates();
        VehicleTrailController.tick(client, states);
        VehicleGroundEffectsController.tick(client, states);
        VehicleEngineSoundController.tick(client, states);
        DynamicOggSoundEngine.tick(client);
        VehicleMountSoundController.tick(client);
    }
}
