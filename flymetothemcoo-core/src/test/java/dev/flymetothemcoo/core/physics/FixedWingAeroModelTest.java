package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleInput;
import dev.flymetothemcoo.core.ia.AfterburnerConfig;
import dev.flymetothemcoo.core.ia.VehicleProperties;
import dev.flymetothemcoo.core.ia.VehicleStat;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Issue #14 acceptance tests for the unified fixed-wing simcade model.
 *
 * <p>All four banked-lift cases use the same initial airspeed and a zero wind, and they run with
 * assists disabled so only the pure aerodynamic equations are measured.</p>
 */
class FixedWingAeroModelTest {
    private static final float EPS = 1.0E-4f;

    // ------------------------------------------------------------ Issue #14 matrix

    @Test
    void zeroBankLiftExactlyCancelsGravity() {
        Sample sample = sample(FixedWingAeroProfile.CRUISER, 0f);
        assertEquals(0.0, sample.accelY(), 2.0E-4,
                "level flight at reference speed must have zero net vertical acceleration");
        assertEquals(0.0, sample.accelX(), 2.0E-4, "level flight must not accelerate sideways");
        assertEquals(1.0f, sample.state().loadFactorG(), 0.01f,
                "level flight must report about 1 G");
        assertFalse(sample.state().stalling());
    }

    @Test
    void fortyFiveDegreesBankKeepsCos45VerticalLiftAndTurnsInward() {
        Sample level = sample(FixedWingAeroProfile.CRUISER, 0f);
        Sample banked = sample(FixedWingAeroProfile.CRUISER, 45f);
        double verticalLift45 = banked.accelY() + FixedWingAeroModel.GRAVITY;
        double expected = (level.accelY() + FixedWingAeroModel.GRAVITY) * Math.cos(Math.toRadians(45));
        assertEquals(expected, verticalLift45, 1.0E-3,
                "45 degree bank must retain cos(45) of the vertical lift");
        assertTrue(banked.accelY() < -0.005, "45 degree bank must show a slight sink component");
        assertTrue(banked.accelX() < -0.02,
                "right bank must accelerate towards -X (the inside of a right turn)");
        assertEquals(1.0f, banked.state().loadFactorG(), 0.02f,
                "the wing still carries one full G of lift before the vertical projection");
    }

    @Test
    void ninetyDegreesBankHasNoVerticalLift() {
        Sample sample = sample(FixedWingAeroProfile.CRUISER, 90f);
        assertEquals(-FixedWingAeroModel.GRAVITY, sample.accelY(), 1.0E-3,
                "90 degree bank must unload the wing vertically and fall at exactly 1 G");
        assertEquals(-FixedWingAeroModel.GRAVITY, sample.accelX(), 1.0E-3,
                "90 degree bank must point the whole lift force sideways");
    }

    @Test
    void invertedPositiveLiftAddsToGravityAndNegativeClCanSustainInvertedFlight() {
        FixedWingAeroConfig config = FixedWingAeroConfig.template(FixedWingAeroProfile.AEROBATIC);
        FixedWingAeroState uprightState = new FixedWingAeroState();
        double speed = config.referenceSpeed() / FixedWingAeroModel.TICKS_PER_SECOND;
        // At +2.9 deg AoA the aerodynamic wing carries CL ~= REFERENCE_CL (1 G) while inverted,
        // so positive lift points down and adds to gravity.
        FixedWingAeroModel.step(config, uprightState, 0.0, 0.0, speed, 0f, 2.9f, 180f,
                0f, 0f, 0f, 0f, false, 0.0, 0.0, 0.0);
        assertTrue(uprightState.accelY() < -2.0 * FixedWingAeroModel.GRAVITY + 0.002,
                "inverted positive CL must add gravity and the downward lift together");

        // A symmetric aerobatic wing needs several degrees of negative AoA to produce the
        // negative CL that carries inverted level flight.
        FixedWingAeroState state = new FixedWingAeroState();
        FixedWingAeroModel.step(config, state, 0.0, 0.0, speed, 0f, -4.2f, 180f,
                0f, 0f, 0f, 0f, false, 0.0, 0.0, 0.0);
        assertTrue(state.aoaDeg() < -0.5f, "nose-up attitude must establish a negative AoA");
        assertTrue(state.loadFactorG() < 0f, "negative CL must produce negative lift");
        assertTrue(state.accelY() > -0.02,
                "negative CL points lift upward and can nearly cancel gravity in inverted flight");
    }

    @Test
    void aerobaticSixDegreeAoaStaysLinearAndNeverHitsTheDragWall() {
        FixedWingAeroConfig config = FixedWingAeroConfig.template(FixedWingAeroProfile.AEROBATIC);
        FixedWingAeroState state = new FixedWingAeroState();
        double speed = config.referenceSpeed() / FixedWingAeroModel.TICKS_PER_SECOND;
        FixedWingAeroModel.step(config, state, 0.0, 0.0, speed, 0f, -6f, 0f,
                0f, 0f, 0f, 0f, false, 0.0, 0.0, 0.0);
        assertTrue(state.loadFactorG() > 1.4f && state.loadFactorG() < 2.6f,
                "6 degree AoA must stay in the linear load range, got " + state.loadFactorG());
        assertTrue(Math.abs(state.accelZ()) < FixedWingAeroModel.GRAVITY,
                "induced drag must stay far below the GRAVITY*4 drag wall, got "
                        + state.accelZ());
    }

    @Test
    void nativeYawCommandIsAppliedOnce() {
        FixedWingAeroConfig config = FixedWingAeroConfig.template(FixedWingAeroProfile.CRUISER);
        FixedWingAeroState state = new FixedWingAeroState();
        double speed = config.referenceSpeed() / FixedWingAeroModel.TICKS_PER_SECOND;
        FixedWingAeroModel.step(config, state, 0.0, 0.0, speed, 0f, 0f, 0f,
                0f, 1f, 0f, 0f, true, 0.0, 0.0, 0.0);
        assertTrue(state.omegaYawDegPerTick() > 0.02,
                "native yaw must respond to steering input");
        assertTrue(state.omegaYawDegPerTick() < 0.12,
                "native yaw must not double the legacy rudder channel, got "
                        + state.omegaYawDegPerTick());
    }

    @Test
    void releasedStallStillAppliesNoseDropTorqueWithoutPilotInput() {
        FixedWingAeroConfig config = FixedWingAeroConfig.template(FixedWingAeroProfile.CRUISER);
        FixedWingAeroState state = new FixedWingAeroState();
        double speed = config.referenceSpeed() / FixedWingAeroModel.TICKS_PER_SECOND;
        FixedWingAeroModel.step(config, state, 0.0, 0.0, speed, 0f, -25f, 0f,
                0f, 0f, 0f, 0f, false, 0.0, 0.0, 0.0);
        assertTrue(state.stalling(), "25 degree AoA must exceed the cruiser stall angle");
        assertTrue(state.omegaPitchDegPerTick() > 0.0,
                "a released stalled wing must actively pitch nose-down, got "
                        + state.omegaPitchDegPerTick());
    }

    @Test
    void packPitchAndRollStatsSetRealMaximumAngularRates() {
        AirPhysicsSolver slow = rateSolver(2f, 20f);
        AirPhysicsSolver fast = rateSolver(8f, 80f);
        for (int tick = 0; tick < 20; tick++) {
            stepRate(slow, tick, -1f, 1f);
            stepRate(fast, tick, -1f, 1f);
        }
        assertTrue(Math.abs(fast.aeroState().omegaPitchDegPerTick())
                        > Math.abs(slow.aeroState().omegaPitchDegPerTick()) * 1.5,
                "PITCH_SPEED=8 must reach a faster steady pitch rate: slow="
                        + slow.aeroState().omegaPitchDegPerTick() + " fast="
                        + fast.aeroState().omegaPitchDegPerTick());
        assertTrue(Math.abs(fast.aeroState().omegaRollDegPerTick())
                        > Math.abs(slow.aeroState().omegaRollDegPerTick()) * 1.5,
                "ROLL_FACTOR=80 must reach a faster steady roll rate: slow="
                        + slow.aeroState().omegaRollDegPerTick() + " fast="
                        + fast.aeroState().omegaRollDegPerTick());
    }

    // ---------------------------------------------------------------- energy use

    @Test
    void sustainedClimbBleedsSpeedAndDiveRegainsIt() {
        FixedWingAeroConfig config = FixedWingAeroConfig.template(FixedWingAeroProfile.CRUISER);
        double speed = config.referenceSpeed() / FixedWingAeroModel.TICKS_PER_SECOND;
        double climbSpeed = integrateSpeed(config, -20f, 0.0f, 120);
        double diveSpeed = integrateSpeed(config, 30f, 0.0f, 240);
        assertTrue(climbSpeed < speed * 0.95,
                "a sustained climb must cost speed: start=" + speed + " end=" + climbSpeed);
        assertTrue(diveSpeed > speed * 1.05,
                "a dive must regain speed from gravity: start=" + speed + " end=" + diveSpeed);
    }

    @Test
    void hardTurnInducedDragBleedsSpeedFasterThanLevelFlight() {
        FixedWingAeroConfig config = FixedWingAeroConfig.template(FixedWingAeroProfile.CRUISER);
        double start = config.referenceSpeed() / FixedWingAeroModel.TICKS_PER_SECOND;
        double level = integrateBanked(config, 0f, 0.55f, 140);
        double turning = integrateBanked(config, 45f, 0.55f, 140);
        assertTrue(turning < level - 0.04,
                "a sustained banked pull must lose noticeably more speed: level=" + level
                        + " turn=" + turning);
    }

    // --------------------------------------------------------------- soft stall

    @Test
    void progressiveStallBleedsLiftSmoothlyAndRecovers() {
        FixedWingAeroConfig config = FixedWingAeroConfig.template(FixedWingAeroProfile.CRUISER);
        FixedWingAeroState state = new FixedWingAeroState();
        double speed = config.referenceSpeed() / FixedWingAeroModel.TICKS_PER_SECOND;
        float pitch = 0f;
        float previousFactor = 0f;
        boolean sawStall = false;
        for (int tick = 0; tick < 80; tick++) {
            FixedWingAeroModel.step(config, state, 0.0, -0.02, speed, 0f, pitch, 0f,
                    0f, 0f, 0f, 0.0f, false, 0.0, 0.0, 0.0);
            pitch = (float) (pitch + state.omegaPitchDegPerTick());
            assertTrue(Double.isFinite(state.accelY()), "stall must never produce NaN");
            if (state.stalling()) {
                sawStall = true;
                assertTrue(state.stallFactor() >= previousFactor - 0.05f,
                        "stall factor must rise smoothly");
                previousFactor = state.stallFactor();
            }
            if (tick > 20) {
                pitch = Math.min(30f, pitch + 0.6f);
            }
        }
        assertTrue(sawStall, "pulling past the critical AoA must flag a stall");
        assertTrue(previousFactor > 0.1f, "stall factor must progress beyond zero");

        // Push the nose down: the wing must return to the linear range quickly.
        for (int tick = 0; tick < 40; tick++) {
            FixedWingAeroModel.step(config, state, 0.0, -0.01, speed, 0f, 10f, 0f,
                    0.7f, 0f, 0f, 0.0f, false, 0.0, 0.0, 0.0);
        }
        assertFalse(state.stalling(), "nose-down recovery must clear the stall");
        assertEquals(0f, state.stallFactor(), 1.0E-4f);
    }

    // ------------------------------------------------------------ rate behaviour

    @Test
    void angularRatesRampSmoothlyAndHeavyDecaysSlowerThanAerobatic() {
        FixedWingAeroConfig aerobatic = FixedWingAeroConfig.template(FixedWingAeroProfile.AEROBATIC);
        FixedWingAeroConfig heavy = FixedWingAeroConfig.template(FixedWingAeroProfile.HEAVY);
        double speed = aerobatic.referenceSpeed() / FixedWingAeroModel.TICKS_PER_SECOND;

        double agilePeak = rampRoll(aerobatic, speed, 6);
        double heavyPeak = rampRoll(heavy, speed, 6);
        assertTrue(agilePeak > heavyPeak * 1.8,
                "aerobatic roll authority must clearly exceed heavy: " + agilePeak + " vs "
                        + heavyPeak);

        double agileAfterRelease = decayRoll(aerobatic, speed, 8);
        double heavyAfterRelease = decayRoll(heavy, speed, 8);
        assertTrue(heavyAfterRelease > agileAfterRelease * 1.5,
                "heavy angular damping must be visibly slower: aerobatic=" + agileAfterRelease
                        + " heavy=" + heavyAfterRelease);
    }

    @Test
    void assistHoldsLevelBankAndReturnsToWingsLevelWhenReleased() {
        FixedWingAeroConfig config = FixedWingAeroConfig.template(FixedWingAeroProfile.CRUISER);
        FixedWingAeroState state = new FixedWingAeroState();
        double speed = config.referenceSpeed() / FixedWingAeroModel.TICKS_PER_SECOND;
        float roll = 0f;
        float pitch = 0f;
        for (int tick = 0; tick < 80; tick++) {
            FixedWingAeroModel.step(config, state, 0.0, 0.0, speed, 0f, pitch, roll,
                    0f, 0f, -0.45f, 0.0f, true, 0.0, 0.0, 0.0);
            roll = wrap((float) (roll + state.omegaRollDegPerTick()));
            pitch = (float) (pitch + state.omegaPitchDegPerTick());
        }
        assertTrue(roll < -15f && roll > -45f,
                "light native steer must settle into a moderate bank, got " + roll);
        assertTrue(Math.abs(state.aoaDeg()) < 4f,
                "auto trim must keep the wing near a sane cruise AoA, got " + state.aoaDeg());

        float banked = roll;
        for (int tick = 0; tick < 160; tick++) {
            FixedWingAeroModel.step(config, state, 0.0, 0.0, speed, 0f, pitch, roll,
                    0f, 0f, 0f, 0.0f, true, 0.0, 0.0, 0.0);
            roll = wrap((float) (roll + state.omegaRollDegPerTick()));
            pitch = (float) (pitch + state.omegaPitchDegPerTick());
        }
        assertTrue(Math.abs(roll) < Math.abs(banked) * 0.35f,
                "released native controls must smoothly return to wings level: banked=" + banked
                        + " now=" + roll);
    }

    @Test
    void advancedNoAssistKeepsBankAttitudeWhenControlsAreReleased() {
        FixedWingAeroConfig config = FixedWingAeroConfig.template(FixedWingAeroProfile.JET);
        FixedWingAeroState state = new FixedWingAeroState();
        double speed = config.referenceSpeed() / FixedWingAeroModel.TICKS_PER_SECOND;
        float roll = 90f;
        for (int tick = 0; tick < 120; tick++) {
            FixedWingAeroModel.step(config, state, 0.0, 0.0, speed, 0f, 0f, roll,
                    0f, 0f, 0f, 0.0f, false, 0.0, 0.0, 0.0);
            roll = wrap((float) (roll + state.omegaRollDegPerTick()));
        }
        assertEquals(90f, roll, 2.0f,
                "advanced independent-axis mode must hold a knife-edge attitude hands-off");
    }

    // ----------------------------------------------------------- template identity

    @Test
    void legacyIaPacksTakeOffClimbCruiseAndBankWithoutDivergence() {
        VehicleProperties[] variants = {
                VehicleProperties.bambooHopperDefaults(),
                VehicleProperties.biplaneDefaults()
        };
        for (VehicleProperties properties : variants) {
            AirPhysicsSolver solver = new AirPhysicsSolver(properties,
                    VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, 100f, 1.5f, true, 100f, 1f,
                    512.0, 0.0, 64.0, 0.0, 0f, 0f, 100f, 100f, AfterburnerConfig.DISABLED);
            for (int tick = 0; tick < 170; tick++) {
                float pitch = solver.onGround() ? 0f : -0.15f;
                solver.step(new VehiclePhysicsInput(
                        new VehicleInput(tick, 1f, 0f, pitch, false), true, false, false,
                        64.0, false, 0f));
            }
            assertFalse(solver.onGround(), "legacy pack must lift off");
            assertTrue(solver.y() > 65.0, "legacy pack must climb, y=" + solver.y());
            assertTrue(solver.speedMetersPerSecond() > 4.0,
                    "legacy pack must keep meaningful airspeed, v=" + solver.speedMetersPerSecond());

            for (int tick = 170; tick < 260; tick++) {
                solver.step(new VehiclePhysicsInput(
                        new VehicleInput(tick, 1f, 0f, 0f, false), true, false, false,
                        64.0, false, 0f));
            }
            double cruiseSpeed = solver.speedMetersPerSecond();
            assertTrue(cruiseSpeed > 4.0 && cruiseSpeed < 55.0,
                    "level cruise must stay inside the air envelope, v=" + cruiseSpeed);

            for (int tick = 260; tick < 380; tick++) {
                solver.step(new VehiclePhysicsInput(
                        new VehicleInput(tick, 1f, 0.4f, 0f, false), true, false, false,
                        64.0, false, 0f));
            }
            assertTrue(Math.abs(solver.roll()) > 6f,
                    "legacy native steering must bank into the turn, roll=" + solver.roll());
            assertTrue(Math.abs(wrap(solver.yaw())) > 5f,
                    "legacy fixed wing must actually turn, yaw=" + solver.yaw());
            assertTrue(Double.isFinite(solver.x()) && Double.isFinite(solver.y())
                            && Double.isFinite(solver.z()),
                    "legacy fixed-wing flight must not diverge");
            assertTrue(solver.y() > 50.0, "banked turn must not crash the aircraft");
        }
    }

    @Test
    void nativeAssistHoldsAltitudeInThirtyDegreeBank() {
        AirPhysicsSolver solver = new AirPhysicsSolver(
                VehicleProperties.biplaneDefaults().withOverrides(
                        Map.of("wind", 0f, "glideFactor", 0f)),
                VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, 1000f, 0f, false, 100f, 1f, 512.0,
                0.0, 100.0, 0.0, 0f, 0f, 1000f, 100f, AfterburnerConfig.DISABLED);
        solver.restore(new VehiclePhysicsState(0.0, 100.0, 0.0, 0.0, 0.0, 0.6, 0f, 0f, 0f,
                1f, 1f, 0f, 1000f, 1000f, 100f, 100f, false, true, false, 0f, 0f, 0f));
        for (int tick = 0; tick < 150; tick++) {
            solver.step(new VehiclePhysicsInput(
                    new VehicleInput(tick, 1f, 0.66f, 0f, false), true, false, false,
                    64.0, false, 0f));
        }
        assertTrue(Math.abs(solver.roll()) > 25f,
                "native steer must establish a meaningful bank, roll=" + solver.roll());
        assertTrue(solver.y() > 92.0 && solver.y() < 104.0,
                "native auto trim must hold altitude through a banked turn, y=" + solver.y());
        assertTrue(solver.aeroState().aoaDeg() > -1.0f && solver.aeroState().aoaDeg() < 6.0f,
                "auto trim must keep a sane AoA, aoa=" + solver.aeroState().aoaDeg());
    }

    @Test
    void disablingAssistInNativeModeTurnsOffAutoLevelAndTrim() {
        AirPhysicsSolver solver = new AirPhysicsSolver(
                VehicleProperties.biplaneDefaults().withOverrides(
                        Map.of("wind", 0f, "glideFactor", 0f)),
                VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, 1000f, 0f, false, 100f, 1f, 512.0,
                0.0, 100.0, 0.0, 0f, 0f, 1000f, 100f, AfterburnerConfig.DISABLED);
        solver.setAeroAssistEnabled(false);
        solver.restore(new VehiclePhysicsState(0.0, 100.0, 0.0, 0.0, 0.0, 0.6, 0f, 0f, 90f,
                1f, 1f, 0f, 1000f, 1000f, 100f, 100f, false, true, false, 0f, 0f, 0f));
        for (int tick = 0; tick < 60; tick++) {
            solver.step(new VehiclePhysicsInput(VehicleInput.idle(tick), true, false, false,
                    64.0, false, 0f));
        }
        assertEquals(90f, solver.roll(), 2f,
                "native no-assist mode must not auto-level a knife-edge attitude");
        assertTrue(solver.y() < 98.0, "no-assist knife edge must lose altitude");

        solver.restore(new VehiclePhysicsState(0.0, 100.0, 0.0, 0.0, 0.0, 0.6, 0f, 0f, 30f,
                1f, 1f, 0f, 1000f, 1000f, 100f, 100f, false, true, false, 0f, 0f, 0f));
        double bankedDrop = 0.0;
        for (int tick = 0; tick < 80; tick++) {
            solver.step(new VehiclePhysicsInput(VehicleInput.idle(tick), true, false, false,
                    64.0, false, 0f));
        }
        bankedDrop = 100.0 - solver.y();
        assertTrue(bankedDrop > 1.5,
                "no-assist banked flight must not receive hidden auto trim, drop=" + bankedDrop);
    }

    @Test
    void fiveTemplatesShowOrderedRollAuthorityAndDamping() {
        double[] rollAuthority = new double[FixedWingAeroProfile.values().length];
        double[] dampingResidual = new double[FixedWingAeroProfile.values().length];
        FixedWingAeroProfile[] profiles = FixedWingAeroProfile.values();
        for (int index = 0; index < profiles.length; index++) {
            FixedWingAeroConfig config = FixedWingAeroConfig.template(profiles[index]);
            double speed = config.referenceSpeed() / FixedWingAeroModel.TICKS_PER_SECOND;
            rollAuthority[index] = rampRoll(config, speed, 6);
            dampingResidual[index] = decayRoll(config, speed, 8);
        }
        int biplane = FixedWingAeroProfile.BIPLANE.ordinal();
        int cruiser = FixedWingAeroProfile.CRUISER.ordinal();
        int aerobatic = FixedWingAeroProfile.AEROBATIC.ordinal();
        int jet = FixedWingAeroProfile.JET.ordinal();
        int heavy = FixedWingAeroProfile.HEAVY.ordinal();
        assertTrue(rollAuthority[aerobatic] > rollAuthority[jet]);
        assertTrue(rollAuthority[jet] > rollAuthority[biplane]);
        assertTrue(rollAuthority[biplane] > rollAuthority[cruiser]);
        assertTrue(rollAuthority[cruiser] > rollAuthority[heavy]);
        assertTrue(dampingResidual[heavy] > dampingResidual[aerobatic] * 1.5,
                "heavy must keep rotational momentum far longer than aerobatic");
    }

    @Test
    void fiveTemplatesAreDistinctAndInferredForRealPacks() {
        float biplaneCl = FixedWingAeroConfig.template(FixedWingAeroProfile.BIPLANE).cl0();
        float aerobaticCl = FixedWingAeroConfig.template(FixedWingAeroProfile.AEROBATIC).cl0();
        assertTrue(biplaneCl > aerobaticCl, "biplane and aerobatic templates must differ");

        assertEquals(FixedWingAeroProfile.BIPLANE, FixedWingAeroProfile.infer(
                properties(0.0275f, 45f, 1f, 0.05f)));
        assertEquals(FixedWingAeroProfile.AEROBATIC, FixedWingAeroProfile.infer(
                properties(0.048f, 68f, 1.25f, 0.032f)));
        assertEquals(FixedWingAeroProfile.HEAVY, FixedWingAeroProfile.infer(
                properties(0.055f, 30f, 6f, 0.07f)));
        assertEquals(FixedWingAeroProfile.JET, FixedWingAeroProfile.infer(
                properties(0.08f, 32f, 3.5f, 0.04f)));
        assertEquals(FixedWingAeroProfile.CRUISER, FixedWingAeroProfile.infer(
                properties(0.035f, 28f, 2f, 0.085f)));
    }

    @Test
    void legacyConfigInfersPositiveFiniteSpeedsAndRejectsBadValues() {
        FixedWingAeroConfig inferred = FixedWingAeroConfig.inferFrom(
                properties(0.0275f, 45f, 1f, 0.05f));
        assertEquals(13.75f, inferred.referenceSpeed(), 0.01f);
        assertTrue(inferred.stallSpeed() > 0f && inferred.stallSpeed() < inferred.referenceSpeed());
        assertTrue(inferred.cornerSpeed() >= inferred.stallSpeed());

        FixedWingAeroConfig fromTemplate = FixedWingAeroConfig.template(FixedWingAeroProfile.JET)
                .override(Map.of("cl0", 0.3f, "reference_speed", 33f));
        assertEquals(0.3f, fromTemplate.cl0(), 0f);
        assertEquals(33f, fromTemplate.referenceSpeed(), 0f);

        boolean rejected = false;
        try {
            FixedWingAeroConfig.template(FixedWingAeroProfile.JET)
                    .override(Map.of("max_lift_g", 99f));
        } catch (IllegalArgumentException exception) {
            rejected = true;
            assertTrue(exception.getMessage().contains("max_lift_g"),
                    "validation error must name the offending field");
        }
        assertTrue(rejected, "out-of-range aero values must be rejected");
    }

    // ------------------------------------------------------------------ helpers

    private record Sample(FixedWingAeroState state, double accelX, double accelY) {
    }

    private static Sample sample(FixedWingAeroProfile profile, float rollDeg) {
        FixedWingAeroConfig config = FixedWingAeroConfig.template(profile);
        FixedWingAeroState state = new FixedWingAeroState();
        double speed = config.referenceSpeed() / FixedWingAeroModel.TICKS_PER_SECOND;
        FixedWingAeroModel.step(config, state, 0.0, 0.0, speed, 0f, 0f, rollDeg,
                0f, 0f, 0f, 0f, false, 0.0, 0.0, 0.0);
        return new Sample(state, state.accelX(), state.accelY());
    }

    private static double integrateSpeed(FixedWingAeroConfig config, float pitchDeg,
                                         float thrustAccel, int ticks) {
        FixedWingAeroState state = new FixedWingAeroState();
        double speed = config.referenceSpeed() / FixedWingAeroModel.TICKS_PER_SECOND;
        double vy = 0.0;
        double forwardX = 0.0;
        double forwardY = Math.sin(Math.toRadians(pitchDeg));
        double forwardZ = Math.cos(Math.toRadians(pitchDeg));
        for (int tick = 0; tick < ticks; tick++) {
            FixedWingAeroModel.step(config, state, forwardX * speed, vy, forwardZ * speed,
                    0f, pitchDeg, 0f, 0f, 0f, 0f, thrustAccel, false, 0.0, 0.0, 0.0);
            double nextVx = forwardX * speed + state.accelX();
            double nextVy = vy + state.accelY();
            double nextVz = forwardZ * speed + state.accelZ();
            speed = Math.sqrt(nextVx * nextVx + nextVy * nextVy + nextVz * nextVz);
            vy = nextVy;
        }
        return speed;
    }

    private static double integrateBanked(FixedWingAeroConfig config, float rollDeg,
                                          float aoaDeg, int ticks) {
        FixedWingAeroState state = new FixedWingAeroState();
        double speed = config.referenceSpeed() / FixedWingAeroModel.TICKS_PER_SECOND;
        double vy = 0.0;
        // Hold the requested AoA with a nose-up pitch offset in level flight.
        float pitch = -aoaDeg;
        for (int tick = 0; tick < ticks; tick++) {
            FixedWingAeroModel.step(config, state, 0.0, vy, speed, 0f, pitch, rollDeg,
                    0f, 0f, 0f, 0.25f, false, 0.0, 0.0, 0.0);
            double nextVy = vy + state.accelY();
            double nextVz = speed + state.accelZ();
            speed = Math.sqrt(nextVy * nextVy + nextVz * nextVz);
            vy = nextVy;
        }
        return speed;
    }

    private static double rampRoll(FixedWingAeroConfig config, double speed, int ticks) {
        FixedWingAeroState state = new FixedWingAeroState();
        for (int tick = 0; tick < ticks; tick++) {
            FixedWingAeroModel.step(config, state, 0.0, 0.0, speed, 0f, 0f, 0f,
                    0f, 0f, 1f, 0.0f, false, 0.0, 0.0, 0.0);
        }
        return Math.abs(state.omegaRollDegPerTick());
    }

    private static double decayRoll(FixedWingAeroConfig config, double speed, int ticks) {
        FixedWingAeroState state = new FixedWingAeroState();
        for (int tick = 0; tick < 40; tick++) {
            FixedWingAeroModel.step(config, state, 0.0, 0.0, speed, 0f, 0f, 0f,
                    0f, 0f, 1f, 0.0f, false, 0.0, 0.0, 0.0);
        }
        double peak = Math.abs(state.omegaRollDegPerTick());
        for (int tick = 0; tick < ticks; tick++) {
            FixedWingAeroModel.step(config, state, 0.0, 0.0, speed, 0f, 0f, 0f,
                    0f, 0f, 0f, 0.0f, false, 0.0, 0.0, 0.0);
        }
        return Math.abs(state.omegaRollDegPerTick()) / Math.max(1.0E-6, peak);
    }

    private static AirPhysicsSolver rateSolver(float pitchSpeed, float rollFactor) {
        VehicleProperties properties = VehicleProperties.biplaneDefaults().withOverrides(
                Map.of("wind", 0f, "glideFactor", 0f,
                        "pitchSpeed", pitchSpeed, "rollFactor", rollFactor));
        AirPhysicsSolver solver = new AirPhysicsSolver(properties,
                VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, 1000f, 0f, false, 100f, 1f, 512.0,
                0.0, 100.0, 0.0, 0f, 0f, 1000f, 100f, AfterburnerConfig.DISABLED);
        solver.restore(new VehiclePhysicsState(0.0, 100.0, 0.0, 0.0, 0.0, 0.6, 0f, 0f, 0f,
                1f, 1f, 0f, 1000f, 1000f, 100f, 100f, false, true, false, 0f, 0f, 0f));
        return solver;
    }

    private static void stepRate(AirPhysicsSolver solver, int tick, float pitchInput,
                                 float rollInput) {
        solver.step(new VehiclePhysicsInput(
                VehicleInput.axes(tick, 0f, 0f, pitchInput, rollInput, false).withBodyAxes(),
                true, false, false, 64.0, false, 0f));
    }

    private static VehicleProperties properties(float engineSpeed, float rollFactor, float mass,
                                                float glideFactor) {
        return new VehicleProperties(Map.of(
                VehicleStat.ENGINE_SPEED, engineSpeed,
                VehicleStat.ROLL_FACTOR, rollFactor,
                VehicleStat.MASS, mass,
                VehicleStat.GLIDE_FACTOR, glideFactor));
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
