package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** API 1.13: twelve-axis fixed-wing record, sanitising and shared-carrier bridge contract. */
class AirAdvancedAxesTest {

    @Test
    void stockMinAndMaxAreCompleteAndValid() {
        assertTrue(AirAdvancedAxes.STOCK.isStock());
        assertTrue(AirAdvancedAxes.STOCK.hasValidAxes());
        assertEquals(12, AirAdvancedAxes.AXIS_COUNT);
        for (int index = 0; index < AirAdvancedAxes.AXIS_COUNT; index++) {
            assertEquals(0f, AirAdvancedAxes.STOCK.axis(index), 0f);
            assertEquals(-1f, AirAdvancedAxes.MIN.axis(index), 0f);
            assertEquals(1f, AirAdvancedAxes.MAX.axis(index), 0f);
        }
        assertEquals(0f, AirAdvancedAxes.STOCK.axis(-1), 0f);
        assertEquals(0f, AirAdvancedAxes.STOCK.axis(99), 0f);
    }

    @Test
    void constructorRejectsOutOfRangeAndNormalizesNegativeZero() {
        assertThrows(IllegalArgumentException.class,
                () -> new AirAdvancedAxes(1.01f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f));
        assertThrows(IllegalArgumentException.class,
                () -> new AirAdvancedAxes(0f, Float.NaN, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f));
        AirAdvancedAxes zero = new AirAdvancedAxes(-0.0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f,
                0f, 0f, 0f, 0f);
        assertEquals(0f, zero.wingCamber(), 0f);
        assertEquals(Float.floatToIntBits(0f), Float.floatToIntBits(zero.wingCamber()));
    }

    @Test
    void arraySanitisingRepairsBadValuesAndRespectsOffset() {
        float[] values = {9f, Float.NaN, 0.5f, -2f, 0.25f};
        AirAdvancedAxes axes = AirAdvancedAxes.fromArray(values, 1);
        assertEquals(0f, axes.wingCamber(), 0f, "NaN becomes stock");
        assertEquals(0.5f, axes.wingAspect(), 0f);
        assertEquals(-1f, axes.knifeEdge(), 0f, "values below -1 clamp");
        assertEquals(0.25f, axes.cornerSpeedBias(), 0f);
        assertTrue(axes.hasValidAxes());
        assertTrue(AirAdvancedAxes.fromArray(null, 0).isStock());
        assertEquals(0.5f, AirAdvancedAxes.STOCK.withAxis(4, 0.5f).highSpeedAuthority(), 0f);
        assertEquals(0f, AirAdvancedAxes.STOCK.withAxis(99, 0.5f).assistAoaCushion(), 0f);
    }

    @Test
    void groundCarrierBridgeRoundTripsSlotsZeroToElevenAndZeroesTheRest() {
        AirAdvancedAxes axes = new AirAdvancedAxes(
                0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f, 0.9f, -0.9f, -0.8f, -0.7f);
        GroundTuningAxes carrier = axes.toGroundAxes();
        assertEquals(0.1f, carrier.tirePressureFront(), 0f);
        assertEquals(0.8f, carrier.arbFront(), 0f);
        assertEquals(0.9f, carrier.arbRear(), 0f);
        assertEquals(-0.7f, carrier.dampingBumpFront(), 0f);
        for (int index = 12; index < GroundTuningAxes.AXIS_COUNT; index++) {
            assertEquals(0f, carrier.axis(index), 0f, "ground-only slot " + index + " must be zero");
        }
        assertEquals(axes, AirAdvancedAxes.fromGroundAxes(carrier));
        assertTrue(AirAdvancedAxes.fromGroundAxes(null).isStock());
        assertFalse(AirAdvancedAxes.fromGroundAxes(carrier).isStock());
    }

    @Test
    void groundedCarrierSlotsBeyondElevenNeverLeakIntoFixedWingAxes() {
        GroundTuningAxes busy = GroundTuningAxes.MAX;
        AirAdvancedAxes axes = AirAdvancedAxes.fromGroundAxes(busy);
        for (int index = 0; index < AirAdvancedAxes.AXIS_COUNT; index++) {
            assertEquals(1f, axes.axis(index), 0f);
        }
        assertTrue(axes.toGroundAxes().axis(20) == 0f);
    }
}
