package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleInput;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Stage 2 regressions: hot reload must refresh cached geometry anchors and suspension travel, and
 * non-stock tuning resolution must be idempotent without leaking or retaining stale
 * {@link GroundEffectiveTuning} coefficients.
 */
class GroundPhysicsStage2RegressionTest {

    @Test
    void hotReloadRefreshesGeometryAnchorsAndSuspensionTravelImmediately() {
        GroundPhysicsConfig base = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        GroundPhysicsConfig changed = withGeometry(base, List.of(
                new GroundPhysicsConfig.WheelPosition(-0.60f, 0f, 1.75f),
                new GroundPhysicsConfig.WheelPosition(0.60f, 0f, 1.55f),
                new GroundPhysicsConfig.WheelPosition(-0.80f, 0f, -1.20f),
                new GroundPhysicsConfig.WheelPosition(0.80f, 0f, -1.00f)), 0.04f);

        GroundPhysicsSolver solver = new GroundPhysicsSolver(base, 1.0, 64.0, -2.0, 45f);
        GroundResolvedConfig before = solver.resolvedConfig();
        assertEquals((base.wheelPositions().get(0).z() + base.wheelPositions().get(1).z()) * .5,
                before.frontZ(), 0.0);
        VehiclePhysicsState stateBefore = solver.state();
        double suspensionFlBefore = solver.groundState().suspensionFl();

        solver.reconfigure(changed);

        assertSame(changed, solver.config());
        GroundResolvedConfig after = solver.resolvedConfig();
        assertEquals((-0.60f + 0.60f) * .5, after.frontX(), 1.0E-6);
        assertEquals((1.75f + 1.55f) * .5, after.frontZ(), 1.0E-6);
        assertEquals((-0.80f + 0.80f) * .5, after.rearX(), 1.0E-6);
        assertEquals((-1.20f + -1.00f) * .5, after.rearZ(), 1.0E-6);
        assertEquals(0.04f, solver.suspension().travel(), 0.0);
        assertEquals(suspensionFlBefore, solver.groundState().suspensionFl(), 0.0,
                "reconfigure must not reset the current suspension state");
        VehiclePhysicsState stateAfter = solver.state();
        assertEquals(stateBefore.x(), stateAfter.x(), 0.0);
        assertEquals(stateBefore.y(), stateAfter.y(), 0.0);
        assertEquals(stateBefore.z(), stateAfter.z(), 0.0);
        assertEquals(stateBefore.yaw(), stateAfter.yaw(), 0.0);
        assertEquals(stateBefore.pitch(), stateAfter.pitch(), 0.0);
        assertEquals(stateBefore.roll(), stateAfter.roll(), 0.0);
    }

    @Test
    void hotReloadedGeometryProducesTheSameNextTicksAsAFreshSolver() {
        GroundPhysicsConfig base = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        GroundPhysicsConfig changed = withGeometry(base, List.of(
                new GroundPhysicsConfig.WheelPosition(-0.62f, 0.1f, 1.72f),
                new GroundPhysicsConfig.WheelPosition(0.58f, 0.1f, 1.52f),
                new GroundPhysicsConfig.WheelPosition(-0.78f, 0.1f, -1.18f),
                new GroundPhysicsConfig.WheelPosition(0.82f, 0.1f, -0.98f)), 0.06f);
        GroundPhysicsSolver fresh = new GroundPhysicsSolver(changed, 1.0, 64.0, -2.0, 45f);
        GroundPhysicsSolver reloaded = new GroundPhysicsSolver(base, 1.0, 64.0, -2.0, 45f);
        reloaded.reconfigure(changed);
        GroundTerrainSample sample = GroundTerrainSample.fourWheel(0.6f, 64f, 64f, 64f, 64f, false);
        for (int tick = 0; tick < 60; tick++) {
            VehiclePhysicsInput input = new VehiclePhysicsInput(
                    new VehicleInput(tick, 0.85f, 0.4f, 0f, false, false), true, false, false,
                    64.0, false, 0f, sample, true, false, 0f);
            fresh.step(input);
            reloaded.step(input);
            assertEquals(fresh.x(), reloaded.x(), 1.0E-9, "x tick " + tick);
            assertEquals(fresh.y(), reloaded.y(), 1.0E-9, "y tick " + tick);
            assertEquals(fresh.z(), reloaded.z(), 1.0E-9, "z tick " + tick);
            assertEquals(fresh.yaw(), reloaded.yaw(), 1.0E-6f, "yaw tick " + tick);
            assertEquals(fresh.groundState(), reloaded.groundState(), "state tick " + tick);
        }
    }

    @Test
    void suspensionReconfigureUpdatesTravelWithoutResettingCompression() {
        GroundPhysicsConfig base = GroundPhysicsConfig.defaultsFor(GroundProfile.OFFROAD);
        GroundSuspensionDynamics dynamics = new GroundSuspensionDynamics(base);
        double[] flat = {64.0, 64.0, 64.0, 64.0};
        double[] bump = {64.30, 64.30, 64.30, 64.30};
        dynamics.seed(flat, 64.0, base.wheelPositions());
        for (int tick = 0; tick < 8; tick++) {
            dynamics.updateWheels(bump, 64.0, base.wheelPositions());
        }
        double compressed = dynamics.offset(0);
        assertTrue(compressed > 0.02, "test needs a visible compression, got " + compressed);

        GroundPhysicsConfig retuned = TuningResolver.resolveGround(base,
                new VehicleTuning(0f, 0f, 0f, 0.8f, 0f, 0f, 0f, 0f, ""));
        dynamics.reconfigure(retuned);
        assertEquals(compressed, dynamics.offset(0), 0.0,
                "ordinary tuning must keep the current compression");
        assertEquals(base.suspensionTravel(), dynamics.travel(), 0.0);

        GroundPhysicsConfig shortTravel = withGeometry(base, base.wheelPositions(), 0.03f);
        dynamics.reconfigure(shortTravel);
        assertEquals(0.03f, dynamics.travel(), 0.0);
        assertEquals(compressed, dynamics.offset(0), 0.0,
                "travel change must not snap or reset spring state before integration");
        dynamics.updateWheels(bump, 64.0, shortTravel.wheelPositions());
        assertTrue(Math.abs(dynamics.offset(0)) <= 0.03f + 1.0E-6,
                "next integration must clamp to the refreshed travel: " + dynamics.offset(0));
    }

    @Test
    void tuningResolverIsIdempotentAndNeverLeaksStaleDerived() {
        GroundPhysicsConfig base = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        GroundTuningAxes advanced = GroundTuningAxes.STOCK
                .withAxis(2, 0.8f).withAxis(16, 0.5f).withAxis(19, 0.5f);
        VehicleTuning tuning = new VehicleTuning(-0.4f, 0.3f, -0.2f, 0.5f, 0.35f,
                0f, 0f, 0f, "Stage2", advanced);

        GroundPhysicsConfig first = TuningResolver.resolveGround(base, tuning);
        GroundPhysicsConfig second = TuningResolver.resolveGround(base, tuning);
        assertEquals(first, second, "resolving the same base and tuning must be deterministic");
        assertNotNull(first.derived());
        assertTrue(first.derived().torqueCurveFactor(0.05) > 1.2f);

        assertSame(first, TuningResolver.resolveGround(first, VehicleTuning.STOCK),
                "stock exact-reference fast path must stay untouched");

        GroundPhysicsConfig baseOnly = TuningResolver.resolveGround(first,
                new VehicleTuning(0.4f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, ""));
        assertNull(baseOnly.derived(),
                "base-axis tuning of an already-derived config must not retain its derived()");

        GroundPhysicsConfig directApply = GroundTuningMath.apply(first, 0.4f, 0f, 0f, 0f, 0f);
        assertNull(directApply.derived(),
                "GroundTuningMath.apply must not pass a stale derived() through");

        GroundPhysicsConfig reversed = TuningResolver.resolveGround(first,
                tuning.withAdvanced(GroundTuningAxes.STOCK.withAxis(2, -0.8f)));
        assertNotNull(reversed.derived());
        assertNotEquals(first.derived(), reversed.derived());
        assertTrue(reversed.derived().torqueCurveFactor(0.05) < 0.8f,
                "a new advanced tuning must recompute fresh coefficients");
    }

    private static GroundPhysicsConfig withGeometry(GroundPhysicsConfig d,
                                                    List<GroundPhysicsConfig.WheelPosition> wheels,
                                                    float suspensionTravel) {
        return new GroundPhysicsConfig(d.profile(), d.stepHeight(), d.maxForwardSpeed(),
                d.maxReverseSpeed(), d.acceleration(), d.braking(), d.engineBraking(),
                d.handbrakeDecel(), d.turnRateMax(), d.turnRateHighSpeedFactor(),
                d.steeringSmoothing(), d.grip(), d.driftGrip(), d.driftYawGain(),
                d.surfaceFrictionSensitivity(), suspensionTravel, d.suspensionStiffness(),
                d.suspensionDamping(), d.bodyPitchFactor(), d.bodyRollFactor(), d.massKg(),
                d.rollingResistance(), d.dragCoefficient(), d.steeringDeadzone(), d.climbSpeed(),
                d.wheelRadius(), d.wheelbase(), d.trackWidth(), d.maxPitchDeg(), d.maxRollDeg(),
                wheels, d.bodyLength(), d.launchControlEnabled(), d.launchChargeSeconds(),
                d.launchSpeedRatio(), d.tireType(), d.tuningBounds(), d.drivetrain());
    }
}
