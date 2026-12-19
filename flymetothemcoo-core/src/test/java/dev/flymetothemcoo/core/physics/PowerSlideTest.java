package dev.flymetothemcoo.core.physics;

import dev.flymetothemcoo.core.VehicleInput;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PowerSlideTest {
    private static void drive(GroundPhysicsSolver car, float throttle, float steer, boolean hand) {
        car.step(new VehiclePhysicsInput(new VehicleInput(0, throttle, steer, 0, false, hand),
                true, false, false, 64, false, 0, null, true, true, 0));
    }

    private static GroundPhysicsSolver enter(int direction) {
        var car = new GroundPhysicsSolver(GroundPhysicsConfig.defaultsFor(GroundProfile.DRIFT), 0,64,0,0);
        for (int i=0; i<120; i++) drive(car,1,0,false);
        for (int i=0; i<30 && direction * car.groundState().driftAngleDeg()<40; i++) {
            drive(car,1,-direction,i<6);
        }
        assertTrue(direction * car.groundState().driftAngleDeg() >= 40);
        return car;
    }

    @Test void oppositeLockControlsSlideInBothDirections() {
        for (int direction : new int[]{-1,1}) {
            var loose = enter(direction);
            var hold = enter(direction);
            var catchCar = enter(direction);
            var lift = enter(direction);
            for (int i=0; i<20; i++) {
                drive(loose,1,0,false);
                drive(hold,1,.32f*direction,false);
                drive(catchCar,1,.75f*direction,false);
                drive(lift,0,0,false);
            }
            double angle = direction * hold.groundState().driftAngleDeg();
            assertTrue(angle > 28 && angle < 60, "hold " + angle);
            assertTrue(direction * loose.groundState().driftAngleDeg() > angle + 10 || loose.groundState().forwardSpeedMps()<0);
            assertTrue(direction * catchCar.groundState().driftAngleDeg() < 10);
            assertTrue(Math.abs(lift.groundState().driftAngleDeg()) < 20);
            for (int i=0; i<40 && loose.groundState().forwardSpeedMps()>0; i++) drive(loose,1,0,false);
            assertTrue(loose.groundState().forwardSpeedMps()<0, "must slide backwards");
            double speed = loose.groundState().speedMps();
            for (int i=0; i<100 && speed>0; i++) {
                drive(loose,0,0,false);
                assertTrue(loose.groundState().speedMps() < speed);
                speed = loose.groundState().speedMps();
            }
            assertEquals(0, speed);
        }
    }
}
