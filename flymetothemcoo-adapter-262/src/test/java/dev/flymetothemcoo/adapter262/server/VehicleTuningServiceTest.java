package dev.flymetothemcoo.adapter262.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyGroundConfigPayload;
import dev.flymetothemcoo.adapter262.store.VehicleStore;
import dev.flymetothemcoo.core.InstanceState;
import dev.flymetothemcoo.core.ResultCode;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleInstance;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.gui.TuningDraftSyncLogic;
import dev.flymetothemcoo.core.actuator.ActuatorConfig;
import dev.flymetothemcoo.core.ia.AfterburnerConfig;
import dev.flymetothemcoo.core.ia.BoundingBoxDescriptor;
import dev.flymetothemcoo.core.ia.SeatCameraConfig;
import dev.flymetothemcoo.core.ia.VehicleProperties;
import dev.flymetothemcoo.core.physics.DriveLayout;
import dev.flymetothemcoo.core.physics.GroundPhysicsConfig;
import dev.flymetothemcoo.core.physics.GroundPhysicsSolver;
import dev.flymetothemcoo.core.physics.GroundProfile;
import dev.flymetothemcoo.core.physics.GroundTuningBounds;
import dev.flymetothemcoo.core.physics.TuningResolver;
import dev.flymetothemcoo.core.net.VehicleViews.InstView;
import dev.flymetothemcoo.core.net.VehicleViews.StatsView;
import dev.flymetothemcoo.core.net.VehicleViews.ToggleView;
import dev.flymetothemcoo.core.physics.VehicleTuning;
import dev.flymetothemcoo.core.render.RenderConfig;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

/** Server-authoritative tuning application, timing gate, reload healing and payload wiring. */
class VehicleTuningServiceTest {

    @Test
    void airReloadRejectsSeparationAboveTheNewLimitBeforeProbingBlocks() {
        VehicleDefinition air = airDefinition();
        VehicleInstance instance = storedInstance(UUID.randomUUID(), air.id());
        VehicleRuntime runtime = new VehicleRuntime(null, instance, air);
        VehicleDefinition replacement = new VehicleDefinition(air.id(), air.type(), "Test", "", "",
                air.iaProperties(), false, 100, 1, 0, List.of(), List.of(), 100, 1, 80, 1,
                air.proxyEntity(), true, "red", BoundingBoxDescriptor.UnifiedHitbox.of(2, 3),
                List.of(), air.seatCamera());

        runtime.refreshEffectivePhysics(replacement, instance.tuning());
        assertEquals(80, runtime.maxAltitudeY());
        assertFalse(runtime.collision().isPoseFree(null, 0, 80.1, 0));
        runtime.setMaxAltitudeY(75);
        runtime.refreshEffectivePhysics(replacement, instance.tuning());
        assertEquals(75, runtime.maxAltitudeY(), "retuning must preserve the runtime limit");
    }

    @Test
    void switchingBackRestoresSavedGripWithoutReapplyingOrLeakingToAnotherCar() {
        UUID owner = UUID.randomUUID();
        VehicleDefinition definition = groundDefinition(defaultConfig());
        VehicleInstance first = storedInstance(owner, definition.id());
        VehicleInstance other = storedInstance(owner, definition.id());
        VehicleTuning tune = new VehicleTuning(-.5f, -.8f, 0f, .4f, 0f, 0f, 0f, 0f, "");
        VehicleRuntime active = new VehicleRuntime(null, first, definition);
        first.setTuning(tune);
        active.refreshEffectivePhysics(definition, first.tuning());
        GroundPhysicsConfig expected = ((GroundPhysicsSolver) active.solver()).config();
        assertTrue(expected.grip() > definition.groundPhysics().grip());

        VehicleRuntime stock = new VehicleRuntime(null, other, definition);
        assertEquals(definition.groundPhysics(), ((GroundPhysicsSolver) stock.solver()).config());
        VehicleRuntime restored = new VehicleRuntime(null, first, definition);
        GroundPhysicsConfig actual = ((GroundPhysicsSolver) restored.solver()).config();
        assertEquals(expected.grip(), actual.grip());
        assertEquals(expected.driftGrip(), actual.driftGrip());
        assertEquals(expected.maxForwardSpeed(), actual.maxForwardSpeed());
        assertEquals(expected.suspensionStiffness(), actual.suspensionStiffness());
        assertEquals(restored.effectiveGroundPhysics(), actual);
    }

    @Test
    void timingGateAllowsStoredAndParkedButRejectsActiveMotion() {
        assertNull(VehicleService.groundTuningTimingRejection(InstanceState.STORED, false, false,
                99.0));
        assertNull(VehicleService.groundTuningTimingRejection(InstanceState.ACTIVE, true, true,
                0.5));
        assertNull(VehicleService.groundTuningTimingRejection(
                InstanceState.ACTIVE_DISABLED, true, true, 0.0));
        assertEquals("runtime_missing", VehicleService.groundTuningTimingRejection(
                InstanceState.ACTIVE, false, true, 0.0));
        assertEquals("airborne", VehicleService.groundTuningTimingRejection(
                InstanceState.ACTIVE, true, false, 0.0));
        assertEquals("moving", VehicleService.groundTuningTimingRejection(
                InstanceState.ACTIVE, true, true, 0.5001));
        assertEquals("moving", VehicleService.groundTuningTimingRejection(
                InstanceState.ACTIVE, true, true, Double.NaN));
        assertEquals("invalid_state", VehicleService.groundTuningTimingRejection(
                InstanceState.DESTROYED, true, true, 0.0));
        assertEquals("invalid_state", VehicleService.groundTuningTimingRejection(null, true, true,
                0.0));
    }

    @Test
    void storeApplicationEnforcesOwnershipDefinitionAndValidity() {
        UUID owner = UUID.randomUUID();
        VehicleDefinition ground = groundDefinition(defaultConfig());
        VehicleInstance instance = storedInstance(owner, "example:ground");
        VehicleStore store = new VehicleStore();
        store.put(instance);

        assertEquals(ResultCode.INVALID_REQUEST, apply(store, ground, null,
                instance.instanceId().toString(), tuning(), false, true, 0.0).code());
        assertEquals(ResultCode.UNKNOWN_INSTANCE, apply(store, ground, owner,
                UUID.randomUUID().toString(), tuning(), false, true, 0.0).code());
        assertEquals(ResultCode.NOT_OWNER, apply(store, ground, UUID.randomUUID(),
                instance.instanceId().toString(), tuning(), false, true, 0.0).code());
        assertEquals(ResultCode.UNKNOWN_DEFINITION, apply(store, null, owner,
                instance.instanceId().toString(), tuning(), false, true, 0.0).code());
        VehicleService.TuningApplyResult invalid = apply(store, ground, owner,
                instance.instanceId().toString(), null, false, true, 0.0);
        assertEquals(ResultCode.INVALID_REQUEST, invalid.code());
        assertEquals("invalid_tuning", invalid.detail());
        assertEquals(ResultCode.INVALID_REQUEST, apply(null, ground, owner,
                instance.instanceId().toString(), tuning(), false, true, 0.0).code());
        assertEquals(VehicleTuning.STOCK, instance.tuning(), "rejections never mutate the instance");
    }

    @Test
    void storedVehicleAppliesClampedTuningAndPersists() {
        UUID owner = UUID.randomUUID();
        VehicleDefinition ground = groundDefinition(defaultConfig());
        VehicleInstance instance = storedInstance(owner, "example:ground");
        VehicleStore store = new VehicleStore();
        store.put(instance);

        VehicleTuning request = new VehicleTuning(1f, -1f, 1f, -1f, 1f, 0f, 0f, 0f, "Street");
        VehicleService.TuningApplyResult result = apply(store, ground, owner,
                instance.instanceId().toString(), request, false, true, 0.0);

        assertTrue(result.ok(), result.detail());
        assertTrue(result.changed());
        assertTrue(store.isDirty(), "persisting a changed tuning marks the store dirty");
        GroundTuningBounds bounds = ground.groundPhysics().tuningBounds();
        assertEquals(bounds.gearMax(), instance.tuning().gearRatio(), 0f);
        assertEquals(bounds.driftMin(), instance.tuning().driftBalance(), 0f);
        assertEquals(bounds.brakeMax(), instance.tuning().brakeBias(), 0f);
        assertEquals(bounds.suspensionMin(), instance.tuning().suspension(), 0f);
        assertEquals(bounds.steeringMax(), instance.tuning().steeringRatio(), 0f);
        assertEquals("Street", instance.tuning().presetName());

        VehicleService.TuningApplyResult repeated = apply(store, ground, owner,
                instance.instanceId().toString(), request, false, true, 0.0);
        assertTrue(repeated.ok());
        assertFalse(repeated.changed(), "re-applying the same clamped tuning is a no-op");
        assertEquals(instance.tuning(), repeated.applied());
    }

    @Test
    void activeVehicleRejectsAirborneAndMovingTransitionsButAcceptsParked() {
        UUID owner = UUID.randomUUID();
        VehicleDefinition ground = groundDefinition(defaultConfig());
        VehicleInstance instance = storedInstance(owner, "example:ground");
        instance.setState(InstanceState.ACTIVE);
        VehicleStore store = new VehicleStore();
        store.put(instance);
        VehicleTuning request = tuning();

        VehicleService.TuningApplyResult airborne = apply(store, ground, owner,
                instance.instanceId().toString(), request, true, false, 0.0);
        assertEquals(ResultCode.AIRBORNE, airborne.code());
        assertEquals("airborne", airborne.detail());
        assertEquals(VehicleTuning.STOCK, instance.tuning());

        VehicleService.TuningApplyResult moving = apply(store, ground, owner,
                instance.instanceId().toString(), request, true, true, 2.0);
        assertEquals(ResultCode.INVALID_REQUEST, moving.code());
        assertEquals("moving", moving.detail());
        assertEquals(VehicleTuning.STOCK, instance.tuning());

        VehicleService.TuningApplyResult parked = apply(store, ground, owner,
                instance.instanceId().toString(), request, true, true, 0.5);
        assertTrue(parked.ok(), parked.detail());
        assertTrue(parked.changed());

        instance.setState(InstanceState.ACTIVE_DISABLED);
        instance.setTuning(VehicleTuning.STOCK);
        VehicleService.TuningApplyResult disabled = apply(store, ground, owner,
                instance.instanceId().toString(), request, true, true, 0.0);
        assertTrue(disabled.ok(), disabled.detail());
    }

    @Test
    void reloadTighteningClampsAndClearsDifferentialAxes() {
        UUID owner = UUID.randomUUID();
        VehicleInstance instance = storedInstance(owner, "example:ground");
        instance.setTuning(new VehicleTuning(1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, "Wide"));
        VehicleDefinition wide = groundDefinition(configWith(GroundTuningBounds.FULL,
                DriveLayout.awd(0.5f)));
        assertFalse(instance.sanitizeTuning(wide), "already-valid tuning is unchanged");

        GroundTuningBounds narrow = new GroundTuningBounds(
                -0.2f, 0.2f, -0.3f, 0.3f, -0.1f, 0.1f, -0.4f, 0.4f, -0.5f, 0.5f);
        VehicleDefinition tightened = groundDefinition(configWith(narrow, null));
        assertTrue(instance.sanitizeTuning(tightened));
        assertEquals(0.2f, instance.tuning().gearRatio(), 0f);
        assertEquals(0.3f, instance.tuning().driftBalance(), 0f);
        assertEquals(0.1f, instance.tuning().brakeBias(), 0f);
        assertEquals(0.4f, instance.tuning().suspension(), 0f);
        assertEquals(0.5f, instance.tuning().steeringRatio(), 0f);
        assertEquals(0f, instance.tuning().diffSplit(), 0f);
        assertEquals(0f, instance.tuning().diffAccel(), 0f);
        assertEquals(0f, instance.tuning().diffCoast(), 0f);
        assertEquals("Wide", instance.tuning().presetName());
        assertFalse(instance.sanitizeTuning(tightened), "second sanitize is a no-op");

        instance.setTuning(new VehicleTuning(1f, 1f, 1f, 1f, 1f, 0f, 0f, 0f, "Air"));
        assertTrue(instance.sanitizeTuning(airDefinition()));
        assertEquals(0.8f, instance.tuning().gearRatio(), 0f,
                "AIR tuning is clamped to the profile bounds, not cleared");
        assertEquals("Air", instance.tuning().presetName());
    }

    @Test
    void groundConfigPayloadCarriesTheEffectivePhysicsNotThePackBaseline() {
        VehicleDefinition definition = groundDefinition(defaultConfig());
        GroundPhysicsConfig baseline = definition.groundPhysics();
        VehicleTuning tuning = new VehicleTuning(1f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, "");
        GroundPhysicsConfig effective = TuningResolver.resolveGround(definition, tuning);
        assertNotNull(effective);
        assertTrue(effective.maxForwardSpeed() > baseline.maxForwardSpeed(),
                "taller gearing must reach the payload as a higher effective top speed");

        ProxyGroundConfigPayload payload = VehicleRuntimePayloads.buildGroundConfigPayload(42,
                definition, effective);
        assertNotNull(payload);
        assertEquals(42, payload.entityId());
        assertEquals(effective.maxForwardSpeed(), payload.maxForwardSpeed(), 0f);
        assertEquals(effective.maxReverseSpeed(), payload.maxReverseSpeed(), 0f);
        assertEquals(effective.stepHeight(), payload.stepHeight(), 0f);
        assertEquals(definition.collisionSafeSpeed(), payload.collisionSafeSpeed(), 0f);

        assertNull(VehicleRuntimePayloads.buildGroundConfigPayload(42, airDefinition(),
                effective), "AIR vehicles never build a ground config payload");
        assertNull(VehicleRuntimePayloads.buildGroundConfigPayload(42, definition, null));
    }

    @Test
    void appliedTuningSurvivesStoreReloadAndGuiReopen() {
        UUID owner = UUID.randomUUID();
        VehicleDefinition ground = groundDefinition(defaultConfig());
        VehicleInstance instance = storedInstance(owner, "example:ground");
        VehicleStore store = new VehicleStore();
        store.put(instance);

        VehicleService.TuningApplyResult result = apply(store, ground, owner,
                instance.instanceId().toString(), tuning(), false, true, 0.0);
        assertTrue(result.ok(), result.detail());
        VehicleTuning applied = instance.tuning();

        Tag saved = VehicleStore.CODEC.encodeStart(NbtOps.INSTANCE, store).getOrThrow();
        VehicleStore reloaded = VehicleStore.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
        VehicleInstance persisted = reloaded.ownedBy(owner).get(0);
        assertEquals(applied, persisted.tuning(),
                "the SavedData codec must persist all eight tuning axes");

        InstView echo = new InstView(persisted.instanceId().toString(),
                persisted.definitionId(), "Test", "", persisted.health(), 100f, persisted.fuel(),
                50f, persisted.state().name(), new ToggleView(false, false, false, false),
                new StatsView(0, 0, 0L, 0, 0, 0), persisted.lastUsedAt(), persisted.tuning());
        assertEquals(applied, echo.tuning());
        assertEquals(applied, TuningDraftSyncLogic.initialDraft(echo),
                "reopening the editor after save/reload must keep the applied axes");
    }

    private static VehicleService.TuningApplyResult apply(VehicleStore store,
                                                          VehicleDefinition definition,
                                                          UUID playerId, String instanceId,
                                                          VehicleTuning tuning,
                                                          boolean runtimePresent, boolean onGround,
                                                          double speedMps) {
        return VehicleService.applyGroundTuningToStore(store, definition, playerId, instanceId,
                tuning, runtimePresent, onGround, speedMps);
    }

    private static VehicleTuning tuning() {
        return new VehicleTuning(0.4f, -0.2f, 0.1f, 0f, 0.3f, 0f, 0f, 0f, "");
    }

    private static VehicleInstance storedInstance(UUID owner, String definitionId) {
        return VehicleInstance.create(definitionId, owner, 100f, 50f, "minecraft:overworld",
                0.0, 64.0, 0.0);
    }

    private static GroundPhysicsConfig defaultConfig() {
        return GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
    }

    private static GroundPhysicsConfig configWith(GroundTuningBounds bounds, DriveLayout layout) {
        GroundPhysicsConfig d = defaultConfig();
        return new GroundPhysicsConfig(d.profile(), d.stepHeight(), d.maxForwardSpeed(),
                d.maxReverseSpeed(), d.acceleration(), d.braking(), d.engineBraking(),
                d.handbrakeDecel(), d.turnRateMax(), d.turnRateHighSpeedFactor(),
                d.steeringSmoothing(), d.grip(), d.driftGrip(), d.driftYawGain(),
                d.surfaceFrictionSensitivity(), d.suspensionTravel(), d.suspensionStiffness(),
                d.suspensionDamping(), d.bodyPitchFactor(), d.bodyRollFactor(), d.massKg(),
                d.rollingResistance(), d.dragCoefficient(), d.steeringDeadzone(), d.climbSpeed(),
                d.wheelRadius(), d.wheelbase(), d.trackWidth(), d.maxPitchDeg(), d.maxRollDeg(),
                d.wheelPositions(), d.bodyLength(), d.launchControlEnabled(),
                d.launchChargeSeconds(), d.launchSpeedRatio(), d.tireType(), bounds, layout);
    }

    private static VehicleDefinition groundDefinition(GroundPhysicsConfig physics) {
        return definition(VehicleType.GROUND, physics);
    }

    private static VehicleDefinition airDefinition() {
        return definition(VehicleType.AIR, null);
    }

    private static VehicleDefinition definition(VehicleType type, GroundPhysicsConfig physics) {
        boolean air = type == VehicleType.AIR;
        return new VehicleDefinition("example:test", type, "Test", "", "",
                new VehicleProperties(Map.of()), false, 100f, 1f, 0,
                List.of(), List.of(), 100f, 1f, 256.0, 1,
                air ? "minecraft:happy_ghast" : "minecraft:minecart",
                air, air ? "red" : "yellow",
                BoundingBoxDescriptor.computeUnified(List.of(), 0f, 0f,
                        air ? 1.75f : 1.2f, air ? 0.85f : 0.9f),
                List.of(), air ? SeatCameraConfig.airDefault() : SeatCameraConfig.groundDefault(),
                "author", "license", List.of("vanilla_furnace_fuel"), "example", "", Map.of(),
                air ? VehicleDefinition.FLIGHT_PROFILE_AIRPLANE
                        : VehicleDefinition.FLIGHT_PROFILE_GROUND_BASIC,
                AfterburnerConfig.DISABLED, null, null, List.of(), null, 0f, 0f,
                VehicleDefinition.DEFAULT_ALLOWED_DIMENSIONS,
                VehicleDefinition.DEFAULT_COLLISION_SAFE_SPEED,
                VehicleDefinition.DEFAULT_COLLISION_DAMAGE_SCALE, List.of(), null,
                ActuatorConfig.NONE, RenderConfig.DEFAULT, 0f, physics);
    }
}
