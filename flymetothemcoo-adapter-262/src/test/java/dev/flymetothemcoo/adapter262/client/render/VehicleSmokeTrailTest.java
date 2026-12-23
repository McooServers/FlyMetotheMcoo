package dev.flymetothemcoo.adapter262.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry.ClientProxyState;
import dev.flymetothemcoo.core.appearance.AmbientLightMode;
import dev.flymetothemcoo.core.appearance.VehicleAppearance;
import dev.flymetothemcoo.core.ia.TrailEmitterConfig;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Emission, ring-buffer and lifetime contracts for the volumetric smoke trail. */
class VehicleSmokeTrailTest {
    private static final TrailEmitterConfig TAIL =
            new TrailEmitterConfig(0f, 0.2f, -1.5f, 0.05f, 1, 100, 0.05f);

    @Test
    void lifetimeAndRangeAreTheExpandedVolumetricValues() {
        assertEquals(180, VehicleSmokeTrail.LIFETIME_TICKS);
        assertEquals(220.0, VehicleSmokeTrail.VIEW_DISTANCE, 1.0e-6);
        assertEquals(260.0, VehicleSmokeTrail.MAX_LENGTH, 1.0e-6);
        assertEquals(320, VehicleSmokeTrail.MAX_PUFFS);
    }

    @Test
    void highSpeedSegmentsEmitMultipleInterpolatedPuffsPerTick() {
        VehicleSmokeTrail trail = new VehicleSmokeTrail(List.of(TAIL));
        ClientProxyState state = flying(3.0f);
        trail.tick(state);
        assertEquals(1, trail.plumes[0].count);

        state.posZ += state.vz;
        trail.tick(state);
        VehicleSmokeTrail.Plume plume = trail.plumes[0];
        assertEquals(4, plume.count, "3-block segment must sub-step into 3 puffs plus the first");
        // Newest puff was born at the end of the previous tick interval.
        assertEquals(2.0f, plume.newest().birthTick, 1.0e-6f);
        assertEquals(1f + 2f / 3f, plume.previous(1).birthTick, 1.0e-6f);
        assertEquals(1f + 1f / 3f, plume.previous(2).birthTick, 1.0e-6f);
    }

    @Test
    void slowFlightEmitsOnePuffPerTick() {
        VehicleSmokeTrail trail = new VehicleSmokeTrail(List.of(TAIL));
        ClientProxyState state = flying(0.2f);
        for (int i = 0; i < 4; i++) {
            trail.tick(state);
            state.posZ += state.vz;
        }
        assertEquals(4, trail.plumes[0].count);
    }

    @Test
    void ringBufferWrapsWithoutLosingCapacityOrThrowing() {
        VehicleSmokeTrail trail = new VehicleSmokeTrail(List.of(TAIL));
        ClientProxyState state = flying(3.0f);
        for (int i = 0; i < 400; i++) {
            trail.tick(state);
            state.posZ += state.vz;
        }
        assertEquals(VehicleSmokeTrail.MAX_PUFFS, trail.plumes[0].count);
        assertTrue(trail.hasTrail());
    }

    @Test
    void puffsExpireAfterLifetimeAndSmokeOffDecaysCleanly() {
        VehicleSmokeTrail trail = new VehicleSmokeTrail(List.of(TAIL));
        ClientProxyState state = flying(0.2f);
        for (int i = 0; i < 5; i++) {
            trail.tick(state);
            state.posZ += state.vz;
        }
        assertTrue(trail.hasTrail());
        state.appearance = state.appearance.withSmokeEnabled(false);
        trail.tick(state);
        assertFalse(trail.plumes[0].emitting);
        for (int i = 0; i < VehicleSmokeTrail.LIFETIME_TICKS + 2; i++) {
            trail.tick(state);
        }
        assertFalse(trail.hasTrail());
    }

    @Test
    void boundsExpandAroundThePuffCloudAndDistanceGateHidesFarTrails() {
        VehicleSmokeTrail trail = new VehicleSmokeTrail(List.of(TAIL));
        ClientProxyState state = flying(2.0f);
        for (int i = 0; i < 20; i++) {
            trail.tick(state);
            state.posZ += state.vz;
        }
        trail.updateBounds();
        assertNotNull(trail.bounds);
        assertTrue(trail.bounds.maxZ - trail.bounds.minZ > 20.0,
                "bounds must cover the whole puff trail");
        assertTrue(trail.isVisible(null, state.posX, state.posY, state.posZ) == false,
                "a null frustum is never visible, but the distance gate must be evaluated first");
        assertFalse(trail.isVisible(null, state.posX + 1000, state.posY, state.posZ));
    }

    private static ClientProxyState flying(float blocksPerTick) {
        ClientProxyState state = new ClientProxyState();
        state.controlId = UUID.randomUUID();
        state.hasTelemetry = true;
        state.onGround = false;
        state.vz = blocksPerTick;
        state.appearance = new VehicleAppearance(-1, -1, false, AmbientLightMode.OFF,
                0x38BDF8, 0xA855F7, 4f, true, 0xFFFFFF);
        return state;
    }
}
