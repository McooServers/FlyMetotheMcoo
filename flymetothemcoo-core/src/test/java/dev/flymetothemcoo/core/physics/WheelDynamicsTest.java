package dev.flymetothemcoo.core.physics;

import dev.flymetothemcoo.core.VehicleInput;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WheelDynamicsTest {
    private final GroundPhysicsConfig config = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
    private final GroundPhysicsSolver car = new GroundPhysicsSolver(config, 0,64,0,0);
    private final WheelDynamics wheels = car.wheelDynamics();
    private final GroundTerrainSample road = GroundTerrainSample.fourWheel(.6f,64,64,64,64,false);

    private void drive(float gas, boolean brake, boolean hand, GroundTerrainSample terrain) {
        car.step(new VehiclePhysicsInput(new VehicleInput(0,gas,0,0,brake,hand),true,false,false,
                64,false,0,terrain,true,true,0));
    }

    @Test void burnoutIsRearOnlyAndCruiseReturnsToRolling() {
        for (int i=0;i<24;i++) drive(1,false,true,road);
        for (int i=0;i<4;i++) {
            var p = wheels.patch(i);
            assertTrue(p.grounded());
            assertEquals(i>=2 ? 1 : 0,p.ratio(),.001);
            assertEquals(i>=2,p.power()>0);
        }
        for (int i=0;i<140;i++) drive(1,false,false,road);
        for (int i=0;i<4;i++) {
            var p = wheels.patch(i);
            assertEquals(config.maxForwardSpeed(),p.rimSpeed(),.001);
            assertEquals(0,p.power(),.001);
        }
        drive(0,false,true,road);
        for (int i=0;i<4;i++) {
            assertEquals(i>=2,wheels.patch(i).locked());
            assertEquals(i>=2 ? -1 : 0,wheels.patch(i).ratio(),.001);
        }
    }

    @Test void reverseBrakingAndMissingSample() {
        for (int i=0;i<65;i++) drive(-1,false,false,road);
        assertTrue(wheels.patch(0).rimSpeed()<0);
        for (int i=0;i<3;i++) drive(0,true,false,road);
        // Reverse braking transfers load to the rear, so the front locks first.
        for (int i=0;i<4;i++) {
            assertEquals(i<2,wheels.patch(i).locked());
            assertEquals(i<2 ? -1 : 0,wheels.patch(i).ratio(),.001);
            assertEquals(i<2,wheels.patch(i).power()>0);
        }
        drive(0,true,true,road);
        for (int i=0;i<4;i++) {
            assertTrue(wheels.patch(i).locked());
            assertEquals(-1,wheels.patch(i).ratio(),.001);
            assertTrue(wheels.patch(i).power()>0);
        }
        drive(0,false,false,GroundTerrainSample.flat(64));
        assertFalse(wheels.valid());
    }

    @Test void splitSurfaceAndAirborneCorner() {
        var split = new GroundTerrainSample(.6f,true,64,64,64,64,false,1,.6f,1,1,.2f,1);
        for (int i=0;i<8;i++) drive(.45f,false,false,split);
        assertTrue(wheels.patch(2).ratio()>.1 && wheels.patch(2).power()>0);
        assertEquals(0,wheels.patch(3).ratio(),.001);
        drive(.45f,false,false,GroundTerrainSample.fourWheel(.6f,64,64,60,64,false));
        assertFalse(wheels.patch(2).grounded());
        assertEquals(0,wheels.patch(2).load());
        assertEquals(0,wheels.patch(2).power());
        double total = 0;
        for (int i=0;i<4;i++) total += wheels.patch(i).load();
        assertEquals(config.massKg()*9.81,total,.01);
    }

    @Test void yawCreatesDistinctPatchVelocitiesAndLoadTransfer() {
        wheels.step(config,road,new GroundSuspensionDynamics(config),10,64,20,Math.PI/2,
                true,15,2,25,-12,0,0,false,false);
        assertEquals(10-config.wheelbase()/2,wheels.patch(0).x(),.001);
        assertTrue(wheels.patch(1).load()>wheels.patch(0).load());
        assertNotEquals(wheels.patch(0).angle(),wheels.patch(1).angle());
        assertNotEquals(wheels.patch(2).rimSpeed(),wheels.patch(3).rimSpeed());
        assertTrue(wheels.patch(1).power()>0);
    }
}
