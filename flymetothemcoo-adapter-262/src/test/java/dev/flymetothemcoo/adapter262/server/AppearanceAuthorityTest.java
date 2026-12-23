package dev.flymetothemcoo.adapter262.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.adapter262.store.VehicleStore;
import dev.flymetothemcoo.core.InstanceState;
import dev.flymetothemcoo.core.ResultCode;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleInstance;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.appearance.AmbientLightMode;
import dev.flymetothemcoo.core.appearance.VehicleAppearance;
import dev.flymetothemcoo.core.ia.VehicleProperties;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Server-authority contract for appearance applying and the hot toggles. */
class AppearanceAuthorityTest {
    @Test
    void groundSmokeIsRejectedBeforeMutation() {
        VehicleStore store = new VehicleStore();
        UUID owner = UUID.randomUUID();
        VehicleInstance instance = new VehicleInstance(UUID.randomUUID(), "example:car", owner,
                100f, 50f, "minecraft:overworld", 0, 64, 0, 0, 0, InstanceState.ACTIVE);
        store.put(instance);
        VehicleDefinition ground = definition("example:car", VehicleType.GROUND);

        assertFalse(ActuatorRequestHandler.smokeToggleAllowed(ground));
        assertTrue(ActuatorRequestHandler.smokeToggleAllowed(
                definition("example:jet", VehicleType.AIR)));

        VehicleAppearance next = ActuatorRequestHandler.nextAppearanceToggle(
                VehicleAppearance.DEFAULT.withSmokeEnabled(true), false, VehicleType.GROUND);
        assertFalse(next.smokeEnabled(), "GROUND sanitize must force smoke off");

        VehicleService.AppearanceApplyResult result = VehicleService.applyAppearanceToStore(
                store, ground, owner, instance.instanceId().toString(),
                VehicleAppearance.DEFAULT.withAmbientEnabled(true).withSmokeEnabled(true));
        assertTrue(result.ok());
        assertFalse(result.applied().smokeEnabled());
        assertFalse(instance.appearance().smokeEnabled());
    }

    @Test
    void firstAmbientTogglePromotesOffToStaticOnGround() {
        VehicleAppearance next = ActuatorRequestHandler.nextAppearanceToggle(
                VehicleAppearance.DEFAULT, true, VehicleType.GROUND);
        assertTrue(next.ambientEnabled());
        assertEquals(AmbientLightMode.STATIC, next.ambientMode());
        VehicleAppearance off = ActuatorRequestHandler.nextAppearanceToggle(
                next, true, VehicleType.GROUND);
        assertFalse(off.ambientEnabled());
    }

    @Test
    void airAmbientIsRejectedBeforeMutation() {
        VehicleDefinition air = definition("example:jet", VehicleType.AIR);
        VehicleDefinition ground = definition("example:car", VehicleType.GROUND);
        assertFalse(ActuatorRequestHandler.ambientToggleAllowed(air));
        assertTrue(ActuatorRequestHandler.ambientToggleAllowed(ground));
        assertFalse(ActuatorRequestHandler.ambientToggleAllowed(null));

        VehicleAppearance enabled = VehicleAppearance.DEFAULT.withAmbientEnabled(true);
        assertTrue(enabled.ambientEnabled());
        VehicleAppearance next = ActuatorRequestHandler.nextAppearanceToggle(
                enabled, true, VehicleType.AIR);
        assertFalse(next.ambientEnabled(), "AIR sanitize must force ambient off");
        assertEquals(AmbientLightMode.OFF, next.ambientMode());

        VehicleStore store = new VehicleStore();
        UUID owner = UUID.randomUUID();
        VehicleInstance instance = new VehicleInstance(UUID.randomUUID(), "example:jet", owner,
                100f, 50f, "minecraft:overworld", 0, 64, 0, 0, 0, InstanceState.ACTIVE);
        store.put(instance);
        VehicleService.AppearanceApplyResult result = VehicleService.applyAppearanceToStore(
                store, air, owner, instance.instanceId().toString(), enabled);
        assertTrue(result.ok());
        assertFalse(result.applied().ambientEnabled());
        assertFalse(instance.appearance().ambientEnabled());
        assertEquals(AmbientLightMode.OFF, instance.appearance().ambientMode());
    }

    @Test
    void applyRejectsWrongOwnerAndUnknownInstance() {
        VehicleStore store = new VehicleStore();
        UUID owner = UUID.randomUUID();
        VehicleInstance instance = new VehicleInstance(UUID.randomUUID(), "example:jet", owner,
                100f, 50f, "minecraft:overworld", 0, 64, 0, 0, 0, InstanceState.STORED);
        store.put(instance);
        VehicleDefinition air = definition("example:jet", VehicleType.AIR);

        assertEquals(ResultCode.NOT_OWNER, VehicleService.applyAppearanceToStore(store, air,
                UUID.randomUUID(), instance.instanceId().toString(),
                VehicleAppearance.DEFAULT).code());
        assertEquals(ResultCode.UNKNOWN_INSTANCE, VehicleService.applyAppearanceToStore(store, air,
                owner, UUID.randomUUID().toString(), VehicleAppearance.DEFAULT).code());
        assertEquals(ResultCode.UNKNOWN_DEFINITION, VehicleService.applyAppearanceToStore(store,
                null, owner, instance.instanceId().toString(), VehicleAppearance.DEFAULT).code());
    }

    @Test
    void successfulApplyKeepsAirSmokeButStripsAirAmbient() {
        VehicleStore store = new VehicleStore();
        UUID owner = UUID.randomUUID();
        VehicleInstance instance = new VehicleInstance(UUID.randomUUID(), "example:jet", owner,
                100f, 50f, "minecraft:overworld", 0, 64, 0, 0, 0, InstanceState.STORED);
        store.put(instance);
        VehicleDefinition air = definition("example:jet", VehicleType.AIR);
        VehicleAppearance requested = VehicleAppearance.DEFAULT
                .withAmbientEnabled(true)
                .withSmokeEnabled(true);

        VehicleService.AppearanceApplyResult result = VehicleService.applyAppearanceToStore(
                store, air, owner, instance.instanceId().toString(), requested);
        assertTrue(result.ok());
        assertTrue(result.applied().smokeEnabled());
        assertTrue(instance.appearance().smokeEnabled());
        assertFalse(instance.appearance().ambientEnabled(),
                "AIR vehicles must never persist ambient light");
        assertEquals(AmbientLightMode.OFF, instance.appearance().ambientMode());
    }

    private static VehicleDefinition definition(String id, VehicleType type) {
        return new VehicleDefinition(id, type, "Test", "", "", new VehicleProperties(Map.of()),
                false, 100f, 1f, 0, List.of(), List.of(), 100f, 1f, 256.0, 1,
                type == VehicleType.AIR ? "minecraft:happy_ghast" : "minecraft:minecart",
                false, type == VehicleType.AIR ? "red" : "yellow", null, List.of(), null);
    }
}
