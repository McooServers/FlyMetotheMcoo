package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Per-instance tuning value object: validation, normalization and bounds clamping. */
class VehicleTuningTest {

    @Test
    void acceptsTheFullSpectrumAndNormalizesNegativeZero() {
        VehicleTuning tuning = new VehicleTuning(-1f, 1f, -0.0f, 0.5f, -0.5f, 1f, -1f, 0f,
                "  Track  ");
        assertEquals(-1f, tuning.gearRatio(), 0f);
        assertEquals(1f, tuning.driftBalance(), 0f);
        assertEquals(0f, tuning.brakeBias(), 0f);
        assertEquals(0f, Float.floatToIntBits(tuning.brakeBias()),
                "+0.0f canonical bits for negative zero");
        assertEquals(0.5f, tuning.suspension(), 0f);
        assertEquals(-0.5f, tuning.steeringRatio(), 0f);
        assertEquals(1f, tuning.diffSplit(), 0f);
        assertEquals(-1f, tuning.diffAccel(), 0f);
        assertEquals(0f, tuning.diffCoast(), 0f);
        assertEquals("Track", tuning.presetName(), "name is trimmed");

        VehicleTuning stock = new VehicleTuning(-0.0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, "");
        assertEquals(VehicleTuning.STOCK, stock, "record equality must see -0.0f as stock");
        assertTrue(stock.isStock());
    }

    @Test
    void rejectsNonFiniteAndOutOfRangeAxes() {
        assertThrows(IllegalArgumentException.class,
                () -> new VehicleTuning(Float.NaN, 0f, 0f, 0f, 0f, 0f, 0f, 0f, ""));
        assertThrows(IllegalArgumentException.class,
                () -> new VehicleTuning(0f, Float.POSITIVE_INFINITY, 0f, 0f, 0f, 0f, 0f, 0f, ""));
        assertThrows(IllegalArgumentException.class,
                () -> new VehicleTuning(0f, 0f, Float.NEGATIVE_INFINITY, 0f, 0f, 0f, 0f, 0f, ""));
        assertThrows(IllegalArgumentException.class,
                () -> new VehicleTuning(1.01f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, ""));
        assertThrows(IllegalArgumentException.class,
                () -> new VehicleTuning(0f, -1.01f, 0f, 0f, 0f, 0f, 0f, 0f, ""));
    }

    @Test
    void sanitizeRepairsInsteadOfRejecting() {
        VehicleTuning repaired = VehicleTuning.sanitize(Float.NaN, Float.POSITIVE_INFINITY, 2f,
                -2f, 0.5f, Float.NEGATIVE_INFINITY, 1f, 0f, " A\u0000B\tC ");
        assertEquals(0f, repaired.gearRatio(), 0f);
        assertEquals(0f, repaired.driftBalance(), 0f);
        assertEquals(1f, repaired.brakeBias(), 0f);
        assertEquals(-1f, repaired.suspension(), 0f);
        assertEquals(0.5f, repaired.steeringRatio(), 0f);
        assertEquals(0f, repaired.diffSplit(), 0f);
        assertEquals(1f, repaired.diffAccel(), 0f);
        assertEquals("ABC", repaired.presetName(), "control characters removed and trimmed");
        assertTrue(repaired.hasValidAxes());
    }

    @Test
    void presetNameIsCappedAtFortyEightCharacters() {
        String longName = "x".repeat(120);
        assertEquals(48, new VehicleTuning(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, longName)
                .presetName().length());
    }

    @Test
    void isStockIgnoresThePresetNameAndDetectsAnyAxis() {
        assertTrue(VehicleTuning.STOCK.isStock());
        assertTrue(new VehicleTuning(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, "Favourite").isStock());
        assertFalse(new VehicleTuning(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0.01f, "").isStock());
        assertFalse(new VehicleTuning(-0.01f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, "").isStock());
    }

    @Test
    void clampToUsesAuthoredBoundsAndReturnsSameInstanceWhenUnchanged() {
        GroundTuningBounds race = GroundTuningBounds.defaultsFor(GroundProfile.RACE);
        VehicleTuning inside = new VehicleTuning(0.5f, 0.1f, -0.2f, 0.3f, 0.4f, 0f, 0f, 0f,
                "R");
        assertSame(inside, inside.clampTo(race, null));

        VehicleTuning outside = new VehicleTuning(1f, 1f, 1f, 1f, 1f, 0f, 0f, 0f, "");
        VehicleTuning clamped = outside.clampTo(race, null);
        assertEquals(race.gearMax(), clamped.gearRatio(), 0f);
        assertEquals(race.driftMax(), clamped.driftBalance(), 0f);
        assertEquals(race.brakeMax(), clamped.brakeBias(), 0f);
        assertEquals(race.suspensionMax(), clamped.suspension(), 0f);
        assertEquals(race.steeringMax(), clamped.steeringRatio(), 0f);
        assertNotSame(outside, clamped);
    }

    @Test
    void lockedBoundsCollapseEveryBaseAxis() {
        VehicleTuning tuning = new VehicleTuning(1f, -1f, 1f, -1f, 1f, 0f, 0f, 0f, "Locked");
        VehicleTuning locked = tuning.clampTo(GroundTuningBounds.LOCKED, null);
        assertTrue(locked.isStock());
        assertEquals("Locked", locked.presetName(), "the preset name survives clamping");
    }

    @Test
    void drivetrainCapabilityInvariantsZeroTheDifferentialAxes() {
        VehicleTuning tuning = new VehicleTuning(0f, 0f, 0f, 0f, 0f, 1f, -1f, 1f, "");
        VehicleTuning noDrivetrain = tuning.clampTo(GroundTuningBounds.FULL, null);
        assertEquals(0f, noDrivetrain.diffSplit(), 0f);
        assertEquals(0f, noDrivetrain.diffAccel(), 0f);
        assertEquals(0f, noDrivetrain.diffCoast(), 0f);

        VehicleTuning fwd = tuning.clampTo(GroundTuningBounds.FULL, DriveLayout.fwd());
        assertEquals(0f, fwd.diffSplit(), 0f, "diff split only exists on AWD");
        assertEquals(-1f, fwd.diffAccel(), 0f, "LSD remains tunable on FWD");
        assertEquals(1f, fwd.diffCoast(), 0f);

        VehicleTuning rwd = tuning.clampTo(GroundTuningBounds.FULL, DriveLayout.rwd());
        assertEquals(0f, rwd.diffSplit(), 0f);

        VehicleTuning awd = tuning.clampTo(GroundTuningBounds.FULL, DriveLayout.awd(0.5f));
        assertEquals(1f, awd.diffSplit(), 0f, "AWD keeps the front torque split offset");
        assertEquals(-1f, awd.diffAccel(), 0f);
    }
}
