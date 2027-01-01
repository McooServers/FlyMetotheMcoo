package dev.flymetothemcoo.adapter262;

import dev.flymetothemcoo.adapter262.net.VehicleProtocol;
import dev.flymetothemcoo.api.AeroParams;
import dev.flymetothemcoo.api.AeroStatus;
import dev.flymetothemcoo.api.RotorStatus;
import dev.flymetothemcoo.api.ShipProgram;
import dev.flymetothemcoo.core.VehicleInput;
import dev.flymetothemcoo.core.actuator.ActuatorConfig;
import dev.flymetothemcoo.core.actuator.DoorConfig;
import dev.flymetothemcoo.core.actuator.DoorHitbox;
import dev.flymetothemcoo.core.actuator.LandingGearConfig;
import dev.flymetothemcoo.core.actuator.LightsConfig;
import dev.flymetothemcoo.core.appearance.VehicleAppearance;
import dev.flymetothemcoo.core.ia.LoopSoundProfile;
import dev.flymetothemcoo.core.ia.ModelConfig;
import dev.flymetothemcoo.core.ia.TrailEmitterConfig;
import dev.flymetothemcoo.core.pack.PackSecurity;
import dev.flymetothemcoo.core.physics.GroundTuningAxes;
import dev.flymetothemcoo.core.physics.VehicleTuning;
import dev.flymetothemcoo.core.render.PropellerBlurConfig;
import dev.flymetothemcoo.core.render.RenderConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
/**
 * Fabric payload types for the vehicle control, HUD, proxy config, and flight telemetry channels.
 * All S2C payloads are gated by {@code ServerPlayNetworking.canSend} so vanilla clients never
 * receive custom vehicle packets.
 *
 * <p>The record declarations and their {@code v4/*} type identifiers live here; the binary
 * encoding/decoding bodies live in {@link ProxyConfigCodec}, {@link ProxyTelemetryCodec} and
 * {@link VehicleControlCodec}, which keep the wire layout byte-identical.</p>
 */
public final class VehicleNetworking {
    private VehicleNetworking() {
    }
    public static void register() {
        PayloadTypeRegistry.serverboundPlay().register(ControlPayload.TYPE, ControlPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ControlAxesPayload.TYPE, ControlAxesPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ControlRotorAxesPayload.TYPE, ControlRotorAxesPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(CollectiveControl.TYPE, CollectiveControl.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(RotorTelemetry.TYPE, RotorTelemetry.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(AeroTelemetry.TYPE, AeroTelemetry.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ControlSpaceshipAxesPayload.TYPE,
                ControlSpaceshipAxesPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ShipBoostPayload.TYPE, ShipBoostPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ShipCoastPayload.TYPE, ShipCoastPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ProgramControl.TYPE, ProgramControl.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ProgramState.TYPE, ProgramState.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(DismountPayload.TYPE, DismountPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ActuatorActionPayload.TYPE, ActuatorActionPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ControlGroundPayload.TYPE, ControlGroundPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(HornPayload.TYPE, HornPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(WheelSteeringPayload.TYPE, WheelSteeringPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(DriftPayload.TYPE, DriftPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(PedalPayload.TYPE, PedalPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ApplyGroundTuningPayload.TYPE,
                ApplyGroundTuningPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ApplyAppearancePayload.TYPE,
                ApplyAppearancePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ProxyAppearancePayload.TYPE,
                ProxyAppearancePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(HudPayload.TYPE, HudPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ShipThrottleCut.TYPE, ShipThrottleCut.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(PilotWheelFeedback.TYPE, PilotWheelFeedback.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ProxyGroundTelemetryPayload.TYPE,
                ProxyGroundTelemetryPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ProxyGroundConfigPayload.TYPE,
                ProxyGroundConfigPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(PilotTelemetryPayload.TYPE, PilotTelemetryPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ProxyFlightLimitsPayload.TYPE, ProxyFlightLimitsPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ProxyConfigPayload.TYPE, ProxyConfigPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ProxyModelRenderPayload.TYPE, ProxyModelRenderPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ProxySoundRevPayload.TYPE, ProxySoundRevPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ProxyTelemetryPayload.TYPE, ProxyTelemetryPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ProxyRemovePayload.TYPE, ProxyRemovePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ProxyFlightParamsPayload.TYPE, ProxyFlightParamsPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ProxyAeroParamsPayload.TYPE,
                ProxyAeroParamsPayload.CODEC);
    }
    public record ActuatorActionPayload(int entityId, int action, int targetIndex, int requestId)
            implements CustomPacketPayload {
        public static final int ACTION_TOGGLE_DOOR = 0;
        public static final int ACTION_CLOSE_ALL_DOORS = 1;
        public static final int ACTION_TOGGLE_LIGHTS = 2;
        public static final int ACTION_TOGGLE_GEAR = 3;
        public static final int ACTION_TOGGLE_AMBIENT = 4;
        public static final int ACTION_TOGGLE_SMOKE = 5;
        public static final int ACTION_TOGGLE_AFTERBURNER = 6;
        public static final int MAX_ACTION = ACTION_TOGGLE_AFTERBURNER;
        public static final Type<ActuatorActionPayload> TYPE =
                new Type<>(VehicleProtocol.v4("actuator_action"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ActuatorActionPayload> CODEC =
                VehicleControlCodec.ACTUATOR_ACTION;
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record DoorSync(String id, String variable, int moveTicks, float reach,
                           DoorHitbox closedHitbox, DoorHitbox openHitbox,
                           boolean autoCloseOnMount, boolean autoCloseOnEngineStart,
                           String openSound, String closeSound) {
        public static DoorSync from(DoorConfig door) {
            return new DoorSync(door.id(), door.variable(), door.moveTicks(), door.reach(),
                    door.closedHitbox(), door.openHitbox(), door.autoCloseOnMount(),
                    door.autoCloseOnEngineStart(), door.openSound(), door.closeSound());
        }
        public DoorConfig toConfig() {
            return new DoorConfig(id, variable, moveTicks, reach, closedHitbox, openHitbox,
                    autoCloseOnMount, autoCloseOnEngineStart, openSound, closeSound);
        }
    }
    public record LightsSync(boolean enabled, boolean defaultOn, String lightsSha256, float lodDistance) {
        public static final LightsSync NONE =
                new LightsSync(false, false, "", LightsConfig.DEFAULT_LOD_DISTANCE);
    }
    public record GearSync(boolean enabled, boolean deployedByDefault, String gearVariable,
                           String hatchVariable, int moveTicks) {
        public static final GearSync NONE = new GearSync(false, true,
                LandingGearConfig.DEFAULT_GEAR_VARIABLE, LandingGearConfig.DEFAULT_HATCH_VARIABLE,
                LandingGearConfig.DEFAULT_MOVE_TICKS);
    }
    public record ActuatorSync(List<DoorSync> doors, LightsSync lights, GearSync landingGear) {
        public static final ActuatorSync NONE = new ActuatorSync(List.of(), LightsSync.NONE, GearSync.NONE);

        public ActuatorSync {
            List<DoorSync> normalized = new ArrayList<>();
            if (doors != null) for (DoorSync door : doors) {
                if (normalized.size() >= PackSecurity.MAX_DOORS) break;
                if (door != null) normalized.add(door);
            }
            doors = List.copyOf(normalized);
            lights = lights == null ? LightsSync.NONE : lights;
            landingGear = landingGear == null ? GearSync.NONE : landingGear;
        }

        public static ActuatorSync from(ActuatorConfig config, String lightsSha256) {
            ActuatorConfig c = config == null ? ActuatorConfig.NONE : config;
            List<DoorSync> doors = new ArrayList<>();
            for (DoorConfig door : c.doors()) doors.add(DoorSync.from(door));
            LightsConfig lights = c.lights();
            GearSync gear = new GearSync(c.landingGear().enabled(), c.landingGear().deployedByDefault(),
                    c.landingGear().gearVariable(), c.landingGear().hatchVariable(),
                    c.landingGear().moveTicks());
            return new ActuatorSync(doors, new LightsSync(lights.enabled(), lights.defaultOn(),
                    lightsSha256 == null ? "" : lightsSha256, lights.lodDistance()), gear);
        }
    }
    public record PropellerBlurSync(String bladeBone, String blurBone, float blurStart, float blurFull) {
        public static PropellerBlurSync from(PropellerBlurConfig config) {
            return new PropellerBlurSync(config.bladeBone(), config.blurBone(),
                    config.blurStart(), config.blurFull());
        }
    }
    public record RenderSync(List<String> translucentParts, List<PropellerBlurSync> propellerBlurs) {
        public static final RenderSync DEFAULT = new RenderSync(List.of(), List.of());

        public RenderSync {
            translucentParts = translucentParts == null ? List.of()
                    : List.copyOf(translucentParts.subList(0,
                    Math.min(translucentParts.size(), PackSecurity.MAX_TRANSLUCENT_PARTS)));
            List<PropellerBlurSync> blurs = new ArrayList<>();
            if (propellerBlurs != null) for (PropellerBlurSync blur : propellerBlurs) {
                if (blurs.size() >= PackSecurity.MAX_PROPELLER_BLURS) break;
                if (blur != null) blurs.add(blur);
            }
            propellerBlurs = List.copyOf(blurs);
        }

        public static RenderSync from(RenderConfig config) {
            RenderConfig c = config == null ? RenderConfig.DEFAULT : config;
            List<PropellerBlurSync> blurs = new ArrayList<>();
            for (PropellerBlurConfig blur : c.propellerBlurs()) blurs.add(PropellerBlurSync.from(blur));
            return new RenderSync(c.translucentParts(), blurs);
        }
    }
    public record ControlPayload(int seq, float throttle, float steer, float pitch, boolean brake)
            implements CustomPacketPayload {
        public static final Type<ControlPayload> TYPE = new Type<>(VehicleProtocol.v4("control"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ControlPayload> CODEC =
                VehicleControlCodec.CONTROL;
        public VehicleInput toInput() { return new VehicleInput(seq, throttle, steer, pitch, brake); }
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record ControlGroundPayload(int seq, UUID instanceId, float throttle, float steer,
                                       boolean brake, boolean handbrake)
            implements CustomPacketPayload {
        public static final Type<ControlGroundPayload> TYPE =
                new Type<>(VehicleProtocol.v4("control_ground"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ControlGroundPayload> CODEC =
                VehicleControlCodec.CONTROL_GROUND;

        public ControlGroundPayload {
            instanceId = instanceId == null ? new UUID(0L, 0L) : instanceId;
            throttle = clampAxis(throttle);
            steer = clampAxis(steer);
        }

        public VehicleInput toInput() { return new VehicleInput(seq, throttle, steer, 0f, brake, handbrake); }
        private static float clampAxis(float value) {
            return Float.isFinite(value) ? Math.max(-1f, Math.min(1f, value)) : 0f;
        }
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record PedalPayload(ControlGroundPayload frame, float pressure) implements CustomPacketPayload {
        public static final Type<PedalPayload> TYPE = new Type<>(VehicleProtocol.v4("control_drift_pedals"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PedalPayload> CODEC = VehicleControlCodec.PEDAL;
        @Override public Type<PedalPayload> type() { return TYPE; }
    }

    /**
     * Client-to-server ground-tuning draft (Phase 7B Slice 2).
     *
     * <p>The client only submits a draft; the server re-validates ownership, the parked/grounded
     * timing gate, finite {@code [-1, 1]} axes, the pack's authored bounds and the optional
     * drivetrain before persisting anything. The dedicated handler uses its own token bucket, so
     * tuning never competes with the 20 Hz driving input budget.</p>
     */
    public record ApplyGroundTuningPayload(String instanceId, float gearRatio, float driftBalance,
                                           float brakeBias, float suspension, float steeringRatio,
                                           float diffSplit, float diffAccel, float diffCoast,
                                           String presetName, int requestId,
                                           GroundTuningAxes advanced)
            implements CustomPacketPayload {

        /** Legacy constructor: advanced axes default to stock, so old UI code compiles unchanged. */
        public ApplyGroundTuningPayload(String instanceId, float gearRatio, float driftBalance,
                                        float brakeBias, float suspension, float steeringRatio,
                                        float diffSplit, float diffAccel, float diffCoast,
                                        String presetName, int requestId) {
            this(instanceId, gearRatio, driftBalance, brakeBias, suspension, steeringRatio,
                    diffSplit, diffAccel, diffCoast, presetName, requestId,
                    GroundTuningAxes.STOCK);
        }
        public static final Type<ApplyGroundTuningPayload> TYPE =
                new Type<>(VehicleProtocol.v4("apply_ground_tuning"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ApplyGroundTuningPayload> CODEC =
                StreamCodec.of(
                        (buffer, payload) -> {
                            buffer.writeUtf(nullToEmpty(payload.instanceId()),
                                    VehicleProtocol.MAX_INSTANCE_ID_CHARS);
                            buffer.writeFloat(payload.gearRatio());
                            buffer.writeFloat(payload.driftBalance());
                            buffer.writeFloat(payload.brakeBias());
                            buffer.writeFloat(payload.suspension());
                            buffer.writeFloat(payload.steeringRatio());
                            buffer.writeFloat(payload.diffSplit());
                            buffer.writeFloat(payload.diffAccel());
                            buffer.writeFloat(payload.diffCoast());
                            buffer.writeUtf(nullToEmpty(payload.presetName()),
                                    VehicleTuning.MAX_PRESET_NAME_CHARS);
                            buffer.writeVarInt(payload.requestId());
                            GroundTuningAxes advanced = payload.advanced() == null
                                    ? GroundTuningAxes.STOCK : payload.advanced();
                            for (int axis = 0; axis < GroundTuningAxes.AXIS_COUNT; axis++) {
                                buffer.writeFloat(advanced.axis(axis));
                            }
                        },
                        buffer -> {
                            String instanceId = dev.flymetothemcoo.adapter262.net.ProtocolStrings
                                    .readBounded(buffer, VehicleProtocol.MAX_INSTANCE_ID_CHARS);
                            float gearRatio = buffer.readFloat();
                            float driftBalance = buffer.readFloat();
                            float brakeBias = buffer.readFloat();
                            float suspension = buffer.readFloat();
                            float steeringRatio = buffer.readFloat();
                            float diffSplit = buffer.readFloat();
                            float diffAccel = buffer.readFloat();
                            float diffCoast = buffer.readFloat();
                            String presetName = dev.flymetothemcoo.adapter262.net.ProtocolStrings
                                    .readBounded(buffer, VehicleTuning.MAX_PRESET_NAME_CHARS);
                            int requestId = buffer.readVarInt();
                            float[] advanced = new float[GroundTuningAxes.AXIS_COUNT];
                            if (buffer.isReadable(GroundTuningAxes.AXIS_COUNT * Float.BYTES)) {
                                for (int axis = 0; axis < GroundTuningAxes.AXIS_COUNT; axis++) {
                                    advanced[axis] = buffer.readFloat();
                                }
                            }
                            return new ApplyGroundTuningPayload(instanceId, gearRatio, driftBalance,
                                    brakeBias, suspension, steeringRatio, diffSplit, diffAccel,
                                    diffCoast, presetName, requestId,
                                    GroundTuningAxes.fromArray(advanced, 0));
                        });

        public ApplyGroundTuningPayload {
            instanceId = instanceId == null ? "" : instanceId;
            presetName = presetName == null ? "" : presetName;
            advanced = advanced == null ? GroundTuningAxes.STOCK : advanced;
        }

        /** {@return true when every legacy and advanced axis is finite and inside [-1, 1]} */
        public boolean hasValidAxes() {
            return validAxis(gearRatio) && validAxis(driftBalance) && validAxis(brakeBias)
                    && validAxis(suspension) && validAxis(steeringRatio) && validAxis(diffSplit)
                    && validAxis(diffAccel) && validAxis(diffCoast) && advanced.hasValidAxes();
        }

        /** Builds the server-side immutable tuning request from this wire payload. */
        public VehicleTuning toTuning() {
            return new VehicleTuning(gearRatio, driftBalance, brakeBias, suspension,
                    steeringRatio, diffSplit, diffAccel, diffCoast, presetName, advanced);
        }

        private static boolean validAxis(float value) {
            return Float.isFinite(value) && value >= -1f && value <= 1f;
        }

        private static String nullToEmpty(String value) {
            return value == null ? "" : value;
        }

        @Override
        public Type<ApplyGroundTuningPayload> type() {
            return TYPE;
        }
    }
    /**
     * Client-to-server appearance draft ({@code v4/apply_appearance}).
     *
     * <p>Recoloring is free: the server re-validates ownership, rate/replay, normalizes every
     * value through {@link VehicleAppearance#sanitize} and persists the result. A GROUND vehicle
     * silently loses the AIR-only smoke toggle.</p>
     */
    public record ApplyAppearancePayload(String instanceId, String requestId,
                                         VehicleAppearance appearance)
            implements CustomPacketPayload {
        public static final Type<ApplyAppearancePayload> TYPE =
                new Type<>(VehicleProtocol.v4("apply_appearance"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ApplyAppearancePayload> CODEC =
                StreamCodec.of(
                        (buffer, payload) -> {
                            buffer.writeUtf(payload.instanceId() == null ? ""
                                    : payload.instanceId(), VehicleProtocol.MAX_INSTANCE_ID_CHARS);
                            buffer.writeUtf(payload.requestId() == null ? ""
                                    : payload.requestId(), VehicleProtocol.MAX_REQUEST_ID_CHARS);
                            dev.flymetothemcoo.adapter262.net.AppearanceCodec.write(
                                    buffer, payload.appearance());
                        },
                        buffer -> new ApplyAppearancePayload(
                                dev.flymetothemcoo.adapter262.net.ProtocolStrings.readBounded(
                                        buffer, VehicleProtocol.MAX_INSTANCE_ID_CHARS),
                                dev.flymetothemcoo.adapter262.net.ProtocolStrings.readBounded(
                                        buffer, VehicleProtocol.MAX_REQUEST_ID_CHARS),
                                dev.flymetothemcoo.adapter262.net.AppearanceCodec.read(buffer)));

        public ApplyAppearancePayload {
            instanceId = instanceId == null ? "" : instanceId;
            requestId = requestId == null ? "" : requestId;
            appearance = appearance == null ? VehicleAppearance.DEFAULT : appearance;
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Server-to-client authoritative appearance for one proxy ({@code v4/proxy_appearance}).
     *
     * <p>Sent only to tracking modded clients (always through {@code canSend}) when tracking
     * starts and whenever the appearance/hot toggles change. Never folded into 10 Hz telemetry.</p>
     */
    public record ProxyAppearancePayload(int entityId, UUID ownerId, VehicleAppearance appearance)
            implements CustomPacketPayload {
        public static final Type<ProxyAppearancePayload> TYPE =
                new Type<>(VehicleProtocol.v4("proxy_appearance"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ProxyAppearancePayload> CODEC =
                StreamCodec.of(
                        (buffer, payload) -> {
                            buffer.writeVarInt(payload.entityId());
                            buffer.writeUUID(payload.ownerId() == null
                                    ? new UUID(0L, 0L) : payload.ownerId());
                            dev.flymetothemcoo.adapter262.net.AppearanceCodec.write(
                                    buffer, payload.appearance());
                        },
                        buffer -> new ProxyAppearancePayload(buffer.readVarInt(), buffer.readUUID(),
                                dev.flymetothemcoo.adapter262.net.AppearanceCodec.read(buffer)));

        public ProxyAppearancePayload {
            appearance = appearance == null ? VehicleAppearance.DEFAULT : appearance;
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record DriftPayload(ControlGroundPayload frame) implements CustomPacketPayload {
        public static final Type<DriftPayload> TYPE = new Type<>(VehicleProtocol.v4("control_drift"));
        public static final StreamCodec<RegistryFriendlyByteBuf, DriftPayload> CODEC = VehicleControlCodec.DRIFT;
        @Override public Type<DriftPayload> type() { return TYPE; }
    }
    public record WheelSteeringPayload(boolean enabled) implements CustomPacketPayload {
        public static final Type<WheelSteeringPayload> TYPE = new Type<>(VehicleProtocol.v4("wheel_steering"));
        public static final StreamCodec<RegistryFriendlyByteBuf, WheelSteeringPayload> CODEC =
                VehicleControlCodec.WHEEL_STEERING;
        @Override public Type<WheelSteeringPayload> type() { return TYPE; }
    }
    public record HornPayload(int seq) implements CustomPacketPayload {
        public static final Type<HornPayload> TYPE = new Type<>(VehicleProtocol.v4("horn"));
        public static final StreamCodec<RegistryFriendlyByteBuf, HornPayload> CODEC = VehicleControlCodec.HORN;
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record ControlAxesPayload(int seq, UUID instanceId, float throttle, float yaw,
                                     float pitch, float roll, boolean brake)
            implements CustomPacketPayload {
        public static final Type<ControlAxesPayload> TYPE =
                new Type<>(VehicleProtocol.v4("control_axes"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ControlAxesPayload> CODEC =
                VehicleControlCodec.CONTROL_AXES;
        public VehicleInput toInput() { return VehicleInput.axes(seq, throttle, yaw, pitch, roll, brake); }
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record CollectiveControl(ControlAxesPayload axes) implements CustomPacketPayload {
        public static final Type<CollectiveControl> TYPE =
                new Type<>(VehicleProtocol.v4("control_rotor_collective"));
        public static final StreamCodec<RegistryFriendlyByteBuf, CollectiveControl> CODEC =
                VehicleControlCodec.COLLECTIVE;

        /** {@return whether this frame carries a usable instance id and in-range finite axes} */
        public boolean hasValidAxes() {
            if (axes == null || axes.instanceId() == null) return false;
            return unit(axes.throttle()) && signedUnit(axes.yaw())
                    && signedUnit(axes.pitch()) && signedUnit(axes.roll());
        }
        private static boolean unit(float value) { return Float.isFinite(value) && value >= 0f && value <= 1f; }
        private static boolean signedUnit(float value) {
            return Float.isFinite(value) && value >= -1f && value <= 1f;
        }
        @Override public Type<CollectiveControl> type() { return TYPE; }
    }
    public record RotorTelemetry(int entityId, UUID instanceId, RotorStatus status)
            implements CustomPacketPayload {
        public static final Type<RotorTelemetry> TYPE = new Type<>(VehicleProtocol.v4("rotor_status"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RotorTelemetry> CODEC =
                ProxyTelemetryCodec.ROTOR_TELEMETRY;
        @Override public Type<RotorTelemetry> type() { return TYPE; }
    }

    /**
     * Server-to-client fixed-wing aero telemetry ({@code v4/aero_status}, API 1.12).
     *
     * <p>Sent only to the pilot and tracking viewers of {@code FLIGHT_PROFILE_AIRPLANE} runtimes
     * that negotiated the optional channel. A {@code null} status is an explicit clear frame so
     * the client never keeps a stale instrument after landing, profile changes or removal.</p>
     */
    public record AeroTelemetry(int entityId, UUID instanceId, AeroStatus status)
            implements CustomPacketPayload {
        public static final Type<AeroTelemetry> TYPE = new Type<>(VehicleProtocol.v4("aero_status"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AeroTelemetry> CODEC =
                ProxyTelemetryCodec.AERO_TELEMETRY;

        public AeroTelemetry {
            instanceId = instanceId == null ? new UUID(0L, 0L) : instanceId;
        }

        @Override public Type<AeroTelemetry> type() { return TYPE; }
    }
    public record ControlRotorAxesPayload(ControlAxesPayload axes, float lateral)
            implements CustomPacketPayload {
        public static final Type<ControlRotorAxesPayload> TYPE =
                new Type<>(VehicleProtocol.v4("control_rotor_axes"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ControlRotorAxesPayload> CODEC =
                VehicleControlCodec.CONTROL_ROTOR_AXES;
        public VehicleInput toInput() {
            return VehicleInput.rotor(axes.seq(), axes.throttle(), axes.yaw(), axes.pitch(),
                    axes.roll(), lateral);
        }
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record ProgramControl(ControlSpaceshipAxesPayload frame, boolean boost, ShipProgram program)
            implements CustomPacketPayload {
        public static final Type<ProgramControl> TYPE =
                new Type<>(VehicleProtocol.v4("control_ship_program"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ProgramControl> CODEC =
                VehicleControlCodec.PROGRAM_CONTROL;
        @Override public Type<ProgramControl> type() { return TYPE; }
    }
    public record ProgramState(int entityId, UUID instanceId, ShipProgram program)
            implements CustomPacketPayload {
        public static final Type<ProgramState> TYPE = new Type<>(VehicleProtocol.v4("ship_program"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ProgramState> CODEC =
                ProxyTelemetryCodec.PROGRAM_STATE;
        @Override public Type<ProgramState> type() { return TYPE; }
    }
    public record ShipThrottleCut(UUID instanceId, boolean forward) implements CustomPacketPayload {
        public static final Type<ShipThrottleCut> TYPE =
                new Type<>(VehicleProtocol.v4("ship_throttle_cut"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ShipThrottleCut> CODEC =
                ProxyTelemetryCodec.SHIP_THROTTLE_CUT;
        @Override public Type<ShipThrottleCut> type() { return TYPE; }
    }
    public record ShipCoastPayload(ControlSpaceshipAxesPayload frame) implements CustomPacketPayload {
        public static final Type<ShipCoastPayload> TYPE =
                new Type<>(VehicleProtocol.v4("control_spaceship_coast"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ShipCoastPayload> CODEC =
                VehicleControlCodec.CONTROL_SPACESHIP_AXES.map(ShipCoastPayload::new, ShipCoastPayload::frame);
        @Override public Type<ShipCoastPayload> type() { return TYPE; }
    }
    public record ShipBoostPayload(ControlSpaceshipAxesPayload frame) implements CustomPacketPayload {
        public static final Type<ShipBoostPayload> TYPE =
                new Type<>(VehicleProtocol.v4("control_spaceship_boost"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ShipBoostPayload> CODEC =
                VehicleControlCodec.SHIP_BOOST;
        @Override public Type<ShipBoostPayload> type() { return TYPE; }
    }
    public record ControlSpaceshipAxesPayload(ControlAxesPayload axes, float longitudinal,
                                              float strafe, boolean bodyAxes)
            implements CustomPacketPayload {
        public static final Type<ControlSpaceshipAxesPayload> TYPE =
                new Type<>(VehicleProtocol.v4("control_spaceship_axes"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ControlSpaceshipAxesPayload> CODEC =
                VehicleControlCodec.CONTROL_SPACESHIP_AXES;
        public VehicleInput toInput() {
            var input = VehicleInput.spaceship(axes.seq(), axes.throttle(), axes.yaw(),
                    axes.pitch(), axes.roll(), longitudinal, strafe, bodyAxes);
            return bodyAxes && axes.brake() ? input.retainShipFlight() : input;
        }
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record DismountPayload(int seq) implements CustomPacketPayload {
        public static final Type<DismountPayload> TYPE = new Type<>(VehicleProtocol.v4("dismount"));
        public static final StreamCodec<RegistryFriendlyByteBuf, DismountPayload> CODEC =
                VehicleControlCodec.DISMOUNT;
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record HudPayload(float speed, float fuel, float maxFuel, float health, float maxHealth,
                             boolean powered, boolean afterburner, boolean lowFuelAlert,
                             boolean lowHealthAlert, boolean flightSimulator, float throttle,
                             float altitude) implements CustomPacketPayload {
        public HudPayload {
            throttle = Float.isFinite(throttle) ? Math.max(0f, Math.min(1f, throttle)) : 0f;
            altitude = Float.isFinite(altitude) ? altitude : 0f;
        }

        /** Compatibility constructor for pre-throttle call sites. */
        public HudPayload(float speed, float fuel, float maxFuel, float health, float maxHealth,
                          boolean powered, boolean afterburner, boolean lowFuelAlert,
                          boolean lowHealthAlert, boolean flightSimulator) {
            this(speed, fuel, maxFuel, health, maxHealth, powered, afterburner, lowFuelAlert,
                    lowHealthAlert, flightSimulator, 0f, 0f);
        }

        public static final Type<HudPayload> TYPE = new Type<>(VehicleProtocol.v4("hud"));
        public static final StreamCodec<RegistryFriendlyByteBuf, HudPayload> CODEC = ProxyTelemetryCodec.HUD;
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record PilotTelemetryPayload(UUID instanceId, ProxyTelemetryPayload telemetry, HudPayload hud)
            implements CustomPacketPayload {
        public static final Type<PilotTelemetryPayload> TYPE =
                new Type<>(VehicleProtocol.v4("pilot_telemetry"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PilotTelemetryPayload> CODEC =
                ProxyTelemetryCodec.PILOT_TELEMETRY;
        @Override public Type<PilotTelemetryPayload> type() { return TYPE; }
    }
    public record ProxyFlightLimitsPayload(int entityId, UUID instanceId, float stallSpeed,
            float maxSpeed, double maxAltitude, float maxPitch, float maxRoll,
            float collisionSafeSpeed, float groundTaxiSpeed) implements CustomPacketPayload {
        public static final Type<ProxyFlightLimitsPayload> TYPE =
                new Type<>(VehicleProtocol.v4("proxy_flight_limits"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ProxyFlightLimitsPayload> CODEC =
                ProxyConfigCodec.PROXY_FLIGHT_LIMITS;
        @Override public Type<ProxyFlightLimitsPayload> type() { return TYPE; }
    }
    public record ProxyConfigPayload(
            int entityId, String definitionId, String modelFile,
            float hitboxWidth, float hitboxHeight, float seatX, float seatY, float seatZ,
            float camOffsetX, float camOffsetY, float camOffsetZ, float thirdPersonDistance,
            float yawSpeed, float pitchSpeed, float modelScale, float lodDistance, float eyeHeight,
            float thirdPersonYOffset, float thirdPersonPitchOffset, boolean mouseFlightEnabled,
            float mouseFlightSensitivity, float mouseFlightDeadzone, boolean airplane,
            String instanceId, boolean flightSimulatorSupported, boolean flightSimulatorToggle,
            List<TrailEmitterConfig> trails, String engineSound, String engineStartSound,
            float soundVolume, float soundPitch, ActuatorSync actuators, RenderSync render,
            LoopSoundProfile loopProfile, Map<String, String> soundAssetSha256,
            List<TrailEmitterConfig> smokeEmitters)
            implements CustomPacketPayload {
        public ProxyConfigPayload {
            trails = ProxyConfigNormalizer.trails(trails);
            smokeEmitters = ProxyConfigNormalizer.smokeEmitters(smokeEmitters);
            engineSound = ProxyConfigNormalizer.sound(engineSound);
            engineStartSound = ProxyConfigNormalizer.sound(engineStartSound);
            soundVolume = ProxyConfigNormalizer.soundVolume(soundVolume);
            soundPitch = ProxyConfigNormalizer.soundPitch(soundPitch);
            actuators = actuators == null ? ActuatorSync.NONE : actuators;
            render = render == null ? RenderSync.DEFAULT : render;
            loopProfile = loopProfile == null ? LoopSoundProfile.NONE : loopProfile;
            soundAssetSha256 = ProxyConfigNormalizer.soundAssets(soundAssetSha256);
        }

        /**
         * Compatibility constructor matching the pre-smoke-emitter canonical surface (all fields
         * except the optional tail block).
         */
        public ProxyConfigPayload(int entityId, String definitionId, String modelFile,
                float hitboxWidth, float hitboxHeight, float seatX, float seatY, float seatZ,
                float camOffsetX, float camOffsetY, float camOffsetZ, float thirdPersonDistance,
                float yawSpeed, float pitchSpeed, float modelScale, float lodDistance, float eyeHeight,
                float thirdPersonYOffset, float thirdPersonPitchOffset, boolean mouseFlightEnabled,
                float mouseFlightSensitivity, float mouseFlightDeadzone, boolean airplane,
                String instanceId, boolean flightSimulatorSupported, boolean flightSimulatorToggle,
                List<TrailEmitterConfig> trails, String engineSound, String engineStartSound,
                float soundVolume, float soundPitch, ActuatorSync actuators, RenderSync render,
                LoopSoundProfile loopProfile, Map<String, String> soundAssetSha256) {
            this(entityId, definitionId, modelFile, hitboxWidth, hitboxHeight, seatX, seatY, seatZ,
                    camOffsetX, camOffsetY, camOffsetZ, thirdPersonDistance, yawSpeed, pitchSpeed,
                    modelScale, lodDistance, eyeHeight, thirdPersonYOffset, thirdPersonPitchOffset,
                    mouseFlightEnabled, mouseFlightSensitivity, mouseFlightDeadzone, airplane,
                    instanceId, flightSimulatorSupported, flightSimulatorToggle, trails, engineSound,
                    engineStartSound, soundVolume, soundPitch, actuators, render, loopProfile,
                    soundAssetSha256, List.of());
        }

        /** Compatibility constructor for call sites predating pack-configurable engine audio. */
        public ProxyConfigPayload(int entityId, String definitionId, String modelFile, float hitboxWidth,
                float hitboxHeight, float seatX, float seatY, float seatZ, float camOffsetX, float camOffsetY,
                float camOffsetZ, float thirdPersonDistance, float yawSpeed, float pitchSpeed, float modelScale,
                float lodDistance, float eyeHeight, float thirdPersonYOffset, float thirdPersonPitchOffset,
                boolean mouseFlightEnabled, float mouseFlightSensitivity, float mouseFlightDeadzone,
                boolean airplane, String instanceId, boolean flightSimulatorSupported,
                boolean flightSimulatorToggle, List<TrailEmitterConfig> trails) {
            this(entityId, definitionId, modelFile, hitboxWidth, hitboxHeight, seatX, seatY, seatZ, camOffsetX,
                    camOffsetY, camOffsetZ, thirdPersonDistance, yawSpeed, pitchSpeed, modelScale, lodDistance,
                    eyeHeight, thirdPersonYOffset, thirdPersonPitchOffset, mouseFlightEnabled,
                    mouseFlightSensitivity, mouseFlightDeadzone, airplane, instanceId, flightSimulatorSupported,
                    flightSimulatorToggle, trails, "", "", 0.35f, 1.0f, ActuatorSync.NONE, RenderSync.DEFAULT,
                    LoopSoundProfile.NONE, Map.of(), List.of());
        }

        /** Compatibility constructor for pre-actuator call sites with legacy audio fields. */
        public ProxyConfigPayload(int entityId, String definitionId, String modelFile,
                float hitboxWidth, float hitboxHeight, float seatX, float seatY, float seatZ,
                float camOffsetX, float camOffsetY, float camOffsetZ, float thirdPersonDistance,
                float yawSpeed, float pitchSpeed, float modelScale, float lodDistance, float eyeHeight,
                float thirdPersonYOffset, float thirdPersonPitchOffset, boolean mouseFlightEnabled,
                float mouseFlightSensitivity, float mouseFlightDeadzone, boolean airplane,
                String instanceId, boolean flightSimulatorSupported, boolean flightSimulatorToggle,
                List<TrailEmitterConfig> trails, String engineSound, String engineStartSound,
                float soundVolume, float soundPitch) {
            this(entityId, definitionId, modelFile, hitboxWidth, hitboxHeight, seatX, seatY, seatZ,
                    camOffsetX, camOffsetY, camOffsetZ, thirdPersonDistance, yawSpeed, pitchSpeed,
                    modelScale, lodDistance, eyeHeight, thirdPersonYOffset, thirdPersonPitchOffset,
                    mouseFlightEnabled, mouseFlightSensitivity, mouseFlightDeadzone, airplane,
                    instanceId, flightSimulatorSupported, flightSimulatorToggle, trails, engineSound,
                    engineStartSound, soundVolume, soundPitch, ActuatorSync.NONE, RenderSync.DEFAULT,
                    LoopSoundProfile.NONE, Map.of(), List.of());
        }

        public static final Type<ProxyConfigPayload> TYPE = new Type<>(VehicleProtocol.v4("proxy_config"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ProxyConfigPayload> CODEC =
                ProxyConfigCodec.PROXY_CONFIG;
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record ProxyModelRenderPayload(int entityId, float yawOffset, float originX,
            float originY, float originZ, String animationName, float animationSpeed)
            implements CustomPacketPayload {
        public static final int MAX_ANIMATION_NAME_CHARS = ModelConfig.MAX_ANIMATION_NAME_LENGTH;
        public static final ProxyModelRenderPayload DEFAULT =
                new ProxyModelRenderPayload(0, 0f, 0f, 0f, 0f, "", 1f);

        public ProxyModelRenderPayload {
            yawOffset = Float.isFinite(yawOffset)
                    ? Math.max(-ModelConfig.MAX_YAW_OFFSET, Math.min(ModelConfig.MAX_YAW_OFFSET, yawOffset))
                    : 0f;
            originX = clampOrigin(originX);
            originY = clampOrigin(originY);
            originZ = clampOrigin(originZ);
            animationName = animationName == null ? "" : animationName.trim();
            if (animationName.length() > MAX_ANIMATION_NAME_CHARS) {
                animationName = animationName.substring(0, MAX_ANIMATION_NAME_CHARS);
            }
            animationSpeed = Float.isFinite(animationSpeed)
                    ? Math.max(ModelConfig.MIN_ANIMATION_SPEED,
                    Math.min(ModelConfig.MAX_ANIMATION_SPEED, animationSpeed)) : 1f;
        }

        private static float clampOrigin(float value) {
            if (!Float.isFinite(value)) return 0f;
            return Math.max(-ModelConfig.MAX_ORIGIN_OFFSET, Math.min(ModelConfig.MAX_ORIGIN_OFFSET, value));
        }

        public static final Type<ProxyModelRenderPayload> TYPE =
                new Type<>(VehicleProtocol.v4("proxy_model_render"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ProxyModelRenderPayload> CODEC =
                ProxyConfigCodec.PROXY_MODEL_RENDER;
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record ProxySoundRevPayload(int entityId, String revKey, float revVolume, int revCooldownTicks)
            implements CustomPacketPayload {
        public static final int MAX_REV_KEY_CHARS = 64;
        public static final ProxySoundRevPayload NONE =
                new ProxySoundRevPayload(0, "", 1f, LoopSoundProfile.DEFAULT_REV_COOLDOWN_TICKS);

        public ProxySoundRevPayload {
            revKey = revKey == null ? "" : revKey.trim().toLowerCase(java.util.Locale.ROOT);
            if (revKey.length() > MAX_REV_KEY_CHARS) revKey = revKey.substring(0, MAX_REV_KEY_CHARS);
            if (!revKey.isEmpty() && !revKey.matches("^[a-z0-9_.-]+$")) revKey = "";
            revVolume = Float.isFinite(revVolume) ? Math.max(0f, Math.min(2f, revVolume)) : 1f;
            revCooldownTicks = revCooldownTicks <= 0
                    ? LoopSoundProfile.DEFAULT_REV_COOLDOWN_TICKS
                    : Math.min(revCooldownTicks, LoopSoundProfile.MAX_REV_COOLDOWN_TICKS);
        }

        public boolean enabled() { return !revKey.isEmpty(); }
        public static final Type<ProxySoundRevPayload> TYPE =
                new Type<>(VehicleProtocol.v4("proxy_sound_rev"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ProxySoundRevPayload> CODEC =
                ProxyConfigCodec.PROXY_SOUND_REV;
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record ProxyFlightParamsPayload(int entityId, String flightProfile, float engineSpeed,
            float yawSpeed, float pitchSpeed, float lift, float glideFactor, float rollFactor,
            float mass) implements CustomPacketPayload {
        public static final int MAX_PROFILE_LENGTH = 32;

        public ProxyFlightParamsPayload {
            flightProfile = normalizeProfile(flightProfile);
            engineSpeed = finiteOrZero(engineSpeed);
            yawSpeed = finiteOrZero(yawSpeed);
            pitchSpeed = finiteOrZero(pitchSpeed);
            lift = finiteOrZero(lift);
            glideFactor = finiteOrZero(glideFactor);
            rollFactor = finiteOrZero(rollFactor);
            mass = finiteOrZero(mass);
        }

        public static final Type<ProxyFlightParamsPayload> TYPE =
                new Type<>(VehicleProtocol.v4("proxy_flight_params"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ProxyFlightParamsPayload> CODEC =
                ProxyConfigCodec.PROXY_FLIGHT_PARAMS;
        private static String normalizeProfile(String value) {
            if (value == null) return "";
            String trimmed = value.trim();
            return trimmed.length() <= MAX_PROFILE_LENGTH
                    ? trimmed : trimmed.substring(0, MAX_PROFILE_LENGTH);
        }
        private static float finiteOrZero(float value) { return Float.isFinite(value) ? value : 0f; }
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /**
     * Static fixed-wing envelope for API 1.12 ({@link AeroParams}), including the five-axis
     * air-tuning projection. Sent only for {@code FLIGHT_PROFILE_AIRPLANE} runtimes; a {@code null}
     * {@code params} is the explicit clear frame used when a tracked vehicle stops being a fixed
     * wing.
     */
    public record ProxyAeroParamsPayload(int entityId, AeroParams params)
            implements CustomPacketPayload {
        /** Longest accepted instance UUID string. */
        public static final int MAX_INSTANCE_ID_CHARS = 64;
        /** Longest accepted definition identifier, matching the protocol-wide definition cap. */
        public static final int MAX_DEFINITION_ID_CHARS = VehicleProtocol.MAX_DEFINITION_ID_CHARS;

        public static final Type<ProxyAeroParamsPayload> TYPE =
                new Type<>(VehicleProtocol.v4("proxy_aero_params"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ProxyAeroParamsPayload> CODEC =
                ProxyConfigCodec.PROXY_AERO_PARAMS;

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record ProxyRemovePayload(int entityId, int reason) implements CustomPacketPayload {
        public static final int REASON_DESPAWN = 0, REASON_STORE = 1, REASON_D13 = 2, REASON_TRACKING = 3;
        public static final Type<ProxyRemovePayload> TYPE =
                new Type<>(VehicleProtocol.v4("proxy_remove"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ProxyRemovePayload> CODEC =
                ProxyConfigCodec.PROXY_REMOVE;
        public ProxyRemovePayload(int entityId) { this(entityId, REASON_DESPAWN); }
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record ProxyGroundConfigPayload(int entityId, String groundProfile, float maxForwardSpeed,
            float maxReverseSpeed, float stepHeight, float wheelRadius, float wheelbase,
            float trackWidth, float collisionSafeSpeed, boolean launchControlEnabled,
            float launchChargeSeconds, float launchSpeedRatio, boolean revSoundSupported)
            implements CustomPacketPayload {
        /** Longest accepted profile token ({@code OFFROAD}). */
        public static final int MAX_PROFILE_CHARS = 16;

        public ProxyGroundConfigPayload {
            groundProfile = normalizeProfile(groundProfile);
            maxForwardSpeed = finiteOrZero(maxForwardSpeed); maxReverseSpeed = finiteOrZero(maxReverseSpeed);
            stepHeight = finiteOrZero(stepHeight); wheelRadius = finiteOrZero(wheelRadius);
            wheelbase = finiteOrZero(wheelbase); trackWidth = finiteOrZero(trackWidth);
            collisionSafeSpeed = finiteOrZero(collisionSafeSpeed);
            launchChargeSeconds = finiteOrZero(launchChargeSeconds); launchSpeedRatio = finiteOrZero(launchSpeedRatio);
        }

        private static String normalizeProfile(String value) {
            if (value == null) return "";
            String normalized = value.trim().toUpperCase(java.util.Locale.ROOT);
            return switch (normalized) {
                case "STREET", "RACE", "OFFROAD" -> normalized;
                default -> "";
            };
        }

        private static float finiteOrZero(float value) { return Float.isFinite(value) ? value : 0f; }
        public static final Type<ProxyGroundConfigPayload> TYPE =
                new Type<>(VehicleProtocol.v4("proxy_ground_config"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ProxyGroundConfigPayload> CODEC =
                ProxyConfigCodec.PROXY_GROUND_CONFIG;
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record ProxyGroundTelemetryPayload(int entityId, float wheelSpinDeg, float wheelSteerDeg,
            float steeringWheelNorm, float forwardSpeedMps, float driftAngleDeg,
            float bodyPitchDynDeg, float bodyRollDynDeg, float suspensionFl, float suspensionFr,
            float suspensionRl, float suspensionRr, int flags) implements CustomPacketPayload {
        public static final int FLAG_BRAKING = 1, FLAG_REVERSING = 2, FLAG_HANDBRAKING = 4,
                FLAG_DRIFTING = 8, FLAG_ON_GROUND = 16;
        public static final int FLAG_MASK = FLAG_BRAKING | FLAG_REVERSING | FLAG_HANDBRAKING
                | FLAG_DRIFTING | FLAG_ON_GROUND;
        /** Launch charge quantised into 8 bits above the legacy flag mask (old clients ignore). */
        public static final int LAUNCH_SHIFT = 5, LAUNCH_MAX = 0xFF;
        public static final int FLAG_LAUNCH_MASK = LAUNCH_MAX << LAUNCH_SHIFT;
        /** Automatic signal bits above the launch-charge byte (P6-8 batch 14). */
        public static final int FLAG_TURN_LEFT = 1 << 13, FLAG_TURN_RIGHT = 1 << 14, FLAG_HAZARD = 1 << 15;
        public static final int FLAG_SIGNAL_MASK = FLAG_TURN_LEFT | FLAG_TURN_RIGHT | FLAG_HAZARD;
        public static final int FLAG_ALL_MASK = FLAG_MASK | FLAG_LAUNCH_MASK | FLAG_SIGNAL_MASK;

        public ProxyGroundTelemetryPayload {
            // Wheel angle is monotonic and may exceed one revolution, so it is only made finite.
            wheelSpinDeg = finiteOrZero(wheelSpinDeg); wheelSteerDeg = finiteOrZero(wheelSteerDeg);
            steeringWheelNorm = clampUnit(steeringWheelNorm);
            forwardSpeedMps = finiteOrZero(forwardSpeedMps); driftAngleDeg = finiteOrZero(driftAngleDeg);
            bodyPitchDynDeg = finiteOrZero(bodyPitchDynDeg); bodyRollDynDeg = finiteOrZero(bodyRollDynDeg);
            suspensionFl = finiteOrZero(suspensionFl); suspensionFr = finiteOrZero(suspensionFr);
            suspensionRl = finiteOrZero(suspensionRl); suspensionRr = finiteOrZero(suspensionRr);
            flags &= FLAG_ALL_MASK;
        }

        public boolean braking() { return (flags & FLAG_BRAKING) != 0; }
        public boolean reversing() { return (flags & FLAG_REVERSING) != 0; }
        public boolean handbraking() { return (flags & FLAG_HANDBRAKING) != 0; }
        public boolean drifting() { return (flags & FLAG_DRIFTING) != 0; }
        public boolean onGround() { return (flags & FLAG_ON_GROUND) != 0; }
        /** Automatic left indicator or hazard state. */
        public boolean turnLeft() { return (flags & FLAG_TURN_LEFT) != 0; }
        /** Automatic right indicator or hazard state. */
        public boolean turnRight() { return (flags & FLAG_TURN_RIGHT) != 0; }
        /** Automatic hazard state from durability below 20%. */
        public boolean hazard() { return (flags & FLAG_HAZARD) != 0; }
        /** Launch-control charge decoded from the upper flag bits without changing the wire layout. */
        public float launchCharge() { return ((flags >>> LAUNCH_SHIFT) & LAUNCH_MAX) / (float) LAUNCH_MAX; }

        /** Encodes a 0..1 charge into the flag word for the existing telemetry frame. */
        public static int encodeLaunchCharge(float charge) {
            float clamped = Float.isFinite(charge) ? Math.max(0f, Math.min(1f, charge)) : 0f;
            return Math.round(clamped * LAUNCH_MAX) << LAUNCH_SHIFT;
        }

        /** Reconstructs the scalar total speed from the signed forward speed and slip angle. */
        public float speedMps() {
            double radians = Math.toRadians(driftAngleDeg);
            double cosine = Math.max(0.5, Math.cos(radians));
            return (float) Math.min(Short.MAX_VALUE, Math.abs(forwardSpeedMps) / cosine);
        }

        public static final Type<ProxyGroundTelemetryPayload> TYPE =
                new Type<>(VehicleProtocol.v4("proxy_ground_telemetry"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ProxyGroundTelemetryPayload> CODEC =
                ProxyTelemetryCodec.PROXY_GROUND_TELEMETRY;
        private static float clampUnit(float value) {
            return Float.isFinite(value) ? Math.max(-1f, Math.min(1f, value)) : 0f;
        }
        private static float finiteOrZero(float value) { return Float.isFinite(value) ? value : 0f; }
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record ProxyTelemetryPayload(int entityId, int serverTick, double x, double y, double z,
            float yaw, float pitch, float roll, float enginePower, float engineTarget,
            float pressingX, float pressingY, float pressingZ, float vx, float vy, float vz,
            boolean onGround, boolean afterburner, boolean lowFuelAlert, boolean lowHealthAlert,
            boolean flightSimulator, int actuatorFlags) implements CustomPacketPayload {
        /** Compatibility constructor for call sites predating actuator state sync. */
        public ProxyTelemetryPayload(int entityId, int serverTick, double x, double y, double z,
                float yaw, float pitch, float roll, float enginePower, float engineTarget,
                float pressingX, float pressingY, float pressingZ, float vx, float vy, float vz,
                boolean onGround, boolean afterburner, boolean lowFuelAlert, boolean lowHealthAlert,
                boolean flightSimulator) {
            this(entityId, serverTick, x, y, z, yaw, pitch, roll, enginePower, engineTarget,
                    pressingX, pressingY, pressingZ, vx, vy, vz, onGround, afterburner,
                    lowFuelAlert, lowHealthAlert, flightSimulator, 0);
        }

        /** Compatibility constructor for call sites predating authoritative server-tick stamps. */
        public ProxyTelemetryPayload(int entityId, double x, double y, double z, float yaw,
                float pitch, float roll, float enginePower, float engineTarget, float pressingX,
                float pressingY, float pressingZ, float vx, float vy, float vz, boolean onGround,
                boolean afterburner, boolean lowFuelAlert, boolean lowHealthAlert,
                boolean flightSimulator) {
            this(entityId, 0, x, y, z, yaw, pitch, roll, enginePower, engineTarget, pressingX,
                    pressingY, pressingZ, vx, vy, vz, onGround, afterburner, lowFuelAlert,
                    lowHealthAlert, flightSimulator);
        }

        public static final Type<ProxyTelemetryPayload> TYPE =
                new Type<>(VehicleProtocol.v4("proxy_telemetry"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ProxyTelemetryPayload> CODEC =
                ProxyTelemetryCodec.PROXY_TELEMETRY;
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
