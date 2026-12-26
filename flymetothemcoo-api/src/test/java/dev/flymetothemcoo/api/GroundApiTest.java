package dev.flymetothemcoo.api;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.api.internal.ClientQueryBackend;
import dev.flymetothemcoo.api.internal.GroundProviderEntry;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Pure-Java contract tests for the ground-vehicle API, including the 1.11 wheel feedback types. */
class GroundApiTest {
    @BeforeEach
    @AfterEach
    void resetFacade() {
        FlyMeApi.clearFlightSimProviders();
        FlyMeApi.clearGroundControlProviders();
        FlyMeApi.clearGroundTuningAddons();
        FlyMeApi.clearAirTuningAddons();
        FlyMeApi.bindClientQueryBackend(null);
    }

    @Test
    void apiVersionAndMissingWheelBackend() {
        assertEquals("1.12", FlyMeApi.API_VERSION);
        assertTrue(FlyMeApi.getGroundWheelTelemetry(42, 1).isEmpty());
        assertTrue(FlyMeApi.getGroundWheelTelemetry(42, Float.NaN).isEmpty());
        assertEquals(FlyMeApi.API_VERSION, FlyMeApi.apiVersion());
    }

    @Test
    void wheelFramesAreImmutableAndBounded() {
        var tyre = new WheelTelemetry(true, true, false, .5f);
        var wheels = new ArrayList<>(List.of(tyre, tyre, tyre, tyre));
        var frame = new GroundWheelTelemetry(3, 6, false, 0, wheels);
        wheels.clear();
        assertEquals(4, frame.wheels().size());
        assertThrows(UnsupportedOperationException.class, () -> frame.wheels().clear());
        assertThrows(IllegalArgumentException.class, () -> new GroundWheelTelemetry(3, 6, false, 0, wheels));
        assertThrows(IllegalArgumentException.class, () -> new WheelTelemetry(false, true, true, 0));
        assertThrows(IllegalArgumentException.class, () -> new WheelTelemetry(true, true, false, Float.NaN));
    }

    @Test
    void wheelFeedbackDelegatesToBackendAndFailsClosed() {
        var tyre = new WheelTelemetry(true, true, false, .5f);
        var frame = new GroundWheelTelemetry(9, 12, false, 1.5f, List.of(tyre, tyre, tyre, tyre));
        FlyMeApi.bindClientQueryBackend(new WheelBackend(frame, false));
        assertSame(frame, FlyMeApi.getGroundWheelTelemetry(9, .5f).orElseThrow());
        assertTrue(FlyMeApi.getGroundWheelTelemetry(10, .5f).isEmpty());
        assertTrue(FlyMeApi.getGroundWheelTelemetry(9, Float.NaN).isEmpty());
        assertTrue(FlyMeApi.getGroundWheelTelemetry(9, Float.POSITIVE_INFINITY).isEmpty());

        FlyMeApi.bindClientQueryBackend(new WheelBackend(frame, true));
        assertTrue(FlyMeApi.getGroundWheelTelemetry(9, .5f).isEmpty(),
                "a backend failure must never escape the API boundary");
    }

    @Test
    void groundWheelTelemetryRejectsMalformedFrames() {
        var tyre = new WheelTelemetry(true, true, false, .5f);
        var four = List.of(tyre, tyre, tyre, tyre);
        assertDoesNotThrow(() -> new GroundWheelTelemetry(1, 0, false, 0, four));
        assertThrows(IllegalArgumentException.class,
                () -> new GroundWheelTelemetry(1, -1, false, 0, four));
        assertThrows(IllegalArgumentException.class,
                () -> new GroundWheelTelemetry(1, 0, false, Float.NaN, four));
        assertThrows(IllegalArgumentException.class,
                () -> new GroundWheelTelemetry(1, 0, false, Float.POSITIVE_INFINITY, four));
        assertThrows(IllegalArgumentException.class,
                () -> new GroundWheelTelemetry(1, 0, false, 0, null));
        assertThrows(IllegalArgumentException.class,
                () -> new GroundWheelTelemetry(1, 0, false, 0, Arrays.asList(tyre, null, tyre, tyre)));
        assertThrows(IllegalArgumentException.class,
                () -> new GroundWheelTelemetry(1, 0, false, 0, List.of(tyre, tyre, tyre)));
        assertThrows(IllegalArgumentException.class,
                () -> new GroundWheelTelemetry(1, 0, false, 0, List.of(tyre, tyre, tyre, tyre, tyre)));
    }

    @Test
    void wheelTelemetryEnforcesFiniteBoundedAndAirborneContract() {
        assertDoesNotThrow(() -> new WheelTelemetry(true, false, false, 1));
        assertDoesNotThrow(() -> new WheelTelemetry(true, false, false, -1));
        assertThrows(IllegalArgumentException.class,
                () -> new WheelTelemetry(true, false, false, 1.0001f));
        assertThrows(IllegalArgumentException.class,
                () -> new WheelTelemetry(true, false, false, -1.0001f));
        assertThrows(IllegalArgumentException.class,
                () -> new WheelTelemetry(true, false, false, Float.NEGATIVE_INFINITY));
        assertThrows(IllegalArgumentException.class,
                () -> new WheelTelemetry(false, true, false, .1f));
        assertThrows(IllegalArgumentException.class,
                () -> new WheelTelemetry(false, true, true, 0));
        assertDoesNotThrow(() -> new WheelTelemetry(false, true, false, 0),
                "an airborne wheel may still report its drivetrain connection");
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

    @Test
    void groundTuningValueObjectsValidateSanitizeAndClamp() {
        GroundTuning stock = GroundTuning.STOCK;
        assertTrue(stock.isStock());
        assertTrue(stock.hasValidAxes());

        GroundTuning draft = GroundTuning.of(0.25f, -0.5f, 0.75f, -1f, 1f);
        assertEquals(0.25f, draft.gearRatio());
        assertEquals(-0.5f, draft.driftBalance());
        assertEquals(0.75f, draft.brakeBias());
        assertEquals(-1f, draft.suspension());
        assertEquals(1f, draft.steeringRatio());
        assertTrue(draft.hasValidAxes());

        GroundTuning repaired = GroundTuning.sanitize(Float.NaN, 2f, -2f, 0.5f, -0.0f);
        assertTrue(repaired.hasValidAxes());
        assertEquals(0f, repaired.gearRatio());
        assertEquals(1f, repaired.driftBalance());
        assertEquals(-1f, repaired.brakeBias());
        assertEquals(0.5f, repaired.suspension());
        assertEquals(0f, repaired.steeringRatio());

        GroundTuningBounds partial = new GroundTuningBounds(
                -0.5f, 0.5f, -0.25f, 0.25f, -0.75f, 0.75f, -1f, 0f, 0f, 1f);
        GroundTuning clamped = partial.clamp(new GroundTuning(0.9f, -0.9f, 0f, 0.5f, -0.2f));
        assertEquals(0.5f, clamped.gearRatio());
        assertEquals(-0.25f, clamped.driftBalance());
        assertEquals(0f, clamped.brakeBias());
        assertEquals(0f, clamped.suspension());
        assertEquals(0f, clamped.steeringRatio());
        assertSame(clamped, GroundTuningBounds.FULL.clamp(clamped));
        assertSame(draft, draft.clampTo(GroundTuningBounds.FULL));
        assertTrue(GroundTuningBounds.FULL.tunable());
        assertFalse(GroundTuningBounds.LOCKED.tunable());
        assertEquals(GroundTuning.STOCK, GroundTuningBounds.LOCKED.clamp(draft));
    }

    @Test
    void differentialDistinguishesStockAndOffsetSemantics() {
        Differential stock = Differential.stock(0.4f, 0.2f, 0.1f);
        assertEquals(0.4f, stock.split());
        assertEquals(0.2f, stock.accel());
        assertEquals(0.1f, stock.coast());
        assertTrue(stock.hasFiniteValues());
        assertFalse(stock.isZero());

        Differential offset = Differential.offset(-0.5f, 0.5f, -1f);
        assertEquals(-0.5f, offset.split());
        assertEquals(0.5f, offset.accel());
        assertEquals(-1f, offset.coast());
        assertTrue(Differential.ZERO.isZero());

        assertThrows(IllegalArgumentException.class, () -> Differential.stock(-0.1f, 0f, 0f));
        assertThrows(IllegalArgumentException.class, () -> Differential.offset(1.1f, 0f, 0f));
        assertThrows(IllegalArgumentException.class, () -> new Differential(Float.NaN, 0f, 0f));
        assertThrows(IllegalArgumentException.class,
                () -> new GroundTuning(Float.NaN, 0f, 0f, 0f, 0f));
        assertThrows(IllegalArgumentException.class,
                () -> new GroundTuningBounds(0.5f, -0.5f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f));
    }

    @Test
    void groundTuningAddonRegistrationIsOrderedDeduplicatedAndRemovable() {
        GroundTuningAddon first = new RecordingAddon();
        GroundTuningAddon second = new RecordingAddon();
        assertFalse(FlyMeApi.registerGroundTuningAddon(null));
        assertTrue(FlyMeApi.registerGroundTuningAddon(first));
        assertFalse(FlyMeApi.registerGroundTuningAddon(first),
                "the same add-on instance must not register twice");
        assertTrue(FlyMeApi.registerGroundTuningAddon(second));
        assertEquals(2, FlyMeApi.registeredGroundTuningAddonCount());
        assertTrue(FlyMeApi.hasRegisteredGroundTuningAddon());
        assertSame(first, FlyMeApi.groundTuningAddonSnapshot().get(0));
        assertSame(second, FlyMeApi.groundTuningAddonSnapshot().get(1));

        assertTrue(FlyMeApi.unregisterGroundTuningAddon(first));
        assertFalse(FlyMeApi.unregisterGroundTuningAddon(first));
        assertFalse(FlyMeApi.unregisterGroundTuningAddon(null));
        assertEquals(1, FlyMeApi.registeredGroundTuningAddonCount());
        assertSame(second, FlyMeApi.groundTuningAddonSnapshot().get(0));
        assertTrue(FlyMeApi.unregisterGroundTuningAddon(second));
        assertFalse(FlyMeApi.hasRegisteredGroundTuningAddon());
        assertEquals(0, FlyMeApi.registeredGroundTuningAddonCount());
    }

    @Test
    void groundTuningContextSubmitClampsAndDelegates() {
        GroundTuningBounds bounds = new GroundTuningBounds(
                -0.5f, 0.5f, -0.5f, 0.5f, -0.5f, 0.5f, -0.5f, 0.5f, -0.5f, 0.5f);
        List<GroundTuning> submitted = new ArrayList<>();
        List<String> names = new ArrayList<>();
        GroundTuningContext context = new GroundTuningContext("i", "p:car", "Car",
                GroundTuning.STOCK, bounds, "awd", Differential.stock(0.4f, 0f, 0f),
                Differential.ZERO, "preset",
                (tuning, differential, presetName) -> {
                    submitted.add(tuning);
                    names.add(presetName);
                    return true;
                });
        assertEquals("AWD", context.drivetrainType());
        assertTrue(context.submit(new GroundTuning(0.9f, -0.9f, 0f, 0f, 0f),
                Differential.offset(0f, 0.25f, 0f), "Hill"));
        assertEquals(1, submitted.size());
        assertEquals(0.5f, submitted.get(0).gearRatio());
        assertEquals(-0.5f, submitted.get(0).driftBalance());
        assertEquals("Hill", names.get(0));

        GroundTuningContext detached = new GroundTuningContext(null, null, null, null, null,
                null, null, null, null, null);
        assertEquals("", detached.instanceId());
        assertEquals("", detached.definitionId());
        assertEquals(GroundTuning.STOCK, detached.currentTuning());
        assertEquals(GroundTuningBounds.FULL, detached.bounds());
        assertEquals(Differential.ZERO, detached.stockDifferential());
        assertFalse(detached.submit(GroundTuning.STOCK, Differential.ZERO, ""));
    }

    @Test
    void groundParamsCarryTuningBoundsAndDrivetrainWithoutBreakingLegacyConstructor() {
        GroundTuningBounds bounds = new GroundTuningBounds(
                -0.7f, 0.7f, -0.6f, 0.65f, -0.7f, 0.7f, -0.75f, 0.7f, -0.7f, 0.7f);
        GroundVehicleParams modern = new GroundVehicleParams("i", "p:car", "STREET",
                28f, 8f, 0.5f, 0.45f, 2.6f, 1.5f, 6f, true, 1.5f, 0.38f, true,
                bounds, "rwd");
        assertEquals(bounds, modern.tuningBounds());
        assertEquals("RWD", modern.drivetrainType());
        GroundVehicleParams legacy = new GroundVehicleParams("i", "p:car", "STREET",
                28f, 8f, 0.5f, 0.45f, 2.6f, 1.5f, 6f, true, 1.5f, 0.38f, true);
        assertEquals(GroundTuningBounds.LOCKED, legacy.tuningBounds());
        assertEquals("", legacy.drivetrainType());
        assertNotEquals(modern, legacy);
        assertTrue(modern.toString().contains("RWD"));
    }

    private static final class RecordingAddon implements GroundTuningAddon {
        @Override
        public boolean overridesNativeEditor(GroundTuningContext context) {
            return true;
        }

        @Override
        public void openEditor(GroundTuningContext context) {
        }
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

    private record WheelBackend(GroundWheelTelemetry frame, boolean throwing)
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
        public Optional<GroundWheelTelemetry> groundWheelTelemetry(int entityId) {
            if (throwing) throw new IllegalStateException("disconnected");
            return entityId == frame.entityId() ? Optional.of(frame) : Optional.empty();
        }
    }
}
