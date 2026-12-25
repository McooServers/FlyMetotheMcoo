package dev.flymetothemcoo.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.ia.AfterburnerConfig;
import dev.flymetothemcoo.core.ia.VehicleProperties;
import dev.flymetothemcoo.core.physics.AdvancedControls;
import dev.flymetothemcoo.core.physics.AirPhysicsSolver;
import dev.flymetothemcoo.core.physics.GroundPhysicsConfig;
import dev.flymetothemcoo.core.physics.GroundPhysicsSolver;
import dev.flymetothemcoo.core.physics.GroundProfile;
import dev.flymetothemcoo.core.physics.VehiclePhysicsInput;
import dev.flymetothemcoo.core.physics.VehiclePhysicsState;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AdvancedControlsTest {
    private static final VehicleProperties PROPS = VehicleProperties.biplaneDefaults().withOverrides(
            Map.of("wind", 0f, "groundPitch", 0f, "stabilizer", 0.9f, "glideFactor", 0f,
                    "verticalSpeed", 0.0325f, "helicopterStrafeSpeed", 0.045f));
    private static final VehicleInput NEUTRAL = VehicleInput.axes(1, 0, 0, 0, 0, false);

    @Test
    void samplesKeepSeparateChannelsAndClampOnlyOnRequest() {
        VehicleInput axes = VehicleInput.axes(7, 1.2f, -2, Float.NaN, 2, true);
        assertTrue(axes.advanced());
        assertEquals(-2, axes.yaw());
        assertEquals(0, axes.steer());
        assertTrue(Float.isNaN(axes.pitch()));
        assertEquals(VehicleInput.axes(7, 1, -1, 0, 1, true), axes.clamped());
        assertFalse(VehicleInput.axes(7, 0, 0, 0, 1, false).isIdle());
        assertFalse(VehicleInput.axes(7, 0, 1, 0, 0, false).isIdle());
        assertFalse(VehicleInput.idle(7).advanced());
        assertTrue(NEUTRAL.advanced());
    }

    @Test
    void requireUsableRatesAndExplicitProfileEvenWhenLegacySolverDefaultsToAirplane() {
        for (float invalid : new float[] {0, -1, Float.NaN, Float.POSITIVE_INFINITY}) {
            assertFalse(AdvancedControls.supported("AIRPLANE", invalid, 4, 45));
            assertFalse(AdvancedControls.supported("HELICOPTER", 5, invalid, 45));
            assertFalse(AdvancedControls.supported("ROTORCRAFT", 5, 4, invalid));
        }
        VehicleInput full = VehicleInput.axes(1, 1, 1, 1, 1, false);
        for (String profile : new String[] {null, "SPACECRAFT", "AIRSHIP", "QUADCOPTER"}) {
            assertFalse(AdvancedControls.supported(profile, 5, 4, 45));
            AirPhysicsSolver solver = airborne(profile, 0);
            step(solver, full);
            assertAttitude(solver, 0, 0, 0);
            assertEquals(0, solver.engineTarget());
        }
        GroundPhysicsSolver ground = new GroundPhysicsSolver(
                GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), PROPS, 100, 0, false, 100,
                1, 512, 0, 64, 0, 0, 0, 100, 100);
        ground.step(new VehiclePhysicsInput(full, true, false, 64, false));
        assertEquals(0, ground.engineTarget());
        assertEquals(0, ground.speedBlocksPerTick());
    }

    @ParameterizedTest
    @ValueSource(strings = {"HELICOPTER", "ROTORCRAFT"})
    void individualRatesAndNeutralHoldWithoutBankingOrStabilizer(String profile) {
        assertTrue(AdvancedControls.supported(profile, 5, 4, 45));
        AirPhysicsSolver solver = airborne(profile, 0);
        step(solver, VehicleInput.axes(1, 0, 1, 0, 0, false));
        assertAttitude(solver, 5, 0, 0);
        step(solver, VehicleInput.axes(2, 0, 0, 1, 0, false));
        assertAttitude(solver, 5, 4, 0);
        step(solver, VehicleInput.axes(3, 0, 0, 0, 1, false));
        assertAttitude(solver, 5, 4, 4.5f);
        for (int i = 0; i < 10; i++) {
            step(solver, NEUTRAL);
            assertAttitude(solver, 5, 4, 4.5f);
        }
        step(solver, VehicleInput.axes(4, 0, -1, -1, -1, false));
        assertAttitude(solver, 0, 0, 0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"HELICOPTER", "ROTORCRAFT"})
    void keepGroundProtectionAndRejectUnpilotedAxes(String profile) {
        AirPhysicsSolver solver = grounded(profile);
        VehicleInput axes = VehicleInput.axes(1, 0, 1, -1, 1, false);
        solver.step(new VehiclePhysicsInput(axes, true, false, 64, false));
        assertAttitude(solver, 5, 0, 0);
        assertTrue(solver.onGround());
        solver = airborne(profile, 0);
        solver.step(new VehiclePhysicsInput(axes, false, false, 64, false));
        assertAttitude(solver, 0, 0, 0);
    }

    @Test
    void airplaneAllowsContinuousRollButLimitsPitchAndHonoursPowerChange() {
        AirPhysicsSolver solver = airborneFast("AIRPLANE", 0);
        assertEquals(180, AdvancedControls.rollLimit("AIRPLANE"));
        assertEquals(75, AdvancedControls.pitchLimit("AIRPLANE"));
        float previousRoll = solver.roll();
        for (int tick = 1; tick <= 80; tick++) {
            step(solver, VehicleInput.axes(tick, 0, 0, -1, 1, false));
            float rollDelta = wrap(solver.roll() - previousRoll);
            assertTrue(Math.abs(rollDelta) < 15f,
                    "fixed-wing roll must stay smooth, jump=" + rollDelta);
            previousRoll = solver.roll();
        }
        assertTrue(solver.pitch() <= -70f, "sustained pitch input must reach the 75 degree limit");
        assertTrue(Math.abs(solver.roll()) > 60f, "fixed-wing advanced roll must keep rotating");
        step(solver, VehicleInput.axes(81, -1, 0, 0, 0, false));
        step(solver, NEUTRAL);
        assertTrue(Double.isFinite(solver.roll()) && Double.isFinite(solver.pitch()));
    }

    @Test
    void airplaneAdvancedAxesAreRateBasedAndDamped() {
        AirPhysicsSolver solver = airborneFast("AIRPLANE", 0);
        step(solver, VehicleInput.axes(1, 0, 1, 0, 0, false));
        assertTrue(solver.yaw() > 0.2f, "advanced yaw input must turn right");
        float yawAfterInput = solver.yaw();
        step(solver, NEUTRAL);
        step(solver, NEUTRAL);
        assertTrue(solver.yaw() >= yawAfterInput,
                "released yaw rate must coast, never reverse abruptly");

        solver = airborneFast("AIRPLANE", 0);
        step(solver, VehicleInput.axes(2, 0, 0, -1, 0, false));
        assertTrue(solver.pitch() < -0.2f, "advanced pitch input must pitch up");
        solver = airborneFast("AIRPLANE", 0);
        step(solver, VehicleInput.axes(3, 0, 0, 0, 1, false));
        assertTrue(solver.roll() > 0.2f, "advanced roll input must bank right");
    }

    @Test
    void fixedWingGroundStillRejectsUnpilotedAdvancedAxes() {
        AirPhysicsSolver solver = grounded("AIRPLANE");
        solver.step(new VehiclePhysicsInput(VehicleInput.axes(1, 0, 1, -1, 1, false),
                true, false, false, 64, false, 0f));
        assertTrue(solver.onGround());
        assertEquals(0f, solver.roll(), 1e-4f);
        solver = airborneFast("AIRPLANE", 0);
        solver.step(new VehiclePhysicsInput(VehicleInput.axes(1, 0, 1, -1, 1, false),
                false, false, 64, false));
        assertAttitude(solver, 0, 0, 0);
    }

    @Test
    void negotiatedFixedWingPitchCrossesVerticalAndStartsFromRestoredPose() {
        var solver = airborneFast("AIRPLANE", 90);
        VehiclePhysicsState level = solver.state();
        for (int tick = 0; tick < 80 && solver.pitch() > -90f; tick++) {
            step(solver, VehicleInput.axes(tick, 0, 0, -1, 0, false).withBodyAxes());
        }
        assertTrue(solver.pitch() < -90f,
                "body-axis pitch must cross vertical, got " + solver.pitch());
        assertEquals(90f, solver.yaw(), 1e-3f);

        solver.restore(level);
        step(solver, VehicleInput.axes(33, 0, 1, 0, 0, false).withBodyAxes());
        assertTrue(solver.yaw() > 90.2f, "right yaw must increment from the restored pose");
    }

    @Test
    void returningToSimpleControlsDoesNotReapplyOldStickHistory() {
        AirPhysicsSolver solver = airborneFast("AIRPLANE", 0);
        VehicleInput left = new VehicleInput(1, 0, 1, 0, false);
        step(solver, left);
        assertTrue(solver.roll() <= 0f, "left steer must bank left");
        float bankedLeft = solver.roll();
        for (int i = 0; i < 30; i++) {
            step(solver, VehicleInput.idle(i + 10));
        }
        assertTrue(Math.abs(solver.roll()) < Math.abs(bankedLeft),
                "releasing the stick must not leave the old bank in place");

        step(solver, VehicleInput.axes(2, 0, 1, 0, 1, false));
        step(solver, VehicleInput.idle(3));
        float yawBefore = solver.yaw();
        step(solver, left);
        step(solver, left);
        assertTrue(solver.yaw() < yawBefore + 1f,
                "left steering must turn left without replaying advanced history");
        assertTrue(solver.roll() < 1f);
    }

    @ParameterizedTest
    @ValueSource(strings = {"HELICOPTER", "ROTORCRAFT"})
    void rotorCanSpinUpOnCollectiveAloneAndHasBoundedTilt(String profile) {
        AirPhysicsSolver solver = grounded(profile);
        for (int tick = 0; tick < 90; tick++) {
            solver.step(new VehiclePhysicsInput(VehicleInput.axes(tick, 1, 0, 0, 0, false),
                    true, false, 64, false));
        }
        assertEquals(1, solver.engineTarget());
        assertTrue(solver.y() > 64);
        assertAttitude(solver, 0, 0, 0);
        assertEquals(48, AdvancedControls.pitchLimit(profile));
        assertEquals(48, AdvancedControls.rollLimit(profile));
        for (int tick = 0; tick < 20; tick++) {
            step(solver, VehicleInput.axes(tick, 0, 0, 1, -1, false));
        }
        assertAttitude(solver, 0, 48, -48);
    }

    @ParameterizedTest
    @ValueSource(strings = {"HELICOPTER", "ROTORCRAFT"})
    void stillAirHoverIsAnEquilibriumAndAxesAllowCorrections(String profile) {
        AirPhysicsSolver solver = airborne(profile, 0);
        for (int tick = 0; tick < 200; tick++) {
            step(solver, NEUTRAL);
        }
        assertEquals(0, solver.speedBlocksPerTick(), 1e-8);
        assertEquals(100, solver.y(), 1e-8);
        step(solver, VehicleInput.axes(1, 0, 1, 0, 0, false));
        step(solver, NEUTRAL);
        assertEquals(0, solver.speedBlocksPerTick(), 1e-8, "yaw cannot cause strafe");
        for (int sign : new int[] {-1, 1}) {
            solver = airborne(profile, 0);
            step(solver, VehicleInput.axes(2, sign, 0, 0, 0, false));
            assertEquals(sign * 0.0325, solver.vy(), 1e-6);
            solver = airborne(profile, 0);
            step(solver, VehicleInput.axes(3, 0, 0, sign, 0, false));
            assertTrue(sign * solver.vz() > 0);
            solver = airborne(profile, 90);
            step(solver, VehicleInput.axes(4, 0, 0, 0, sign, false));
            assertTrue(sign * solver.vz() < 0, "bank follows vehicle heading");
            assertEquals(0, solver.vx(), 1e-7);
            double bankOnly = solver.vz();
            solver = airborne(profile, 90);
            step(solver, VehicleInput.axes(5, 1, 0, 0, sign, false));
            assertEquals(0, solver.vx(), 1e-7, "collective follows the same tilted rotor");
            assertEquals(-0.0325 * Math.sin(Math.toRadians(sign * 4.5)),
                    solver.vz() - bankOnly, 1e-7);
        }
    }

    @Test
    void helicopterBodyAxesAndHeadingRelativeStrafeAreIndependent() {
        var solver = airborne("HELICOPTER", 90);
        for (int i = 0; i < 20; i++) {
            step(solver, VehicleInput.rotor(i, 0, 0, 0, 0, 0.5f));
        }
        assertAttitude(solver, 90, 0, 0);
        assertEquals(-0.15, solver.vz(), 1e-6);
        assertEquals(0, solver.vx(), 1e-6);
        for (int i = 0; i < 8; i++) {
            step(solver, VehicleInput.rotor(i, 0, 0, 0, 0, 0));
        }
        assertEquals(0, solver.vz(), 1e-6);
        for (int i = 0; i < 32; i++) {
            step(solver, VehicleInput.rotor(i, 0, 0, -1, 0, 0.5f));
        }
        assertTrue(solver.pitch() < -90);
        for (int i = 0; i < 32; i++) {
            step(solver, VehicleInput.rotor(i, 0, 0, 1, 0, 0));
        }
        assertAttitude(solver, 90, 0, 0);
        for (int i = 0; i < 23; i++) {
            step(solver, VehicleInput.rotor(i, 0, 0, 0, 1, 0));
        }
        assertTrue(solver.roll() > 90);
    }

    private static AirPhysicsSolver grounded(String profile) {
        return new AirPhysicsSolver(PROPS, profile, 100, 0, false, 100, 1, 512,
                0, 64, 0, 0, 0, 100, 100, AfterburnerConfig.DISABLED);
    }

    private static AirPhysicsSolver airborne(String profile, float yaw) {
        AirPhysicsSolver solver = grounded(profile);
        solver.restore(new VehiclePhysicsState(0, 100, 0, 0, 0, 0, yaw, 0, 0,
                1, 1, 0, 100, 100, 100, 100, false, true, false, 0, 0, 0));
        return solver;
    }

    /** Airborne with cruise speed so the fixed-wing authority curve sits at its design point. */
    private static AirPhysicsSolver airborneFast(String profile, float yaw) {
        AirPhysicsSolver solver = grounded(profile);
        solver.restore(new VehiclePhysicsState(0, 100, 0, 0, 0, 0.6, yaw, 0, 0,
                1, 1, 0, 100, 100, 100, 100, false, true, false, 0, 0, 0));
        return solver;
    }

    private static void step(AirPhysicsSolver solver, VehicleInput control) {
        solver.step(new VehiclePhysicsInput(control, true, false, 0, false));
    }

    private static void assertAttitude(AirPhysicsSolver solver, float yaw, float pitch, float roll) {
        assertEquals(yaw, solver.yaw(), 1e-5f);
        assertEquals(pitch, solver.pitch(), 1e-5f);
        assertEquals(roll, solver.roll(), 1e-5f);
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
