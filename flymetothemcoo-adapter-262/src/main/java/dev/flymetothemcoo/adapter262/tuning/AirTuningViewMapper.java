package dev.flymetothemcoo.adapter262.tuning;

import dev.flymetothemcoo.api.AirAdvancedTuning;
import dev.flymetothemcoo.api.AirTuning;
import dev.flymetothemcoo.api.AirTuningBounds;
import dev.flymetothemcoo.api.AirTuningContext;
import dev.flymetothemcoo.api.AirTuningPreset;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.net.VehicleViews.TuningBoundsView;
import dev.flymetothemcoo.core.physics.AirAdvancedAxes;
import dev.flymetothemcoo.core.physics.GroundTuningAxes;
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
     * {@return the twelve fixed-wing advanced axes of a persisted tuning; never {@code null}}
     *
     * @since 1.13
     */
    public static AirAdvancedTuning apiAdvancedTuning(VehicleTuning tuning) {
        AirAdvancedAxes axes = AirAdvancedAxes.fromGroundAxes(
                tuning == null ? null : tuning.advanced());
        if (axes.isStock()) {
            return AirAdvancedTuning.STOCK;
        }
        return new AirAdvancedTuning(axes.wingCamber(), axes.wingAspect(), axes.knifeEdge(),
                axes.cornerSpeedBias(), axes.highSpeedAuthority(), axes.rollResponse(),
                axes.pitchResponse(), axes.yawResponse(), axes.assistAutoLevel(),
                axes.assistCoordTurn(), axes.assistAutoTrim(), axes.assistAoaCushion());
    }

    /**
     * {@return the shared core carrier of an API fixed-wing advanced draft; null maps to stock}
     *
     * @since 1.13
     */
    public static GroundTuningAxes coreAdvancedTuning(AirAdvancedTuning advanced) {
        AirAdvancedTuning a = advanced == null ? AirAdvancedTuning.STOCK : advanced;
        if (a.isStock()) {
            return GroundTuningAxes.STOCK;
        }
        return new AirAdvancedAxes(a.wingCamber(), a.wingAspect(), a.knifeEdge(),
                a.cornerSpeedBias(), a.highSpeedAuthority(), a.rollResponse(), a.pitchResponse(),
                a.yawResponse(), a.assistAutoLevel(), a.assistCoordTurn(), a.assistAutoTrim(),
                a.assistAoaCushion()).toGroundAxes();
    }

    /**
     * Merges an airborne API draft back into the core tuning record. Differential and advanced
     * ground axes are always stock because no air profile declares a drivetrain or grounding kit.
     */
    public static VehicleTuning coreTuning(AirTuning tuning, String presetName) {
        return coreTuning(tuning, AirAdvancedTuning.STOCK, presetName);
    }

    /**
     * Merges an airborne API draft plus the twelve fixed-wing advanced axes back into the core
     * tuning record.
     *
     * @param tuning     five-axis draft; {@code null} maps to {@link AirTuning#STOCK}
     * @param advanced   twelve-axis advanced draft; {@code null} maps to
     *                   {@link AirAdvancedTuning#STOCK}
     * @param presetName optional display name
     * @return the merged core tuning, never {@code null}
     * @since 1.13
     */
    public static VehicleTuning coreTuning(AirTuning tuning, AirAdvancedTuning advanced,
                                           String presetName) {
        AirTuning value = tuning == null ? AirTuning.STOCK : tuning;
        return new VehicleTuning(value.cruise(), value.agility(), value.braking(),
                value.damping(), value.power(), 0f, 0f, 0f, presetName,
                coreAdvancedTuning(advanced));
    }

    /** {@return the API preset list of a core airborne preset catalogue; never {@code null}} */
    public static List<AirTuningPreset> apiPresets(List<OfficialTuningPresets.TuningPreset> presets) {
        if (presets == null || presets.isEmpty()) {
            return List.of();
        }
        java.util.ArrayList<AirTuningPreset> mapped = new java.util.ArrayList<>(presets.size());
        for (OfficialTuningPresets.TuningPreset preset : presets) {
            mapped.add(new AirTuningPreset(preset.id(), preset.nameKey(), preset.fallbackName(),
                    preset.descKey(), preset.fallbackDesc(), apiTuning(preset.tuning()),
                    apiAdvancedTuning(preset.tuning())));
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
                apiTuning(tuning), apiAdvancedTuning(tuning), apiBounds(bounds),
                tuning.presetName(), presets, packAuthoredPresets, submitter);
    }

    /**
     * Builds the platform submitter used by the airborne garage.
     *
     * <p>A legacy two-argument add-on only owns the five base axes; that path deliberately merges
     * the instance's persisted twelve advanced axes back into the core tuning so an old editor can
     * change the base envelope without wiping the player's fixed-wing setup. A 1.13 add-on uses the
     * three-argument callback and owns the full base + advanced draft.</p>
     *
     * @param current the instance tuning whose advanced axes must survive a legacy submit
     * @param applier final server-channel submission; returns whether the frame was sent
     * @return the preserving submitter, never {@code null}
     * @since 1.13
     */
    public static AirTuningContext.AirTuningSubmitter preservingSubmitter(
            VehicleTuning current, java.util.function.Function<VehicleTuning, Boolean> applier) {
        VehicleTuning baseline = current == null ? VehicleTuning.STOCK : current;
        return new AirTuningContext.AirTuningSubmitter() {
            @Override
            public boolean submit(AirTuning tuning, String presetName) {
                return applier.apply(coreTuning(tuning, apiAdvancedTuning(baseline), presetName));
            }

            @Override
            public boolean submit(AirTuning tuning, AirAdvancedTuning advanced,
                                  String presetName) {
                return applier.apply(coreTuning(tuning, advanced, presetName));
            }
        };
    }
}