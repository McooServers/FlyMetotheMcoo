package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleInput;
import dev.flymetothemcoo.core.ia.VehicleProperties;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GroundPhysicsSolverTest {
    private static final double GROUND_Y = 64.0;

    @Test
    void normalReversalUnwindsBeforeTurningTheOtherWay() {
        for (boolean wheelMode : new boolean[]{false, true}) {
            for (GroundProfile profile : GroundProfile.values()) {
                for (int sign : new int[]{-1, 1}) {
                    var car = solver(GroundPhysicsConfig.defaultsFor(profile), 0);
                    for (int i = 0; i < 60; i++) {
                        car.step(wheelMode ? wheels(1, 0, false) : input(1, 0, false, false));
                    }
                    for (int i = 0; i < 10; i++) {
                        car.step(wheelMode ? wheels(1, -sign, false) : input(1, -sign, false, false));
                    }
                    float before = car.yaw();
                    car.step(wheelMode ? wheels(1, sign, false) : input(1, sign, false, false));
                    float first = car.yaw();
                    double firstDelta = (first - before) * sign;
                    assertTrue(firstDelta > 0, "first reversal tick keeps easing old turn");
                    car.step(wheelMode ? wheels(1, sign, false) : input(1, sign, false, false));
                    float second = car.yaw();
                    // No single-tick full-lock snap across zero (especially in wheel steering at highway speed).
                    assertTrue(Math.abs(second - first) < 2.2f,
                            "no bang-bang snap on tick 2: " + (second - first));
                    car.step(wheelMode ? wheels(1, sign, false) : input(1, sign, false, false));
                    car.step(wheelMode ? wheels(1, sign, false) : input(1, sign, false, false));
                    assertTrue((car.yaw() - second) * sign < 0, "reversal completes promptly");
                }
            }
        }
    }

    @Test
    void highwayCorrectionTurnsWithoutDriftingAndSettlesAfterRelease() {
        for (boolean sport : new boolean[]{false, true}) {
            var car = solver(GroundPhysicsConfig.defaultsFor(GroundProfile.RACE), 0);
            for (int i = 0; i < 70; i++) car.step(driftFrame(1, 0));
            for (int i = 0; i < 10; i++) {
                car.step(sport ? driftFrame(0, -.4f) : input(0, -.4f, false, false));
                assertFalse(car.groundState().drifting());
            }
            double turn = car.yaw();
            assertTrue(turn > 7);
            var idle = sport ? driftFrame(0, 0) : input(0, 0, false, false);
            for (int i = 0; i < 20; i++) car.step(idle);
            double settled = car.yaw();
            assertTrue(settled - turn > 1 && settled - turn < 5);
            for (int i = 0; i < 20; i++) car.step(idle);
            assertEquals(settled, car.yaw(), .02);
        }
    }

    @Test
    void parkingTurnsAndRearBrakeTraction() {
        for (var profile : GroundProfile.values()) {
            double previous = 0;
            for (float grip : new float[]{1f,.82f,.75f,.24f}) {
                var car = solver(GroundPhysicsConfig.defaultsFor(profile),0);
                var surface = new GroundTerrainSample(.6f,true,64,64,64,64,false,1,grip);
                double turned = 0;
                float prevYaw = 0;
                for (int i=0;i<150;i++) {
                    car.step(new VehiclePhysicsInput(new VehicleInput(i,.14f,1,0,false),true,false,false,
                            64,false,0,surface,false,true));
                    double stepYaw = car.yaw() - prevYaw;
                    if (stepYaw > 180) stepYaw -= 360;
                    if (stepYaw < -180) stepYaw += 360;
                    turned += stepYaw;
                    prevYaw = car.yaw();
                    if (grip == 1) assertFalse(car.groundState().drifting());
                }
                assertTrue(Math.abs(turned)>1);
                car = solver(GroundPhysicsConfig.defaultsFor(profile),0);
                for (int i=0;i<50;i++) car.step(driftFrame(1,0));
                for (int i=0;i<10;i++) car.step(new VehiclePhysicsInput(new VehicleInput(i,0,0,0,false,true),
                        true,false,false,64,false,0,surface,false,true));
                assertTrue(car.vz()>previous);
                previous=car.vz();
            }
        }
    }

    @Test
    void cornerResponseIsContinuousAndDependsOnGrip() {
        for (double speed : new double[]{8,13}) {
            double low = cornerSlip(speed - .01, 1);
            double high = cornerSlip(speed + .01, 1);
            assertEquals(low, high, .3);
        }
        assertTrue(cornerSlip(6, .24) > cornerSlip(6, 1));
    }

    private static double cornerSlip(double speed, double rearGrip) {
        var dynamics = new DriftDynamics();
        var config = GroundPhysicsConfig.defaultsFor(GroundProfile.RACE);
        for (int i=0; i<10; i++) dynamics.step(config,speed,dynamics.side,-25,.5,false,
                1,rearGrip,1-config.turnRateHighSpeedFactor()*speed/config.maxForwardSpeed(),0,0);
        double angle = Math.toDegrees(Math.atan2(dynamics.side,dynamics.forward));
        return angle;
    }

    @Test
    void overlappingPedalsAndRecovery() {
        var config = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        for (float pressure : new float[]{.25f, .5f, .75f, 1f}) {
            var car = solver(config, 0);
            for (int i=0;i<30;i++) car.step(driftFrame(1,0));
            double before = car.vz()*20;
            car.step(new VehiclePhysicsInput(new VehicleInput(31,1,0,0,false),true,false,false,
                    64,false,0,null,false,true,pressure));
            assertTrue(car.groundState().braking());
            assertEquals(1,car.engineTarget());
            assertEquals(before + ((pressure == 1 ? 0 : config.acceleration()) - pressure*config.braking())/20,
                    car.vz()*20,1e-5);
        }
        for (boolean counter : new boolean[]{false,true}) {
            var car = solver(config,0);
            for (int i=0;i<80;i++) car.step(driftFrame(1,i<45?0:-.8f));
            assertTrue(car.groundState().drifting());
            for (int i=0;i<10;i++) car.step(driftFrame(0,counter?.65f:0));
            double slip = car.groundState().driftAngleDeg();
            if (!counter) assertTrue(slip > 8);
            else assertTrue(slip < 8);
            for (int i=0;i<60;i++) car.step(driftFrame(0,0));
            assertTrue(Math.abs(car.groundState().driftAngleDeg()) < 1);
        }
    }

    private static VehiclePhysicsInput driftFrame(float gas, float steer) {
        return new VehiclePhysicsInput(new VehicleInput(0,gas,steer,0,false),true,false,false,
                GROUND_Y,false,0,null,false,true);
    }

    @Test
    void onlyDriftFramesCruiseAtPartialPedal() {
        var config = GroundPhysicsConfig.defaultsFor(GroundProfile.RACE);
        for (int direction : new int[]{1,-1}) {
            var car = solver(config,0);
            double max = direction > 0 ? config.maxForwardSpeed() : config.maxReverseSpeed();
            for (float pedal : new float[]{1,.5f,.25f,.75f}) {
                var frame = new VehiclePhysicsInput(new VehicleInput(0,direction*pedal,0,0,false),
                        true,false,false,GROUND_Y,false,0,null,false,true);
                car.step(frame);
                if (pedal == .5f) {
                    assertTrue(direction * car.groundState().forwardSpeedMps() > max - .3);
                    assertFalse(car.groundState().braking());
                }
                for (int n=0;n<600;n++) car.step(frame);
                assertEquals(max * direction * switch ((int)(4*pedal)) {
                    case 1 -> .34375; case 2 -> .625; case 3 -> .84375; default -> 1;
                }, car.groundState().forwardSpeedMps(), 1e-4);
            }
            for (int n=0;n<600;n++) car.step(input(.5f*direction,0,false,false));
            assertEquals(max*direction, car.groundState().forwardSpeedMps(), 1e-4);
        }
    }

    @Test
    void driftPedalIsProportionalFromRestAndDoesNotAccumulate() {
        var config = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        for (float pedal : new float[]{.25f, .5f, .75f, 1f, -.5f}) {
            var car = solver(config, 0);
            for (int i = 1; i <= 30; i++) {
                car.step(new VehiclePhysicsInput(new VehicleInput(i, pedal, 0, 0, false),
                        true, false, false, GROUND_Y, false, 0, null, false, true));
                assertEquals(Math.abs(pedal), car.engineTarget(), 1e-6);
                assertEquals(config.acceleration() * pedal * (pedal < 0 ? .65 : 1) * i / 20,
                        car.groundState().forwardSpeedMps(), 1e-4);
            }
            car.step(new VehiclePhysicsInput(VehicleInput.idle(31), true, false, false,
                    GROUND_Y, false, 0, null, false, true));
            assertEquals(0f, car.engineTarget());
        }
    }

    @Test
    void mixedSurfacesAffectAxlesIndependently() {
        var config = GroundPhysicsConfig.defaultsFor(GroundProfile.RACE);
        double[] turn = new double[3], slip = new double[3];
        for (int i = 0; i < 3; i++) {
            var car = solver(config, 0);
            for (int n = 0; n < 60; n++) car.step(input(1, 0, false, false));
            var surface = new GroundTerrainSample(.6f, true, 64,64,64,64,false,
                    i == 1 ? .24f : 1, i == 2 ? .24f : 1);
            for (int n = 0; n < 20; n++) car.step(new VehiclePhysicsInput(
                    new VehicleInput(n, 1, -.65f, 0, false), true, false,false,64,false,0,surface,false,true));
            turn[i] = car.yaw();
            slip[i] = car.groundState().driftAngleDeg();
        }
        assertTrue(turn[1] < turn[0] * .6);
        assertTrue(slip[2] > slip[0]);
    }

    private static VehiclePhysicsInput wheels(float throttle, float steer, boolean handbrake) {
        return new VehiclePhysicsInput(new VehicleInput(0, throttle, steer, 0f, false, handbrake),
                true, false, false, GROUND_Y, false, 0f, null, true);
    }

    @Test
    void fullLockTurnsOnlyWhenRollingAndReversesWithTravel() {
        for (GroundProfile profile : GroundProfile.values()) {
            var config = GroundPhysicsConfig.defaultsFor(profile);
            for (int direction : new int[] {-1, 1}) {
                var car = solver(config, 0);
                for (int i = 0; i < 40; i++) car.step(wheels(0, -1, false));
                assertEquals(0, car.yaw());
                assertEquals(-40, car.groundState().wheelSteerDeg(), .01);
                for (int i = 0; i < 24; i++) car.step(wheels(direction, -1, false));
                assertTrue(car.yaw() * direction > 8);
                double radius = config.wheelbase() / Math.tan(Math.toRadians(40));
                double heading = Math.toRadians(car.yaw());
                double rearX = car.x() + config.wheelbase() * .5 * Math.sin(heading);
                double rearZ = car.z() - config.wheelbase() * .5 * Math.cos(heading);
                assertEquals(radius, Math.hypot(rearX + radius, rearZ + config.wheelbase() * .5), .02);
            }
        }
    }

    @Test
    void burnoutKeepsFrontAxlePinnedAcrossHeadingWrapAndLaunchesStraight() {
        for (GroundProfile profile : GroundProfile.values()) {
            var config = GroundPhysicsConfig.defaultsFor(profile);
            var car = solver(config, 165);
            double offset = config.wheelPositions().getFirst().z();
            double frontX = -Math.sin(Math.toRadians(165)) * offset;
            double frontZ = Math.cos(Math.toRadians(165)) * offset;
            for (int i = 0; i < 120; i++) {
                car.step(wheels(1, i < 15 ? 0 : -1, true));
                double heading = Math.toRadians(car.yaw());
                assertEquals(frontX, car.x() - offset * Math.sin(heading), 1e-6);
                assertEquals(frontZ, car.z() + offset * Math.cos(heading), 1e-6);
                assertEquals(0, Math.hypot(car.vx(), car.vz()), 1e-9);
                if (i < 15) assertEquals(165, car.yaw());
                if (i == 45) assertTrue(car.yaw() < 0);
            }
            car.step(wheels(1, 0, false));
            double heading = Math.toRadians(car.yaw());
            assertEquals(0, car.vx() * Math.cos(heading) + car.vz() * Math.sin(heading), 1e-6);
            assertTrue(car.groundState().forwardSpeedMps() > 5);
        }
    }

    @Test
    void eachProfileReachesItsConfiguredTopSpeed() {
        for (GroundProfile profile : GroundProfile.values()) {
            GroundPhysicsConfig config = GroundPhysicsConfig.defaultsFor(profile);
            GroundPhysicsSolver solver = solver(config, 0f);
            for (int tick = 0; tick < 900; tick++) {
                solver.step(input(1f, 0f, false, false));
            }
            assertEquals(config.maxForwardSpeed(), solver.groundState().forwardSpeedMps(), 0.6f,
                    profile.name() + " forward speed");
            for (int tick = 0; tick < 500; tick++) {
                solver.step(input(-1f, 0f, false, false));
            }
            assertEquals(-config.maxReverseSpeed(), solver.groundState().forwardSpeedMps(), 0.6f,
                    profile.name() + " reverse speed");
        }
    }

    @Test
    void raceAcceleratesFasterThanStreetWhichBeatsOffroad() {
        float race = speedAfterThrottle(GroundProfile.RACE, 60);
        float street = speedAfterThrottle(GroundProfile.STREET, 60);
        float offroad = speedAfterThrottle(GroundProfile.OFFROAD, 60);
        assertTrue(race > street + 2f, "race=" + race + " street=" + street);
        assertTrue(street > offroad + 2f, "street=" + street + " offroad=" + offroad);
    }

    @Test
    void footBrakeStopsAndStationaryReversePedalEntersReverse() {
        GroundPhysicsSolver solver = solver(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), 0f);
        for (int tick = 0; tick < 120; tick++) {
            solver.step(input(1f, 0f, false, false));
        }
        assertTrue(solver.groundState().forwardSpeedMps() > 20f);
        solver.step(input(-1f, 0f, false, false));
        assertTrue(solver.groundState().braking(), "moving forward with reverse pedal is a foot brake");
        assertFalse(solver.groundState().reversing());
        for (int tick = 0; tick < 120; tick++) {
            solver.step(input(-1f, 0f, false, false));
        }
        assertTrue(solver.groundState().forwardSpeedMps() < -6f,
                "after stopping, holding reverse must enter reverse: "
                        + solver.groundState().forwardSpeedMps());
        assertTrue(solver.groundState().reversing());
    }

    @Test
    void brakePedalStopsAForwardVehicle() {
        GroundPhysicsSolver solver = solver(GroundPhysicsConfig.defaultsFor(GroundProfile.RACE), 0f);
        for (int tick = 0; tick < 120; tick++) {
            solver.step(input(1f, 0f, false, false));
        }
        assertTrue(solver.groundState().forwardSpeedMps() > 25f);
        for (int tick = 0; tick < 80; tick++) {
            solver.step(input(0f, 0f, true, false));
        }
        assertTrue(solver.groundState().forwardSpeedMps() < 0.5f);
        assertTrue(solver.groundState().braking());
    }

    @Test
    void steeringSignFollowsTheRepositoryLeftPositiveConvention() {
        GroundPhysicsSolver left = solver(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), 0f);
        for (int tick = 0; tick < 80; tick++) {
            left.step(input(0.7f, 0f, false, false));
        }
        float yawBefore = left.yaw();
        for (int tick = 0; tick < 20; tick++) {
            left.step(input(0.5f, 1f, false, false));
        }
        assertTrue(left.yaw() < yawBefore, "positive steer is a left turn and must decrease yaw");

        GroundPhysicsSolver forward = solver(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), 0f);
        GroundPhysicsSolver reverse = solver(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), 0f);
        for (int tick = 0; tick < 80; tick++) {
            forward.step(input(0.7f, 0f, false, false));
            reverse.step(input(-1f, 0f, false, false));
        }
        for (int tick = 0; tick < 30; tick++) {
            forward.step(input(0.5f, 1f, false, false));
            reverse.step(input(-0.7f, 1f, false, false));
        }
        assertTrue(forward.yaw() < 0f, "forward left turn yaw=" + forward.yaw());
        assertTrue(reverse.yaw() > 0f, "reverse left steer must yaw the opposite way: " + reverse.yaw());
    }

    @Test
    void handbrakeProducesDriftAndReleaseNeverBoostsSpeed() {
        GroundPhysicsSolver drift = solver(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), 0f);
        GroundPhysicsSolver normal = solver(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), 0f);
        for (int tick = 0; tick < 120; tick++) {
            drift.step(input(1f, 0f, false, false));
            normal.step(input(1f, 0f, false, false));
        }
        float driftYawStart = drift.yaw();
        float normalYawStart = normal.yaw();
        for (int tick = 0; tick < 25; tick++) {
            drift.step(input(0f, 1f, false, true));
            normal.step(input(0f, 1f, false, false));
        }
        assertTrue(drift.groundState().drifting(), "handbrake turn must report drifting");
        assertTrue(Math.abs(drift.groundState().driftAngleDeg()) > 2f,
                "drift angle=" + drift.groundState().driftAngleDeg());
        float driftYawDelta = Math.abs(drift.yaw() - driftYawStart);
        float normalYawDelta = Math.abs(normal.yaw() - normalYawStart);
        assertTrue(driftYawDelta > normalYawDelta + 3f,
                "drift yaw gain missing: drift=" + driftYawDelta + " normal=" + normalYawDelta);

        float speedBeforeRelease = Math.abs(drift.groundState().forwardSpeedMps());
        for (int tick = 0; tick < 30; tick++) {
            float before = Math.abs(drift.groundState().forwardSpeedMps());
            drift.step(input(0f, 0f, false, false));
            assertTrue(Math.abs(drift.groundState().forwardSpeedMps()) <= before + 1.0E-3f,
                    "releasing the handbrake must never add speed");
        }
        assertTrue(Math.abs(drift.groundState().forwardSpeedMps()) <= speedBeforeRelease + 1.0E-3f);
        assertFalse(drift.groundState().drifting());
    }

    @Test
    void iceReducesGripAndOffroadIsLessSensitiveThanRace() {
        GroundTerrainSample stone = GroundTerrainSample.fourWheel(0.6f, 64f, 64f, 64f, 64f, false);
        GroundTerrainSample ice = GroundTerrainSample.fourWheel(0.98f, 64f, 64f, 64f, 64f, false);

        float stoneAngle = turnDriftAngle(GroundProfile.RACE, stone);
        float iceAngle = turnDriftAngle(GroundProfile.RACE, ice);
        assertTrue(iceAngle > stoneAngle + 1.5f,
                "ice must slide more than stone: ice=" + iceAngle + " stone=" + stoneAngle);

        float raceIceAngle = turnDriftAngle(GroundProfile.RACE, ice);
        float offroadIceAngle = turnDriftAngle(GroundProfile.OFFROAD, ice);
        assertTrue(offroadIceAngle < raceIceAngle - 0.5f,
                "OFFROAD must be less friction-sensitive than RACE: offroad=" + offroadIceAngle
                        + " race=" + raceIceAngle);
    }

    @Test
    void fourWheelHeightsDriveTerrainPitchAndRollWithSevenDegreeLimit() {
        GroundPhysicsSolver pitchSolver = solver(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), 0f);
        GroundTerrainSample frontHigh = GroundTerrainSample.fourWheel(0.6f,
                64.5f, 64.5f, 64.0f, 64.0f, false);
        pitchSolver.step(input(0f, 0f, false, false, frontHigh));
        float firstPitch = pitchSolver.pitch();
        assertTrue(firstPitch < -0.1f, "front-high slope must pitch the nose up: " + firstPitch);
        assertTrue(Math.abs(firstPitch) <= 7.01f, "terrain pitch step must stay <= 7 deg: " + firstPitch);
        float lastPitch = firstPitch;
        for (int tick = 1; tick < 20; tick++) {
            pitchSolver.step(input(0f, 0f, false, false, frontHigh));
            float nextPitch = pitchSolver.pitch();
            assertTrue(Math.abs(nextPitch - lastPitch) <= 7.01f,
                    "the soft attitude spring must keep the 7 deg/tick hard cap, tick=" + tick);
            lastPitch = nextPitch;
        }
        assertEquals(-10.88f, lastPitch, 1.0f,
                "the spring must settle on the true front-axle slope, pitch=" + lastPitch);

        GroundPhysicsSolver rollSolver = solver(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), 0f);
        GroundTerrainSample rightHigh = GroundTerrainSample.fourWheel(0.6f,
                64.0f, 64.5f, 64.0f, 64.5f, false);
        rollSolver.step(input(0f, 0f, false, false, rightHigh));
        float firstRoll = rollSolver.roll();
        assertTrue(firstRoll > 0.1f, "right-high slope must roll right-positive: " + firstRoll);
        assertTrue(Math.abs(firstRoll) <= 7.01f, "terrain roll step must stay <= 7 deg: " + firstRoll);
        for (int tick = 1; tick < 20; tick++) {
            rollSolver.step(input(0f, 0f, false, false, rightHigh));
        }
        assertEquals(18.43f, rollSolver.roll(), 1.2f,
                "the spring must settle on the true right-axle slope, roll=" + rollSolver.roll());
    }

    /**
     * P6-14: the same terrain step must settle fastest on RACE, moderately on STREET and slowest
     * on OFFROAD. This is the soft-suspension personality contract; none of it branches on a
     * vehicle id, only on the configured spring parameters.
     */
    @Test
    void terrainAttitudeTracksFastestOnRaceAndSoftestOnOffroad() {
        GroundProfile[] profiles = {GroundProfile.RACE, GroundProfile.STREET,
                GroundProfile.OFFROAD};
        double[] sampleDelta = {0.02, 0.5, 0.5};
        double[] settledRatio = new double[profiles.length];
        for (int index = 0; index < profiles.length; index++) {
            GroundPhysicsConfig config = GroundPhysicsConfig.defaultsFor(profiles[index]);
            GroundPhysicsSolver solver = solver(config, 0f);
            double delta = sampleDelta[index];
            GroundTerrainSample slope = GroundTerrainSample.fourWheel(0.6f,
                    (float) (GROUND_Y + delta), (float) (GROUND_Y + delta),
                    (float) GROUND_Y, (float) GROUND_Y, false);
            double target = Math.toDegrees(Math.atan2(delta, config.wheelbase()));
            for (int tick = 0; tick < 4; tick++) {
                solver.step(input(0f, 0f, false, false, slope));
            }
            settledRatio[index] = Math.abs(solver.pitch()) / target;
        }
        assertTrue(settledRatio[0] > settledRatio[1] + 0.02,
                "RACE must track the terrain faster than STREET: race=" + settledRatio[0]
                        + " street=" + settledRatio[1]);
        assertTrue(settledRatio[1] > settledRatio[2] + 0.04,
                "STREET must be stiffer than OFFROAD: street=" + settledRatio[1]
                        + " offroad=" + settledRatio[2]);
    }

    @Test
    void dynamicLoadPitchAndRollHaveTheCorrectSigns() {
        GroundPhysicsSolver solver = solver(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), 0f);
        for (int tick = 0; tick < 30; tick++) {
            solver.step(input(1f, 0f, false, false));
        }
        assertTrue(solver.groundState().bodyPitchDynDeg() < -0.2f,
                "acceleration must lift the nose: " + solver.groundState().bodyPitchDynDeg());
        float peakBrakePitch = Float.NEGATIVE_INFINITY;
        for (int tick = 0; tick < 20; tick++) {
            solver.step(input(0f, 0f, true, false));
            peakBrakePitch = Math.max(peakBrakePitch, solver.groundState().bodyPitchDynDeg());
        }
        assertTrue(peakBrakePitch > 0.5f, "braking must dip the nose: " + peakBrakePitch);

        GroundPhysicsSolver turning = solver(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), 0f);
        for (int tick = 0; tick < 90; tick++) {
            turning.step(input(1f, 0f, false, false));
        }
        for (int tick = 0; tick < 20; tick++) {
            turning.step(input(0.6f, 1f, false, false));
        }
        assertTrue(turning.groundState().bodyRollDynDeg() < -0.2f,
                "left turn must lean right-negative: " + turning.groundState().bodyRollDynDeg());
    }

    @Test
    void updateGroundContactNeverLiftsOntoAWallTallerThanStepHeight() {
        for (GroundProfile profile : new GroundProfile[] {GroundProfile.STREET,
                GroundProfile.RACE}) {
            GroundPhysicsConfig config = GroundPhysicsConfig.defaultsFor(profile);
            GroundPhysicsSolver fullBlock = new GroundPhysicsSolver(config,
                    0.0, GROUND_Y, 0.0, 0f);
            GroundTerrainSample wallTop = GroundTerrainSample.fourWheel(0.6f,
                    (float) GROUND_Y + 1.0f, (float) GROUND_Y + 1.0f,
                    (float) GROUND_Y + 1.0f, (float) GROUND_Y + 1.0f, false);
            fullBlock.step(input(0f, 0f, false, false, wallTop));
            assertEquals(GROUND_Y, fullBlock.y(), 0.031,
                    profile + " must never be pulled onto a 1.0 wall top");

            GroundPhysicsSolver halfSlab = new GroundPhysicsSolver(config,
                    0.0, GROUND_Y, 0.0, 0f);
            GroundTerrainSample halfTop = GroundTerrainSample.fourWheel(0.6f,
                    (float) GROUND_Y + 0.5f, (float) GROUND_Y + 0.5f,
                    (float) GROUND_Y + 0.5f, (float) GROUND_Y + 0.5f, false);
            halfSlab.step(input(0f, 0f, false, false, halfTop));
            if (profile == GroundProfile.RACE) {
                assertEquals(GROUND_Y, halfSlab.y(), 0.031,
                        "a 0.0-step RACE car must never snap onto a 0.5 half slab");
            }
        }
    }

    @Test
    void leavingACliffUsesRealGravityAndLandsSafely() {
        GroundPhysicsSolver solver = new GroundPhysicsSolver(
                GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), 0.0, 70.0, 0.0, 0f);
        solver.step(input(0f, 0f, false, false));
        assertFalse(solver.onGround(), "vehicle above the surface must be airborne");
        assertTrue(solver.vy() < 0.0, "airborne vehicle must fall");
        assertTrue(solver.y() > GROUND_Y, "must not teleport down in one tick");
        for (int tick = 0; tick < 120; tick++) {
            solver.step(input(0f, 0f, false, false));
        }
        assertEquals(GROUND_Y, solver.y(), 1.0E-6);
        assertTrue(solver.onGround());
        assertEquals(0.0, solver.vy(), 1.0E-9);
    }

    @Test
    void wheelSpinIntegratesWhileDrivingAndStopsAtRest() {
        GroundPhysicsSolver solver = solver(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), 0f);
        for (int tick = 0; tick < 40; tick++) {
            solver.step(input(1f, 0f, false, false));
        }
        assertTrue(solver.groundState().wheelSpinDeg() > 0f);
        for (int tick = 0; tick < 400; tick++) {
            solver.step(input(0f, 0f, false, false));
        }
        assertEquals(0.0, solver.groundState().forwardSpeedMps(), 0.01);
        float parkedSpin = solver.groundState().wheelSpinDeg();
        for (int tick = 0; tick < 20; tick++) {
            solver.step(input(0f, 0f, false, false));
        }
        assertEquals(parkedSpin, solver.groundState().wheelSpinDeg(), 1.0E-3f);
    }

    @Test
    void missingDriverOrFuelCutsDriveAndNeverSlidesAway() {
        GroundPhysicsSolver noDriver = solver(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), 0f);
        for (int tick = 0; tick < 100; tick++) {
            noDriver.step(new VehiclePhysicsInput(new VehicleInput(0, 1f, 0f, 0f, false), false,
                    false, false, GROUND_Y, false, 0f));
        }
        assertEquals(0.0, noDriver.speedBlocksPerTick(), 1.0E-9);
        assertEquals(0f, noDriver.engineTarget(), 1.0e-6f);

        GroundPhysicsSolver emptyTank = new GroundPhysicsSolver(
                GroundPhysicsConfig.defaultsFor(GroundProfile.STREET),
                new VehicleProperties(null), 100f, 1f, true, 100f, 1f, 4096.0,
                0.0, GROUND_Y, 0.0, 0f, 0f, 0f, 100f);
        for (int tick = 0; tick < 100; tick++) {
            emptyTank.step(input(1f, 0f, false, false));
        }
        assertEquals(0.0, emptyTank.speedBlocksPerTick(), 1.0E-9);
        assertEquals(0f, emptyTank.engineTarget(), 1.0e-6f);
    }

    @Test
    void handbrakeStopsAndParksAVehicle() {
        GroundPhysicsSolver solver = solver(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), 0f);
        for (int tick = 0; tick < 60; tick++) {
            solver.step(input(1f, 0f, false, false));
        }
        for (int tick = 0; tick < 200; tick++) {
            solver.step(input(0f, 0f, false, true));
        }
        assertEquals(0.0, solver.groundState().forwardSpeedMps(), 0.01);
        assertTrue(solver.groundState().handbraking());
    }

    @Test
    void launchControlHoldsThenReleasesFasterThanANormalStart() {
        GroundPhysicsSolver launch = solver(
                GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), 0f);
        for (int tick = 0; tick < 30; tick++) {
            launch.step(input(1f, 0f, false, true));
            assertEquals(0f, launch.groundState().forwardSpeedMps(), 1.0E-4f,
                    "handbrake launch charge must hold the car still");
        }
        assertEquals(1.0f, launch.groundState().launchCharge(), 0.01f);
        float chargedPitch = launch.groundState().bodyPitchDynDeg();

        GroundPhysicsSolver normal = solver(
                GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), 0f);
        normal.step(input(1f, 0f, false, false));
        float normalFirstTick = normal.groundState().forwardSpeedMps();

        launch.step(input(1f, 0f, false, false));
        float launched = launch.groundState().forwardSpeedMps();
        assertTrue(launched > normalFirstTick + 5f,
                "launch=" + launched + " normal=" + normalFirstTick);
        assertTrue(launched <= launch.config().maxForwardSpeed() + 1.0E-4f);
        assertEquals(0f, launch.groundState().launchCharge(), 1.0E-4f);
        assertTrue(launch.groundState().bodyPitchDynDeg() < -0.5f
                        || launch.pitch() < chargedPitch,
                "launch must add a short nose-up attitude");
    }

    @Test
    void releasingThrottleBeforeShiftCancelsTheLaunch() {
        GroundPhysicsSolver solver = solver(
                GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), 0f);
        for (int tick = 0; tick < 30; tick++) {
            solver.step(input(1f, 0f, false, true));
        }
        assertEquals(1.0f, solver.groundState().launchCharge(), 0.01f);
        for (int tick = 0; tick < 10; tick++) {
            solver.step(input(0f, 0f, false, true));
        }
        assertEquals(0f, solver.groundState().launchCharge(), 1.0E-4f);
        float speedBefore = solver.groundState().forwardSpeedMps();
        solver.step(input(0f, 0f, false, false));
        assertEquals(speedBefore, solver.groundState().forwardSpeedMps(), 0.1f,
                "a cancelled charge must never fire a surprise launch");
        assertTrue(Math.abs(solver.groundState().forwardSpeedMps()) < 0.1f);
    }

    @Test
    void launchControlCanBeDisabledByConfiguration() {
        GroundPhysicsConfig disabled = withoutLaunch(
                GroundPhysicsConfig.defaultsFor(GroundProfile.STREET));
        GroundPhysicsSolver solver = solver(disabled, 0f);
        for (int tick = 0; tick < 30; tick++) {
            solver.step(input(1f, 0f, false, true));
            assertEquals(0f, solver.groundState().launchCharge(), 1.0E-4f);
        }
        solver.step(input(1f, 0f, false, false));
        assertTrue(solver.groundState().forwardSpeedMps() < 2f,
                "disabled launch must only use the normal first-tick drive");
    }

    @Test
    void automaticTurnSignalsFollowLeftPositiveSteeringAndHoldForEightTicks() {
        GroundPhysicsSolver solver = solver(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), 0f);
        solver.step(input(0f, 1f, false, false));
        assertTrue(solver.groundState().turnLeft(), "A (+steer) must drive the left indicator");
        assertFalse(solver.groundState().turnRight());

        solver.step(input(0f, -1f, false, false));
        assertFalse(solver.groundState().turnLeft(), "reversing the wheel must switch sides at once");
        assertTrue(solver.groundState().turnRight(), "D (-steer) must drive the right indicator");

        for (int tick = 0; tick < 7; tick++) {
            solver.step(input(0f, 0f, false, false));
        }
        assertTrue(solver.groundState().turnRight(), "the 8-tick hold must survive 7 idle ticks");
        solver.step(input(0f, 0f, false, false));
        assertFalse(solver.groundState().turnRight(), "the indicator must switch off after the hold");
    }

    @Test
    void lowDurabilityDrivesHazardEvenWithoutADriver() {
        GroundPhysicsConfig config = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        GroundPhysicsSolver damaged = new GroundPhysicsSolver(config, new VehicleProperties(null),
                100f, 0f, false, 100f, 1f, 4096.0, 0.0, GROUND_Y, 0.0, 0f, 0f, 100f, 19.99f);
        damaged.step(new VehiclePhysicsInput(VehicleInput.idle(0), false, false, false,
                GROUND_Y, false, 0f, null));
        assertTrue(damaged.groundState().hazard(), "parked 19.99% durability must blink hazards");

        GroundPhysicsSolver healthy = new GroundPhysicsSolver(config, new VehicleProperties(null),
                100f, 0f, false, 100f, 1f, 4096.0, 0.0, GROUND_Y, 0.0, 0f, 0f, 100f, 20f);
        healthy.step(input(0f, 0f, false, false));
        assertFalse(healthy.groundState().hazard(), "exactly 20% is not below the hazard threshold");

        damaged.setHealth(60f);
        assertFalse(damaged.groundState().hazard(), "repairing above 20% must clear the hazard");
    }

    /**
     * P6-13: a zero-health ground vehicle is an {@code ACTIVE_DISABLED} wreck. It must never
     * accelerate again from W/Space, no matter how long the throttle is held.
     */
    @Test
    void zeroHealthGroundVehicleCannotAccelerateEvenWithFullThrottle() {
        GroundPhysicsConfig config = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        GroundPhysicsSolver wreck = new GroundPhysicsSolver(config, new VehicleProperties(null),
                100f, 0f, false, 100f, 1f, 4096.0, 0.0, GROUND_Y, 0.0, 0f, 0f, 0f, 0f);
        assertFalse(wreck.isPowered());
        for (int tick = 0; tick < 120; tick++) {
            wreck.step(input(1f, 0f, false, false));
        }
        assertEquals(0.0, wreck.speedBlocksPerTick(), 1.0E-9);
        assertEquals(0f, wreck.engineTarget(), 1.0E-6f);
    }

    /**
     * P6-13 contract boundary: the solver only applies water drag. Turning a waterlogged ground
     * vehicle into a zero-health wreck is server-runtime policy ({@code GroundWaterProbe} +
     * {@code VehicleRuntime}), so the solver must never lose health just from the water flag.
     */
    @Test
    void theInWaterFlagOnlySlowsTheGroundVehicleAndNeverDamagesIt() {
        GroundPhysicsConfig config = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        GroundPhysicsSolver wet = solver(config, 0f);
        GroundPhysicsSolver dry = solver(config, 0f);
        GroundTerrainSample water = GroundTerrainSample.fourWheel(0.6f,
                (float) GROUND_Y, (float) GROUND_Y, (float) GROUND_Y, (float) GROUND_Y, true);
        for (int tick = 0; tick < 140; tick++) {
            wet.step(input(1f, 0f, false, false, water));
            dry.step(input(1f, 0f, false, false));
        }
        assertEquals(100f, wet.health(), 1.0E-4f, "the solver must never self-damage in water");
        assertTrue(wet.groundState().forwardSpeedMps()
                        < dry.groundState().forwardSpeedMps() - 5f,
                "water must still cost speed: wet=" + wet.groundState().forwardSpeedMps()
                        + " dry=" + dry.groundState().forwardSpeedMps());
    }

    /** P6-13: a yaw clipped by the collision guard must decay the held wheel angle next tick. */
    @Test
    void clippedYawConvergesTheSteeringInsteadOfRatcheting() {
        GroundPhysicsConfig config = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        GroundPhysicsSolver clipped = solver(config, 0f);
        GroundPhysicsSolver free = solver(config, 0f);
        for (int tick = 0; tick < 20; tick++) {
            clipped.step(input(0f, 1f, false, false));
            free.step(input(0f, 0f, false, false));
        }
        for (int tick = 0; tick < 20; tick++) {
            free.step(input(0f, 1f, false, false));
        }
        float before = clipped.groundState().steeringWheelNorm();
        clipped.setYaw(clipped.yaw() - 3f);
        clipped.step(input(0f, 1f, false, false));
        free.step(input(0f, 1f, false, false));
        assertTrue(clipped.groundState().steeringWheelNorm() < before,
                "clipped=" + clipped.groundState().steeringWheelNorm() + " before=" + before);
        assertTrue(clipped.groundState().steeringWheelNorm()
                        < free.groundState().steeringWheelNorm() - 0.2f,
                "clipped=" + clipped.groundState().steeringWheelNorm()
                        + " free=" + free.groundState().steeringWheelNorm());
    }

    /**
     * BUG 1 regression: three layers of fallen sand cover the feet. The pre-fix scan returned
     * {@code -64} (void) and gravity pulled the car through the terrain; the buried-aware scan
     * must hold the exact feet height indefinitely.
     */
    @Test
    void buriedVehicleHoldsItsFeetAndNeverFallsThroughTheWorld() {
        Map<Integer, Double> sand = Map.of(66, 67.0, 65, 66.0, 64, 65.0);
        double support = GroundScan.findExactSupportTop(GROUND_Y, -64, 67,
                y -> sand.getOrDefault(y, Double.NaN), 0.25, true);
        assertEquals(GROUND_Y, support, 1.0E-9);
        GroundTerrainSample buried = GroundTerrainSample.fourWheel(0.6f,
                (float) support, (float) support, (float) support, (float) support, false);

        GroundPhysicsSolver car = solver(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), 0f);
        for (int tick = 0; tick < 200; tick++) {
            car.step(input(0f, 0f, false, false, buried));
            assertEquals(GROUND_Y, car.y(), 1.0E-9,
                    "a buried car must not sink through the block, tick=" + tick);
        }
        assertEquals(0.0, car.vy(), 1.0E-9);
        assertTrue(car.onGround());
    }

    /** A genuine cliff still uses real gravity; the BUG 1 fix must not freeze airborne cars. */
    @Test
    void realCliffStillFallsNaturally() {
        GroundTerrainSample voidColumn = GroundTerrainSample.fourWheel(0.6f,
                -64f, -64f, -64f, -64f, false);
        GroundPhysicsSolver car = solver(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), 0f);
        for (int tick = 0; tick < 80; tick++) {
            car.step(input(0f, 0f, false, false, voidColumn));
        }
        assertFalse(car.onGround(), "an unsupported column must remain airborne");
        assertTrue(car.y() < GROUND_Y - 1.0, "a real cliff must keep falling, y=" + car.y());
    }

    private static GroundPhysicsConfig withoutLaunch(GroundPhysicsConfig d) {
        return new GroundPhysicsConfig(d.profile(), d.stepHeight(), d.maxForwardSpeed(),
                d.maxReverseSpeed(), d.acceleration(), d.braking(), d.engineBraking(),
                d.handbrakeDecel(), d.turnRateMax(), d.turnRateHighSpeedFactor(),
                d.steeringSmoothing(), d.grip(), d.driftGrip(), d.driftYawGain(),
                d.surfaceFrictionSensitivity(), d.suspensionTravel(), d.suspensionStiffness(),
                d.suspensionDamping(), d.bodyPitchFactor(),
                d.bodyRollFactor(), d.massKg(), d.rollingResistance(), d.dragCoefficient(),
                d.steeringDeadzone(), d.climbSpeed(), d.wheelRadius(), d.wheelbase(),
                d.trackWidth(), d.maxPitchDeg(), d.maxRollDeg(), d.wheelPositions(),
                d.bodyLength(), false, d.launchChargeSeconds(), d.launchSpeedRatio());
    }

    private static float speedAfterThrottle(GroundProfile profile, int ticks) {
        GroundPhysicsSolver solver = solver(GroundPhysicsConfig.defaultsFor(profile), 0f);
        for (int tick = 0; tick < ticks; tick++) {
            solver.step(input(1f, 0f, false, false));
        }
        return solver.groundState().forwardSpeedMps();
    }

    private static float turnDriftAngle(GroundProfile profile, GroundTerrainSample sample) {
        GroundPhysicsSolver solver = solver(GroundPhysicsConfig.defaultsFor(profile), 0f);
        for (int tick = 0; tick < 400; tick++) {
            solver.step(input(1f, 0f, false, false, sample));
            if (solver.groundState().forwardSpeedMps() >= 15f) {
                break;
            }
        }
        for (int tick = 0; tick < 20; tick++) {
            solver.step(input(0.4f, 1f, false, false, sample));
        }
        return Math.abs(solver.groundState().driftAngleDeg());
    }

    private static GroundPhysicsSolver solver(GroundPhysicsConfig config, float yaw) {
        return new GroundPhysicsSolver(config, 0.0, GROUND_Y, 0.0, yaw);
    }

    private static VehiclePhysicsInput input(float throttle, float steer, boolean brake,
                                             boolean handbrake) {
        return input(throttle, steer, brake, handbrake, null);
    }

    private static VehiclePhysicsInput input(float throttle, float steer, boolean brake,
                                             boolean handbrake, GroundTerrainSample sample) {
        double groundY = sample == null ? GROUND_Y : sample.averageHeight();
        return new VehiclePhysicsInput(new VehicleInput(0, throttle, steer, 0f, brake, handbrake),
                true, false, false, groundY, false, 0f, sample);
    }
}
