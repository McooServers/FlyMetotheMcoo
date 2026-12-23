package dev.flymetothemcoo.adapter262.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyConfigPayload;
import dev.flymetothemcoo.adapter262.client.render.ProxyModelRenderer.ProxyRenderState;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry.ClientProxyState;
import dev.flymetothemcoo.api.SmokeTrailSnapshot;
import dev.flymetothemcoo.core.ia.TrailEmitterConfig;
import java.util.List;
import net.minecraft.world.entity.Entity;
import org.junit.jupiter.api.Test;

/** API 1.10 custom smoke snapshot construction and hook-order contracts. */
class VehicleSmokeRendererTest {

    @Test
    void snapshotResolvesEmitterWorldPositionsAndSpeed() {
        VehicleSmokeTrail trail = new VehicleSmokeTrail(List.of(
                new TrailEmitterConfig(0f, 0.5f, -1f, 0.05f, 1, 180, 0.05f)));
        ProxyRenderState<Entity> state = new ProxyRenderState<>();
        state.x = 10.0;
        state.y = 64.0;
        state.z = -5.0;
        state.yaw = 90f;
        state.pitch = 0f;
        state.roll = 0f;
        state.vx = 0.5f;
        state.vy = 0f;
        state.vz = 0f;
        ClientProxyState proxy = new ClientProxyState();
        proxy.config = config(true, "air-1");
        proxy.appearance = new dev.flymetothemcoo.core.appearance.VehicleAppearance(
                -1, -1, false,
                dev.flymetothemcoo.core.appearance.AmbientLightMode.OFF,
                0x38BDF8, 0xA855F7, 4f, true, 0xABCDEF);

        SmokeTrailSnapshot snapshot = VehicleSmokeRenderer.buildSnapshot(trail, state, proxy,
                true, true);
        assertEquals("air-1", snapshot.instanceId());
        assertEquals("pack:test", snapshot.definitionId());
        assertTrue(snapshot.smokeActive());
        assertEquals(0xABCDEF, snapshot.smokeRgb());
        assertEquals(10f, snapshot.speedMps(), 1.0E-5f);
        assertEquals(1, snapshot.emitters().size());
        SmokeTrailSnapshot.Emitter emitter = snapshot.emitters().get(0);
        assertEquals(0f, emitter.localX());
        assertEquals(0.5f, emitter.localY());
        assertEquals(-1f, emitter.localZ());
        assertEquals(11.0, emitter.worldX(), 1.0E-5);
        assertEquals(64.5, emitter.worldY(), 1.0E-5);
        assertEquals(-5.0, emitter.worldZ(), 1.0E-5);
    }

    @Test
    void smokeActiveRequiresAuthoritativeSwitchAndLiveTelemetry() {
        ClientProxyState proxy = new ClientProxyState();
        proxy.config = config(true, "air-1");
        proxy.appearance = new dev.flymetothemcoo.core.appearance.VehicleAppearance(
                -1, -1, false,
                dev.flymetothemcoo.core.appearance.AmbientLightMode.OFF,
                0x38BDF8, 0xA855F7, 4f, false, 0xFFFFFF);
        assertFalse(VehicleSmokeRenderer.smokeActive(proxy));
        assertFalse(VehicleSmokeRenderer.smokeActive(null));
    }

    @Test
    void customRendererHookRunsBeforeTheDefaultPuffPass() throws Exception {
        String source = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/client/java/dev/flymetothemcoo/adapter262/client/render/"
                        + "VehicleSmokeRenderer.java"));
        int hook = source.indexOf("FlyMeApi.submitSmoke(snapshot)");
        int texture = source.indexOf("ensureTexture(client);", hook);
        assertTrue(hook > 0, "custom smoke hook must exist");
        assertTrue(texture > hook, "custom renderer must be offered before the default puff pass");
    }

    private static ProxyConfigPayload config(boolean airplane, String instanceId) {
        return new ProxyConfigPayload(1, "pack:test", "model.bbmodel", 1.5f, 1.2f,
                0f, 0.5f, 0f, 0f, 0f, 0f, 3f, 1f, 1f, 1f, 96f, 0.5f, 0f, 0f, true,
                0.5f, 0.1f, airplane, instanceId, true, true, List.of());
    }
}
