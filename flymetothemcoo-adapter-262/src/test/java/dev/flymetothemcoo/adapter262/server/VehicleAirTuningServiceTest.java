package dev.flymetothemcoo.adapter262.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyFlightParamsPayload;
import dev.flymetothemcoo.adapter262.store.VehicleStore;
import dev.flymetothemcoo.core.InstanceState;
import dev.flymetothemcoo.core.ResultCode;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleInstance;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.actuator.ActuatorConfig;
import dev.flymetothemcoo.core.ia.AfterburnerConfig;
import dev.flymetothemcoo.core.ia.BoundingBoxDescriptor;
import dev.flymetothemcoo.core.ia.SeatCameraConfig;
import dev.flymetothemcoo.core.ia.VehicleProperties;
import dev.flymetothemcoo.core.ia.VehicleStat;
import dev.flymetothemcoo.core.net.VehicleViews.TuningStockView;
import dev.flymetothemcoo.core.physics.AirAdvancedAxes;
import dev.flymetothemcoo.core.physics.AirTuningMath;
import dev.flymetothemcoo.core.physics.EffectiveAirPhysics;
import dev.flymetothemcoo.core.physics.GroundTuningAxes;
import dev.flymetothemcoo.core.physics.GroundTuningBounds;
import dev.flymetothemcoo.core.physics.VehicleTuning;
import dev.flymetothemcoo.core.render.RenderConfig;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

/** Phase 7C: server-authoritative air tuning, timing gate, persistence and payload alignment. */
class VehicleAirTuningServiceTest {

    @Test
    void storedAirVehicleAppliesClampedTuningAndSurvivesPersistence() {
        UUID owner = UUID.randomUUID();
        GroundTuningBounds bounds = new GroundTuningBounds(
                -0.30f, 0.40f, -0.20f, 0.25f, -0.15f, 0.35f, -0.50f, 0.60f, -0.45f, 0.55f);
        VehicleDefinition definition = airDefinition(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE,
                bounds);
        VehicleInstance instance = storedInstance(owner, definition.id());
        VehicleStore store = new VehicleStore();
        store.put(instance);

        VehicleTuning request = new VehicleTuning(1f, -1f, 1f, -1f, 1f, 1f, 1f, 1f, "Air");
        VehicleService.TuningApplyResult result = VehicleService.applyGroundTuningToStore(store,
                definition, owner, instance.instanceId().toString(), request, false, true, 0.0);

        assertTrue(result.ok(), result.detail());
        assertTrue(result.changed());
        assertEquals(0.40f, instance.tuning().gearRatio(), 0f);
        assertEquals(-0.20f, instance.tuning().driftBalance(), 0f);
        assertEquals(0.35f, instance.tuning().brakeBias(), 0f);
        assertEquals(-0.50f, instance.tuning().suspension(), 0f);
        assertEquals(0.55f, instance.tuning().steeringRatio(), 0f);
        assertEquals(0f, instance.tuning().diffSplit(), 0f);
        assertEquals(0f, instance.tuning().diffAccel(), 0f);
        assertEquals(0f, instance.tuning().diffCoast(), 0f);
        assertEquals("Air", instance.tuning().presetName());

        Tag saved = VehicleStore.CODEC.encodeStart(NbtOps.INSTANCE, store).getOrThrow();
        VehicleStore loaded = VehicleStore.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
        VehicleInstance restored = loaded.instance(instance.instanceId()).orElseThrow();
        assertEquals(instance.tuning(), restored.tuning());
    }

    @Test
    void airTimingGateAllowsStoredAndParkedButRejectsAirborneAndMoving() {
        assertNull(VehicleService.groundTuningTimingRejection(InstanceState.STORED, false, false,
                99.0));
        assertNull(VehicleService.groundTuningTimingRejection(InstanceState.ACTIVE, true, true,
                0.5));
        assertEquals("airborne", VehicleService.groundTuningTimingRejection(
                InstanceState.ACTIVE, true, false, 0.0));
        assertEquals("moving", VehicleService.groundTuningTimingRejection(
                InstanceState.ACTIVE, true, true, 0.5001));
        assertEquals("moving", VehicleService.groundTuningTimingRejection(
                InstanceState.ACTIVE, true, true, Double.NaN));
        assertEquals("runtime_missing", VehicleService.groundTuningTimingRejection(
                InstanceState.ACTIVE, false, true, 0.0));
    }

    @Test
    void activeAirVehicleRejectsAirborneAndMovingTransitionsButAcceptsParked() {
        UUID owner = UUID.randomUUID();
        VehicleDefinition definition = airDefinition(VehicleDefinition.FLIGHT_PROFILE_HELICOPTER,
                AirTuningMath.defaultBoundsFor(VehicleDefinition.FLIGHT_PROFILE_HELICOPTER));
        VehicleInstance instance = storedInstance(owner, definition.id());
        instance.setState(InstanceState.ACTIVE);
        VehicleStore store = new VehicleStore();
        store.put(instance);
        VehicleTuning request = new VehicleTuning(0.2f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, "");

        VehicleService.TuningApplyResult airborne = VehicleService.applyGroundTuningToStore(store,
                definition, owner, instance.instanceId().toString(), request, true, false, 0.0);
        assertEquals(ResultCode.AIRBORNE, airborne.code());
        assertEquals("airborne", airborne.detail());
        assertEquals(VehicleTuning.STOCK, instance.tuning());

        VehicleService.TuningApplyResult moving = VehicleService.applyGroundTuningToStore(store,
                definition, owner, instance.instanceId().toString(), request, true, true, 2.0);
        assertEquals(ResultCode.INVALID_REQUEST, moving.code());
        assertEquals("moving", moving.detail());
        assertEquals(VehicleTuning.STOCK, instance.tuning());

        VehicleService.TuningApplyResult parked = VehicleService.applyGroundTuningToStore(store,
                definition, owner, instance.instanceId().toString(), request, true, true, 0.5);
        assertTrue(parked.ok(), parked.detail());
        assertEquals(0.2f, instance.tuning().gearRatio(), 0f);
    }

    @Test
    void proxyFlightParamsPayloadCarriesTheEffectiveTunedStats() {
        VehicleDefinition definition = airDefinition(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE,
                AirTuningMath.defaultBoundsFor(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE));
        VehicleTuning tuning = new VehicleTuning(1f, 1f, 0f, 0f, 1f, 0f, 0f, 0f, "");
        EffectiveAirPhysics effective = AirTuningMath.apply(definition, tuning);
        ProxyFlightParamsPayload payload = VehicleRuntimePayloads.buildFlightParamsPayload(42,
                definition.flightProfile(), effective.properties());
        assertNotNull(payload);
        assertEquals(42, payload.entityId());
        assertEquals(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, payload.flightProfile());
        assertEquals(effective.get(VehicleStat.ENGINE_SPEED), payload.engineSpeed(), 0f);
        assertEquals(effective.get(VehicleStat.YAW_SPEED), payload.yawSpeed(), 0f);
        assertEquals(effective.get(VehicleStat.PITCH_SPEED), payload.pitchSpeed(), 0f);
        assertEquals(effective.get(VehicleStat.LIFT), payload.lift(), 0f);
        assertEquals(effective.get(VehicleStat.GLIDE_FACTOR), payload.glideFactor(), 0f);
        assertEquals(effective.get(VehicleStat.ROLL_FACTOR), payload.rollFactor(), 0f);
        assertEquals(effective.get(VehicleStat.MASS), payload.mass(), 0f);
        assertTrue(payload.engineSpeed() > definition.iaProperties().get(VehicleStat.ENGINE_SPEED),
                "the tuned frame must not carry the pack baseline");
    }

    @Test
    void airplaneTuningPreservesAdvancedSlotsZeroToElevenAndZeroesTheRest() {
        UUID owner = UUID.randomUUID();
        VehicleDefinition definition = airDefinition(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE,
                AirTuningMath.defaultBoundsFor(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE));
        VehicleInstance instance = storedInstance(owner, definition.id());
        VehicleStore store = new VehicleStore();
        store.put(instance);
        AirAdvancedAxes advanced = new AirAdvancedAxes(0.1f, -0.2f, 0.3f, -0.4f, 0.5f,
                -0.6f, 0.7f, -0.8f, 0.9f, -0.9f, 0.8f, -0.7f);
        GroundTuningAxes carrier = advanced.toGroundAxes()
                .withAxis(12, 0.9f).withAxis(16, 0.9f).withAxis(20, 0.9f);
        VehicleTuning request = new VehicleTuning(1f, -1f, 1f, -1f, 1f, 0.8f, 0.8f, 0.8f,
                "Air", carrier);

        VehicleService.TuningApplyResult result = VehicleService.applyGroundTuningToStore(store,
                definition, owner, instance.instanceId().toString(), request, false, true, 0.0);

        assertTrue(result.ok(), result.detail());
        assertEquals(advanced, AirAdvancedAxes.fromGroundAxes(instance.tuning().advanced()));
        for (int index = 12; index < GroundTuningAxes.AXIS_COUNT; index++) {
            assertEquals(0f, instance.tuning().advanced().axis(index), 0f,
                    "fixed-wing slot " + index + " must be zero");
        }
        assertEquals(0f, instance.tuning().diffSplit(), 0f);
        assertEquals(0f, instance.tuning().diffAccel(), 0f);
        assertEquals(0f, instance.tuning().diffCoast(), 0f);
    }

    @Test
    void nonAirplaneAirProfilesZeroEveryAdvancedSlot() {
        UUID owner = UUID.randomUUID();
        for (String profile : List.of(VehicleDefinition.FLIGHT_PROFILE_HELICOPTER,
                VehicleDefinition.FLIGHT_PROFILE_SPACESHIP)) {
            VehicleDefinition definition = airDefinition(profile,
                    AirTuningMath.defaultBoundsFor(profile));
            VehicleInstance instance = storedInstance(owner, definition.id());
            VehicleStore store = new VehicleStore();
            store.put(instance);
            VehicleTuning request = new VehicleTuning(0.2f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, "",
                    AirAdvancedAxes.MAX.toGroundAxes());
            VehicleService.TuningApplyResult result = VehicleService.applyGroundTuningToStore(
                    store, definition, owner, instance.instanceId().toString(), request, false,
                    true, 0.0);
            assertTrue(result.ok(), profile + ": " + result.detail());
            assertTrue(instance.tuning().advanced().isStock(),
                    profile + " must zero every advanced slot");
        }
    }

    @Test
    void tuningStockViewExposesAerodynamicBaselineForAirplanes() {
        VehicleDefinition airplane = airDefinition(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE,
                AirTuningMath.defaultBoundsFor(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE));
        TuningStockView view = VehicleService.tuningStockView(airplane);
        assertEquals(airplane.aero().maxLiftG(), view.gripG(), 1.0E-5f);
        assertEquals(airplane.aero().stallAoaDeg(), view.auxiliary(), 1.0E-5f);

        VehicleDefinition helicopter = airDefinition(VehicleDefinition.FLIGHT_PROFILE_HELICOPTER,
                AirTuningMath.defaultBoundsFor(VehicleDefinition.FLIGHT_PROFILE_HELICOPTER));
        TuningStockView rotorView = VehicleService.tuningStockView(helicopter);
        assertEquals(0f, rotorView.gripG(), 1.0E-5f,
                "rotorcraft must not report a fixed-wing G limit");
    }

    @Test
    void reloadHealingClampsAirTuningAndZeroesDifferentialAxes() {
        UUID owner = UUID.randomUUID();
        VehicleInstance instance = storedInstance(owner, "example:test");
        instance.setTuning(new VehicleTuning(1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, "Wide"));
        GroundTuningBounds narrow = new GroundTuningBounds(
                -0.2f, 0.2f, -0.3f, 0.3f, -0.1f, 0.1f, -0.4f, 0.4f, -0.5f, 0.5f);
        VehicleDefinition definition = airDefinition(VehicleDefinition.FLIGHT_PROFILE_SPACESHIP,
                narrow);

        assertTrue(instance.sanitizeTuning(definition));
        assertEquals(0.2f, instance.tuning().gearRatio(), 0f);
        assertEquals(0.3f, instance.tuning().driftBalance(), 0f);
        assertEquals(0.1f, instance.tuning().brakeBias(), 0f);
        assertEquals(0.4f, instance.tuning().suspension(), 0f);
        assertEquals(0.5f, instance.tuning().steeringRatio(), 0f);
        assertEquals(0f, instance.tuning().diffSplit(), 0f);
        assertEquals(0f, instance.tuning().diffAccel(), 0f);
        assertEquals(0f, instance.tuning().diffCoast(), 0f);
        assertEquals("Wide", instance.tuning().presetName());
        assertFalse(instance.sanitizeTuning(definition), "second sanitize is a no-op");
    }

    private static VehicleInstance storedInstance(UUID owner, String definitionId) {
        return VehicleInstance.create(definitionId, owner, 100f, 50f, "minecraft:overworld",
                0.0, 64.0, 0.0);
    }

    private static VehicleDefinition airDefinition(String flightProfile,
                                                   GroundTuningBounds airBounds) {
        VehicleProperties properties = new VehicleProperties(Map.of(
                VehicleStat.ENGINE_SPEED, 0.03f,
                VehicleStat.YAW_SPEED, 5f,
                VehicleStat.PITCH_SPEED, 4f,
                VehicleStat.LIFT, 0.15f,
                VehicleStat.GLIDE_FACTOR, 0.05f,
                VehicleStat.ROLL_FACTOR, 30f,
                VehicleStat.MASS, 1f,
                VehicleStat.ACCELERATION, 1f));
        return new VehicleDefinition("example:test", VehicleType.AIR, "Test", "", "", properties,
                false, 100f, 1f, 0, List.of(), List.of(), 100f, 1f, 256.0, 1,
                "minecraft:happy_ghast", false, "red",
                BoundingBoxDescriptor.computeUnified(List.of(), 0f, 0f, 1.75f, 0.85f),
                List.of(), SeatCameraConfig.airDefault(), "author", "license",
                List.of("vanilla_furnace_fuel"), "example", "", Map.of(), flightProfile,
                AfterburnerConfig.DISABLED, null, null, List.of(), null, 0f, 0f,
                VehicleDefinition.DEFAULT_ALLOWED_DIMENSIONS,
                VehicleDefinition.DEFAULT_COLLISION_SAFE_SPEED,
                VehicleDefinition.DEFAULT_COLLISION_DAMAGE_SCALE, List.of(), null,
                ActuatorConfig.NONE, RenderConfig.DEFAULT, 0f, null, airBounds);
    }
}
