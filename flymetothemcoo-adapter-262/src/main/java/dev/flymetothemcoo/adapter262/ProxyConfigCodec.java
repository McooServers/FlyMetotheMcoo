package dev.flymetothemcoo.adapter262;

import dev.flymetothemcoo.adapter262.VehicleNetworking.ActuatorSync;
import dev.flymetothemcoo.adapter262.VehicleNetworking.DoorSync;
import dev.flymetothemcoo.adapter262.VehicleNetworking.GearSync;
import dev.flymetothemcoo.adapter262.VehicleNetworking.LightsSync;
import dev.flymetothemcoo.adapter262.VehicleNetworking.PropellerBlurSync;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyAeroParamsPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyConfigPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyFlightLimitsPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyFlightParamsPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyGroundConfigPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyModelRenderPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyRemovePayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxySoundRevPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.RenderSync;
import dev.flymetothemcoo.adapter262.net.ProtocolStrings;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol;
import dev.flymetothemcoo.api.AeroParams;
import dev.flymetothemcoo.core.actuator.DoorHitbox;
import dev.flymetothemcoo.core.ia.LoopSoundProfile;
import dev.flymetothemcoo.core.ia.RpmBand;
import dev.flymetothemcoo.core.ia.TrailEmitterConfig;
import dev.flymetothemcoo.core.pack.PackSecurity;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/**
 * Binary codecs for the proxy configuration / model / audio / flight-parameter channels.
 *
 * <p>Extracted verbatim from {@link VehicleNetworking} so the public payload record declarations
 * stay in one discoverable place while the wire layouts remain byte-identical. Every string read
 * is bounded via {@link ProtocolStrings#readBounded}; collection lengths are clamped by
 * {@link PackSecurity} and the model limits exactly as before.</p>
 */
final class ProxyConfigCodec {
    private ProxyConfigCodec() {
    }

    static final StreamCodec<RegistryFriendlyByteBuf, ProxyConfigPayload> PROXY_CONFIG =
            StreamCodec.of(ProxyConfigCodec::writeProxyConfig, ProxyConfigCodec::readProxyConfig);

    static final StreamCodec<RegistryFriendlyByteBuf, ProxyModelRenderPayload> PROXY_MODEL_RENDER =
            StreamCodec.of(ProxyConfigCodec::writeProxyModelRender,
                    ProxyConfigCodec::readProxyModelRender);

    static final StreamCodec<RegistryFriendlyByteBuf, ProxySoundRevPayload> PROXY_SOUND_REV =
            StreamCodec.of(ProxyConfigCodec::writeProxySoundRev, ProxyConfigCodec::readProxySoundRev);

    static final StreamCodec<RegistryFriendlyByteBuf, ProxyFlightParamsPayload> PROXY_FLIGHT_PARAMS =
            StreamCodec.of(ProxyConfigCodec::writeProxyFlightParams,
                    ProxyConfigCodec::readProxyFlightParams);

    static final StreamCodec<RegistryFriendlyByteBuf, ProxyAeroParamsPayload> PROXY_AERO_PARAMS =
            StreamCodec.of(ProxyConfigCodec::writeProxyAeroParams,
                    ProxyConfigCodec::readProxyAeroParams);

    static final StreamCodec<RegistryFriendlyByteBuf, ProxyFlightLimitsPayload> PROXY_FLIGHT_LIMITS =
            StreamCodec.of(ProxyConfigCodec::writeProxyFlightLimits,
                    ProxyConfigCodec::readProxyFlightLimits);

    static final StreamCodec<RegistryFriendlyByteBuf, ProxyGroundConfigPayload> PROXY_GROUND_CONFIG =
            StreamCodec.of(ProxyConfigCodec::writeProxyGroundConfig,
                    ProxyConfigCodec::readProxyGroundConfig);

    static final StreamCodec<RegistryFriendlyByteBuf, ProxyRemovePayload> PROXY_REMOVE =
            StreamCodec.of(ProxyConfigCodec::writeProxyRemove, ProxyConfigCodec::readProxyRemove);

    private static boolean hasExtendedConfig(ProxyConfigPayload payload) {
        return !payload.actuators().doors().isEmpty()
                || payload.actuators().lights().enabled()
                || payload.actuators().landingGear().enabled()
                || !payload.render().translucentParts().isEmpty()
                || !payload.render().propellerBlurs().isEmpty()
                || !payload.loopProfile().silent()
                || !payload.soundAssetSha256().isEmpty();
    }
    private static void writeProxyConfig(RegistryFriendlyByteBuf buffer, ProxyConfigPayload p) {
        buffer.writeVarInt(p.entityId());
        buffer.writeUtf(p.definitionId() == null ? "" : p.definitionId(),
                VehicleProtocol.MAX_DEFINITION_ID_CHARS);
        buffer.writeUtf(p.modelFile() == null ? "" : p.modelFile(),
                VehicleProtocol.MAX_DEFINITION_ID_CHARS);
        buffer.writeFloat(p.hitboxWidth());
        buffer.writeFloat(p.hitboxHeight());
        buffer.writeFloat(p.seatX());
        buffer.writeFloat(p.seatY());
        buffer.writeFloat(p.seatZ());
        buffer.writeFloat(p.camOffsetX());
        buffer.writeFloat(p.camOffsetY());
        buffer.writeFloat(p.camOffsetZ());
        buffer.writeFloat(p.thirdPersonDistance());
        buffer.writeFloat(p.yawSpeed());
        buffer.writeFloat(p.pitchSpeed());
        buffer.writeFloat(p.modelScale());
        buffer.writeFloat(p.lodDistance());
        buffer.writeFloat(p.eyeHeight());
        buffer.writeFloat(p.thirdPersonYOffset());
        buffer.writeFloat(p.thirdPersonPitchOffset());
        buffer.writeBoolean(p.mouseFlightEnabled());
        buffer.writeFloat(p.mouseFlightSensitivity());
        buffer.writeFloat(p.mouseFlightDeadzone());
        buffer.writeBoolean(p.airplane());
        buffer.writeUtf(p.instanceId() == null ? "" : p.instanceId(),
                VehicleProtocol.MAX_INSTANCE_ID_CHARS);
        buffer.writeBoolean(p.flightSimulatorSupported());
        buffer.writeBoolean(p.flightSimulatorToggle());
        List<TrailEmitterConfig> trails = p.trails();
        buffer.writeVarInt(trails.size());
        for (TrailEmitterConfig emitter : trails) {
            buffer.writeFloat(emitter.x());
            buffer.writeFloat(emitter.y());
            buffer.writeFloat(emitter.z());
            buffer.writeFloat(emitter.minSpeed());
            buffer.writeVarInt(emitter.interval());
            buffer.writeVarInt(emitter.lifetime());
            buffer.writeFloat(emitter.spread());
        }
        buffer.writeUtf(p.engineSound() == null ? "" : p.engineSound(),
                VehicleProtocol.MAX_ITEM_ID_CHARS);
        buffer.writeUtf(p.engineStartSound() == null ? "" : p.engineStartSound(),
                VehicleProtocol.MAX_ITEM_ID_CHARS);
        buffer.writeFloat(p.soundVolume());
        buffer.writeFloat(p.soundPitch());
        boolean extended = hasExtendedConfig(p);
        buffer.writeBoolean(extended);
        if (extended) {
            writeActuatorSync(buffer, p.actuators());
            writeRenderSync(buffer, p.render());
            writeLoopProfile(buffer, p.loopProfile());
            buffer.writeVarInt(p.soundAssetSha256().size());
            for (Map.Entry<String, String> entry : p.soundAssetSha256().entrySet()) {
                buffer.writeUtf(entry.getKey(), 64);
                buffer.writeUtf(entry.getValue(), 64);
            }
        }
        List<TrailEmitterConfig> smokeEmitters = p.smokeEmitters();
        buffer.writeVarInt(smokeEmitters.size());
        for (TrailEmitterConfig emitter : smokeEmitters) {
            buffer.writeFloat(emitter.x());
            buffer.writeFloat(emitter.y());
            buffer.writeFloat(emitter.z());
            buffer.writeFloat(emitter.minSpeed());
            buffer.writeVarInt(emitter.interval());
            buffer.writeVarInt(emitter.lifetime());
            buffer.writeFloat(emitter.spread());
        }
    }
    private static ProxyConfigPayload readProxyConfig(RegistryFriendlyByteBuf buffer) {
        int entityId = buffer.readVarInt();
        String definitionId = ProtocolStrings.readBounded(buffer,
                VehicleProtocol.MAX_DEFINITION_ID_CHARS);
        String modelFile = ProtocolStrings.readBounded(buffer,
                VehicleProtocol.MAX_DEFINITION_ID_CHARS);
        float hitboxWidth = buffer.readFloat();
        float hitboxHeight = buffer.readFloat();
        float seatX = buffer.readFloat();
        float seatY = buffer.readFloat();
        float seatZ = buffer.readFloat();
        float camOffsetX = buffer.readFloat();
        float camOffsetY = buffer.readFloat();
        float camOffsetZ = buffer.readFloat();
        float thirdPersonDistance = buffer.readFloat();
        float yawSpeed = buffer.readFloat();
        float pitchSpeed = buffer.readFloat();
        float modelScale = buffer.readFloat();
        float lodDistance = buffer.readFloat();
        float eyeHeight = buffer.readFloat();
        float thirdPersonYOffset = buffer.readFloat();
        float thirdPersonPitchOffset = buffer.readFloat();
        boolean mouseFlightEnabled = buffer.readBoolean();
        float mouseFlightSensitivity = buffer.readFloat();
        float mouseFlightDeadzone = buffer.readFloat();
        boolean airplane = buffer.readBoolean();
        String instanceId = ProtocolStrings.readBounded(buffer,
                VehicleProtocol.MAX_INSTANCE_ID_CHARS);
        boolean flightSimulatorSupported = buffer.readBoolean();
        boolean flightSimulatorToggle = buffer.readBoolean();
        int trailCount = Math.min(TrailEmitterConfig.MAX_TRAILS,
                Math.max(0, buffer.readVarInt()));
        List<TrailEmitterConfig> trails = new ArrayList<>(trailCount);
        for (int i = 0; i < trailCount; i++) {
            trails.add(new TrailEmitterConfig(
                    buffer.readFloat(), buffer.readFloat(),
                    buffer.readFloat(), buffer.readFloat(),
                    buffer.readVarInt(), buffer.readVarInt(),
                    buffer.readFloat()));
        }
        String engineSound = ProtocolStrings.readBounded(buffer,
                VehicleProtocol.MAX_ITEM_ID_CHARS);
        String engineStartSound = ProtocolStrings.readBounded(buffer,
                VehicleProtocol.MAX_ITEM_ID_CHARS);
        float soundVolume = buffer.readFloat();
        float soundPitch = buffer.readFloat();
        boolean extended = buffer.readBoolean();
        ActuatorSync actuators = ActuatorSync.NONE;
        RenderSync render = RenderSync.DEFAULT;
        LoopSoundProfile loopProfile = LoopSoundProfile.NONE;
        Map<String, String> soundAssets = Map.of();
        if (extended) {
            actuators = readActuatorSync(buffer);
            render = readRenderSync(buffer);
            loopProfile = readLoopProfile(buffer);
            int soundCount = Math.min(PackSecurity.MAX_SOUND_ASSETS,
                    Math.max(0, buffer.readVarInt()));
            Map<String, String> decodedSounds = new LinkedHashMap<>();
            for (int i = 0; i < soundCount; i++) {
                decodedSounds.put(buffer.readUtf(64), buffer.readUtf(64));
            }
            soundAssets = decodedSounds;
        }
        List<TrailEmitterConfig> smokeEmitters = List.of();
        if (buffer.isReadable()) {
            int smokeCount = Math.min(4, Math.max(0, buffer.readVarInt()));
            List<TrailEmitterConfig> decodedSmoke = new ArrayList<>(smokeCount);
            for (int i = 0; i < smokeCount; i++) {
                decodedSmoke.add(new TrailEmitterConfig(
                        buffer.readFloat(), buffer.readFloat(),
                        buffer.readFloat(), buffer.readFloat(),
                        buffer.readVarInt(), buffer.readVarInt(),
                        buffer.readFloat()));
            }
            smokeEmitters = decodedSmoke;
        }
        return new ProxyConfigPayload(entityId, definitionId, modelFile,
                hitboxWidth, hitboxHeight, seatX, seatY, seatZ, camOffsetX,
                camOffsetY, camOffsetZ, thirdPersonDistance, yawSpeed,
                pitchSpeed, modelScale, lodDistance, eyeHeight,
                thirdPersonYOffset, thirdPersonPitchOffset,
                mouseFlightEnabled, mouseFlightSensitivity,
                mouseFlightDeadzone, airplane, instanceId,
                flightSimulatorSupported, flightSimulatorToggle, trails,
                engineSound, engineStartSound, soundVolume, soundPitch,
                actuators, render, loopProfile, soundAssets, smokeEmitters);
    }
    private static void writeProxyModelRender(RegistryFriendlyByteBuf buffer,
                                              ProxyModelRenderPayload payload) {
        buffer.writeVarInt(payload.entityId());
        buffer.writeFloat(payload.yawOffset());
        buffer.writeFloat(payload.originX());
        buffer.writeFloat(payload.originY());
        buffer.writeFloat(payload.originZ());
        buffer.writeUtf(payload.animationName() == null ? "" : payload.animationName(),
                ProxyModelRenderPayload.MAX_ANIMATION_NAME_CHARS);
        buffer.writeFloat(payload.animationSpeed());
    }
    private static ProxyModelRenderPayload readProxyModelRender(RegistryFriendlyByteBuf buffer) {
        return new ProxyModelRenderPayload(
                buffer.readVarInt(), buffer.readFloat(), buffer.readFloat(),
                buffer.readFloat(), buffer.readFloat(),
                ProtocolStrings.readBounded(buffer, ProxyModelRenderPayload.MAX_ANIMATION_NAME_CHARS),
                buffer.readFloat());
    }
    private static void writeProxySoundRev(RegistryFriendlyByteBuf buffer,
                                           ProxySoundRevPayload payload) {
        buffer.writeVarInt(payload.entityId());
        buffer.writeUtf(payload.revKey(), ProxySoundRevPayload.MAX_REV_KEY_CHARS);
        buffer.writeFloat(payload.revVolume());
        buffer.writeVarInt(payload.revCooldownTicks());
    }
    private static ProxySoundRevPayload readProxySoundRev(RegistryFriendlyByteBuf buffer) {
        return new ProxySoundRevPayload(
                buffer.readVarInt(), buffer.readUtf(ProxySoundRevPayload.MAX_REV_KEY_CHARS),
                buffer.readFloat(), buffer.readVarInt());
    }
    private static void writeProxyFlightParams(RegistryFriendlyByteBuf buffer,
                                               ProxyFlightParamsPayload payload) {
        buffer.writeVarInt(payload.entityId());
        buffer.writeUtf(payload.flightProfile(), ProxyFlightParamsPayload.MAX_PROFILE_LENGTH);
        buffer.writeFloat(payload.engineSpeed());
        buffer.writeFloat(payload.yawSpeed());
        buffer.writeFloat(payload.pitchSpeed());
        buffer.writeFloat(payload.lift());
        buffer.writeFloat(payload.glideFactor());
        buffer.writeFloat(payload.rollFactor());
        buffer.writeFloat(payload.mass());
    }
    private static ProxyFlightParamsPayload readProxyFlightParams(RegistryFriendlyByteBuf buffer) {
        return new ProxyFlightParamsPayload(buffer.readVarInt(),
                buffer.readUtf(ProxyFlightParamsPayload.MAX_PROFILE_LENGTH),
                buffer.readFloat(), buffer.readFloat(), buffer.readFloat(),
                buffer.readFloat(), buffer.readFloat(), buffer.readFloat(),
                buffer.readFloat());
    }
    private static void writeProxyAeroParams(RegistryFriendlyByteBuf buffer,
                                             ProxyAeroParamsPayload payload) {
        buffer.writeVarInt(payload.entityId());
        AeroParams params = payload.params();
        buffer.writeBoolean(params != null);
        if (params == null) {
            return;
        }
        buffer.writeUtf(params.instanceId(), ProxyAeroParamsPayload.MAX_INSTANCE_ID_CHARS);
        buffer.writeUtf(params.definitionId(), ProxyAeroParamsPayload.MAX_DEFINITION_ID_CHARS);
        buffer.writeFloat(params.referenceSpeed());
        buffer.writeFloat(params.stallSpeed());
        buffer.writeFloat(params.cornerSpeed());
        buffer.writeFloat(params.cl0());
        buffer.writeFloat(params.liftSlope());
        buffer.writeFloat(params.invertedLiftRatio());
        buffer.writeFloat(params.maxLiftG());
        buffer.writeFloat(params.stallAoaDeg());
        buffer.writeFloat(params.postStallLiftFloor());
        buffer.writeFloat(params.stallNoseDrop());
        buffer.writeFloat(params.inducedDrag());
        buffer.writeFloat(params.sideForceGain());
        buffer.writeFloat(params.knifeEdgeLift());
        buffer.writeFloat(params.highSpeedAuthority());
        buffer.writeFloat(params.rollResponse());
        buffer.writeFloat(params.pitchResponse());
        buffer.writeFloat(params.yawResponse());
        buffer.writeFloat(params.angularDamping());
    }

    private static ProxyAeroParamsPayload readProxyAeroParams(RegistryFriendlyByteBuf buffer) {
        int entityId = buffer.readVarInt();
        if (!buffer.readBoolean()) {
            return new ProxyAeroParamsPayload(entityId, null);
        }
        return new ProxyAeroParamsPayload(entityId, new AeroParams(
                ProtocolStrings.readBounded(buffer,
                        ProxyAeroParamsPayload.MAX_INSTANCE_ID_CHARS),
                ProtocolStrings.readBounded(buffer,
                        ProxyAeroParamsPayload.MAX_DEFINITION_ID_CHARS),
                buffer.readFloat(), buffer.readFloat(), buffer.readFloat(),
                buffer.readFloat(), buffer.readFloat(), buffer.readFloat(),
                buffer.readFloat(), buffer.readFloat(), buffer.readFloat(),
                buffer.readFloat(), buffer.readFloat(), buffer.readFloat(),
                buffer.readFloat(), buffer.readFloat(), buffer.readFloat(),
                buffer.readFloat(), buffer.readFloat(), buffer.readFloat()));
    }
    private static void writeProxyFlightLimits(RegistryFriendlyByteBuf buffer,
                                               ProxyFlightLimitsPayload payload) {
        buffer.writeVarInt(payload.entityId());
        buffer.writeUUID(payload.instanceId());
        buffer.writeFloat(payload.stallSpeed());
        buffer.writeFloat(payload.maxSpeed());
        buffer.writeDouble(payload.maxAltitude());
        buffer.writeFloat(payload.maxPitch());
        buffer.writeFloat(payload.maxRoll());
        buffer.writeFloat(payload.collisionSafeSpeed());
        buffer.writeFloat(payload.groundTaxiSpeed());
    }
    private static ProxyFlightLimitsPayload readProxyFlightLimits(RegistryFriendlyByteBuf buffer) {
        return new ProxyFlightLimitsPayload(buffer.readVarInt(), buffer.readUUID(),
                buffer.readFloat(), buffer.readFloat(), buffer.readDouble(), buffer.readFloat(),
                buffer.readFloat(), buffer.readFloat(), buffer.readFloat());
    }
    private static void writeProxyGroundConfig(RegistryFriendlyByteBuf buffer,
                                               ProxyGroundConfigPayload payload) {
        buffer.writeVarInt(payload.entityId());
        buffer.writeUtf(payload.groundProfile(), ProxyGroundConfigPayload.MAX_PROFILE_CHARS);
        buffer.writeFloat(payload.maxForwardSpeed());
        buffer.writeFloat(payload.maxReverseSpeed());
        buffer.writeFloat(payload.stepHeight());
        buffer.writeFloat(payload.wheelRadius());
        buffer.writeFloat(payload.wheelbase());
        buffer.writeFloat(payload.trackWidth());
        buffer.writeFloat(payload.collisionSafeSpeed());
        buffer.writeBoolean(payload.launchControlEnabled());
        buffer.writeFloat(payload.launchChargeSeconds());
        buffer.writeFloat(payload.launchSpeedRatio());
        buffer.writeBoolean(payload.revSoundSupported());
    }
    private static ProxyGroundConfigPayload readProxyGroundConfig(RegistryFriendlyByteBuf buffer) {
        return new ProxyGroundConfigPayload(
                buffer.readVarInt(),
                buffer.readUtf(ProxyGroundConfigPayload.MAX_PROFILE_CHARS),
                buffer.readFloat(), buffer.readFloat(), buffer.readFloat(),
                buffer.readFloat(), buffer.readFloat(), buffer.readFloat(),
                buffer.readFloat(), buffer.readBoolean(), buffer.readFloat(),
                buffer.readFloat(), buffer.readBoolean());
    }
    private static void writeProxyRemove(RegistryFriendlyByteBuf buffer, ProxyRemovePayload p) {
        buffer.writeVarInt(p.entityId());
        buffer.writeVarInt(p.reason());
    }
    private static ProxyRemovePayload readProxyRemove(RegistryFriendlyByteBuf buffer) {
        return new ProxyRemovePayload(buffer.readVarInt(), buffer.readVarInt());
    }
    private static void writeActuatorSync(RegistryFriendlyByteBuf buffer, ActuatorSync sync) {
        ActuatorSync value = sync == null ? ActuatorSync.NONE : sync;
        buffer.writeVarInt(value.doors().size());
        for (DoorSync door : value.doors()) {
            buffer.writeUtf(door.id(), 64);
            buffer.writeUtf(door.variable(), 64);
            buffer.writeVarInt(door.moveTicks());
            buffer.writeFloat(door.reach());
            writeDoorHitbox(buffer, door.closedHitbox());
            writeDoorHitbox(buffer, door.openHitbox());
            buffer.writeBoolean(door.autoCloseOnMount());
            buffer.writeBoolean(door.autoCloseOnEngineStart());
            buffer.writeUtf(door.openSound() == null ? "" : door.openSound(), 128);
            buffer.writeUtf(door.closeSound() == null ? "" : door.closeSound(), 128);
        }
        LightsSync lights = value.lights();
        buffer.writeBoolean(lights.enabled());
        buffer.writeBoolean(lights.defaultOn());
        buffer.writeUtf(lights.lightsSha256() == null ? "" : lights.lightsSha256(), 64);
        buffer.writeFloat(lights.lodDistance());
        GearSync gear = value.landingGear();
        buffer.writeBoolean(gear.enabled());
        buffer.writeBoolean(gear.deployedByDefault());
        buffer.writeUtf(gear.gearVariable(), 64);
        buffer.writeUtf(gear.hatchVariable(), 64);
        buffer.writeVarInt(gear.moveTicks());
    }
    private static ActuatorSync readActuatorSync(RegistryFriendlyByteBuf buffer) {
        int doorCount = Math.min(PackSecurity.MAX_DOORS, Math.max(0, buffer.readVarInt()));
        List<DoorSync> doors = new ArrayList<>(doorCount);
        for (int i = 0; i < doorCount; i++) {
            doors.add(new DoorSync(buffer.readUtf(64), buffer.readUtf(64), buffer.readVarInt(),
                    buffer.readFloat(), readDoorHitbox(buffer), readDoorHitbox(buffer),
                    buffer.readBoolean(), buffer.readBoolean(),
                    buffer.readUtf(128), buffer.readUtf(128)));
        }
        LightsSync lights = new LightsSync(buffer.readBoolean(), buffer.readBoolean(),
                buffer.readUtf(64), buffer.readFloat());
        GearSync gear = new GearSync(buffer.readBoolean(), buffer.readBoolean(),
                buffer.readUtf(64), buffer.readUtf(64), buffer.readVarInt());
        return new ActuatorSync(doors, lights, gear);
    }
    private static void writeDoorHitbox(RegistryFriendlyByteBuf buffer, DoorHitbox hitbox) {
        DoorHitbox value = hitbox == null ? DoorHitbox.DEFAULT : hitbox;
        buffer.writeFloat(value.centerX());
        buffer.writeFloat(value.centerY());
        buffer.writeFloat(value.centerZ());
        buffer.writeFloat(value.halfX());
        buffer.writeFloat(value.halfY());
        buffer.writeFloat(value.halfZ());
    }
    private static DoorHitbox readDoorHitbox(RegistryFriendlyByteBuf buffer) {
        return new DoorHitbox(buffer.readFloat(), buffer.readFloat(), buffer.readFloat(),
                buffer.readFloat(), buffer.readFloat(), buffer.readFloat());
    }
    private static void writeRenderSync(RegistryFriendlyByteBuf buffer, RenderSync sync) {
        RenderSync value = sync == null ? RenderSync.DEFAULT : sync;
        buffer.writeVarInt(value.translucentParts().size());
        for (String part : value.translucentParts()) {
            buffer.writeUtf(part, 128);
        }
        buffer.writeVarInt(value.propellerBlurs().size());
        for (PropellerBlurSync blur : value.propellerBlurs()) {
            buffer.writeUtf(blur.bladeBone(), 128);
            buffer.writeUtf(blur.blurBone(), 128);
            buffer.writeFloat(blur.blurStart());
            buffer.writeFloat(blur.blurFull());
        }
    }
    private static RenderSync readRenderSync(RegistryFriendlyByteBuf buffer) {
        int partCount = Math.min(PackSecurity.MAX_TRANSLUCENT_PARTS,
                Math.max(0, buffer.readVarInt()));
        List<String> parts = new ArrayList<>(partCount);
        for (int i = 0; i < partCount; i++) {
            parts.add(buffer.readUtf(128));
        }
        int blurCount = Math.min(PackSecurity.MAX_PROPELLER_BLURS,
                Math.max(0, buffer.readVarInt()));
        List<PropellerBlurSync> blurs = new ArrayList<>(blurCount);
        for (int i = 0; i < blurCount; i++) {
            blurs.add(new PropellerBlurSync(buffer.readUtf(128), buffer.readUtf(128),
                    buffer.readFloat(), buffer.readFloat()));
        }
        return new RenderSync(parts, blurs);
    }
    private static void writeLoopProfile(RegistryFriendlyByteBuf buffer, LoopSoundProfile profile) {
        LoopSoundProfile value = profile == null ? LoopSoundProfile.NONE : profile;
        buffer.writeUtf(value.startKey(), 64);
        buffer.writeUtf(value.stopKey(), 64);
        buffer.writeUtf(value.sputterKey(), 64);
        buffer.writeUtf(value.crankKey(), 64);
        buffer.writeUtf(value.crankInsideKey(), 64);
        buffer.writeVarInt(value.bands().size());
        for (RpmBand band : value.bands()) {
            buffer.writeUtf(band.exteriorKey(), 64);
            buffer.writeUtf(band.interiorKey(), 64);
            buffer.writeUtf(band.distantKey(), 64);
            buffer.writeUtf(band.farDistantKey(), 64);
            buffer.writeFloat(band.center());
            buffer.writeFloat(band.width());
            buffer.writeFloat(band.pitchMin());
            buffer.writeFloat(band.pitchMax());
            buffer.writeFloat(band.volume());
        }
        buffer.writeFloat(value.distantStart());
        buffer.writeFloat(value.farDistantStart());
        buffer.writeFloat(value.maxDistance());
        buffer.writeFloat(value.interiorMix());
        buffer.writeFloat(value.exteriorMix());
    }
    private static LoopSoundProfile readLoopProfile(RegistryFriendlyByteBuf buffer) {
        String start = buffer.readUtf(64);
        String stop = buffer.readUtf(64);
        String sputter = buffer.readUtf(64);
        String crank = buffer.readUtf(64);
        String crankInside = buffer.readUtf(64);
        int bandCount = Math.min(LoopSoundProfile.MAX_BANDS, Math.max(0, buffer.readVarInt()));
        List<RpmBand> bands = new ArrayList<>(bandCount);
        for (int i = 0; i < bandCount; i++) {
            bands.add(new RpmBand(buffer.readUtf(64), buffer.readUtf(64), buffer.readUtf(64),
                    buffer.readUtf(64), buffer.readFloat(), buffer.readFloat(),
                    buffer.readFloat(), buffer.readFloat(), buffer.readFloat()));
        }
        return new LoopSoundProfile(start, stop, sputter, crank, crankInside, bands,
                buffer.readFloat(), buffer.readFloat(), buffer.readFloat(),
                buffer.readFloat(), buffer.readFloat());
    }
}
