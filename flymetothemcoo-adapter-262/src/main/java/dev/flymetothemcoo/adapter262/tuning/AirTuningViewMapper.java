package dev.flymetothemcoo.adapter262.tuning;

import dev.flymetothemcoo.api.AirTuning;
import dev.flymetothemcoo.api.AirTuningBounds;
import dev.flymetothemcoo.api.AirTuningContext;
import dev.flymetothemcoo.api.AirTuningPreset;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.net.VehicleViews.TuningBoundsView;
import dev.flymetothemcoo.core.physics.OfficialTuningPresets;
import dev.flymetothemcoo.core.physics.VehicleTuning;
import java.util.List;

/**
 * Converts between the core airborne tuning model and the public API 1.9 value objects
 * (Phase 7C / FR-16).
 *
 * <p>The core stores airborne tuning in the first five slots of {@link VehicleTuning}; the three
 * ground differential slots are always zeroed for air. This mapper is deliberately free of
 * Minecraft/HiOre types so the native editor, the standalone workshop and the third-party add-on
 * bridge all share one conversion path.</p>
 */
public final class AirTuningViewMapper {
    private AirTuningViewMapper() {
    }

    /** {@return the five-axis API draft of a persisted airborne tuning} */
    public static AirTuning apiTuning(VehicleTuning tuning) {
        VehicleTuning value = tuning == null ? VehicleTuning.STOCK : tuning;
        return new AirTuning(value.gearRatio(), value.driftBalance(), value.brakeBias(),
                value.suspension(), value.steeringRatio());
    }

    /** {@return the public airborne bounds for a definition capability view} */
    public static AirTuningBounds apiBounds(TuningBoundsView view) {
        TuningBoundsView value = view == null ? TuningBoundsView.LOCKED : view;
        return new AirTuningBounds(
                value.gearMin(), value.gearMax(),
                value.driftMin(), value.driftMax(),
                value.brakeMin(), value.brakeMax(),
                value.suspensionMin(), value.suspensionMax(),
                value.steeringMin(), value.steeringMax());
    }

    /**
     * Merges an airborne API draft back into the core tuning record. Differential and advanced
     * ground axes are always stock because no air profile declares a drivetrain or grounding kit.
     */
    public static VehicleTuning coreTuning(AirTuning tuning, String presetName) {
        AirTuning value = tuning == null ? AirTuning.STOCK : tuning;
        return new VehicleTuning(value.cruise(), value.agility(), value.braking(),
                value.damping(), value.power(), 0f, 0f, 0f, presetName);
    }

    /** {@return the API preset list of a core airborne preset catalogue; never {@code null}} */
    public static List<AirTuningPreset> apiPresets(List<OfficialTuningPresets.TuningPreset> presets) {
        if (presets == null || presets.isEmpty()) {
            return List.of();
        }
        java.util.ArrayList<AirTuningPreset> mapped = new java.util.ArrayList<>(presets.size());
        for (OfficialTuningPresets.TuningPreset preset : presets) {
            mapped.add(new AirTuningPreset(preset.id(), preset.nameKey(), preset.fallbackName(),
                    preset.descKey(), preset.fallbackDesc(), apiTuning(preset.tuning())));
        }
        return List.copyOf(mapped);
    }

    /**
     * Resolves the API preset catalogue for an airborne vehicle: pack-authored presets win when
     * the pack declares any, otherwise the official profile catalogue is used.
     *
     * @param packPresets   pack-authored presets; {@code null} or empty falls back to official
     * @param flightProfile pack flight profile used to select the official catalogue
     * @return the immutable API preset list, never {@code null}
     */
    public static List<AirTuningPreset> resolvePresets(
            List<OfficialTuningPresets.TuningPreset> packPresets, String flightProfile) {
        boolean packAuthored = packPresets != null && !packPresets.isEmpty();
        return apiPresets(packAuthored ? packPresets
                : OfficialTuningPresets.forVehicle(VehicleType.AIR, flightProfile));
    }

    /** {@return true when the pack authored its own tuning presets} */
    public static boolean packAuthored(List<OfficialTuningPresets.TuningPreset> packPresets) {
        return packPresets != null && !packPresets.isEmpty();
    }

    /** Builds the immutable context handed to a third-party airborne add-on. */
    public static AirTuningContext buildContext(String instanceId, String definitionId,
                                                String displayName, String flightProfile,
                                                TuningBoundsView bounds, VehicleTuning current,
                                                AirTuningContext.AirTuningSubmitter submitter) {
        return buildContext(instanceId, definitionId, displayName, flightProfile, bounds, current,
                List.of(), false, submitter);
    }

    /**
     * Builds the API 1.10 airborne context including the fused official/pack preset catalogue.
     *
     * @param presets            resolved API preset catalogue
     * @param packAuthoredPresets whether the presets came from the vehicle pack
     */
    public static AirTuningContext buildContext(String instanceId, String definitionId,
                                                String displayName, String flightProfile,
                                                TuningBoundsView bounds, VehicleTuning current,
                                                List<AirTuningPreset> presets,
                                                boolean packAuthoredPresets,
                                                AirTuningContext.AirTuningSubmitter submitter) {
        VehicleTuning tuning = current == null ? VehicleTuning.STOCK : current;
        return new AirTuningContext(instanceId, definitionId, displayName, flightProfile,
                apiTuning(tuning), apiBounds(bounds), tuning.presetName(), presets,
                packAuthoredPresets, submitter);
    }
}