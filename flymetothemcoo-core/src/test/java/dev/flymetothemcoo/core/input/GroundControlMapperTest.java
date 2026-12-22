package dev.flymetothemcoo.core.input;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Ground key reinterpretation contract: W throttle, Space brake, S brake/reverse, Shift drift. */
class GroundControlMapperTest {
    private static final float EPSILON = 1.0E-6f;

    @Test
    void wIsTheForwardThrottleAndSpaceIsAPureIndependentBrake() {
        GroundControlMapper.Controls w = GroundControlMapper.map(
                true, false, false, false, false, false);
        assertEquals(1f, w.throttle(), EPSILON);
        assertFalse(w.brake());
        assertFalse(w.handbrake());

        GroundControlMapper.Controls space = GroundControlMapper.map(
                false, true, false, false, false, false);
        assertEquals(0f, space.throttle(), EPSILON,
                "Space must never add forward throttle");
        assertTrue(space.brake(), "Space is the dedicated foot brake");

        GroundControlMapper.Controls wPlusSpace = GroundControlMapper.map(
                true, true, false, false, false, false);
        assertEquals(1f, wPlusSpace.throttle(), EPSILON,
                "W keeps the throttle request for a launch charge");
        assertTrue(wPlusSpace.brake(),
                "Space stays an independent brake bit for launch control");
        assertFalse(wPlusSpace.handbrake());
    }

    @Test
    void sSendsReverseThrottleWithTheBrakePedalReleased() {
        GroundControlMapper.Controls reverse = GroundControlMapper.map(
                false, false, true, false, false, false);
        assertEquals(-1f, reverse.throttle(), EPSILON);
        assertFalse(reverse.brake(),
                "brake=true would stop before the solver's reverse branch could engage");
    }

    @Test
    void wPlusSIsTheEmergencyBothPedalsBrake() {
        GroundControlMapper.Controls both = GroundControlMapper.map(
                true, false, true, false, false, false);
        assertEquals(0f, both.throttle(), EPSILON);
        assertTrue(both.brake());
        GroundControlMapper.Controls spaceAndReverse = GroundControlMapper.map(
                false, true, true, false, false, false);
        assertEquals(-1f, spaceAndReverse.throttle(), EPSILON);
        assertTrue(spaceAndReverse.brake(),
                "Space remains a brake even while S requests reverse");
    }

    @Test
    void steeringKeepsTheLeftPositivePlatformConvention() {
        assertEquals(1f, GroundControlMapper.map(false, false, false, true, false, false)
                .steer(), EPSILON);
        assertEquals(-1f, GroundControlMapper.map(false, false, false, false, true, false)
                .steer(), EPSILON);
        assertEquals(0f, GroundControlMapper.map(false, false, false, true, true, false)
                .steer(), EPSILON);
    }

    @Test
    void shiftIsTheHandbrakeIndependentOfTheThrottleAndBrakeAxes() {
        GroundControlMapper.Controls drifting = GroundControlMapper.map(
                true, false, false, true, false, true);
        assertEquals(1f, drifting.throttle(), EPSILON);
        assertEquals(1f, drifting.steer(), EPSILON);
        assertTrue(drifting.handbrake());
        assertFalse(drifting.brake());
        assertFalse(GroundControlMapper.map(false, false, false, false, false, false)
                .handbrake());
        assertTrue(GroundControlMapper.map(true, true, false, false, false, true)
                .handbrake(), "Shift stays a dedicated handbrake while Space brakes");
    }

    @Test
    void gTriggersTheHornInsteadOfLandingGearOnlyOnGroundVehicles() {
        assertTrue(GroundControlMapper.hornInsteadOfGear(true));
        assertFalse(GroundControlMapper.hornInsteadOfGear(false));
    }
}