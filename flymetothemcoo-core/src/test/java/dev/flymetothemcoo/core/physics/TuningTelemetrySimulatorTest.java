package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleDefinition;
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
                metrics.fuelEfficiencyIndex()}) {
            assertTrue(Float.isFinite(value), "metric must be finite");
        }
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
