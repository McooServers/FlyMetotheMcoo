package dev.flymetothemcoo.adapter262;

import dev.flymetothemcoo.adapter262.net.VehicleProtocol;
import dev.flymetothemcoo.api.GroundWheelTelemetry;
import dev.flymetothemcoo.api.WheelTelemetry;
import dev.flymetothemcoo.core.physics.WheelFeedback;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Optional, pilot-only channel. Fixed four-wheel payload; never extends a legacy frame.
 *
 * @since 1.11
 */
public record PilotWheelFeedback(UUID instanceId, GroundWheelTelemetry frame) implements CustomPacketPayload {
    public static final Type<PilotWheelFeedback> TYPE = new Type<>(VehicleProtocol.v4("pilot_wheel_feedback"));
    /** Wire codec; the layout is fixed and must stay byte-compatible. @since 1.11 */
    static final StreamCodec<FriendlyByteBuf, PilotWheelFeedback> CODEC = StreamCodec.ofMember(
            PilotWheelFeedback::write, PilotWheelFeedback::read);

    @Override public Type<PilotWheelFeedback> type() { return TYPE; }

    /**
     * Snapshots the server observer into the wire frame.
     *
     * @param instance server-issued vehicle instance UUID
     * @param id proxy entity id
     * @param tick server world {@code gameTime}
     * @param state live wheel observer; must be valid and finite
     * @return an immutable four-wheel frame in FL, FR, RL, RR order
     * @throws IllegalArgumentException when the observer has no valid sample
     * @since 1.11
     */
    public static PilotWheelFeedback snapshot(UUID instance, int id, long tick, WheelFeedback state) {
        if (!state.valid() || tick < 0 || !Float.isFinite(state.yawRate())) {
            throw new IllegalArgumentException("Invalid wheel feedback state");
        }
        return new PilotWheelFeedback(instance, new GroundWheelTelemetry(id, tick, state.spinning(),
                state.yawRate(), List.of(
                        new WheelTelemetry(state.grounded(0), state.driven(0), state.locked(0), state.slip(0)),
                        new WheelTelemetry(state.grounded(1), state.driven(1), state.locked(1), state.slip(1)),
                        new WheelTelemetry(state.grounded(2), state.driven(2), state.locked(2), state.slip(2)),
                        new WheelTelemetry(state.grounded(3), state.driven(3), state.locked(3), state.slip(3)))));
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeUUID(instanceId);
        buf.writeVarInt(frame.entityId());
        buf.writeVarLong(frame.physicsTick());
        buf.writeBoolean(frame.spinning());
        buf.writeFloat(frame.yawRateDegPerSec());
        for (var w : frame.wheels()) {
            buf.writeByte((w.grounded() ? 1 : 0) | (w.driven() ? 2 : 0) | (w.locked() ? 4 : 0));
            buf.writeShort(Math.round(w.slipRatio() * 32767));
        }
    }

    private static PilotWheelFeedback read(FriendlyByteBuf buf) {
        UUID instance = buf.readUUID();
        int id = buf.readVarInt();
        long tick = buf.readVarLong();
        if (tick < 0) throw new IllegalArgumentException("Invalid physics tick");
        boolean spin = buf.readBoolean();
        float yaw = buf.readFloat();
        if (!Float.isFinite(yaw)) throw new IllegalArgumentException("Invalid yaw rate");
        var wheels = new ArrayList<WheelTelemetry>(4);
        for (int i = 0; i < 4; i++) {
            int flags = buf.readUnsignedByte();
            if (flags > 7) throw new IllegalArgumentException("Invalid wheel flags");
            boolean grounded = (flags & 1) != 0;
            boolean driven = (flags & 2) != 0;
            boolean locked = (flags & 4) != 0;
            // readShort() can return -32768; dividing by 32767 would exceed the contract bound.
            float slip = Math.clamp(buf.readShort() / 32767f, -1f, 1f);
            if (!grounded && (locked || slip != 0f)) {
                throw new IllegalArgumentException("Invalid grounded wheel state");
            }
            wheels.add(new WheelTelemetry(grounded, driven, locked, slip));
        }
        return new PilotWheelFeedback(instance, new GroundWheelTelemetry(id, tick, spin, yaw, wheels));
    }
}
