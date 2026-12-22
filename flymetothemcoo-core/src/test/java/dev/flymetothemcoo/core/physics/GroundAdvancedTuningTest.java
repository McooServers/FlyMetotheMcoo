package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleInput;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.actuator.ActuatorConfig;
import dev.flymetothemcoo.core.ia.AfterburnerConfig;
import dev.flymetothemcoo.core.ia.BoundingBoxDescriptor;
import dev.flymetothemcoo.core.ia.SeatCameraConfig;
import dev.flymetothemcoo.core.ia.VehicleProperties;
import dev.flymetothemcoo.core.render.RenderConfig;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Phase 7 Step 2: every advanced module's trade-off, stock identity and clamp contract. */
class GroundAdvancedTuningTest {

    private static final float GROUND_Y = 64.0f;

    @Test
    void stockAdvancedReturnsTheExactBaseReference() {
        GroundPhysicsConfig base = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        VehicleTuning legacy = new VehicleTuning(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, "");
        assertSame(base, TuningResolver.resolveGround(base, legacy));
        assertSame(base, TuningResolver.resolveGround(base,
                legacy.withAdvanced(GroundTuningAxes.STOCK)));
        assertTrue(GroundTuningAxes.STOCK.isStock());
    }

    @Test
    void tirePressureTradesMechanicalGripAgainstSteeringAndRollingResistance() {
        GroundPhysicsConfig low = resolved(axes().withAxis(0, -1f).withAxis(1, -1f));
        GroundPhysicsConfig high = resolved(axes().withAxis(0, 1f).withAxis(1, 1f));

        assertTrue(low.derived().frontGripScale() > high.derived().frontGripScale(),
                "low pressure must add mechanical grip");
        assertTrue(low.derived().rearGripScale() > high.derived().rearGripScale());
        assertTrue(low.rollingResistance() > high.rollingResistance(),
                "low pressure must add rolling resistance");
        assertTrue(high.steeringSmoothing() > low.steeringSmoothing(),
                "high pressure must sharpen steering response");
    }

    @Test
    void lowEndTorqueBiasMovesThePowerBandWithoutChangingThePeakAccelerationField() {
        GroundPhysicsConfig lowEnd = resolved(axes().withAxis(2, 1f));
        GroundPhysicsConfig highEnd = resolved(axes().withAxis(2, -1f));

        assertTrue(lowEnd.derived().torqueCurveFactor(0.05) > 1.3f,
                "positive bias must punch at low speed");
        assertTrue(lowEnd.derived().torqueCurveFactor(0.95) < 0.6f,
                "positive bias must flatten the top end");
        assertTrue(highEnd.derived().torqueCurveFactor(0.05) < 0.7f);
        assertTrue(highEnd.derived().torqueCurveFactor(0.95) > 1.4f);
        assertEquals(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET).acceleration(),
                lowEnd.acceleration(), 1.0E-6f,
                "a torque-band bias must be applied in the hot path, not baked as a flat boost");
    }

    @Test
    void camberAndToeBuyCorneringAtTheCostOfStraightLineEfficiency() {
        GroundPhysicsConfig base = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        GroundPhysicsConfig camber = resolved(axes().withAxis(3, -1f).withAxis(4, -1f));
        assertTrue(camber.derived().frontGripScale() > 1.05f);
        assertTrue(camber.acceleration() < base.acceleration());
        assertTrue(camber.braking() < base.braking());

        GroundPhysicsConfig toeOut = resolved(axes().withAxis(5, -1f));
        GroundPhysicsConfig toeIn = resolved(axes().withAxis(5, 1f));
        assertTrue(toeOut.turnRateMax() > toeIn.turnRateMax(),
                "front toe-out must sharpen turn-in versus front toe-in");
        assertTrue(resolved(axes().withAxis(6, 1f)).turnRateHighSpeedFactor()
                        > resolved(axes().withAxis(6, -1f)).turnRateHighSpeedFactor(),
                "rear toe-in must raise high-speed stability");
    }

    @Test
    void rearStiffAntiRollBarTurnsTheBalanceFromUndersteerToOversteer() {
        GroundPhysicsConfig frontStiff = resolved(axes().withAxis(7, 1f).withAxis(8, -1f));
        GroundPhysicsConfig rearStiff = resolved(axes().withAxis(7, -1f).withAxis(8, 1f));
        GroundPhysicsConfig base = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);

        assertTrue(rearStiff.turnRateMax() > frontStiff.turnRateMax(),
                "rear-heavy ARB must rotate more (oversteer direction)");
        assertTrue(rearStiff.driftGrip() < frontStiff.driftGrip(),
                "rear-heavy ARB must free the rear axle");
        GroundPhysicsConfig bothStiff = resolved(axes().withAxis(7, 1f).withAxis(8, 1f));
        assertTrue(bothStiff.bodyRollFactor() < base.bodyRollFactor(),
                "a stiffer total ARB package must reduce body roll");
    }

    @Test
    void springsAndBumpReboundDampersSplitPerAxle() {
        GroundPhysicsConfig base = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        GroundPhysicsConfig tuned = resolved(axes()
                .withAxis(9, 1f).withAxis(10, -1f)
                .withAxis(11, 1f).withAxis(12, -1f)
                .withAxis(13, -1f).withAxis(14, 1f));
        GroundSuspensionDynamics baseDynamics = new GroundSuspensionDynamics(base);
        GroundSuspensionDynamics tunedDynamics = new GroundSuspensionDynamics(tuned);

        assertTrue(tunedDynamics.wheelOmega(0) > baseDynamics.wheelOmega(0));
        assertTrue(tunedDynamics.wheelOmega(2) < baseDynamics.wheelOmega(2));
        assertTrue(tunedDynamics.wheelBumpDamping(0) > baseDynamics.wheelBumpDamping(0));
        assertTrue(tunedDynamics.wheelBumpDamping(2) < baseDynamics.wheelBumpDamping(2));
        assertTrue(tunedDynamics.wheelReboundDamping(0) < baseDynamics.wheelReboundDamping(0));
        assertTrue(tunedDynamics.wheelReboundDamping(2) > baseDynamics.wheelReboundDamping(2));
    }

    @Test
    void downforceAddsHighSpeedGripButCostsTopSpeedAndDrag() {
        GroundPhysicsConfig base = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        VehicleTuning tuning = new VehicleTuning(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, "",
                axes().withAxis(16, 1f).withAxis(17, 1f));
        GroundPhysicsConfig tuned = TuningResolver.resolveGround(base, tuning);

        assertTrue(tuned.derived().downforceTotal() > 0.4f);
        assertTrue(tuned.dragCoefficient() > base.dragCoefficient());
        assertTrue(tuned.maxForwardSpeed() < base.maxForwardSpeed());

        TuningTelemetrySnapshot stockSnapshot = TuningTelemetrySimulator.simulate(
                definition(base), VehicleTuning.STOCK);
        TuningTelemetrySnapshot tunedSnapshot = TuningTelemetrySimulator.simulate(
                definition(base), tuning);
        assertTrue(tunedSnapshot.tunedMetrics().maxLateralG()
                        > stockSnapshot.stockMetrics().maxLateralG(),
                "downforce must raise high-speed cornering grip");
        assertTrue(tunedSnapshot.tunedMetrics().topSpeedMps()
                        < stockSnapshot.stockMetrics().topSpeedMps(),
                "downforce drag must reduce top speed");
    }

    @Test
    void brakePressureAndRearBiasChangeDecelerationAndRotation() {
        GroundPhysicsConfig base = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        GroundPhysicsConfig highPressure = resolved(axes().withAxis(19, 1f));
        GroundPhysicsConfig lowPressure = resolved(axes().withAxis(19, -1f));
        assertTrue(highPressure.braking() > base.braking());
        assertTrue(lowPressure.braking() < base.braking());

        GroundPhysicsConfig rearBias = resolved(axes().withAxis(18, -1f));
        GroundPhysicsConfig frontBias = resolved(axes().withAxis(18, 1f));
        assertEquals(0.40f, rearBias.derived().brakeFrontBias(), 1.0E-6f);
        assertEquals(0.70f, frontBias.derived().brakeFrontBias(), 1.0E-6f);
        assertTrue(rearBias.derived().brakeYawGain() > 0f,
                "rear-biased braking must help rotate the car");
        assertEquals(0f, frontBias.derived().brakeYawGain(), 0f);
        assertTrue(highPressure.derived().brakeSlipScale() < 1f,
                "over-pressure braking must reduce lateral capacity");
    }

    @Test
    void lsdPreloadBecomesALowLoadBaselineLock() {
        GroundPhysicsConfig base = withDrivetrain(GroundPhysicsConfig.defaultsFor(
                GroundProfile.STREET), DriveLayout.awd(0.5f));
        GroundPhysicsConfig tuned = resolved(base, axes().withAxis(20, 1f));
        assertEquals(1f, tuned.derived().lsdPreload(), 1.0E-6f);

        DriveForces forces = new DriveForces();
        GroundTerrainSample sample = GroundTerrainSample.fourWheel(1f,
                GROUND_Y, GROUND_Y, GROUND_Y, GROUND_Y, false);
        forces.resolve(tuned.drivetrain(), tuned, sample, GROUND_Y, 0f, 0f, 0f, 0f, false,
                tuned.derived().downforceFront(), tuned.derived().downforceRear(),
                tuned.derived().lsdPreload());
        assertEquals(1f, forces.lock(), 1.0E-6f,
                "full preload must lock the differential even with zero demand");
    }

    @Test
    void clampingHonoursTheAdvancedSpecAndClearsPreloadWithoutADrivetrain() {
        VehicleTuning full = new VehicleTuning(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, "",
                GroundTuningAxes.MAX);
        VehicleTuning locked = full.clampTo(GroundTuningBounds.FULL,
                GroundAdvancedTuningSpec.LOCKED, null);
        assertTrue(locked.advanced().isStock());
        assertTrue(locked.isStock());

        VehicleTuning noDrivetrain = full.clampTo(GroundTuningBounds.FULL,
                GroundAdvancedTuningSpec.FULL, null);
        assertEquals(0f, noDrivetrain.advanced().lsdPreload(), 0f);
        assertEquals(1f, noDrivetrain.advanced().tirePressureFront(), 0f);
    }

    @Test
    void advancedTuningLeavesEveryOldPackAxisAndSolverStateAloneWhenStock() {
        GroundPhysicsConfig base = GroundPhysicsConfig.defaultsFor(GroundProfile.RACE);
        GroundPhysicsConfig resolved = TuningResolver.resolveGround(base,
                new VehicleTuning(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, ""));
        assertSame(base, resolved);

        GroundPhysicsConfig tuned = resolved(axes().withAxis(2, 0.5f));
        GroundPhysicsSolver stockSolver = new GroundPhysicsSolver(base, 0, 64, 0, 0f);
        GroundPhysicsSolver tunedSolver = new GroundPhysicsSolver(tuned, 0, 64, 0, 0f);
        GroundTerrainSample sample = GroundTerrainSample.fourWheel(1f, 64, 64, 64, 64, false);
        for (int tick = 0; tick < 60; tick++) {
            stockSolver.step(input(tick, 1f, 0f, sample));
            tunedSolver.step(input(tick, 1f, 0f, sample));
        }
        assertFalse(Math.abs(stockSolver.speedMetersPerSecond()
                - tunedSolver.speedMetersPerSecond()) < 1.0E-4f,
                "the torque band must change acceleration, proving it is wired into the solver");
        assertEquals(64.0, tunedSolver.y(), 1.0E-6f);
    }

    private static GroundPhysicsConfig resolved(GroundTuningAxes advanced) {
        return resolved(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), advanced);
    }

    private static GroundPhysicsConfig resolved(GroundPhysicsConfig base,
                                                GroundTuningAxes advanced) {
        return TuningResolver.resolveGround(base,
                new VehicleTuning(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, "", advanced));
    }

    private static GroundTuningAxes axes() {
        return GroundTuningAxes.STOCK;
    }

    private static VehiclePhysicsInput input(int tick, float throttle, float steer,
                                             GroundTerrainSample sample) {
        return new VehiclePhysicsInput(
                new VehicleInput(tick, throttle, steer, 0f, false, false), true,
                false, false, sample.averageHeight(), false, 0f, sample);
    }

    private static GroundPhysicsConfig withDrivetrain(GroundPhysicsConfig d, DriveLayout layout) {
        return new GroundPhysicsConfig(d.profile(), d.stepHeight(), d.maxForwardSpeed(),
                d.maxReverseSpeed(), d.acceleration(), d.braking(), d.engineBraking(),
                d.handbrakeDecel(), d.turnRateMax(), d.turnRateHighSpeedFactor(),
                d.steeringSmoothing(), d.grip(), d.driftGrip(), d.driftYawGain(),
                d.surfaceFrictionSensitivity(), d.suspensionTravel(), d.suspensionStiffness(),
                d.suspensionDamping(), d.bodyPitchFactor(), d.bodyRollFactor(), d.massKg(),
                d.rollingResistance(), d.dragCoefficient(), d.steeringDeadzone(), d.climbSpeed(),
                d.wheelRadius(), d.wheelbase(), d.trackWidth(), d.maxPitchDeg(), d.maxRollDeg(),
                d.wheelPositions(), d.bodyLength(), d.launchControlEnabled(),
                d.launchChargeSeconds(), d.launchSpeedRatio(), d.tireType(), d.tuningBounds(),
                layout);
    }

    private static VehicleDefinition definition(GroundPhysicsConfig physics) {
        return new VehicleDefinition("example:test", VehicleType.GROUND, "Test", "", "",
                new VehicleProperties(Map.of()), false, 100f, 1f, 0,
                List.of(), List.of(), 100f, 1f, 256.0, 1, "minecraft:minecart", false, "yellow",
                BoundingBoxDescriptor.computeUnified(List.of(), 0f, 0f, 1.2f, 0.9f),
                List.of(), SeatCameraConfig.groundDefault(), "author", "license",
                List.of("vanilla_furnace_fuel"), "example", "", Map.of(),
                VehicleDefinition.FLIGHT_PROFILE_GROUND_BASIC, AfterburnerConfig.DISABLED,
                null, null, List.of(), null, 0f, 0f,
                VehicleDefinition.DEFAULT_ALLOWED_DIMENSIONS,
                VehicleDefinition.DEFAULT_COLLISION_SAFE_SPEED,
                VehicleDefinition.DEFAULT_COLLISION_DAMAGE_SCALE, List.of(), null,
                ActuatorConfig.NONE, RenderConfig.DEFAULT, 0f, physics);
    }
}
