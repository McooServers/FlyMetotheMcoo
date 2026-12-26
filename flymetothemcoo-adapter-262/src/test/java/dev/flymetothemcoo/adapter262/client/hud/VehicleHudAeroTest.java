package dev.flymetothemcoo.adapter262.client.hud;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** API 1.12 fixed-wing HUD formatting and stall-threshold contract (no Minecraft client). */
class VehicleHudAeroTest {
    @Test
    void aoaTextIsSignedOneDecimalAndFinite() {
        assertEquals("+4.2", VehicleHud.aoaText(4.2f));
        assertEquals("-12.5", VehicleHud.aoaText(-12.5f));
        assertEquals("+180.0", VehicleHud.aoaText(999f));
        assertEquals("-180.0", VehicleHud.aoaText(-999f));
        assertEquals("+0.0", VehicleHud.aoaText(Float.NaN));
        assertEquals("+0.0", VehicleHud.aoaText(Float.POSITIVE_INFINITY));
    }

    @Test
    void loadFactorTextIsOneDecimalAndFinite() {
        assertEquals("1.4", VehicleHud.loadFactorText(1.4f));
        assertEquals("-2.0", VehicleHud.loadFactorText(-2f));
        assertEquals("20.0", VehicleHud.loadFactorText(99f));
        assertEquals("-20.0", VehicleHud.loadFactorText(-99f));
        assertEquals("0.0", VehicleHud.loadFactorText(Float.NaN));
        assertEquals("0.0", VehicleHud.loadFactorText(Float.NEGATIVE_INFINITY));
    }

    @Test
    void stallWarningTriggersOnFlagOrProgressThreshold() {
        assertTrue(VehicleHud.stallWarning(true, 0f));
        assertTrue(VehicleHud.stallWarning(false, 0.45f));
        assertTrue(VehicleHud.stallWarning(false, 0.6f));
        assertFalse(VehicleHud.stallWarning(false, 0.44f));
        assertFalse(VehicleHud.stallWarning(false, Float.NaN));
    }
}
