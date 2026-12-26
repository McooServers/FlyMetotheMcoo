package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.net.VehicleViews.TuningStockView;
import org.junit.jupiter.api.Test;

/** API 1.13: concise physical readouts for the twelve fixed-wing advanced axes. */
class TuningReadoutsTest {

    @Test
    void everyAdvancedReadoutUsesThePhysicalUnit() {
        FixedWingAeroConfig base = FixedWingAeroConfig.template(FixedWingAeroProfile.CRUISER);
        assertTrue(TuningReadouts.airAdvancedAxis(base, 0, 0f).endsWith("%"));
        assertTrue(TuningReadouts.airAdvancedAxis(base, 1, 0f).endsWith("G"));
        assertTrue(TuningReadouts.airAdvancedAxis(base, 2, 0f).endsWith("%"));
        assertTrue(TuningReadouts.airAdvancedAxis(base, 3, 0f).endsWith("m/s"));
        for (int index = 4; index < 12; index++) {
            assertTrue(TuningReadouts.airAdvancedAxis(base, index, 0f).endsWith("%"),
                    "axis " + index);
        }
        for (int index = 0; index < 12; index++) {
            assertNotEquals("--", TuningReadouts.airAdvancedAxis(base, index, -1f));
            assertNotEquals("--", TuningReadouts.airAdvancedAxis(base, index, 1f));
        }
        assertEquals("--", TuningReadouts.airAdvancedAxis(base, -1, 0f));
        assertEquals("--", TuningReadouts.airAdvancedAxis(base, 12, 0f));
        assertEquals("--", TuningReadouts.airAdvancedAxis((FixedWingAeroConfig) null, 0, 0f));
    }

    @Test
    void readoutsTrackTheUnderlyingAeroValueDirection() {
        FixedWingAeroConfig base = FixedWingAeroConfig.template(FixedWingAeroProfile.CRUISER);
        float fighter = parseNumber(TuningReadouts.airAdvancedAxis(base, 1, -1f));
        float glider = parseNumber(TuningReadouts.airAdvancedAxis(base, 1, 1f));
        assertTrue(fighter > glider, "negative aspect must raise the displayed G limit");
        float slow = parseNumber(TuningReadouts.airAdvancedAxis(base, 3, -1f));
        float fast = parseNumber(TuningReadouts.airAdvancedAxis(base, 3, 1f));
        assertTrue(fast > slow, "positive corner bias must raise the displayed corner speed");
        float highCamber = parseNumber(TuningReadouts.airAdvancedAxis(base, 0, 1f));
        float symmetric = parseNumber(TuningReadouts.airAdvancedAxis(base, 0, -1f));
        assertTrue(highCamber < symmetric,
                "positive camber must reduce the displayed inverted lift ratio");
    }

    @Test
    void stockViewOverloadInfersARepresentativeAeroConfig() {
        TuningStockView stock = new TuningStockView(45f, 2f, 5.5f, 4f, 0.9f, 40f, 1f, 18f);
        for (int index = 0; index < 12; index++) {
            String readout = TuningReadouts.airAdvancedAxis(stock, index, 0f);
            assertNotEquals("--", readout, "axis " + index);
            assertFalse(readout.isBlank());
        }
        assertEquals("--", TuningReadouts.airAdvancedAxis(TuningStockView.EMPTY, 0, 0f));
        assertEquals("--", TuningReadouts.airAdvancedAxis((TuningStockView) null, 0, 0f));
    }

    private static float parseNumber(String text) {
        return Float.parseFloat(text.replace("%", "").replace("G", "").replace("m/s", "").trim());
    }
}
