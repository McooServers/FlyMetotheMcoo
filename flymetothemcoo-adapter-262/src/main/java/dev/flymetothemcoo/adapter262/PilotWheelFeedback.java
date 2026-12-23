package dev.flymetothemcoo.adapter262;

import dev.flymetothemcoo.adapter262.net.VehicleProtocol;
import dev.flymetothemcoo.api.GroundWheelTelemetry;
import dev.flymetothemcoo.api.WheelTelemetry;
import dev.flymetothemcoo.core.physics.WheelFeedback;
import java.util.ArrayList;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Optional, pilot-only channel. Fixed four-wheel payload; never extends a legacy frame. */
public record PilotWheelFeedback(UUID instanceId, GroundWheelTelemetry frame) implements CustomPacketPayload {
    public static final Type<PilotWheelFeedback> TYPE = new Type<>(VehicleProtocol.v4("pilot_wheel_feedback"));
    static final StreamCodec<FriendlyByteBuf, PilotWheelFeedback> CODEC = StreamCodec.ofMember(
            PilotWheelFeedback::write, PilotWheelFeedback::read);

    @Override public Type<PilotWheelFeedback> type() { return TYPE; }

    public static PilotWheelFeedback snapshot(UUID instance, int id, long tick, WheelFeedback state) {
        var wheels = new ArrayList<WheelTelemetry>(4);
        for (int i = 0; i < 4; i++) {
            wheels.add(new WheelTelemetry(state.grounded(i), state.driven(i), state.locked(i), state.slip(i)));
        }
        return new PilotWheelFeedback(instance, new GroundWheelTelemetry(id, tick, state.spinning(),
                state.yawRate(), wheels));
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
        boolean spin = buf.readBoolean();
        float yaw = buf.readFloat();
        var wheels = new ArrayList<WheelTelemetry>(4);
        for (int i = 0; i < 4; i++) {
            int flags = buf.readUnsignedByte();
            if (flags > 7) throw new IllegalArgumentException("Invalid wheel flags");
            wheels.add(new WheelTelemetry((flags & 1) != 0, (flags & 2) != 0, (flags & 4) != 0,
                    buf.readShort() / 32767f));
        }
        return new PilotWheelFeedback(instance, new GroundWheelTelemetry(id, tick, spin, yaw, wheels));
    }
}
