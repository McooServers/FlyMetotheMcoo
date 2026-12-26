package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleType;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Catalog, key naming and physical-range contracts for the official tuning presets. */
class OfficialTuningPresetsTest {
    @Test
    void groundCatalogHasTheFourAdvertisedPresets() {
        assertEquals(4, OfficialTuningPresets.MAX_PRESETS);
        List<OfficialTuningPresets.TuningPreset> presets =
                OfficialTuningPresets.forVehicle(VehicleType.GROUND, "GROUND_BASIC");
        assertEquals(List.of("track_grip", "drift_spec", "offroad", "highway_cruise"),
                presets.stream().map(OfficialTuningPresets.TuningPreset::id).toList());
        assertFalse(presets.get(0).tuning().advanced().isStock(),
                "ground presets must tune the advanced module axes too");
    }

    @Test
    void fixedWingCatalogHasTheFourAdvertisedPresets() {
        List<OfficialTuningPresets.TuningPreset> presets =
                OfficialTuningPresets.forVehicle(VehicleType.AIR, "AIRPLANE");
        assertEquals(List.of("air_cruise", "air_aerobatic", "air_stol", "air_racer"),
                presets.stream().map(OfficialTuningPresets.TuningPreset::id).toList());
        Set<AirAdvancedAxes> advancedSets = new HashSet<>();
        for (OfficialTuningPresets.TuningPreset preset : presets) {
            AirAdvancedAxes advanced = AirAdvancedAxes.fromGroundAxes(preset.tuning().advanced());
            assertFalse(advanced.isStock(),
                    preset.id() + " must carry a tailored fixed-wing advanced setup");
            assertTrue(advanced.hasValidAxes(), preset.id() + " advanced axes must be valid");
            assertTrue(advancedSets.add(advanced),
                    preset.id() + " must have a distinct advanced setup");
        }
    }

    @Test
    void rotorProfilesShareTheThreeRotorPresets() {
        List<String> expected = List.of("rotor_hover", "rotor_agile", "rotor_climb");
        for (String profile : List.of("HELICOPTER", "ROTORCRAFT", "QUADCOPTER")) {
            List<OfficialTuningPresets.TuningPreset> presets =
                    OfficialTuningPresets.forVehicle(VehicleType.AIR, profile);
            assertEquals(expected, presets.stream()
                    .map(OfficialTuningPresets.TuningPreset::id).toList());
            for (OfficialTuningPresets.TuningPreset preset : presets) {
                assertTrue(preset.tuning().advanced().isStock(),
                        profile + " presets must keep every advanced slot at stock");
            }
        }
    }

    @Test
    void spaceshipProfileHasTheThreeShipPresets() {
        List<OfficialTuningPresets.TuningPreset> presets =
                OfficialTuningPresets.forVehicle(VehicleType.AIR, "SPACESHIP");
        assertEquals(List.of("ship_cruise", "ship_agile", "ship_sprint"),
                presets.stream().map(OfficialTuningPresets.TuningPreset::id).toList());
        for (OfficialTuningPresets.TuningPreset preset : presets) {
            assertTrue(preset.tuning().advanced().isStock(),
                    "spaceship presets must keep every advanced slot at stock");
        }
    }

    @Test
    void everyPresetHasStableKeysAndPhysicalValues() {
        Set<String> ids = new HashSet<>();
        for (List<OfficialTuningPresets.TuningPreset> catalog : List.of(
                OfficialTuningPresets.forVehicle(VehicleType.GROUND, null),
                OfficialTuningPresets.forVehicle(VehicleType.AIR, "AIRPLANE"),
                OfficialTuningPresets.forVehicle(VehicleType.AIR, "HELICOPTER"),
                OfficialTuningPresets.forVehicle(VehicleType.AIR, "SPACESHIP"))) {
            for (OfficialTuningPresets.TuningPreset preset : catalog) {
                assertTrue(ids.add(preset.id()), "duplicate preset id: " + preset.id());
                assertEquals("flymetothemcoo.preset.tuning." + preset.id(), preset.nameKey());
                assertEquals("flymetothemcoo.preset.tuning." + preset.id() + ".desc",
                        preset.descKey());
                assertFalse(preset.fallbackName().isBlank());
                assertFalse(preset.fallbackDesc().isBlank());
                assertNotNull(preset.tuning());
                assertPhysicalRanges(preset);
            }
        }
    }

    private static void assertPhysicalRanges(OfficialTuningPresets.TuningPreset preset) {
        VehicleTuning tuning = preset.tuning();
        assertTrue(tuning.hasValidAxes(), preset.id() + " must stay inside [-1, 1]");
        GroundTuningAxes advanced = tuning.advanced();
        assertTrue(advanced.downforceFront() >= 0f && advanced.downforceFront() <= 1f,
                preset.id() + " downforceFront must stay inside [0, 1]");
        assertTrue(advanced.downforceRear() >= 0f && advanced.downforceRear() <= 1f,
                preset.id() + " downforceRear must stay inside [0, 1]");
        assertTrue(advanced.lsdPreload() >= 0f && advanced.lsdPreload() <= 1f,
                preset.id() + " lsdPreload must stay inside [0, 1]");
    }
}
