package dev.flymetothemcoo.adapter262.client.state;

import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyConfigPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyFlightLimitsPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyFlightParamsPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyGroundConfigPayload;
import dev.flymetothemcoo.adapter262.client.net.ClientHandshake;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBModelLoader;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.ExhaustPort;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry.ClientProxyState;
import dev.flymetothemcoo.adapter262.appearance.AppearanceViewMapper;
import dev.flymetothemcoo.api.AeroParams;
import dev.flymetothemcoo.api.AeroStatus;
import dev.flymetothemcoo.api.EngineStatus;
import dev.flymetothemcoo.api.GroundVehicleParams;
import dev.flymetothemcoo.api.GroundVehicleStatus;
import dev.flymetothemcoo.api.ShipProgram;
import dev.flymetothemcoo.api.VehicleAppearance;
import dev.flymetothemcoo.api.VehicleAttitude;
import dev.flymetothemcoo.api.VehicleFlightParams;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;

/**
 * Stateless read-only projections from tracked {@link ClientProxyState} values to the public API
 * snapshots. Extracted from {@link ClientProxyStateRegistry} without changing any query semantics.
 */
final class ClientProxyApiMapper {
    private ClientProxyApiMapper() {
    }

    /** Bounded downward terrain probe budget for read-only flight-parameter queries. */
    private static final int MAX_GROUND_SCAN_BLOCKS = 256;
    private static final double GROUND_CONTACT_MARGIN = 0.25;
    /** Reused per calling thread; API queries may run on the client thread or a HUD thread. */
    private static final ThreadLocal<BlockPos.MutableBlockPos> GROUND_CURSOR =
            ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);

    /** Shared gate for local status, attitude and flight parameters, independent of providers. */
    static ClientProxyState currentPilot() {
        Minecraft client = Minecraft.getInstance();
        if (!ClientHandshake.isOperational() || client.player == null || client.level == null) {
            return null;
        }
        Entity vehicle = client.player.getVehicle();
        if (vehicle == null || vehicle.isRemoved() || vehicle.level() != client.level
                || vehicle.getFirstPassenger() != client.player) {
            return null;
        }
        ClientProxyState state = ClientProxyStateRegistry.get(vehicle);
        return state != null && state.config != null && state.hasLiveTelemetry() ? state : null;
    }

    static Optional<VehicleAttitude> currentVehicleAttitude() {
        ClientProxyState state = currentPilot();
        if (state == null) {
            return Optional.empty();
        }
        Minecraft client = Minecraft.getInstance();
        return Optional.of(attitudeOf(client, client.player.getVehicle(), state, partialTick(client)));
    }

    static Optional<VehicleAttitude> vehicleAttitude(String instanceId) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null || instanceId == null || instanceId.isBlank()) {
            return Optional.empty();
        }
        float partialTick = partialTick(client);
        for (Map.Entry<Integer, ClientProxyState> entry
                : ClientProxyStateRegistry.activeStates().entrySet()) {
            ClientProxyState state = entry.getValue();
            if (!state.hasTelemetry || state.config == null
                    || !instanceId.equals(state.config.instanceId())) {
                continue;
            }
            Entity vehicle = client.level.getEntity(entry.getKey());
            if (vehicle != null && !vehicle.isRemoved()) {
                return Optional.of(attitudeOf(client, vehicle, state, partialTick));
            }
        }
        return Optional.empty();
    }

    static Optional<VehicleFlightParams> currentVehicleFlightParams() {
        ClientProxyState state = currentPilot();
        if (state == null) {
            return Optional.empty();
        }
        Minecraft client = Minecraft.getInstance();
        return flightParamsOf(client, state, partialTick(client));
    }

    static Optional<VehicleFlightParams> vehicleFlightParams(String instanceId) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null || instanceId == null || instanceId.isBlank()) {
            return Optional.empty();
        }
        for (Map.Entry<Integer, ClientProxyState> entry
                : ClientProxyStateRegistry.activeStates().entrySet()) {
            ClientProxyState state = entry.getValue();
            if (!state.hasTelemetry || state.config == null
                    || !instanceId.equals(state.config.instanceId())) {
                continue;
            }
            Entity vehicle = client.level.getEntity(entry.getKey());
            if (vehicle != null && !vehicle.isRemoved()) {
                return flightParamsOf(client, state, partialTick(client));
            }
        }
        return Optional.empty();
    }

    static float partialTick(Minecraft client) {
        return client.getDeltaTracker().getGameTimeDeltaPartialTick(true);
    }

    static Optional<GroundVehicleStatus> currentGroundStatus() {
        ClientProxyState state = currentPilot();
        if (state == null || !state.hasLiveGroundTelemetry()) {
            return Optional.empty();
        }
        return groundStatusOf(state, partialTick(Minecraft.getInstance()));
    }

    static Optional<GroundVehicleStatus> groundStatus(String instanceId) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null || instanceId == null || instanceId.isBlank()) {
            return Optional.empty();
        }
        float partialTick = partialTick(client);
        for (Map.Entry<Integer, ClientProxyState> entry
                : ClientProxyStateRegistry.activeStates().entrySet()) {
            ClientProxyState state = entry.getValue();
            if (!state.hasTelemetry || state.config == null
                    || !instanceId.equals(state.config.instanceId())
                    || !state.hasLiveTelemetry() || !state.hasLiveGroundTelemetry()) {
                continue;
            }
            Entity vehicle = client.level.getEntity(entry.getKey());
            if (vehicle != null && !vehicle.isRemoved()) {
                Optional<GroundVehicleStatus> status = groundStatusOf(state, partialTick);
                if (status.isPresent()) {
                    return status;
                }
            }
        }
        return Optional.empty();
    }

    static Optional<GroundVehicleParams> currentGroundParams() {
        return groundParamsOf(currentPilot());
    }

    static Optional<GroundVehicleParams> groundParams(String instanceId) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null || instanceId == null || instanceId.isBlank()) {
            return Optional.empty();
        }
        for (Map.Entry<Integer, ClientProxyState> entry
                : ClientProxyStateRegistry.activeStates().entrySet()) {
            ClientProxyState state = entry.getValue();
            if (!state.hasTelemetry || state.config == null
                    || !instanceId.equals(state.config.instanceId())) {
                continue;
            }
            Entity vehicle = client.level.getEntity(entry.getKey());
            if (vehicle != null && !vehicle.isRemoved()) {
                Optional<GroundVehicleParams> params = groundParamsOf(state);
                if (params.isPresent()) {
                    return params;
                }
            }
        }
        return Optional.empty();
    }

    static Optional<VehicleAppearance> currentVehicleAppearance() {
        return appearanceOf(currentPilot());
    }

    static Optional<VehicleAppearance> vehicleAppearance(String instanceId) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null || instanceId == null || instanceId.isBlank()) {
            return Optional.empty();
        }
        for (Map.Entry<Integer, ClientProxyState> entry
                : ClientProxyStateRegistry.activeStates().entrySet()) {
            ClientProxyState state = entry.getValue();
            if (!state.hasTelemetry || state.config == null
                    || !instanceId.equals(state.config.instanceId())) {
                continue;
            }
            Entity vehicle = client.level.getEntity(entry.getKey());
            if (vehicle != null && !vehicle.isRemoved()) {
                return appearanceOf(state);
            }
        }
        return Optional.empty();
    }

    /**
     * Pure construction seam for unit tests: projects one tracked appearance and sanitizes it for
     * the synced vehicle type.
     */
    static Optional<VehicleAppearance> appearanceOf(ClientProxyState state) {
        if (state == null || state.config == null) {
            return Optional.empty();
        }
        return Optional.of(AppearanceViewMapper.toApi(state.appearance, state.config.airplane()));
    }

    /** Pure construction seam for unit tests: builds the API snapshot from one tracked ground state. */
    static Optional<GroundVehicleStatus> groundStatusOf(ClientProxyState state, float partialTick) {
        if (state == null || state.config == null || state.config.airplane()
                || !state.hasGroundTelemetry) {
            return Optional.empty();
        }
        int serverTick = state.poseBuffer.isInitialized()
                ? state.poseBuffer.latestServerTick() : 0;
        var ground = state.groundTelemetry;
        return Optional.of(new GroundVehicleStatus(
                state.config.instanceId(),
                state.config.definitionId(),
                serverTick,
                partialTick,
                ground.forwardSpeedMps(partialTick),
                ground.wheelSpinDeg(partialTick),
                ground.wheelSteerDeg(partialTick),
                ground.steeringWheelNorm(partialTick),
                ground.driftAngleDeg(partialTick),
                ground.bodyPitchDynDeg(partialTick),
                ground.bodyRollDynDeg(partialTick),
                ground.suspensionFl(partialTick),
                ground.suspensionFr(partialTick),
                ground.suspensionRl(partialTick),
                ground.suspensionRr(partialTick),
                state.groundBraking,
                state.groundReversing,
                state.groundHandbraking,
                state.groundDrifting,
                state.groundOnGround,
                state.groundTurnLeft,
                state.groundTurnRight,
                state.groundHazard,
                ground.launchCharge(partialTick)));
    }

    /** Pure construction seam for unit tests: builds ground parameters or empty for AIR. */
    static Optional<GroundVehicleParams> groundParamsOf(ClientProxyState state) {
        if (state == null || state.config == null || state.config.airplane()
                || state.groundConfig == null) {
            return Optional.empty();
        }
        ProxyGroundConfigPayload params = state.groundConfig;
        var latest = dev.flymetothemcoo.adapter262.client.net.ClientGuiState.latest();
        var definition = latest == null ? null
                : dev.flymetothemcoo.core.gui.GarageViewLogic.findDef(latest.defs(),
                state.config.definitionId());
        var bounds = definition == null
                ? dev.flymetothemcoo.api.GroundTuningBounds.LOCKED
                : dev.flymetothemcoo.adapter262.tuning.GroundTuningViewMapper
                .apiBounds(definition.tuningBounds());
        String drivetrainType = definition == null ? ""
                : definition.tuningBounds().drivetrainType();
        return Optional.of(new GroundVehicleParams(
                state.config.instanceId(),
                state.config.definitionId(),
                params.groundProfile(),
                params.maxForwardSpeed(),
                params.maxReverseSpeed(),
                params.stepHeight(),
                params.wheelRadius(),
                params.wheelbase(),
                params.trackWidth(),
                params.collisionSafeSpeed(),
                params.launchControlEnabled(),
                params.launchChargeSeconds(),
                params.launchSpeedRatio(),
                params.revSoundSupported(),
                bounds,
                drivetrainType));
    }

    static Optional<dev.flymetothemcoo.api.RotorStatus> rotorStatus(String id) {
        var level = Minecraft.getInstance().level;
        if (level == null) return Optional.empty();
        int clientTick = ClientProxyStateRegistry.clientTick();
        for (var entry : ClientProxyStateRegistry.activeStates().entrySet()) {
            var s = entry.getValue();
            if (s.config == null || !id.equals(s.config.instanceId()) || !s.hasLiveTelemetry()
                    || clientTick - s.rotorTick > 10 || !"HELICOPTER".equals(flightProfileOf(s))) {
                continue;
            }
            var entity = level.getEntity(entry.getKey());
            if (entity != null && !entity.isRemoved()) return Optional.ofNullable(s.rotor);
        }
        return Optional.empty();
    }

    /** Pure construction seam for the fixed-wing aero query; empty outside pristine AIRPLANE states. */
    static Optional<AeroStatus> aeroStatusOf(ClientProxyState state) {
        var status = state == null ? null : state.liveAeroStatus();
        return status == null ? Optional.empty() : Optional.of(status);
    }

    static Optional<AeroStatus> currentAeroStatus() {
        return aeroStatusOf(currentPilot());
    }

    static Optional<AeroStatus> aeroStatus(String id) {
        var level = Minecraft.getInstance().level;
        if (level == null || id == null || id.isBlank()) return Optional.empty();
        for (var entry : ClientProxyStateRegistry.activeStates().entrySet()) {
            var s = entry.getValue();
            if (s.config == null || !id.equals(s.config.instanceId()) || !s.hasLiveTelemetry()
                    || !"AIRPLANE".equals(flightProfileOf(s))) {
                continue;
            }
            var entity = level.getEntity(entry.getKey());
            if (entity != null && !entity.isRemoved()) {
                return aeroStatusOf(s);
            }
        }
        return Optional.empty();
    }

    /** Pure construction seam for the static aero envelope; empty outside pristine AIRPLANE states. */
    static Optional<AeroParams> aeroParamsOf(ClientProxyState state) {
        if (state == null || state.config == null || state.aeroParams == null
                || !state.hasLiveTelemetry()
                || !"AIRPLANE".equals(flightProfileOf(state))) {
            return Optional.empty();
        }
        return Optional.of(state.aeroParams);
    }

    static Optional<AeroParams> currentAeroParams() {
        return aeroParamsOf(currentPilot());
    }

    static Optional<AeroParams> aeroParams(String id) {
        var level = Minecraft.getInstance().level;
        if (level == null || id == null || id.isBlank()) return Optional.empty();
        for (var entry : ClientProxyStateRegistry.activeStates().entrySet()) {
            var s = entry.getValue();
            if (s.config == null || !id.equals(s.config.instanceId()) || !s.hasLiveTelemetry()
                    || !"AIRPLANE".equals(flightProfileOf(s))) {
                continue;
            }
            var entity = level.getEntity(entry.getKey());
            if (entity != null && !entity.isRemoved()) {
                return aeroParamsOf(s);
            }
        }
        return Optional.empty();
    }

    static Optional<ShipProgram> shipProgram(String id) {
        var level = Minecraft.getInstance().level;
        if (level == null) return Optional.empty();
        for (var entry : ClientProxyStateRegistry.activeStates().entrySet()) {
            var s = entry.getValue();
            if (s.config == null || !id.equals(s.config.instanceId()) || !s.hasLiveTelemetry()
                    || !"SPACESHIP".equals(flightProfileOf(s))) continue;
            var entity = level.getEntity(entry.getKey());
            if (entity != null && !entity.isRemoved()) return Optional.of(s.shipProgram());
        }
        return Optional.empty();
    }

    static Optional<EngineStatus> engineStatus(String id) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null) return Optional.empty();
        for (var entry : ClientProxyStateRegistry.activeStates().entrySet()) {
            var s = entry.getValue();
            if (s.config == null || !id.equals(s.config.instanceId()) || !s.hasLiveTelemetry()) continue;
            var entity = client.level.getEntity(entry.getKey());
            if (entity == null || entity.isRemoved()) return Optional.empty();
            var model = ClientProxyStateRegistry.resolveModelId(entity)
                    .map(BBModelLoader::get).orElse(null);
            return Optional.of(ExhaustPort.snapshot(s,
                    model == null ? java.util.List.of() : model.exhausts, partialTick(client)));
        }
        return Optional.empty();
    }

    private static VehicleAttitude attitudeOf(Minecraft client, Entity vehicle,
                                              ClientProxyState state, float partialTick) {
        ProxyConfigPayload config = state.config;
        Entity firstPassenger = vehicle.getFirstPassenger();
        return new VehicleAttitude(
                config.instanceId(),
                config.definitionId(),
                flightProfileOf(state),
                state.posX(partialTick),
                state.posY(partialTick),
                state.posZ(partialTick),
                state.vx,
                state.vy,
                state.vz,
                state.yaw(partialTick),
                state.pitch(partialTick),
                state.roll(partialTick),
                state.onGround,
                firstPassenger != null,
                firstPassenger != null && firstPassenger == client.player,
                partialTick);
    }

    private static Optional<VehicleFlightParams> flightParamsOf(Minecraft client,
                                                                 ClientProxyState state,
                                                                 float partialTick) {
        ProxyFlightParamsPayload params = state.flightParams;
        if (params == null) {
            return Optional.empty();
        }
        double y = state.posY(partialTick);
        double groundY = scanGroundY(client, state.posX(partialTick), y, state.posZ(partialTick));
        double agl = Double.isFinite(groundY) ? y - groundY : Double.NaN;
        ProxyFlightLimitsPayload limits = state.flightLimits;
        return Optional.of(new VehicleFlightParams(
                state.config.instanceId(),
                state.config.definitionId(),
                params.flightProfile(),
                params.engineSpeed(),
                params.yawSpeed(),
                params.pitchSpeed(),
                params.lift(),
                params.glideFactor(),
                params.rollFactor(),
                params.mass(),
                groundY,
                agl,
                limits == null ? Float.NaN : limits.stallSpeed(),
                limits == null ? Float.NaN : limits.maxSpeed(),
                limits == null ? Double.NaN : limits.maxAltitude(),
                limits == null ? Float.NaN : limits.maxPitch(),
                limits == null ? Float.NaN : limits.maxRoll(),
                limits == null ? Float.NaN : limits.collisionSafeSpeed(),
                limits == null ? Float.NaN : limits.groundTaxiSpeed()));
    }

    static String flightProfileOf(ClientProxyState state) {
        return state.flightParams == null ? "" : state.flightParams.flightProfile();
    }

    /**
     * Finds the highest collision top at or below {@code y} (with a small contact margin), using a
     * reusable mutable cursor and a hard 256-block budget. Returns NaN when the box is unknown.
     */
    private static double scanGroundY(Minecraft client, double x, double y, double z) {
        if (client.level == null
                || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            return Double.NaN;
        }
        int blockX = (int) Math.floor(x);
        int blockZ = (int) Math.floor(z);
        int startY = (int) Math.floor(y);
        int lowestY = Math.max(client.level.getMinY(), startY - MAX_GROUND_SCAN_BLOCKS + 1);
        BlockPos.MutableBlockPos cursor = GROUND_CURSOR.get();
        for (int blockY = startY; blockY >= lowestY; blockY--) {
            cursor.set(blockX, blockY, blockZ);
            var shape = client.level.getBlockState(cursor)
                    .getCollisionShape(client.level, cursor);
            if (!shape.isEmpty()) {
                double top = blockY + shape.max(Direction.Axis.Y);
                if (top <= y + GROUND_CONTACT_MARGIN) {
                    return top;
                }
            }
        }
        return Double.NaN;
    }
}
