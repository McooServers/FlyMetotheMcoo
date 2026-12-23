package dev.flymetothemcoo.adapter262.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyConfigPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyModelRenderPayload;
import dev.flymetothemcoo.adapter262.client.render.ProxyModelRenderer.ProxyRenderState;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBModel;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry.ClientProxyState;
import dev.flymetothemcoo.api.UnderglowSnapshot;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import org.junit.jupiter.api.Test;

/** Geometry contracts for the underglow footprint resolver and dual side-strip layout. */
class VehicleUnderglowRendererTest {
    private static final float EPS = 1.0e-5f;

    @Test
    void nullModelFallsBackToHitboxWidthAndVehicleType() {
        VehicleUnderglowRenderer.Footprint ground = VehicleUnderglowRenderer.resolveFootprint(
                null, null, 1f, 2f, false);
        assertEquals(-1f, ground.minX(), EPS);
        assertEquals(1f, ground.maxX(), EPS);
        assertEquals(-1.9f, ground.minZ(), EPS);
        assertEquals(1.9f, ground.maxZ(), EPS);
        assertEquals(0f, ground.minY(), EPS);

        VehicleUnderglowRenderer.Footprint air = VehicleUnderglowRenderer.resolveFootprint(
                null, null, 1f, 2f, true);
        assertEquals(-1.3f, air.minZ(), EPS);
        assertEquals(1.3f, air.maxZ(), EPS);
    }

    @Test
    void standardModelUsesItsOwnBounds() {
        BBModel model = model(-32f, -8f, -48f, 32f, 16f, 48f);
        VehicleUnderglowRenderer.Footprint footprint = VehicleUnderglowRenderer.resolveFootprint(
                model, ProxyModelRenderPayload.DEFAULT, 1f, 9f, false);
        assertEquals(-2f, footprint.minX(), EPS);
        assertEquals(2f, footprint.maxX(), EPS);
        assertEquals(-3f, footprint.minZ(), EPS);
        assertEquals(3f, footprint.maxZ(), EPS);
        assertEquals(-0.5f, footprint.minY(), EPS);
    }

    @Test
    void yawOffset180SwapsBothHorizontalAxesAroundTheOrigin() {
        BBModel model = model(-16f, -16f, -32f, 48f, 16f, 64f);
        ProxyModelRenderPayload render = new ProxyModelRenderPayload(1, 180f,
                0f, 0f, 0f, "", 1f);
        VehicleUnderglowRenderer.Footprint footprint = VehicleUnderglowRenderer.resolveFootprint(
                model, render, 1f, 2f, false);
        assertEquals(-3f, footprint.minX(), EPS);
        assertEquals(1f, footprint.maxX(), EPS);
        assertEquals(-4f, footprint.minZ(), EPS);
        assertEquals(2f, footprint.maxZ(), EPS);
        assertEquals(-1f, footprint.minY(), EPS);
    }

    @Test
    void yawOffset90MapsXToMinusZ() {
        BBModel model = model(-16f, -16f, -32f, 48f, 16f, 64f);
        ProxyModelRenderPayload render = new ProxyModelRenderPayload(1, 90f,
                0f, 0f, 0f, "", 1f);
        VehicleUnderglowRenderer.Footprint footprint = VehicleUnderglowRenderer.resolveFootprint(
                model, render, 1f, 2f, false);
        assertEquals(-2f, footprint.minX(), EPS);
        assertEquals(4f, footprint.maxX(), EPS);
        assertEquals(-3f, footprint.minZ(), EPS);
        assertEquals(1f, footprint.maxZ(), EPS);
    }

    @Test
    void modelScaleAndOriginOffsetsAreAppliedInRenderOrder() {
        BBModel model = model(-32f, -16f, -48f, 32f, 16f, 48f);
        ProxyModelRenderPayload render = new ProxyModelRenderPayload(1, 0f,
                1f, 0.5f, -2f, "", 1f);
        VehicleUnderglowRenderer.Footprint footprint = VehicleUnderglowRenderer.resolveFootprint(
                model, render, 2f, 2f, false);
        assertEquals(-3f, footprint.minX(), EPS);
        assertEquals(5f, footprint.maxX(), EPS);
        assertEquals(-8f, footprint.minZ(), EPS);
        assertEquals(4f, footprint.maxZ(), EPS);
        assertEquals(-1.5f, footprint.minY(), EPS);
    }

    @Test
    void degenerateModelFallsBackToHitboxDimensions() {
        BBModel empty = new BBModel(JsonParser.parseString("""
                {
                  "meta": {"format_version":"4.10","model_format":"free","box_uv":false},
                  "resolution": {"width":16,"height":16},
                  "textures": [],
                  "elements": [],
                  "outliner": []
                }
                """).getAsJsonObject(),
                Identifier.fromNamespaceAndPath("test", "empty_underglow"));
        VehicleUnderglowRenderer.Footprint footprint = VehicleUnderglowRenderer.resolveFootprint(
                empty, null, 1f, 3f, false);
        assertEquals(-1.5f, footprint.minX(), EPS);
        assertEquals(1.5f, footprint.maxX(), EPS);
        assertEquals(-2.85f, footprint.minZ(), EPS);
        assertEquals(2.85f, footprint.maxZ(), EPS);
    }

    @Test
    void absurdModelExtentsAreClampedToPhysicalBounds() {
        BBModel model = model(-3200f, -16f, -4800f, 3200f, 16f, 4800f);
        VehicleUnderglowRenderer.Footprint footprint = VehicleUnderglowRenderer.resolveFootprint(
                model, null, 1f, 2f, false);
        assertEquals(-7f, footprint.minX(), EPS);
        assertEquals(7f, footprint.maxX(), EPS);
        assertEquals(-12f, footprint.minZ(), EPS);
        assertEquals(12f, footprint.maxZ(), EPS);
    }

    @Test
    void compactVehicleGetsTwoSymmetricStripsStrictlyInsideTheFootprint() {
        VehicleUnderglowRenderer.Footprint footprint =
                new VehicleUnderglowRenderer.Footprint(-0.9f, 0.9f, -1.7f, 1.7f, 0f);
        VehicleUnderglowRenderer.SideStripLayout strips =
                VehicleUnderglowRenderer.computeSideStrips(footprint);
        assertEquals(-1.233f, strips.leftMinX(), EPS);
        assertEquals(-0.45f, strips.leftMaxX(), EPS);
        assertEquals(0.45f, strips.rightMinX(), EPS);
        assertEquals(1.233f, strips.rightMaxX(), EPS);
        assertEquals(-1.292f, strips.minZ(), EPS);
        assertEquals(1.292f, strips.maxZ(), EPS);
        assertEquals(0.072f, strips.y(), EPS);
        assertStripsValid(footprint, strips);
    }

    @Test
    void standardVehicleGetsTwoSymmetricStripsStrictlyInsideTheFootprint() {
        VehicleUnderglowRenderer.Footprint footprint =
                new VehicleUnderglowRenderer.Footprint(-1f, 1f, -2.25f, 2.25f, 0f);
        VehicleUnderglowRenderer.SideStripLayout strips =
                VehicleUnderglowRenderer.computeSideStrips(footprint);
        assertEquals(-1.37f, strips.leftMinX(), EPS);
        assertEquals(-0.5f, strips.leftMaxX(), EPS);
        assertEquals(0.5f, strips.rightMinX(), EPS);
        assertEquals(1.37f, strips.rightMaxX(), EPS);
        assertEquals(-1.71f, strips.minZ(), EPS);
        assertEquals(1.71f, strips.maxZ(), EPS);
        assertEquals(0.072f, strips.y(), EPS);
        assertStripsValid(footprint, strips);
    }

    @Test
    void ultraLowRaceCarStaysAtLeastOnePixelAboveTheGround() {
        // 福特野马65赛道版: originY -0.02 + model.minY ~ -0.017 => footprint.minY = -0.037.
        VehicleUnderglowRenderer.Footprint footprint =
                new VehicleUnderglowRenderer.Footprint(-1f, 1f, -2.4f, 2.4f, -0.037f);
        VehicleUnderglowRenderer.SideStripLayout strips =
                VehicleUnderglowRenderer.computeSideStrips(footprint);
        assertTrue(strips.y() >= 0.0625f,
                "strip must sit above one full Minecraft pixel, was " + strips.y());
        assertEquals(0.072f, strips.y(), EPS, "low-slung chassis clamps to the base clearance");
        assertStripsValid(footprint, strips);
    }

    @Test
    void tallOffroaderHeightIsCappedUnderTheChassis() {
        VehicleUnderglowRenderer.Footprint footprint =
                new VehicleUnderglowRenderer.Footprint(-1.2f, 1.2f, -2.2f, 2.2f, 0.35f);
        VehicleUnderglowRenderer.SideStripLayout strips =
                VehicleUnderglowRenderer.computeSideStrips(footprint);
        assertEquals(0.14f, strips.y(), EPS, "tall models are capped at the flat clearance");
        assertStripsValid(footprint, strips);
    }

    @Test
    void largeTruckStripsStayFiniteSymmetricAndInside() {
        VehicleUnderglowRenderer.Footprint footprint =
                new VehicleUnderglowRenderer.Footprint(-2.2f, 2.2f, -6f, 6f, 0.12f);
        VehicleUnderglowRenderer.SideStripLayout strips =
                VehicleUnderglowRenderer.computeSideStrips(footprint);
        assertEquals(0.14f, strips.y(), EPS);
        assertStripsValid(footprint, strips);
    }

    @Test
    void proxyModelRendererSubmitsUnderglowBeforePitchAndRoll() throws IOException {
        Path renderer = Path.of("src/client/java/dev/flymetothemcoo/adapter262/client/render/ProxyModelRenderer.java");
        String src = Files.readString(renderer);
        int yawIdx = src.indexOf("Axis.YP.rotationDegrees(-state.yaw)");
        int underglowIdx = src.indexOf("VehicleUnderglowRenderer.submit(");
        int pitchIdx = src.indexOf("Axis.XP.rotationDegrees(state.pitch)");
        int rollIdx = src.indexOf("Axis.ZP.rotationDegrees(state.roll)");
        assertTrue(yawIdx > 0 && underglowIdx > yawIdx,
                "underglow must follow heading yaw");
        assertTrue(pitchIdx > underglowIdx && rollIdx > underglowIdx,
                "underglow must be submitted before body pitch/roll so it stays parallel to the ground");
    }

    @Test
    void customSnapshotProjectsResolvedGeometryAndAppearance() {
        ClientProxyState proxy = new ClientProxyState();
        proxy.config = config(false, "ground-1");
        proxy.onGround = true;
        proxy.appearance = new dev.flymetothemcoo.core.appearance.VehicleAppearance(
                0x112233, -1, true,
                dev.flymetothemcoo.core.appearance.AmbientLightMode.STATIC,
                0x445566, 0x778899, 4f, false, 0xFFFFFF);
        ProxyRenderState<Entity> state = new ProxyRenderState<>();
        state.x = 2.5;
        state.y = 64.0;
        state.z = -3.5;
        state.yaw = 30f;
        state.partialTick = 0.5f;
        VehicleUnderglowRenderer.Footprint footprint =
                new VehicleUnderglowRenderer.Footprint(-1f, 1f, -2f, 2f, 0f);
        VehicleUnderglowRenderer.SideStripLayout strips =
                VehicleUnderglowRenderer.computeSideStrips(footprint);
        UnderglowSnapshot snapshot = VehicleUnderglowRenderer.buildSnapshot(proxy, state,
                footprint, strips, 0x445566, 0.8f, proxy.appearance, true);
        assertEquals("ground-1", snapshot.instanceId());
        assertEquals("pack:test", snapshot.definitionId());
        assertTrue(snapshot.localPlayerPiloting());
        assertTrue(snapshot.onGround());
        assertEquals(0x445566, snapshot.resolvedRgb());
        assertEquals(0.8f, snapshot.resolvedAlpha());
        assertEquals(2.5, snapshot.x());
        assertEquals(64.0, snapshot.y());
        assertEquals(-3.5, snapshot.z());
        assertEquals(30f, snapshot.yawDeg());
        assertEquals(strips.leftMinX(), snapshot.stripLeftMinX());
        assertEquals(strips.y(), snapshot.stripY());
        assertEquals(0x112233, snapshot.appearance().primaryLightRgb());
    }

    @Test
    void customRendererHookRunsBeforeDefaultQuadSubmission() throws IOException {
        Path renderer = Path.of(
                "src/client/java/dev/flymetothemcoo/adapter262/client/render/VehicleUnderglowRenderer.java");
        String src = Files.readString(renderer);
        int hook = src.indexOf("FlyMeApi.submitUnderglow(snapshot)");
        int texture = src.indexOf("ensureStripTexture(client);", hook);
        assertTrue(hook > 0, "custom underglow hook must exist");
        assertTrue(texture > hook,
                "custom renderer must be offered before the default glow quad pass");
    }

    private static ProxyConfigPayload config(boolean airplane, String instanceId) {
        return new ProxyConfigPayload(1, "pack:test", "model.bbmodel", 1.5f, 1.2f,
                0f, 0.5f, 0f, 0f, 0f, 0f, 3f, 1f, 1f, 1f, 96f, 0.5f, 0f, 0f, true,
                0.5f, 0.1f, airplane, instanceId, true, true, List.of());
    }

    private static void assertStripsValid(VehicleUnderglowRenderer.Footprint footprint,
                                          VehicleUnderglowRenderer.SideStripLayout strips) {
        assertTrue(Float.isFinite(strips.leftWidth()) && strips.leftWidth() > 0f,
                "left strip width must be finite and positive");
        assertTrue(Float.isFinite(strips.rightWidth()) && strips.rightWidth() > 0f,
                "right strip width must be finite and positive");
        assertTrue(strips.maxZ() > strips.minZ(), "strip length must be positive");
        assertTrue(strips.minZ() > footprint.minZ() && strips.maxZ() < footprint.maxZ(),
                "strip length must stay strictly inside the footprint (no parking-box bars)");
        float centerX = (footprint.minX() + footprint.maxX()) * 0.5f;
        assertEquals(centerX, (strips.leftMinX() + strips.rightMaxX()) * 0.5f, EPS,
                "left/right outer edges must be mirror-symmetric");
        assertEquals(centerX, (strips.leftMaxX() + strips.rightMinX()) * 0.5f, EPS,
                "left/right inner edges must be mirror-symmetric");
        assertTrue(strips.y() >= 0.0625f,
                "strip height must always clear one Minecraft pixel, was " + strips.y());
        assertTrue(strips.y() <= 0.22f, "strip height must stay bounded");
    }

    private static BBModel model(float minX, float minY, float minZ,
                                 float maxX, float maxY, float maxZ) {
        String json = """
                {
                  "meta": {"format_version":"4.10","model_format":"free","box_uv":false},
                  "resolution": {"width":16,"height":16},
                  "textures": [{"uuid":"tex-uuid","id":"0","name":"tex.png"}],
                  "elements": [{
                    "type":"cube",
                    "uuid":"cube-uuid",
                    "name":"cube",
                    "origin":[0,0,0],
                    "from":[%s,%s,%s],
                    "to":[%s,%s,%s],
                    "faces": {
                      "north":{"texture":0,"uv":[0,0,16,16]},
                      "east":{"texture":0,"uv":[0,0,16,16]},
                      "south":{"texture":0,"uv":[0,0,16,16]},
                      "west":{"texture":0,"uv":[0,0,16,16]},
                      "up":{"texture":0,"uv":[0,0,16,16]},
                      "down":{"texture":0,"uv":[0,0,16,16]}
                    }
                  }],
                  "outliner": ["cube-uuid"]
                }
                """.formatted(minX, minY, minZ, maxX, maxY, maxZ);
        return new BBModel(JsonParser.parseString(json).getAsJsonObject(),
                Identifier.fromNamespaceAndPath("test", "underglow_cube"));
    }
}
