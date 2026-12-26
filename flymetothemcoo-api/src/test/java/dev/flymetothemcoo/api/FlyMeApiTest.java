package dev.flymetothemcoo.api;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.api.internal.ClientQueryBackend;
import dev.flymetothemcoo.api.internal.ProviderEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Pure-Java contract tests for the standalone public API facade and DTOs. */
class FlyMeApiTest {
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
    void versionIsStableAndFrozen() {
        assertEquals("1.13", FlyMeApi.API_VERSION);
        assertEquals(FlyMeApi.API_VERSION, FlyMeApi.apiVersion());
    }

    @Test
    void providerRegistrationIsOrderedDeduplicatedAndRemovable() {
        List<String> calls = new ArrayList<>();
        FlightSimControlProvider first = (context, sink) -> {
            calls.add("first");
            return true;
        };
        FlightSimControlProvider second = (context, sink) -> {
            calls.add("second");
            return true;
        };
        assertFalse(FlyMeApi.registerFlightSimProvider(null));
        assertTrue(FlyMeApi.registerFlightSimProvider(first,
                ProviderMetadata.of("alpha", "Alpha Flight", "1.2.3")));
        assertFalse(FlyMeApi.registerFlightSimProvider(first),
                "the same provider instance must not register twice");
        assertTrue(FlyMeApi.registerFlightSimProvider(second));
        assertEquals(2, FlyMeApi.registeredFlightSimProviderCount());
        assertTrue(FlyMeApi.hasRegisteredFlightSimProvider());

        List<ProviderEntry> snapshot = FlyMeApi.flightSimProviderSnapshot();
        assertEquals(2, snapshot.size());
        assertSame(first, snapshot.get(0).provider());
        assertEquals("alpha", snapshot.get(0).metadata().modId());
        assertSame(second, snapshot.get(1).provider());
        assertEquals(ProviderMetadata.empty(), snapshot.get(1).metadata());

        assertTrue(FlyMeApi.unregisterFlightSimProvider(first));
        assertFalse(FlyMeApi.unregisterFlightSimProvider(first));
        assertFalse(FlyMeApi.unregisterFlightSimProvider(null));
        assertEquals(1, FlyMeApi.registeredFlightSimProviderCount());
        assertSame(second, FlyMeApi.flightSimProviderSnapshot().get(0).provider());

        assertTrue(FlyMeApi.unregisterFlightSimProvider(second));
        assertFalse(FlyMeApi.hasRegisteredFlightSimProvider());
        assertEquals(0, FlyMeApi.registeredFlightSimProviderCount());
    }

    @Test
    void queriesReturnEmptyWithoutABoundBackend() {
        assertTrue(FlyMeApi.currentControlCapabilities().isEmpty());
        assertTrue(FlyMeApi.requestCameraOverride("example", "instance", CameraFollowOptions.FULL).isEmpty());
        assertTrue(FlyMeApi.currentVehicleAttitude().isEmpty());
        assertTrue(FlyMeApi.vehicleAttitude("instance").isEmpty());
        assertTrue(FlyMeApi.currentVehicleFlightParams().isEmpty());
        assertTrue(FlyMeApi.vehicleFlightParams("instance").isEmpty());
        assertTrue(FlyMeApi.vehicleAttitude(null).isEmpty());
        assertTrue(FlyMeApi.vehicleFlightParams("  ").isEmpty());
        assertFalse(FlyMeApi.collectiveAvailable());
        assertTrue(FlyMeApi.currentRotorStatus().isEmpty());
        assertTrue(FlyMeApi.rotorStatus(null).isEmpty());
        assertTrue(FlyMeApi.rotorStatus("  ").isEmpty());
        assertTrue(FlyMeApi.rotorStatus("instance-a").isEmpty());
    }

    @Test
    void queriesDelegateToBoundBackendAndIsolateFailures() {
        VehicleAttitude attitude = attitude("instance-a", 12.5f);
        VehicleFlightParams params = params("instance-a", 64.0, 4.0);
        FlyMeApi.bindClientQueryBackend(new FakeBackend(attitude, params));

        assertEquals(Optional.of(attitude), FlyMeApi.currentVehicleAttitude());
        assertEquals(Optional.of(attitude), FlyMeApi.vehicleAttitude("instance-a"));
        assertEquals(Optional.of(params), FlyMeApi.currentVehicleFlightParams());
        assertEquals(Optional.of(params), FlyMeApi.vehicleFlightParams("instance-a"));

        FlyMeApi.bindClientQueryBackend(new ThrowingBackend());
        assertTrue(FlyMeApi.currentVehicleAttitude().isEmpty());
        assertTrue(FlyMeApi.vehicleAttitude("instance-a").isEmpty());
        assertTrue(FlyMeApi.currentVehicleFlightParams().isEmpty());
        assertTrue(FlyMeApi.vehicleFlightParams("instance-a").isEmpty());

        FlyMeApi.bindClientQueryBackend(null);
        assertTrue(FlyMeApi.currentVehicleAttitude().isEmpty());
    }

    @Test
    void providerMetadataNormalizesAndComparesByValue() {
        ProviderMetadata metadata = ProviderMetadata.of("  alpha  ", " Alpha Flight ", " 1.2.3 ");
        assertEquals("alpha", metadata.modId());
        assertEquals("Alpha Flight", metadata.name());
        assertEquals("1.2.3", metadata.version());
        assertEquals(metadata, ProviderMetadata.of("alpha", "Alpha Flight", "1.2.3"));
        assertEquals(metadata.hashCode(), ProviderMetadata.of("alpha", "Alpha Flight", "1.2.3")
                .hashCode());
        assertNotEquals(metadata, ProviderMetadata.of("beta", "Alpha Flight", "1.2.3"));
        assertTrue(metadata.toString().contains("alpha"));
        assertTrue(metadata.toString().contains("Alpha Flight"));
        assertTrue(metadata.toString().contains("1.2.3"));

        String longText = "x".repeat(ProviderMetadata.MAX_TEXT_LENGTH + 20);
        ProviderMetadata capped = ProviderMetadata.of(longText, longText, longText);
        assertEquals(ProviderMetadata.MAX_TEXT_LENGTH, capped.modId().length());
        assertEquals(ProviderMetadata.MAX_TEXT_LENGTH, capped.name().length());
        assertEquals(ProviderMetadata.MAX_TEXT_LENGTH, capped.version().length());
        assertEquals(ProviderMetadata.empty(), ProviderMetadata.of(null, " ", null));
        assertSame(ProviderMetadata.empty(), ProviderMetadata.of(null, null, null));
    }

    @Test
    void attitudeIsAnImmutableValueSnapshot() {
        VehicleAttitude first = attitude("instance-a", 17.5f);
        VehicleAttitude same = attitude("instance-a", 17.5f);
        VehicleAttitude other = attitude("instance-b", 17.5f);
        assertEquals(first, same);
        assertEquals(first.hashCode(), same.hashCode());
        assertNotEquals(first, other);
        assertEquals("instance-a", first.instanceId());
        assertEquals("pack:plane", first.definitionId());
        assertEquals("AIRPLANE", first.flightProfile());
        assertEquals(10.0, first.x());
        assertEquals(64.0, first.y());
        assertEquals(-3.0, first.z());
        assertEquals(0.1, first.velocityX());
        assertEquals(0.02, first.velocityY());
        assertEquals(-0.3, first.velocityZ());
        assertEquals(90.0f, first.yaw());
        assertEquals(5.0f, first.pitch());
        assertEquals(17.5f, first.roll());
        assertTrue(first.onGround());
        assertTrue(first.hasPilot());
        assertTrue(first.localPlayerPiloting());
        assertEquals(0.5f, first.partialTick());
        assertTrue(first.toString().contains("instance-a"));

        VehicleAttitude nulls = new VehicleAttitude(null, null, null, 0, 0, 0, 0, 0, 0,
                0, 0, 0, false, false, false, 0);
        assertEquals("", nulls.instanceId());
        assertEquals("", nulls.definitionId());
        assertEquals("", nulls.flightProfile());
    }

    @Test
    void flightParamsIsAnImmutableValueSnapshotAndKeepsNaNSemantics() {
        VehicleFlightParams first = params("instance-a", Double.NaN, Double.NaN);
        VehicleFlightParams same = params("instance-a", Double.NaN, Double.NaN);
        VehicleFlightParams knownGround = params("instance-a", 60.0, 4.0);
        assertEquals(first, same);
        assertEquals(first.hashCode(), same.hashCode());
        assertNotEquals(first, knownGround);
        assertEquals("instance-a", first.instanceId());
        assertEquals("pack:plane", first.definitionId());
        assertEquals("AIRPLANE", first.flightProfile());
        assertEquals(0.025f, first.engineSpeed());
        assertEquals(3.5f, first.yawSpeed());
        assertEquals(4.0f, first.pitchSpeed());
        assertEquals(0.18f, first.lift());
        assertEquals(0.075f, first.glideFactor());
        assertEquals(30.0f, first.rollFactor());
        assertEquals(2.0f, first.mass());
        assertTrue(Double.isNaN(first.groundY()));
        assertTrue(Double.isNaN(first.agl()));
        assertEquals(60.0, knownGround.groundY());
        assertEquals(4.0, knownGround.agl());
        assertTrue(knownGround.toString().contains("agl=4.0"));
    }

    private static VehicleAttitude attitude(String instanceId, float roll) {
        return new VehicleAttitude(instanceId, "pack:plane", "AIRPLANE",
                10.0, 64.0, -3.0, 0.1, 0.02, -0.3, 90.0f, 5.0f, roll,
                true, true, true, 0.5f);
    }

    private static VehicleFlightParams params(String instanceId, double groundY, double agl) {
        return new VehicleFlightParams(instanceId, "pack:plane", "AIRPLANE",
                0.025f, 3.5f, 4.0f, 0.18f, 0.075f, 30.0f, 2.0f, groundY, agl);
    }

    

    @Test
    void pilotStatusAndPanelFailClosedAndDoNotRequireRegistration() {
        assertTrue(FlyMeApi.currentVehicleStatus().isEmpty());
        FlyMeApi.setVehicleHudPanelVisible(false);
        var snapshot = new VehicleStatus("i", "p:plane", 100, 0.25f,
                0.75f, 0.2f, 12, 10, -5, 100, true, false, false, true, true, false, false);
        List<Boolean> visibility = new ArrayList<>();
        FlyMeApi.bindClientQueryBackend(new ThrowingBackend() {
            @Override
            public Optional<VehicleStatus> currentVehicleStatus() {
                return Optional.of(snapshot);
            }

            @Override
            public void setVehicleHudPanelVisible(boolean value) {
                visibility.add(value);
            }
        });
        assertSame(snapshot, FlyMeApi.currentVehicleStatus().orElseThrow());
        assertSame(snapshot, FlyMeApi.vehicleStatus("i").orElseThrow());
        assertTrue(FlyMeApi.vehicleStatus(null).isEmpty());
        assertTrue(FlyMeApi.vehicleStatus(" ").isEmpty());
        assertTrue(FlyMeApi.vehicleStatus("another").isEmpty());
        assertEquals(1f, snapshot.fuelRatio());
        assertEquals(0f, snapshot.healthRatio());
        assertEquals(0.75f, snapshot.throttle());
        assertEquals(snapshot.throttle(), snapshot.engineTarget());
        assertEquals(0.2f, snapshot.enginePower());
        FlyMeApi.setVehicleHudPanelVisible(false);
        FlyMeApi.setVehicleHudPanelVisible(true);
        assertEquals(List.of(false, true), visibility);
        FlyMeApi.bindClientQueryBackend(new ThrowingBackend());
        assertTrue(FlyMeApi.currentVehicleStatus().isEmpty());
        FlyMeApi.setVehicleHudPanelVisible(true);
    }

    @Test
    void engineOutputRequiresAvailabilityAndPositivePowerRegardlessOfTarget() {
        var stopped = new VehicleStatus("i", "p:plane", 1, 0, 0.8f, 0f, 1, 1, 1, 1,
                true, false, false, false, false, false, false);
        assertTrue(stopped.powerAvailable());
        assertFalse(stopped.powered());
        var starved = new VehicleStatus("i", "p:plane", 2, 0, 0f, 0.25f, 0, 1, 1, 1,
                false, false, true, false, false, false, false);
        assertFalse(starved.powerAvailable());
        assertFalse(starved.powered());
        var running = new VehicleStatus("i", "p:plane", 3, 0, 0f, 0.25f, 1, 1, 1, 1,
                true, false, false, false, false, false, false);
        assertTrue(running.powerAvailable());
        assertTrue(running.powered());
    }

    @Test
    void unavailableResourcesAndLegacyLimitsStayUnknown() {
        var snapshot = new VehicleStatus("i", "p:plane", 1, 0,
                Float.POSITIVE_INFINITY, 2f, 1, 0, Float.NaN, 2,
                false, false, false, false, false, false, false);
        assertTrue(Float.isNaN(snapshot.fuelRatio()));
        assertTrue(Float.isNaN(snapshot.healthRatio()));
        assertTrue(Float.isNaN(snapshot.throttle()));
        assertEquals(1f, snapshot.enginePower());
        var legacy = params("i", 0, 10);
        assertTrue(Float.isNaN(legacy.stallSpeed()));
        assertTrue(Float.isNaN(legacy.maxSpeed()));
        assertTrue(Double.isNaN(legacy.maxAltitude()));
        assertTrue(Float.isNaN(legacy.maxPitch()));
        assertTrue(Float.isNaN(legacy.maxRoll()));
        assertTrue(Float.isNaN(legacy.collisionSafeSpeed()));
        assertTrue(Float.isNaN(legacy.groundTaxiSpeed()));
    }

    @Test
    void shipProgramDecodingNormalizesAndClassifiesStages() {
        ShipProgram missing = new ShipProgram(null, 0.5f);
        assertEquals(ShipProgram.Phase.IDLE, missing.phase());
        assertEquals(0f, missing.progress());
        assertEquals(0f, new ShipProgram(ShipProgram.Phase.TAKEOFF_CONFIRM, Float.NaN).progress());
        assertEquals(1f, new ShipProgram(ShipProgram.Phase.LANDING_CONFIRM, 2f).progress());
        assertEquals(0f, new ShipProgram(ShipProgram.Phase.CRUISE, 0.8f).progress());

        assertEquals(ShipProgram.Phase.TAKEOFF_CONFIRM, ShipProgram.decode(1, 25).phase());
        assertEquals(0.25f, ShipProgram.decode(1, 25).progress());
        assertEquals(ShipProgram.Phase.LIFT_OFF, ShipProgram.decode(2, 50).phase());
        assertEquals(ShipProgram.IDLE, ShipProgram.decode(0, 50));
        assertEquals(ShipProgram.IDLE, ShipProgram.decode(8, 50));
        assertEquals(ShipProgram.IDLE, ShipProgram.decode(1, -1));
        assertEquals(ShipProgram.IDLE, ShipProgram.decode(1, 101));

        assertTrue(new ShipProgram(ShipProgram.Phase.TAKEOFF_CONFIRM, 0.2f).isTakingOff());
        assertFalse(new ShipProgram(ShipProgram.Phase.TAKEOFF_CONFIRM, 0.2f).isLanding());
        assertTrue(new ShipProgram(ShipProgram.Phase.DESCENDING, 0.2f).isLanding());
        assertFalse(ShipProgram.CRUISE.isTakingOff());
        assertFalse(ShipProgram.CRUISE.isLanding());
        assertEquals(ShipProgram.IDLE,
                new ShipProgram(ShipProgram.Phase.IDLE, 0.6f).resolved(true));
        assertEquals(ShipProgram.CRUISE,
                new ShipProgram(ShipProgram.Phase.CRUISE, 0.6f).resolved(false));
        assertEquals(0.2f, new ShipProgram(ShipProgram.Phase.TAKEOFF_CONFIRM, 0.2f)
                .takeoffProgress());
        assertEquals(0f, new ShipProgram(ShipProgram.Phase.TAKEOFF_CONFIRM, 0.2f)
                .landingProgress());
        assertEquals(0.2f, new ShipProgram(ShipProgram.Phase.HOLDING, 0.2f).landingProgress());
    }

    @Test
    void shipProgramQueriesFailClosedAndDelegate() {
        assertTrue(FlyMeApi.currentShipProgram().isEmpty());
        assertTrue(FlyMeApi.shipProgram(null).isEmpty());
        assertTrue(FlyMeApi.shipProgram(" ").isEmpty());
        assertTrue(FlyMeApi.shipProgram("instance-a").isEmpty());

        VehicleAttitude attitude = attitude("instance-a", 0f);
        VehicleFlightParams params = params("instance-a", 64.0, 4.0);
        ShipProgram program = new ShipProgram(ShipProgram.Phase.LIFT_OFF, 0.5f);
        FlyMeApi.bindClientQueryBackend(new ClientQueryBackend() {
            @Override
            public Optional<VehicleAttitude> currentVehicleAttitude() {
                return Optional.of(attitude);
            }

            @Override
            public Optional<VehicleAttitude> vehicleAttitude(String instanceId) {
                return Optional.of(attitude);
            }

            @Override
            public Optional<VehicleFlightParams> currentVehicleFlightParams() {
                return Optional.of(params);
            }

            @Override
            public Optional<VehicleFlightParams> vehicleFlightParams(String instanceId) {
                return Optional.of(params);
            }

            @Override
            public Optional<ShipProgram> shipProgram(String id) {
                return "instance-a".equals(id) ? Optional.of(program) : Optional.empty();
            }
        });
        assertEquals(Optional.of(program), FlyMeApi.currentShipProgram());
        assertEquals(Optional.of(program), FlyMeApi.shipProgram("instance-a"));
        assertTrue(FlyMeApi.shipProgram("other").isEmpty());

        FlyMeApi.bindClientQueryBackend(new ThrowingBackend() {
            @Override
            public Optional<VehicleAttitude> currentVehicleAttitude() {
                return Optional.of(attitude);
            }

            @Override
            public Optional<ShipProgram> shipProgram(String id) {
                return null;
            }
        });
        assertTrue(FlyMeApi.currentShipProgram().isEmpty());
        assertTrue(FlyMeApi.shipProgram("instance-a").isEmpty());

        FlyMeApi.bindClientQueryBackend(new ThrowingBackend() {
            @Override
            public Optional<ShipProgram> shipProgram(String id) {
                throw new IllegalStateException("boom");
            }
        });
        assertTrue(FlyMeApi.shipProgram("instance-a").isEmpty());
    }

    @Test
    void rotorStatusQueriesNegotiateFailClosedAndRequireLocalPilot() {
        assertFalse(FlyMeApi.collectiveAvailable());
        assertTrue(FlyMeApi.currentRotorStatus().isEmpty());

        VehicleAttitude attitude = attitude("instance-a", 0f);
        RotorStatus rotor = new RotorStatus(0.8f, 0.6f, 0.2f, 0.3f, 0.75f, 0.1f, 0f, 0f,
                true, false);
        FlyMeApi.bindClientQueryBackend(new RotorBackend(attitude, rotor, true));
        assertTrue(FlyMeApi.collectiveAvailable());
        assertEquals(Optional.of(rotor), FlyMeApi.rotorStatus("instance-a"));
        assertEquals(Optional.of(rotor), FlyMeApi.currentRotorStatus());
        assertTrue(FlyMeApi.rotorStatus("other").isEmpty());

        FlyMeApi.bindClientQueryBackend(new RotorBackend(attitude, rotor, false));
        assertFalse(FlyMeApi.collectiveAvailable(),
                "the collective channel is independent of the telemetry query");
        assertEquals(Optional.of(rotor), FlyMeApi.rotorStatus("instance-a"));

        VehicleAttitude spectator = new VehicleAttitude("instance-a", "pack:heli", "HELICOPTER",
                10.0, 64.0, -3.0, 0.1, 0.02, -0.3, 90.0f, 5.0f, 0f,
                true, true, false, 0.5f);
        FlyMeApi.bindClientQueryBackend(new RotorBackend(spectator, rotor, true));
        assertTrue(FlyMeApi.currentRotorStatus().isEmpty(),
                "a tracked spectator must not expose the local-pilot rotor query");
        assertEquals(Optional.of(rotor), FlyMeApi.rotorStatus("instance-a"));

        FlyMeApi.bindClientQueryBackend(new RotorBackend(attitude, rotor, true, true));
        assertTrue(FlyMeApi.rotorStatus("instance-a").isEmpty());
        assertTrue(FlyMeApi.currentRotorStatus().isEmpty());

        FlyMeApi.bindClientQueryBackend(new ThrowingBackend() {
            @Override
            public Optional<RotorStatus> rotorStatus(String instanceId) {
                throw new IllegalStateException("boom");
            }
        });
        assertTrue(FlyMeApi.rotorStatus("instance-a").isEmpty());
    }

    @Test
    void rotorStatusClampsEveryNumericChannelToUnitRange() {
        RotorStatus status = new RotorStatus(Float.NaN, Float.POSITIVE_INFINITY, -1f, 2f,
                Float.NEGATIVE_INFINITY, 0.5f, -0.25f, 1.25f, true, false);
        assertEquals(0f, status.rotorRpm());
        assertEquals(0f, status.collective());
        assertEquals(0f, status.engineLoad());
        assertEquals(1f, status.torque());
        assertEquals(0f, status.hoverCollective());
        assertEquals(0.5f, status.translationalLift());
        assertEquals(0f, status.groundEffect());
        assertEquals(1f, status.vortexRing());
        assertTrue(status.governorActive());
        assertFalse(status.autorotation());
        assertEquals(status, new RotorStatus(0f, 0f, 0f, 1f, 0f, 0.5f, 0f, 1f, true, false));
    }

    @Test
    void aeroStatusKeepsNormalValuesAndClampsEveryDocumentedRange() {
        AeroStatus normal = new AeroStatus(72.5f, 4.2f, -1.5f, 12f, -8f, 22f, 1.4f, 0.2f,
                false, true);
        assertEquals(72.5f, normal.airspeed());
        assertEquals(4.2f, normal.aoaDeg());
        assertEquals(-1.5f, normal.sideslipDeg());
        assertEquals(12f, normal.yawRateDeg());
        assertEquals(-8f, normal.pitchRateDeg());
        assertEquals(22f, normal.rollRateDeg());
        assertEquals(1.4f, normal.loadFactorG());
        assertEquals(0.2f, normal.stallFactor());
        assertFalse(normal.stalling());
        assertTrue(normal.aeroActive());

        AeroStatus clamped = new AeroStatus(250f, -200f, 200f, -1000f, 1000f, -800f, -25f, 2f,
                true, false);
        assertEquals(200f, clamped.airspeed());
        assertEquals(-180f, clamped.aoaDeg());
        assertEquals(180f, clamped.sideslipDeg());
        assertEquals(-720f, clamped.yawRateDeg());
        assertEquals(720f, clamped.pitchRateDeg());
        assertEquals(-720f, clamped.rollRateDeg());
        assertEquals(-20f, clamped.loadFactorG());
        assertEquals(1f, clamped.stallFactor());

        AeroStatus sanitized = new AeroStatus(Float.NaN, Float.POSITIVE_INFINITY,
                Float.NEGATIVE_INFINITY, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY,
                Float.NaN, Float.POSITIVE_INFINITY, false, true);
        assertEquals(0f, sanitized.airspeed());
        assertEquals(0f, sanitized.aoaDeg());
        assertEquals(0f, sanitized.sideslipDeg());
        assertEquals(0f, sanitized.yawRateDeg());
        assertEquals(0f, sanitized.pitchRateDeg());
        assertEquals(0f, sanitized.rollRateDeg());
        assertEquals(0f, sanitized.loadFactorG());
        assertEquals(0f, sanitized.stallFactor());
    }

    @Test
    void aeroStatusQueriesRequireANegotiatedBackendAndValidateInstanceIds() {
        assertFalse(FlyMeApi.aeroAvailable());
        assertTrue(FlyMeApi.currentAeroStatus().isEmpty());
        assertTrue(FlyMeApi.aeroStatus(null).isEmpty());
        assertTrue(FlyMeApi.aeroStatus("  ").isEmpty());

        AeroStatus status = new AeroStatus(80f, 6f, -2f, 5f, -4f, 18f, 1.8f, 0.3f,
                false, true);
        FlyMeApi.bindClientQueryBackend(new AeroBackend(status, true));
        assertTrue(FlyMeApi.aeroAvailable());
        assertEquals(Optional.of(status), FlyMeApi.aeroStatus("instance-a"));
        assertEquals(Optional.of(status), FlyMeApi.currentAeroStatus());
        assertTrue(FlyMeApi.aeroStatus("other").isEmpty());

        FlyMeApi.bindClientQueryBackend(new AeroBackend(status, false));
        assertFalse(FlyMeApi.aeroAvailable(),
                "channel availability is independent of the tracked snapshot");
        assertEquals(Optional.of(status), FlyMeApi.aeroStatus("instance-a"));

        FlyMeApi.bindClientQueryBackend(new AeroBackend(null, true));
        assertTrue(FlyMeApi.aeroStatus("instance-a").isEmpty());
        assertTrue(FlyMeApi.currentAeroStatus().isEmpty());

        FlyMeApi.bindClientQueryBackend(new ThrowingBackend() {
            @Override
            public Optional<AeroStatus> aeroStatus(String instanceId) {
                throw new IllegalStateException("boom");
            }

            @Override
            public Optional<AeroStatus> currentAeroStatus() {
                throw new IllegalStateException("boom");
            }

            @Override
            public boolean aeroAvailable() {
                throw new IllegalStateException("boom");
            }
        });
        assertTrue(FlyMeApi.aeroStatus("instance-a").isEmpty());
        assertTrue(FlyMeApi.currentAeroStatus().isEmpty());
        assertFalse(FlyMeApi.aeroAvailable());
    }

    @Test
    void aeroParamsQueriesFilterBlankIdsAndFailClosedOnNullAndExceptions() {
        assertTrue(FlyMeApi.currentAeroParams().isEmpty());
        assertTrue(FlyMeApi.aeroParams(null).isEmpty());
        assertTrue(FlyMeApi.aeroParams("  ").isEmpty());

        AeroParams params = new AeroParams("instance-a", "pack:plane", 40f, 18f, 36f, 0.3f,
                0.09f, 0.6f, 6f, 16f, 0.35f, 0.8f, 0.05f, 0.8f, 0.4f, 0.7f, 1.2f, 1.1f,
                0.9f, 0.5f);
        FlyMeApi.bindClientQueryBackend(new AeroParamsBackend(params));
        assertEquals(Optional.of(params), FlyMeApi.currentAeroParams());
        assertEquals(Optional.of(params), FlyMeApi.aeroParams("instance-a"));
        assertTrue(FlyMeApi.aeroParams("other").isEmpty());

        FlyMeApi.bindClientQueryBackend(new AeroParamsBackend(null));
        assertTrue(FlyMeApi.currentAeroParams().isEmpty(),
                "a null backend result must be filtered to Optional.empty()");
        assertTrue(FlyMeApi.aeroParams("instance-a").isEmpty());

        FlyMeApi.bindClientQueryBackend(new ThrowingBackend() {
            @Override
            public Optional<AeroParams> currentAeroParams() {
                throw new IllegalStateException("boom");
            }

            @Override
            public Optional<AeroParams> aeroParams(String instanceId) {
                throw new IllegalStateException("boom");
            }
        });
        assertTrue(FlyMeApi.currentAeroParams().isEmpty());
        assertTrue(FlyMeApi.aeroParams("instance-a").isEmpty());
    }

    @Test
    void collectiveAxesAndRotorLookDefaultsStaySafeNoOps() {
        float[] staged = new float[4];
        AdvancedVehicleInputSink sink = new AdvancedVehicleInputSink() {
            @Override
            public void set(float throttle, float steer, float pitch, boolean brake) {
                throw new AssertionError("collective must not fall back to the legacy sink");
            }

            @Override
            public void setAxes(float throttle, float yaw, float pitch, float roll, boolean brake) {
                throw new AssertionError("collective must not fall back to plain axes");
            }

            @Override
            public void setRotorAxes(float throttle, float yaw, float pitch, float roll,
                                     float lateral) {
                staged[0] = throttle;
                staged[1] = yaw;
                staged[2] = pitch;
                staged[3] = roll;
                assertEquals(0f, lateral);
            }
        };
        sink.setCollectiveAxes(0.25f, 0.5f, -0.5f, 0.1f);
        assertArrayEquals(new float[] {0.25f, 0.5f, -0.5f, 0.1f}, staged);

        CameraOverrideHandle handle = () -> { };
        assertFalse(handle.setRotorLook(12f, -8f));
        handle.close();
    }

    @Test
    void engineStatusDistinguishesSpaceshipNozzlesAndColorConstructors() {
        EngineStatus.Vector zero = new EngineStatus.Vector(0, 0, 0);
        EngineStatus.Vector direction = new EngineStatus.Vector(0, 0, 1);
        EngineStatus.Vector right = new EngineStatus.Vector(1, 0, 0);
        EngineStatus.Vector up = new EngineStatus.Vector(0, 1, 0);
        EngineStatus.Nozzle legacy = new EngineStatus.Nozzle("legacy",
                EngineStatus.Type.SPACESHIP, zero, zero, direction, right, up,
                0.4f, 0.5f, false, 0f);
        assertEquals(0xffffff, legacy.colorRgb());
        assertEquals(EngineStatus.Type.SPACESHIP, legacy.type());
        assertFalse(legacy.supportsAfterburner());
        assertEquals(0.4f, legacy.radiusX());
        assertEquals(0.5f, legacy.radiusY());

        EngineStatus.Nozzle colored = new EngineStatus.Nozzle("colored",
                EngineStatus.Type.SPACESHIP, zero, zero, direction, right, up,
                0.4f, 0.5f, true, 0.75f, 0x68dfff);
        assertEquals(0x68dfff, colored.colorRgb());
        assertTrue(colored.afterburnerActive());
        assertFalse(colored.supportsAfterburner());
        assertTrue(new EngineStatus.Nozzle("jet", EngineStatus.Type.AFTERBURNING_JET,
                zero, zero, direction, right, up, 0.1f, 0.1f, true, 0.5f, 0xffffff)
                .supportsAfterburner());
        assertEquals(EngineStatus.Type.SPACESHIP,
                EngineStatus.Type.valueOf("SPACESHIP"));

        EngineStatus status = new EngineStatus("i", "p:ship", 0.5f, 0.5f, true,
                List.of(legacy, colored));
        assertEquals(2, status.nozzles().size());
        assertTrue(status.afterburnerActive());
        assertEquals(0.75f, status.afterburnerIntensity());
    }

    @Test
    void groundTuningAddonRegistryIsOrderedAndReadOnly() {
        GroundTuningAddon first = new GroundTuningAddon() {
            @Override
            public boolean overridesNativeEditor(GroundTuningContext context) {
                return false;
            }

            @Override
            public void openEditor(GroundTuningContext context) {
            }
        };
        GroundTuningAddon second = new GroundTuningAddon() {
            @Override
            public boolean overridesNativeEditor(GroundTuningContext context) {
                return true;
            }

            @Override
            public void openEditor(GroundTuningContext context) {
            }
        };
        assertTrue(FlyMeApi.registerGroundTuningAddon(first));
        assertTrue(FlyMeApi.registerGroundTuningAddon(second));
        assertEquals(List.of(first, second), FlyMeApi.groundTuningAddonSnapshot());
        assertEquals(2, FlyMeApi.registeredGroundTuningAddonCount());
        assertTrue(FlyMeApi.hasRegisteredGroundTuningAddon());
        assertThrows(UnsupportedOperationException.class,
                () -> FlyMeApi.groundTuningAddonSnapshot().add(first));
        assertTrue(FlyMeApi.unregisterGroundTuningAddon(first));
        assertSame(second, FlyMeApi.groundTuningAddonSnapshot().get(0));
        FlyMeApi.clearGroundTuningAddons();
        assertFalse(FlyMeApi.hasRegisteredGroundTuningAddon());
    }

    private static final class AeroBackend implements ClientQueryBackend {
        private final AeroStatus status;
        private final boolean available;

        private AeroBackend(AeroStatus status, boolean available) {
            this.status = status;
            this.available = available;
        }

        @Override
        public boolean aeroAvailable() {
            return available;
        }

        @Override
        public Optional<AeroStatus> currentAeroStatus() {
            return Optional.ofNullable(status);
        }

        @Override
        public Optional<AeroStatus> aeroStatus(String instanceId) {
            return "instance-a".equals(instanceId) ? Optional.ofNullable(status) : Optional.empty();
        }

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

    private static final class AeroParamsBackend implements ClientQueryBackend {
        private final AeroParams params;

        private AeroParamsBackend(AeroParams params) {
            this.params = params;
        }

        @Override
        public Optional<AeroParams> currentAeroParams() {
            return Optional.ofNullable(params);
        }

        @Override
        public Optional<AeroParams> aeroParams(String instanceId) {
            return "instance-a".equals(instanceId) ? Optional.ofNullable(params) : Optional.empty();
        }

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

    private static final class RotorBackend implements ClientQueryBackend {
        private final VehicleAttitude attitude;
        private final RotorStatus rotor;
        private final boolean collectiveAvailable;
        private final boolean nullResult;

        private RotorBackend(VehicleAttitude attitude, RotorStatus rotor,
                             boolean collectiveAvailable) {
            this(attitude, rotor, collectiveAvailable, false);
        }

        private RotorBackend(VehicleAttitude attitude, RotorStatus rotor,
                             boolean collectiveAvailable, boolean nullResult) {
            this.attitude = attitude;
            this.rotor = rotor;
            this.collectiveAvailable = collectiveAvailable;
            this.nullResult = nullResult;
        }

        @Override
        public boolean collectiveAvailable() {
            return collectiveAvailable;
        }

        @Override
        public Optional<RotorStatus> rotorStatus(String instanceId) {
            if (nullResult) {
                return null;
            }
            return "instance-a".equals(instanceId)
                    ? Optional.ofNullable(rotor) : Optional.empty();
        }

        @Override
        public Optional<VehicleAttitude> currentVehicleAttitude() {
            return Optional.of(attitude);
        }

        @Override
        public Optional<VehicleAttitude> vehicleAttitude(String instanceId) {
            return "instance-a".equals(instanceId)
                    ? Optional.of(attitude) : Optional.empty();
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

    private record FakeBackend(VehicleAttitude attitude, VehicleFlightParams params)
            implements ClientQueryBackend {
        @Override
        public Optional<VehicleAttitude> currentVehicleAttitude() {
            return Optional.of(attitude);
        }

        @Override
        public Optional<VehicleAttitude> vehicleAttitude(String instanceId) {
            return "instance-a".equals(instanceId)
                    ? Optional.of(attitude) : Optional.empty();
        }

        @Override
        public Optional<VehicleFlightParams> currentVehicleFlightParams() {
            return Optional.of(params);
        }

        @Override
        public Optional<VehicleFlightParams> vehicleFlightParams(String instanceId) {
            return "instance-a".equals(instanceId)
                    ? Optional.of(params) : Optional.empty();
        }
    }

    private static class ThrowingBackend implements ClientQueryBackend {
        @Override
        public Optional<VehicleStatus> currentVehicleStatus() {
            throw new IllegalStateException("disconnected");
        }

        @Override
        public void setVehicleHudPanelVisible(boolean visible) {
            throw new IllegalStateException("disconnected");
        }

        @Override
        public Optional<VehicleAttitude> currentVehicleAttitude() {
            throw new IllegalStateException("boom");
        }

        @Override
        public Optional<VehicleAttitude> vehicleAttitude(String instanceId) {
            throw new IllegalStateException("boom");
        }

        @Override
        public Optional<VehicleFlightParams> currentVehicleFlightParams() {
            throw new IllegalStateException("boom");
        }

        @Override
        public Optional<VehicleFlightParams> vehicleFlightParams(String instanceId) {
            throw new IllegalStateException("boom");
        }
    }
}
