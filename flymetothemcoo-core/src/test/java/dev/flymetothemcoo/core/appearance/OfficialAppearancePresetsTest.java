package dev.flymetothemcoo.core.appearance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleType;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Catalog, key naming and platform-safety contracts for the official appearance presets. */
class OfficialAppearancePresetsTest {
    @Test
    void groundCatalogHasTheFourAdvertisedPresetsWithoutFactoryCard() {
        List<OfficialAppearancePresets.AppearancePreset> presets =
                OfficialAppearancePresets.forType(VehicleType.GROUND);
        assertEquals(List.of("ice_blue", "cyber_neon", "crimson_track", "aurora"),
                presets.stream().map(OfficialAppearancePresets.AppearancePreset::id).toList());
        assertEquals(OfficialAppearancePresets.MAX_PRESETS, presets.size());
        for (OfficialAppearancePresets.AppearancePreset preset : presets) {
            assertFalse(preset.appearance().smokeEnabled(),
                    preset.id() + " must not enable smoke on ground vehicles");
            assertEquals(preset.appearance(), preset.appearance().sanitize(VehicleType.GROUND));
        }
    }

    @Test
    void airCatalogHasTheFourAdvertisedPresetsWithoutFactoryCard() {
        List<OfficialAppearancePresets.AppearancePreset> presets =
                OfficialAppearancePresets.forType(VehicleType.AIR);
        assertEquals(List.of("sky_display", "red_arrows", "golden_wing", "aurora_night"),
                presets.stream().map(OfficialAppearancePresets.AppearancePreset::id).toList());
        assertEquals(OfficialAppearancePresets.MAX_PRESETS, presets.size());
        for (OfficialAppearancePresets.AppearancePreset preset : presets) {
            assertTrue(preset.appearance().smokeEnabled(),
                    preset.id() + " is an AIR preset and should enable smoke");
        }
    }

    @Test
    void presetKeysAndRangesAreStable() {
        for (List<OfficialAppearancePresets.AppearancePreset> catalog : List.of(
                OfficialAppearancePresets.forType(VehicleType.GROUND),
                OfficialAppearancePresets.forType(VehicleType.AIR))) {
            for (OfficialAppearancePresets.AppearancePreset preset : catalog) {
                assertEquals("flymetothemcoo.preset.appearance." + preset.id(),
                        preset.nameKey());
                assertEquals("flymetothemcoo.preset.appearance." + preset.id() + ".desc",
                        preset.descKey());
                assertFalse(preset.fallbackName().isBlank());
                assertFalse(preset.fallbackDesc().isBlank());
                VehicleAppearance appearance = preset.appearance();
                assertColor(appearance.ambientPrimaryRgb());
                assertColor(appearance.ambientSecondaryRgb());
                assertColor(appearance.smokeRgb());
                assertTrue(appearance.ambientCycleSeconds()
                        >= VehicleAppearance.MIN_AMBIENT_CYCLE_SECONDS);
                assertTrue(appearance.ambientCycleSeconds()
                        <= VehicleAppearance.MAX_AMBIENT_CYCLE_SECONDS);
            }
        }
    }

    private static void assertColor(int color) {
        assertTrue(color >= 0 && color <= 0xFFFFFF, "color out of 24-bit range: " + color);
    }
}
