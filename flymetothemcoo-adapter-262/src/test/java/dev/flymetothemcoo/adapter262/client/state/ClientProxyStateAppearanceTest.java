package dev.flymetothemcoo.adapter262.client.state;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyConfigPayload;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry.ClientProxyState;
import dev.flymetothemcoo.api.VehicleAppearance;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Pure construction-seam tests for the API 1.10 live appearance queries. */
class ClientProxyStateAppearanceTest {

    @Test
    void missingStateOrConfigReturnsEmpty() {
        assertTrue(ClientProxyApiMapper.appearanceOf(null).isEmpty());
        assertTrue(ClientProxyApiMapper.appearanceOf(new ClientProxyState()).isEmpty());
    }

    @Test
    void groundAppearanceKeepsAmbientAndStripsSmoke() {
        ClientProxyState state = new ClientProxyState();
        state.config = config(false, "ground-1");
        state.appearance = new dev.flymetothemcoo.core.appearance.VehicleAppearance(
                0x112233, 0x445566, true,
                dev.flymetothemcoo.core.appearance.AmbientLightMode.STATIC,
                0x778899, 0xAABBCC, 4f, true, 0x123456);
        Optional<VehicleAppearance> appearance = ClientProxyApiMapper.appearanceOf(state);
        assertTrue(appearance.isPresent());
        assertEquals(0x112233, appearance.get().primaryLightRgb());
        assertTrue(appearance.get().ambientEnabled());
        assertFalse(appearance.get().smokeEnabled(),
                "GROUND appearance queries must never expose performance smoke");
    }

    @Test
    void airAppearanceKeepsSmokeAndStripsAmbient() {
        ClientProxyState state = new ClientProxyState();
        state.config = config(true, "air-1");
        state.appearance = new dev.flymetothemcoo.core.appearance.VehicleAppearance(
                0x112233, -1, true,
                dev.flymetothemcoo.core.appearance.AmbientLightMode.BREATHE,
                0x778899, 0xAABBCC, 4f, true, 0x123456);
        VehicleAppearance appearance = ClientProxyApiMapper.appearanceOf(state).orElseThrow();
        assertFalse(appearance.ambientEnabled(),
                "AIR appearance queries must never expose chassis ambient light");
        assertTrue(appearance.smokeEnabled());
        assertEquals(0x123456, appearance.smokeRgb());
        assertEquals(0x112233, appearance.primaryLightRgb());
    }

    private static ProxyConfigPayload config(boolean airplane, String instanceId) {
        return new ProxyConfigPayload(1, "pack:test", "model.bbmodel", 1.5f, 1.2f,
                0f, 0.5f, 0f, 0f, 0f, 0f, 3f, 1f, 1f, 1f, 96f, 0.5f, 0f, 0f, true,
                0.5f, 0.1f, airplane, instanceId, true, true, List.of());
    }
}
