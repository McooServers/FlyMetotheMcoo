package dev.flymetothemcoo.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** API 1.9 advanced ground axes, airborne axes and their compatibility contracts. */
class Api19TuningTest {
    @BeforeEach
    @AfterEach
    void resetFacade() {
        FlyMeApi.clearGroundTuningAddons();
        FlyMeApi.clearAirTuningAddons();
    }

    @Test
    void groundAdvancedTuningValidatesSanitizesAndSerializesAll21Axes() {
        assertEquals(21, GroundAdvancedTuning.AXIS_COUNT);
        assertEquals(21, GroundAdvancedTuning.STOCK.toArray().length);
        assertTrue(GroundAdvancedTuning.STOCK.isStock());
        assertTrue(GroundAdvancedTuning.STOCK.hasValidAxes());

        GroundAdvancedTuning max = GroundAdvancedTuning.of(
                1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f,
                1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f);
        assertEquals(1f, max.lsdPreload(), 0f);
        assertEquals(21, max.toArray().length);
        assertFalse(max.isStock());

        assertThrows(IllegalArgumentException.class,
                () -> GroundAdvancedTuning.of(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f,
                        0f, 0f, 0f, 0f, 0f, -0.1f, 0f, 0f, 0f, 0f),
                "negative downforce is outside [0, 1]");
        assertThrows(IllegalArgumentException.class,
                () -> GroundAdvancedTuning.of(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f,
                        0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 1.1f),
                "lsd preload above one is outside [0, 1]");
        assertThrows(IllegalArgumentException.class,
                () -> GroundAdvancedTuning.of(1.1f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f,
                        0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
                "signed axes stay within [-1, 1]");

        GroundAdvancedTuning repaired = GroundAdvancedTuning.sanitize(
                Float.NaN, -2f, 2f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f,
                0f, 0f, 0f, 0f, 0f, -5f, 5f, 0f, 0f, 5f);
        assertEquals(0f, repaired.tirePressureFront(), 0f);
        assertEquals(-1f, repaired.tirePressureRear(), 0f);
        assertEquals(1f, repaired.lowEndTorque(), 0f);
        assertEquals(0f, repaired.downforceFront(), 0f);
        assertEquals(1f, repaired.downforceRear(), 0f);
        assertEquals(1f, repaired.lsdPreload(), 0f);
        assertTrue(repaired.hasValidAxes());

        float[] source = new float[] {Float.NaN, 0.5f};
        GroundAdvancedTuning fromArray = GroundAdvancedTuning.fromArray(source, 0);
        assertEquals(0f, fromArray.tirePressureFront(), 0f);
        assertEquals(0.5f, fromArray.tirePressureRear(), 0f);
    }

    @Test
    void groundContextKeepsThe18LibraryConstructorAndForwardsAdvancedThrough19Submit() {
        GroundAdvancedTuning advanced = GroundAdvancedTuning.STOCK
                .withAxis(16, 0.8f).withAxis(20, 0.4f);
        AtomicReference<GroundTuning> threeArgTuning = new AtomicReference<>();
        AtomicReference<GroundAdvancedTuning> fourArgAdvanced = new AtomicReference<>();
        GroundTuningContext.GroundTuningSubmitter submitter =
                new GroundTuningContext.GroundTuningSubmitter() {
                    @Override
                    public boolean submit(GroundTuning tuning, Differential differential,
                                          String presetName) {
                        threeArgTuning.set(tuning);
                        return true;
                    }

                    @Override
                    public boolean submit(GroundTuning tuning, Differential differential,
                                          GroundAdvancedTuning value, String presetName) {
                        fourArgAdvanced.set(value);
                        return true;
                    }
                };
        GroundTuningContext legacy = new GroundTuningContext("i", "p:car", "Car",
                GroundTuning.STOCK, GroundTuningBounds.FULL, "AWD", Differential.ZERO,
                Differential.ZERO, "", submitter);
        assertSame(GroundAdvancedTuning.STOCK, legacy.currentAdvancedTuning());
        assertTrue(legacy.submit(GroundTuning.of(0f, 0f, 0f, 0f, 0f), Differential.ZERO, ""));
        assertEquals(GroundTuning.STOCK, threeArgTuning.get());

        GroundTuningContext full = new GroundTuningContext("i", "p:car", "Car",
                GroundTuning.STOCK, GroundTuningBounds.FULL, "AWD", Differential.ZERO,
                Differential.ZERO, "", advanced, submitter);
        assertSame(advanced, full.currentAdvancedTuning());
        assertTrue(full.submit(GroundTuning.STOCK, Differential.ZERO, advanced, ""));
        assertSame(advanced, fourArgAdvanced.get());
        assertTrue(full.submit(null, null, null, null));
        assertSame(GroundAdvancedTuning.STOCK, fourArgAdvanced.get());
    }

    @Test
    void airTuningValidatesBoundsAndClampsTheContextDraft() {
        assertEquals(5, AirTuning.STOCK.toArray().length);
        assertTrue(AirTuning.STOCK.isStock());
        assertThrows(IllegalArgumentException.class, () -> AirTuning.of(1.1f, 0f, 0f, 0f, 0f));
        AirTuning repaired = AirTuning.sanitize(Float.NaN, 2f, -2f, 0.1f, 0f);
        assertEquals(0f, repaired.cruise(), 0f);
        assertEquals(1f, repaired.agility(), 0f);
        assertEquals(-1f, repaired.braking(), 0f);
        assertTrue(repaired.hasValidAxes());

        AirTuningBounds bounds = new AirTuningBounds(
                -0.5f, 0.6f, -0.4f, 0.4f, -0.3f, 0.3f, -0.2f, 0.2f, -0.1f, 0.1f);
        assertTrue(bounds.tunable());
        assertEquals(new AirTuning(0.6f, -0.4f, 0.3f, -0.2f, 0.1f),
                bounds.clamp(new AirTuning(0.9f, -0.9f, 0.9f, -0.9f, 0.9f)));
        assertEquals(AirTuning.STOCK, AirTuningBounds.LOCKED.clamp(null));
        assertFalse(AirTuningBounds.LOCKED.tunable());

        List<AirTuning> submitted = new ArrayList<>();
        AirTuningContext context = new AirTuningContext("i", "p:plane", "Plane", "airplane",
                AirTuning.STOCK, bounds, "Cruise", (tuning, name) -> {
                    submitted.add(tuning);
                    return true;
                });
        assertEquals("AIRPLANE", context.flightProfile());
        assertTrue(context.submit(new AirTuning(1f, -1f, 1f, -1f, 1f), "Cruise"));
        assertEquals(new AirTuning(0.6f, -0.4f, 0.3f, -0.2f, 0.1f), submitted.get(0));
    }

    @Test
    void airTuningAddonsRegisterOrderedDeduplicatedAndIsolated() {
        AirTuningAddon first = new AirAddon(false, null);
        AirTuningAddon second = new AirAddon(true, null);
        AirTuningAddon failing = new AirTuningAddon() {
            @Override
            public boolean overridesNativeEditor(AirTuningContext context) {
                throw new IllegalStateException("boom");
            }

            @Override
            public void openEditor(AirTuningContext context) {
            }
        };
        assertFalse(FlyMeApi.registerAirTuningAddon(null));
        assertTrue(FlyMeApi.registerAirTuningAddon(first));
        assertFalse(FlyMeApi.registerAirTuningAddon(first));
        assertTrue(FlyMeApi.registerAirTuningAddon(failing));
        assertTrue(FlyMeApi.registerAirTuningAddon(second));
        assertEquals(3, FlyMeApi.registeredAirTuningAddonCount());
        assertTrue(FlyMeApi.hasRegisteredAirTuningAddon());
        assertSame(first, FlyMeApi.airTuningAddonSnapshot().get(0));
        assertSame(second, FlyMeApi.airTuningAddonSnapshot().get(2));

        assertTrue(FlyMeApi.unregisterAirTuningAddon(failing));
        assertFalse(FlyMeApi.unregisterAirTuningAddon(failing));
        assertFalse(FlyMeApi.unregisterAirTuningAddon(null));
        assertEquals(2, FlyMeApi.registeredAirTuningAddonCount());
        FlyMeApi.clearAirTuningAddons();
        assertFalse(FlyMeApi.hasRegisteredAirTuningAddon());
    }

    private record AirAddon(boolean claim, String reason) implements AirTuningAddon {
        @Override
        public boolean overridesNativeEditor(AirTuningContext context) {
            return claim;
        }

        @Override
        public String disabledReasonKey(AirTuningContext context) {
            return reason;
        }

        @Override
        public void openEditor(AirTuningContext context) {
        }
    }
}