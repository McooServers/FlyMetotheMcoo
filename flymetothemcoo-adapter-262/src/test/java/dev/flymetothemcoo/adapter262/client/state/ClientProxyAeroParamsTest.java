package dev.flymetothemcoo.adapter262.client.state;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyAeroParamsPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyConfigPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyFlightParamsPayload;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry.ClientProxyState;
import dev.flymetothemcoo.api.AeroParams;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** API 1.12 client cache: receive, query, clear and non-airplane filtering. */
class ClientProxyAeroParamsTest {
    private static final AeroParams PARAMS = new AeroParams("instance-a", "pack:plane",
            40f, 18f, 36f, 0.3f, 0.09f, 0.6f, 6f, 16f, 0.35f, 0.8f, 0.05f, 0.8f,
            0.4f, 0.7f, 1.2f, 1.1f, 0.9f, 0.5f);

    @Test
    void receiverStoresAndClearsTheEnvelope() {
        int entityId = 424242;
        try {
            ClientProxyStateRegistry.onAeroParams(
                    new ProxyAeroParamsPayload(entityId, PARAMS));
            ClientProxyState state = ClientProxyStateRegistry.activeStates().get(entityId);
            assertSame(PARAMS, state.aeroParams);

            ClientProxyStateRegistry.onAeroParams(
                    new ProxyAeroParamsPayload(entityId, null));
            assertNull(state.aeroParams, "the null frame must clear the cached envelope");
        } finally {
            ClientProxyStateRegistry.remove(entityId);
        }
    }

    @Test
    void queryRequiresAirplaneProfileAndAReceivedEnvelope() {
        ClientProxyState state = state("instance-a", "AIRPLANE");
        state.aeroParams = PARAMS;
        assertTrue(ClientProxyApiMapper.aeroParamsOf(state).isPresent());
        assertEquals(PARAMS, ClientProxyApiMapper.aeroParamsOf(state).orElseThrow());

        state.flightParams = params("HELICOPTER");
        assertTrue(ClientProxyApiMapper.aeroParamsOf(state).isEmpty(),
                "a non-airplane profile must never expose the static wing envelope");
        state.flightParams = params("SPACESHIP");
        assertTrue(ClientProxyApiMapper.aeroParamsOf(state).isEmpty());

        state.flightParams = params("AIRPLANE");
        state.hasTelemetry = false;
        assertTrue(ClientProxyApiMapper.aeroParamsOf(state).isEmpty(),
                "stale tracking must not expose a cached envelope");

        ClientProxyState missing = state("instance-b", "AIRPLANE");
        assertTrue(ClientProxyApiMapper.aeroParamsOf(missing).isEmpty());
        assertTrue(ClientProxyApiMapper.aeroParamsOf(null).isEmpty());
    }

    @Test
    void applySeamKeepsTheExactFrameReferenceAndClears() {
        ClientProxyState state = state("instance-a", "AIRPLANE");
        ClientProxyStateRegistry.applyAeroParams(state, new ProxyAeroParamsPayload(1, PARAMS));
        assertSame(PARAMS, state.aeroParams);
        ClientProxyStateRegistry.applyAeroParams(state, new ProxyAeroParamsPayload(1, null));
        assertNull(state.aeroParams);
        ClientProxyStateRegistry.applyAeroParams(null, new ProxyAeroParamsPayload(1, PARAMS));
    }

    private static ClientProxyState state(String instanceId, String profile) {
        ClientProxyState state = new ClientProxyState();
        state.config = new ProxyConfigPayload(7, "pack:plane", "model.bbmodel",
                1.1f, 1.4f, 0f, 0.5f, 0f, 0f, 0f, 0f, 5f, 90f, 60f, 1f, 64f, 1f,
                0f, 0f, false, 1f, 0f, true, instanceId, false, false, List.of());
        state.flightParams = params(profile);
        state.controlId = UUID.randomUUID();
        state.hasTelemetry = true;
        state.telemetryTick = ClientProxyStateRegistry.clientTick();
        return state;
    }

    private static ProxyFlightParamsPayload params(String profile) {
        return new ProxyFlightParamsPayload(1, profile, 1f, 1f, 1f, 1f, 1f, 1f, 1f);
    }
}
