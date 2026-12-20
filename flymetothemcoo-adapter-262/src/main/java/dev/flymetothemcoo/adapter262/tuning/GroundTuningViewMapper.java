package dev.flymetothemcoo.adapter262.tuning;

import dev.flymetothemcoo.api.Differential;
import dev.flymetothemcoo.api.GroundTuning;
import dev.flymetothemcoo.api.GroundTuningBounds;
import dev.flymetothemcoo.api.GroundTuningContext;
import dev.flymetothemcoo.core.net.VehicleViews.TuningBoundsView;
import dev.flymetothemcoo.core.physics.VehicleTuning;

/**
 * Converts between the core tuning model and the public API 1.8 value objects.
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

    /**
     * Merges an API draft and differential offset back into the core tuning record.
     *
     * @throws IllegalArgumentException when any value is non-finite or outside its documented range
     */
    public static VehicleTuning coreTuning(GroundTuning tuning, Differential differential,
                                           String presetName) {
        GroundTuning value = tuning == null ? GroundTuning.STOCK : tuning;
        Differential offset = differential == null ? Differential.ZERO : differential;
        return new VehicleTuning(value.gearRatio(), value.driftBalance(), value.brakeBias(),
                value.suspension(), value.steeringRatio(), offset.split(), offset.accel(),
                offset.coast(), presetName);
    }

    /** Builds the immutable context handed to a third-party add-on. */
    public static GroundTuningContext buildContext(String instanceId, String definitionId,
                                                   String displayName, TuningBoundsView bounds,
                                                   VehicleTuning current,
                                                   GroundTuningContext.GroundTuningSubmitter submitter) {
        VehicleTuning tuning = current == null ? VehicleTuning.STOCK : current;
        return new GroundTuningContext(instanceId, definitionId, displayName, apiTuning(tuning),
                apiBounds(bounds), bounds == null ? "" : bounds.drivetrainType(),
                stockDifferential(bounds), differentialOffset(tuning), tuning.presetName(),
                submitter);
    }
}
