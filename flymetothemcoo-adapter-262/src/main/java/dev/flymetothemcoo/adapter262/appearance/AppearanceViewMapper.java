package dev.flymetothemcoo.adapter262.appearance;

import dev.flymetothemcoo.api.AmbientLightMode;
import dev.flymetothemcoo.api.AppearanceContext;
import dev.flymetothemcoo.api.AppearancePreset;
import dev.flymetothemcoo.api.VehicleAppearance;
import dev.flymetothemcoo.core.appearance.OfficialAppearancePresets;
import java.util.List;

/**
 * Converts between the core appearance model and the public API 1.10 value objects.
 *
 * <p>Kept free of Minecraft/HiOre types so the mapping rules are unit-testable and both the native
 * L2 appearance editor and the third-party add-on bridge share exactly one conversion path. The
 * API's closed {@code AmbientLightMode} set uses human-readable names ({@code BREATHING},
 * {@code DUAL_ALTERNATE}) while the core keeps its historical wire names ({@code BREATHE},
 * {@code DUAL_CYCLE}); the mapping below is the only place that bridges the two.</p>
 */
public final class AppearanceViewMapper {
    private AppearanceViewMapper() {
    }

    /**
     * Projects one core appearance to the public API value object.
     *
     * @param appearance core appearance; {@code null} maps to {@link VehicleAppearance#DEFAULT}
     * @return the API appearance, never {@code null}
     */
    public static VehicleAppearance toApi(dev.flymetothemcoo.core.appearance.VehicleAppearance appearance) {
        dev.flymetothemcoo.core.appearance.VehicleAppearance value =
                appearance == null ? dev.flymetothemcoo.core.appearance.VehicleAppearance.DEFAULT
                        : appearance;
        return new VehicleAppearance(
                value.primaryLightRgb(), value.accentLightRgb(), value.ambientEnabled(),
                toApiMode(value.ambientMode()), value.ambientPrimaryRgb(),
                value.ambientSecondaryRgb(), value.ambientCycleSeconds(), value.smokeEnabled(),
                value.smokeRgb());
    }

    /**
     * Projects one core appearance and applies the API-side vehicle-type sanitization.
     *
     * @param appearance core appearance; {@code null} maps to {@link VehicleAppearance#DEFAULT}
     * @param airborne   {@code true} for an AIR vehicle, {@code false} for a GROUND vehicle
     * @return the sanitized API appearance, never {@code null}
     */
    public static VehicleAppearance toApi(
            dev.flymetothemcoo.core.appearance.VehicleAppearance appearance, boolean airborne) {
        return toApi(appearance).sanitize(airborne);
    }

    /**
     * Projects one API appearance back to the core record.
     *
     * @param appearance API appearance; {@code null} maps to
     *                   {@link dev.flymetothemcoo.core.appearance.VehicleAppearance#DEFAULT}
     * @return the core appearance, never {@code null}
     */
    public static dev.flymetothemcoo.core.appearance.VehicleAppearance toCore(
            VehicleAppearance appearance) {
        VehicleAppearance value = appearance == null ? VehicleAppearance.DEFAULT : appearance;
        return new dev.flymetothemcoo.core.appearance.VehicleAppearance(
                value.primaryLightRgb(), value.accentLightRgb(), value.ambientEnabled(),
                toCoreMode(value.ambientMode()), value.ambientPrimaryRgb(),
                value.ambientSecondaryRgb(), value.ambientCycleSeconds(), value.smokeEnabled(),
                value.smokeRgb());
    }

    /**
     * Resolves the preset catalogue for one vehicle type: pack-authored presets win when the pack
     * declares any, otherwise the official catalogue is used.
     *
     * @param airborne    {@code true} for an AIR vehicle, {@code false} for a GROUND vehicle
     * @param packPresets pack-authored presets; {@code null} or empty falls back to official
     * @return the immutable resolution, never {@code null}
     */
    public static PresetResolution resolvePresets(boolean airborne,
                                                  List<OfficialAppearancePresets.AppearancePreset> packPresets) {
        boolean packAuthored = packPresets != null && !packPresets.isEmpty();
        List<OfficialAppearancePresets.AppearancePreset> source = packAuthored
                ? packPresets
                : OfficialAppearancePresets.forType(airborne
                        ? dev.flymetothemcoo.core.VehicleType.AIR
                        : dev.flymetothemcoo.core.VehicleType.GROUND);
        java.util.ArrayList<AppearancePreset> mapped = new java.util.ArrayList<>(source.size());
        for (OfficialAppearancePresets.AppearancePreset preset : source) {
            mapped.add(new AppearancePreset(preset.id(), preset.nameKey(), preset.fallbackName(),
                    preset.descKey(), preset.fallbackDesc(), toApi(preset.appearance())));
        }
        return new PresetResolution(List.copyOf(mapped), packAuthored);
    }

    /**
     * Builds the immutable context handed to a third-party appearance add-on.
     *
     * @param instanceId   server-issued instance UUID string
     * @param definitionId vehicle pack definition id
     * @param displayName  localized or fallback display name
     * @param airborne     {@code true} for an AIR vehicle
     * @param current      persisted core appearance
     * @param presets      resolved API preset catalogue
     * @param packAuthored whether the presets came from the pack
     * @param submitter    platform submission callback
     * @return the immutable context, never {@code null}
     */
    public static AppearanceContext buildContext(String instanceId, String definitionId,
                                                 String displayName, boolean airborne,
                                                 dev.flymetothemcoo.core.appearance.VehicleAppearance current,
                                                 List<AppearancePreset> presets,
                                                 boolean packAuthored,
                                                 AppearanceContext.AppearanceSubmitter submitter) {
        return new AppearanceContext(instanceId, definitionId, displayName, airborne,
                toApi(current, airborne), presets, packAuthored, submitter);
    }

    private static AmbientLightMode toApiMode(
            dev.flymetothemcoo.core.appearance.AmbientLightMode mode) {
        if (mode == null) {
            return AmbientLightMode.OFF;
        }
        return switch (mode) {
            case OFF -> AmbientLightMode.OFF;
            case STATIC -> AmbientLightMode.STATIC;
            case BREATHE -> AmbientLightMode.BREATHING;
            case RAINBOW -> AmbientLightMode.RAINBOW;
            case DUAL_CYCLE -> AmbientLightMode.DUAL_ALTERNATE;
        };
    }

    private static dev.flymetothemcoo.core.appearance.AmbientLightMode toCoreMode(
            AmbientLightMode mode) {
        if (mode == null) {
            return dev.flymetothemcoo.core.appearance.AmbientLightMode.OFF;
        }
        return switch (mode) {
            case OFF -> dev.flymetothemcoo.core.appearance.AmbientLightMode.OFF;
            case STATIC -> dev.flymetothemcoo.core.appearance.AmbientLightMode.STATIC;
            case BREATHING -> dev.flymetothemcoo.core.appearance.AmbientLightMode.BREATHE;
            case RAINBOW -> dev.flymetothemcoo.core.appearance.AmbientLightMode.RAINBOW;
            case DUAL_ALTERNATE ->
                    dev.flymetothemcoo.core.appearance.AmbientLightMode.DUAL_CYCLE;
        };
    }

    /**
     * Immutable preset resolution.
     *
     * @param presets            mapped API presets
     * @param packAuthoredPresets whether the presets came from the vehicle pack
     */
    public record PresetResolution(List<AppearancePreset> presets, boolean packAuthoredPresets) {
        public PresetResolution {
            presets = presets == null ? List.of() : List.copyOf(presets);
        }
    }
}
