package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleInput;
import org.junit.jupiter.api.Test;

/**
 * Releasing the handbrake must never snap a sliding car back onto its nose.
 *
 * <p>The regression is measurable: the old solver reset the dynamic axle model the moment the
 * drift channel stopped, which either zeroed the lateral speed in one tick (wheel steering) or
 * scrubbed 98% of it in three ticks (grip decay). These tests drive the real solver in both
 * steering modes and assert the slide is carried, can stay linked under throttle, and only exits
 * once the axle model has naturally unwound.</p>
 */
class GroundPhysicsSolverDriftReleaseTest {
    private static final double GROUND_Y = 64.0;
    private static final float ENTRY_STEER = 0.45f;
    /** Low-grip asphalt: a deliberate slide, but not the parking-lot ice of the brake probe. */
    private static final GroundTerrainSample SAMPLE = new GroundTerrainSample(0.8f, true,
            (float) GROUND_Y, (float) GROUND_Y, (float) GROUND_Y, (float) GROUND_Y, false,
            .4f, .4f);
    /** Ordinary full-grip ground for the no-regression driving checks. */
    private static final GroundTerrainSample NORMAL_SAMPLE = new GroundTerrainSample(0.6f, true,
            (float) GROUND_Y, (float) GROUND_Y, (float) GROUND_Y, (float) GROUND_Y, false,
            1f, 1f);

    @Test
    void releasingTheHandbrakeKeepsSidewaysInertiaInBothSteeringModes() {
        for (boolean wheelSteering : new boolean[]{false, true}) {
            String mode = "wheelSteering=" + wheelSteering;
            GroundPhysicsSolver car = driftingCar(wheelSteering);
            double entryLateral = lateralSpeed(car);
            float entryAngle = car.groundState().driftAngleDeg();
            assertTrue(Math.abs(entryLateral) > 5.0,
                    mode + " must enter the test with a real slide, got " + entryLateral);
            assertTrue(Math.abs(entryAngle) > 10f,
                    mode + " must enter with a real slip angle, got " + entryAngle);
            assertTrue(car.driftCarryoverActive(), mode + " must carry the slide");

            // Tick 1 after Shift is released: still holding W, rack already centered.
            car.step(frame(15, 1f, 0f, false, false, false, wheelSteering));
            double firstLateral = lateralSpeed(car);
            assertTrue(Math.abs(firstLateral) >= Math.abs(entryLateral) * .75,
                    mode + " lost the lateral inertia in one tick: " + entryLateral
                            + " -> " + firstLateral);
            assertTrue(Math.abs(car.groundState().driftAngleDeg())
                            >= Math.abs(entryAngle) * .70,
                    mode + " snapped the velocity vector onto the nose: " + entryAngle
                            + " -> " + car.groundState().driftAngleDeg());

            // Tick 5 after release must still be a visible, real slide.
            for (int tick = 16; tick <= 19; tick++) {
                car.step(frame(tick, 1f, 0f, false, false, false, wheelSteering));
            }
            double fifthLateral = lateralSpeed(car);
            assertTrue(Math.abs(fifthLateral) >= Math.abs(entryLateral) * .60,
                    mode + " scrubbed the slide away within five ticks: " + entryLateral
                            + " -> " + fifthLateral);
            assertTrue(Math.abs(car.groundState().driftAngleDeg()) > 10f,
                    mode + " lost the slip angle within five ticks: "
                            + car.groundState().driftAngleDeg());

            // The natural grip recovery must unwind the slide and release the carryover window.
            double previous = fifthLateral;
            double maxJump = Math.abs(firstLateral - entryLateral);
            int exitTick = -1;
            for (int tick = 20; tick < 60; tick++) {
                car.step(frame(tick, 1f, 0f, false, false, false, wheelSteering));
                double now = lateralSpeed(car);
                maxJump = Math.max(maxJump, Math.abs(now - previous));
                previous = now;
                if (!car.driftCarryoverActive()) {
                    exitTick = tick - 14;
                    break;
                }
            }
            assertTrue(exitTick >= 20 && exitTick <= 35,
                    mode + " must release the carryover after a smooth 20-35 tick unwind, got "
                            + exitTick);
            assertTrue(maxJump < 1.5,
                    mode + " snapped the lateral velocity during the unwind: " + maxJump);
            assertTrue(Math.abs(previous) <= .5,
                    mode + " exited with residual lateral speed " + previous);
            assertTrue(Math.abs(car.groundState().driftAngleDeg()) < 2.5f,
                    mode + " exited with a stale slip angle "
                            + car.groundState().driftAngleDeg());
        }
    }

    @Test
    void releasingOnlyTheHandbrakeHoldsALinkedDriftUnderThrottle() {
        for (boolean wheelSteering : new boolean[]{false, true}) {
            String mode = "wheelSteering=" + wheelSteering;
            GroundPhysicsSolver car = driftingCar(wheelSteering);
            for (int tick = 15; tick < 30; tick++) {
                car.step(frame(tick, 1f, ENTRY_STEER, false, false, false, wheelSteering));
            }
            assertTrue(car.driftCarryoverActive(),
                    mode + " dropped the linked drift as soon as Shift was released");
            assertTrue(Math.abs(car.groundState().driftAngleDeg()) > 15f,
                    mode + " straightened the car within 15 ticks instead of carrying the arc: "
                            + car.groundState().driftAngleDeg());
            assertTrue(car.groundState().forwardSpeedMps() > 10f,
                    mode + " lost the linked-drift momentum: "
                            + car.groundState().forwardSpeedMps());
        }
    }

    @Test
    void footBrakeDuringACarryoverSlideSlowsItWithoutSnappingStraight() {
        for (boolean wheelSteering : new boolean[]{false, true}) {
            String mode = "wheelSteering=" + wheelSteering;
            GroundPhysicsSolver car = driftingCar(wheelSteering);
            double entryLateral = lateralSpeed(car);

            car.step(frame(15, 0f, 0f, true, false, false, wheelSteering));
            assertTrue(Math.abs(lateralSpeed(car)) >= Math.abs(entryLateral) * .75,
                    mode + " erased the slide on the first Space tick: " + entryLateral
                            + " -> " + lateralSpeed(car));
            assertTrue(car.driftCarryoverActive(),
                    mode + " dropped the carryover when the foot brake was pressed");

            float exitSpeed = Float.NaN;
            for (int tick = 16; tick < 80; tick++) {
                car.step(frame(tick, 0f, 0f, true, false, false, wheelSteering));
                if (!car.driftCarryoverActive()) {
                    exitSpeed = car.groundState().forwardSpeedMps();
                    break;
                }
            }
            assertFalse(car.driftCarryoverActive(),
                    mode + " never released the carryover under the foot brake");
            assertTrue(exitSpeed < 3.0f,
                    mode + " released the braking carryover at road speed " + exitSpeed);
            // Keep the brake held after the carryover ends: the car must still park normally.
            for (int tick = 80; tick < 120; tick++) {
                car.step(frame(tick, 0f, 0f, true, false, false, wheelSteering));
            }
            assertEquals(0f, car.groundState().forwardSpeedMps(), .05f,
                    mode + " must still stop under a held Space brake");
        }
    }

    @Test
    void ordinaryTurningNeverEntersTheCarryoverWindow() {
        for (boolean wheelSteering : new boolean[]{false, true}) {
            String mode = "wheelSteering=" + wheelSteering;
            GroundPhysicsSolver car = solver(15.0);
            for (int tick = 0; tick < 20; tick++) {
                car.step(plainFrame(tick, 1f, 0f, wheelSteering));
                assertFalse(car.driftCarryoverActive(),
                        mode + " entered the carryover while driving straight");
            }
            assertEquals(0f, lateralSpeed(car), 1.0E-4,
                    mode + " invented lateral speed while driving straight");

            for (int tick = 20; tick < 50; tick++) {
                car.step(plainFrame(tick, 1f, .6f, wheelSteering));
                assertFalse(car.driftCarryoverActive(),
                        mode + " entered the carryover without any handbrake input");
            }
            assertTrue(Math.abs(car.groundState().driftAngleDeg()) < 15f,
                    mode + " ordinary cornering became a drift: "
                            + car.groundState().driftAngleDeg());

            for (int tick = 50; tick < 75; tick++) {
                car.step(plainFrame(tick, 1f, 0f, wheelSteering));
                assertFalse(car.driftCarryoverActive(),
                        mode + " entered the carryover while straightening out normally");
            }
            assertTrue(Math.abs(car.groundState().driftAngleDeg()) < 1f,
                    mode + " normal grip recovery did not settle the slip angle: "
                            + car.groundState().driftAngleDeg());
        }
    }

    @Test
    void hardResetAndCollisionCleanupDropTheCarryoverWindow() {
        GroundPhysicsSolver restored = driftingCar(false);
        assertTrue(restored.driftCarryoverActive());
        restored.restore(restored.state());
        assertFalse(restored.driftCarryoverActive(),
                "restore() must clear the carryover with the axle model");

        GroundPhysicsSolver yawClipped = driftingCar(true);
        assertTrue(yawClipped.driftCarryoverActive());
        yawClipped.setYaw(yawClipped.yaw() + 5f);
        assertFalse(yawClipped.driftCarryoverActive(),
                "a collision-clipped yaw must clear the carryover");

        GroundPhysicsSolver hitWall = driftingCar(false);
        assertTrue(hitWall.driftCarryoverActive());
        hitWall.resolveCollision(hitWall.x(), hitWall.y(), hitWall.z(), .4, 1, .4, true);
        assertFalse(hitWall.driftCarryoverActive(),
                "a damped collision must clear the carryover");
    }

    private static GroundPhysicsSolver driftingCar(boolean wheelSteering) {
        GroundPhysicsSolver car = solver(20.0);
        for (int tick = 0; tick < 15; tick++) {
            car.step(frame(tick, 1f, ENTRY_STEER, false, true, true, wheelSteering));
        }
        return car;
    }

    private static GroundPhysicsSolver solver(double speedMps) {
        GroundPhysicsSolver solver = new GroundPhysicsSolver(
                GroundPhysicsConfig.defaultsFor(GroundProfile.RACE), 0.0, GROUND_Y, 0.0, 0f);
        VehiclePhysicsState base = solver.state();
        solver.restore(new VehiclePhysicsState(base.x(), base.y(), base.z(), 0.0, 0.0,
                speedMps / 20.0, base.yaw(), base.pitch(), base.roll(), base.enginePower(),
                base.engineTarget(), base.engineRotation(), base.fuel(), base.maxFuel(),
                base.health(), base.maxHealth(), true, true, false, base.pressingX(),
                base.pressingY(), base.pressingZ()));
        return solver;
    }

    private static VehiclePhysicsInput frame(int tick, float throttle, float steer, boolean brake,
                                             boolean handbrake, boolean drift,
                                             boolean wheelSteering) {
        return new VehiclePhysicsInput(
                new VehicleInput(tick, throttle, steer, 0f, brake, handbrake), true,
                false, false, GROUND_Y, false, 0f, SAMPLE, wheelSteering, drift, 0f);
    }

    private static VehiclePhysicsInput plainFrame(int tick, float throttle, float steer,
                                                  boolean wheelSteering) {
        return new VehiclePhysicsInput(
                new VehicleInput(tick, throttle, steer, 0f, false), true,
                false, false, GROUND_Y, false, 0f, NORMAL_SAMPLE, wheelSteering, false, 0f);
    }

    private static double lateralSpeed(GroundPhysicsSolver car) {
        double yaw = Math.toRadians(car.yaw());
        return (car.vx() * Math.cos(yaw) + car.vz() * Math.sin(yaw)) * 20.0;
    }
}