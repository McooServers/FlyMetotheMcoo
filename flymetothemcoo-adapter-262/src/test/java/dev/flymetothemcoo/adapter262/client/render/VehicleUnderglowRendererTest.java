package dev.flymetothemcoo.adapter262.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyModelRenderPayload;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBModel;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

/** Geometry contracts for the underglow footprint resolver and four-orb layout. */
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
    void compactVehicleOrbsStayStrictlyInsideTheFootprint() {
        VehicleUnderglowRenderer.Footprint footprint =
                new VehicleUnderglowRenderer.Footprint(-0.9f, 0.9f, -1.7f, 1.7f, 0f);
        VehicleUnderglowRenderer.OrbLayout orbs =
                VehicleUnderglowRenderer.computeGroundOrbs(footprint);
        assertEquals(0f, orbs.centerX(), EPS);
        assertEquals(0f, orbs.centerZ(), EPS);
        assertEquals(0.432f, orbs.insetX(), EPS);
        assertEquals(0.782f, orbs.insetZ(), EPS);
        assertEquals(0.765f, orbs.radiusX(), EPS);
        assertEquals(1.02f, orbs.radiusZ(), EPS);
        assertOrbsInside(footprint, orbs);
    }

    @Test
    void standardVehicleOrbsStayStrictlyInsideTheFootprint() {
        VehicleUnderglowRenderer.Footprint footprint =
                new VehicleUnderglowRenderer.Footprint(-1f, 1f, -2.25f, 2.25f, 0f);
        VehicleUnderglowRenderer.OrbLayout orbs =
                VehicleUnderglowRenderer.computeGroundOrbs(footprint);
        assertEquals(0f, orbs.centerX(), EPS);
        assertEquals(0f, orbs.centerZ(), EPS);
        assertEquals(0.48f, orbs.insetX(), EPS);
        assertEquals(1.035f, orbs.insetZ(), EPS);
        assertEquals(0.85f, orbs.radiusX(), EPS);
        assertEquals(1.35f, orbs.radiusZ(), EPS);
        assertOrbsInside(footprint, orbs);
    }

    @Test
    void largeVehicleOrbsStayStrictlyInsideTheFootprint() {
        VehicleUnderglowRenderer.Footprint footprint =
                new VehicleUnderglowRenderer.Footprint(-2.2f, 2.2f, -6f, 6f, 0f);
        VehicleUnderglowRenderer.OrbLayout orbs =
                VehicleUnderglowRenderer.computeGroundOrbs(footprint);
        assertEquals(0f, orbs.centerX(), EPS);
        assertEquals(0f, orbs.centerZ(), EPS);
        assertEquals(1.056f, orbs.insetX(), EPS);
        assertEquals(2.76f, orbs.insetZ(), EPS);
        assertEquals(1.87f, orbs.radiusX(), EPS);
        assertEquals(2.4f, orbs.radiusZ(), EPS);
        assertOrbsInside(footprint, orbs);
    }

    @Test
    void tinyFootprintClampsOrbRadiiToTheAdvertisedMinimums() {
        VehicleUnderglowRenderer.Footprint footprint =
                new VehicleUnderglowRenderer.Footprint(-0.3f, 0.3f, -0.6f, 0.6f, 0f);
        VehicleUnderglowRenderer.OrbLayout orbs =
                VehicleUnderglowRenderer.computeGroundOrbs(footprint);
        assertEquals(0.52f, orbs.radiusX(), EPS);
        assertEquals(0.62f, orbs.radiusZ(), EPS);
        assertOrbsInside(footprint, orbs);
    }

    private static void assertOrbsInside(VehicleUnderglowRenderer.Footprint footprint,
                                         VehicleUnderglowRenderer.OrbLayout orbs) {
        assertTrue(Float.isFinite(orbs.radiusX()) && orbs.radiusX() > 0f,
                "orb radiusX must be finite and positive");
        assertTrue(Float.isFinite(orbs.radiusZ()) && orbs.radiusZ() > 0f,
                "orb radiusZ must be finite and positive");
        assertTrue(orbs.insetX() > 0f && orbs.insetX() < footprint.width() * 0.5f,
                "orb insetX must stay inside the half width");
        assertTrue(orbs.insetZ() > 0f && orbs.insetZ() < footprint.length() * 0.5f,
                "orb insetZ must stay inside the half length");
        for (float offset : new float[] {-orbs.insetX(), orbs.insetX()}) {
            float x = orbs.centerX() + offset;
            assertTrue(x > footprint.minX() && x < footprint.maxX(),
                    "orb x " + x + " must be strictly inside [" + footprint.minX()
                            + ", " + footprint.maxX() + "]");
        }
        for (float offset : new float[] {-orbs.insetZ(), orbs.insetZ()}) {
            float z = orbs.centerZ() + offset;
            assertTrue(z > footprint.minZ() && z < footprint.maxZ(),
                    "orb z " + z + " must be strictly inside [" + footprint.minZ()
                            + ", " + footprint.maxZ() + "]");
        }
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
