package dev.flymetothemcoo.adapter262.client.state;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyFlightParamsPayload;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry.ClientProxyState;
import dev.flymetothemcoo.api.AeroStatus;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** API 1.12 client aero cache: instance-matched apply, explicit clear and stale/profile gates. */
class ClientProxyStateAeroTest {
    private static final AeroStatus SAMPLE = new AeroStatus(80f, 4.2f, -1.5f, 10f, -5f, 20f,
            1.8f, 0.3f, false, true);

    @Test
    void aeroSnapshotAppliesAndClearFrameRemovesIt() {
        ClientProxyState state = new ClientProxyState();
        ClientProxyPacketApplier.applyAeroTelemetry(state, SAMPLE);
        assertSame(SAMPLE, state.aero);

        ClientProxyPacketApplier.applyAeroTelemetry(state, null);
        assertNull(state.aero);
    }

    @Test
    void aeroStatusRequiresAirplaneProfileAndLiveTelemetry() {
        ClientProxyState state = new ClientProxyState();
        stampLive(state, "AIRPLANE");
        assertTrue(ClientProxyApiMapper.aeroStatusOf(state).isPresent());
        assertEquals(SAMPLE, ClientProxyApiMapper.aeroStatusOf(state).orElseThrow());

        state.flightParams = params("HELICOPTER");
        assertTrue(ClientProxyApiMapper.aeroStatusOf(state).isEmpty());
        state.flightParams = params("SPACESHIP");
        assertTrue(ClientProxyApiMapper.aeroStatusOf(state).isEmpty());
    }

    @Test
    void aeroStatusExpiresAfterTenClientTicksAndNeedsLiveTelemetry() {
        ClientProxyState state = new ClientProxyState();
        stampLive(state, "AIRPLANE");
        assertTrue(ClientProxyApiMapper.aeroStatusOf(state).isPresent());

        state.aeroTick = ClientProxyStateRegistry.clientTick() - 11;
        assertTrue(ClientProxyApiMapper.aeroStatusOf(state).isEmpty());

        stampLive(state, "AIRPLANE");
        state.hasTelemetry = false;
        assertTrue(ClientProxyApiMapper.aeroStatusOf(state).isEmpty());
    }

    @Test
    void liveAeroFlightStatusRequiresTheAirborneAeroPhase() {
        ClientProxyState state = new ClientProxyState();
        stampLive(state, "AIRPLANE");
        assertTrue(state.liveAeroFlightStatus() != null);

        state.aero = new AeroStatus(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, false, false);
        assertNull(state.liveAeroFlightStatus());
        assertTrue(state.liveAeroStatus() != null);
        assertFalse(state.liveAeroFlightStatus() != null);
    }

    private static void stampLive(ClientProxyState state, String profile) {
        int now = ClientProxyStateRegistry.clientTick();
        state.controlId = UUID.randomUUID();
        state.hasTelemetry = true;
        state.telemetryTick = now;
        state.aero = SAMPLE;
        state.aeroTick = now;
        state.flightParams = params(profile);
    }

    private static ProxyFlightParamsPayload params(String profile) {
        return new ProxyFlightParamsPayload(1, profile, 1f, 1f, 1f, 1f, 1f, 1f, 1f);
    }
}
