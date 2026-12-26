package dev.flymetothemcoo.adapter262.definition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.appearance.AmbientLightMode;
import dev.flymetothemcoo.core.appearance.VehicleAppearance;
import dev.flymetothemcoo.core.physics.AirAdvancedAxes;
import dev.flymetothemcoo.core.physics.GroundPhysicsConfig;
import dev.flymetothemcoo.core.physics.GroundProfile;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

/** Pack-authored preset parsing, clamping and non-fatal cap warning contracts. */
class PackPresetParserTest {
    private static final String SOURCE = "test-pack.zip!vehicle.jsonc";

    @Test
    void groundPresetsParseHexColorsAndClampToAuthoredBounds() {
        JsonObject root = JsonParser.parseString("""
                {
                  "id": "test:pack_presets",
                  "type": "GROUND",
                  "model": {"file": "car.bbmodel"},
                  "tuning": {"presets": [
                    {
                      "id": "grip",
                      "name": "  Grip Pack  ",
                      "name_key": "test.preset.grip",
                      "description": "Grip",
                      "gear_ratio": 2.0,
                      "suspension": -2.0,
                      "diff_split": 0.8,
                      "advanced": {"downforce_front": 0.7, "camber_front": -0.5}
                    }
                  ]},
                  "appearance_presets": [
                    {
                      "id": "ice",
                      "name": "Ice",
                      "primary_light_rgb": "#112233",
                      "accent_light_rgb": 4478310,
                      "ambient_enabled": true,
                      "ambient_mode": "BREATHE",
                      "ambient_primary_rgb": "#445566",
                      "ambient_secondary_rgb": "#778899",
                      "ambient_cycle_seconds": 99.0,
                      "smoke_enabled": true,
                      "smoke_rgb": "#AABBCC"
                    }
                  ]
                }
                """).getAsJsonObject();
        PackPresetParser.Result result = PackPresetParser.parse(root, VehicleType.GROUND,
                GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), null, "GROUND_BASIC",
                SOURCE, LoggerFactory.getLogger("pack-preset-test"));

        assertEquals(1, result.tuningPresets().size());
        OfficialTuningPresetsAccess tuning = new OfficialTuningPresetsAccess(
                result.tuningPresets().get(0));
        assertEquals("grip", tuning.id());
        assertEquals("Grip Pack", tuning.fallbackName());
        assertEquals("test.preset.grip", tuning.nameKey());
        assertEquals(0.7f, tuning.tuning().gearRatio(), 1.0e-5f,
                "gear ratio must clamp to the street tuning bounds");
        assertEquals(-0.75f, tuning.tuning().suspension(), 1.0e-5f,
                "suspension must clamp to the street tuning bounds");
        assertEquals(0f, tuning.tuning().diffSplit(), 1.0e-5f,
                "a missing drivetrain must zero the differential axes");
        assertEquals(0.7f, tuning.tuning().advanced().downforceFront(), 1.0e-5f);
        assertEquals(-0.5f, tuning.tuning().advanced().camberFront(), 1.0e-5f);

        assertEquals(1, result.appearancePresets().size());
        var appearance = result.appearancePresets().get(0).appearance();
        assertEquals(0x112233, appearance.primaryLightRgb());
        assertEquals(0x445566, appearance.accentLightRgb());
        assertEquals(AmbientLightMode.BREATHE, appearance.ambientMode());
        assertEquals(0x445566, appearance.ambientPrimaryRgb());
        assertEquals(8.0f, appearance.ambientCycleSeconds(), 1.0e-5f);
        assertFalse(appearance.smokeEnabled(),
                "GROUND appearance presets must force smoke off");
        assertEquals(0xAABBCC, appearance.smokeRgb());
        assertTrue(result.warnings().isEmpty(), "valid presets must not emit warnings");
    }

    @Test
    void fixedWingPresetsKeepAdvancedSlotsAndDropGroundOnlyAxes() {
        JsonObject root = JsonParser.parseString("""
                {
                  "id": "test:air_presets",
                  "type": "AIR",
                  "model": {"file": "plane.bbmodel"},
                  "tuning": {"presets": [
                    {
                      "name": "Cruise",
                      "gear_ratio": 2.0,
                      "advanced": {"camber_front": 0.9, "downforce_rear": 0.8}
                    }
                  ]},
                  "appearance_presets": [
                    {
                      "name": "Air Smoke",
                      "primary_light_rgb": 123,
                      "ambient_enabled": true,
                      "ambient_mode": "BREATHE",
                      "smoke_enabled": true,
                      "smoke_rgb": 255
                    }
                  ]
                }
                """).getAsJsonObject();
        PackPresetParser.Result result = PackPresetParser.parse(root, VehicleType.AIR, null,
                dev.flymetothemcoo.core.physics.AirTuningMath.defaultBoundsFor("AIRPLANE"),
                "AIRPLANE", SOURCE, LoggerFactory.getLogger("pack-preset-test"));

        assertEquals(1, result.tuningPresets().size());
        var tuning = result.tuningPresets().get(0).tuning();
        assertEquals(0.8f, tuning.gearRatio(), 1.0e-5f,
                "AIR gear ratio must clamp to the AIRPLANE tuning bounds");
        AirAdvancedAxes advanced = AirAdvancedAxes.fromGroundAxes(tuning.advanced());
        assertEquals(0.9f, advanced.cornerSpeedBias(), 1.0e-5f,
                "slot 3 of the shared carrier is the fixed-wing corner-speed axis");
        assertEquals(0f, tuning.advanced().downforceRear(), 1.0e-5f,
                "fixed-wing presets must zero slots 12..20");
        assertFalse(AirAdvancedAxes.fromGroundAxes(tuning.advanced()).isStock());
        VehicleAppearance appearance = result.appearancePresets().get(0).appearance();
        assertTrue(appearance.smokeEnabled(), "AIR appearance presets may enable smoke");
        assertFalse(appearance.ambientEnabled(),
                "AIR appearance presets must sanitize ambient light off");
        assertEquals(AmbientLightMode.OFF, appearance.ambientMode(),
                "AIR appearance presets must sanitize ambient mode to OFF");
    }

    @Test
    void fixedWingGroupedAirKeysPreserveAllTwelveSlots() {
        JsonObject root = JsonParser.parseString("""
                {
                  "id": "test:air_adv",
                  "type": "AIR",
                  "model": {"file": "plane.bbmodel"},
                  "tuning": {"presets": [
                    {
                      "name": "Aero",
                      "gear_ratio": 0.4,
                      "air_aero": {"wing_camber": -0.9, "wing_aspect": 0.5,
                                   "knife_edge": 0.6, "corner_speed_bias": -0.7,
                                   "high_speed_authority": 0.8},
                      "air_control": {"roll_response": 0.9, "pitch_response": -0.4,
                                      "yaw_response": 0.3},
                      "air_assist": {"auto_level": -1.0, "coord_turn": 1.0,
                                     "auto_trim": -0.5, "aoa_cushion": 0.7}
                    }
                  ]}
                }
                """).getAsJsonObject();
        PackPresetParser.Result result = PackPresetParser.parse(root, VehicleType.AIR, null,
                dev.flymetothemcoo.core.physics.AirTuningMath.defaultBoundsFor("AIRPLANE"),
                "AIRPLANE", SOURCE, LoggerFactory.getLogger("pack-preset-test"));

        AirAdvancedAxes advanced = AirAdvancedAxes.fromGroundAxes(
                result.tuningPresets().get(0).tuning().advanced());
        assertEquals(-0.9f, advanced.wingCamber(), 1.0e-5f);
        assertEquals(0.5f, advanced.wingAspect(), 1.0e-5f);
        assertEquals(0.6f, advanced.knifeEdge(), 1.0e-5f);
        assertEquals(-0.7f, advanced.cornerSpeedBias(), 1.0e-5f);
        assertEquals(0.8f, advanced.highSpeedAuthority(), 1.0e-5f);
        assertEquals(0.9f, advanced.rollResponse(), 1.0e-5f);
        assertEquals(-0.4f, advanced.pitchResponse(), 1.0e-5f);
        assertEquals(0.3f, advanced.yawResponse(), 1.0e-5f);
        assertEquals(-1.0f, advanced.assistAutoLevel(), 1.0e-5f);
        assertEquals(1.0f, advanced.assistCoordTurn(), 1.0e-5f);
        assertEquals(-0.5f, advanced.assistAutoTrim(), 1.0e-5f);
        assertEquals(0.7f, advanced.assistAoaCushion(), 1.0e-5f);
    }

    @Test
    void nonAirplaneProfilesDiscardAllAdvancedAxes() {
        JsonObject root = JsonParser.parseString("""
                {
                  "id": "test:heli_adv",
                  "type": "AIR",
                  "model": {"file": "heli.bbmodel"},
                  "tuning": {"presets": [
                    {
                      "name": "Heli",
                      "air_aero": {"wing_camber": 0.9, "wing_aspect": 0.5},
                      "air_control": {"roll_response": 0.8}
                    }
                  ]}
                }
                """).getAsJsonObject();
        PackPresetParser.Result result = PackPresetParser.parse(root, VehicleType.AIR, null,
                dev.flymetothemcoo.core.physics.AirTuningMath.defaultBoundsFor("HELICOPTER"),
                "HELICOPTER", SOURCE, LoggerFactory.getLogger("pack-preset-test"));
        assertTrue(result.tuningPresets().get(0).tuning().advanced().isStock(),
                "non-airplane profiles must strip every advanced slot");
    }

    @Test
    void excessAndMalformedEntriesAreSkippedWithNonFatalWarnings() {
        StringBuilder presets = new StringBuilder("[");
        for (int index = 0; index < 6; index++) {
            if (index > 0) {
                presets.append(',');
            }
            presets.append("{\"name\":\"T").append(index).append("\"}");
        }
        presets.append(']');
        JsonObject root = JsonParser.parseString("""
                {
                  "id": "test:capped",
                  "type": "GROUND",
                  "model": {"file": "car.bbmodel"},
                  "tuning": {"presets": %s},
                  "appearance_presets": [
                    {"name": "A0"}, {"not_an_object": true}, {"name": "A2"},
                    {"name": "A3"}, {"name": "A4"}, {"name": "A5"}
                  ]
                }
                """.formatted(presets)).getAsJsonObject();

        PackPresetParser.Result result = PackPresetParser.parse(root, VehicleType.GROUND,
                GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), null, "GROUND_BASIC",
                SOURCE, LoggerFactory.getLogger("pack-preset-test"));

        assertEquals(4, result.tuningPresets().size());
        assertEquals(List.of("pack_tuning_1", "pack_tuning_2", "pack_tuning_3",
                "pack_tuning_4"), result.tuningPresets().stream()
                .map(OfficialTuningPresetsAccess::new).map(OfficialTuningPresetsAccess::id)
                .toList());
        assertEquals(4, result.appearancePresets().size());
        assertEquals(2L, result.warnings().stream().filter(w -> w.contains("超出上限")).count());
        assertTrue(result.warnings().stream().anyMatch(w -> w.contains("appearance_presets[1]")));
    }

    @Test
    void definitionLoaderCarriesPresetLists() {
        VehicleDefinition definition = DefinitionLoader.parseJsonObject(JsonParser.parseString("""
                {
                  "id": "test:loader_presets",
                  "type": "GROUND",
                  "model": {"file": "car.bbmodel"},
                  "tuning": {"presets": [{"name": "Loaded"}]},
                  "appearance_presets": [{"name": "Loaded Look"}]
                }
                """).getAsJsonObject(), "test", false,
                LoggerFactory.getLogger("pack-preset-test"));
        assertEquals(1, definition.tuningPresets().size());
        assertEquals("Loaded", definition.tuningPresets().get(0).fallbackName());
        assertEquals(1, definition.appearancePresets().size());
        assertEquals("Loaded Look", definition.appearancePresets().get(0).fallbackName());
    }

    /** Small accessor wrapper keeps the test readable without importing the nested record everywhere. */
    private record OfficialTuningPresetsAccess(
            dev.flymetothemcoo.core.physics.OfficialTuningPresets.TuningPreset preset) {
        String id() {
            return preset.id();
        }

        String nameKey() {
            return preset.nameKey();
        }

        String fallbackName() {
            return preset.fallbackName();
        }

        dev.flymetothemcoo.core.physics.VehicleTuning tuning() {
            return preset.tuning();
        }
    }
}
