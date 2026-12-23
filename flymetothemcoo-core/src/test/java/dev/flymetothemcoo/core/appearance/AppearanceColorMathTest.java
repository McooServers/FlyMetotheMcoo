package dev.flymetothemcoo.core.appearance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AppearanceColorMathTest {
    @Test
    void offEmitsNothing() {
        assertEquals(0, AppearanceColorMath.resolveAmbientRgb(VehicleAppearance.DEFAULT, 1.0));
        assertEquals(0f, AppearanceColorMath.resolveAmbientAlpha(VehicleAppearance.DEFAULT, 1.0),
                0.0001f);
    }

    @Test
    void staticUsesPrimaryAtFullAlpha() {
        VehicleAppearance appearance = base(AmbientLightMode.STATIC, 0x123456, 0x654321, 4f);
        assertEquals(0x123456, AppearanceColorMath.resolveAmbientRgb(appearance, 12.3));
        assertEquals(1f, AppearanceColorMath.resolveAmbientAlpha(appearance, 12.3), 0.0001f);
    }

    @Test
    void breatheNeverFullyExtinguishes() {
        VehicleAppearance appearance = base(AmbientLightMode.BREATHE, 0x336699, 0x996633, 4f);
        float minimum = AppearanceColorMath.resolveAmbientAlpha(appearance, 0.0);
        float maximum = AppearanceColorMath.resolveAmbientAlpha(appearance, 2.0);
        assertEquals(0.35f, minimum, 0.0001f);
        assertEquals(1.0f, maximum, 0.0001f);
        for (double t = 0; t <= 8.0; t += 0.05) {
            float alpha = AppearanceColorMath.resolveAmbientAlpha(appearance, t);
            assertTrue(alpha >= 0.35f && alpha <= 1.0f, "alpha out of range at t=" + t);
        }
        assertEquals(0x336699, AppearanceColorMath.resolveAmbientRgb(appearance, 3.7));
    }

    @Test
    void rainbowCyclesHueSmoothly() {
        VehicleAppearance appearance = base(AmbientLightMode.RAINBOW, 0x000000, 0x000000, 4f);
        int start = AppearanceColorMath.resolveAmbientRgb(appearance, 0.0);
        int quarter = AppearanceColorMath.resolveAmbientRgb(appearance, 1.0);
        int half = AppearanceColorMath.resolveAmbientRgb(appearance, 2.0);
        assertEquals(AppearanceColorMath.hsvToRgb(0f, 0.85f, 1f), start);
        assertNotEquals(start, quarter);
        assertNotEquals(quarter, half);
        // One full cycle wraps back to the same hue.
        assertEquals(start, AppearanceColorMath.resolveAmbientRgb(appearance, 4.0));
        assertContinuous(appearance);
    }

    @Test
    void dualCycleUsesRaisedCosineWithoutHardCuts() {
        VehicleAppearance appearance = base(AmbientLightMode.DUAL_CYCLE, 0x102030, 0xA0B0C0, 4f);
        assertEquals(0x102030, AppearanceColorMath.resolveAmbientRgb(appearance, 0.0));
        assertEquals(0xA0B0C0, AppearanceColorMath.resolveAmbientRgb(appearance, 2.0));
        assertEquals(AppearanceColorMath.lerpRgb(0x102030, 0xA0B0C0, 0.5f),
                AppearanceColorMath.resolveAmbientRgb(appearance, 1.0));
        assertContinuous(appearance);
    }

    @Test
    void tooFastCycleIsForcedToTwoSeconds() {
        VehicleAppearance appearance = new VehicleAppearance(
                VehicleAppearance.DEFAULT_RGB, VehicleAppearance.DEFAULT_RGB, true,
                AmbientLightMode.DUAL_CYCLE, 0x102030, 0xA0B0C0, 0.1f, false,
                VehicleAppearance.DEFAULT_SMOKE_RGB);
        assertEquals(VehicleAppearance.MIN_AMBIENT_CYCLE_SECONDS,
                appearance.ambientCycleSeconds(), 0.0001f);
        // A 2 s period means t=2 s is exactly one full cycle.
        assertEquals(AppearanceColorMath.resolveAmbientRgb(appearance, 0.0),
                AppearanceColorMath.resolveAmbientRgb(appearance, 2.0));
    }

    @Test
    void nonFiniteTimeIsSafe() {
        VehicleAppearance appearance = base(AmbientLightMode.RAINBOW, 0x102030, 0xA0B0C0, 4f);
        assertEquals(AppearanceColorMath.resolveAmbientRgb(appearance, 0.0),
                AppearanceColorMath.resolveAmbientRgb(appearance, Double.NaN));
        assertEquals(AppearanceColorMath.resolveAmbientRgb(appearance, 0.0),
                AppearanceColorMath.resolveAmbientRgb(appearance, Double.POSITIVE_INFINITY));
        assertEquals(1f, AppearanceColorMath.resolveAmbientAlpha(appearance, Double.NaN),
                0.0001f, "non-BREATHE modes ignore a bad clock rather than going transparent");
    }

    @Test
    void rgbHelpersClampAndLerp() {
        assertEquals(0x112233, AppearanceColorMath.pack(17f / 255f, 34f / 255f, 51f / 255f));
        assertEquals(0x0000FF, AppearanceColorMath.pack(Float.NaN, -1f, 999f),
                "channels are clamped independently; NaN becomes 0");
        assertEquals(0x808080,
                AppearanceColorMath.lerpRgb(0x000000, 0xFFFFFF, 0.502f) & 0xFFFFFF);
        assertEquals(0xFFFFFF, AppearanceColorMath.lerpRgb(0x000000, 0xFFFFFF, 99f));
        assertEquals(0x000000, AppearanceColorMath.lerpRgb(0x000000, 0xFFFFFF, -1f));
    }

    private static void assertContinuous(VehicleAppearance appearance) {
        int previous = AppearanceColorMath.resolveAmbientRgb(appearance, 0.0);
        for (double t = 0.02; t <= 4.0; t += 0.02) {
            int current = AppearanceColorMath.resolveAmbientRgb(appearance, t);
            int delta = Math.abs(AppearanceColorMath.red(current)
                    - AppearanceColorMath.red(previous))
                    + Math.abs(AppearanceColorMath.green(current)
                    - AppearanceColorMath.green(previous))
                    + Math.abs(AppearanceColorMath.blue(current)
                    - AppearanceColorMath.blue(previous));
            assertTrue(delta <= 20, "color jumped by " + delta + " at t=" + t);
            previous = current;
        }
    }

    private static VehicleAppearance base(AmbientLightMode mode, int primary, int secondary,
                                          float cycle) {
        return new VehicleAppearance(VehicleAppearance.DEFAULT_RGB, VehicleAppearance.DEFAULT_RGB,
                true, mode, primary, secondary, cycle, false,
                VehicleAppearance.DEFAULT_SMOKE_RGB);
    }
}
