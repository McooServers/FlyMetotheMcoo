package dev.flymetothemcoo.core.appearance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleType;
import org.junit.jupiter.api.Test;

class VehicleAppearanceTest {
    @Test
    void defaultIsNoCustomization() {
        VehicleAppearance appearance = VehicleAppearance.DEFAULT;
        assertTrue(appearance.isDefault());
        assertEquals(VehicleAppearance.DEFAULT_RGB, appearance.primaryLightRgb());
        assertEquals(VehicleAppearance.DEFAULT_RGB, appearance.accentLightRgb());
        assertFalse(appearance.ambientEnabled());
        assertEquals(AmbientLightMode.OFF, appearance.ambientMode());
        assertEquals(VehicleAppearance.DEFAULT_AMBIENT_PRIMARY_RGB,
                appearance.ambientPrimaryRgb());
        assertEquals(VehicleAppearance.DEFAULT_AMBIENT_SECONDARY_RGB,
                appearance.ambientSecondaryRgb());
        assertEquals(VehicleAppearance.DEFAULT_AMBIENT_CYCLE_SECONDS,
                appearance.ambientCycleSeconds(), 0.0001f);
        assertFalse(appearance.smokeEnabled());
        assertEquals(VehicleAppearance.DEFAULT_SMOKE_RGB, appearance.smokeRgb());
    }

    @Test
    void compactConstructorNormalizesEveryField() {
        VehicleAppearance appearance = new VehicleAppearance(
                -99, 0x1FFFFFF, true, null,
                -1, 0x2ABCDEF, Float.NaN, true, -5);
        assertEquals(VehicleAppearance.DEFAULT_RGB, appearance.primaryLightRgb());
        assertEquals(0xFFFFFF, appearance.accentLightRgb());
        assertFalse(appearance.ambientEnabled(), "null mode must force ambient off");
        assertEquals(AmbientLightMode.OFF, appearance.ambientMode());
        assertEquals(0, appearance.ambientPrimaryRgb());
        assertEquals(0xABCDEF, appearance.ambientSecondaryRgb());
        assertEquals(VehicleAppearance.DEFAULT_AMBIENT_CYCLE_SECONDS,
                appearance.ambientCycleSeconds(), 0.0001f);
        assertEquals(0, appearance.smokeRgb());
    }

    @Test
    void cycleSecondsIsHardClampedToPreventFlicker() {
        VehicleAppearance tooFast = appearanceWithCycle(0.25f);
        VehicleAppearance tooSlow = appearanceWithCycle(99f);
        assertEquals(VehicleAppearance.MIN_AMBIENT_CYCLE_SECONDS,
                tooFast.ambientCycleSeconds(), 0.0001f);
        assertEquals(VehicleAppearance.MAX_AMBIENT_CYCLE_SECONDS,
                tooSlow.ambientCycleSeconds(), 0.0001f);
    }

    @Test
    void groundSanitizeStripsSmokeButPreservesAmbient() {
        VehicleAppearance appearance = new VehicleAppearance(0x112233, 0x445566, true,
                AmbientLightMode.BREATHE, 0x778899, 0xAABBCC, 3f, true, 0x00FF00);
        VehicleAppearance ground = appearance.sanitize(VehicleType.GROUND);
        assertFalse(ground.smokeEnabled());
        assertEquals(0x112233, ground.primaryLightRgb());
        assertTrue(ground.ambientEnabled());
        assertEquals(AmbientLightMode.BREATHE, ground.ambientMode());
        assertEquals(0xAABBCC, ground.ambientSecondaryRgb());
    }

    @Test
    void airSanitizeDisablesAmbientLightAndKeepsEverythingElse() {
        VehicleAppearance appearance = new VehicleAppearance(0x112233, 0x445566, true,
                AmbientLightMode.BREATHE, 0x778899, 0xAABBCC, 3f, true, 0x00FF00);
        VehicleAppearance air = appearance.sanitize(VehicleType.AIR);
        assertFalse(air.ambientEnabled());
        assertEquals(AmbientLightMode.OFF, air.ambientMode());
        assertTrue(air.smokeEnabled(), "AIR smoke must stay enabled");
        assertEquals(0x112233, air.primaryLightRgb());
        assertEquals(0x778899, air.ambientPrimaryRgb());
        assertEquals(0x00FF00, air.smokeRgb());
        assertTrue(air == air.sanitize(VehicleType.AIR),
                "an already-valid AIR appearance must be returned unchanged");
    }

    @Test
    void ambientEnablePromotesOffToStatic() {
        VehicleAppearance enabled = VehicleAppearance.DEFAULT.withAmbientEnabled(true);
        assertTrue(enabled.ambientEnabled());
        assertEquals(AmbientLightMode.STATIC, enabled.ambientMode());
        VehicleAppearance disabled = enabled.withAmbientEnabled(false);
        assertFalse(disabled.ambientEnabled());
        assertEquals(AmbientLightMode.STATIC, disabled.ambientMode(),
                "disabling keeps the chosen animation mode for the next enable");
    }

    @Test
    void smokeTogglePreservesEverythingElse() {
        VehicleAppearance base = VehicleAppearance.DEFAULT.withAmbientEnabled(true);
        VehicleAppearance smoking = base.withSmokeEnabled(true);
        assertTrue(smoking.smokeEnabled());
        assertEquals(base.ambientMode(), smoking.ambientMode());
        assertEquals(base.primaryLightRgb(), smoking.primaryLightRgb());
        assertNotEquals(base, smoking);
    }

    private static VehicleAppearance appearanceWithCycle(float cycle) {
        return new VehicleAppearance(VehicleAppearance.DEFAULT_RGB, VehicleAppearance.DEFAULT_RGB,
                true, AmbientLightMode.BREATHE, 0x102030, 0x405060, cycle, false,
                VehicleAppearance.DEFAULT_SMOKE_RGB);
    }
}
