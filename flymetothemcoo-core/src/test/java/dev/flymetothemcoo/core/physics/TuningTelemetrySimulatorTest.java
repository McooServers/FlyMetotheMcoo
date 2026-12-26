package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.actuator.ActuatorConfig;
import dev.flymetothemcoo.core.ia.AfterburnerConfig;
import dev.flymetothemcoo.core.ia.BoundingBoxDescriptor;
import dev.flymetothemcoo.core.ia.SeatCameraConfig;
import dev.flymetothemcoo.core.ia.VehicleProperties;
import dev.flymetothemcoo.core.net.VehicleViews.DefView;
import dev.flymetothemcoo.core.net.VehicleViews.TuningBoundsView;
import dev.flymetothemcoo.core.net.VehicleViews.TuningStockView;
import dev.flymetothemcoo.core.render.RenderConfig;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Phase 7 Step 2: telemetry metrics, three 28-point curves and finite-value guarantees. */
class TuningTelemetrySimulatorTest {

    @Test
    void groundSnapshotProvidesMetricsAndThreeTwentyEightPointCurves() {
        TuningTelemetrySnapshot snapshot = TuningTelemetrySimulator.simulate(
                groundDefinition(), VehicleTuning.STOCK);

        assertTrue(snapshot.ground());
        assertEquals(TuningTelemetrySimulator.CURVE_POINTS, snapshot.powerCurve().pointCount());
        assertEquals(TuningTelemetrySimulator.CURVE_POINTS, snapshot.suspensionCurve().pointCount());
        assertEquals(TuningTelemetrySimulator.CURVE_POINTS, snapshot.corneringCurve().pointCount());
        assertTrue(snapshot.stockMetrics().topSpeedMps() > 20f);
        assertTrue(snapshot.stockMetrics().zeroTo100Seconds() > 0f
                && snapshot.stockMetrics().zeroTo100Seconds() <= 30f);
        assertTrue(snapshot.stockMetrics().brakeDistance100To0() > 0f);
        assertTrue(snapshot.stockMetrics().maxLateralG() > 0.5f);
        assertEquals(snapshot.stockMetrics().topSpeedMps(),
                snapshot.tunedMetrics().topSpeedMps(), 1.0E-3f,
                "stock tuning must produce identical stock and tuned readouts");
        assertAllFinite(snapshot);
    }

    @Test
    void torqueBandDownforceAndBrakePressureMoveTheMetricsInTheRightDirection() {
        VehicleTuning tuning = new VehicleTuning(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, "",
                GroundTuningAxes.STOCK.withAxis(2, 0.8f).withAxis(16, 1f).withAxis(17, 1f)
                        .withAxis(19, 1f));
        TuningTelemetrySnapshot stock = TuningTelemetrySimulator.simulate(
                groundDefinition(), VehicleTuning.STOCK);
        TuningTelemetrySnapshot tuned = TuningTelemetrySimulator.simulate(
                groundDefinition(), tuning);

        assertTrue(tuned.tunedMetrics().topSpeedMps() < stock.stockMetrics().topSpeedMps(),
                "downforce drag must reduce top speed");
        assertTrue(tuned.tunedMetrics().maxLateralG() > stock.stockMetrics().maxLateralG(),
                "downforce must raise cornering grip");
        assertTrue(tuned.tunedMetrics().brakeDistance100To0()
                        <= stock.stockMetrics().brakeDistance100To0(),
                "higher brake pressure must shorten the stop");
        assertTrue(tuned.powerCurve().tunedY()[0] > tuned.powerCurve().stockY()[0],
                "torque bias must raise the low-speed end of the dyno curve");
        assertTrue(tuned.powerCurve().tunedY()[TuningTelemetrySimulator.CURVE_POINTS - 1]
                        < tuned.powerCurve().stockY()[TuningTelemetrySimulator.CURVE_POINTS - 1],
                "torque bias must flatten the high-speed end of the dyno curve");
        assertAllFinite(tuned);
    }

    @Test
    void handlingBalanceAndWheelSummaryFollowArbAndBrakeBias() {
        VehicleTuning oversteer = new VehicleTuning(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, "",
                GroundTuningAxes.STOCK.withAxis(7, -1f).withAxis(8, 1f)
                        .withAxis(18, -1f));
        VehicleTuning understeer = new VehicleTuning(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, "",
                GroundTuningAxes.STOCK.withAxis(7, 1f).withAxis(8, -1f)
                        .withAxis(18, 1f));
        TuningTelemetrySnapshot over = TuningTelemetrySimulator.simulate(
                groundDefinition(), oversteer);
        TuningTelemetrySnapshot under = TuningTelemetrySimulator.simulate(
                groundDefinition(), understeer);

        assertTrue(over.tunedMetrics().handlingBalance() > 0f,
                "rear-heavy ARB + rear brake bias must lean oversteer");
        assertTrue(under.tunedMetrics().handlingBalance() < 0f,
                "front-heavy ARB + front brake bias must lean understeer");
        assertEquals(40f, over.wheelBalance().frontBrakePercent(), 1.0E-4f);
        assertEquals(70f, under.wheelBalance().frontBrakePercent(), 1.0E-4f);
        assertNotNull(over.wheelBalance());
    }

    @Test
    void airSnapshotProvidesFiniteMetricsAndCurvesForEveryProfileFamily() {
        for (String profile : List.of(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE,
                VehicleDefinition.FLIGHT_PROFILE_HELICOPTER,
                VehicleDefinition.FLIGHT_PROFILE_SPACESHIP)) {
            VehicleDefinition definition = airDefinition(profile);
            TuningTelemetrySnapshot stock = TuningTelemetrySimulator.simulate(
                    definition, VehicleTuning.STOCK);
            TuningTelemetrySnapshot tuned = TuningTelemetrySimulator.simulate(definition,
                    new VehicleTuning(0.4f, -0.2f, 0.1f, 0.2f, 0.3f, 0f, 0f, 0f, ""));

            assertTrue(!stock.ground(), profile + " must use the air branch");
            assertEquals(TuningTelemetrySimulator.CURVE_POINTS,
                    stock.powerCurve().pointCount());
            assertEquals(TuningTelemetrySimulator.CURVE_POINTS,
                    stock.suspensionCurve().pointCount());
            assertEquals(TuningTelemetrySimulator.CURVE_POINTS,
                    stock.corneringCurve().pointCount());
            assertTrue(stock.stockMetrics().cruiseSpeedMps() > 0f);
            assertTrue(stock.stockMetrics().rollRateDegPerSec() >= 0f);
            assertTrue(stock.stockMetrics().fuelEfficiencyIndex() > 0f);
            assertAllFinite(stock);
            assertAllFinite(tuned);
        }
    }

    @Test
    void fixedWingSnapshotProvidesAeroMetricsAndSpecialisedCurves() {
        VehicleDefinition definition = airDefinition("AIRPLANE");
        TuningTelemetrySnapshot snapshot = TuningTelemetrySimulator.simulate(
                definition, VehicleTuning.STOCK);

        assertTrue(snapshot.hasFixedWingAero());
        assertTrue(snapshot.stockMetrics().stallSpeedMps() > 0f);
        assertTrue(snapshot.stockMetrics().cornerSpeedMps()
                >= snapshot.stockMetrics().stallSpeedMps());
        assertTrue(snapshot.stockMetrics().stallAoaDeg() >= 5f);
        assertTrue(snapshot.stockMetrics().maxLiftG() >= 0.5f);
        assertTrue(snapshot.stockMetrics().invertedLiftRatio() > 0f);
        assertTrue(snapshot.stockMetrics().aeroAssistIndex() >= 0f
                && snapshot.stockMetrics().aeroAssistIndex() <= 1f);
        assertEquals("\u00B0", snapshot.powerCurve().xUnit());
        assertEquals("CL", snapshot.powerCurve().yUnit());
        assertEquals(-10f, snapshot.powerCurve().xMin(), 0f);
        assertEquals(35f, snapshot.powerCurve().xMax(), 0f);
        assertEquals("s", snapshot.suspensionCurve().xUnit());
        assertEquals("norm", snapshot.suspensionCurve().yUnit());
        assertEquals("m/s", snapshot.corneringCurve().xUnit());
        assertEquals("G", snapshot.corneringCurve().yUnit());
        assertTrue(snapshot.corneringCurve().xMax() >= definition.aero().referenceSpeed());
        assertAllFinite(snapshot);
    }

    @Test
    void fixedWingAdvancedAxesMoveAllThreeCurves() {
        VehicleDefinition definition = airDefinition("AIRPLANE");
        TuningTelemetrySnapshot stock = TuningTelemetrySimulator.simulate(
                definition, VehicleTuning.STOCK);
        TuningTelemetrySnapshot camber = TuningTelemetrySimulator.simulate(
                definition, advancedTuning(0, 1f));
        TuningTelemetrySnapshot roll = TuningTelemetrySimulator.simulate(
                definition, advancedTuning(5, 1f));
        TuningTelemetrySnapshot corner = TuningTelemetrySimulator.simulate(
                definition, advancedTuning(3, 1f));
        assertFalse(java.util.Arrays.equals(stock.powerCurve().stockY(),
                camber.powerCurve().tunedY()), "wing camber must move the CL curve");
        assertFalse(java.util.Arrays.equals(stock.suspensionCurve().stockY(),
                roll.suspensionCurve().tunedY()), "roll response must move the attitude curve");
        assertFalse(java.util.Arrays.equals(stock.corneringCurve().stockY(),
                corner.corneringCurve().tunedY()), "corner bias must move the load envelope");
        assertFalse(java.util.Arrays.equals(stock.corneringCurve().stockY(),
                TuningTelemetrySimulator.simulate(definition, advancedTuning(4, -1f))
                        .corneringCurve().tunedY()),
                "high-speed authority must move the load envelope");
        assertAllFinite(camber);
        assertAllFinite(roll);
        assertAllFinite(corner);
    }

    @Test
    void simulateFromViewBuildsFixedWingAeroMetricsForAirplanes() {
        TuningBoundsView bounds = new TuningBoundsView(
                -0.7f, 0.8f, -0.6f, 0.65f, -0.7f, 0.75f, -0.7f, 0.7f, -0.75f, 0.7f,
                false, "", 0f, 0f, 0f);
        TuningStockView stock = new TuningStockView(60f, 2f, 5.5f, 4f, 0.9f, 40f, 1f, 18f);
        DefView def = new DefView("test:plane", "Plane", "", "AIR", 0, true, false,
                List.of(), List.of(), List.of(), true, "", 60f, 256, 100f, 1, false, 100f,
                bounds, "AIRPLANE", stock);

        TuningTelemetrySnapshot snapshot = TuningTelemetrySimulator.simulateFromView(
                def, VehicleTuning.STOCK);
        assertTrue(snapshot.hasFixedWingAero());
        assertEquals(5.5f, snapshot.stockMetrics().maxLiftG(), 1.0e-4f);
        assertEquals(18f, snapshot.stockMetrics().stallAoaDeg(), 1.0e-4f);
        assertEquals("CL", snapshot.powerCurve().yUnit());
        assertAllFinite(snapshot);

        TuningTelemetrySnapshot tuned = TuningTelemetrySimulator.simulateFromView(def,
                advancedTuning(0, 1f));
        assertAllFinite(tuned);
        assertFalse(java.util.Arrays.equals(snapshot.powerCurve().stockY(),
                tuned.powerCurve().tunedY()));
    }

    @Test
    void nonAirplaneProfilesDoNotReportFixedWingAero() {
        for (String profile : List.of(VehicleDefinition.FLIGHT_PROFILE_HELICOPTER,
                VehicleDefinition.FLIGHT_PROFILE_SPACESHIP,
                VehicleDefinition.FLIGHT_PROFILE_AIRSHIP)) {
            TuningTelemetrySnapshot snapshot = TuningTelemetrySimulator.simulate(
                    airDefinition(profile), VehicleTuning.STOCK);
            assertFalse(snapshot.hasFixedWingAero(), profile);
            assertEquals(0f, snapshot.stockMetrics().stallAoaDeg(), 0f, profile);
            assertEquals("index", snapshot.powerCurve().yUnit(), profile);
        }
    }

    @Test
    void wheelBalanceReflectsDeclaredDrivetrainAndTunedAwDSplit() {
        GroundPhysicsConfig rwdConfig = withDrivetrain(
                GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), DriveLayout.rwd());
        TuningTelemetrySnapshot rearWheelDrive = TuningTelemetrySimulator.simulate(
                definition(VehicleType.GROUND, rwdConfig,
                        VehicleProperties.bambooHopperDefaults(),
                        VehicleDefinition.FLIGHT_PROFILE_GROUND_BASIC), VehicleTuning.STOCK);
        assertEquals(0f, rearWheelDrive.wheelBalance().frontDrivePercent(), 1.0E-4f);
        assertEquals(100f, rearWheelDrive.wheelBalance().rearDrivePercent(), 1.0E-4f);
        assertEquals("RWD", rearWheelDrive.wheelBalance().drivetrainType());

        GroundPhysicsConfig awdConfig = withDrivetrain(
                GroundPhysicsConfig.defaultsFor(GroundProfile.OFFROAD),
                DriveLayout.awd(0.45f, 0.40f, 0.20f));
        VehicleDefinition awdDefinition = definition(VehicleType.GROUND, awdConfig,
                VehicleProperties.bambooHopperDefaults(),
                VehicleDefinition.FLIGHT_PROFILE_GROUND_BASIC);
        TuningTelemetrySnapshot allWheelDrive = TuningTelemetrySimulator.simulate(
                awdDefinition, VehicleTuning.STOCK);
        assertEquals(45f, allWheelDrive.wheelBalance().frontDrivePercent(), 1.0E-4f);
        assertEquals(55f, allWheelDrive.wheelBalance().rearDrivePercent(), 1.0E-4f);
        assertEquals("AWD", allWheelDrive.wheelBalance().drivetrainType());

        VehicleTuning frontBiased = new VehicleTuning(0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, "");
        TuningTelemetrySnapshot tuned = TuningTelemetrySimulator.simulate(awdDefinition, frontBiased);
        assertEquals(65f, tuned.wheelBalance().frontDrivePercent(), 1.0E-4f,
                "the AWD front share slider must move the chassis diagram without applying");
        assertEquals(35f, tuned.wheelBalance().rearDrivePercent(), 1.0E-4f);

        TuningTelemetrySnapshot legacy = TuningTelemetrySimulator.simulate(
                groundDefinition(), VehicleTuning.STOCK);
        assertEquals("", legacy.wheelBalance().drivetrainType(),
                "a pack without ground.drivetrain must not pretend a 50/50 adjustable split");
        assertEquals(0f, legacy.wheelBalance().frontDrivePercent(), 1.0E-4f);
        assertEquals(0f, legacy.wheelBalance().rearDrivePercent(), 1.0E-4f);
    }

    private static GroundPhysicsConfig withDrivetrain(GroundPhysicsConfig base,
                                                      DriveLayout drivetrain) {
        return new GroundPhysicsConfig(base.profile(), base.stepHeight(), base.maxForwardSpeed(),
                base.maxReverseSpeed(), base.acceleration(), base.braking(), base.engineBraking(),
                base.handbrakeDecel(), base.turnRateMax(), base.turnRateHighSpeedFactor(),
                base.steeringSmoothing(), base.grip(), base.driftGrip(), base.driftYawGain(),
                base.surfaceFrictionSensitivity(), base.suspensionTravel(),
                base.suspensionStiffness(), base.suspensionDamping(), base.bodyPitchFactor(),
                base.bodyRollFactor(), base.massKg(), base.rollingResistance(),
                base.dragCoefficient(), base.steeringDeadzone(), base.climbSpeed(),
                base.wheelRadius(), base.wheelbase(), base.trackWidth(), base.maxPitchDeg(),
                base.maxRollDeg(), base.wheelPositions(), base.bodyLength(),
                base.launchControlEnabled(), base.launchChargeSeconds(), base.launchSpeedRatio(),
                base.tireType(), base.tuningBounds(), drivetrain, base.derived(),
                base.advancedTuning());
    }

    private static void assertAllFinite(TuningTelemetrySnapshot snapshot) {
        assertFinite(snapshot.stockMetrics());
        assertFinite(snapshot.tunedMetrics());
        assertCurve(snapshot.powerCurve());
        assertCurve(snapshot.suspensionCurve());
        assertCurve(snapshot.corneringCurve());
    }

    private static void assertFinite(TuningTelemetrySnapshot.Metrics metrics) {
        for (float value : new float[] {metrics.topSpeedMps(), metrics.zeroTo100Seconds(),
                metrics.brakeDistance100To0(), metrics.maxLateralG(), metrics.handlingBalance(),
                metrics.cruiseSpeedMps(), metrics.climbOrThrustIndex(),
                metrics.rollRateDegPerSec(), metrics.pitchRateDegPerSec(),
                metrics.fuelEfficiencyIndex(), metrics.stallSpeedMps(), metrics.cornerSpeedMps(),
                metrics.stallAoaDeg(), metrics.maxLiftG(), metrics.invertedLiftRatio(),
                metrics.aeroAssistIndex()}) {
            assertTrue(Float.isFinite(value), "metric must be finite");
        }
    }

    private static VehicleTuning advancedTuning(int index, float value) {
        return new VehicleTuning(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, "",
                AirAdvancedAxes.STOCK.withAxis(index, value).toGroundAxes());
    }

    private static void assertCurve(TuningTelemetrySnapshot.CurveSeries curve) {
        assertTrue(Float.isFinite(curve.xMin()) && Float.isFinite(curve.xMax()));
        assertTrue(Float.isFinite(curve.yMin()) && Float.isFinite(curve.yMax()));
        for (float value : curve.stockY()) {
            assertTrue(Float.isFinite(value), "stock curve sample must be finite");
        }
        for (float value : curve.tunedY()) {
            assertTrue(Float.isFinite(value), "tuned curve sample must be finite");
        }
    }

    private static VehicleDefinition groundDefinition() {
        return definition(VehicleType.GROUND, GroundPhysicsConfig.defaultsFor(
                GroundProfile.STREET), VehicleProperties.bambooHopperDefaults(),
                VehicleDefinition.FLIGHT_PROFILE_GROUND_BASIC);
    }

    private static VehicleDefinition airDefinition(String profile) {
        VehicleProperties properties = VehicleProperties.bambooHopperDefaults().withOverrides(Map.of(
                "engineSpeed", 0.08f, "lift", 1f, "acceleration", 1f,
                "rollFactor", 30f, "pitchSpeed", 3.5f, "rotationDecay", 0.97f,
                "helicopterClimbSpeed", 5.5f, "spaceshipForwardSpeed", 45f,
                "spaceshipVerticalSpeed", 8f));
        return definition(VehicleType.AIR, null, properties, profile);
    }

    private static VehicleDefinition definition(VehicleType type, GroundPhysicsConfig physics,
                                                VehicleProperties properties, String profile) {
        boolean air = type == VehicleType.AIR;
        return new VehicleDefinition("example:test", type, "Test", "", "", properties, false,
                100f, 1f, 0, List.of(), List.of(), 100f, 1f, 256.0, 1,
                air ? "minecraft:happy_ghast" : "minecraft:minecart", air,
                air ? "red" : "yellow",
                BoundingBoxDescriptor.computeUnified(List.of(), 0f, 0f,
                        air ? 1.75f : 1.2f, air ? 0.85f : 0.9f),
                List.of(), air ? SeatCameraConfig.airDefault() : SeatCameraConfig.groundDefault(),
                "author", "license", List.of("vanilla_furnace_fuel"), "example", "", Map.of(),
                profile, AfterburnerConfig.DISABLED, null, null, List.of(), null, 0f, 0f,
                VehicleDefinition.DEFAULT_ALLOWED_DIMENSIONS,
                VehicleDefinition.DEFAULT_COLLISION_SAFE_SPEED,
                VehicleDefinition.DEFAULT_COLLISION_DAMAGE_SCALE, List.of(), null,
                ActuatorConfig.NONE, RenderConfig.DEFAULT, 0f, physics);
    }
}
