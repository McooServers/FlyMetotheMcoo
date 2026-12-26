package dev.flymetothemcoo.adapter262.server;

import dev.flymetothemcoo.adapter262.VehicleNetworking;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyAeroParamsPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyAppearancePayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyConfigPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyFlightLimitsPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyFlightParamsPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyGroundConfigPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyGroundTelemetryPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyModelRenderPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyRemovePayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxySoundRevPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyTelemetryPayload;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Stateless S2C transport helpers for {@link VehicleRuntimeRegistry}.
 *
 * <p>Every send stays inside its original {@code ServerPlayNetworking.canSend} gate. Transport
 * failures are isolated per payload kind and reported through the shared
 * {@link VehicleRuntimeRegistry#failureLogGate()} so the log-dedup behaviour is unchanged.</p>
 */
final class VehicleRuntimeTransport {
    private static final Logger LOGGER = LoggerFactory.getLogger(
            FlyMeToTheMcoo.MOD_ID + "/physics");

    private VehicleRuntimeTransport() {
    }

    static void sendConfigAndTelemetry(ServerPlayer player, VehicleRuntime runtime) {
        if (ServerPlayNetworking.canSend(player, ProxyConfigPayload.TYPE)) {
            try {
                ServerPlayNetworking.send(player, runtime.buildConfigPayload());
            } catch (VirtualMachineError error) {
                throw error;
            } catch (Throwable failure) {
                logTransportFailure(player, runtime, "config", failure);
            }
        }
        if (ServerPlayNetworking.canSend(player, ProxyAppearancePayload.TYPE)) {
            try {
                ServerPlayNetworking.send(player, buildAppearancePayload(runtime));
            } catch (VirtualMachineError error) {
                throw error;
            } catch (Throwable failure) {
                logTransportFailure(player, runtime, "appearance", failure);
            }
        }
        if (ServerPlayNetworking.canSend(player, ProxyFlightParamsPayload.TYPE)) {
            try {
                ServerPlayNetworking.send(player, runtime.buildFlightParamsPayload());
            } catch (VirtualMachineError error) {
                throw error;
            } catch (Throwable failure) {
                logTransportFailure(player, runtime, "flight_params", failure);
            }
        }
        // API 1.12 static envelope: only fixed wings emit a frame. This path is shared by
        // tracking start, reload and tuning-save rebroadcasts, so a saved 5-axis tuning reaches
        // the client on the very next config sync without any steady-state traffic.
        if (ServerPlayNetworking.canSend(player, ProxyAeroParamsPayload.TYPE)) {
            try {
                ProxyAeroParamsPayload aeroParams = runtime.buildAeroParamsPayload();
                if (aeroParams != null) {
                    ServerPlayNetworking.send(player, aeroParams);
                }
            } catch (VirtualMachineError error) {
                throw error;
            } catch (Throwable failure) {
                logTransportFailure(player, runtime, "aero_params", failure);
            }
        }
        if (runtime.definition().isGround()
                && ServerPlayNetworking.canSend(player, ProxyGroundConfigPayload.TYPE)) {
            try {
                ProxyGroundConfigPayload groundConfig = runtime.buildGroundConfigPayload();
                if (groundConfig != null) {
                    ServerPlayNetworking.send(player, groundConfig);
                }
            } catch (VirtualMachineError error) {
                throw error;
            } catch (Throwable failure) {
                logTransportFailure(player, runtime, "ground_config", failure);
            }
        }
        if (ServerPlayNetworking.canSend(player, ProxyModelRenderPayload.TYPE)) {
            try {
                ServerPlayNetworking.send(player, runtime.buildModelRenderPayload());
            } catch (VirtualMachineError error) {
                throw error;
            } catch (Throwable failure) {
                logTransportFailure(player, runtime, "model_render", failure);
            }
        }
        if (ServerPlayNetworking.canSend(player, ProxySoundRevPayload.TYPE)) {
            try {
                ServerPlayNetworking.send(player, runtime.buildSoundRevPayload());
            } catch (VirtualMachineError error) {
                throw error;
            } catch (Throwable failure) {
                logTransportFailure(player, runtime, "sound_rev", failure);
            }
        }
        if (ServerPlayNetworking.canSend(player, ProxyFlightLimitsPayload.TYPE)) {
            try {
                ServerPlayNetworking.send(player, runtime.buildFlightLimitsPayload());
            } catch (VirtualMachineError error) {
                throw error;
            } catch (Throwable failure) {
                logTransportFailure(player, runtime, "flight_limits", failure);
            }
        }
        if (ServerPlayNetworking.canSend(player, VehicleNetworking.RotorTelemetry.TYPE)) {
            try {
                var rotor = runtime.buildTrackingRotorTelemetryPayload();
                if (rotor != null) {
                    ServerPlayNetworking.send(player, rotor);
                }
            } catch (VirtualMachineError error) {
                throw error;
            } catch (Throwable failure) {
                logTransportFailure(player, runtime, "rotor_telemetry", failure);
            }
        }
        if (ServerPlayNetworking.canSend(player, VehicleNetworking.AeroTelemetry.TYPE)) {
            try {
                var aero = runtime.buildTrackingAeroTelemetryPayload();
                if (aero != null) {
                    ServerPlayNetworking.send(player, aero);
                }
            } catch (VirtualMachineError error) {
                throw error;
            } catch (Throwable failure) {
                logTransportFailure(player, runtime, "aero_telemetry", failure);
            }
        }
        if (ServerPlayNetworking.canSend(player, VehicleNetworking.ProgramState.TYPE)) {
            try {
                var programState = runtime.buildTrackingProgramStatePayload();
                if (programState != null) {
                    ServerPlayNetworking.send(player, programState);
                }
            } catch (VirtualMachineError error) {
                throw error;
            } catch (Throwable failure) {
                logTransportFailure(player, runtime, "program_state", failure);
            }
        }
        if (ServerPlayNetworking.canSend(player, ProxyTelemetryPayload.TYPE)) {
            try {
                ServerPlayNetworking.send(player, runtime.buildTelemetryPayload());
            } catch (VirtualMachineError error) {
                throw error;
            } catch (Throwable failure) {
                logTransportFailure(player, runtime, "telemetry", failure);
            }
        }
        if (ServerPlayNetworking.canSend(player, ProxyGroundTelemetryPayload.TYPE)) {
            try {
                var ground = runtime.buildGroundTelemetryPayload();
                if (ground != null) {
                    ServerPlayNetworking.send(player, ground);
                }
            } catch (VirtualMachineError error) {
                throw error;
            } catch (Throwable failure) {
                logTransportFailure(player, runtime, "ground_telemetry", failure);
            }
        }
    }

    /**
     * Re-sends the per-entity config after a toggle changes so the client flight-sim gate and
     * camera/config state stay consistent without waiting for a re-track.
     */
    static void broadcastConfig(VehicleRuntime runtime) {
        if (runtime == null) {
            return;
        }
        Entity proxy = runtime.proxy();
        Set<ServerPlayer> recipients = new LinkedHashSet<>(PlayerLookup.tracking(proxy));
        if (proxy.level() instanceof ServerLevel level && level.getServer() != null) {
            ServerPlayer ownerPlayer = level.getServer().getPlayerList()
                    .getPlayer(runtime.instance().owner());
            if (ownerPlayer != null && ownerPlayer.level() == level) {
                recipients.add(ownerPlayer);
            }
        }
        for (ServerPlayer viewer : recipients) {
            sendConfigAndTelemetry(viewer, runtime);
        }
    }

    /** Builds the authoritative appearance frame for one runtime. */
    static ProxyAppearancePayload buildAppearancePayload(VehicleRuntime runtime) {
        return new ProxyAppearancePayload(runtime.proxy().getId(),
                runtime.instance().owner(), runtime.instance().appearance());
    }

    /** Broadcasts a changed appearance/hot-toggle to every tracking modded client. */
    static void broadcastAppearance(VehicleRuntime runtime) {
        if (runtime == null) {
            return;
        }
        Entity proxy = runtime.proxy();
        Set<ServerPlayer> recipients = new LinkedHashSet<>(PlayerLookup.tracking(proxy));
        if (proxy.level() instanceof ServerLevel level && level.getServer() != null) {
            ServerPlayer ownerPlayer = level.getServer().getPlayerList()
                    .getPlayer(runtime.instance().owner());
            if (ownerPlayer != null && ownerPlayer.level() == level) {
                recipients.add(ownerPlayer);
            }
        }
        ProxyAppearancePayload payload = buildAppearancePayload(runtime);
        for (ServerPlayer viewer : recipients) {
            if (ServerPlayNetworking.canSend(viewer, ProxyAppearancePayload.TYPE)) {
                try {
                    ServerPlayNetworking.send(viewer, payload);
                } catch (VirtualMachineError error) {
                    throw error;
                } catch (Throwable failure) {
                    logTransportFailure(viewer, runtime, "appearance", failure);
                }
            }
        }
    }

    /** Sends the remove frame to every tracking viewer plus the seated pilot. */
    static void notifyRemoved(Entity proxy, int reason) {
        if (!(proxy.level() instanceof ServerLevel)) {
            return;
        }
        ProxyRemovePayload payload = new ProxyRemovePayload(proxy.getId(), reason);
        Set<ServerPlayer> recipients = new HashSet<>(PlayerLookup.tracking(proxy));
        if (proxy.getFirstPassenger() instanceof ServerPlayer pilot) {
            recipients.add(pilot);
        }
        for (ServerPlayer viewer : recipients) {
            if (ServerPlayNetworking.canSend(viewer, ProxyRemovePayload.TYPE)) {
                try {
                    ServerPlayNetworking.send(viewer, payload);
                } catch (VirtualMachineError error) {
                    throw error;
                } catch (Throwable failure) {
                    logRemoveFailure(viewer, proxy, failure);
                }
            }
        }
    }

    /** Sends the remove frame to a single player that stopped tracking the entity. */
    static void notifyTrackingStopped(ServerPlayer player, Entity entity) {
        if (!dev.flymetothemcoo.core.ProxyTags.isProxy(entity.entityTags())
                || !ServerPlayNetworking.canSend(player, ProxyRemovePayload.TYPE)) {
            return;
        }
        try {
            ServerPlayNetworking.send(player,
                    new ProxyRemovePayload(entity.getId(), ProxyRemovePayload.REASON_TRACKING));
        } catch (VirtualMachineError error) {
            throw error;
        } catch (Throwable failure) {
            logRemoveFailure(player, entity, failure);
        }
    }

    private static void logTransportFailure(ServerPlayer player, VehicleRuntime runtime,
                                            String kind, Throwable failure) {
        UUID entityId = runtime.proxy() == null ? null : runtime.proxy().getUUID();
        String key = "net:" + kind + ':' + player.getUUID() + ':' + entityId;
        if (VehicleRuntimeRegistry.failureLogGate().markReported(key)) {
            LOGGER.warn("event=net.payload_failed player={} entity={} kind={} action=skip",
                    player.getScoreboardName(), entityId, kind, failure);
        } else {
            LOGGER.debug("event=net.payload_failed player={} entity={} kind={} repeat=true",
                    player.getScoreboardName(), entityId, kind);
        }
    }

    private static void logRemoveFailure(ServerPlayer player, Entity entity, Throwable failure) {
        int entityId = entity == null ? -1 : entity.getId();
        String key = "net:remove:" + player.getUUID() + ':' + entityId;
        if (VehicleRuntimeRegistry.failureLogGate().markReported(key)) {
            LOGGER.warn("event=net.remove_failed player={} entity={} action=continue",
                    player.getScoreboardName(), entityId, failure);
        } else {
            LOGGER.debug("event=net.remove_failed player={} entity={} repeat=true",
                    player.getScoreboardName(), entityId);
        }
    }
}
