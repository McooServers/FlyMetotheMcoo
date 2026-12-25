package dev.flymetothemcoo.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.ia.AfterburnerConfig;
import dev.flymetothemcoo.core.ia.VehicleProperties;
import dev.flymetothemcoo.core.physics.AirPhysicsSolver;
import dev.flymetothemcoo.core.physics.VehiclePhysicsInput;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SpaceshipPhysicsTest {
    private static final double GROUND = 64;

    @Test
    void coastPreservesWorldMotionWhileTurningAndReleasesToPackBraking() {
        var ship = solver(false,100);
        step(ship,40,nativeInput(1,0,0),false);
        var drive = VehicleInput.spaceship(0,0,0,0,0,1);
        step(ship,30,drive,false);
        double vz = ship.vz();
        assertTrue(vz > 1);
        var coast = VehicleInput.spaceship(1,0,1,0,0,0).retainShipFlight().coastSpaceship().clamped();
        assertTrue(coast.shipCoast() && coast.brake());
        assertFalse(drive.coastSpaceship().shipCoast());
        assertFalse(coast.holdAxes().shipCoast());
        step(ship,90,coast,false);
        assertEquals(vz,ship.vz(),1e-5);
        assertEquals(0,ship.vx(),1e-5);
        step(ship,1,drive,false);
        assertTrue(ship.vz() > 0 && ship.vz() < vz);
        step(ship,50,drive,false);
        assertTrue(ship.vz() < 0);
    }

    @Test
    void liftFollowsRoofAndDescentFollowsBelly() {
        for (int sign : new int[]{1,-1}) {
            var ship = solver(false,100,Map.of("rollFactor",30f));
            step(ship,160,nativeInput(1,0,0),false);
            var bank = VehicleInput.spaceship(0,0,0,0,1,0);
            var lift = VehicleInput.spaceship(0,sign,0,0,0,0);
            step(ship,30,bank,false);
            step(ship,30,lift,false);
            assertEquals(-8*sign,ship.vx()*20,.02);
            assertEquals(0,ship.vy(),1e-5);
            step(ship,30,bank,false);
            step(ship,30,lift,false);
            assertEquals(-8*sign,ship.vy()*20,.02);
            assertEquals(0,ship.vx(),1e-5);
            var nose = solver(false,100);
            step(nose,80,nativeInput(1,0,0),false);
            step(nose,45,VehicleInput.spaceship(0,0,0,-1,0,0),false);
            step(nose,30,lift,false);
            assertEquals(-8*sign,nose.vz()*20,.02);
            assertEquals(0,nose.vy(),1e-5);
        }
    }

    @Test
    void coastDoesNotRestoreVelocityAfterCollision() {
        var ship = solver(false,100);
        step(ship,40,nativeInput(1,0,0),false);
        step(ship,30,VehicleInput.spaceship(0,0,0,0,0,1),false);
        var coast = VehicleInput.spaceship(1,0,0,0,0,0).retainShipFlight().coastSpaceship();
        step(ship,1,coast,false);
        assertTrue(ship.vz() > 1);
        ship.resolveCollision(ship.x(),ship.y(),ship.z(),1,1,0,false);
        step(ship,10,coast,false);
        assertEquals(0,ship.vz(),.001);
    }

    @Test
    void wallCutsDriveWithoutLanding() {
        for (int sign : new int[]{1,-1}) {
            var ship = solver(false,100);
            step(ship,40,nativeInput(1,0,0),false);
            var drive = VehicleInput.spaceship(0,0,0,0,0,sign).retainShipFlight();
            step(ship,30,drive,true);
            ship.resolveCollision(ship.x(),ship.y(),ship.z(),1,0,1,false);
            assertEquals(0,ship.consumeShipThrottleCut());
            ship.resolveCollision(ship.x(),ship.y(),ship.z(),1,1,0,false);
            assertEquals(sign,ship.consumeShipThrottleCut());
            assertEquals(0,ship.consumeShipThrottleCut());
            step(ship,10,drive,true);
            assertFalse(ship.onGround());
            assertFalse(ship.afterburnerActive());
            assertEquals(0f,ship.pressingZ());
            assertEquals(0,ship.vz(),.001);
            step(ship,5,VehicleInput.spaceship(0,0,0,0,0,-sign),false);
            assertTrue(ship.vz()*sign < 0);
        }
    }

    @Test
    void throttleTelemetryIgnoresLiftAndCoasting() {
        var ship = solver(false,100);
        step(ship,50,nativeInput(1,0,0),false);
        assertEquals(0f,ship.pressingZ());
        step(ship,40,VehicleInput.spaceship(0,0,0,0,0,.5f),false);
        assertEquals(.5f,ship.pressingZ());
        step(ship,1,VehicleInput.spaceship(0,0,0,0,0,0),false);
        assertTrue(ship.vz()>0);
        assertEquals(0f,ship.pressingZ());
    }

    @Test
    void noseDownContactRetainsFlightUntilLanding() {
        var ship = solver(false,100);
        step(ship,40,nativeInput(1,0,0),false);
        step(ship,15,VehicleInput.spaceship(0,0,0,1,0,1).retainShipFlight(),false);
        var skim = VehicleInput.spaceship(0,0,0,0,0,1).retainShipFlight();
        step(ship,80,skim,false);
        assertEquals(GROUND,ship.y(),.001);
        assertFalse(ship.onGround());
        assertTrue(ship.pitch()>20 && ship.vz()>.1);
        ship.resolveCollision(ship.x(),GROUND,ship.z(),1,0,1,true);
        assertFalse(ship.onGround());
        assertTrue(ship.vz()>.1);
        step(ship,15,VehicleInput.spaceship(0,0,0,-1,0,0).retainShipFlight(),false);
        assertEquals(0,ship.pitch(),.1);
        step(ship,30,VehicleInput.spaceship(0,-.2f,0,0,0,0),false);
        assertTrue(ship.onGround());
        assertEquals(0,ship.vz());
    }

    @Test
    void touchdownStopsBothAxesWithDriveHeld() {
        for (boolean collision : new boolean[]{false,true}) for (boolean body : new boolean[]{false,true}) {
            var ship = solver(false,100);
            step(ship,50,nativeInput(1,0,0),false);
            var drive = VehicleInput.spaceship(0,0,0,0,0,1,1,body);
            step(ship,55,drive,true);
            assertTrue(Math.abs(ship.vx()) > .1 && ship.vz() > 1);
            if (collision) ship.resolveCollision(ship.x(), GROUND, ship.z(),1,0,1,true);
            else for (int i=0;i<150 && !ship.onGround();i++) {
                step(ship,1,VehicleInput.spaceship(0,-1,0,0,0,1,1,body),true);
            }
            assertTrue(ship.onGround());
            double x=ship.x(), z=ship.z();
            assertEquals(0, Math.hypot(ship.vx(), ship.vz()));
            step(ship,40,drive,false);
            assertEquals(x, ship.x());
            assertEquals(z, ship.z());
        }
    }

    @Test
    void groundDriveDoesNotLaunchAndVerticalInputCanReturnToTheSameSurface() {
        var ship = solver(true, 100);
        step(ship, 80, nativeInput(0, 0, 1), false);
        assertEquals(GROUND, ship.y());
        assertEquals(0, ship.z());
        step(ship, 40, nativeInput(1, 0, 0), false);
        assertFalse(ship.onGround());
        step(ship, 40, VehicleInput.idle(0), false);
        double holdY = ship.y();
        step(ship, 80, VehicleInput.idle(0), false);
        assertEquals(holdY, ship.y(), 1e-9);
        step(ship, 120, nativeInput(-1, 0, 0), false);
        assertTrue(ship.onGround());
        assertEquals(GROUND, ship.y());
    }

    @Test
    void ordinaryAndBoostedSpeedsBrakeWithoutReversal() {
        var ship = solver(false, 100);
        step(ship, 38, nativeInput(1, 0, 0), false);
        step(ship, 160, nativeInput(0, 0, 1), false);
        assertEquals(45, ship.speedMetersPerSecond(), .02);
        step(ship, 28, VehicleInput.idle(0), false);
        assertEquals(0, ship.speedMetersPerSecond(), 1e-5);
        step(ship, 40, nativeInput(0, 0, -1), true);
        assertEquals(-.5, ship.vz(), .001);
        step(ship, 100, nativeInput(0, 0, 1), true);
        assertEquals(55, ship.speedMetersPerSecond(), .02);
        step(ship, 30, nativeInput(0, 1, 0), false);
        assertTrue(ship.yaw() < -20);
        assertEquals(-12, ship.roll(), .02);
        double y = ship.y();
        step(ship,35,nativeInput(0,0,1),false);
        assertEquals(0, ship.roll(), .01);
        assertEquals(y, ship.y(), 1e-6);
    }

    @Test
    void independentPitchDoesNotCommandThrustAndUnpoweredShipFalls() {
        var ship = solver(true, 100);
        step(ship, 60, nativeInput(1, 0, 0), false);
        step(ship, 55, VehicleInput.spaceship(0, 0, 0, -1, 0, 0), false);
        assertTrue(ship.pitch() < -90);
        assertEquals(0, ship.z(), 1e-6);
        double height = ship.y();
        step(ship, 10, VehicleInput.spaceship(0, 0, 0, 0, 0, 1), false);
        assertTrue(ship.y() > height);
        var empty = solver(true, 0);
        step(empty, 60, nativeInput(1, 0, 0), false);
        assertTrue(empty.onGround());
    }

    @Test
    void normalStrafeIsPlanarAndBodyStrafeFollowsBank() {
        var ship = solver(false, 100);
        step(ship, 60, nativeInput(1, 0, 0), false);
        step(ship, 30, VehicleInput.spaceship(0, 0, 0, 0, 0, 0, 1, false), false);
        assertEquals(-.5, ship.vx(), .006);
        assertEquals(0, ship.vy(), 1e-6);
        assertEquals(0, ship.yaw(), 1e-6);
        step(ship, 15, VehicleInput.spaceship(0, 0, 0, 0, 1, 0), false);
        assertTrue(ship.roll() > 12);
        step(ship, 30, VehicleInput.spaceship(0, 0, 0, 0, 0, 0, 1, true), false);
        assertTrue(ship.vy() < -.1);
    }

    @Test
    void forwardLimitAndBoostDoNotChangeOtherAxisTargets() {
        for (boolean boosted : new boolean[] {false, true}) {
            var ship = solver(false, 100, Map.of("spaceshipForwardSpeed", 2f));
            step(ship, 160, nativeInput(1, 0, 0), boosted);
            assertEquals(8, ship.vy() * 20, .02);
            step(ship, 80, VehicleInput.spaceship(0, 0, 0, 0, 0, 0, 1, false), boosted);
            assertEquals(-10, ship.vx() * 20, .02);
            step(ship, 80, nativeInput(0, 0, -1), boosted);
            assertEquals(-10, ship.vz() * 20, .02);
        }
    }

    @Test
    void stopClearsWallCutAndDriveLatches() {
        var ship = solver(false, 100);
        step(ship, 40, nativeInput(1, 0, 0), false);
        var drive = VehicleInput.spaceship(0, 0, 0, 0, 0, 1).retainShipFlight();
        step(ship, 30, drive, true);
        assertEquals(1f, ship.pressingZ(), .001f);
        ship.stop();
        assertEquals(0f, ship.pressingZ(), 1e-6f, "stop must clear shipDrive");

        step(ship, 30, drive, true);
        ship.resolveCollision(ship.x(), ship.y(), ship.z(), 1, 1, 0, false);
        ship.stop();
        assertEquals(0, ship.consumeShipThrottleCut(), "stop must clear pendingCut");
        step(ship, 30, drive, true);
        assertFalse(ship.onGround());
        assertTrue(ship.afterburnerActive(),
                "a cleared blockedDrive must let boost resume for the next session");
    }

    private static AirPhysicsSolver solver(boolean fuelEnabled, float fuel) {
        return solver(fuelEnabled, fuel, Map.of());
    }

    private static AirPhysicsSolver solver(boolean fuelEnabled, float fuel, Map<String, Float> overrides) {
        var properties = VehicleProperties.biplaneDefaults()
                .withOverrides(Map.of("pitchSpeed", 2f, "yawSpeed", 2f, "engineSpeed", .04f))
                .withOverrides(overrides);
        return new AirPhysicsSolver(properties, VehicleDefinition.FLIGHT_PROFILE_SPACESHIP,
                100, 0, fuelEnabled, 100, 1, 300, 0, GROUND, 0, 0, 0, fuel, 100,
                new AfterburnerConfig(true, 55f / 45, 2f, 0));
    }

    private static VehicleInput nativeInput(float vertical, float steer, float drive) {
        return new VehicleInput(0, vertical, steer, drive, false);
    }

    private static void step(AirPhysicsSolver ship, int ticks, VehicleInput input, boolean boosted) {
        for (int tick = 0; tick < ticks; tick++) {
            ship.step(new VehiclePhysicsInput(input, true, false, GROUND, boosted));
        }
    }
}
