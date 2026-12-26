package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleInput;
import org.junit.jupiter.api.Test;

/**
 * Stage 4 acceptance: explicit GRIP / DRIFT / SPIN handling modes, physical-intent driven drift
 * unification across DriftPayload / ControlGroundPayload frames, handbrake release continuity and
 * GRIP low-slip wheel-steering convergence.
 */
class GroundPhysicsStage4HandlingUnificationTest {
    private static final double GROUND_Y = 64.0;
    private static final GroundPhysicsConfig STREET =
            GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
    private static final GroundPhysicsConfig RACE =
            GroundPhysicsConfig.defaultsFor(GroundProfile.RACE);
    private static final GroundTerrainSample FLAT = GroundTerrainSample.fourWheel(0.6f,
            (float) GROUND_Y, (float) GROUND_Y, (float) GROUND_Y, (float) GROUND_Y, false);
    private static final GroundTerrainSample LOW_GRIP = new GroundTerrainSample(0.8f, true,
            (float) GROUND_Y, (float) GROUND_Y, (float) GROUND_Y, (float) GROUND_Y, false,
            0.4f, 0.4f);

    @Test
    void gripToDriftToGripUsesExplicitHandlingMode() {
        GroundPhysicsSolver car = solver(RACE, 20.0);
        car.step(frame(0, 0f, 0f, false, false, false, false, FLAT));
        assertEquals(GroundHandlingMode.GRIP, car.handlingMode(),
                "ordinary driving must stay in GRIP");

        for (int tick = 1; tick <= 12; tick++) {
            car.step(frame(tick, 0f, 0.45f, false, true, false, false, FLAT));
        }
        assertEquals(GroundHandlingMode.DRIFT, car.handlingMode(),
                "a physical handbrake pull on a ControlGroundPayload frame must enter DRIFT");
        assertTrue(Math.abs(car.groundState().driftAngleDeg()) > 2f,
                "DRIFT must build a real slip angle");

        boolean sawDriftRecovery = false;
        int exitTick = -1;
        for (int tick = 13; tick < 200; tick++) {
            car.step(frame(tick, 0f, 0f, false, false, false, false, FLAT));
            if (car.handlingMode() == GroundHandlingMode.DRIFT) sawDriftRecovery = true;
            if (car.handlingMode() == GroundHandlingMode.GRIP) {
                exitTick = tick;
                break;
            }
        }
        assertTrue(sawDriftRecovery, "releasing the handbrake must keep the DRIFT recovery stage");
        assertTrue(exitTick >= 13, "DRIFT must naturally settle back to GRIP");
        assertTrue(Math.abs(car.groundState().driftAngleDeg()) < 2.5f,
                "GRIP recovery must settle the slip angle");
    }

    @Test
    void gripToDriftToSpinToGripIsExplicitAndSurvivesTransportSwitch() {
        GroundPhysicsSolver car = solver(STREET, 20.0);
        car.setDriftSpinEnabled(true);
        assertEquals(GroundHandlingMode.GRIP, car.handlingMode());

        boolean sawDrift = false;
        boolean sawSpin = false;
        int spinTick = -1;
        for (int tick = 0; tick < 240 && !sawSpin; tick++) {
            boolean handbrake = tick >= 10;
            float steer = tick >= 5 ? -1f : 0f;
            car.step(frame(tick, 1f, steer, false, handbrake, true, false, FLAT));
            GroundHandlingMode mode = car.handlingMode();
            if (mode == GroundHandlingMode.DRIFT) sawDrift = true;
            if (mode == GroundHandlingMode.SPIN) {
                sawSpin = true;
                spinTick = tick;
            }
            assertTrue(mode == GroundHandlingMode.GRIP || mode == GroundHandlingMode.DRIFT
                    || mode == GroundHandlingMode.SPIN);
        }
        assertTrue(sawDrift, "DRIFT must precede SPIN");
        assertTrue(sawSpin, "the explicit SPIN mode must be reached");

        // Switch to a plain ControlGroundPayload frame (drift: true -> false) while spinning.
        // The transport flag must not reset the active SPIN state.
        car.step(frame(spinTick + 1, 0f, 0f, false, false, false, false, FLAT));
        assertEquals(GroundHandlingMode.SPIN, car.handlingMode(),
                "dropping the drift payload flag mid-spin must not jump out of SPIN");

        boolean returnedToDrift = false;
        boolean returnedToGrip = false;
        for (int tick = spinTick + 2; tick < spinTick + 900; tick++) {
            car.step(frame(tick, 0f, 0f, false, false, false, false, FLAT));
            GroundHandlingMode mode = car.handlingMode();
            if (mode == GroundHandlingMode.DRIFT) returnedToDrift = true;
            if (mode == GroundHandlingMode.GRIP) {
                returnedToGrip = true;
                break;
            }
            assertTrue(Double.isFinite(car.x()) && Double.isFinite(car.z())
                    && Float.isFinite(car.yaw()));
        }
        assertTrue(returnedToGrip, "SPIN must recover naturally back to GRIP");
        assertTrue(returnedToDrift, "SPIN recovery must pass through a smooth DRIFT stage");
        assertFalse(car.driftSpinning(), "recovered car must no longer be spinning");
    }

    @Test
    void handbrakeDriftIsIdenticalAcrossTransportChannelsAndReleaseDoesNotJump() {
        GroundPhysicsSolver payload = solver(RACE, 20.0);
        GroundPhysicsSolver plain = solver(RACE, 20.0);

        for (int tick = 0; tick < 15; tick++) {
            payload.step(frame(tick, 0f, 0.45f, false, true, true, false, LOW_GRIP));
            plain.step(frame(tick, 0f, 0.45f, false, true, false, false, LOW_GRIP));
            assertEquals(GroundHandlingMode.DRIFT, payload.handlingMode());
            assertEquals(GroundHandlingMode.DRIFT, plain.handlingMode());
            assertEquals(payload.x(), plain.x(), 1.0E-9, "x tick " + tick);
            assertEquals(payload.z(), plain.z(), 1.0E-9, "z tick " + tick);
            assertEquals(payload.yaw(), plain.yaw(), 1.0E-5f, "yaw tick " + tick);
            assertEquals(payload.groundState(), plain.groundState(), "telemetry tick " + tick);
        }
        double entryLateral = lateralSpeed(payload);
        float entryAngle = payload.groundState().driftAngleDeg();
        float entryYaw = payload.yaw();
        float entryForward = payload.groundState().forwardSpeedMps();
        assertTrue(Math.abs(entryLateral) > 4.0, "fixture must build a real slide: " + entryLateral);
        assertTrue(Math.abs(entryAngle) > 8f, "fixture must build a real slip angle: " + entryAngle);

        // Release the handbrake and switch the payload channel back to a plain drift=false frame.
        payload.step(frame(15, 0f, 0f, false, false, false, false, LOW_GRIP));
        plain.step(frame(15, 0f, 0f, false, false, false, false, LOW_GRIP));
        assertEquals(GroundHandlingMode.DRIFT, payload.handlingMode(),
                "released slide must remain in the DRIFT recovery stage");
        assertEquals(payload.x(), plain.x(), 1.0E-9);
        assertEquals(payload.z(), plain.z(), 1.0E-9);
        assertEquals(payload.yaw(), plain.yaw(), 1.0E-5f);
        assertEquals(payload.groundState(), plain.groundState());

        double firstLateral = lateralSpeed(payload);
        float firstAngle = payload.groundState().driftAngleDeg();
        float firstForward = payload.groundState().forwardSpeedMps();
        assertTrue(Math.abs(firstLateral) >= Math.abs(entryLateral) * 0.75,
                "transport switch erased lateral inertia: " + entryLateral + " -> " + firstLateral);
        assertTrue(Math.abs(firstAngle) >= Math.abs(entryAngle) * 0.70,
                "transport switch snapped the slip angle: " + entryAngle + " -> " + firstAngle);
        assertTrue(Math.abs(firstForward - entryForward) < 1.5f,
                "transport switch caused a speed jump: " + entryForward + " -> " + firstForward);
        float firstYawDelta = Math.abs(wrapDegrees(payload.yaw() - entryYaw));
        assertTrue(firstYawDelta < 8f, "transport switch caused a yaw jump: " + firstYawDelta);

        double previousLateral = firstLateral;
        for (int tick = 16; tick < 40; tick++) {
            payload.step(frame(tick, 0f, 0f, false, false, false, false, LOW_GRIP));
            plain.step(frame(tick, 0f, 0f, false, false, false, false, LOW_GRIP));
            assertEquals(payload.groundState(), plain.groundState(), "post-release tick " + tick);
            double now = lateralSpeed(payload);
            assertTrue(Math.abs(now - previousLateral) < 1.5,
                    "recovery stepped abruptly at tick " + tick + ": " + previousLateral + " -> "
                            + now);
            previousLateral = now;
        }
    }

    @Test
    void gripWheelSteeringModesStayLowSlipWithoutModeSeam() {
        GroundPhysicsSolver normal = solver(RACE, 15.0);
        GroundPhysicsSolver rolling = solver(RACE, 15.0);
        for (int tick = 0; tick < 12; tick++) {
            normal.step(frame(tick, 0.7f, 0.5f, false, false, false, false, FLAT));
            rolling.step(frame(tick, 0.7f, 0.5f, false, false, false, true, FLAT));
            assertEquals(GroundHandlingMode.GRIP, normal.handlingMode());
            assertEquals(GroundHandlingMode.GRIP, rolling.handlingMode());
        }
        assertTrue(Math.abs(normal.groundState().driftAngleDeg()) < 8f,
                "normal GRIP steering must stay low-slip: " + normal.groundState().driftAngleDeg());
        assertTrue(Math.abs(rolling.groundState().driftAngleDeg()) < 2.5f,
                "Ackermann GRIP steering must stay low-slip: "
                        + rolling.groundState().driftAngleDeg());
        assertEquals(28.0f * rolling.groundState().steeringWheelNorm(),
                normal.groundState().wheelSteerDeg(), 0.05f,
                "normal GRIP uses the 28-degree visual lock");
        assertEquals(40.0f * rolling.groundState().steeringWheelNorm(),
                rolling.groundState().wheelSteerDeg(), 0.05f,
                "wheelSteering GRIP uses the 40-degree Ackermann lock");

        // Switching wheelSteering on mid-corner is a low-slip seam, never a handling mode change.
        GroundPhysicsSolver switched = solver(RACE, 15.0);
        for (int tick = 0; tick < 10; tick++) {
            switched.step(frame(tick, 0.7f, 0.5f, false, false, false, false, FLAT));
        }
        float yawBefore = switched.yaw();
        float forwardBefore = switched.groundState().forwardSpeedMps();
        switched.step(frame(10, 0.7f, 0.5f, false, false, false, true, FLAT));
        float yawStep = Math.abs(wrapDegrees(switched.yaw() - yawBefore));
        assertEquals(GroundHandlingMode.GRIP, switched.handlingMode());
        assertTrue(yawStep < 4f, "wheelSteering switch caused a yaw seam: " + yawStep);
        assertTrue(Math.abs(switched.groundState().driftAngleDeg()) < 8f,
                "wheelSteering switch must stay low-slip");
        assertTrue(Math.abs(switched.groundState().forwardSpeedMps() - forwardBefore) < 1.0f,
                "wheelSteering switch must not jump speed");

        // A drift flag at rest cannot hijack wheelMode while the car remains in GRIP.
        GroundPhysicsSolver parked = solver(RACE, 0.0);
        for (int tick = 0; tick < 8; tick++) {
            parked.step(frame(tick, 0f, 0.6f, false, false, true, false, FLAT));
        }
        assertEquals(GroundHandlingMode.GRIP, parked.handlingMode());
        assertEquals(28.0f * parked.groundState().steeringWheelNorm(),
                parked.groundState().wheelSteerDeg(), 0.05f,
                "drift flag must not force the 40-degree wheel mode at rest in GRIP");
    }

    private static GroundPhysicsSolver solver(GroundPhysicsConfig config, double speedMps) {
        GroundPhysicsSolver solver = new GroundPhysicsSolver(config, 0.0, GROUND_Y, 0.0, 0f);
        if (speedMps > 0) {
            VehiclePhysicsState base = solver.state();
            solver.restore(new VehiclePhysicsState(base.x(), base.y(), base.z(), 0.0, 0.0,
                    speedMps / 20.0, base.yaw(), base.pitch(), base.roll(), base.enginePower(),
                    base.engineTarget(), base.engineRotation(), base.fuel(), base.maxFuel(),
                    base.health(), base.maxHealth(), true, true, false, base.pressingX(),
                    base.pressingY(), base.pressingZ()));
        }
        return solver;
    }

    private static VehiclePhysicsInput frame(int tick, float throttle, float steer, boolean brake,
                                             boolean handbrake, boolean drift,
                                             boolean wheelSteering,
                                             GroundTerrainSample sample) {
        return new VehiclePhysicsInput(
                new VehicleInput(tick, throttle, steer, 0f, brake, handbrake), true,
                false, false, sample.averageHeight(), false, 0f, sample, wheelSteering, drift, 0f);
    }

    private static double lateralSpeed(GroundPhysicsSolver car) {
        double yaw = Math.toRadians(car.yaw());
        return (car.vx() * Math.cos(yaw) + car.vz() * Math.sin(yaw)) * 20.0;
    }

    private static float wrapDegrees(float value) {
        float wrapped = value % 360f;
        if (wrapped >= 180f) wrapped -= 360f;
        if (wrapped < -180f) wrapped += 360f;
        return wrapped;
    }
}
