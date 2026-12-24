package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.*;

import dev.flymetothemcoo.core.VehicleInput;
import org.junit.jupiter.api.Test;

class GroundSpinTest {
    private static final GroundPhysicsConfig STREET = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);

    private static void turn(DriftDynamics d, double speed, boolean enabled, boolean catchSlide) {
        double x = speed, y = 0;
        boolean caught = false;
        for (int t = 0; t < 80 && !d.spinning; t++) {
            if (catchSlide && y > .7 * speed) caught = true;
            d.step(STREET, x, y, caught ? 10 : -40, caught ? 0 : 1, !caught,
                    1, 1, .85, 0, 1, false, enabled);
            // Hold speed constant to isolate yaw dynamics from power and drag.
            double scale = speed / Math.hypot(d.forward, d.side);
            x = d.forward * scale;
            y = d.side * scale;
        }
        if (catchSlide) assertTrue(caught);
    }

    @Test void parkingAndCountersteeringDoNotTriggerSpin() {
        for (double speed : new double[]{.25, 1, 3, 5, 7.9, 8}) {
            var d = new DriftDynamics();
            turn(d, speed, true, false);
            assertFalse(d.spinning);
        }
        var d = new DriftDynamics();
        turn(d, 20, true, true);
        assertFalse(d.spinning);
        var legacy = new DriftDynamics();
        turn(legacy, 20, false, false);
        assertFalse(legacy.spinning);
        assertTrue(Math.abs(Math.atan2(legacy.side, legacy.forward)) <= 1.120001);
    }

    @Test void coastPreservesWorldDirectionUntilRest() {
        var d = new DriftDynamics();
        turn(d, 20, true, false);
        assertTrue(d.spinning);
        double speed = Math.hypot(d.forward, d.side);
        var forces = new DriveForces();
        var tyres = new WheelFeedback();
        for (int t = 0; t < 100 && d.spinning; t++) {
            double angle = Math.atan2(d.side, d.forward);
            d.stepSpin(STREET, forces, tyres, d.forward, d.side, 0, 1, 0);
            double next = Math.hypot(d.forward, d.side);
            assertTrue(next < speed);
            if (d.spinning) assertEquals(0, Math.IEEEremainder(Math.atan2(d.side, d.forward)
                    - angle - Math.toRadians(d.rate * .05), 2 * Math.PI), 1e-8);
            speed = next;
        }
        assertFalse(d.spinning);
        assertEquals(0, speed);
        assertEquals(0, d.rate);
    }

    private static void step(GroundPhysicsSolver solver, int tick, float throttle, float steer,
                             boolean foot, boolean hand) {
        solver.step(new VehiclePhysicsInput(new VehicleInput(tick, throttle, steer, 0, foot, hand),
                true, false, false, 64, false, 0, GroundTerrainSample.flat(64), false, true, 0));
    }

    private static void stepFourWheel(GroundPhysicsSolver solver, int tick, float throttle, float steer,
                                      boolean foot, boolean hand) {
        solver.step(new VehiclePhysicsInput(new VehicleInput(tick, throttle, steer, 0, foot, hand),
                true, false, false, 64, false, 0,
                GroundTerrainSample.fourWheel(0.6f, 64, 64, 64, 64, false), false, true, 0));
    }

    private static GroundPhysicsSolver spin() {
        var car = new GroundPhysicsSolver(STREET, 0, 64, 0, 0);
        car.setDriftSpinEnabled(true);
        for (int t = 0; t < 240; t++) {
            step(car, t, 1, t >= 120 ? -1 : 0, false, t >= 125);
            if (car.groundState().forwardSpeedMps() < -1) {
                assertFalse(car.groundState().reversing());
                assertEquals(0, car.groundState().launchCharge());
                return car;
            }
        }
        throw new AssertionError("did not pass broadside");
    }

    @Test void brakingStopsSoonerAndPowerCannotRestartLaunchDuringSpin() {
        var coast = spin();
        var braking = spin();
        for (int t = 240; t < 245; t++) {
            step(coast, t, 1, -1, false, false);
            step(braking, t, 1, -1, true, false);
            assertEquals(0, braking.groundState().launchCharge());
            assertTrue(braking.speedBlocksPerTick() < coast.speedBlocksPerTick());
        }
        for (int t = 245; t < 350; t++) step(coast, t, 0, 0, false, false);
        assertEquals(0, coast.speedBlocksPerTick(), 1e-6);
        for (int t = 350; t < 370; t++) step(coast, t, 1, 0, false, false);
        assertTrue(coast.groundState().forwardSpeedMps() > 1);
    }

    @Test void ordinaryDrivingIsUnchangedEvenWithServerPermission() {
        for (boolean wheel : new boolean[]{false, true}) {
            var enabled = new GroundPhysicsSolver(STREET, 0, 64, 0, 0);
            var disabled = new GroundPhysicsSolver(STREET, 0, 64, 0, 0);
            enabled.setDriftSpinEnabled(true);
            for (int t = 0; t < 240; t++) {
                var input = new VehiclePhysicsInput(new VehicleInput(t, 1, t >= 120 ? -1 : 0, 0, false, t >= 125),
                        true, false, false, 64, false, 0, GroundTerrainSample.flat(64), wheel, false, 0);
                enabled.step(input);
                disabled.step(input);
                assertEquals(disabled.snapshot(), enabled.snapshot());
                assertEquals(disabled.groundState(), enabled.groundState());
            }
        }
    }

    @Test void collisionClearsRotation() {
        var car = spin();
        car.resolveCollision(car.x(), car.y(), car.z(), 0, 1, 0, true);
        float yaw = car.yaw();
        step(car, 240, 0, 0, false, false);
        assertEquals(yaw, car.yaw(), .001);
        assertFalse(car.groundState().drifting());
    }

    @Test void driftSpinDisabledNeverSpins() {
        var car = new GroundPhysicsSolver(withDrivetrain(STREET, DriveLayout.rwd()), 0, 64, 0, 0);
        car.setDriftSpinEnabled(false);
        for (int t = 0; t < 300; t++) {
            // Full throttle, full lock and a handbrake pull reach the spin entry conditions, but
            // the server policy must keep the inertial phase disabled for every single tick.
            stepFourWheel(car, t, 1, t >= 60 ? -1 : 0, false, t >= 65);
            assertFalse(car.driftSpinning(), "tick " + t);
            assertFalse(car.wheelFeedback().spinning(), "tick " + t);
            assertTrue(Double.isFinite(car.x()) && Double.isFinite(car.z()));
            assertTrue(Float.isFinite(car.yaw()));
        }
    }

    @Test void disablingSpinResetsActiveState() {
        var car = spin();
        assertTrue(car.driftSpinning());
        car.setDriftSpinEnabled(false);
        assertFalse(car.driftSpinning(), "disabling the policy must reset the spin immediately");
        assertFalse(car.driftCarryoverActive(), "the carry-over window must reset with the spin");
        double x = car.x();
        double z = car.z();
        for (int t = 240; t < 260; t++) {
            step(car, t, 0, 0, false, false);
            assertFalse(car.driftSpinning(), "tick " + t);
            assertTrue(Double.isFinite(car.x()) && Double.isFinite(car.z()));
            assertTrue(Float.isFinite(car.yaw()));
            assertTrue(Math.hypot(car.x() - x, car.z() - z) < 3.0,
                    "a policy reset must never teleport the car");
        }
    }

    @Test void reversingSlowAndAirborneVehiclesNeverSpin() {
        var reversing = new GroundPhysicsSolver(STREET, 0, 64, 0, 0);
        reversing.setDriftSpinEnabled(true);
        for (int t = 0; t < 60; t++) step(reversing, t, 1, 0, false, false);
        for (int t = 60; t < 200; t++) step(reversing, t, -1, 0, false, false);
        assertTrue(reversing.groundState().forwardSpeedMps() < 0, "the car must actually be reversing");
        for (int t = 200; t < 280; t++) {
            step(reversing, t, -1, -1, false, true);
            assertFalse(reversing.driftSpinning(), "reverse tick " + t);
        }

        var slow = new GroundPhysicsSolver(STREET, 0, 64, 0, 0);
        slow.setDriftSpinEnabled(true);
        for (int t = 0; t < 80; t++) {
            step(slow, t, 1, -1, false, true);
            assertFalse(slow.driftSpinning(), "low-speed tick " + t);
        }

        var airborne = new GroundPhysicsSolver(STREET, 0, 64, 0, 0);
        airborne.setDriftSpinEnabled(true);
        for (int t = 0; t < 120; t++) step(airborne, t, 1, 0, false, false);
        for (int t = 120; t < 180; t++) {
            airborne.step(new VehiclePhysicsInput(new VehicleInput(t, 1, -1, 0, false, true),
                    true, false, false, 63, false, 0, GroundTerrainSample.flat(63), false, true, 0));
            if (airborne.onGround()) break;
            assertFalse(airborne.driftSpinning(), "airborne tick " + t);
        }
    }

    @Test void waterNeverSpins() {
        var car = new GroundPhysicsSolver(STREET, 0, 64, 0, 0);
        car.setDriftSpinEnabled(true);
        for (int t = 0; t < 100; t++) step(car, t, 1, 0, false, false);
        for (int t = 100; t < 160; t++) {
            car.step(new VehiclePhysicsInput(new VehicleInput(t, 1, -1, 0, false, true),
                    true, true, false, 64, false, 0, GroundTerrainSample.flat(64), false, true, 0));
            assertFalse(car.driftSpinning(), "water tick " + t);
        }
    }

    @Test void spinNeverBuildsLaunchCharge() {
        var car = spin();
        boolean sawSpin = false;
        for (int t = 240; t < 260 && car.driftSpinning(); t++) {
            // W + Space + Shift during the slide would request a launch on a normal car.
            sawSpin = true;
            step(car, t, 1, -1, true, true);
            assertEquals(0f, car.groundState().launchCharge(), 1e-6, "tick " + t);
        }
        assertTrue(sawSpin, "the fixture must stay in the spin phase long enough to check");
    }

    private static GroundPhysicsSolver poweredSpin(DriveLayout layout) {
        var car = new GroundPhysicsSolver(withDrivetrain(STREET, layout), 0, 64, 0, 0);
        car.setDriftSpinEnabled(true);
        for (int t = 0; t < 240; t++) {
            stepFourWheel(car, t, 1, t >= 120 ? -1 : 0, false, t >= 125);
            if (car.driftSpinning() && car.groundState().forwardSpeedMps() < -1) return car;
        }
        throw new AssertionError("spin entry");
    }

    private static final DriveLayout[] LAYOUTS = {DriveLayout.fwd(), DriveLayout.rwd(), DriveLayout.awd(.45f,0,0)};

    @Test void fullLockCarriesYawAcrossBroadsideAndIntoBackwardsTravel() {
        for (int sign : new int[]{-1, 1}) {
            var car = new GroundPhysicsSolver(withDrivetrain(STREET, DriveLayout.rwd()), 0, 64, 0, 0);
            car.setDriftSpinEnabled(true);
            int entry = -1;
            boolean backwards = false, nearHalfTurn = false;
            double previous = 0;
            for (int t = 0; t < 260; t++) {
                stepFourWheel(car, t, 1, t >= 120 ? -sign : 0, false, t >= 125 && !backwards);
                double rate = sign * car.wheelFeedback().yawRate();
                if (car.driftSpinning()) {
                    if (entry < 0) entry = t;
                    double u = car.groundState().forwardSpeedMps(), speed = car.speedBlocksPerTick() * 20;
                    backwards |= u < -1;
                    // Bound by mu*g times the furthest contact radius, divided by Izz/m.
                    assertTrue(Math.abs(rate - previous) < 14, "angular impulse at " + t);
                    if (t - entry <= 8) assertTrue(rate > 0, "premature reversal");
                    if (speed > 8 && u / speed < Math.cos(Math.toRadians(170))) {
                        nearHalfTurn = true;
                        assertTrue(car.wheelFeedback().slip(2) > .2 || car.wheelFeedback().slip(3) > .2);
                        break;
                    }
                }
                previous = rate;
            }
            assertTrue(nearHalfTurn, "did not rotate through the slide");
        }
    }

    @Test void uninterruptedPowerCrossesZeroAndMovesAlongTheNewHeading() {
        for (var layout : LAYOUTS) {
            var car = poweredSpin(layout);
            float previous = car.groundState().forwardSpeedMps();
            assertTrue(previous < -1);
            int crossing = -1;
            double distance = 0;
            for (int t=0; t<180; t++) {
                double x = car.x(), z = car.z();
                var before = car.state();
                stepFourWheel(car, 240+t, 1, 0, false, false);
                var state = car.groundState();
                float v = state.forwardSpeedMps();
                if (previous < 0 && v >= 0) crossing = t;
                assertFalse(state.reversing());
                assertEquals(0, state.launchCharge());
                assertTrue(car.driftSpinning() && car.wheelFeedback().spinning(), layout+" tick="+t);
                if (crossing >= 0) {
                    double yaw = Math.toRadians(car.yaw());
                    distance += (car.z()-z)*Math.cos(yaw) - (car.x()-x)*Math.sin(yaw);
                    assertTrue(v >= -.01, "no backwards snap");
                    for (int i=0; i<4; i++) {
                        boolean driven = i<2 ? layout.frontTorqueRatio()>0 : layout.frontTorqueRatio()<1;
                        assertEquals(driven,car.wheelFeedback().driven(i));
                        if (!driven) assertEquals(0,car.wheelFeedback().slip(i),.001);
                    }
                }
                // A fast rotation can change the projection by several m/s per tick.
                // Test the actual change in world velocity throughout the slide.
                var after = car.state();
                double impulse = 20 * Math.hypot(after.velocityX() - before.velocityX(),
                        after.velocityZ() - before.velocityZ());
                assertTrue(impulse < .4, layout + " unexpected impulse " + impulse);
                previous = v;
            }
            assertTrue(crossing >= 0 && previous > 2 && distance > 5, layout+" v="+previous+" distance="+distance);
            assertTrue(car.wheelFeedback().maxOverspeed() > 1);
        }
    }

    @Test void rollingRecoveryOnLiftAndTorqueReductionAndNoBrakeReversal() {
        for (var layout : LAYOUTS) for (float pedal : new float[]{0,.22f}) {
            var car = poweredSpin(layout);
            for (int t=240; t<400; t++) stepFourWheel(car,t,1,0,false,false);
            for (int t=400; t<430 && car.driftSpinning(); t++) stepFourWheel(car,t,pedal,0,false,false);
            assertFalse(car.driftSpinning(), layout+" pedal="+pedal);
            assertTrue(car.groundState().forwardSpeedMps() > .5, "recovered before stopping");
            for (int t=430; t<510; t++) {
                stepFourWheel(car,t,0,0,true,false);
                assertFalse(car.groundState().reversing());
                assertTrue(car.groundState().forwardSpeedMps() >= -.01);
            }
            assertEquals(0, car.speedBlocksPerTick(), 1e-6);
        }
    }

    @Test void steeringWorksDuringWheelspinAndOnLift() {
        for (var layout : LAYOUTS) for (float pedal : new float[]{0,1}) {
            var left = poweredSpin(layout);
            var right = poweredSpin(layout);
            for (int t=240;t<400;t++) {
                stepFourWheel(left,t,1,0,false,false);
                stepFourWheel(right,t,1,0,false,false);
            }
            for (int t=400;t<410;t++) {
                stepFourWheel(left,t,pedal,.7f,false,false);
                stepFourWheel(right,t,pedal,-.7f,false,false);
            }
            assertTrue(Math.IEEEremainder(right.yaw()-left.yaw(),360)>2,layout+" pedal="+pedal);
            assertTrue(Math.hypot(right.x()-left.x(),right.z()-left.z())>.02);
        }
    }

    @Test void pedalsAndSteeringRespondDuringTheBackwardsSlide() {
        for (var layout : LAYOUTS) {
            var left = poweredSpin(layout);
            var right = poweredSpin(layout);
            var lift = poweredSpin(layout);
            var brake = poweredSpin(layout);
            for (int t=240;t<248;t++) {
                stepFourWheel(left,t,1,1,false,false);
                stepFourWheel(right,t,1,-1,false,false);
                stepFourWheel(lift,t,0,0,false,false);
                stepFourWheel(brake,t,0,0,true,false);
            }
            assertTrue(Math.abs(Math.IEEEremainder(left.yaw()-right.yaw(),360))>1,layout.toString());
            assertTrue(brake.speedBlocksPerTick()<lift.speedBlocksPerTick());
            assertTrue(lift.wheelFeedback().maxOverspeed()<left.wheelFeedback().maxOverspeed());
            assertFalse(brake.groundState().reversing());
            assertEquals(0,brake.launchCharge());
        }
    }

    @Test void wheelFeedbackTracksOnlyDeclaredDrivetrains() {
        var drivetrain = new GroundPhysicsSolver(withDrivetrain(STREET, DriveLayout.awd(.5f, 0, 0)),
                0, 64, 0, 0);
        for (int t = 0; t < 80; t++) stepFourWheel(drivetrain, t, .8f, .2f, false, false);
        assertTrue(drivetrain.wheelFeedback().valid());
        assertTrue(drivetrain.wheelFeedback().grounded(0));
        assertTrue(drivetrain.wheelFeedback().driven(0), "AWD drives the front axle");
        assertTrue(drivetrain.wheelFeedback().driven(2), "AWD drives the rear axle");

        var legacy = new GroundPhysicsSolver(STREET, 0, 64, 0, 0);
        for (int t = 0; t < 80; t++) stepFourWheel(legacy, t, .8f, .2f, false, false);
        assertFalse(legacy.wheelFeedback().valid(),
                "a pack without ground.drivetrain must never publish wheel feedback");
    }

    private static GroundPhysicsConfig withDrivetrain(GroundPhysicsConfig d, DriveLayout layout) {
        return new GroundPhysicsConfig(d.profile(), d.stepHeight(), d.maxForwardSpeed(),
                d.maxReverseSpeed(), d.acceleration(), d.braking(), d.engineBraking(),
                d.handbrakeDecel(), d.turnRateMax(), d.turnRateHighSpeedFactor(),
                d.steeringSmoothing(), d.grip(), d.driftGrip(), d.driftYawGain(),
                d.surfaceFrictionSensitivity(), d.suspensionTravel(), d.suspensionStiffness(),
                d.suspensionDamping(), d.bodyPitchFactor(), d.bodyRollFactor(), d.massKg(),
                d.rollingResistance(), d.dragCoefficient(), d.steeringDeadzone(), d.climbSpeed(),
                d.wheelRadius(), d.wheelbase(), d.trackWidth(), d.maxPitchDeg(), d.maxRollDeg(),
                d.wheelPositions(), d.bodyLength(), d.launchControlEnabled(),
                d.launchChargeSeconds(), d.launchSpeedRatio(), d.tireType(), d.tuningBounds(),
                layout);
    }
}
