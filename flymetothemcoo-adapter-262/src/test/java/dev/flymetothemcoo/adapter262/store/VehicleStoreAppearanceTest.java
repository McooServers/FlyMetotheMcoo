package dev.flymetothemcoo.adapter262.store;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.InstanceState;
import dev.flymetothemcoo.core.VehicleInstance;
import dev.flymetothemcoo.core.appearance.AmbientLightMode;
import dev.flymetothemcoo.core.appearance.VehicleAppearance;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

class VehicleStoreAppearanceTest {
    @Test
    void nonDefaultAppearanceRoundTripsEveryField() {
        UUID owner = UUID.randomUUID();
        UUID instanceId = UUID.randomUUID();
        VehicleStore store = new VehicleStore();
        VehicleInstance instance = instance(instanceId, "example:jet", owner);
        VehicleAppearance appearance = new VehicleAppearance(0x112233, 0x445566, true,
                AmbientLightMode.DUAL_CYCLE, 0x778899, 0xAABBCC, 6.5f, true, 0x00FF00);
        instance.setAppearance(appearance);
        store.put(instance);

        VehicleStore loaded = roundTrip(store);
        VehicleInstance restored = loaded.instance(instanceId).orElseThrow();
        assertEquals(appearance, restored.appearance());
    }

    @Test
    void defaultAppearanceWritesNoSubTag() {
        UUID owner = UUID.randomUUID();
        UUID instanceId = UUID.randomUUID();
        VehicleStore store = new VehicleStore();
        store.put(instance(instanceId, "example:jet", owner));

        CompoundTag root = encode(store);
        CompoundTag instanceTag = root.getListOrEmpty("instances").getCompoundOrEmpty(0);
        assertFalse(instanceTag.contains("appearance"),
                "factory appearance must not grow legacy saves");
    }

    @Test
    void sparseSubTagStoresOnlyChangedKeys() {
        UUID owner = UUID.randomUUID();
        UUID instanceId = UUID.randomUUID();
        VehicleStore store = new VehicleStore();
        VehicleInstance instance = instance(instanceId, "example:jet", owner);
        instance.setAppearance(new VehicleAppearance(VehicleAppearance.DEFAULT_RGB,
                VehicleAppearance.DEFAULT_RGB, true, AmbientLightMode.STATIC,
                0x38BDF8, 0xA855F7, 4f, false, 0xFFFFFF));
        store.put(instance);

        CompoundTag root = encode(store);
        CompoundTag appearanceTag = root.getListOrEmpty("instances")
                .getCompoundOrEmpty(0).getCompoundOrEmpty("appearance");
        assertTrue(appearanceTag.contains("ambient_enabled"));
        assertTrue(appearanceTag.contains("ambient_mode"));
        assertFalse(appearanceTag.contains("primary_light_rgb"));
        assertFalse(appearanceTag.contains("ambient_primary_rgb"));
        assertFalse(appearanceTag.contains("smoke_rgb"));

        VehicleInstance restored = roundTrip(store).instance(instanceId).orElseThrow();
        assertTrue(restored.appearance().ambientEnabled());
        assertEquals(AmbientLightMode.STATIC, restored.appearance().ambientMode());
    }

    @Test
    void legacySaveWithoutAppearanceDefaultsSafely() {
        UUID owner = UUID.randomUUID();
        UUID instanceId = UUID.randomUUID();
        CompoundTag root = new CompoundTag();
        root.putInt("schema_version", 3);
        ListTag instances = new ListTag();
        instances.add(instances.size(), legacyInstance(instanceId, owner));
        root.put("instances", instances);
        root.put("profiles", new ListTag());

        VehicleStore loaded = new VehicleStore(root);
        VehicleInstance restored = loaded.instance(instanceId).orElseThrow();
        assertEquals(VehicleAppearance.DEFAULT, restored.appearance());
    }

    @Test
    void corruptAppearanceTagFallsBackToDefaultWithoutDroppingInstance() {
        UUID owner = UUID.randomUUID();
        UUID instanceId = UUID.randomUUID();
        CompoundTag root = new CompoundTag();
        root.putInt("schema_version", 3);
        ListTag instances = new ListTag();
        CompoundTag tag = legacyInstance(instanceId, owner);
        tag.put("appearance", StringTag.valueOf("not-a-compound"));
        instances.add(instances.size(), tag);
        root.put("instances", instances);
        root.put("profiles", new ListTag());

        VehicleStore loaded = new VehicleStore(root);
        VehicleInstance restored = loaded.instance(instanceId).orElseThrow();
        assertEquals(VehicleAppearance.DEFAULT, restored.appearance());
    }

    private static VehicleInstance instance(UUID id, String definitionId, UUID owner) {
        return new VehicleInstance(id, definitionId, owner, 100f, 50f,
                "minecraft:overworld", 0.0, 64.0, 0.0, 0f, 0f, InstanceState.ACTIVE);
    }

    private static CompoundTag legacyInstance(UUID id, UUID owner) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", id.toString());
        tag.putString("def", "example:legacy");
        tag.putString("owner", owner.toString());
        tag.putFloat("health", 100f);
        tag.putFloat("fuel", 50f);
        tag.putString("dim", "minecraft:overworld");
        tag.putDouble("x", 0.0);
        tag.putDouble("y", 64.0);
        tag.putDouble("z", 0.0);
        tag.putFloat("yaw", 0f);
        tag.putFloat("pitch", 0f);
        tag.putString("state", "ACTIVE");
        return tag;
    }

    private static CompoundTag encode(VehicleStore store) {
        Tag tag = VehicleStore.CODEC.encodeStart(NbtOps.INSTANCE, store).getOrThrow();
        return (CompoundTag) tag;
    }

    private static VehicleStore roundTrip(VehicleStore store) {
        return VehicleStore.CODEC.parse(NbtOps.INSTANCE, encode(store)).getOrThrow();
    }
}
