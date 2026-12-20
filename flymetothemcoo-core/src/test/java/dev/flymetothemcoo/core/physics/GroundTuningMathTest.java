package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Zero-sum tuning projection, pack bounds and live suspension retuning (Phase 7B foundation). */
class GroundTuningMathTest {

    @Test
    void stockReturnsBaseInstanceWithoutAllocation() {
        for (GroundProfile profile : GroundProfile.values()) {
            GroundPhysicsConfig base = GroundPhysicsConfig.defaultsFor(profile);
            assertSame(base, GroundTuningMath.apply(base, 0f, 0f, 0f, 0f, 0f));
            assertSame(base, GroundTuningMath.apply(base, Float.NaN, Float.POSITIVE_INFINITY,
                    Float.NEGATIVE_INFINITY, 0f, 0f));
            assertSame(base, GroundTuningMath.apply(base, GroundTuningBounds.LOCKED,
                    0f, 0f, 0f, 0f, 0f));
        }
    }

    @Test
    void everyAxisEnforcesZeroSumTradeOffAcrossAllProfiles() {
        for (GroundProfile profile : GroundProfile.values()) {
            GroundPhysicsConfig base = GroundPhysicsConfig.defaultsFor(profile);

            // Short gears: higher accel, lower top speed; tall gears: inverse.
            GroundPhysicsConfig shortGear = GroundTuningMath.apply(base, -1f, 0f, 0f, 0f, 0f);
            GroundPhysicsConfig tallGear = GroundTuningMath.apply(base, 1f, 0f, 0f, 0f, 0f);
            assertTrue(shortGear.acceleration() > base.acceleration()
                    && shortGear.maxForwardSpeed() < base.maxForwardSpeed());
            assertTrue(tallGear.maxForwardSpeed() > base.maxForwardSpeed()
                    && tallGear.acceleration() < base.acceleration());

            // Drift balance: lower end raises grip & lowers yaw gain; upper end reverses it.
            GroundPhysicsConfig gripEnd = GroundTuningMath.apply(base, 0f, -1f, 0f, 0f, 0f);
            GroundPhysicsConfig driftEnd = GroundTuningMath.apply(base, 0f, 1f, 0f, 0f, 0f);
            assertTrue(gripEnd.grip() >= driftEnd.grip()
                    && gripEnd.driftGrip() >= driftEnd.driftGrip()
                    && gripEnd.driftYawGain() < driftEnd.driftYawGain());

            // Brake bias: lower end raises foot brake & softens handbrake; upper end reverses it.
            GroundPhysicsConfig stableBrake = GroundTuningMath.apply(base, 0f, 0f, -1f, 0f, 0f);
            GroundPhysicsConfig sharpHand = GroundTuningMath.apply(base, 0f, 0f, 1f, 0f, 0f);
            assertTrue(stableBrake.braking() > sharpHand.braking()
                    && stableBrake.handbrakeDecel() <= sharpHand.handbrakeDecel());

            // Suspension: lower end softens springs & raises roll; upper end tightens & flattens.
            GroundPhysicsConfig soft = GroundTuningMath.apply(base, 0f, 0f, 0f, -1f, 0f);
            GroundPhysicsConfig stiff = GroundTuningMath.apply(base, 0f, 0f, 0f, 1f, 0f);
            assertTrue(soft.suspensionStiffness() < stiff.suspensionStiffness()
                    && soft.suspensionDamping() < stiff.suspensionDamping()
                    && soft.bodyRollFactor() > stiff.bodyRollFactor()
                    && soft.bodyPitchFactor() > stiff.bodyPitchFactor());

            // Steering ratio: lower end calms high-speed steering; upper end sharpens response.
            GroundPhysicsConfig highway = GroundTuningMath.apply(base, 0f, 0f, 0f, 0f, -1f);
            GroundPhysicsConfig agile = GroundTuningMath.apply(base, 0f, 0f, 0f, 0f, 1f);
            assertTrue(highway.turnRateMax() < agile.turnRateMax()
                    && highway.turnRateHighSpeedFactor() > agile.turnRateHighSpeedFactor()
                    && highway.steeringSmoothing() < agile.steeringSmoothing());
        }
    }

    @Test
    void customBoundsClampAsymmetricRangesAndLockedDisablesTuning() {
        GroundTuningBounds asymmetric = new GroundTuningBounds(
                -0.20f, 0.60f,
                -0.10f, 0.30f,
                -0.40f, 0.40f,
                -0.60f, 0.60f,
                -0.50f, 0.50f);
        GroundPhysicsConfig base = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);

        // The extreme request collapses onto the authored asymmetric limit.
        GroundPhysicsConfig maxGear = GroundTuningMath.apply(base, asymmetric, 1f, 0f, 0f, 0f, 0f);
        GroundPhysicsConfig directMaxGear = GroundTuningMath.apply(base, asymmetric, 0.60f, 0f, 0f, 0f, 0f);
        assertEquals(directMaxGear, maxGear);

        GroundPhysicsConfig minDrift = GroundTuningMath.apply(base, asymmetric, 0f, -1f, 0f, 0f, 0f);
        GroundPhysicsConfig directMinDrift = GroundTuningMath.apply(base, asymmetric, 0f, -0.10f, 0f, 0f, 0f);
        assertEquals(directMinDrift, minDrift);

        // LOCKED clamps every axis to zero and returns the original base instance.
        assertSame(base, GroundTuningMath.apply(base, GroundTuningBounds.LOCKED,
                1f, -1f, 1f, -1f, 1f));

        // A null explicit bounds falls back to the config's own bounds.
        assertEquals(GroundTuningMath.apply(base, 0.4f, 0f, 0f, 0f, 0f),
                GroundTuningMath.apply(base, null, 0.4f, 0f, 0f, 0f, 0f));
    }

    @Test
    void boundsRejectNonFiniteAndOutOfRangeAxes() {
        assertThrows(IllegalArgumentException.class,
                () -> new GroundTuningBounds(0.5f, -0.5f,
                        0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f));
        assertThrows(IllegalArgumentException.class,
                () -> new GroundTuningBounds(-1.2f, 1f,
                        0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f));
        assertThrows(IllegalArgumentException.class,
                () -> new GroundTuningBounds(0f, 1.2f,
                        0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f));
        assertThrows(IllegalArgumentException.class,
                () -> new GroundTuningBounds(Float.NaN, 1f,
                        0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f));
        assertThrows(IllegalArgumentException.class,
                () -> new GroundTuningBounds(-1f, 1f,
                        0f, 0f, 0f, 0f, 0f, 0f, 0.5f, Float.POSITIVE_INFINITY));
        assertEquals(GroundTuningBounds.FULL, GroundTuningBounds.defaultsFor(null));
    }

    @Test
    void extremeBaselinesNeverThrowForAnyAxisCombination() {
        float[] values = {-1f, 0f, 1f};
        for (GroundPhysicsConfig base : List.of(extremeBaseline(false), extremeBaseline(true))) {
            for (float gear : values) {
                for (float drift : values) {
                    for (float brake : values) {
                        for (float suspension : values) {
                            for (float steering : values) {
                                GroundPhysicsConfig tuned = assertDoesNotThrow(
                                        () -> GroundTuningMath.apply(base, gear, drift, brake,
                                                suspension, steering),
                                        "valid baseline + legal tuning must never throw");
                                assertTrue(Float.isFinite(tuned.maxForwardSpeed())
                                                && Float.isFinite(tuned.grip())
                                                && Float.isFinite(tuned.driftGrip())
                                                && Float.isFinite(tuned.turnRateMax()),
                                        "tuned config must stay finite");
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    void reconfigureUpdatesSpringsWithoutResettingTravelOrAttitude() {
        GroundPhysicsConfig soft = suspensionConfig(0.05f, 0.05f);
        GroundSuspensionDynamics dynamics = new GroundSuspensionDynamics(soft);
        double[] heights = {1.2, 1.2, 1.2, 1.2};
        for (int tick = 0; tick < 20; tick++) {
            dynamics.updateWheels(heights, 1.0, soft.wheelPositions());
        }
        double beforeTravel = dynamics.offset(0);
        assertTrue(beforeTravel > 0.001, "soft springs should have moved toward the target");

        dynamics.updateAttitude(10.0, 5.0, 32f, 26f);
        float beforePitch = dynamics.pitchDeg();
        float beforeRoll = dynamics.rollDeg();

        GroundPhysicsConfig stiff = suspensionConfig(1f, 1f);
        dynamics.reconfigure(stiff);
        assertEquals(beforeTravel, dynamics.offset(0), 0.0,
                "reconfigure must not reset current spring travel");
        assertEquals(beforePitch, dynamics.pitchDeg(), 0.0);
        assertEquals(beforeRoll, dynamics.rollDeg(), 0.0);

        dynamics.reconfigure(null);
        assertEquals(beforeTravel, dynamics.offset(0), 0.0,
                "a null reconfigure request must be ignored");
    }

    private static GroundPhysicsConfig suspensionConfig(float stiffness, float damping) {
        return new GroundPhysicsConfig(GroundProfile.STREET, 0.5f, 28f, 8f, 7.5f, 14f, 1.6f,
                11f, 90f, 0.55f, 0.35f, 0.9f, 0.52f, 1.25f, 0.85f, 0.5f, stiffness, damping,
                0.45f, 0.55f, 1300f, 0.018f, 0.42f, 0.03f, 0.28f, 0.45f, 2.6f, 1.5f, 32f, 26f,
                wheels(), 0f, true, 1.5f, 0.38f);
    }

    private static GroundPhysicsConfig extremeBaseline(boolean maximum) {
        return new GroundPhysicsConfig(GroundProfile.STREET,
                maximum ? 1.5f : 0f,
                maximum ? 80f : 1f,
                maximum ? 40f : 0f,
                maximum ? 40f : 0.5f,
                maximum ? 60f : 0.5f,
                maximum ? 20f : 0f,
                maximum ? 60f : 0f,
                maximum ? 360f : 5f,
                maximum ? 0.95f : 0f,
                maximum ? 1f : 0.01f,
                maximum ? 1f : 0.05f,
                maximum ? 1f : 0.05f,
                maximum ? 3f : 0.5f,
                maximum ? 1.5f : 0f,
                maximum ? 1f : 0f,
                maximum ? 1f : 0.05f,
                maximum ? 1f : 0.05f,
                maximum ? 2f : 0f,
                maximum ? 2f : 0f,
                maximum ? 10000f : 100f,
                maximum ? 0.2f : 0f,
                maximum ? 2f : 0f,
                maximum ? 0.5f : 0f,
                maximum ? 1f : 0.02f,
                maximum ? 2f : 0.1f,
                maximum ? 10f : 0.5f,
                maximum ? 10f : 0.5f,
                maximum ? 89f : 1f,
                maximum ? 89f : 1f,
                wheels(),
                maximum ? 16f : 0f,
                true,
                maximum ? 5f : 0.3f,
                maximum ? 0.7f : 0f);
    }

    private static List<GroundPhysicsConfig.WheelPosition> wheels() {
        return List.of(
                new GroundPhysicsConfig.WheelPosition(-0.75f, 0f, 1.3f),
                new GroundPhysicsConfig.WheelPosition(0.75f, 0f, 1.3f),
                new GroundPhysicsConfig.WheelPosition(-0.75f, 0f, -1.3f),
                new GroundPhysicsConfig.WheelPosition(0.75f, 0f, -1.3f));
    }
}
