package dev.flymetothemcoo.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/** API 1.13: twelve-axis fixed-wing record and the extended preset/context contracts. */
class Api113AirAdvancedTuningTest {

    @Test
    void versionIsBumpedTo113() {
        assertEquals("1.13", FlyMeApi.API_VERSION);
        assertEquals(FlyMeApi.API_VERSION, FlyMeApi.apiVersion());
    }

    @Test
    void advancedRecordValidatesSanitizesAndSerializesAllTwelveAxes() {
        assertEquals(12, AirAdvancedTuning.AXIS_COUNT);
        assertEquals(12, AirAdvancedTuning.STOCK.toArray().length);
        assertTrue(AirAdvancedTuning.STOCK.isStock());
        assertTrue(AirAdvancedTuning.STOCK.hasValidAxes());

        AirAdvancedTuning max = AirAdvancedTuning.of(
                1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f);
        assertFalse(max.isStock());
        assertEquals(1f, max.assistAoaCushion(), 0f);
        assertThrows(IllegalArgumentException.class, () -> AirAdvancedTuning.of(
                1.1f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f));
        assertThrows(IllegalArgumentException.class, () -> AirAdvancedTuning.of(
                0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, Float.NaN, 0f, 0f));

        AirAdvancedTuning repaired = AirAdvancedTuning.sanitize(
                Float.NaN, -2f, 2f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f);
        assertEquals(0f, repaired.wingCamber(), 0f);
        assertEquals(-1f, repaired.wingAspect(), 0f);
        assertEquals(1f, repaired.knifeEdge(), 0f);
        assertTrue(repaired.hasValidAxes());

        float[] source = new float[] {Float.NaN, 0.5f};
        AirAdvancedTuning fromArray = AirAdvancedTuning.fromArray(source, 0);
        assertEquals(0f, fromArray.wingCamber(), 0f);
        assertEquals(0.5f, fromArray.wingAspect(), 0f);
        assertEquals(0f, AirAdvancedTuning.fromArray(null, 0).assistAutoTrim(), 0f);
    }

    @Test
    void presetAndContextCompatibilityConstructorsDefaultAdvancedToStock() {
        AirTuningPreset legacy = new AirTuningPreset("p", "n", "N", "d", "D", AirTuning.STOCK);
        assertSame(AirAdvancedTuning.STOCK, legacy.advanced());

        AirAdvancedTuning advanced = AirAdvancedTuning.of(
                0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f, 0.9f, -0.9f, -0.8f, -0.7f);
        AirTuningPreset full = new AirTuningPreset("p", "n", "N", "d", "D", AirTuning.STOCK,
                advanced);
        assertSame(advanced, full.advanced());
        assertSame(AirAdvancedTuning.STOCK, new AirTuningPreset("p", "n", "N", "d", "D",
                AirTuning.STOCK, null).advanced());

        AirTuningContext legacy8 = new AirTuningContext("i", "p:plane", "Plane", "AIRPLANE",
                AirTuning.STOCK, AirTuningBounds.FULL, "", (tuning, name) -> true);
        assertSame(AirAdvancedTuning.STOCK, legacy8.currentAdvanced());
        AirTuningContext legacy10 = new AirTuningContext("i", "p:plane", "Plane", "AIRPLANE",
                AirTuning.STOCK, AirTuningBounds.FULL, "", List.of(), false,
                (tuning, name) -> true);
        assertSame(AirAdvancedTuning.STOCK, legacy10.currentAdvanced());
    }

    @Test
    void threeArgSubmitClampsBaseAxesAndCarriesAdvanced() {
        AirTuningBounds bounds = new AirTuningBounds(
                -0.5f, 0.5f, -0.4f, 0.4f, -0.3f, 0.3f, -0.2f, 0.2f, -0.1f, 0.1f);
        AtomicReference<AirTuning> tuningRef = new AtomicReference<>();
        AtomicReference<AirAdvancedTuning> advancedRef = new AtomicReference<>();
        AirTuningContext.AirTuningSubmitter submitter =
                new AirTuningContext.AirTuningSubmitter() {
                    @Override
                    public boolean submit(AirTuning tuning, String presetName) {
                        return false;
                    }

                    @Override
                    public boolean submit(AirTuning tuning, AirAdvancedTuning advanced,
                                          String presetName) {
                        tuningRef.set(tuning);
                        advancedRef.set(advanced);
                        return true;
                    }
                };
        AirTuningContext context = new AirTuningContext("i", "p:plane", "Plane", "AIRPLANE",
                AirTuning.STOCK, AirAdvancedTuning.STOCK, bounds, "", List.of(), false,
                submitter);
        AirAdvancedTuning advanced = AirAdvancedTuning.of(
                0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f, 0.9f, -0.9f, -0.8f, -0.7f);
        assertTrue(context.submit(new AirTuning(1f, -1f, 1f, -1f, 1f), advanced, "Fast"));
        assertEquals(new AirTuning(0.5f, -0.4f, 0.3f, -0.2f, 0.1f), tuningRef.get());
        assertSame(advanced, advancedRef.get());

        assertTrue(context.submit(null, null, ""));
        assertSame(AirAdvancedTuning.STOCK, advancedRef.get());
        assertEquals(AirTuning.STOCK, tuningRef.get());
    }

    @Test
    void submitterDefaultThreeArgDropsAdvancedAndDelegatesToLegacyTwoArg() {
        AtomicReference<AirTuning> tuningRef = new AtomicReference<>();
        AirTuningContext.AirTuningSubmitter legacy = (tuning, name) -> {
            tuningRef.set(tuning);
            return true;
        };
        AirTuning tuning = AirTuning.of(0.1f, -0.2f, 0.3f, -0.4f, 0.5f);
        assertTrue(legacy.submit(tuning, AirAdvancedTuning.of(
                1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f), "Legacy"));
        assertEquals(tuning, tuningRef.get());
    }
}
