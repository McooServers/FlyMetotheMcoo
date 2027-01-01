package dev.flymetothemcoo.adapter262.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.adapter262.VehicleNetworking.ActuatorActionPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ApplyAppearancePayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyAppearancePayload;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.GuiStatePayload;
import dev.flymetothemcoo.core.ResultCode;
import dev.flymetothemcoo.core.appearance.AmbientLightMode;
import dev.flymetothemcoo.core.appearance.VehicleAppearance;
import dev.flymetothemcoo.core.net.VehicleViews.InstView;
import dev.flymetothemcoo.core.net.VehicleViews.StatsView;
import dev.flymetothemcoo.core.net.VehicleViews.ToggleView;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.junit.jupiter.api.Test;

/** Wire contract for the Phase 7A appearance channels and the GUI snapshot extension. */
class AppearanceProtocolTest {
    private static final VehicleAppearance APPEARANCE = new VehicleAppearance(
            0x112233, 0x445566, true, AmbientLightMode.RAINBOW, 0x778899, 0xAABBCC, 5.5f,
            true, 0x00FF00);

    @Test
    void applyAppearanceRoundTrips() {
        ApplyAppearancePayload payload = new ApplyAppearancePayload(
                UUID.randomUUID().toString(), "req-1", APPEARANCE);
        assertEquals(payload, roundTrip(ApplyAppearancePayload.CODEC, payload));
        assertEquals("flymetothemcoo:v4/apply_appearance",
                ApplyAppearancePayload.TYPE.id().toString());
    }

    @Test
    void proxyAppearanceRoundTrips() {
        UUID owner = UUID.randomUUID();
        ProxyAppearancePayload payload = new ProxyAppearancePayload(77, owner, APPEARANCE);
        assertEquals(payload, roundTrip(ProxyAppearancePayload.CODEC, payload));
        assertEquals("flymetothemcoo:v4/proxy_appearance",
                ProxyAppearancePayload.TYPE.id().toString());
    }

    @Test
    void guiStateCarriesInstanceAppearance() {
        InstView instance = new InstView("instance-1", "example:jet", "Jet", "", 100f, 100f,
                50f, 100f, "ACTIVE", new ToggleView(false, false, false, false),
                new StatsView(0, 0, 0, 0, 0, 0), 0L,
                dev.flymetothemcoo.core.physics.VehicleTuning.STOCK, APPEARANCE);
        GuiStatePayload payload = new GuiStatePayload("state-1", 3, ResultCode.OK, "",
                List.of(), List.of(instance), List.of());
        GuiStatePayload decoded = roundTrip(GuiStatePayload.CODEC, payload);
        assertEquals(1, decoded.instances().size());
        assertEquals(APPEARANCE, decoded.instances().get(0).appearance());
        assertEquals(APPEARANCE, payload.instances().get(0).appearance());
    }

    @Test
    void actuatorActionRangeIncludesNewToggles() {
        assertEquals(4, ActuatorActionPayload.ACTION_TOGGLE_AMBIENT);
        assertEquals(5, ActuatorActionPayload.ACTION_TOGGLE_SMOKE);
        assertEquals(6, ActuatorActionPayload.ACTION_TOGGLE_AFTERBURNER);
        assertEquals(6, ActuatorActionPayload.MAX_ACTION);
        assertTrue(ActuatorActionPayload.MAX_ACTION >= ActuatorActionPayload.ACTION_TOGGLE_SMOKE);
    }

    private static <T extends CustomPacketPayload> T roundTrip(
            StreamCodec<RegistryFriendlyByteBuf, T> codec, T payload) {
        ByteBuf raw = Unpooled.buffer();
        try {
            RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(raw, RegistryAccess.EMPTY);
            codec.encode(buffer, payload);
            return codec.decode(buffer);
        } finally {
            raw.release();
        }
    }
}
