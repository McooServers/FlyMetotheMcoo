package dev.flymetothemcoo.adapter262.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.api.AeroStatus;
import dev.flymetothemcoo.core.physics.FixedWingAeroConfig;
import dev.flymetothemcoo.core.physics.FixedWingAeroModel;
import dev.flymetothemcoo.core.physics.FixedWingAeroProfile;
import dev.flymetothemcoo.core.physics.FixedWingAeroState;
import org.junit.jupiter.api.Test;

/** API 1.12 fixed-wing aero snapshot projection and clear-frame contract (no Minecraft runtime). */
class VehicleRuntimeAeroTelemetryTest {
    private static final float EPSILON = 1.0E-4f;

    @Test
    void nonAirplaneProfilesNeverProduceAeroStatus() {
        assertNull(VehicleRuntime.buildAeroStatus("HELICOPTER", false, new FixedWingAeroState()));
        assertNull(VehicleRuntime.buildAeroStatus("SPACESHIP", false, new FixedWingAeroState()));
        assertNull(VehicleRuntime.buildAeroStatus(null, false, new FixedWingAeroState()));
        assertNull(VehicleRuntime.buildAeroStatus("AIRPLANE", false, null));
    }

    @Test
    void groundedSnapshotKeepsAirspeedAndZeroesRatesLoadAndStall() {
        FixedWingAeroState state = sampleState();
        AeroStatus grounded = VehicleRuntime.buildAeroStatus("AIRPLANE", true, state);
        assertNotNull(grounded);
        assertEquals(state.airspeedMps(), grounded.airspeed(), EPSILON);
        assertEquals(state.aoaDeg(), grounded.aoaDeg(), EPSILON);
        assertEquals(state.sideslipDeg(), grounded.sideslipDeg(), EPSILON);
        assertEquals(0f, grounded.yawRateDeg());
        assertEquals(0f, grounded.pitchRateDeg());
        assertEquals(0f, grounded.rollRateDeg());
        assertEquals(0f, grounded.loadFactorG());
        assertEquals(0f, grounded.stallFactor());
        assertFalse(grounded.stalling());
        assertFalse(grounded.aeroActive());
    }

    @Test
    void airborneSnapshotCarriesEverySimcadeChannel() {
        FixedWingAeroState state = sampleState();
        AeroStatus status = VehicleRuntime.buildAeroStatus("AIRPLANE", false, state);
        assertNotNull(status);
        assertEquals(state.airspeedMps(), status.airspeed(), EPSILON);
        assertEquals(state.aoaDeg(), status.aoaDeg(), EPSILON);
        assertEquals(state.sideslipDeg(), status.sideslipDeg(), EPSILON);
        assertEquals(state.yawRateDegPerSec(), status.yawRateDeg(), EPSILON);
        assertEquals(state.pitchRateDegPerSec(), status.pitchRateDeg(), EPSILON);
        assertEquals(state.rollRateDegPerSec(), status.rollRateDeg(), EPSILON);
        assertEquals(state.loadFactorG(), status.loadFactorG(), EPSILON);
        assertEquals(state.stallFactor(), status.stallFactor(), EPSILON);
        assertEquals(state.stalling(), status.stalling());
        assertTrue(status.aeroActive());
    }

    @Test
    void aeroClearFrameFiresExactlyOnceAfterTheFinalSnapshot() {
        assertTrue(VehicleRuntime.shouldSendAeroClear(false, true));
        assertFalse(VehicleRuntime.shouldSendAeroClear(true, true));
        assertFalse(VehicleRuntime.shouldSendAeroClear(false, false));
    }

    private static FixedWingAeroState sampleState() {
        FixedWingAeroConfig config = FixedWingAeroConfig.template(FixedWingAeroProfile.CRUISER);
        FixedWingAeroState state = new FixedWingAeroState();
        double speed = config.referenceSpeed() / 20.0;
        FixedWingAeroModel.step(config, state, 0.0, 0.0, speed, 0f, 0f, 45f,
                0f, 0f, 0f, 0f, false, 0.0, 0.0, 0.0);
        return state;
    }
}
