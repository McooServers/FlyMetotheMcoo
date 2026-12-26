package dev.flymetothemcoo.adapter262;

import dev.flymetothemcoo.adapter262.VehicleNetworking.AeroTelemetry;
import dev.flymetothemcoo.adapter262.VehicleNetworking.HudPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.PilotTelemetryPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProgramState;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyGroundTelemetryPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyTelemetryPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.RotorTelemetry;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ShipThrottleCut;
import dev.flymetothemcoo.api.AeroStatus;
import dev.flymetothemcoo.api.RotorStatus;
import dev.flymetothemcoo.api.ShipProgram;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/**
 * Binary codecs for the telemetry, HUD and ship-program downlink channels.
 *
 * <p>Extracted verbatim from {@link VehicleNetworking}; every field is written and read in the
 * original order so the v4 wire layout is byte-identical. No unbounded string reads were added.</p>
 */
final class ProxyTelemetryCodec {
    private ProxyTelemetryCodec() {
    }

    static final StreamCodec<RegistryFriendlyByteBuf, ProxyTelemetryPayload> PROXY_TELEMETRY =
            StreamCodec.of(ProxyTelemetryCodec::writeProxyTelemetry,
                    ProxyTelemetryCodec::readProxyTelemetry);

    static final StreamCodec<RegistryFriendlyByteBuf, ProxyGroundTelemetryPayload>
            PROXY_GROUND_TELEMETRY = StreamCodec.of(ProxyTelemetryCodec::writeProxyGroundTelemetry,
                    ProxyTelemetryCodec::readProxyGroundTelemetry);

    static final StreamCodec<RegistryFriendlyByteBuf, HudPayload> HUD =
            StreamCodec.of(ProxyTelemetryCodec::writeHud, ProxyTelemetryCodec::readHud);

    static final StreamCodec<RegistryFriendlyByteBuf, PilotTelemetryPayload> PILOT_TELEMETRY =
            StreamCodec.of(ProxyTelemetryCodec::writePilotTelemetry,
                    ProxyTelemetryCodec::readPilotTelemetry);

    static final StreamCodec<RegistryFriendlyByteBuf, RotorTelemetry> ROTOR_TELEMETRY =
            StreamCodec.of(ProxyTelemetryCodec::writeRotorTelemetry,
                    ProxyTelemetryCodec::readRotorTelemetry);

    static final StreamCodec<RegistryFriendlyByteBuf, AeroTelemetry> AERO_TELEMETRY =
            StreamCodec.of(ProxyTelemetryCodec::writeAeroTelemetry,
                    ProxyTelemetryCodec::readAeroTelemetry);

    static final StreamCodec<RegistryFriendlyByteBuf, ProgramState> PROGRAM_STATE =
            StreamCodec.of(ProxyTelemetryCodec::writeProgramState,
                    ProxyTelemetryCodec::readProgramState);

    static final StreamCodec<RegistryFriendlyByteBuf, ShipThrottleCut> SHIP_THROTTLE_CUT =
            StreamCodec.of(ProxyTelemetryCodec::writeShipThrottleCut,
                    ProxyTelemetryCodec::readShipThrottleCut);

    private static void writeProgram(RegistryFriendlyByteBuf buf, ShipProgram program) {
        buf.writeByte(program.phase().ordinal());
        buf.writeByte(Math.round(program.progress() * 100));
    }

    private static ShipProgram readProgram(RegistryFriendlyByteBuf buf) {
        return ShipProgram.decode(buf.readUnsignedByte(), buf.readUnsignedByte());
    }

    private static void writeProxyTelemetry(RegistryFriendlyByteBuf buffer,
                                            ProxyTelemetryPayload p) {
        buffer.writeVarInt(p.entityId());
        buffer.writeVarInt(p.serverTick());
        buffer.writeDouble(p.x());
        buffer.writeDouble(p.y());
        buffer.writeDouble(p.z());
        buffer.writeFloat(p.yaw());
        buffer.writeFloat(p.pitch());
        buffer.writeFloat(p.roll());
        buffer.writeFloat(p.enginePower());
        buffer.writeFloat(p.engineTarget());
        buffer.writeFloat(p.pressingX());
        buffer.writeFloat(p.pressingY());
        buffer.writeFloat(p.pressingZ());
        buffer.writeFloat(p.vx());
        buffer.writeFloat(p.vy());
        buffer.writeFloat(p.vz());
        buffer.writeBoolean(p.onGround());
        buffer.writeBoolean(p.afterburner());
        buffer.writeBoolean(p.lowFuelAlert());
        buffer.writeBoolean(p.lowHealthAlert());
        buffer.writeBoolean(p.flightSimulator());
        buffer.writeVarInt(p.actuatorFlags());
    }

    private static ProxyTelemetryPayload readProxyTelemetry(RegistryFriendlyByteBuf buffer) {
        return new ProxyTelemetryPayload(
                buffer.readVarInt(),
                buffer.readVarInt(),
                buffer.readDouble(),
                buffer.readDouble(),
                buffer.readDouble(),
                buffer.readFloat(),
                buffer.readFloat(),
                buffer.readFloat(),
                buffer.readFloat(),
                buffer.readFloat(),
                buffer.readFloat(),
                buffer.readFloat(),
                buffer.readFloat(),
                buffer.readFloat(),
                buffer.readFloat(),
                buffer.readFloat(),
                buffer.readBoolean(),
                buffer.readBoolean(),
                buffer.readBoolean(),
                buffer.readBoolean(),
                buffer.readBoolean(),
                buffer.readVarInt());
    }

    private static void writeProxyGroundTelemetry(RegistryFriendlyByteBuf buffer,
                                                  ProxyGroundTelemetryPayload payload) {
        buffer.writeVarInt(payload.entityId());
        buffer.writeFloat(payload.wheelSpinDeg());
        buffer.writeFloat(payload.wheelSteerDeg());
        buffer.writeFloat(payload.steeringWheelNorm());
        buffer.writeFloat(payload.forwardSpeedMps());
        buffer.writeFloat(payload.driftAngleDeg());
        buffer.writeFloat(payload.bodyPitchDynDeg());
        buffer.writeFloat(payload.bodyRollDynDeg());
        buffer.writeFloat(payload.suspensionFl());
        buffer.writeFloat(payload.suspensionFr());
        buffer.writeFloat(payload.suspensionRl());
        buffer.writeFloat(payload.suspensionRr());
        buffer.writeVarInt(payload.flags());
    }

    private static ProxyGroundTelemetryPayload readProxyGroundTelemetry(
            RegistryFriendlyByteBuf buffer) {
        return new ProxyGroundTelemetryPayload(
                buffer.readVarInt(),
                buffer.readFloat(), buffer.readFloat(), buffer.readFloat(),
                buffer.readFloat(), buffer.readFloat(), buffer.readFloat(),
                buffer.readFloat(), buffer.readFloat(), buffer.readFloat(),
                buffer.readFloat(), buffer.readFloat(), buffer.readVarInt());
    }

    private static void writeHud(RegistryFriendlyByteBuf buffer, HudPayload payload) {
        buffer.writeFloat(payload.speed());
        buffer.writeFloat(payload.fuel());
        buffer.writeFloat(payload.maxFuel());
        buffer.writeFloat(payload.health());
        buffer.writeFloat(payload.maxHealth());
        buffer.writeBoolean(payload.powered());
        buffer.writeBoolean(payload.afterburner());
        buffer.writeBoolean(payload.lowFuelAlert());
        buffer.writeBoolean(payload.lowHealthAlert());
        buffer.writeBoolean(payload.flightSimulator());
        buffer.writeFloat(payload.throttle());
        buffer.writeFloat(payload.altitude());
    }

    private static HudPayload readHud(RegistryFriendlyByteBuf buffer) {
        return new HudPayload(buffer.readFloat(), buffer.readFloat(),
                buffer.readFloat(), buffer.readFloat(), buffer.readFloat(),
                buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean(),
                buffer.readBoolean(), buffer.readBoolean(),
                buffer.readFloat(), buffer.readFloat());
    }

    private static void writePilotTelemetry(RegistryFriendlyByteBuf buffer,
                                            PilotTelemetryPayload payload) {
        buffer.writeUUID(payload.instanceId());
        writeProxyTelemetry(buffer, payload.telemetry());
        writeHud(buffer, payload.hud());
    }

    private static PilotTelemetryPayload readPilotTelemetry(RegistryFriendlyByteBuf buffer) {
        return new PilotTelemetryPayload(buffer.readUUID(),
                readProxyTelemetry(buffer), readHud(buffer));
    }

    private static void writeRotorTelemetry(RegistryFriendlyByteBuf buf, RotorTelemetry p) {
        buf.writeVarInt(p.entityId());
        buf.writeUUID(p.instanceId());
        RotorStatus s = p.status();
        buf.writeBoolean(s != null);
        if (s == null) {
            return;
        }
        buf.writeFloat(s.rotorRpm()).writeFloat(s.collective()).writeFloat(s.engineLoad())
                .writeFloat(s.torque());
        buf.writeFloat(s.hoverCollective()).writeFloat(s.translationalLift())
                .writeFloat(s.groundEffect()).writeFloat(s.vortexRing());
        buf.writeBoolean(s.governorActive()).writeBoolean(s.autorotation());
    }

    private static RotorTelemetry readRotorTelemetry(RegistryFriendlyByteBuf buf) {
        return new RotorTelemetry(buf.readVarInt(), buf.readUUID(), buf.readBoolean()
                ? new RotorStatus(
                buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readBoolean(), buf.readBoolean()) : null);
    }

    private static void writeAeroTelemetry(RegistryFriendlyByteBuf buf, AeroTelemetry p) {
        buf.writeVarInt(p.entityId());
        buf.writeUUID(p.instanceId());
        AeroStatus s = p.status();
        buf.writeBoolean(s != null);
        if (s == null) {
            return;
        }
        buf.writeFloat(s.airspeed()).writeFloat(s.aoaDeg()).writeFloat(s.sideslipDeg())
                .writeFloat(s.yawRateDeg());
        buf.writeFloat(s.pitchRateDeg()).writeFloat(s.rollRateDeg())
                .writeFloat(s.loadFactorG()).writeFloat(s.stallFactor());
        buf.writeBoolean(s.stalling()).writeBoolean(s.aeroActive());
    }

    private static AeroTelemetry readAeroTelemetry(RegistryFriendlyByteBuf buf) {
        return new AeroTelemetry(buf.readVarInt(), buf.readUUID(), buf.readBoolean()
                ? new AeroStatus(
                buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readBoolean(), buf.readBoolean()) : null);
    }

    private static void writeProgramState(RegistryFriendlyByteBuf buf, ProgramState p) {
        buf.writeVarInt(p.entityId());
        buf.writeUUID(p.instanceId());
        writeProgram(buf, p.program());
    }

    private static ProgramState readProgramState(RegistryFriendlyByteBuf buf) {
        return new ProgramState(buf.readVarInt(), buf.readUUID(), readProgram(buf));
    }

    private static void writeShipThrottleCut(RegistryFriendlyByteBuf buf, ShipThrottleCut p) {
        buf.writeUUID(p.instanceId());
        buf.writeBoolean(p.forward());
    }

    private static ShipThrottleCut readShipThrottleCut(RegistryFriendlyByteBuf buf) {
        return new ShipThrottleCut(buf.readUUID(), buf.readBoolean());
    }
}
