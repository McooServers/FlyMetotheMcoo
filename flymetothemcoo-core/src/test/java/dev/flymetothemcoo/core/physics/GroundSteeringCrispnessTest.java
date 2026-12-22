package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleInput;
import org.junit.jupiter.api.Test;

/**
 * Crisp steering-rack contract (feedback batch: "steering feels mushy / slow to respond").
 *
 * <p>The solver must bite immediately on a fresh input at every profile, at a standstill and
 * while braking into a corner; the released wheel must recentre within a few ticks instead of
 * yawing on for 300-500 ms; and raising "steering ratio" must genuinely speed up the rack, not
 * only the steady-state yaw rate. The existing anti-snap reversal contract remains owned by
 * {@link GroundPhysicsSolverTest#normalReversalUnwindsBeforeTurningTheOtherWay()}.</p>
 */
class GroundSteeringCrispnessTest {
    private static final double GROUND_Y = 64.0;

    @Test
    void firstTickTurnInBiteIsUniformAcrossProfilesAndPedals() {
        for (GroundProfile profile : GroundProfile.values()) {
            GroundPhysicsConfig config = GroundPhysicsConfig.defaultsFor(profile);

            GroundPhysicsSolver moving = solver(config, 15.0);
            moving.step(input(1f, 1f, false, false));
            float movingFirst = moving.groundState().steeringWheelNorm();
            assertTrue(movingFirst >= 0.80f && movingFirst <= 0.95f,
                    profile + " first tick must bite most of the rack, got " + movingFirst);

            GroundPhysicsSolver standstill = solver(config, 0.0);
            standstill.step(input(0f, 1f, false, false));
            assertEquals(movingFirst, standstill.groundState().steeringWheelNorm(), 1.0E-5f,
                    profile + " must not lose the crisp curve at a standstill");

            GroundPhysicsSolver braking = solver(config, 15.0);
            braking.step(input(-1f, 1f, false, false));
            assertEquals(movingFirst, braking.groundState().steeringWheelNorm(), 1.0E-5f,
                    profile + " must stay crisp while braking into the corner");

            GroundPhysicsSolver footBrake = solver(config, 15.0);
            footBrake.step(input(0f, 1f, true, false));
            assertEquals(movingFirst, footBrake.groundState().steeringWheelNorm(), 1.0E-5f,
                    profile + " must stay crisp with the foot brake held");
        }
    }

    @Test
    void releasedWheelKeepsOneTickOfWeightThenCentresCleanly() {
        for (GroundProfile profile : GroundProfile.values()) {
            GroundPhysicsConfig config = GroundPhysicsConfig.defaultsFor(profile);
            GroundPhysicsSolver car = solver(config, 15.0);
            for (int tick = 0; tick < 10; tick++) {
                car.step(input(1f, 1f, false, false));
            }
            assertEquals(1f, car.groundState().steeringWheelNorm(), 1.0E-4f);

            float[] residual = new float[6];
            for (int tick = 1; tick <= 5; tick++) {
                car.step(input(1f, 0f, false, false));
                residual[tick] = Math.abs(car.groundState().steeringWheelNorm());
            }
            assertTrue(residual[1] >= 0.85f && residual[1] <= 0.95f,
                    profile + " must keep one tick of natural rack weight, got " + residual[1]);
            for (int tick = 2; tick <= 5; tick++) {
                assertTrue(residual[tick] < residual[tick - 1],
                        profile + " release must decay monotonically at tick " + tick);
            }
            assertTrue(residual[3] < 0.30f,
                    profile + " must shed 70% of the lock within three ticks, got " + residual[3]);
            assertTrue(residual[4] < 0.15f,
                    profile + " must be nearly centred within four ticks, got " + residual[4]);
            assertTrue(residual[5] < 0.08f,
                    profile + " must be centred within five ticks, got " + residual[5]);
        }
    }

    @Test
    void steeringRatioSharpensBothTurnInAndCountersteer() {
        GroundPhysicsConfig base = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        float steeringMax = base.tuningBounds().steeringMax();
        GroundPhysicsConfig agile = GroundTuningMath.apply(base, 0f, 0f, 0f, 0f, 1f);
        assertEquals(base.steeringSmoothing() * (1f + 0.70f * steeringMax),
                agile.steeringSmoothing(), 1.0E-5f,
                "+1 steering ratio must raise the rack follow rate by the full 70% gain");

        GroundPhysicsSolver slow = solver(base, 10.0);
        GroundPhysicsSolver quick = solver(agile, 10.0);
        slow.step(input(1f, 1f, false, false));
        quick.step(input(1f, 1f, false, false));
        assertTrue(quick.groundState().steeringWheelNorm()
                        > slow.groundState().steeringWheelNorm() + 0.05f,
                "agile tuning must visibly bite harder on tick 1: slow="
                        + slow.groundState().steeringWheelNorm() + " quick="
                        + quick.groundState().steeringWheelNorm());

        GroundPhysicsSolver slowReversal = solver(base, 10.0);
        GroundPhysicsSolver quickReversal = solver(agile, 10.0);
        for (int tick = 0; tick < 10; tick++) {
            slowReversal.step(input(1f, -1f, false, false));
            quickReversal.step(input(1f, -1f, false, false));
        }
        float slowBefore = slowReversal.groundState().steeringWheelNorm();
        float quickBefore = quickReversal.groundState().steeringWheelNorm();
        slowReversal.step(input(1f, 1f, false, false));
        quickReversal.step(input(1f, 1f, false, false));
        float slowStep = slowReversal.groundState().steeringWheelNorm() - slowBefore;
        float quickStep = quickReversal.groundState().steeringWheelNorm() - quickBefore;
        assertTrue(quickStep > slowStep + 0.08f,
                "countersteer must eat the tuned response: slow=" + slowStep + " quick=" + quickStep);

        GroundPhysicsConfig highway = GroundTuningMath.apply(base, 0f, 0f, 0f, 0f, -1f);
        assertEquals(base.steeringSmoothing()
                        * (1f + 0.70f * base.tuningBounds().steeringMin()),
                highway.steeringSmoothing(), 1.0E-5f,
                "-1 steering ratio must calm the rack by the same mapping");
        GroundPhysicsSolver calm = solver(highway, 10.0);
        calm.step(input(1f, 1f, false, false));
        assertTrue(calm.groundState().steeringWheelNorm()
                        < slow.groundState().steeringWheelNorm() - 0.20f,
                "highway tuning must visibly calm the rack: stock="
                        + slow.groundState().steeringWheelNorm() + " highway="
                        + calm.groundState().steeringWheelNorm());
    }

    private static GroundPhysicsSolver solver(GroundPhysicsConfig config, double speedMps) {
        GroundPhysicsSolver solver = new GroundPhysicsSolver(config, 0.0, GROUND_Y, 0.0, 0f);
        VehiclePhysicsState base = solver.state();
        solver.restore(new VehiclePhysicsState(base.x(), base.y(), base.z(), 0.0, 0.0,
                speedMps / 20.0, base.yaw(), base.pitch(), base.roll(), base.enginePower(),
                base.engineTarget(), base.engineRotation(), base.fuel(), base.maxFuel(),
                base.health(), base.maxHealth(), true, true, false, base.pressingX(),
                base.pressingY(), base.pressingZ()));
        return solver;
    }

    private static VehiclePhysicsInput input(float throttle, float steer, boolean brake,
                                             boolean handbrake) {
        return new VehiclePhysicsInput(new VehicleInput(0, throttle, steer, 0f, brake,
                handbrake), true, false, false, GROUND_Y, false, 0f, null, false, handbrake);
    }
}