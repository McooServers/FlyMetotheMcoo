package dev.flymetothemcoo.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.ia.AfterburnerConfig;
import dev.flymetothemcoo.core.ia.BoundingBoxDescriptor;
import dev.flymetothemcoo.core.ia.FlightSimulatorConfig;
import dev.flymetothemcoo.core.ia.ModelConfig;
import dev.flymetothemcoo.core.ia.SeatCameraConfig;
import dev.flymetothemcoo.core.ia.VehicleProperties;
import dev.flymetothemcoo.core.physics.AirPhysicsSolver;
import dev.flymetothemcoo.core.physics.GroundPhysicsConfig;
import dev.flymetothemcoo.core.physics.GroundScan;
import dev.flymetothemcoo.core.physics.GroundPhysicsSolver;
import dev.flymetothemcoo.core.physics.GroundProfile;
import dev.flymetothemcoo.core.physics.VehiclePhysicsInput;
import dev.flymetothemcoo.core.physics.VehiclePhysicsSolver;
import dev.flymetothemcoo.core.physics.VehiclePhysicsSolverRegistry;
import dev.flymetothemcoo.core.physics.VehiclePhysicsState;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AirPhysicsSolverTest {
    private static final float MAX_FUEL = 100f;
    private static final float MAX_HEALTH = 100f;
    private static final AfterburnerConfig TEST_AFTERBURNER =
            new AfterburnerConfig(true, 1.5f, 2.0f, 0.0f);

    private static final VehicleProperties TEST_PROPS = VehicleProperties.bambooHopperDefaults()
            .withOverrides(Map.of(
                    "acceleration", 10.0f,
                    "pitchSpeed", 0.0f,
                    "stabilizer", 0.0f,
                    "verticalSpeed", 0.05f,
                    "yawSpeed", 0.15f));

    private static final VehicleProperties HELI_PROPS = TEST_PROPS.withOverrides(Map.of(
            "glideFactor", 0.0f,
            "wind", 0.0f,
            "verticalDecay", 1.0f));

    private static final VehicleProperties HELI_FEEL_PROPS = HELI_PROPS.withOverrides(Map.of(
            "friction", 0.0f,
            "horizontalDecay", 1.0f,
            "verticalDecay", 1.0f,
            "verticalSpeed", 0.0f,
            "engineSpeed", 0.0f,
            "rollFactor", 25.0f,
            "helicopterTiltResponse", 1.35f,
            "stabilizer", 0.3f));

    private static final VehicleProperties HELI_DRAG_PROPS = HELI_PROPS.withOverrides(Map.of(
            "friction", 0.015f,
            "horizontalDecay", 0.9f,
            "verticalDecay", 1.0f,
            "engineSpeed", 0.0f,
            "rollFactor", 25.0f,
            "helicopterTiltResponse", 1.35f,
            "stabilizer", 0.3f));

    private static final VehicleProperties HIGH_SPEED_PROPS = HELI_PROPS.withOverrides(Map.of(
            "friction", 0.0f,
            "horizontalDecay", 1.0f,
            "verticalDecay", 1.0f,
            "engineSpeed", 0.25f,
            "lift", 0.2f,
            "rollFactor", 30.0f,
            "stabilizer", 0.0f));

    @Test
    void officialIaBambooHopperAndBiplaneTakeOffAndLand() {
        VehicleProperties[] variants = {
                VehicleProperties.bambooHopperDefaults(),
                VehicleProperties.biplaneDefaults()
        };
        for (VehicleProperties properties : variants) {
            AirPhysicsSolver solver = airSolver(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE,
                    properties, 1.5f, 64.0, 64.0, 256.0, AfterburnerConfig.DISABLED);
            for (int tick = 0; tick < 200; tick++) {
                float pitchInput = solver.onGround() ? 0f : tick < 120 ? -0.35f : 0f;
                step(solver, tick, 1f, 0f, pitchInput, false, 64.0, false, 0f);
            }
            assertFalse(solver.onGround(), "IA fixed-wing must lift off with sustained throttle");
            assertTrue(solver.y() > 65.0, "aircraft should gain altitude");
            assertTrue(solver.speedMetersPerSecond() > 5.0, "airspeed should be meaningful");
            assertTrue(solver.fuel() < MAX_FUEL, "engine should consume fuel");

            solver.setFuel(0f);
            assertFalse(solver.isPowered());
            for (int tick = 200; tick < 1600 && !solver.onGround(); tick++) {
                step(solver, tick, 1f, 0f, 0f, false, 64.0, false, 0f);
            }
            assertTrue(solver.onGround(), "unpowered fixed-wing should glide down and land");
            assertEquals(64.0, solver.y(), 0.05);
        }
    }

    @Test
    void configuredRunwayDistanceControlsTakeoffAndFullStop() {
        for (float takeoffDistance : new float[]{45f, 90f}) {
            float brakeDistance = takeoffDistance - 10f;
            AirPhysicsSolver solver = runwaySolver(takeoffDistance, brakeDistance);
            for (int tick = 0; tick < 600 && solver.onGround(); tick++) {
                step(solver, tick, 1f, 0f, 0f, false, 64.0, true, 0f);
            }
            assertFalse(solver.onGround());
            assertEquals(takeoffDistance, solver.z(), 3.0);
            assertFalse(solver.afterburnerActive(), "afterburner must not shorten the calibrated run");
            assertEquals(1.4, solver.vz(), 0.001);

            double touchdownZ = solver.z();
            solver.resolveCollision(solver.x(), 64.0, touchdownZ, 1.0, 0.0, 1.0, true);
            for (int tick = 0; tick < 300; tick++) {
                step(solver, tick, -1f, 0f, 0f, true, 64.0, false, 0f);
                assertTrue(solver.onGround());
            }
            assertEquals(brakeDistance, solver.z() - touchdownZ, 1.0);
            assertEquals(0.0, solver.speedBlocksPerTick());
        }
    }

    @Test
    void fixedWingCanDelayRotationAndAbortRunwayRoll() {
        AirPhysicsSolver solver = runwaySolver(45f, 35f);
        for (int tick = 0; tick < 140; tick++) {
            step(solver, tick, 1f, 0f, 1f, false, 64.0, false, 0f);
        }
        assertTrue(solver.onGround(), "nose-down input must delay rotation");
        assertEquals(1.4, solver.vz(), 0.001);
        double coastStart = solver.z();
        step(solver, 140, -1f, 0f, 0f, true, 64.0, false, 0f);
        double brakedSpeed = solver.vz();
        step(solver, 141, 0f, 0f, 0f, false, 64.0, false, 0f);
        assertTrue(solver.vz() < brakedSpeed, "neutral input must coast after reducing throttle");
        solver.setFuel(0f);
        for (int tick = 142; tick < 300; tick++) {
            step(solver, tick, 1f, 0f, 0f, false, 64.0, false, 0f);
        }
        assertTrue(solver.onGround());
        assertEquals(35.0, solver.z() - coastStart, 2.0);
        assertEquals(0.0, solver.speedBlocksPerTick());
    }

    private static AirPhysicsSolver runwaySolver(float takeoffDistance, float brakeDistance) {
        var properties = VehicleProperties.biplaneDefaults().withOverrides(Map.of("wind", 0f,
                "engineSpeed", 0.08f, "groundTaxiSpeed", 4.5f,
                "takeoffRollDistance", takeoffDistance, "landingBrakeDistance", brakeDistance));
        return airSolver(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE,
                properties, 1.5f, 64.0, 64.0, 256.0, TEST_AFTERBURNER);
    }

    @Test
    void fourFlightProfilesHaveDistinctControlSignatures() {
        AirPhysicsSolver airplane = airSolver(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE,
                TEST_PROPS, 0.05f, 100.0, 64.0, 512.0, AfterburnerConfig.DISABLED);
        AirPhysicsSolver airship = airSolver(VehicleDefinition.FLIGHT_PROFILE_AIRSHIP,
                TEST_PROPS, 0.05f, 100.0, 64.0, 512.0, AfterburnerConfig.DISABLED);
        AirPhysicsSolver rotor = airSolver(VehicleDefinition.FLIGHT_PROFILE_ROTORCRAFT,
                TEST_PROPS, 0.05f, 100.0, 64.0, 512.0, AfterburnerConfig.DISABLED);
        AirPhysicsSolver quad = airSolver(VehicleDefinition.FLIGHT_PROFILE_QUADCOPTER,
                TEST_PROPS, 0.05f, 100.0, 64.0, 512.0, AfterburnerConfig.DISABLED);

        for (int tick = 0; tick < 160; tick++) {
            step(airplane, tick, 0f, 0f, 0f, false, 64.0, false, 0f);
            step(airship, tick, 1f, 0f, 0f, false, 64.0, false, 0f);
            step(rotor, tick, 0f, 0f, 0f, false, 64.0, false, 0f);
            step(quad, tick, 1f, 0f, 0f, false, 64.0, false, 30f);
        }
        assertTrue(airplane.y() < 99.0, "fixed-wing without airspeed must sink");
        assertTrue(airship.y() > 100.5, "airship vertical thrust should climb");
        assertTrue(rotor.y() < 100.0, "rotorcraft must spool the rotor before climbing");
        assertTrue(quad.y() > 100.5, "quadcopter should hover/climb");
        assertTrue(Math.abs(wrap(quad.yaw() - 30f)) < 25f, "quadcopter should follow pilot head yaw");

        double rotorY = rotor.y();
        double quadX = quad.x();
        for (int tick = 160; tick < 320; tick++) {
            step(rotor, tick, 1f, 0f, 1f, false, 64.0, false, 0f);
            step(quad, tick, 1f, 1f, 0f, false, 64.0, false, 30f);
        }
        assertTrue(rotor.y() > rotorY + 0.5, "spooled rotorcraft should climb under collective");
        assertTrue(quad.x() > quadX + 0.5, "quadcopter lateral input should translate sideways");
        assertEquals(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, airplane.flightProfile());
        assertEquals(VehicleDefinition.FLIGHT_PROFILE_AIRSHIP, airship.flightProfile());
        assertEquals(VehicleDefinition.FLIGHT_PROFILE_ROTORCRAFT, rotor.flightProfile());
        assertEquals(VehicleDefinition.FLIGHT_PROFILE_QUADCOPTER, quad.flightProfile());
    }

    @Test
    void afterburnerIncreasesSpeedAndFuelBurnButRespectsFuelGate() {
        VehicleProperties properties = VehicleProperties.biplaneDefaults();
        AirPhysicsSolver withAfterburner = airSolver(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE,
                properties, 0.2f, 120.0, 64.0, 1000.0, TEST_AFTERBURNER);
        AirPhysicsSolver disabled = airSolver(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE,
                properties, 0.2f, 120.0, 64.0, 1000.0, AfterburnerConfig.DISABLED);
        for (int tick = 0; tick < 240; tick++) {
            step(withAfterburner, tick, 1f, 0f, -0.15f, false, 64.0, true, 0f);
            step(disabled, tick, 1f, 0f, -0.15f, false, 64.0, true, 0f);
        }
        assertTrue(withAfterburner.afterburnerActive());
        assertFalse(disabled.afterburnerActive());
        assertTrue(withAfterburner.speedBlocksPerTick() > disabled.speedBlocksPerTick(),
                "afterburner must raise effective propulsion/top speed");
        assertTrue(withAfterburner.fuel() < disabled.fuel(), "afterburner must burn more fuel");
        assertTrue(withAfterburner.lastTickFuelConsumed()
                        > disabled.lastTickFuelConsumed() * 1.5f,
                "fuel multiplier must reach per-tick accounting");

        withAfterburner.setFuel(0f);
        step(withAfterburner, 999, 1f, 0f, -0.15f, false, 64.0, true, 0f);
        assertFalse(withAfterburner.afterburnerActive(), "no fuel must disable afterburner");
        assertEquals(0f, withAfterburner.lastTickFuelConsumed(), 0.0001f);
        assertEquals(0f, withAfterburner.fuel(), 0.0001f);
    }

    @Test
    void distanceBasedFuelMatchesBlocksPerFuelForBiplaneAndBambooHopper() {
        FlightFuelResult biplane = flyDistanceBurn(VehicleProperties.biplaneDefaults(),
                VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, 100f, 40f, 220);
        assertTrue(biplane.distance() > 20.0, "biplane must actually travel");
        assertTrue(biplane.consumed() > 0f, "powered distance flight must burn fuel");
        assertRate(1.0 / 40.0, biplane.consumed() / biplane.distance());

        FlightFuelResult bamboo = flyDistanceBurn(VehicleProperties.bambooHopperDefaults(),
                VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, 150f, 30f, 220);
        assertTrue(bamboo.distance() > 20.0, "bamboo hopper must actually travel");
        assertTrue(bamboo.consumed() > 0f, "powered distance flight must burn fuel");
        assertRate(1.0 / 30.0, bamboo.consumed() / bamboo.distance());
    }

    @Test
    void glidingWithEngineTargetZeroBurnsNoFuel() {
        AirPhysicsSolver solver = distanceSolver(VehicleProperties.biplaneDefaults(),
                VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, 100f, 40f);
        for (int tick = 0; tick < 160; tick++) {
            float pitchInput = solver.onGround() ? 0f : -0.35f;
            step(solver, tick, 1f, 0f, pitchInput, false, 64.0, false, 0f);
        }
        assertFalse(solver.onGround(), "must be airborne before gliding");

        // Losing control clears the throttle target without turning the engine off.
        solver.step(new VehiclePhysicsInput(new VehicleInput(1000, 0f, 0f, 0f, false), false,
                false, false, 64.0, false, 0f));
        assertEquals(0f, solver.engineTarget(), 1.0E-6);
        assertTrue(solver.isPowered(), "gliding still has fuel in the tank");
        assertEquals(0f, solver.lastTickFuelConsumed(), 1.0E-6);
        for (int tick = 1001; tick < 1100; tick++) {
            solver.step(new VehiclePhysicsInput(new VehicleInput(tick, 0f, 0f, 0f, false), false,
                    false, false, 64.0, false, 0f));
            assertEquals(0f, solver.lastTickFuelConsumed(), 1.0E-6);
        }
    }

    @Test
    void afterburnerMultipliesDistanceBasedFuelBurn() {
        FlightFuelResult normal = flyDistanceBurn(VehicleProperties.biplaneDefaults(),
                VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, 100f, 40f, 220);
        FlightFuelResult boosted = flyDistanceBurn(VehicleProperties.biplaneDefaults(),
                VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, 100f, 40f, TEST_AFTERBURNER, 220, true);

        assertTrue(boosted.solver().afterburnerActive(), "afterburner should light up in flight");
        double normalRate = normal.consumed() / normal.distance();
        double boostedRate = boosted.consumed() / boosted.distance();
        assertRate(1.0 / 40.0, normalRate);
        assertRate(2.0 / 40.0, boostedRate);
        assertEquals(normalRate * 2.0, boostedRate, normalRate * 0.12,
                "afterburner must scale distance fuel burn by its fuel multiplier");
    }

    @Test
    void absoluteAltitudeCeilingHoldsForEveryProfileIncludingAfterburner() {
        double ceiling = 80.0;
        for (String profile : VehicleDefinition.AIR_FLIGHT_PROFILES) {
            AirPhysicsSolver solver = airSolver(profile, TEST_PROPS, 0.05f, 79.0, 64.0,
                    ceiling, TEST_AFTERBURNER);
            for (int tick = 0; tick < 500; tick++) {
                float throttle;
                float steer;
                float pitch;
                if (VehicleDefinition.FLIGHT_PROFILE_AIRPLANE.equals(profile)) {
                    throttle = 1f;
                    steer = 0f;
                    pitch = -0.5f;
                } else if (VehicleDefinition.FLIGHT_PROFILE_ROTORCRAFT.equals(profile)) {
                    throttle = tick < 140 ? 0f : 1f;
                    steer = 0f;
                    pitch = tick < 140 ? 1f : 0f;
                } else {
                    throttle = 1f;
                    steer = 0f;
                    pitch = 0f;
                }
                step(solver, tick, throttle, steer, pitch, false, 64.0, true, 0f);
                assertTrue(solver.y() <= ceiling + 1.0E-6,
                        profile + " exceeded max_y at tick " + tick + ": " + solver.y());
            }
        }
    }

    @Test
    void waterAndLavaFrictionAreAppliedInIaOrder() {
        VehicleProperties properties = VehicleProperties.biplaneDefaults();
        AirPhysicsSolver air = airSolverWithHorizontalVelocity(properties);
        AirPhysicsSolver water = airSolverWithHorizontalVelocity(properties);
        AirPhysicsSolver lava = airSolverWithHorizontalVelocity(properties);
        step(air, 0, 0f, 0f, 0f, false, 64.0, false, false, false);
        step(water, 0, 0f, 0f, 0f, false, 64.0, false, true, false);
        step(lava, 0, 0f, 0f, 0f, false, 64.0, false, false, true);
        double airSpeed = Math.abs(air.vx());
        double waterSpeed = Math.abs(water.vx());
        double lavaSpeed = Math.abs(lava.vx());
        assertTrue(lavaSpeed < waterSpeed, "lavaFriction must decelerate faster than water");
        assertTrue(waterSpeed < airSpeed, "waterFriction must decelerate faster than air");
    }

    @Test
    void groundSolverLandsSlidesAndRespectsCaps() {
        GroundPhysicsSolver solver = new GroundPhysicsSolver(
                GroundPhysicsConfig.defaultsFor(GroundProfile.STREET),
                VehicleProperties.bambooHopperDefaults(), MAX_FUEL, 1.5f, true, MAX_HEALTH, 1f,
                70.0, 0.0, 80.0, 0.0, 0f, 0f, MAX_FUEL, MAX_HEALTH);
        for (int tick = 0; tick < 80; tick++) {
            solver.step(new VehiclePhysicsInput(VehicleInput.idle(tick), false, false, false,
                    64.0, false, 0f));
        }
        assertEquals(64.0, solver.y(), 1.0E-6);
        assertTrue(solver.onGround());
        assertEquals(0.0, solver.speedBlocksPerTick(), 1.0E-9);
        assertEquals(MAX_FUEL, solver.fuel(), 1.0E-6);

        float startFuel = solver.fuel();
        for (int tick = 80; tick < 140; tick++) {
            step(solver, tick, 1f, 1f, 0f, false, 64.0, false, 0f);
        }
        assertTrue(solver.speedBlocksPerTick() > 0.01, "throttle should push the ground vehicle");
        assertTrue(Math.abs(solver.yaw()) > 1.0, "steering should turn the ground vehicle");
        assertTrue(solver.fuel() < startFuel, "powered ground movement should consume fuel");
        assertTrue(solver.lastTickDistanceMoved() >= 0.0);

        for (int tick = 140; tick < 400; tick++) {
            step(solver, tick, 0f, 0f, 0f, true, 64.0, false, 0f);
        }
        assertTrue(solver.speedBlocksPerTick() < 0.01, "ground friction/brake should stop the slide");

        GroundPhysicsSolver capped = new GroundPhysicsSolver(
                GroundPhysicsConfig.defaultsFor(GroundProfile.STREET),
                VehicleProperties.bambooHopperDefaults(), MAX_FUEL, 1.5f, true, MAX_HEALTH, 1f,
                60.0, 0.0, 80.0, 0.0, 0f, 0f, MAX_FUEL, MAX_HEALTH);
        for (int tick = 0; tick < 40; tick++) {
            capped.step(new VehiclePhysicsInput(VehicleInput.idle(tick), false, false, false,
                    64.0, false, 0f));
        }
        assertTrue(capped.y() <= 60.0, "GROUND must still obey the absolute Y ceiling");
    }

    @Test
    void registrySelectsSolverByTypeAndProfileWithoutIdBranches() {
        VehiclePhysicsSolverRegistry registry = VehiclePhysicsSolverRegistry.defaults();
        VehicleInstance instance = VehicleInstance.create("test:whatever", UUID.randomUUID(),
                MAX_HEALTH, MAX_FUEL, "minecraft:overworld", 0.0, 64.0, 0.0);

        VehicleDefinition airship = definition("test:one", VehicleType.AIR,
                VehicleDefinition.FLIGHT_PROFILE_AIRSHIP);
        VehicleDefinition quad = definition("test:two", VehicleType.AIR,
                VehicleDefinition.FLIGHT_PROFILE_QUADCOPTER);
        VehicleDefinition ground = definition("test:three", VehicleType.GROUND,
                VehicleDefinition.FLIGHT_PROFILE_GROUND_BASIC);

        VehiclePhysicsSolver airshipSolver = registry.create(airship, instance);
        VehiclePhysicsSolver quadSolver = registry.create(quad, instance);
        VehiclePhysicsSolver groundSolver = registry.create(ground, instance);
        assertInstanceOf(AirPhysicsSolver.class, airshipSolver);
        assertInstanceOf(AirPhysicsSolver.class, quadSolver);
        assertInstanceOf(GroundPhysicsSolver.class, groundSolver);
        assertEquals(VehicleDefinition.FLIGHT_PROFILE_AIRSHIP,
                ((AirPhysicsSolver) airshipSolver).flightProfile());
        assertEquals(VehicleDefinition.FLIGHT_PROFILE_QUADCOPTER,
                ((AirPhysicsSolver) quadSolver).flightProfile());
        assertEquals(VehicleType.AIR, airshipSolver.type());
        assertEquals(VehicleType.GROUND, groundSolver.type());
        assertNotEquals(airship.id(), quad.id());
    }

    @Test
    void helicopterAutoThrottleRampsUpAndIdlesWhenUnmanned() {
        VehicleProperties properties = HELI_PROPS.withOverrides(Map.of(
                "helicopterAutoThrottle", 1.0f,
                "helicopterSpinUpSeconds", 2.0f,
                "engineSpeed", 0.12f,
                "verticalSpeed", 0.05f));
        AirPhysicsSolver heli = new AirPhysicsSolver(properties,
                VehicleDefinition.FLIGHT_PROFILE_HELICOPTER, MAX_FUEL, 1.5f, true,
                MAX_HEALTH, 1f, 512.0, 0.0, 64.0, 0.0, 0f, 0f, MAX_FUEL, MAX_HEALTH,
                AfterburnerConfig.DISABLED, 0f, 10f);
        step(heli, 0, 1f, 0f, 0f, false, 64.0, false, 0f);
        assertTrue(heli.engineTarget() > 0f && heli.engineTarget() < 0.1f,
                "pilot boarding must start the rotor below full throttle, got "
                        + heli.engineTarget());
        for (int tick = 1; tick < 39; tick++) {
            step(heli, tick, 1f, 0f, 0f, false, 64.0, false, 0f);
        }
        assertTrue(heli.engineTarget() > 0.9f && heli.engineTarget() < 1f,
                "2 second spin-up should be nearly complete at tick 39, got "
                        + heli.engineTarget());
        for (int tick = 39; tick < 80; tick++) {
            step(heli, tick, 1f, 0f, 0f, false, 64.0, false, 0f);
        }
        assertEquals(1f, heli.engineTarget(), 1.0E-6f);

        float powered = heli.enginePower();
        assertTrue(powered > 0.5f);
        // Dismount: no pilot means hasControl=false and the governor must return to idle.
        heli.step(new VehiclePhysicsInput(new VehicleInput(80, 0f, 0f, 0f, false),
                false, false, false, 64.0, false, 0f));
        assertEquals(0f, heli.engineTarget(), 1.0E-6f, "unmanned rotor throttle must be zero");
        assertTrue(heli.enginePower() < powered,
                "engine power must decay once the pilot leaves");
        for (int tick = 81; tick < 200; tick++) {
            heli.step(new VehiclePhysicsInput(new VehicleInput(tick, 0f, 0f, 0f, false),
                    false, false, false, 64.0, false, 0f));
        }
        assertTrue(heli.enginePower() < 0.02f,
                "unmanned helicopter must not keep idling at full RPM, got "
                        + heli.enginePower());
    }

    @Test
    void helicopterTiltAndStrafeConfigIncreaseAgilityWithoutDestabilizing() {
        VehicleProperties agile = HELI_PROPS.withOverrides(Map.of(
                "helicopterTiltResponse", 1.5f,
                "helicopterStrafeSpeed", 0.12f,
                "helicopterForwardBoost", 1.2f,
                "engineSpeed", 0.12f,
                "verticalSpeed", 0.05f,
                "rollFactor", 25.0f));
        AirPhysicsSolver heli = new AirPhysicsSolver(agile,
                VehicleDefinition.FLIGHT_PROFILE_HELICOPTER, MAX_FUEL, 1.5f, true,
                MAX_HEALTH, 1f, 512.0, 0.0, 64.0, 0.0, 0f, 0f, MAX_FUEL, MAX_HEALTH,
                AfterburnerConfig.DISABLED, 0f, 10f);
        AirPhysicsSolver baseline = helicopterSolver(10f, 0f);
        for (int tick = 0; tick < 80; tick++) {
            step(heli, tick, 1f, 0f, 0f, false, 64.0, false, 0f);
            step(baseline, tick, 1f, 0f, 0f, false, 64.0, false, 0f);
        }
        assertFalse(heli.onGround(), "rotor must lift off before lateral agility applies");
        double startX = heli.x();
        double baselineX = baseline.x();
        for (int tick = 80; tick < 140; tick++) {
            step(heli, tick, 1f, 1f, 0f, false, 64.0, false, 0f);
            step(baseline, tick, 1f, 0f, 0f, false, 64.0, false, 0f);
        }
        assertTrue(Math.abs(heli.roll()) > 1.0f, "configured tilt response must bank the hull");
        assertTrue(Math.abs(heli.x() - startX) > 0.1,
                "configured strafe speed must translate the helicopter sideways");
        assertTrue(Math.abs(heli.x() - startX) > Math.abs(baseline.x() - baselineX),
                "strafe must add lateral displacement beyond the baseline");
        assertTrue(Math.abs(heli.roll()) <= AirPhysicsSolver.MAX_PITCH_DEGREES,
                "agility tuning must remain within the stable attitude envelope");
    }

    @Test
    void helicopterCollectiveHoverAndHighPowerForwardFlight() {
        AirPhysicsSolver heli = helicopterSolver(100.0f, 0.0f);
        for (int tick = 0; tick < 40; tick++) {
            step(heli, tick, 1f, 0f, 0f, false, 64.0, false, 0f);
        }
        assertEquals(VehicleDefinition.FLIGHT_PROFILE_HELICOPTER, heli.flightProfile());
        assertEquals(1f, heli.engineTarget(), 1.0E-6);
        assertTrue(heli.enginePower() > 0.9f, "helicopter must maintain working RPM");
        assertTrue(heli.y() > 64.5, "collective must lift the helicopter");
        assertTrue(heli.speedBlocksPerTick() > 0.0, "vertical speed must accumulate");

        double hoverY = heli.y();
        for (int tick = 40; tick < 60; tick++) {
            step(heli, tick, 0f, 0f, 0f, false, 64.0, false, 0f);
        }
        assertTrue(heli.y() > hoverY,
                "at full RPM with zero collective gravity is cancelled and upward momentum remains");

        AirPhysicsSolver hover = hoveringHelicopterSolver();
        for (int tick = 0; tick < 30; tick++) {
            step(hover, tick, 0f, 0f, 0f, false, 0.0, false, 0f);
        }
        assertEquals(100.0, hover.y(), 1.0E-6,
                "zero vertical velocity at full RPM must hold an exact hover");

        double startZ = heli.z();
        for (int tick = 60; tick < 140; tick++) {
            step(heli, tick, 0f, 0f, 1f, false, 64.0, false, 0f);
        }
        assertTrue(heli.z() > startZ + 0.2, "full-power forward input must translate forward"
                + " startZ=" + startZ + " z=" + heli.z() + " power=" + heli.enginePower()
                + " pressingZ=" + heli.pressingZ() + " speed=" + heli.speedBlocksPerTick());
    }

    private static AirPhysicsSolver hoveringHelicopterSolver() {
        AirPhysicsSolver solver = helicopterSolver(10.0f, 0.0f);
        VehiclePhysicsState base = solver.state();
        solver.restore(new VehiclePhysicsState(base.x(), 100.0, base.z(), 0.0, 0.0, 0.0,
                base.yaw(), base.pitch(), base.roll(), 1.0f, 1.0f, base.engineRotation(),
                base.fuel(), base.maxFuel(), base.health(), base.maxHealth(), false, true, false,
                base.pressingX(), base.pressingY(), base.pressingZ()));
        return solver;
    }

    @Test
    void helicopterLowPowerBlocksForwardTranslationAndRecoversGroundPitch() {
        AirPhysicsSolver low = helicopterSolver(200.0f, 0.0f);
        double startZ = low.z();
        for (int tick = 0; tick < 3; tick++) {
            step(low, tick, 0f, 0f, 1f, false, 64.0, false, 0f);
        }
        assertTrue(Math.abs(low.z() - startZ) < 0.02,
                "below 0.8 power horizontal thrust must stay gated");

        AirPhysicsSolver tilted = helicopterSolver(10.0f, 1.0f);
        step(tilted, 0, 0f, 0f, 0f, false, 64.0, false, 0f);
        assertTrue(tilted.pitch() <= 0.81f, "grounded helicopter must recover pitch by x0.8");
    }

    @Test
    void helicopterConfiguredEngineReactionSpeedChangesSpoolConvergence() {
        AirPhysicsSolver fast = helicopterSolver(10.0f, 0.0f);
        AirPhysicsSolver slow = helicopterSolver(200.0f, 0.0f);
        step(fast, 0, 0f, 0f, 0f, false, 64.0, false, 0f);
        step(slow, 0, 0f, 0f, 0f, false, 64.0, false, 0f);
        step(fast, 1, 0f, 0f, 0f, false, 64.0, false, 0f);
        step(slow, 1, 0f, 0f, 0f, false, 64.0, false, 0f);
        assertTrue(fast.enginePower() > slow.enginePower() * 2f,
                "configured reaction speed must drive enginePower convergence");
    }

    @Test
    void helicopterSpeedLinkedPitchOpensUpWithSpeedAndBrakesSymmetric() {
        AirPhysicsSolver hover = helicopterFeelSolver(0.0, 0.0f, false);
        for (int tick = 0; tick < 60; tick++) {
            step(hover, tick, 1f, 0f, 1f, false, 0.0, false, 0f);
        }
        assertTrue(hover.pitch() >= 20f && hover.pitch() <= 36f,
                "hovering helicopter must keep a restrained nose-down angle, got " + hover.pitch());

        AirPhysicsSolver fast = helicopterFeelSolver(26.0, 0.0f, false);
        for (int tick = 0; tick < 30; tick++) {
            step(fast, tick, 1f, 0f, 1f, false, 0.0, false, 0f);
        }
        assertTrue(fast.pitch() >= 35f && fast.pitch() <= 48.5f,
                "fast helicopter W input must dive into 35-45 deg, got " + fast.pitch());
        assertTrue(fast.pitch() > hover.pitch() + 10f,
                "speed must visibly release the pitch envelope");

        AirPhysicsSolver brake = helicopterFeelSolver(40.0, -1.0f, false);
        for (int tick = 0; tick < 20; tick++) {
            step(brake, tick, 1f, 0f, -1f, false, 0.0, false, 0f);
        }
        assertTrue(brake.pitch() <= -30f && brake.pitch() >= -48.5f,
                "fast helicopter S input must pull the nose into -30..-45 deg, got "
                        + brake.pitch());
    }

    @Test
    void helicopterSpeedLinkedRollBanksHarderAtSpeedAndRecoversOnGround() {
        AirPhysicsSolver slow = helicopterFeelSolver(0.0, 0.0f, false);
        AirPhysicsSolver fast = helicopterFeelSolver(26.0, 0.0f, false);
        for (int tick = 0; tick < 50; tick++) {
            step(slow, tick, 1f, 1f, 0f, false, 0.0, false, 0f);
            step(fast, tick, 1f, 1f, 0f, false, 0.0, false, 0f);
        }
        assertTrue(fast.roll() < -35f, "high-speed turn must bank hard, got " + fast.roll());
        assertTrue(Math.abs(fast.roll()) > Math.abs(slow.roll()) + 5f,
                "roll authority must grow with speed: slow=" + slow.roll()
                        + " fast=" + fast.roll());
        assertTrue(Math.abs(fast.roll()) <= 48.5f,
                "roll must stay inside the 48 degree envelope, got " + fast.roll());
        assertTrue(slow.roll() < 0f && fast.roll() < 0f,
                "positive steer must keep the original negative-roll sign");

        AirPhysicsSolver grounded = helicopterFeelSolver(0.0, -30.0f, true);
        for (int tick = 0; tick < 5; tick++) {
            step(grounded, tick, 0f, 0f, 0f, false, 100.0, false, 0f);
        }
        assertTrue(Math.abs(grounded.roll()) < 30f,
                "grounded helicopter roll must recover smoothly, got " + grounded.roll());
    }

    @Test
    void helicopterCoastingKeepsMostHorizontalMomentum() {
        AirPhysicsSolver solver = new AirPhysicsSolver(HELI_DRAG_PROPS,
                VehicleDefinition.FLIGHT_PROFILE_HELICOPTER, MAX_FUEL, 1.5f, true,
                MAX_HEALTH, 1f, 512.0, 0.0, 100.0, 0.0, 0f, 0f, MAX_FUEL, MAX_HEALTH,
                AfterburnerConfig.DISABLED, 0f, 10f);
        VehiclePhysicsState base = solver.state();
        solver.restore(new VehiclePhysicsState(base.x(), 100.0, base.z(), 0.0, 0.0, 2.0,
                base.yaw(), base.pitch(), base.roll(), 1.0f, 1.0f, base.engineRotation(),
                base.fuel(), base.maxFuel(), base.health(), base.maxHealth(), false, true, false,
                base.pressingX(), base.pressingY(), base.pressingZ()));
        double initial = solver.speedBlocksPerTick();
        for (int tick = 0; tick < 20; tick++) {
            step(solver, tick, 0f, 0f, 0f, false, 0.0, false, 0f);
        }
        assertFalse(solver.onGround(), "coasting test must stay airborne");
        assertTrue(solver.speedBlocksPerTick() > initial * 0.45,
                "releasing the stick must keep visible forward momentum, initial=" + initial
                        + " now=" + solver.speedBlocksPerTick());
    }

    @Test
    void airSpeedNeverExceedsFiftyFiveMetersPerSecondForEveryProfile() {
        assertEquals(55.0, AirPhysicsSolver.MAX_AIR_SPEED_MPS, 1.0E-12);
        assertEquals(2.75, AirPhysicsSolver.MAX_AIR_SPEED_BLOCKS_PER_TICK, 1.0E-12);
        AfterburnerConfig hugeBoost = new AfterburnerConfig(true, 8.0f, 2.0f, 0.0f);
        for (String profile : VehicleDefinition.AIR_FLIGHT_PROFILES) {
            AirPhysicsSolver solver = new AirPhysicsSolver(HIGH_SPEED_PROPS, profile, MAX_FUEL,
                    1.5f, true, MAX_HEALTH, 1f, 512.0, 0.0, 200.0, 0.0, 0f, 0f, MAX_FUEL,
                    MAX_HEALTH, hugeBoost, 0f, 10f);
            VehiclePhysicsState base = solver.state();
            solver.restore(new VehiclePhysicsState(base.x(), 200.0, base.z(), 3.0, -2.0, 3.0,
                    base.yaw(), base.pitch(), base.roll(), 1.0f, 1.0f, base.engineRotation(),
                    base.fuel(), base.maxFuel(), base.health(), base.maxHealth(), false, true, true,
                    base.pressingX(), base.pressingY(), base.pressingZ()));
            for (int tick = 0; tick < 200; tick++) {
                step(solver, tick, 1f, 0.4f, -0.6f, false, 0.0, true, 0f);
                assertTrue(solver.speedMetersPerSecond()
                                <= AirPhysicsSolver.MAX_AIR_SPEED_MPS + 1.0E-4,
                        profile + " exceeded the hard air-speed ceiling at tick " + tick
                                + ": " + solver.speedMetersPerSecond());
            }
        }
    }

    private static AirPhysicsSolver helicopterFeelSolver(double horizontalMps, float initialRoll,
                                                        boolean onGround) {
        AirPhysicsSolver solver = new AirPhysicsSolver(HELI_FEEL_PROPS,
                VehicleDefinition.FLIGHT_PROFILE_HELICOPTER, MAX_FUEL, 1.5f, true,
                MAX_HEALTH, 1f, 512.0, 0.0, 100.0, 0.0, 0f, 0f, MAX_FUEL, MAX_HEALTH,
                AfterburnerConfig.DISABLED, 0f, 10f);
        VehiclePhysicsState base = solver.state();
        solver.restore(new VehiclePhysicsState(base.x(), 100.0, base.z(), 0.0, 0.0,
                horizontalMps / 20.0, base.yaw(), base.pitch(), initialRoll, 1.0f, 1.0f,
                base.engineRotation(), base.fuel(), base.maxFuel(), base.health(),
                base.maxHealth(), onGround, true, false, base.pressingX(), base.pressingY(),
                base.pressingZ()));
        return solver;
    }

    private static AirPhysicsSolver helicopterSolver(float reactionSpeed, float initialPitch) {
        AirPhysicsSolver solver = new AirPhysicsSolver(HELI_PROPS,
                VehicleDefinition.FLIGHT_PROFILE_HELICOPTER, MAX_FUEL, 1.5f, true,
                MAX_HEALTH, 1f, 512.0, 0.0, 64.0, 0.0, 0f, initialPitch, MAX_FUEL,
                MAX_HEALTH, AfterburnerConfig.DISABLED, 0f, reactionSpeed);
        if (initialPitch != 0f) {
            VehiclePhysicsState base = solver.state();
            solver.restore(new VehiclePhysicsState(base.x(), base.y(), base.z(), base.velocityX(),
                    base.velocityY(), base.velocityZ(), base.yaw(), initialPitch, base.roll(),
                    base.enginePower(), base.engineTarget(), base.engineRotation(), base.fuel(),
                    base.maxFuel(), base.health(), base.maxHealth(), true, base.powered(),
                    base.afterburnerActive(), base.pressingX(), base.pressingY(),
                    base.pressingZ()));
        }
        return solver;
    }

    private static AirPhysicsSolver distanceSolver(VehicleProperties properties, String profile,
                                                   float capacity, float blocksPerFuel) {
        return new AirPhysicsSolver(properties, profile, capacity, 1.5f, true,
                MAX_HEALTH, 1f, 512.0, 0.0, 64.0, 0.0, 0f, 0f, capacity, MAX_HEALTH,
                AfterburnerConfig.DISABLED, blocksPerFuel);
    }

    private static FlightFuelResult flyDistanceBurn(VehicleProperties properties, String profile,
                                                    float capacity, float blocksPerFuel, int ticks) {
        return flyDistanceBurn(properties, profile, capacity, blocksPerFuel,
                AfterburnerConfig.DISABLED, ticks, false);
    }

    private static FlightFuelResult flyDistanceBurn(VehicleProperties properties, String profile,
                                                    float capacity, float blocksPerFuel,
                                                    AfterburnerConfig afterburner, int ticks,
                                                    boolean afterburnerInput) {
        AirPhysicsSolver solver = new AirPhysicsSolver(properties, profile, capacity, 1.5f, true,
                MAX_HEALTH, 1f, 512.0, 0.0, 64.0, 0.0, 0f, 0f, capacity, MAX_HEALTH,
                afterburner, blocksPerFuel);
        float consumed = 0f;
        double distance = 0.0;
        for (int tick = 0; tick < ticks; tick++) {
            float pitchInput = solver.onGround() ? 0f : -0.35f;
            step(solver, tick, 1f, 0f, pitchInput, false, 64.0, afterburnerInput, 0f);
            consumed += solver.lastTickFuelConsumed();
            distance += solver.lastTickDistanceMoved();
        }
        return new FlightFuelResult(consumed, distance, solver);
    }

    private static void assertRate(double expected, double actual) {
        assertEquals(expected, actual, Math.max(0.002, Math.abs(expected) * 0.08));
    }

    private record FlightFuelResult(float consumed, double distance, AirPhysicsSolver solver) {
    }

    @Test
    void configuredGroundTaxiSpeedConvergesExactly() {
        assertGroundTaxiSpeed(VehicleProperties.biplaneDefaults(),
                VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, 3.0f, 3.0);
        assertGroundTaxiSpeed(VehicleProperties.biplaneDefaults(),
                VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, 4.5f, 4.5);
        assertGroundTaxiSpeed(HELI_PROPS, VehicleDefinition.FLIGHT_PROFILE_HELICOPTER, 0.0f, 0.0);
    }

    @Test
    void unconfiguredGroundTaxiKeepsLegacyPushSpeedBehavior() {
        AirPhysicsSolver legacy = groundTaxiSolver(VehicleProperties.biplaneDefaults(),
                VehicleDefinition.FLIGHT_PROFILE_AIRPLANE);
        for (int tick = 0; tick < 60; tick++) {
            step(legacy, tick, 0f, 0f, 1f, false, 64.0, false, 0f);
        }
        assertTrue(legacy.speedMetersPerSecond() > 0.05,
                "legacy packs without physics.ground_taxi_speed must keep the pushSpeed behavior");
        assertTrue(legacy.speedMetersPerSecond() < 3.0,
                "legacy pushSpeed must not be mistaken for the new configured taxi speed");
    }

    @Test
    void afterburnerSpeedMultiplierIsReflectedInActualSteadySpeed() {
        VehicleProperties properties = VehicleProperties.biplaneDefaults()
                .withOverrides(Map.of("wind", 0f, "glideFactor", 0f, "stabilizer", 0f));
        AfterburnerConfig boosted = new AfterburnerConfig(true, 2.0f, 2.0f, 0.0f);
        AirPhysicsSolver normal = levelFlightSolver(properties, AfterburnerConfig.DISABLED);
        AirPhysicsSolver fast = levelFlightSolver(properties, boosted);
        float normalFuel = 0f;
        float fastFuel = 0f;
        for (int tick = 0; tick < 400; tick++) {
            step(normal, tick, 1f, 0f, 0f, false, 64.0, false, 0f);
            step(fast, tick, 1f, 0f, 0f, false, 64.0, true, 0f);
            normalFuel += normal.lastTickFuelConsumed();
            fastFuel += fast.lastTickFuelConsumed();
        }
        assertTrue(fast.afterburnerActive());
        double ratio = fast.speedBlocksPerTick() / normal.speedBlocksPerTick();
        assertTrue(ratio > 1.35 && ratio < 2.1,
                "configured speed_multiplier=2.0 must clearly raise actual steady speed, got "
                        + ratio);
        assertTrue(fastFuel >= normalFuel * 2.0f,
                "afterburner fuel burn rate must be at least fuel_multiplier (2.0x)");
    }

    private static void assertGroundTaxiSpeed(VehicleProperties base, String profile,
                                              float configured, double expected) {
        AirPhysicsSolver solver = groundTaxiSolver(base, profile, configured);
        for (int tick = 0; tick < 60; tick++) {
            step(solver, tick, 0f, 0f, 1f, false, 64.0, false, 0f);
        }
        assertEquals(expected, solver.speedMetersPerSecond(), 0.1,
                profile + " ground_taxi_speed=" + configured);
    }

    private static AirPhysicsSolver groundTaxiSolver(VehicleProperties base, String profile) {
        return groundTaxiSolver(base, profile, -1f);
    }

    private static AirPhysicsSolver groundTaxiSolver(VehicleProperties base, String profile,
                                                      float configured) {
        Map<String, Float> overrides = configured < 0f
                ? Map.of("wind", 0f, "glideFactor", 0f)
                : Map.of("wind", 0f, "glideFactor", 0f, "groundTaxiSpeed", configured);
        return new AirPhysicsSolver(base.withOverrides(overrides), profile, MAX_FUEL, 1.5f,
                true, MAX_HEALTH, 1f, 512.0, 0.0, 64.0, 0.0, 0f, 0f, MAX_FUEL, MAX_HEALTH,
                AfterburnerConfig.DISABLED);
    }

    private static AirPhysicsSolver levelFlightSolver(VehicleProperties properties,
                                                       AfterburnerConfig afterburner) {
        AirPhysicsSolver solver = new AirPhysicsSolver(properties,
                VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, 10000f, 1.5f, true,
                MAX_HEALTH, 1f, 512.0, 0.0, 100.0, 0.0, 0f, 0f, 10000f, MAX_HEALTH,
                afterburner);
        VehiclePhysicsState base = solver.state();
        solver.restore(new VehiclePhysicsState(base.x(), 100.0, base.z(), 0.0, 0.0, 0.0,
                base.yaw(), base.pitch(), base.roll(), 1.0f, 1.0f, base.engineRotation(),
                base.fuel(), base.maxFuel(), base.health(), base.maxHealth(), false, true, false,
                base.pressingX(), base.pressingY(), base.pressingZ()));
        return solver;
    }

    @Test
    void mouseMicroSteeringProducesSmoothSubDegreeYawSteps() {
        VehicleProperties properties = VehicleProperties.biplaneDefaults()
                .withOverrides(Map.of("wind", 0f, "glideFactor", 0f, "stabilizer", 0f));
        AirPhysicsSolver solver = levelFlightSolver(properties, AfterburnerConfig.DISABLED);
        float previousYaw = solver.yaw();
        float previousStep = -1f;
        float maxJump = 0f;
        for (int tick = 0; tick < 80; tick++) {
            step(solver, tick, 1f, 0.01f, 0f, false, 64.0, false, 0f);
            float delta = Math.abs(wrap(solver.yaw() - previousYaw));
            assertTrue(delta < 0.5f,
                    "a 1% steering input must never step yaw by 0.5 deg, got " + delta);
            if (previousStep >= 0f) {
                maxJump = Math.max(maxJump, Math.abs(delta - previousStep));
            }
            previousStep = delta;
            previousYaw = solver.yaw();
        }
        assertTrue(previousStep > 0f, "micro steering must still turn the aircraft");
        assertTrue(maxJump < 0.05f, "yaw increments must stay smooth, max jump=" + maxJump);
    }

    @Test
    void collisionDamageIsZeroAtOrBelowSafeSpeedAndGrowsSuperLinearly() {
        assertEquals(0f, VehicleDefinition.computeCollisionDamage(5.0, 5.0f, 3.0f), 0.0001f);
        assertEquals(0f, VehicleDefinition.computeCollisionDamage(4.9, 5.0f, 3.0f), 0.0001f);
        assertEquals(0f, VehicleDefinition.computeCollisionDamage(Double.NaN, 5.0f, 3.0f),
                0.0001f);
        assertEquals(0f, VehicleDefinition.computeCollisionDamage(20.0, 5.0f, 0f), 0.0001f);
        assertEquals(0f, VehicleDefinition.computeCollisionDamage(20.0, 5.0f, Float.NaN),
                0.0001f);

        float light = VehicleDefinition.computeCollisionDamage(6.0, 5.0f, 3.0f);
        float medium = VehicleDefinition.computeCollisionDamage(10.0, 5.0f, 3.0f);
        float severe = VehicleDefinition.computeCollisionDamage(15.0, 5.0f, 3.0f);
        assertTrue(light > 0f, "any impact above the safe speed must hurt");
        assertTrue(medium > light && severe > medium, "damage must increase monotonically");
        assertTrue(severe > medium * 2f, "high-speed crashes must be super-linear");
    }

    @Test
    void applyDamageHonoursDurabilityFloorAndResolveCollisionClampsState() {
        AirPhysicsSolver solver = airSolver(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE,
                VehicleProperties.biplaneDefaults(), 1.5f, 100.0, 64.0, 512.0,
                AfterburnerConfig.DISABLED);
        assertEquals(0f, solver.applyDamage(0f), 0.0001f);
        assertEquals(0f, solver.applyDamage(-5f), 0.0001f);
        assertEquals(20f, solver.applyDamage(20f), 0.0001f);
        assertEquals(80f, solver.health(), 0.0001f);

        float lost = solver.applyDamage(1000f);
        assertEquals(79f, lost, 0.0001f);
        assertEquals(1f, solver.health(), 0.0001f);
        assertFalse(solver.isPowered(), "durability at the floor must cut engine power");
        assertEquals(0f, solver.applyDamage(10f), 0.0001f);

        solver.resolveCollision(11.0, 12.0, 13.0, 0.0, 1.0, 0.0, true);
        assertEquals(11.0, solver.x(), 0.0001);
        assertEquals(12.0, solver.y(), 0.0001);
        assertEquals(13.0, solver.z(), 0.0001);
        assertEquals(0.0, solver.vx(), 0.0001);
        assertTrue(solver.onGround());

        assertEquals(VehicleDefinition.DEFAULT_COLLISION_SAFE_SPEED,
                definition("test:defaults", VehicleType.AIR, "AIRPLANE").collisionSafeSpeed(),
                0.0001f);
        assertEquals(VehicleDefinition.DEFAULT_COLLISION_DAMAGE_SCALE,
                definition("test:defaults", VehicleType.AIR, "AIRPLANE").collisionDamageScale(),
                0.0001f);
    }

    /**
     * BUG 1 aviation path: a parked aircraft covered by sand receives {@code groundY == feetY}
     * from the buried-aware scan and must hold its height instead of dropping into the void.
     */
    @Test
    void buriedAircraftHoldsItsFeetHeight() {
        java.util.Map<Integer, Double> sand = java.util.Map.of(65, 66.0, 64, 65.0);
        double support = GroundScan.findExactSupportTop(64.0, -64, 66,
                y -> sand.getOrDefault(y, Double.NaN), 0.25, true);
        assertEquals(64.0, support, 1.0E-9);
        AirPhysicsSolver solver = airSolver(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE,
                VehicleProperties.biplaneDefaults(), 1.5f, 64.0, support, 256.0,
                AfterburnerConfig.DISABLED);
        for (int tick = 0; tick < 200; tick++) {
            step(solver, tick, 0f, 0f, 0f, false, support, false, 0f);
            assertEquals(64.0, solver.y(), 1.0E-9,
                    "a buried aircraft must stay on its support, tick=" + tick);
        }
        assertTrue(solver.onGround());
    }

    /** A genuine void/cliff still lets the aircraft fall; the fix must not hover it. */
    @Test
    void unsupportedVoidStillFalls() {
        AirPhysicsSolver solver = airSolver(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE,
                VehicleProperties.biplaneDefaults(), 1.5f, 64.0, -64.0, 256.0,
                AfterburnerConfig.DISABLED);
        for (int tick = 0; tick < 100; tick++) {
            step(solver, tick, 0f, 0f, 0f, false, -64.0, false, 0f);
        }
        assertTrue(solver.y() < 55.0, "the aircraft must fall through the empty column, y="
                + solver.y());
    }

    private static AirPhysicsSolver airSolver(String profile, VehicleProperties properties,
                                              float fuelConsumption, double startY, double groundY,
                                              double maxY, AfterburnerConfig afterburner) {
        return new AirPhysicsSolver(properties, profile, MAX_FUEL, fuelConsumption, true,
                MAX_HEALTH, 1f, maxY, 0.0, startY, 0.0, 0f, 0f, MAX_FUEL, MAX_HEALTH,
                afterburner);
    }

    private static AirPhysicsSolver airSolverWithHorizontalVelocity(VehicleProperties properties) {
        AirPhysicsSolver solver = airSolver(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, properties,
                1.5f, 100.0, 64.0, 512.0, AfterburnerConfig.DISABLED);
        VehiclePhysicsState base = solver.state();
        solver.restore(new VehiclePhysicsState(base.x(), base.y(), base.z(), 1.0, 0.0, 0.0,
                base.yaw(), base.pitch(), base.roll(), base.enginePower(), base.engineTarget(),
                base.engineRotation(), base.fuel(), base.maxFuel(), base.health(), base.maxHealth(),
                false, base.powered(), base.afterburnerActive(), base.pressingX(),
                base.pressingY(), base.pressingZ()));
        return solver;
    }

    private static void step(VehiclePhysicsSolver solver, int tick, float throttle, float steer,
                             float pitch, boolean brake, double groundY, boolean afterburner,
                             float pilotHeadYaw) {
        step(solver, tick, throttle, steer, pitch, brake, groundY, afterburner, false, false,
                pilotHeadYaw);
    }

    private static void step(VehiclePhysicsSolver solver, int tick, float throttle, float steer,
                             float pitch, boolean brake, double groundY, boolean afterburner,
                             boolean inWater, boolean inLava) {
        step(solver, tick, throttle, steer, pitch, brake, groundY, afterburner, inWater, inLava, 0f);
    }

    private static void step(VehiclePhysicsSolver solver, int tick, float throttle, float steer,
                             float pitch, boolean brake, double groundY, boolean afterburner,
                             boolean inWater, boolean inLava, float pilotHeadYaw) {
        solver.step(new VehiclePhysicsInput(new VehicleInput(tick, throttle, steer, pitch, brake),
                true, inWater, inLava, groundY, afterburner, pilotHeadYaw));
    }

    private static VehicleDefinition definition(String id, VehicleType type, String profile) {
        return new VehicleDefinition(id, type, id, "model.bbmodel", "texture.png",
                VehicleProperties.bambooHopperDefaults(), true, MAX_FUEL, 1.5f, 0,
                List.of(), List.of(), MAX_HEALTH, 1f, 256.0, 1,
                type == VehicleType.AIR ? "minecraft:happy_ghast" : "minecart", true, "red",
                BoundingBoxDescriptor.UnifiedHitbox.of(1.5f, 1.0f), List.of(),
                SeatCameraConfig.airDefault(), "author", "GPL-3.0-only",
                List.of("vanilla_furnace_fuel"), "testpack", "test", Map.of(), profile,
                TEST_AFTERBURNER, FlightSimulatorConfig.AIR_DEFAULT,
                ModelConfig.legacy("model.bbmodel", "texture.png"), List.of(), Map.of(), MAX_HEALTH);
    }

    private static float wrap(float degrees) {
        float wrapped = degrees % 360.0f;
        if (wrapped >= 180.0f) {
            wrapped -= 360.0f;
        }
        if (wrapped < -180.0f) {
            wrapped += 360.0f;
        }
        return wrapped;
    }
}
