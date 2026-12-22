package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleInput;
import org.junit.jupiter.api.Test;

class GroundLooseSurfaceTest {
    private static GroundTerrainSample surface(float drag) {
        return new GroundTerrainSample(.6f, true, 64, 64, 64, 64, false, 1, 1, drag);
    }

    private static GroundPhysicsSolver moving(double speed) {
        return moving(speed, 0);
    }

    private static GroundPhysicsSolver moving(double forwardSpeed, double lateralSpeed) {
        var solver = new GroundPhysicsSolver(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET),
                0, 64, 0, 0);
        var s = solver.state();
        solver.restore(new VehiclePhysicsState(s.x(), s.y(), s.z(), lateralSpeed / 20, 0,
                forwardSpeed / 20,
                s.yaw(), s.pitch(), s.roll(), s.enginePower(), s.engineTarget(), s.engineRotation(),
                s.fuel(), s.maxFuel(), s.health(), s.maxHealth(), true, true, false,
                s.pressingX(), s.pressingY(), s.pressingZ()));
        return solver;
    }

    private static GroundPhysicsSolver airborne(double speed) {
        var solver = new GroundPhysicsSolver(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET),
                0, 80, 0, 0);
        var s = solver.state();
        solver.restore(new VehiclePhysicsState(s.x(), s.y(), s.z(), 0, 0, speed / 20,
                s.yaw(), s.pitch(), s.roll(), s.enginePower(), s.engineTarget(), s.engineRotation(),
                s.fuel(), s.maxFuel(), s.health(), s.maxHealth(), false, true, false,
                s.pressingX(), s.pressingY(), s.pressingZ()));
        return solver;
    }

    private static VehiclePhysicsInput frame(float throttle, float drag, boolean inLava) {
        return new VehiclePhysicsInput(new VehicleInput(0, throttle, 0f, 0f, false, false),
                true, false, inLava, 64, false, 0f, surface(drag), false, false, 0f);
    }

    private static float drive(double speed, float throttle, boolean drift, float drag, int ticks) {
        var solver = moving(speed);
        var sample = surface(drag);
        for (int i = 0; i < ticks; i++) {
            solver.step(new VehiclePhysicsInput(new VehicleInput(i, throttle, 0f, 0f, false, false),
                    true, false, false, 64, false, 0f, sample, false, drift, 0f));
        }
        return solver.groundState().forwardSpeedMps();
    }

    @Test
    void looseSurfaceSlowsBothDriversEvenUnderFullPower() {
        for (boolean drift : new boolean[]{false, true}) {
            float hard = drive(28, 1, drift, 0, 20);
            float gravel = drive(28, 1, drift, 1, 20);
            float sand = drive(28, 1, drift, 1.5f, 20);
            assertTrue(hard > gravel + 2 && gravel > sand && sand > 0);
            assertTrue(drive(0, 1, drift, 1.5f, 20) > 0);
        }
    }

    @Test
    void sameCoastingLossWithoutDriftRequestAndNoReverseKick() {
        assertEquals(drive(22, 0, true, 1, 10), drive(22, 0, false, 1, 10), 1e-5);
        assertTrue(drive(-8, 0, false, 1, 5) > drive(-8, 0, false, 0, 5));
        assertEquals(0, drive(-1, 0, false, 1, 100), 1e-5);
        assertEquals(0, drive(0, 0, true, 1.5f, 10), 1e-5);
    }

    @Test
    void twoWheelsApplyHalfTheLossAndOffroadTyresReduceIt() {
        double full = 1 - surface(1).speedScale(20, TireType.ROAD);
        assertEquals(full / 2, 1 - surface(.5f).speedScale(20, TireType.ROAD), 1e-9);
        assertEquals(full, 1 - surface(1).speedScale(20, TireType.DEFAULT), 1e-9);
        assertTrue(1 - surface(1).speedScale(20, TireType.OFFROAD) < full);
        assertTrue(1 - surface(1).speedScale(20, TireType.RACE) > full);
        assertTrue(80 * (1 - surface(1.5f).speedScale(80, TireType.ROAD)) <= .950001);
    }

    @Test
    void iceWaterAndLegacySamplesDoNotAddLooseResistance() {
        assertEquals(1, GroundTerrainSample.singlePoint(.98f, 64, false).speedScale(20, TireType.ROAD));
        assertEquals(1, GroundTerrainSample.singlePoint(.6f, 64, true, 1).speedScale(20, TireType.ROAD));
        assertEquals(0, new GroundTerrainSample(.6f, true, 64, 64, 64, 64, false, .2f, .2f).looseDrag());
        assertEquals(0, surface(Float.NaN).looseDrag());
        assertEquals(0, surface(-1).looseDrag());
    }

    @Test
    void looseSurfaceScalesLateralSpeedWithoutSignFlip() {
        var hard = moving(20, 8);
        var loose = moving(20, 8);
        hard.step(frame(0, 0, false));
        loose.step(frame(0, 1, false));
        float hardLateral = (float) (hard.vx() * 20);
        float looseLateral = (float) (loose.vx() * 20);
        assertTrue(hardLateral > 0);
        assertTrue(looseLateral < hardLateral - .05f);
        assertTrue(looseLateral > 0);
        assertTrue(loose.groundState().forwardSpeedMps() < hard.groundState().forwardSpeedMps());
    }

    @Test
    void airborneVehicleSkipsLooseResistance() {
        var hard = airborne(20);
        var loose = airborne(20);
        for (int i = 0; i < 10; i++) {
            hard.step(frame(0, 0, false));
            loose.step(frame(0, 1.5f, false));
        }
        assertFalse(hard.onGround());
        assertFalse(loose.onGround());
        assertEquals(hard.vx(), loose.vx(), 1e-12);
        assertEquals(hard.vz(), loose.vz(), 1e-12);
        assertEquals(hard.vy(), loose.vy(), 1e-12);
    }

    @Test
    void lavaVehicleSkipsLooseResistance() {
        var hard = moving(20);
        var loose = moving(20);
        for (int i = 0; i < 10; i++) {
            hard.step(frame(0, 0, true));
            loose.step(frame(0, 1.5f, true));
        }
        assertEquals(hard.vx(), loose.vx(), 1e-12);
        assertEquals(hard.vz(), loose.vz(), 1e-12);
    }
}
