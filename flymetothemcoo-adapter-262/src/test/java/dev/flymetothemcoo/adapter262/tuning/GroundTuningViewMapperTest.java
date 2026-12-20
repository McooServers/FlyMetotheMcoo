package dev.flymetothemcoo.adapter262.tuning;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.api.Differential;
import dev.flymetothemcoo.api.GroundTuning;
import dev.flymetothemcoo.api.GroundTuningBounds;
import dev.flymetothemcoo.api.GroundTuningContext;
import dev.flymetothemcoo.core.net.VehicleViews.TuningBoundsView;
import dev.flymetothemcoo.core.physics.VehicleTuning;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/** Core <-> API 1.8 tuning value mapping contracts shared by the native and add-on editors. */
class GroundTuningViewMapperTest {
    private static final TuningBoundsView BOUNDS = new TuningBoundsView(
            -0.5f, 0.5f, -0.6f, 0.6f, -0.7f, 0.7f, -0.8f, 0.8f, -0.9f, 0.9f,
            true, "AWD", 0.4f, 0.2f, 0.1f);

    @Test
    void mapsBoundsTuningAndDifferentialBothWays() {
        VehicleTuning tuning = new VehicleTuning(0.25f, -0.5f, 0.1f, 0.2f, -0.3f,
                0.4f, -0.2f, 0.1f, "Hill");
        var apiBounds = GroundTuningViewMapper.apiBounds(BOUNDS);
        assertEquals(-0.5f, apiBounds.gearMin());
        assertEquals(0.9f, apiBounds.steeringMax());
        assertEquals(GroundTuning.of(0.25f, -0.5f, 0.1f, 0.2f, -0.3f),
                GroundTuningViewMapper.apiTuning(tuning));
        assertEquals(Differential.stock(0.4f, 0.2f, 0.1f),
                GroundTuningViewMapper.stockDifferential(BOUNDS));
        assertEquals(Differential.offset(0.4f, -0.2f, 0.1f),
                GroundTuningViewMapper.differentialOffset(tuning));

        VehicleTuning merged = GroundTuningViewMapper.coreTuning(
                GroundTuning.of(0.1f, 0.2f, 0.3f, 0.4f, 0.5f),
                Differential.offset(-0.1f, 0.2f, -0.3f), "Preset");
        assertEquals(0.1f, merged.gearRatio());
        assertEquals(0.5f, merged.steeringRatio());
        assertEquals(-0.1f, merged.diffSplit());
        assertEquals(0.2f, merged.diffAccel());
        assertEquals(-0.3f, merged.diffCoast());
        assertEquals("Preset", merged.presetName());
    }

    @Test
    void missingDrivetrainAndNullInputsStayLockedAndStock() {
        assertEquals(Differential.ZERO, GroundTuningViewMapper.stockDifferential(
                TuningBoundsView.LOCKED));
        assertEquals(Differential.ZERO, GroundTuningViewMapper.stockDifferential(null));
        assertEquals(GroundTuning.STOCK, GroundTuningViewMapper.apiTuning(null));
        assertEquals(GroundTuningBounds.LOCKED, GroundTuningViewMapper.apiBounds(null));
    }

    @Test
    void contextCarriesStockAndSubmitterAndClampsDraft() {
        AtomicReference<GroundTuning> submitted = new AtomicReference<>();
        GroundTuningContext context = GroundTuningViewMapper.buildContext("i", "p:car", "Car",
                BOUNDS, new VehicleTuning(0.4f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, ""),
                (tuning, differential, name) -> {
                    submitted.set(tuning);
                    return true;
                });
        assertEquals("AWD", context.drivetrainType());
        assertEquals(Differential.stock(0.4f, 0.2f, 0.1f), context.stockDifferential());
        assertTrue(context.submit(GroundTuning.of(0.9f, -0.9f, 0f, 0f, 0f),
                Differential.ZERO, ""));
        assertEquals(0.5f, submitted.get().gearRatio());
        assertEquals(-0.6f, submitted.get().driftBalance());
    }

}
