package dev.flymetothemcoo.adapter262.server;

import dev.flymetothemcoo.adapter262.VehicleNetworking.ActuatorSync;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyAeroParamsPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyConfigPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyFlightLimitsPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyFlightParamsPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyGroundConfigPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyGroundTelemetryPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyModelRenderPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxySoundRevPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyTelemetryPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.RenderSync;
import dev.flymetothemcoo.adapter262.definition.DefinitionManager;
import dev.flymetothemcoo.adapter262.definition.LoadedPack.PackAssetData;
import dev.flymetothemcoo.api.AeroParams;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.actuator.DoorConfig;
import dev.flymetothemcoo.core.ia.BoundingBoxDescriptor;
import dev.flymetothemcoo.core.ia.SeatCameraConfig;
import dev.flymetothemcoo.core.ia.SoundAssetBinding;
import dev.flymetothemcoo.core.ia.VehicleProperties;
import dev.flymetothemcoo.core.ia.VehicleStat;
import dev.flymetothemcoo.core.pack.PackAssetRef;
import dev.flymetothemcoo.core.pack.PackSecurity;
import dev.flymetothemcoo.core.physics.AirPhysicsSolver;
import dev.flymetothemcoo.core.physics.EffectiveAirPhysics;
import dev.flymetothemcoo.core.physics.FixedWingAeroConfig;
import dev.flymetothemcoo.core.physics.GroundPhysicsConfig;
import dev.flymetothemcoo.core.physics.GroundStateSnapshot;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Stateless S2C payload assembly extracted from {@link VehicleRuntime}.
 *
 * <p>Every method takes the runtime explicitly and reads its definition/solver snapshot; no
 * per-call state is retained so the tick path never pays for an extra allocation. The public
 * payload frames stay byte-identical to the original runtime implementation.</p>
 */
final class VehicleRuntimePayloads {
    private VehicleRuntimePayloads() {
    }

    static ProxyGroundConfigPayload buildGroundConfigPayload(VehicleRuntime runtime) {
        return buildGroundConfigPayload(runtime.proxy().getId(), runtime.definition(),
                runtime.effectiveGroundPhysics());
    }

    /**
     * Pure payload assembly shared with the regression tests. The caller passes the cached
     * effective ground config, so tuned top speed/acceleration/steering values reach the client
     * prediction path instead of the raw pack baseline.
     */
    static ProxyGroundConfigPayload buildGroundConfigPayload(int entityId,
                                                             VehicleDefinition definition,
                                                             GroundPhysicsConfig ground) {
        if (definition == null || !definition.isGround() || ground == null) {
            return null;
        }
        return new ProxyGroundConfigPayload(
                entityId,
                ground.profile().name(),
                ground.maxForwardSpeed(),
                ground.maxReverseSpeed(),
                ground.stepHeight(),
                ground.wheelRadius(),
                ground.wheelbase(),
                ground.trackWidth(),
                definition.collisionSafeSpeed(),
                ground.launchControlEnabled(),
                ground.launchChargeSeconds(),
                ground.launchSpeedRatio(),
                !definition.sound().loopProfile().revKey().isEmpty());
    }

    /** Ground-only 10 Hz telemetry; {@code null} for airborne vehicles. */
    static ProxyGroundTelemetryPayload buildGroundTelemetryPayload(VehicleRuntime runtime) {
        GroundStateSnapshot state = runtime.groundState();
        if (state == null) {
            return null;
        }
        int flags = 0;
        if (state.braking()) {
            flags |= ProxyGroundTelemetryPayload.FLAG_BRAKING;
        }
        if (state.reversing()) {
            flags |= ProxyGroundTelemetryPayload.FLAG_REVERSING;
        }
        if (state.handbraking()) {
            flags |= ProxyGroundTelemetryPayload.FLAG_HANDBRAKING;
        }
        if (state.drifting()) {
            flags |= ProxyGroundTelemetryPayload.FLAG_DRIFTING;
        }
        if (state.onGround()) {
            flags |= ProxyGroundTelemetryPayload.FLAG_ON_GROUND;
        }
        if (state.turnLeft()) {
            flags |= ProxyGroundTelemetryPayload.FLAG_TURN_LEFT;
        }
        if (state.turnRight()) {
            flags |= ProxyGroundTelemetryPayload.FLAG_TURN_RIGHT;
        }
        if (state.hazard()) {
            flags |= ProxyGroundTelemetryPayload.FLAG_HAZARD;
        }
        flags |= ProxyGroundTelemetryPayload.encodeLaunchCharge(state.launchCharge());
        return new ProxyGroundTelemetryPayload(runtime.proxy().getId(), state.wheelSpinDeg(),
                state.wheelSteerDeg(), state.steeringWheelNorm(), state.forwardSpeedMps(),
                state.driftAngleDeg(), state.bodyPitchDynDeg(), state.bodyRollDynDeg(),
                state.suspensionFl(), state.suspensionFr(), state.suspensionRl(),
                state.suspensionRr(), flags);
    }

    static ProxyConfigPayload buildConfigPayload(VehicleRuntime runtime) {
        VehicleDefinition definition = runtime.definition();
        BoundingBoxDescriptor.UnifiedHitbox hitbox = definition.hitbox();
        SeatCameraConfig cam = definition.seatCamera();
        boolean flightSimulatorSupported = !definition.isGround()
                && definition.flightSimulator().supported();
        VehicleProperties properties = runtime.effectiveAirProperties();
        return new ProxyConfigPayload(
                runtime.proxy().getId(),
                definition.id(),
                definition.modelFile(),
                hitbox.width(),
                hitbox.height(),
                cam.seatX(),
                cam.seatY(),
                cam.seatZ(),
                cam.cameraOffsetX(),
                cam.cameraOffsetY(),
                cam.cameraOffsetZ(),
                cam.thirdPersonDistance(),
                properties.get(VehicleStat.YAW_SPEED),
                properties.get(VehicleStat.PITCH_SPEED),
                definition.model().scale(),
                definition.model().lodDistance(),
                cam.eyeHeight(),
                cam.thirdPersonYOffset(),
                cam.thirdPersonPitchOffset(),
                cam.mouseFlightEnabled(),
                cam.mouseFlightSensitivity(),
                cam.mouseFlightDeadzone(),
                definition.type() == VehicleType.AIR,
                runtime.instance().instanceId().toString(),
                flightSimulatorSupported,
                runtime.instance().toggles().flightSimulator() && flightSimulatorSupported,
                definition.trails(),
                definition.sound().engineSound(),
                definition.sound().engineStartSound(),
                definition.sound().volume(),
                definition.sound().pitch(),
                ActuatorSync.from(definition.actuators(), lightsSha256(definition)),
                RenderSync.from(definition.render()),
                definition.sound().loopProfile(),
                soundAssetSha256(definition),
                definition.smokeEmitters());
    }

    /**
     * Per-entity model orientation/animation overrides. Sent separately from
     * {@code ProxyConfigPayload} so the legacy config frame stays byte-stable for older clients.
     */
    static ProxyModelRenderPayload buildModelRenderPayload(VehicleRuntime runtime) {
        VehicleDefinition definition = runtime.definition();
        return new ProxyModelRenderPayload(
                runtime.proxy().getId(),
                definition.model().yawOffset(),
                definition.model().originOffset().x(),
                definition.model().originOffset().y(),
                definition.model().originOffset().z(),
                definition.model().animationName(),
                definition.model().animationSpeed());
    }

    /**
     * Ground rev-throttle declaration. Sent through its own payload so the strict
     * {@code proxy_config} frame stays byte-identical for older clients; an empty key tells the
     * client that Space is a normal, silent throttle.
     */
    static ProxySoundRevPayload buildSoundRevPayload(VehicleRuntime runtime) {
        VehicleDefinition definition = runtime.definition();
        var profile = definition.sound().loopProfile();
        return new ProxySoundRevPayload(runtime.proxy().getId(), profile.revKey(),
                profile.revVolume(), profile.revCooldownTicks());
    }

    /**
     * Read-only physics parameters for the public {@code FlyMeApi} query bridge. Kept out of
     * {@code ProxyConfigPayload} on purpose so existing v4 clients that decode that frame exactly
     * do not see trailing bytes.
     */
    static ProxyFlightParamsPayload buildFlightParamsPayload(VehicleRuntime runtime) {
        VehicleDefinition definition = runtime.definition();
        return buildFlightParamsPayload(runtime.proxy().getId(), definition.flightProfile(),
                runtime.effectiveAirProperties());
    }

    /**
     * Pure payload assembly shared with the regression tests. The tuned effective stat map is
     * passed explicitly so the frame carries the same values the authoritative solver uses; GROUND
     * vehicles pass their authored map and therefore keep the historical frame unchanged.
     */
    static ProxyFlightParamsPayload buildFlightParamsPayload(int entityId, String flightProfile,
                                                             VehicleProperties properties) {
        VehicleProperties stats = properties == null ? new VehicleProperties(null) : properties;
        return new ProxyFlightParamsPayload(
                entityId,
                flightProfile,
                stats.get(VehicleStat.ENGINE_SPEED),
                stats.get(VehicleStat.YAW_SPEED),
                stats.get(VehicleStat.PITCH_SPEED),
                stats.get(VehicleStat.LIFT),
                stats.get(VehicleStat.GLIDE_FACTOR),
                stats.get(VehicleStat.ROLL_FACTOR),
                stats.get(VehicleStat.MASS));
    }

    /**
     * Static fixed-wing envelope for the API 1.12 {@code v4/proxy_aero_params} channel.
     *
     * <p>The tuned {@link EffectiveAirPhysics} wins over the pack baseline so a five-axis tuning
     * saved in the garage is reflected on the next broadcast; legacy packs without an explicit
     * {@code physics.aero} block fall back to the definition's inferred config.</p>
     */
    static ProxyAeroParamsPayload buildAeroParamsPayload(VehicleRuntime runtime) {
        return buildAeroParamsPayload(runtime.proxy().getId(),
                runtime.instance().instanceId().toString(), runtime.definition(),
                runtime.effectiveAirPhysics());
    }

    /**
     * Pure assembly seam shared with regression tests. Returns {@code null} for every non-fixed
     * wing or missing aero configuration, so the transport can skip the frame entirely.
     */
    static ProxyAeroParamsPayload buildAeroParamsPayload(int entityId, String instanceId,
                                                         VehicleDefinition definition,
                                                         EffectiveAirPhysics effective) {
        if (definition == null
                || !VehicleDefinition.FLIGHT_PROFILE_AIRPLANE.equals(definition.flightProfile())) {
            return null;
        }
        FixedWingAeroConfig aero = effective != null && effective.aero() != null
                ? effective.aero() : definition.aero();
        if (aero == null) {
            return null;
        }
        return new ProxyAeroParamsPayload(entityId, new AeroParams(
                instanceId,
                definition.id(),
                aero.referenceSpeed(),
                aero.stallSpeed(),
                aero.cornerSpeed(),
                aero.cl0(),
                aero.liftSlope(),
                aero.invertedLiftRatio(),
                aero.maxLiftG(),
                aero.stallAoaDeg(),
                aero.postStallLiftFloor(),
                aero.stallNoseDrop(),
                aero.inducedDrag(),
                aero.sideForceGain(),
                aero.knifeEdgeLift(),
                aero.highSpeedAuthority(),
                aero.rollResponse(),
                aero.pitchResponse(),
                aero.yawResponse(),
                aero.angularDamping()));
    }

    static ProxyFlightLimitsPayload buildFlightLimitsPayload(VehicleRuntime runtime) {
        return flightLimits(runtime.proxy().getId(), runtime.instance().instanceId(),
                runtime.definition(), runtime.effectiveAirProperties());
    }

    static ProxyFlightLimitsPayload flightLimits(int entityId, UUID instanceId,
                                                 VehicleDefinition def) {
        return flightLimits(entityId, instanceId, def, def.iaProperties());
    }

    static ProxyFlightLimitsPayload flightLimits(int entityId, UUID instanceId,
                                                 VehicleDefinition def,
                                                 VehicleProperties properties) {
        String profile = def.flightProfile();
        boolean air = def.type() == VehicleType.AIR;
        float taxiSpeed = properties.get(VehicleStat.GROUND_TAXI_SPEED);
        return new ProxyFlightLimitsPayload(entityId, instanceId,
                air && VehicleDefinition.FLIGHT_PROFILE_AIRPLANE.equals(profile)
                        ? properties.get(VehicleStat.STALL_SPEED) : Float.NaN,
                air ? (float) AirPhysicsSolver.MAX_AIR_SPEED_MPS : Float.NaN,
                air ? def.maxAltitudeY() : Double.NaN,
                air ? AirPhysicsSolver.simplePitchLimit(profile, properties) : Float.NaN,
                air ? AirPhysicsSolver.simpleRollLimit(profile, properties) : Float.NaN,
                def.collisionSafeSpeed(), air && taxiSpeed >= 0f ? taxiSpeed : Float.NaN);
    }

    static ProxyTelemetryPayload buildTelemetryPayload(VehicleRuntime runtime) {
        var proxy = runtime.proxy();
        var solver = runtime.solver();
        // Authoritative tick stamp: the client replays poses on this timeline so OS/TCP arrival
        // jitter cannot turn 10 Hz samples into a stop/sprint beat.
        int serverTick = proxy.level().getServer() != null
                ? proxy.level().getServer().getTickCount() : proxy.tickCount;
        return new ProxyTelemetryPayload(
                proxy.getId(),
                serverTick,
                solver.x(),
                solver.y(),
                solver.z(),
                solver.yaw(),
                solver.pitch(),
                solver.roll(),
                solver.enginePower(),
                solver.engineTarget(),
                solver.pressingX(),
                solver.pressingY(),
                solver.pressingZ(),
                (float) solver.vx(),
                (float) solver.vy(),
                (float) solver.vz(),
                solver.onGround(),
                solver.afterburnerActive(),
                runtime.lowFuelAlert(),
                runtime.lowHealthAlert(),
                runtime.flightSimulatorActive(),
                runtime.instance().actuatorFlags());
    }

    private static String lightsSha256(VehicleDefinition definition) {
        for (PackAssetData asset : DefinitionManager.allAssets()) {
            if (asset.ref().definitionId().equals(definition.id())
                    && PackAssetRef.KIND_LIGHTS.equals(asset.ref().kind())) {
                return asset.ref().sha256();
            }
        }
        return "";
    }

    private static Map<String, String> soundAssetSha256(VehicleDefinition definition) {
        Map<String, String> byLeaf = new HashMap<>();
        for (PackAssetData asset : DefinitionManager.allAssets()) {
            if (asset.ref().definitionId().equals(definition.id())
                    && PackAssetRef.KIND_SOUND.equals(asset.ref().kind())) {
                byLeaf.put(asset.ref().fileName(), asset.ref().sha256());
            }
        }
        Map<String, String> result = new LinkedHashMap<>();
        for (SoundAssetBinding binding : definition.sound().assets()) {
            String sha = byLeaf.get(PackSecurity.sanitizeFileName(binding.file()));
            if (sha != null) {
                result.put(binding.key(), sha);
            }
        }
        for (DoorConfig door : definition.actuators().doors()) {
            putDirectDoorSound(result, byLeaf, door.openSound());
            putDirectDoorSound(result, byLeaf, door.closeSound());
        }
        return result;
    }

    private static void putDirectDoorSound(Map<String, String> result,
                                           Map<String, String> byLeaf, String key) {
        if (key == null || key.isBlank() || !key.startsWith("sounds/") || !key.endsWith(".ogg")) {
            return;
        }
        String sha = byLeaf.get(PackSecurity.sanitizeFileName(key));
        if (sha != null) {
            result.put(key, sha);
        }
    }
}
