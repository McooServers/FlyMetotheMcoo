package dev.flymetothemcoo.adapter262.tuning;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.api.AirTuning;
import dev.flymetothemcoo.api.AirTuningBounds;
import dev.flymetothemcoo.api.AirTuningContext;
import dev.flymetothemcoo.api.AirTuningPreset;
import dev.flymetothemcoo.core.net.VehicleViews.TuningBoundsView;
import dev.flymetothemcoo.core.physics.OfficialTuningPresets;
import dev.flymetothemcoo.core.physics.VehicleTuning;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/** Core <-> API airborne tuning mapping and API 1.10 preset contracts. */
class AirTuningViewMapperTest {
    private static final TuningBoundsView BOUNDS = new TuningBoundsView(
            -0.5f, 0.5f, -0.6f, 0.6f, -0.7f, 0.7f, -0.8f, 0.8f, -0.9f, 0.9f,
            false, "", 0f, 0f, 0f);

    @Test
    void mapsTuningAndBoundsBothWays() {
        VehicleTuning tuning = new VehicleTuning(0.25f, -0.5f, 0.1f, 0.2f, -0.3f,
                0f, 0f, 0f, "Cruise");
        assertEquals(AirTuning.of(0.25f, -0.5f, 0.1f, 0.2f, -0.3f),
                AirTuningViewMapper.apiTuning(tuning));
        assertEquals(-0.5f, AirTuningViewMapper.apiBounds(BOUNDS).cruiseMin());
        assertEquals(0.9f, AirTuningViewMapper.apiBounds(BOUNDS).powerMax());
        assertEquals(AirTuning.STOCK, AirTuningViewMapper.apiTuning(null));
        assertEquals(AirTuningBounds.LOCKED, AirTuningViewMapper.apiBounds(null));

        VehicleTuning merged = AirTuningViewMapper.coreTuning(
                AirTuning.of(0.1f, 0.2f, 0.3f, 0.4f, 0.5f), "Preset");
        assertEquals(0.1f, merged.gearRatio());
        assertEquals(0.5f, merged.steeringRatio());
        assertEquals(0f, merged.diffSplit());
        assertEquals("Preset", merged.presetName());
    }

    @Test
    void officialPresetsFollowTheFlightProfile() {
        List<AirTuningPreset> wing = AirTuningViewMapper.resolvePresets(List.of(), "AIRPLANE");
        assertEquals(List.of("air_cruise", "air_aerobatic", "air_stol", "air_racer"),
                wing.stream().map(AirTuningPreset::id).toList());
        List<AirTuningPreset> rotor = AirTuningViewMapper.resolvePresets(null, "HELICOPTER");
        assertEquals(List.of("rotor_hover", "rotor_agile", "rotor_climb"),
                rotor.stream().map(AirTuningPreset::id).toList());
        List<AirTuningPreset> ship = AirTuningViewMapper.resolvePresets(List.of(), "SPACESHIP");
        assertEquals(List.of("ship_cruise", "ship_agile", "ship_sprint"),
                ship.stream().map(AirTuningPreset::id).toList());
        assertFalse(AirTuningViewMapper.packAuthored(List.of()));
    }

    @Test
    void packPresetsWinAndKeepTheFiveAxisTuning() {
        VehicleTuning tuning = new VehicleTuning(0.4f, 0.1f, -0.2f, 0.3f, 0.5f,
                0f, 0f, 0f, "Pack");
        OfficialTuningPresets.TuningPreset packPreset = new OfficialTuningPresets.TuningPreset(
                "pack_air", "name.key", "Pack Air", "desc.key", "Pack description", tuning);
        assertTrue(AirTuningViewMapper.packAuthored(List.of(packPreset)));
        List<AirTuningPreset> presets =
                AirTuningViewMapper.resolvePresets(List.of(packPreset), "AIRPLANE");
        assertEquals(1, presets.size());
        assertEquals("pack_air", presets.get(0).id());
        assertEquals(AirTuning.of(0.4f, 0.1f, -0.2f, 0.3f, 0.5f), presets.get(0).tuning());
    }

    @Test
    void buildContextCarriesPresetsAndClampsDraft() {
        AirTuningPreset preset = new AirTuningPreset("p", "n", "N", "d", "D", AirTuning.STOCK);
        AtomicReference<AirTuning> submitted = new AtomicReference<>();
        AirTuningContext context = AirTuningViewMapper.buildContext("i", "p:plane", "Plane",
                "AIRPLANE", BOUNDS, VehicleTuning.STOCK, List.of(preset), true,
                (tuning, name) -> {
                    submitted.set(tuning);
                    return true;
                });
        assertSame(preset, context.presets().get(0));
        assertTrue(context.packAuthoredPresets());
        assertTrue(context.submit(AirTuning.of(0.9f, -0.9f, 0f, 0f, 0f), ""));
        assertEquals(0.5f, submitted.get().cruise());
        assertEquals(-0.6f, submitted.get().agility());
    }
}
