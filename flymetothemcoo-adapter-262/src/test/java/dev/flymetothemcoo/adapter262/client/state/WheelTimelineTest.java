package dev.flymetothemcoo.adapter262.client.state;

import dev.flymetothemcoo.adapter262.VehicleNetworking.GroundWheelsPayload;
import dev.flymetothemcoo.api.GroundWheelTelemetry;
import dev.flymetothemcoo.api.WheelTelemetry;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WheelTimelineTest {
    private GroundWheelTelemetry sample(long tick, boolean grounded) {
        return new GroundWheelTelemetry(7,tick,List.of(new WheelTelemetry(0,grounded,false,false,
                29000000.25+tick,64,0,0,1,0,3,10,.32f,.27f,0,0,0,grounded?3000:0,0,1,0)));
    }

    @Test void interpolationCachingLossAndExpiry() {
        var track = new WheelTimeline();
        assertTrue(track.sample(0,0).isEmpty());
        track.accept(sample(1,true),5);
        track.accept(sample(3,true),7);
        track.accept(sample(2,true),8);
        var midway = track.sample(7,.5f).orElseThrow();
        assertEquals(29000001.75,midway.wheels().getFirst().contactX());
        assertSame(midway,track.sample(7,.5f).orElseThrow());
        assertThrows(UnsupportedOperationException.class,()->midway.wheels().clear());
        track.accept(sample(5,false),9);
        assertFalse(track.sample(9,0).orElseThrow().wheels().getFirst().grounded());
        assertTrue(track.sample(25,0).isEmpty());
    }

    @Test void codecPreservesSubBlockPositionAndSignedSlip() {
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
        try {
            var origin = sample(8,true).wheels().getFirst();
            var second = new WheelTelemetry(1,true,true,true,origin.contactX()+1.67,64.5,-1,
                    0,1,0,-10,0,.39f,.25f,-1,-17.52f,1,4000,.5f,1.2f,15000);
            var packet = new GroundWheelsPayload(UUID.randomUUID(),new GroundWheelTelemetry(7,8,List.of(origin,second)));
            GroundWheelsPayload.CODEC.encode(buf,packet);
            var read = GroundWheelsPayload.CODEC.decode(buf);
            assertEquals(packet.instanceId(),read.instanceId());
            var w = read.frame().wheels().getLast();
            assertEquals(second.contactX(),w.contactX(),.00001);
            assertTrue(w.locked() && w.driven() && w.grounded());
            assertEquals(-1,w.slipRatio());
            assertEquals(-17.52f,w.slipAngleDeg(),.01);
            assertEquals(15000,w.slipPower());
            assertEquals(0,buf.readableBytes());
        } finally { buf.release(); }
    }
}
