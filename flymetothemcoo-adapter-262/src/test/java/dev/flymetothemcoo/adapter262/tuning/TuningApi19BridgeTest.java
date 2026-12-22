package dev.flymetothemcoo.adapter262.tuning;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.api.AirTuning;
import dev.flymetothemcoo.api.AirTuningAddon;
import dev.flymetothemcoo.api.AirTuningBounds;
import dev.flymetothemcoo.api.AirTuningContext;
import dev.flymetothemcoo.api.Differential;
import dev.flymetothemcoo.api.GroundAdvancedTuning;
import dev.flymetothemcoo.api.GroundTuning;
import dev.flymetothemcoo.api.GroundTuningAddon;
import dev.flymetothemcoo.api.GroundTuningBounds;
import dev.flymetothemcoo.api.GroundTuningContext;
import dev.flymetothemcoo.core.net.VehicleViews.TuningBoundsView;
import dev.flymetothemcoo.core.physics.GroundTuningAxes;
import dev.flymetothemcoo.core.physics.VehicleTuning;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/**
 * API 1.9 bridge contracts: 1.8 submit keeps advanced axes, 1.9 submit owns all 29 axes, and
 * airborne add-ons claim/fall back with full fault isolation.
 */
class TuningApi19BridgeTest {
    private static final TuningBoundsView GROUND_BOUNDS = new TuningBoundsView(
            -0.5f, 0.5f, -0.6f, 0.6f, -0.7f, 0.7f, -0.8f, 0.8f, -0.9f, 0.9f,
            true, "AWD", 0.4f, 0.2f, 0.1f);
    private static final TuningBoundsView AIR_BOUNDS = new TuningBoundsView(
            -0.7f, 0.8f, -0.6f, 0.65f, -0.7f, 0.75f, -0.7f, 0.7f, -0.75f, 0.7f,
            false, "", 0f, 0f, 0f);

    @Test
    void legacyGroundSubmitPreservesTheInstancesAdvancedAxes() {
        GroundTuningAxes persisted = GroundTuningAxes.STOCK
                .withAxis(3, -0.5f).withAxis(16, 0.7f).withAxis(20, 0.4f);
        VehicleTuning current = new VehicleTuning(0.1f, 0f, 0f, 0f, 0f, 0f, 0f, 0f,
                "Old", persisted);
        AtomicReference<VehicleTuning> applied = new AtomicReference<>();
        GroundTuningContext.GroundTuningSubmitter submitter =
                GroundTuningViewMapper.preservingSubmitter(current, tuning -> {
                    applied.set(tuning);
                    return true;
                });
        assertTrue(submitter.submit(GroundTuning.of(0.2f, 0.3f, 0f, 0f, 0f),
                Differential.offset(0f, 0.1f, 0f), "Legacy"));
        assertEquals(0.2f, applied.get().gearRatio(), 0f);
        assertEquals(0.3f, applied.get().driftBalance(), 0f);
        assertEquals(persisted, applied.get().advanced(),
                "a 1.8 add-on must never wipe the player's advanced setup");
    }

    @Test
    void advancedGroundSubmitCarriesAll29Axes() {
        VehicleTuning current = new VehicleTuning(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, "");
        AtomicReference<VehicleTuning> applied = new AtomicReference<>();
        GroundTuningContext.GroundTuningSubmitter submitter =
                GroundTuningViewMapper.preservingSubmitter(current, tuning -> {
                    applied.set(tuning);
                    return true;
                });
        GroundAdvancedTuning advanced = GroundAdvancedTuning.STOCK
                .withAxis(4, -0.6f).withAxis(17, 0.5f).withAxis(19, 0.25f).withAxis(20, 0.3f);
        assertTrue(submitter.submit(GroundTuning.of(0.1f, -0.2f, 0.3f, 0.4f, 0.5f),
                Differential.offset(0.1f, 0.2f, -0.3f), advanced, "Full"));
        VehicleTuning tuning = applied.get();
        assertEquals(0.1f, tuning.gearRatio(), 0f);
        assertEquals(0.5f, tuning.steeringRatio(), 0f);
        assertEquals(0.1f, tuning.diffSplit(), 0f);
        assertEquals(0.2f, tuning.diffAccel(), 0f);
        assertEquals(-0.3f, tuning.diffCoast(), 0f);
        assertEquals(-0.6f, tuning.advanced().camberRear(), 0f);
        assertEquals(0.5f, tuning.advanced().downforceRear(), 0f);
        assertEquals(0.25f, tuning.advanced().brakePressure(), 0f);
        assertEquals(0.3f, tuning.advanced().lsdPreload(), 0f);
        assertEquals("Full", tuning.presetName());
    }

    @Test
    void groundAdvancedRoundTripsThroughTheApiRecord() {
        GroundTuningAxes core = GroundTuningAxes.STOCK
                .withAxis(0, -0.4f).withAxis(5, 0.6f).withAxis(9, -0.2f).withAxis(15, 0.35f)
                .withAxis(18, -0.5f);
        GroundAdvancedTuning api = GroundTuningViewMapper.apiAdvancedTuning(
                new VehicleTuning(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, "", core));
        assertTrue(api.hasValidAxes());
        assertEquals(core, GroundTuningViewMapper.coreAdvancedTuning(api));
    }

    @Test
    void airborneMapperClampsBoundsAndBuildsASubmittingContext() {
        VehicleTuning current = new VehicleTuning(0.2f, -0.1f, 0.3f, 0.4f, 0.5f,
                0f, 0f, 0f, "Cruise");
        assertEquals(new AirTuning(0.2f, -0.1f, 0.3f, 0.4f, 0.5f),
                AirTuningViewMapper.apiTuning(current));
        assertEquals(new AirTuningBounds(-0.7f, 0.8f, -0.6f, 0.65f, -0.7f, 0.75f,
                -0.7f, 0.7f, -0.75f, 0.7f), AirTuningViewMapper.apiBounds(AIR_BOUNDS));

        AtomicReference<VehicleTuning> applied = new AtomicReference<>();
        AirTuningContext context = AirTuningViewMapper.buildContext("i", "p:plane", "Plane",
                "AIRPLANE", AIR_BOUNDS, current,
                (tuning, preset) -> {
                    applied.set(AirTuningViewMapper.coreTuning(tuning, preset));
                    return true;
                });
        assertEquals("AIRPLANE", context.flightProfile());
        assertEquals(current.presetName(), context.presetName());
        assertTrue(context.submit(new AirTuning(1f, -1f, 1f, -1f, 1f), "Fast"));
        assertEquals(0.8f, applied.get().gearRatio(), 0f);
        assertEquals(-0.6f, applied.get().driftBalance(), 0f);
        assertEquals(0.75f, applied.get().brakeBias(), 0f);
        assertEquals(-0.7f, applied.get().suspension(), 0f);
        assertEquals(0.7f, applied.get().steeringRatio(), 0f);
        assertEquals("Fast", applied.get().presetName());
    }

    @Test
    void airborneAddonsClaimInOrderAndFallBackSafely() {
        AirTuningContext context = new AirTuningContext("i", "p:plane", "Plane", "HELICOPTER",
                AirTuning.STOCK, AirTuningBounds.FULL, "", (tuning, name) -> true);
        AirTuningAddon boom = new AirTuningAddon() {
            @Override
            public boolean overridesNativeEditor(AirTuningContext value) {
                throw new AssertionError("broken add-on");
            }

            @Override
            public void openEditor(AirTuningContext value) {
            }
        };
        AirTuningAddon opens = new AirTuningAddon() {
            @Override
            public boolean overridesNativeEditor(AirTuningContext value) {
                return true;
            }

            @Override
            public void openEditor(AirTuningContext value) {
            }
        };
        assertFalse(AirTuningAddonBridge.evaluate(List.of(boom), context).externalEditor());
        assertSame(opens, AirTuningAddonBridge.evaluate(List.of(boom, opens), context).addon());
        assertTrue(AirTuningAddonBridge.open(AirTuningAddonBridge.evaluate(
                List.of(opens), context)));
        assertFalse(AirTuningAddonBridge.open(AirTuningAddonBridge.evaluate(
                List.of(boom), context)));

        AirTuningAddon disabled = new AirTuningAddon() {
            @Override
            public boolean overridesNativeEditor(AirTuningContext value) {
                return true;
            }

            @Override
            public String disabledReasonKey(AirTuningContext value) {
                return "flymetothemcoo.gui.tuning.addon.unavailable";
            }

            @Override
            public void openEditor(AirTuningContext value) {
            }
        };
        var evaluation = AirTuningAddonBridge.evaluate(List.of(disabled), context);
        assertTrue(evaluation.disabled());
        assertFalse(evaluation.externalEditor());
    }

    @Test
    void groundAddonStillUsesTheOriginalContextConstructor() {
        GroundTuningContext context = new GroundTuningContext("i", "p:car", "Car",
                GroundTuning.STOCK, GroundTuningBounds.FULL, "RWD", Differential.ZERO,
                Differential.ZERO, "", (tuning, differential, name) -> true);
        GroundTuningAddon addon = new GroundTuningAddon() {
            @Override
            public boolean overridesNativeEditor(GroundTuningContext value) {
                return true;
            }

            @Override
            public void openEditor(GroundTuningContext value) {
            }
        };
        assertSame(addon, GroundTuningAddonBridge.evaluate(List.of(addon), context).addon());
        assertSame(GroundAdvancedTuning.STOCK, context.currentAdvancedTuning());
    }
}