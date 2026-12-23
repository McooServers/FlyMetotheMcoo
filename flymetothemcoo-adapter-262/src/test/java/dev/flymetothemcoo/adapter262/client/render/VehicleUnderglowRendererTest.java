package dev.flymetothemcoo.adapter262.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonParser;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyModelRenderPayload;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBModel;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

/** Geometry contracts for the full-perimeter underglow footprint resolver. */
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
