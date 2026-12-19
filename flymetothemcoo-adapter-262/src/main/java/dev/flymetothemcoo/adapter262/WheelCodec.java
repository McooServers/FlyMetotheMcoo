package dev.flymetothemcoo.adapter262;

import dev.flymetothemcoo.adapter262.VehicleNetworking.GroundWheelsPayload;
import dev.flymetothemcoo.api.GroundWheelTelemetry;
import dev.flymetothemcoo.api.WheelTelemetry;
import java.util.ArrayList;
import net.minecraft.network.RegistryFriendlyByteBuf;

/** Block collision tops have normal +Y. Relative X/Z preserve precision at the world border. */
final class WheelCodec {
    private WheelCodec() {}

    static void write(RegistryFriendlyByteBuf buf, GroundWheelsPayload packet) {
        var frame = packet.frame();
        var wheels = frame.wheels();
        if (wheels.isEmpty() || wheels.size() > 16) throw new IllegalArgumentException("wheel count");
        buf.writeUUID(packet.instanceId());
        buf.writeVarInt(frame.entityId());
        buf.writeVarLong(frame.physicsTick());
        buf.writeByte(wheels.size());
        var origin = wheels.getFirst();
        buf.writeDouble(origin.contactX());
        buf.writeDouble(origin.contactZ());
        for (var w : wheels) {
            buf.writeByte((w.grounded()?1:0) | (w.driven()?2:0) | (w.locked()?4:0));
            buf.writeFloat((float)(w.contactX() - origin.contactX()));
            buf.writeFloat((float)w.contactY());
            buf.writeFloat((float)(w.contactZ() - origin.contactZ()));
            buf.writeShort(Math.round(w.steerAngleDeg() * 100));
            buf.writeFloat(w.angularVelocity());
            buf.writeShort(Math.round(w.wheelRadius() * 10000));
            buf.writeShort(Math.round(w.wheelWidth() * 10000));
            buf.writeShort(Math.round(w.slipRatio() * 32767));
            buf.writeShort(Math.round(w.slipAngleDeg() * 100));
            buf.writeByte(Math.round(w.gripUsage() * 255));
            buf.writeFloat(w.normalLoad());
            buf.writeByte(Math.round(w.suspensionCompression() * 255));
            buf.writeShort(Math.round(w.frictionCoefficient() * 10000));
            buf.writeFloat(w.slipPower());
        }
    }

    static GroundWheelsPayload read(RegistryFriendlyByteBuf buf) {
        var instance = buf.readUUID();
        int id = buf.readVarInt();
        long tick = buf.readVarLong();
        int count = buf.readUnsignedByte();
        if (count < 1 || count > 16 || tick < 0) throw new IllegalArgumentException("wheel header");
        double x = buf.readDouble(), z = buf.readDouble();
        var wheels = new ArrayList<WheelTelemetry>(count);
        for (int i=0; i<count; i++) {
            int flags = buf.readUnsignedByte();
            var w = new WheelTelemetry(i, (flags&1)!=0, (flags&2)!=0, (flags&4)!=0,
                    x + buf.readFloat(), buf.readFloat(), z + buf.readFloat(), 0,1,0,
                    buf.readShort()/100f, buf.readFloat(), buf.readUnsignedShort()/10000f,
                    buf.readUnsignedShort()/10000f, buf.readShort()/32767f, buf.readShort()/100f,
                    buf.readUnsignedByte()/255f, buf.readFloat(), buf.readUnsignedByte()/255f,
                    buf.readUnsignedShort()/10000f, buf.readFloat());
            if (flags > 7 || !Double.isFinite(w.contactX()+w.contactY()+w.contactZ())
                    || !Float.isFinite(w.angularVelocity()+w.normalLoad()+w.slipPower())
                    || w.normalLoad()<0 || w.slipPower()<0 || Math.abs(w.slipRatio())>1
                    || Math.abs(w.slipAngleDeg())>90 || w.wheelRadius()<=0 || w.wheelWidth()<=0) {
                throw new IllegalArgumentException("invalid wheel sample");
            }
            wheels.add(w);
        }
        return new GroundWheelsPayload(instance, new GroundWheelTelemetry(id,tick,wheels));
    }
}
