package dev.flymetothemcoo.adapter262.server;

import dev.flymetothemcoo.adapter262.VehicleNetworking.ActuatorActionPayload;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol;
import dev.flymetothemcoo.adapter262.store.VehicleStore;
import dev.flymetothemcoo.adapter262.store.VehicleStoreManager;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import dev.flymetothemcoo.core.ResultCode;
import dev.flymetothemcoo.core.VehicleToggle;
import dev.flymetothemcoo.core.actuator.DoorConfig;
import dev.flymetothemcoo.core.actuator.LandingGearConfig;
import dev.flymetothemcoo.core.actuator.LightsConfig;
import dev.flymetothemcoo.core.appearance.VehicleAppearance;
import dev.flymetothemcoo.core.security.VehicleRequestGate;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Server-authoritative door/light/gear state machine.
 *
 * <p>Every request passes owner-only, riding/reach, requestId replay and token-bucket checks before
 * touching the persisted instance. Clients only request; the server decides and broadcasts the
 * resulting {@code actuatorFlags} in the next telemetry sample.</p>
 */
public final class ActuatorRequestHandler {
    private static final Logger LOGGER = LoggerFactory.getLogger(
            FlyMeToTheMcoo.MOD_ID + "/actuator");
    private static final double DOOR_REACH_SLACK = 4.0;
    private static final double MIN_DOOR_REACH = 8.0;
    /**
     * A successful door request is followed by the vanilla use-entity packet that Fabric's
     * client-side {@code SUCCESS} necessarily sends. This short-lived marker lets the proxy's
     * mount callback swallow exactly that follow-up click so opening a door never mounts.
     */
    private static final Map<UUID, DoorIntent> DOOR_INTENTS = new ConcurrentHashMap<>();
    private static final long DOOR_INTENT_TICKS = 10L;

    private record DoorIntent(int entityId, long expiresAt) {
    }

    private ActuatorRequestHandler() {
    }

    public static void handle(ServerPlayer player, ActuatorActionPayload request) {
        if (player == null || request == null) {
            return;
        }
        if (request.action() < 0 || request.action() > ActuatorActionPayload.MAX_ACTION) {
            reject(player, request, "invalid_action");
            return;
        }
        Entity entity = player.level().getEntity(request.entityId());
        VehicleRuntime runtime = VehicleRuntimeRegistry.find(entity);
        if (runtime == null) {
            reject(player, request, "unknown_entity");
            return;
        }
        if (!runtime.owner().equals(player.getUUID())) {
            reject(player, request, "not_owner");
            return;
        }
        VehicleRequestGate gate = VehicleService.requestGate();
        ResultCode gateResult = gate.checkGuiRequest(player.getUUID(),
                "actuator:" + request.requestId(), -1);
        if (gateResult == ResultCode.REPLAY_REJECTED) {
            reject(player, request, "replay");
            return;
        }
        if (gateResult != ResultCode.OK) {
            reject(player, request, "rate_limited");
            return;
        }
        boolean riding = runtime.isRidingPilot(player);
        switch (request.action()) {
            case ActuatorActionPayload.ACTION_TOGGLE_DOOR ->
                    handleDoor(player, request, runtime, riding);
            case ActuatorActionPayload.ACTION_CLOSE_ALL_DOORS -> {
                if (!riding) {
                    reject(player, request, "not_riding");
                    return;
                }
                int closed = runtime.closeAllDoors();
                finish(player, request, runtime, closed > 0, "close_all");
            }
            case ActuatorActionPayload.ACTION_TOGGLE_LIGHTS -> {
                if (!riding) {
                    reject(player, request, "not_riding");
                    return;
                }
                LightsConfig lights = runtime.definition().actuators().lights();
                if (!lights.enabled()) {
                    reject(player, request, "lights_disabled");
                    return;
                }
                boolean changed = runtime.toggleLights();
                finish(player, request, runtime, changed, "lights=" + runtime.lightsOn());
            }
            case ActuatorActionPayload.ACTION_TOGGLE_GEAR -> {
                if (!riding) {
                    reject(player, request, "not_riding");
                    return;
                }
                LandingGearConfig gear = runtime.definition().actuators().landingGear();
                if (!gear.enabled()) {
                    reject(player, request, "gear_disabled");
                    return;
                }
                boolean changed = runtime.toggleGear();
                finish(player, request, runtime, changed, "gear=" + runtime.gearDeployed());
            }
            case ActuatorActionPayload.ACTION_TOGGLE_AMBIENT ->
                    handleAppearanceToggle(player, request, runtime, riding, true);
            case ActuatorActionPayload.ACTION_TOGGLE_SMOKE ->
                    handleAppearanceToggle(player, request, runtime, riding, false);
            case ActuatorActionPayload.ACTION_TOGGLE_AFTERBURNER -> {
                if (!riding || request.targetIndex() != -1
                        || (PackSyncManager.sessionFeatures(player.getUUID())
                                & VehicleProtocol.FEATURE_AFTERBURNER_KEY) == 0) {
                    reject(player, request, "invalid_afterburner_request");
                    return;
                }
                if (!VehicleService.isToggleAllowed(runtime.definition(), VehicleToggle.AFTERBURNER)) {
                    reject(player, request, "afterburner_disabled");
                    return;
                }
                // Flip the saved preference, never the momentary thrust/telemetry flag.
                var toggles = runtime.instance().toggles();
                boolean enabled = !toggles.afterburner();
                toggles.setAfterburner(enabled);
                finish(player, request, runtime, true, "afterburner=" + enabled);
                VehicleRuntimeRegistry.broadcastConfig(runtime);
                sendFeedback(player, enabled ? "flymetothemcoo.actuator.afterburner.on"
                                : "flymetothemcoo.actuator.afterburner.off",
                        enabled ? "加力模式已开启" : "加力模式已关闭");
            }
            default -> reject(player, request, "invalid_action");
        }
    }

    /**
     * Shared ambient-light / performance-smoke hot toggle.
     *
     * <p>Both are free convenience switches: owner and riding checks already ran, the server flips
     * the persisted appearance, broadcasts it to tracking clients and emits a one-line action-bar
     * confirmation. GROUND vehicles reject smoke and AIR vehicles reject ambient light before
     * mutating anything.</p>
     */
    private static void handleAppearanceToggle(ServerPlayer player, ActuatorActionPayload request,
                                               VehicleRuntime runtime, boolean riding,
                                               boolean ambient) {
        if (!riding) {
            reject(player, request, "not_riding");
            return;
        }
        if (ambient && !ambientToggleAllowed(runtime.definition())) {
            reject(player, request, "ambient_air_disabled");
            sendFeedback(player, "flymetothemcoo.actuator.ambient.air_rejected",
                    "飞行载具不支持底盘氛围灯");
            return;
        }
        if (!ambient && !smokeToggleAllowed(runtime.definition())) {
            reject(player, request, "smoke_ground_disabled");
            sendFeedback(player, "flymetothemcoo.actuator.smoke.ground_rejected",
                    "地面载具不支持表演拉烟");
            return;
        }
        VehicleAppearance current = runtime.instance().appearance();
        VehicleAppearance next = nextAppearanceToggle(current, ambient,
                runtime.definition().type());
        boolean changed = !next.equals(current);
        if (changed) {
            runtime.instance().setAppearance(next);
        }
        finishAppearance(player, request, runtime, changed);
        if (ambient) {
            sendFeedback(player, next.ambientEnabled()
                            ? "flymetothemcoo.actuator.ambient.on"
                            : "flymetothemcoo.actuator.ambient.off",
                    next.ambientEnabled() ? "氛围灯：开" : "氛围灯：关");
        } else {
            sendFeedback(player, next.smokeEnabled()
                            ? "flymetothemcoo.actuator.smoke.on"
                            : "flymetothemcoo.actuator.smoke.off",
                    next.smokeEnabled() ? "表演拉烟：开" : "表演拉烟：关");
        }
    }

    private static void finishAppearance(ServerPlayer player, ActuatorActionPayload request,
                                         VehicleRuntime runtime, boolean changed) {
        if (!changed) {
            LOGGER.debug("event=actuator.noop player={} entity={} action={} state=appearance",
                    player.getScoreboardName(), request.entityId(), request.action());
            return;
        }
        runtime.markDirty();
        MinecraftServer server = player.level().getServer();
        VehicleStore store = server == null ? null : VehicleStoreManager.get(server);
        if (store != null) {
            store.setDirty();
        }
        VehicleRuntimeTransport.broadcastAppearance(runtime);
        LOGGER.info("event=actuator.appearance player={} instance={} action={} ambient={} smoke={}",
                player.getScoreboardName(), runtime.instance().instanceId(), request.action(),
                runtime.instance().appearance().ambientEnabled(),
                runtime.instance().appearance().smokeEnabled());
    }

    private static void sendFeedback(ServerPlayer player, String key, String fallback) {
        if (player == null) {
            return;
        }
        player.sendSystemMessage(Component.translatableWithFallback(key, fallback), true);
    }

    /** Pure hot-toggle transition, shared with the regression tests. */
    static VehicleAppearance nextAppearanceToggle(VehicleAppearance current, boolean ambient,
                                                  dev.flymetothemcoo.core.VehicleType type) {
        VehicleAppearance value = current == null ? VehicleAppearance.DEFAULT : current;
        VehicleAppearance next = ambient
                ? value.withAmbientEnabled(!value.ambientEnabled())
                : value.withSmokeEnabled(!value.smokeEnabled());
        return next.sanitize(type);
    }

    /** Performance smoke is an AIR-only feature. */
    static boolean smokeToggleAllowed(dev.flymetothemcoo.core.VehicleDefinition definition) {
        return definition != null && definition.isAir();
    }

    /** Chassis ambient light is a GROUND-only feature. */
    static boolean ambientToggleAllowed(dev.flymetothemcoo.core.VehicleDefinition definition) {
        return definition != null && !definition.isAir();
    }

    private static void handleDoor(ServerPlayer player, ActuatorActionPayload request,
                                   VehicleRuntime runtime, boolean riding) {        int index = request.targetIndex();
        DoorConfig door = runtime.door(index);
        if (door == null) {
            reject(player, request, "door_index");
            return;
        }
        if (!riding) {
            double reach = Math.max(MIN_DOOR_REACH, door.reach() + DOOR_REACH_SLACK);
            if (player.distanceTo(runtime.proxy()) > reach) {
                reject(player, request, "door_out_of_reach");
                return;
            }
        }
        boolean changed = runtime.toggleDoor(index);
        DOOR_INTENTS.put(player.getUUID(),
                new DoorIntent(request.entityId(), player.level().getGameTime() + DOOR_INTENT_TICKS));
        finish(player, request, runtime, changed, "door=" + index + ":" + runtime.isDoorOpen(index));
    }

    /**
     * Consumes a fresh door-click marker for this player/entity. Called by the proxy mount
     * callback before {@code startRiding}; it makes the follow-up vanilla interaction a no-op.
     */
    public static boolean consumeDoorInteractionGuard(ServerPlayer player, Entity entity,
                                                      long gameTime) {
        if (player == null || entity == null) {
            return false;
        }
        DoorIntent intent = DOOR_INTENTS.get(player.getUUID());
        if (intent == null) {
            return false;
        }
        if (gameTime > intent.expiresAt() || intent.entityId() != entity.getId()) {
            DOOR_INTENTS.remove(player.getUUID(), intent);
            return false;
        }
        DOOR_INTENTS.remove(player.getUUID(), intent);
        return true;
    }

    private static void finish(ServerPlayer player, ActuatorActionPayload request,
                               VehicleRuntime runtime, boolean changed, String state) {
        if (!changed) {
            LOGGER.debug("event=actuator.noop player={} entity={} action={} state={}",
                    player.getScoreboardName(), request.entityId(), request.action(), state);
            return;
        }
        runtime.markDirty();
        MinecraftServer server = player.level().getServer();
        VehicleStore store = server == null ? null : VehicleStoreManager.get(server);
        if (store != null) {
            store.setDirty();
        }
        LOGGER.info("event=actuator.action player={} instance={} action={} target={} flags={} state={}",
                player.getScoreboardName(), runtime.instance().instanceId(), request.action(),
                request.targetIndex(), runtime.actuatorFlags(), state);
    }

    private static void reject(ServerPlayer player, ActuatorActionPayload request, String reason) {
        LOGGER.warn("event=actuator.reject player={} entity={} action={} target={} requestId={} "
                        + "reason={}",
                player.getScoreboardName(), request.entityId(), request.action(),
                request.targetIndex(), request.requestId(), reason);
    }
}