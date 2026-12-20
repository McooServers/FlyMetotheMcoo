package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleDefinition;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Stateless tuning projection: stock fast path, five axes, LSD and blacklist safety. */
class TuningResolverTest {

    @Test
    void nullInputsResolveToNull() {
        assertNull(TuningResolver.resolveGround((GroundPhysicsConfig) null, null));
        assertNull(TuningResolver.resolveGround((GroundPhysicsConfig) null, VehicleTuning.STOCK));
        assertNull(TuningResolver.resolveGround((VehicleDefinition) null, VehicleTuning.STOCK));
    }

    @Test
    void stockAndNullTuningsReturnTheExactBaseReference() {
        GroundPhysicsConfig base = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        assertSame(base, TuningResolver.resolveGround(base, null));
        assertSame(base, TuningResolver.resolveGround(base, VehicleTuning.STOCK));
        assertSame(base, TuningResolver.resolveGround(base,
                new VehicleTuning(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, "Only a name")));
    }

    @Test
    void gearRatioTradesAccelerationAgainstTopSpeed() {
        GroundPhysicsConfig base = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        VehicleTuning shorter = new VehicleTuning(-0.5f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, "");
        GroundPhysicsConfig resolved = TuningResolver.resolveGround(base, shorter);

        assertEquals(base.maxForwardSpeed() * (1f + 0.22f * -0.5f), resolved.maxForwardSpeed(),
                1.0e-4f);
        assertEquals(base.acceleration() * (1f - 0.28f * -0.5f), resolved.acceleration(), 1.0e-4f);
        assertEquals(base.maxReverseSpeed() * (1f + 0.14f * -0.5f), resolved.maxReverseSpeed(),
                1.0e-4f);
    }

    @Test
    void everyBaseAxisChangesOnlyItsOwnFields() {
        GroundPhysicsConfig base = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        GroundPhysicsConfig drift = TuningResolver.resolveGround(base,
                new VehicleTuning(0f, 0.6f, 0f, 0f, 0f, 0f, 0f, 0f, ""));
        assertEquals(base.grip() * (1f - 0.30f * 0.6f), drift.grip(), 1.0e-4f);
        assertEquals(base.driftGrip() * (1f - 0.35f * 0.6f), drift.driftGrip(), 1.0e-4f);
        assertEquals(base.driftYawGain() * (1f + 0.32f * 0.6f), drift.driftYawGain(), 1.0e-4f);
        assertEquals(base.maxForwardSpeed(), drift.maxForwardSpeed(), 0f);

        GroundPhysicsConfig brake = TuningResolver.resolveGround(base,
                new VehicleTuning(0f, 0f, 0.5f, 0f, 0f, 0f, 0f, 0f, ""));
        assertEquals(base.braking() * (1f - 0.22f * 0.5f), brake.braking(), 1.0e-4f);
        assertEquals(base.handbrakeDecel() * (1f + 0.35f * 0.5f), brake.handbrakeDecel(), 1.0e-4f);

        GroundPhysicsConfig suspension = TuningResolver.resolveGround(base,
                new VehicleTuning(0f, 0f, 0f, 0.5f, 0f, 0f, 0f, 0f, ""));
        assertEquals(base.suspensionStiffness() * (1f + 0.40f * 0.5f),
                suspension.suspensionStiffness(), 1.0e-4f);
        assertEquals(base.suspensionDamping() * (1f + 0.35f * 0.5f),
                suspension.suspensionDamping(), 1.0e-4f);
        assertEquals(base.bodyPitchFactor() * (1f - 0.45f * 0.5f),
                suspension.bodyPitchFactor(), 1.0e-4f);
        assertEquals(base.bodyRollFactor() * (1f - 0.45f * 0.5f),
                suspension.bodyRollFactor(), 1.0e-4f);

        GroundPhysicsConfig steering = TuningResolver.resolveGround(base,
                new VehicleTuning(0f, 0f, 0f, 0f, 0.5f, 0f, 0f, 0f, ""));
        assertEquals(base.turnRateMax() * (1f + 0.22f * 0.5f), steering.turnRateMax(), 1.0e-4f);
        assertEquals(base.turnRateHighSpeedFactor() - 0.22f * 0.5f,
                steering.turnRateHighSpeedFactor(), 1.0e-4f);
        assertEquals(base.steeringSmoothing() * (1f + 0.35f * 0.5f),
                steering.steeringSmoothing(), 1.0e-4f);
    }

    @Test
    void outOfBoundsRequestsAreClampedToThePackBounds() {
        GroundPhysicsConfig base = GroundPhysicsConfig.defaultsFor(GroundProfile.RACE);
        VehicleTuning request = new VehicleTuning(1f, 1f, 1f, 1f, 1f, 0f, 0f, 0f, "");
        GroundPhysicsConfig resolved = TuningResolver.resolveGround(base, request);
        GroundTuningBounds bounds = base.tuningBounds();
        GroundPhysicsConfig expected = GroundTuningMath.apply(base, bounds.gearMax(),
                bounds.driftMax(), bounds.brakeMax(), bounds.suspensionMax(), bounds.steeringMax());
        assertEquals(expected, resolved, "out-of-bounds tuning must collapse to the authored max");
    }

    @Test
    void blacklistedFieldsCanNeverChange() {
        GroundPhysicsConfig base = GroundPhysicsConfig.defaultsFor(GroundProfile.OFFROAD);
        VehicleTuning extreme = new VehicleTuning(1f, -1f, 1f, -1f, 1f, 1f, -1f, 1f, "Extreme");
        GroundPhysicsConfig resolved = TuningResolver.resolveGround(base, extreme);

        assertEquals(base.stepHeight(), resolved.stepHeight(), 0f);
        assertEquals(base.wheelPositions(), resolved.wheelPositions());
        assertEquals(base.massKg(), resolved.massKg(), 0f);
        assertEquals(base.wheelbase(), resolved.wheelbase(), 0f);
        assertEquals(base.trackWidth(), resolved.trackWidth(), 0f);
        assertEquals(base.bodyLength(), resolved.bodyLength(), 0f);
        assertEquals(base.maxPitchDeg(), resolved.maxPitchDeg(), 0f);
        assertEquals(base.maxRollDeg(), resolved.maxRollDeg(), 0f);
        assertEquals(base.tuningBounds(), resolved.tuningBounds(), "authored bounds stay intact");
    }

    @Test
    void differentialTuningOnlyAppliesWhenADrivetrainIsDeclared() {
        GroundPhysicsConfig awdBase = withDrivetrain(GroundPhysicsConfig.defaultsFor(
                GroundProfile.STREET), DriveLayout.awd(0.5f, 0.1f, 0.2f));
        VehicleTuning tuning = new VehicleTuning(0f, 0f, 0f, 0f, 0f, 1f, 1f, -1f, "");

        GroundPhysicsConfig awd = TuningResolver.resolveGround(awdBase, tuning);
        assertNotNull(awd.drivetrain());
        assertEquals(0.5f + DriveLayout.TUNE_FRONT_SHARE_STEP, awd.drivetrain().frontTorqueRatio(),
                1.0e-6f);
        assertEquals(0.1f + DriveLayout.TUNE_LSD_STEP, awd.drivetrain().lsdAccel(), 1.0e-6f);
        assertEquals(0f, awd.drivetrain().lsdCoast(), 0f,
                "LSD coefficient clamps at the open end");
        assertEquals(awdBase.tuningBounds(), awd.tuningBounds(), "bounds survive the LSD swap");

        GroundPhysicsConfig noDrivetrain = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        GroundPhysicsConfig unchanged = TuningResolver.resolveGround(noDrivetrain, tuning);
        assertSame(noDrivetrain, unchanged,
                "a vehicle without drivetrain ignores otherwise valid differential tuning");

        GroundPhysicsConfig fwdBase = withDrivetrain(
                GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), DriveLayout.fwd());
        GroundPhysicsConfig fwd = TuningResolver.resolveGround(fwdBase, tuning);
        assertEquals(1f, fwd.drivetrain().frontTorqueRatio(), 0f,
                "FWD front torque share never moves");
        assertEquals(DriveLayout.TUNE_LSD_STEP, fwd.drivetrain().lsdAccel(), 1.0e-6f);
    }

    @Test
    void lockedBoundsProduceTheStockReferenceThroughTheResolver() {
        GroundPhysicsConfig base = withBounds(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET),
                GroundTuningBounds.LOCKED, null);
        VehicleTuning tuning = new VehicleTuning(1f, -1f, 1f, -1f, 1f, 0f, 0f, 0f, "");
        assertSame(base, TuningResolver.resolveGround(base, tuning));
    }

    private static GroundPhysicsConfig withDrivetrain(GroundPhysicsConfig d, DriveLayout layout) {
        return copy(d, d.tuningBounds(), layout);
    }

    private static GroundPhysicsConfig withBounds(GroundPhysicsConfig d, GroundTuningBounds bounds,
                                                  DriveLayout layout) {
        return copy(d, bounds, layout);
    }

    private static GroundPhysicsConfig copy(GroundPhysicsConfig d, GroundTuningBounds bounds,
                                            DriveLayout layout) {
        return new GroundPhysicsConfig(d.profile(), d.stepHeight(), d.maxForwardSpeed(),
                d.maxReverseSpeed(), d.acceleration(), d.braking(), d.engineBraking(),
                d.handbrakeDecel(), d.turnRateMax(), d.turnRateHighSpeedFactor(),
                d.steeringSmoothing(), d.grip(), d.driftGrip(), d.driftYawGain(),
                d.surfaceFrictionSensitivity(), d.suspensionTravel(), d.suspensionStiffness(),
                d.suspensionDamping(), d.bodyPitchFactor(), d.bodyRollFactor(), d.massKg(),
                d.rollingResistance(), d.dragCoefficient(), d.steeringDeadzone(), d.climbSpeed(),
                d.wheelRadius(), d.wheelbase(), d.trackWidth(), d.maxPitchDeg(), d.maxRollDeg(),
                List.of(new GroundPhysicsConfig.WheelPosition(-0.75f, 0f, 1.3f),
                        new GroundPhysicsConfig.WheelPosition(0.75f, 0f, 1.3f),
                        new GroundPhysicsConfig.WheelPosition(-0.75f, 0f, -1.3f),
                        new GroundPhysicsConfig.WheelPosition(0.75f, 0f, -1.3f)),
                d.bodyLength(), d.launchControlEnabled(), d.launchChargeSeconds(),
                d.launchSpeedRatio(), d.tireType(), bounds, layout);
    }
}
