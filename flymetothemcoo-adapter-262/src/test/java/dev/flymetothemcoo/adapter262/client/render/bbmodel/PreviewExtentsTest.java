package dev.flymetothemcoo.adapter262.client.render.bbmodel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PreviewExtentsTest {
    @Test
    void smallAndLargeGeometryFillTheSameFractionOfTheStage() {
        for (float k : new float[]{0.02f, 1f, 40f}) {
            var extents = new PreviewExtents();
            extents.include(k, 0f, 0f);
            extents.include(-k, 0f, 0f);
            double width = 2 * k * Math.cos(Math.toRadians(PreviewExtents.YAW));
            assertEquals(0.71 * 400, width * extents.scale(400, 300, false), 0.001);
            assertEquals(0.71 * 400, 2 * k * extents.scale(400, 300, true), 0.001);
        }
    }

    @Test
    void autoRotationNeverClipsAWingOrChangesScaleBetweenAngles() {
        var extents = new PreviewExtents();
        extents.include(6, 2, -8);
        float scale = extents.scale(600, 210, true);
        double pitch = Math.toRadians(PreviewExtents.PITCH);
        for (int deg = 0; deg < 360; deg++) {
            double yaw = Math.toRadians(deg);
            double x = 6 * Math.cos(yaw) - 8 * Math.sin(yaw);
            double z = -8 * Math.cos(yaw) - 6 * Math.sin(yaw);
            double y = 2 * Math.cos(pitch) - z * Math.sin(pitch);
            assertTrue(Math.abs(scale * x) <= 600 * 0.355 + 0.001);
            assertTrue(Math.abs(scale * y) <= 210 * 0.355 + 0.001);
        }
        assertEquals(0.71 * 210, 2 * scale * (2 * Math.cos(pitch) + 10 * Math.sin(pitch)), 0.001);
    }

    @Test
    void emptyOrDegenerateGeometryHasAFiniteFallback() {
        var extents = new PreviewExtents();
        assertEquals(1f, extents.scale(600, 220, false));
        extents.include(0, 0, 0);
        assertEquals(1f, extents.scale(600, 220, true));
    }
}
