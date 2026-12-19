package dev.flymetothemcoo.core.physics;

import dev.flymetothemcoo.core.VehicleInput;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SlidingBrakeTest {
    private GroundPhysicsSolver car(double side, double forward) {
        var car=new GroundPhysicsSolver(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET),0,64,0,0);
        car.restore(new VehiclePhysicsState(0,64,0,side/20,0,forward/20,0,0,0,1,1,0,100,100,100,100,true,true,false,0,0,0));
        return car;
    }

    private VehiclePhysicsInput frame(float grip,float gas,float rl,float rr) {
        var sample=new GroundTerrainSample(.6f,true,64,64,rl,rr,false,grip,grip);
        return new VehiclePhysicsInput(new VehicleInput(0,gas,0,0,false,true),true,false,false,64,false,0,sample,true,true,0);
    }

    @Test void broadsideSpeedNeverTriggersLaunchOrParking() {
        for (double speed:new double[]{-.5,0,.5}) {
            var car=car(20,speed);
            car.step(frame(.24f,1,64,64));
            assertEquals(0,car.groundState().launchCharge());
            assertTrue(car.groundState().speedMps()>19);
            assertTrue(car.x()>.9);
        }
    }

    @Test void stoppingDistanceTracksGripAndContact() {
        double previous=0;
        for(float grip:new float[]{1,.75f,.24f}) {
            var car=car(0,20);
            var input=frame(grip,0,64,64);
            for(int i=0;i<800 && car.groundState().speedMps()>0;i++) car.step(input);
            assertEquals(0,car.groundState().speedMps());
            assertTrue(car.z()>previous+4);
            previous=car.z();
        }
        var dry=car(0,20); var half=car(0,20); var none=car(0,20);
        dry.step(frame(1,0,64,64)); half.step(frame(1,0,63,64)); none.step(frame(1,0,63,63));
        assertTrue(dry.vz()<half.vz() && half.vz()<none.vz());
    }
}
