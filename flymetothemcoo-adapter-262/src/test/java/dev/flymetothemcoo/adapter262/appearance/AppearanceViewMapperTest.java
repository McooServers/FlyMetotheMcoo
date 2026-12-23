package dev.flymetothemcoo.adapter262.appearance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.api.AmbientLightMode;
import dev.flymetothemcoo.api.AppearanceContext;
import dev.flymetothemcoo.api.AppearancePreset;
import dev.flymetothemcoo.api.VehicleAppearance;
import dev.flymetothemcoo.core.appearance.OfficialAppearancePresets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/** Core <-> API 1.10 appearance value mapping and preset-resolution contracts. */
class AppearanceViewMapperTest {

    @Test
    void mapsEveryFieldAndAmbientModeBothWays() {
        dev.flymetothemcoo.core.appearance.VehicleAppearance core =
                new dev.flymetothemcoo.core.appearance.VehicleAppearance(
                        0x112233, -1, true,
                        dev.flymetothemcoo.core.appearance.AmbientLightMode.BREATHE,
                        0x445566, 0x778899, 5f, false, 0xABCDEF);
        VehicleAppearance api = AppearanceViewMapper.toApi(core);
        assertEquals(0x112233, api.primaryLightRgb());
        assertEquals(-1, api.accentLightRgb());
        assertTrue(api.ambientEnabled());
        assertEquals(AmbientLightMode.BREATHING, api.ambientMode());
        assertEquals(0x445566, api.ambientPrimaryRgb());
        assertEquals(0x778899, api.ambientSecondaryRgb());
        assertEquals(5f, api.ambientCycleSeconds());
        assertFalse(api.smokeEnabled());
        assertEquals(0xABCDEF, api.smokeRgb());
        assertEquals(core, AppearanceViewMapper.toCore(api));

        dev.flymetothemcoo.core.appearance.VehicleAppearance dual =
                new dev.flymetothemcoo.core.appearance.VehicleAppearance(0, 0, true,
                        dev.flymetothemcoo.core.appearance.AmbientLightMode.DUAL_CYCLE,
                        0x010203, 0x040506, 4f, true, 0xFFFFFF);
        assertEquals(AmbientLightMode.DUAL_ALTERNATE,
                AppearanceViewMapper.toApi(dual).ambientMode());
        assertEquals(dual, AppearanceViewMapper.toCore(AppearanceViewMapper.toApi(dual)));

        assertEquals(VehicleAppearance.DEFAULT, AppearanceViewMapper.toApi(null));
        assertEquals(dev.flymetothemcoo.core.appearance.VehicleAppearance.DEFAULT,
                AppearanceViewMapper.toCore(null));
    }

    @Test
    void sanitizesByVehicleTypeWithoutLosingSupportedFields() {
        dev.flymetothemcoo.core.appearance.VehicleAppearance core =
                new dev.flymetothemcoo.core.appearance.VehicleAppearance(0x111111, 0x222222,
                        true, dev.flymetothemcoo.core.appearance.AmbientLightMode.STATIC,
                        0x333333, 0x444444, 4f, true, 0x555555);
        VehicleAppearance air = AppearanceViewMapper.toApi(core, true);
        assertFalse(air.ambientEnabled(), "AIR must never expose chassis ambient light");
        assertEquals(AmbientLightMode.OFF, air.ambientMode());
        assertTrue(air.smokeEnabled(), "AIR keeps its smoke capability");
        assertEquals(0x555555, air.smokeRgb());
        assertEquals(0x111111, air.primaryLightRgb());

        VehicleAppearance ground = AppearanceViewMapper.toApi(core, false);
        assertTrue(ground.ambientEnabled());
        assertFalse(ground.smokeEnabled(), "GROUND must never expose performance smoke");
        assertEquals(0x333333, ground.ambientPrimaryRgb());
    }

    @Test
    void officialPresetsFallBackToGroundOrAirCatalogue() {
        AppearanceViewMapper.PresetResolution ground =
                AppearanceViewMapper.resolvePresets(false, List.of());
        assertFalse(ground.packAuthoredPresets());
        assertEquals(List.of("ice_blue", "cyber_neon", "crimson_track", "aurora"),
                ground.presets().stream().map(AppearancePreset::id).toList());

        AppearanceViewMapper.PresetResolution air =
                AppearanceViewMapper.resolvePresets(true, null);
        assertFalse(air.packAuthoredPresets());
        assertEquals(List.of("sky_display", "red_arrows", "golden_wing", "aurora_night"),
                air.presets().stream().map(AppearancePreset::id).toList());
        assertTrue(air.presets().get(0).appearance().smokeEnabled());
    }

    @Test
    void packPresetsWinAndMapCompleteAppearance() {
        dev.flymetothemcoo.core.appearance.VehicleAppearance core =
                new dev.flymetothemcoo.core.appearance.VehicleAppearance(0x010203, -1, true,
                        dev.flymetothemcoo.core.appearance.AmbientLightMode.RAINBOW,
                        0x040506, 0x070809, 6f, false, 0xFFFFFF);
        OfficialAppearancePresets.AppearancePreset packPreset =
                new OfficialAppearancePresets.AppearancePreset("pack_glow", "key.name", "Pack",
                        "key.desc", "Pack desc", core);
        AppearanceViewMapper.PresetResolution resolution =
                AppearanceViewMapper.resolvePresets(false, List.of(packPreset));
        assertTrue(resolution.packAuthoredPresets());
        assertEquals(1, resolution.presets().size());
        AppearancePreset mapped = resolution.presets().get(0);
        assertEquals("pack_glow", mapped.id());
        assertEquals("key.name", mapped.nameKey());
        assertEquals("Pack", mapped.name());
        assertEquals("key.desc", mapped.descriptionKey());
        assertEquals("Pack desc", mapped.description());
        assertEquals(AmbientLightMode.RAINBOW, mapped.appearance().ambientMode());
    }

    @Test
    void apiColorMathIsBitExactWithTheCoreRenderer() {
        dev.flymetothemcoo.core.appearance.VehicleAppearance[] cases = {
                new dev.flymetothemcoo.core.appearance.VehicleAppearance(-1, -1, true,
                        dev.flymetothemcoo.core.appearance.AmbientLightMode.STATIC,
                        0x123456, 0x654321, 4f, false, 0xFFFFFF),
                new dev.flymetothemcoo.core.appearance.VehicleAppearance(-1, -1, true,
                        dev.flymetothemcoo.core.appearance.AmbientLightMode.BREATHE,
                        0x38BDF8, 0xA855F7, 2f, false, 0xFFFFFF),
                new dev.flymetothemcoo.core.appearance.VehicleAppearance(-1, -1, true,
                        dev.flymetothemcoo.core.appearance.AmbientLightMode.RAINBOW,
                        0x38BDF8, 0xA855F7, 8f, false, 0xFFFFFF),
                new dev.flymetothemcoo.core.appearance.VehicleAppearance(-1, -1, true,
                        dev.flymetothemcoo.core.appearance.AmbientLightMode.DUAL_CYCLE,
                        0x112233, 0x445566, 3.5f, false, 0xFFFFFF),
                new dev.flymetothemcoo.core.appearance.VehicleAppearance(-1, -1, false,
                        dev.flymetothemcoo.core.appearance.AmbientLightMode.OFF,
                        0x112233, 0x445566, 4f, false, 0xFFFFFF)};
        double[] times = {0.0, 0.1, 1.0, 2.0, 3.7, -0.9, 10.25, Double.NaN,
                Double.POSITIVE_INFINITY};
        for (dev.flymetothemcoo.core.appearance.VehicleAppearance core : cases) {
            VehicleAppearance api = AppearanceViewMapper.toApi(core);
            for (double time : times) {
                assertEquals(dev.flymetothemcoo.core.appearance.AppearanceColorMath
                                .resolveAmbientRgb(core, time),
                        api.resolveAmbientRgb(time),
                        "RGB mismatch at t=" + time + " mode=" + core.ambientMode());
                assertEquals(dev.flymetothemcoo.core.appearance.AppearanceColorMath
                                .resolveAmbientAlpha(core, time),
                        api.resolveAmbientAlpha(time), 0f,
                        "alpha mismatch at t=" + time + " mode=" + core.ambientMode());
            }
        }
    }

    @Test
    void buildContextCarriesPresetsAndSanitizedCurrentAppearance() {
        dev.flymetothemcoo.core.appearance.VehicleAppearance core =
                new dev.flymetothemcoo.core.appearance.VehicleAppearance(-1, -1, true,
                        dev.flymetothemcoo.core.appearance.AmbientLightMode.STATIC,
                        0x112233, 0x445566, 4f, true, 0xFFFFFF);
        AppearancePreset preset = new AppearancePreset("p", "n", "N", "d", "D",
                VehicleAppearance.DEFAULT);
        AtomicReference<VehicleAppearance> submitted = new AtomicReference<>();
        AppearanceContext context = AppearanceViewMapper.buildContext("i", "p:car", "Car", false,
                core, List.of(preset), true, value -> {
                    submitted.set(value);
                    return true;
                });
        assertEquals("i", context.instanceId());
        assertEquals("p:car", context.definitionId());
        assertEquals("Car", context.displayName());
        assertFalse(context.airborne());
        assertTrue(context.currentAppearance().ambientEnabled());
        assertFalse(context.currentAppearance().smokeEnabled(),
                "GROUND current appearance must be sanitized before handing it to an add-on");
        assertEquals(1, context.presets().size());
        assertTrue(context.packAuthoredPresets());
        assertTrue(context.submit(context.currentAppearance()));
        assertSame(VehicleAppearance.DEFAULT, context.presets().get(0).appearance());
    }
}
