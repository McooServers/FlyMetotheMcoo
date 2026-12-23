package dev.flymetothemcoo.adapter262.tuning;

import dev.flymetothemcoo.api.Differential;
import dev.flymetothemcoo.api.GroundAdvancedTuning;
import dev.flymetothemcoo.api.GroundTuning;
import dev.flymetothemcoo.api.GroundTuningBounds;
import dev.flymetothemcoo.api.GroundTuningContext;
import dev.flymetothemcoo.api.GroundTuningPreset;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.net.VehicleViews.TuningBoundsView;
import dev.flymetothemcoo.core.physics.GroundTuningAxes;
import dev.flymetothemcoo.core.physics.OfficialTuningPresets;
import dev.flymetothemcoo.core.physics.VehicleTuning;
import java.util.List;

/**
 * Converts between the core tuning model and the public API 1.8/1.9 value objects.
 *
 * <p>Kept free of Minecraft/HiOre types so the mapping rules are unit-testable and both the
 * native L2 editor and the third-party add-on bridge share exactly one conversion path.</p>
 */
public final class GroundTuningViewMapper {
    private GroundTuningViewMapper() {
    }

    /** {@return the public API bounds for a definition capability view} */
    public static GroundTuningBounds apiBounds(TuningBoundsView view) {
        TuningBoundsView value = view == null ? TuningBoundsView.LOCKED : view;
        return new GroundTuningBounds(
                value.gearMin(), value.gearMax(),
                value.driftMin(), value.driftMax(),
                value.brakeMin(), value.brakeMax(),
                value.suspensionMin(), value.suspensionMax(),
                value.steeringMin(), value.steeringMax());
    }

    /** {@return the five-axis API draft of a persisted core tuning} */
    public static GroundTuning apiTuning(VehicleTuning tuning) {
        VehicleTuning value = tuning == null ? VehicleTuning.STOCK : tuning;
        return new GroundTuning(value.gearRatio(), value.driftBalance(), value.brakeBias(),
                value.suspension(), value.steeringRatio());
    }

    /** {@return the 21-axis API draft of a persisted core tuning; never {@code null}} */
    public static GroundAdvancedTuning apiAdvancedTuning(VehicleTuning tuning) {
        GroundTuningAxes axes = tuning == null || tuning.advanced() == null
                ? GroundTuningAxes.STOCK : tuning.advanced();
        return new GroundAdvancedTuning(
                axes.tirePressureFront(), axes.tirePressureRear(), axes.lowEndTorqueBias(),
                axes.camberFront(), axes.camberRear(), axes.toeFront(), axes.toeRear(),
                axes.arbFront(), axes.arbRear(), axes.springFront(), axes.springRear(),
                axes.dampingBumpFront(), axes.dampingBumpRear(), axes.dampingReboundFront(),
                axes.dampingReboundRear(), axes.rideHeightOffset(), axes.downforceFront(),
                axes.downforceRear(), axes.brakeFrontBias(), axes.brakePressure(),
                axes.lsdPreload());
    }

    /** {@return the core advanced axes of an API draft; null maps to stock} */
    public static GroundTuningAxes coreAdvancedTuning(GroundAdvancedTuning advanced) {
        GroundAdvancedTuning a = advanced == null ? GroundAdvancedTuning.STOCK : advanced;
        return new GroundTuningAxes(
                a.tirePressureFront(), a.tirePressureRear(), a.lowEndTorque(),
                a.camberFront(), a.camberRear(), a.toeFront(), a.toeRear(),
                a.arbFront(), a.arbRear(), a.springFront(), a.springRear(),
                a.bumpFront(), a.bumpRear(), a.reboundFront(), a.reboundRear(),
                a.rideHeight(), a.downforceFront(), a.downforceRear(),
                a.brakeFrontBias(), a.brakePressure(), a.lsdPreload());
    }

    /** {@return the authored differential snapshot, or {@link Differential#ZERO} without one} */
    public static Differential stockDifferential(TuningBoundsView view) {
        TuningBoundsView value = view == null ? TuningBoundsView.LOCKED : view;
        if (!value.hasDrivetrain()) {
            return Differential.ZERO;
        }
        return Differential.stock(value.stockFrontTorqueRatio(), value.stockLsdAccel(),
                value.stockLsdCoast());
    }

    /** {@return the persisted differential tuning offset} */
    public static Differential differentialOffset(VehicleTuning tuning) {
        VehicleTuning value = tuning == null ? VehicleTuning.STOCK : tuning;
        return Differential.offset(value.diffSplit(), value.diffAccel(), value.diffCoast());
    }

    /** {@return the API preset list of a core ground preset catalogue; never {@code null}} */
    public static List<GroundTuningPreset> apiPresets(
            List<OfficialTuningPresets.TuningPreset> presets) {
        if (presets == null || presets.isEmpty()) {
            return List.of();
        }
        java.util.ArrayList<GroundTuningPreset> mapped = new java.util.ArrayList<>(presets.size());
        for (OfficialTuningPresets.TuningPreset preset : presets) {
            VehicleTuning tuning = preset.tuning();
            mapped.add(new GroundTuningPreset(preset.id(), preset.nameKey(),
                    preset.fallbackName(), preset.descKey(), preset.fallbackDesc(),
                    apiTuning(tuning), apiAdvancedTuning(tuning), differentialOffset(tuning)));
        }
        return List.copyOf(mapped);
    }

    /**
     * Resolves the API preset catalogue for a ground vehicle: pack-authored presets win when the
     * pack declares any, otherwise the official ground catalogue is used.
     *
     * @param packPresets pack-authored presets; {@code null} or empty falls back to official
     * @param flightProfile pack flight profile (unused for GROUND, kept for symmetry)
     * @return the immutable API preset list, never {@code null}
     */
    public static List<GroundTuningPreset> resolvePresets(
            List<OfficialTuningPresets.TuningPreset> packPresets, String flightProfile) {
        boolean packAuthored = packPresets != null && !packPresets.isEmpty();
        return apiPresets(packAuthored ? packPresets
                : OfficialTuningPresets.forVehicle(VehicleType.GROUND, flightProfile));
    }

    /** {@return true when the pack authored its own tuning presets} */
    public static boolean packAuthored(List<OfficialTuningPresets.TuningPreset> packPresets) {
        return packPresets != null && !packPresets.isEmpty();
    }

    /**
     * Merges an API draft and differential offset back into the core tuning record.
     *
     * @throws IllegalArgumentException when any value is non-finite or outside its documented range
     */
    public static VehicleTuning coreTuning(GroundTuning tuning, Differential differential,
                                           String presetName) {
        return coreTuning(tuning, differential, GroundAdvancedTuning.STOCK, presetName);
    }

    /**
     * Merges an API 1.9 draft (including all 21 advanced axes) back into the core tuning record.
     *
     * @throws IllegalArgumentException when any value is non-finite or outside its documented range
     */
    public static VehicleTuning coreTuning(GroundTuning tuning, Differential differential,
                                           GroundAdvancedTuning advanced, String presetName) {
        GroundTuning value = tuning == null ? GroundTuning.STOCK : tuning;
        Differential offset = differential == null ? Differential.ZERO : differential;
        return new VehicleTuning(value.gearRatio(), value.driftBalance(), value.brakeBias(),
                value.suspension(), value.steeringRatio(), offset.split(), offset.accel(),
                offset.coast(), presetName, coreAdvancedTuning(advanced));
    }

    /** Builds the immutable context handed to a third-party add-on. */
    public static GroundTuningContext buildContext(String instanceId, String definitionId,
                                                   String displayName, TuningBoundsView bounds,
                                                   VehicleTuning current,
                                                   GroundTuningContext.GroundTuningSubmitter submitter) {
        return buildContext(instanceId, definitionId, displayName, bounds, current, List.of(),
                false, submitter);
    }

    /**
     * Builds the API 1.10 context including the fused official/pack preset catalogue.
     *
     * @param presets            resolved API preset catalogue
     * @param packAuthoredPresets whether the presets came from the vehicle pack
     */
    public static GroundTuningContext buildContext(String instanceId, String definitionId,
                                                   String displayName, TuningBoundsView bounds,
                                                   VehicleTuning current,
                                                   List<GroundTuningPreset> presets,
                                                   boolean packAuthoredPresets,
                                                   GroundTuningContext.GroundTuningSubmitter submitter) {
        VehicleTuning tuning = current == null ? VehicleTuning.STOCK : current;
        return new GroundTuningContext(instanceId, definitionId, displayName, apiTuning(tuning),
                apiBounds(bounds), bounds == null ? "" : bounds.drivetrainType(),
                stockDifferential(bounds), differentialOffset(tuning), tuning.presetName(),
                apiAdvancedTuning(tuning), presets, packAuthoredPresets, submitter);
    }

    /**
     * Builds the platform submitter used by the garage.
     *
     * <p>A 1.8 add-on only has the three-argument submit callback. That path deliberately merges
     * the instance's persisted advanced axes back into the core tuning, so a legacy editor can
     * change the five base axes without wiping the player's 21-axis setup. A 1.9 add-on uses the
     * four-argument callback and owns the full 29-axis draft.</p>
     *
     * @param current the instance tuning whose advanced axes must survive a legacy submit
     * @param applier final server-channel submission; returns whether the frame was sent
     */
    public static GroundTuningContext.GroundTuningSubmitter preservingSubmitter(
            VehicleTuning current, java.util.function.Function<VehicleTuning, Boolean> applier) {
        VehicleTuning baseline = current == null ? VehicleTuning.STOCK : current;
        return new GroundTuningContext.GroundTuningSubmitter() {
            @Override
            public boolean submit(GroundTuning tuning, Differential differential,
                                  String presetName) {
                return applier.apply(coreTuning(tuning, differential,
                        apiAdvancedTuning(baseline), presetName));
            }

            @Override
            public boolean submit(GroundTuning tuning, Differential differential,
                                  GroundAdvancedTuning advanced, String presetName) {
                return applier.apply(coreTuning(tuning, differential, advanced, presetName));
            }
        };
    }
}
