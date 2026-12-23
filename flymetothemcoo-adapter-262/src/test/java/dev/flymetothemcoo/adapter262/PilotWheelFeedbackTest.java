package dev.flymetothemcoo.adapter262;

import static org.junit.jupiter.api.Assertions.*;
import dev.flymetothemcoo.api.GroundWheelTelemetry;
import dev.flymetothemcoo.api.WheelTelemetry;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

class PilotWheelFeedbackTest {
    @Test void wireRoundTripAndReservedFlags() {
        var wheel = new WheelTelemetry(true, false, true, -1);
        var frame = new GroundWheelTelemetry(42, 1200, true, -56, List.of(wheel, wheel,
                new WheelTelemetry(true, true, false, 1), new WheelTelemetry(false, true, false, 0)));
        var packet = new PilotWheelFeedback(UUID.randomUUID(), frame);
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            PilotWheelFeedback.CODEC.encode(buf, packet);
            assertEquals(packet, PilotWheelFeedback.CODEC.decode(buf));
            assertFalse(buf.isReadable());
            buf.readerIndex(0);
            buf.setByte(buf.writerIndex() - 3, 8);
            assertThrows(IllegalArgumentException.class, () -> PilotWheelFeedback.CODEC.decode(buf));
        } finally { buf.release(); }
    }
}
