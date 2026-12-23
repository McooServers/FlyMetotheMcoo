package dev.flymetothemcoo.adapter262.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.appearance.LightCustomSlot;
import dev.flymetothemcoo.core.appearance.LightSlotClassifier;
import dev.flymetothemcoo.core.render.LightDefinition;
import org.junit.jupiter.api.Test;

/**
 * Issue 21 regression: recessed lamp flares must be biased outward along their authored axis so
 * the opaque housing no longer occludes them, and the Mustang tail/head lamps must keep their
 * expected customization slots.
 */
class VehicleLightRendererFlareOffsetTest {
    private static final float EPS = 1.0e-6f;

    @Test
    void smallCockpitIndicatorsStayTightAgainstTheirSurface() {
        assertEquals(0.02f, VehicleLightRenderer.flareAxisOffset(0.05f, 0.05f), EPS);
        assertEquals(0.02f, VehicleLightRenderer.flareAxisOffset(0.01f, 0.04f), EPS);
    }

    @Test
    void mustangTaillightIsPulledCleanlyInFrontOfTheHousing() {
        float offset = VehicleLightRenderer.flareAxisOffset(0.28f, 0.28f);
        assertEquals(0.075f, offset, EPS);
        // Authored race tail center Z = -2.3650; the 3D housing protrudes to Z = -2.4273.
        float shiftedZ = -2.3650f - offset;
        assertEquals(-2.4400f, shiftedZ, 1.0e-4f);
        assertTrue(shiftedZ < -2.4273f, "flare must sit in front of the opaque housing");
    }

    @Test
    void midSizedFlaresUseTheProportionalBias() {
        assertEquals(0.056f, VehicleLightRenderer.flareAxisOffset(0.2f, 0.2f), 1.0e-6f);
        assertEquals(0.056f, VehicleLightRenderer.flareAxisOffset(0.2f, 0.05f), 1.0e-6f,
                "the largest dimension drives the bias");
    }

    @Test
    void hugeFlaresAreCapped() {
        assertEquals(0.075f, VehicleLightRenderer.flareAxisOffset(2f, 2f), EPS);
        assertEquals(0.075f, VehicleLightRenderer.flareAxisOffset(Float.MAX_VALUE, 0.1f), EPS);
    }

    @Test
    void malformedDimensionsFallBackToTheFloor() {
        assertEquals(0.02f, VehicleLightRenderer.flareAxisOffset(0f, 0f), EPS);
        assertEquals(0.02f, VehicleLightRenderer.flareAxisOffset(-0.3f, -0.2f), EPS);
        assertEquals(0.02f, VehicleLightRenderer.flareAxisOffset(Float.NaN, 0.28f), EPS);
    }

    @Test
    void mustangTaillightIsAccentAndHeadlightIsPrimary() {
        LightDefinition tail = LightDefinition.parse("""
                {
                  "objectName": "mustang",
                  "color": "CC1818",
                  "brightnessAnimations": [
                    {"variable": "headlight", "animationType": "visibility"}
                  ],
                  "blendableComponents": [
                    {"pos": [-0.75, 0.5932, -1.5939], "axis": [0, 0, -1],
                     "flareWidth": 0.28, "flareHeight": 0.28,
                     "beamDiameter": 0, "beamLength": 0}
                  ]
                }
                """).lights().get(0);
        assertEquals(LightCustomSlot.ACCENT,
                LightSlotClassifier.classify(tail, VehicleType.GROUND));

        LightDefinition headlight = LightDefinition.parse("""
                {
                  "objectName": "mustang",
                  "color": "E8F4FF",
                  "brightnessAnimations": [
                    {"variable": "headlight", "animationType": "visibility"}
                  ],
                  "blendableComponents": [
                    {"pos": [-0.844, 0.4372, 3.2111], "axis": [0, -0.12, 1],
                     "flareWidth": 0.36, "flareHeight": 0.36,
                     "beamDiameter": 3.4, "beamLength": 13.0}
                  ]
                }
                """).lights().get(0);
        assertEquals(LightCustomSlot.PRIMARY,
                LightSlotClassifier.classify(headlight, VehicleType.GROUND));
    }
}
