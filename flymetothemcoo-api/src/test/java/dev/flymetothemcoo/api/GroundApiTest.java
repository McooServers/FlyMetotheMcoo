package dev.flymetothemcoo.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.api.internal.ClientQueryBackend;
import dev.flymetothemcoo.api.internal.GroundProviderEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Pure-Java contract tests for the 1.3 ground-vehicle API. */
class GroundApiTest {
    @BeforeEach
    @AfterEach
    void resetFacade() {
        FlyMeApi.clearFlightSimProviders();
        FlyMeApi.clearGroundControlProviders();
        FlyMeApi.bindClientQueryBackend(null);
    }

    @Test
    void wheelApiIsOptional() {
        assertTrue(FlyMeApi.getGroundWheelTelemetry(42, .5f).isEmpty());
        assertEquals("1.11", FlyMeApi.API_VERSION);
        assertEquals(FlyMeApi.API_VERSION, FlyMeApi.apiVersion());
    }

    @Test
    void groundStatusClampsUnitChannelsAndKeepsNaNSemantics() {
        GroundVehicleStatus status = status("instance-a", 0.5f, 10f, -0.4f, 0.8f);
        assertEquals("instance-a", status.instanceId());
        assertEquals("pack:car", status.definitionId());
        assertEquals(120, status.serverTick());
        assertEquals(0.5f, status.partialTick());
        assertEquals(10f, status.forwardSpeedMps());
        assertEquals(36f, status.speedKmh(), 1.0E-4f);
        assertEquals(-0.4f, status.steeringWheelNorm());
        assertEquals(0.8f, status.launchCharge());
        assertTrue(status.braking());
        assertTrue(status.onGround());
        assertFalse(status.reversing());
        assertTrue(status.toString().contains("instance-a"));

        GroundVehicleStatus unbounded = new GroundVehicleStatus("i", "p", 1,
                Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.NaN,
                Float.NEGATIVE_INFINITY, -9f, Float.NaN, Float.NaN, Float.NaN, Float.NaN,
                Float.NaN, Float.NaN, Float.NaN,
                false, false, false, false, true, false, false, false, 9f);
        assertTrue(Float.isNaN(unbounded.partialTick()));
        assertTrue(Float.isNaN(unbounded.forwardSpeedMps()));
        assertTrue(Float.isNaN(unbounded.speedKmh()));
        assertTrue(Float.isNaN(unbounded.wheelSpinDeg()));
        assertTrue(Float.isNaN(unbounded.wheelSteerDeg()));
        assertTrue(Float.isNaN(unbounded.driftAngleDeg()));
        assertEquals(-1f, unbounded.steeringWheelNorm());
        assertEquals(1f, unbounded.launchCharge());
        assertTrue(Float.isNaN(unbounded.suspensionRr()));
    }

    @Test
    void groundStatusIsAnImmutableValueSnapshot() {
        GroundVehicleStatus first = status("instance-a", 0.25f, 10f, 0.1f, 0.2f);
        GroundVehicleStatus same = status("instance-a", 0.25f, 10f, 0.1f, 0.2f);
        GroundVehicleStatus other = status("instance-b", 0.25f, 10f, 0.1f, 0.2f);
        assertEquals(first, same);
        assertEquals(first.hashCode(), same.hashCode());
        assertNotEquals(first, other);

        GroundVehicleStatus nulls = new GroundVehicleStatus(null, null, 0, 0f,
                0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f,
                false, false, false, false, false, false, false, false, 0f);
        assertEquals("", nulls.instanceId());
        assertEquals("", nulls.definitionId());
    }

    @Test
    void groundParamsKeepProfileAndNaNSemantics() {
        GroundVehicleParams params = new GroundVehicleParams("i", "pack:car", " race ",
                28f, 8f, 0.5f, 0.45f, 2.6f, 1.5f, 6f, true, 1.5f, 0.38f, true);
        assertEquals("RACE", params.groundProfile());
        assertEquals(28f, params.maxForwardSpeed());
        assertEquals(8f, params.maxReverseSpeed());
        assertEquals(0.5f, params.stepHeight());
        assertEquals(0.45f, params.wheelRadius());
        assertEquals(2.6f, params.wheelbase());
        assertEquals(1.5f, params.trackWidth());
        assertEquals(6f, params.collisionSafeSpeed());
        assertTrue(params.launchControlEnabled());
        assertEquals(1.5f, params.launchChargeSeconds());
        assertEquals(0.38f, params.launchSpeedRatio());
        assertTrue(params.revSoundSupported());

        GroundVehicleParams unknown = new GroundVehicleParams("i", "p", "hovercar",
                Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 0f, 0f, 0f, 0f,
                false, Float.NaN, Float.NaN, false);
        assertEquals("", unknown.groundProfile());
        assertTrue(Float.isNaN(unknown.maxForwardSpeed()));
        assertTrue(Float.isNaN(unknown.maxReverseSpeed()));
        assertTrue(Float.isNaN(unknown.stepHeight()));
        assertFalse(unknown.launchControlEnabled());

        GroundVehicleParams same = new GroundVehicleParams("i", "pack:car", "RACE",
                28f, 8f, 0.5f, 0.45f, 2.6f, 1.5f, 6f, true, 1.5f, 0.38f, true);
        assertEquals(params, same);
        assertEquals(params.hashCode(), same.hashCode());
        assertTrue(params.toString().contains("RACE"));
    }

    @Test
    void groundContextIsAnImmutableValueSnapshot() {
        GroundControlContext context = context("instance-a");
        assertEquals("instance-a", context.instanceId());
        assertEquals("pack:car", context.definitionId());
        assertEquals("STREET", context.groundProfile());
        assertEquals(1.5, context.x());
        assertEquals(64.0, context.y());
        assertEquals(-2.5, context.z());
        assertEquals(0.2, context.vx());
        assertEquals(0.01, context.vy());
        assertEquals(-0.3, context.vz());
        assertEquals(90f, context.yaw());
        assertEquals(4f, context.pitch());
        assertEquals(7f, context.roll());
        assertEquals(12f, context.forwardSpeedMps());
        assertEquals(3f, context.driftAngleDeg());
        assertEquals(0.25f, context.steeringWheelNorm());
        assertTrue(context.onGround());
        assertTrue(context.braking());
        assertFalse(context.handbraking());
        assertEquals(0.5f, context.launchCharge());
        assertEquals(40f, context.fuel());
        assertEquals(60f, context.maxFuel());
        assertEquals(90f, context.health());
        assertEquals(100f, context.maxHealth());
        assertTrue(context.powerAvailable());
        assertTrue(context.lightsOn());
        assertEquals(context, context("instance-a"));
        assertEquals(context.hashCode(), context("instance-a").hashCode());
        assertNotEquals(context, context("instance-b"));

        GroundControlContext nulls = new GroundControlContext(null, null, null,
                0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, false, false, false, false, false,
                false, false, false, 0, 0, 0, 0, 0, false, false);
        assertEquals("", nulls.instanceId());
        assertEquals("", nulls.definitionId());
        assertEquals("", nulls.groundProfile());
        assertTrue(context.toString().contains("instance-a"));
    }

    @Test
    void groundProviderRegistrationIsOrderedDeduplicatedAndRemovable() {
        List<String> calls = new ArrayList<>();
        GroundControlProvider first = (context, sink) -> {
            calls.add("first");
            return true;
        };
        GroundControlProvider second = (context, sink) -> {
            calls.add("second");
            return true;
        };
        assertFalse(FlyMeApi.registerGroundControlProvider(null));
        assertTrue(FlyMeApi.registerGroundControlProvider(first,
                ProviderMetadata.of("alpha", "Alpha Ground", "1.3.0")));
        assertFalse(FlyMeApi.registerGroundControlProvider(first),
                "the same provider instance must not register twice");
        assertTrue(FlyMeApi.registerGroundControlProvider(second));
        assertEquals(2, FlyMeApi.registeredGroundControlProviderCount());
        assertTrue(FlyMeApi.hasRegisteredGroundControlProvider());

        List<GroundProviderEntry> snapshot = FlyMeApi.groundControlProviderSnapshot();
        assertEquals(2, snapshot.size());
        assertSame(first, snapshot.get(0).provider());
        assertEquals("alpha", snapshot.get(0).metadata().modId());
        assertSame(second, snapshot.get(1).provider());
        assertEquals(ProviderMetadata.empty(), snapshot.get(1).metadata());

        assertTrue(FlyMeApi.unregisterGroundControlProvider(first));
        assertFalse(FlyMeApi.unregisterGroundControlProvider(first));
        assertFalse(FlyMeApi.unregisterGroundControlProvider(null));
        assertEquals(1, FlyMeApi.registeredGroundControlProviderCount());
        assertSame(second, FlyMeApi.groundControlProviderSnapshot().get(0).provider());

        assertTrue(FlyMeApi.unregisterGroundControlProvider(second));
        assertFalse(FlyMeApi.hasRegisteredGroundControlProvider());
        assertEquals(0, FlyMeApi.registeredGroundControlProviderCount());
        assertTrue(calls.isEmpty());
    }

    @Test
    void groundQueriesReturnEmptyWithoutABoundBackend() {
        assertTrue(FlyMeApi.currentGroundStatus().isEmpty());
        assertTrue(FlyMeApi.groundStatus("instance").isEmpty());
        assertTrue(FlyMeApi.groundStatus(null).isEmpty());
        assertTrue(FlyMeApi.groundStatus("  ").isEmpty());
        assertTrue(FlyMeApi.currentGroundParams().isEmpty());
        assertTrue(FlyMeApi.groundParams("instance").isEmpty());
        assertTrue(FlyMeApi.groundParams(null).isEmpty());
        assertTrue(FlyMeApi.groundParams("  ").isEmpty());

        // A backend that only implements the pre-1.3 abstract methods still compiles and fails
        // closed through the new default methods.
        ClientQueryBackend legacy = new LegacyBackend();
        FlyMeApi.bindClientQueryBackend(legacy);
        assertTrue(FlyMeApi.currentGroundStatus().isEmpty());
        assertTrue(FlyMeApi.groundStatus("instance").isEmpty());
        assertTrue(FlyMeApi.currentGroundParams().isEmpty());
        assertTrue(FlyMeApi.groundParams("instance").isEmpty());
    }

    @Test
    void groundQueriesDelegateToBoundBackendAndIsolateFailures() {
        GroundVehicleStatus status = status("instance-a", 0.5f, 12f, 0.2f, 0.6f);
        GroundVehicleParams params = new GroundVehicleParams("instance-a", "pack:car", "STREET",
                28f, 8f, 0.5f, 0.45f, 2.6f, 1.5f, 6f, true, 1.5f, 0.38f, true);
        FlyMeApi.bindClientQueryBackend(new GroundBackend(status, params));

        assertSame(status, FlyMeApi.currentGroundStatus().orElseThrow());
        assertSame(status, FlyMeApi.groundStatus("instance-a").orElseThrow());
        assertSame(params, FlyMeApi.currentGroundParams().orElseThrow());
        assertSame(params, FlyMeApi.groundParams("instance-a").orElseThrow());

        FlyMeApi.bindClientQueryBackend(new ThrowingGroundBackend());
        assertTrue(FlyMeApi.currentGroundStatus().isEmpty());
        assertTrue(FlyMeApi.groundStatus("instance-a").isEmpty());
        assertTrue(FlyMeApi.currentGroundParams().isEmpty());
        assertTrue(FlyMeApi.groundParams("instance-a").isEmpty());
    }

    private static GroundVehicleStatus status(String instanceId, float partialTick,
                                               float forwardSpeedMps, float steeringWheelNorm,
                                               float launchCharge) {
        return new GroundVehicleStatus(instanceId, "pack:car", 120, partialTick,
                forwardSpeedMps, 720f, 12f, steeringWheelNorm, 2.5f, -1f, 3f,
                0.1f, -0.1f, 0.2f, -0.2f, true, false, false, false, true,
                false, true, false, launchCharge);
    }

    private static GroundControlContext context(String instanceId) {
        return new GroundControlContext(instanceId, "pack:car", "STREET",
                1.5, 64.0, -2.5, 0.2, 0.01, -0.3, 90f, 4f, 7f, 12f, 3f, 0.25f,
                true, true, false, false, false, true, false, false, 0.5f,
                40f, 60f, 90f, 100f, true, true);
    }

    private static final class LegacyBackend implements ClientQueryBackend {
        @Override
        public Optional<VehicleAttitude> currentVehicleAttitude() {
            return Optional.empty();
        }

        @Override
        public Optional<VehicleAttitude> vehicleAttitude(String instanceId) {
            return Optional.empty();
        }

        @Override
        public Optional<VehicleFlightParams> currentVehicleFlightParams() {
            return Optional.empty();
        }

        @Override
        public Optional<VehicleFlightParams> vehicleFlightParams(String instanceId) {
            return Optional.empty();
        }
    }

    private record GroundBackend(GroundVehicleStatus status, GroundVehicleParams params)
            implements ClientQueryBackend {
        @Override
        public Optional<VehicleAttitude> currentVehicleAttitude() {
            return Optional.empty();
        }

        @Override
        public Optional<VehicleAttitude> vehicleAttitude(String instanceId) {
            return Optional.empty();
        }

        @Override
        public Optional<VehicleFlightParams> currentVehicleFlightParams() {
            return Optional.empty();
        }

        @Override
        public Optional<VehicleFlightParams> vehicleFlightParams(String instanceId) {
            return Optional.empty();
        }

        @Override
        public Optional<GroundVehicleStatus> currentGroundStatus() {
            return Optional.of(status);
        }

        @Override
        public Optional<GroundVehicleStatus> groundStatus(String instanceId) {
            return "instance-a".equals(instanceId) ? Optional.of(status) : Optional.empty();
        }

        @Override
        public Optional<GroundVehicleParams> currentGroundParams() {
            return Optional.of(params);
        }

        @Override
        public Optional<GroundVehicleParams> groundParams(String instanceId) {
            return "instance-a".equals(instanceId) ? Optional.of(params) : Optional.empty();
        }
    }

    private static final class ThrowingGroundBackend implements ClientQueryBackend {
        @Override
        public Optional<VehicleAttitude> currentVehicleAttitude() {
            return Optional.empty();
        }

        @Override
        public Optional<VehicleAttitude> vehicleAttitude(String instanceId) {
            return Optional.empty();
        }

        @Override
        public Optional<VehicleFlightParams> currentVehicleFlightParams() {
            return Optional.empty();
        }

        @Override
        public Optional<VehicleFlightParams> vehicleFlightParams(String instanceId) {
            return Optional.empty();
        }

        @Override
        public Optional<GroundVehicleStatus> currentGroundStatus() {
            throw new IllegalStateException("disconnected");
        }

        @Override
        public Optional<GroundVehicleStatus> groundStatus(String instanceId) {
            throw new IllegalStateException("disconnected");
        }

        @Override
        public Optional<GroundVehicleParams> currentGroundParams() {
            throw new IllegalStateException("disconnected");
        }

        @Override
        public Optional<GroundVehicleParams> groundParams(String instanceId) {
            throw new IllegalStateException("disconnected");
        }
    }
}
