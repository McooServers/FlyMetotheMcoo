package dev.flymetothemcoo.adapter262.store;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.InstanceState;
import dev.flymetothemcoo.core.VehicleInstance;
import dev.flymetothemcoo.core.VehicleInstanceStats;
import dev.flymetothemcoo.core.VehicleInstanceToggles;
import dev.flymetothemcoo.core.physics.GroundTuningAxes;
import dev.flymetothemcoo.core.physics.VehicleTuning;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

/** Phase 7B: per-instance tuning persistence, sparse stock storage and corrupt-NBT recovery. */
class VehicleStoreTuningTest {

    @Test
    void tunedInstanceRoundTripsThroughSavedData() {
        UUID owner = UUID.randomUUID();
        UUID instanceId = UUID.randomUUID();
        VehicleTuning tuning = new VehicleTuning(
                -0.25f, 0.5f, -0.1f, 0.8f, -0.6f, 0.4f, -0.3f, 0.2f, "Grip");
        VehicleInstance instance = new VehicleInstance(instanceId, "example:mustang", owner,
                100f, 50f, "minecraft:overworld", 1.0, 64.0, -2.0, 0f, 0f,
                InstanceState.STORED, new VehicleInstanceToggles(), new VehicleInstanceStats(),
                0L, 0, tuning);
        VehicleStore store = new VehicleStore();
        store.put(instance);

        Tag saved = VehicleStore.CODEC.encodeStart(NbtOps.INSTANCE, store).getOrThrow();
        VehicleStore loaded = VehicleStore.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
        VehicleInstance restored = loaded.instance(instanceId).orElseThrow();

        assertEquals(tuning, restored.tuning());
        assertEquals("Grip", restored.tuning().presetName());
    }

    @Test
    void stockTuningWritesNoSubTagButAnUnnamedPresetDoes() {
        UUID owner = UUID.randomUUID();
        VehicleStore store = new VehicleStore();
        VehicleInstance stock = VehicleInstance.create("example:stock", owner, 100f, 0f,
                "minecraft:overworld", 0, 64, 0);
        store.put(stock);

        CompoundTag root = (CompoundTag) VehicleStore.CODEC
                .encodeStart(NbtOps.INSTANCE, store).getOrThrow();
        CompoundTag stockTag = root.getListOrEmpty("instances").getCompoundOrEmpty(0);
        assertNull(stockTag.get("tuning"),
                "stock vehicle saves must keep the historical byte size (sparse storage)");

        VehicleTuning named = new VehicleTuning(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, "Favorite");
        stock.setTuning(named);
        store.put(stock);
        CompoundTag namedRoot = (CompoundTag) VehicleStore.CODEC
                .encodeStart(NbtOps.INSTANCE, store).getOrThrow();
        CompoundTag namedTag = namedRoot.getListOrEmpty("instances").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("tuning");
        assertFalse(namedTag.isEmpty(), "a preset name alone must persist");
        assertEquals("Favorite", namedTag.getStringOr("preset_name", ""));

        VehicleStore reloaded = VehicleStore.CODEC.parse(NbtOps.INSTANCE, namedRoot).getOrThrow();
        assertEquals(named, reloaded.instance(stock.instanceId()).orElseThrow().tuning());
    }

    @Test
    void tuningSubTagUsesTheDocumentedKeys() {
        UUID owner = UUID.randomUUID();
        VehicleStore store = new VehicleStore();
        VehicleInstance instance = VehicleInstance.create("example:keys", owner, 100f, 0f,
                "minecraft:overworld", 0, 64, 0);
        instance.setTuning(new VehicleTuning(0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f, ""));
        store.put(instance);

        CompoundTag root = (CompoundTag) VehicleStore.CODEC
                .encodeStart(NbtOps.INSTANCE, store).getOrThrow();
        CompoundTag tuning = root.getListOrEmpty("instances").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("tuning");
        assertEquals(0.1f, tuning.getFloatOr("gear_ratio", 0f), 0f);
        assertEquals(0.2f, tuning.getFloatOr("drift_balance", 0f), 0f);
        assertEquals(0.3f, tuning.getFloatOr("brake_bias", 0f), 0f);
        assertEquals(0.4f, tuning.getFloatOr("suspension", 0f), 0f);
        assertEquals(0.5f, tuning.getFloatOr("steering_ratio", 0f), 0f);
        assertEquals(0.6f, tuning.getFloatOr("diff_split", 0f), 0f);
        assertEquals(0.7f, tuning.getFloatOr("diff_accel", 0f), 0f);
        assertEquals(0.8f, tuning.getFloatOr("diff_coast", 0f), 0f);
    }

    @Test
    void advancedTuningAxesRoundTripAndUseSparseOptionalKeys() {
        GroundTuningAxes advanced = GroundTuningAxes.STOCK
                .withAxis(0, 0.2f).withAxis(8, -0.3f).withAxis(15, 0.05f)
                .withAxis(16, 0.6f).withAxis(20, 0.55f);
        VehicleTuning tuning = new VehicleTuning(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, "Workshop",
                advanced);
        VehicleInstance instance = new VehicleInstance(UUID.randomUUID(), "example:mustang",
                UUID.randomUUID(), 100f, 50f, "minecraft:overworld", 1.0, 64.0, -2.0, 0f, 0f,
                InstanceState.STORED, new VehicleInstanceToggles(), new VehicleInstanceStats(),
                0L, 0, tuning);
        VehicleStore store = new VehicleStore();
        store.put(instance);

        Tag saved = VehicleStore.CODEC.encodeStart(NbtOps.INSTANCE, store).getOrThrow();
        CompoundTag root = (CompoundTag) saved;
        CompoundTag tuningTag = root.getListOrEmpty("instances").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("tuning");
        assertEquals(0.2f, tuningTag.getFloatOr("tire_pressure_front", 0f), 0f);
        assertEquals(-0.3f, tuningTag.getFloatOr("arb_rear", 0f), 0f);
        assertEquals(0.6f, tuningTag.getFloatOr("downforce_front", 0f), 0f);
        assertEquals(0.55f, tuningTag.getFloatOr("lsd_preload", 0f), 0f);
        assertNull(tuningTag.get("camber_front"),
                "untouched advanced axes must stay sparse");

        VehicleStore loaded = VehicleStore.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
        assertEquals(tuning, loaded.instance(instance.instanceId()).orElseThrow().tuning());
    }

    @Test
    void legacyTuningTagWithoutAdvancedKeysReadsThemAsStock() {
        UUID owner = UUID.randomUUID();
        UUID instanceId = UUID.randomUUID();
        CompoundTag root = new CompoundTag();
        root.putInt("schema_version", 3);
        ListTag instances = new ListTag();
        CompoundTag legacy = legacyInstance(instanceId, owner, "example:legacy");
        CompoundTag tuning = new CompoundTag();
        tuning.putFloat("gear_ratio", 0.25f);
        legacy.put("tuning", tuning);
        instances.add(instances.size(), legacy);
        root.put("instances", instances);
        root.put("profiles", new ListTag());

        VehicleStore loaded = new VehicleStore(root);
        VehicleTuning restored = loaded.instance(instanceId).orElseThrow().tuning();
        assertEquals(0.25f, restored.gearRatio(), 0f);
        assertTrue(restored.advanced().isStock(),
                "old saves must smoothly read missing advanced keys as 0");
    }

    @Test
    void legacySaveWithoutTuningLoadsStock() {
        UUID owner = UUID.randomUUID();
        UUID instanceId = UUID.randomUUID();
        CompoundTag root = new CompoundTag();
        root.putInt("schema_version", 3);
        ListTag instances = new ListTag();
        instances.add(instances.size(), legacyInstance(instanceId, owner, "example:legacy"));
        root.put("instances", instances);
        root.put("profiles", new ListTag());

        VehicleStore loaded = new VehicleStore(root);
        VehicleInstance instance = loaded.instance(instanceId).orElseThrow();
        assertEquals(VehicleTuning.STOCK, instance.tuning());
        assertFalse(loaded.isDirty(), "a missing optional tuning tag must not trigger migration");
    }

    @Test
    void corruptTuningRepairsPerAxisWithoutDroppingTheInstance() {
        UUID owner = UUID.randomUUID();
        UUID repairedId = UUID.randomUUID();
        UUID wrongTypeId = UUID.randomUUID();
        CompoundTag root = new CompoundTag();
        root.putInt("schema_version", 3);
        ListTag instances = new ListTag();

        CompoundTag repaired = legacyInstance(repairedId, owner, "example:tuned");
        CompoundTag tuning = new CompoundTag();
        tuning.putFloat("gear_ratio", 9f);
        tuning.putString("brake_bias", "oops");
        tuning.putFloat("suspension", Float.NaN);
        tuning.putFloat("steering_ratio", -0.4f);
        tuning.putString("preset_name", " A\u0000B ");
        repaired.put("tuning", tuning);
        instances.add(instances.size(), repaired);

        CompoundTag wrongType = legacyInstance(wrongTypeId, owner, "example:wrong");
        wrongType.putString("tuning", "not-a-compound");
        instances.add(instances.size(), wrongType);

        root.put("instances", instances);
        root.put("profiles", new ListTag());

        VehicleStore loaded = new VehicleStore(root);
        VehicleInstance repairedInstance = loaded.instance(repairedId).orElseThrow();
        assertEquals(1f, repairedInstance.tuning().gearRatio(), 0f,
                "out-of-range axis clamps to the legal spectrum");
        assertEquals(0f, repairedInstance.tuning().brakeBias(), 0f,
                "wrong-typed axis falls back to zero");
        assertEquals(0f, repairedInstance.tuning().suspension(), 0f, "NaN falls back to zero");
        assertEquals(-0.4f, repairedInstance.tuning().steeringRatio(), 0f);
        assertEquals("AB", repairedInstance.tuning().presetName());

        assertTrue(loaded.instance(wrongTypeId).isPresent());
        assertEquals(VehicleTuning.STOCK,
                loaded.instance(wrongTypeId).orElseThrow().tuning());
    }

    @Test
    void legacyConstructorsDefaultToStockAndSetTuningReportsRealChanges() {
        VehicleInstance instance = VehicleInstance.create("example:stock", UUID.randomUUID(),
                100f, 0f, "minecraft:overworld", 0, 64, 0);
        assertNotNull(instance.tuning());
        assertEquals(VehicleTuning.STOCK, instance.tuning());
        assertFalse(instance.setTuning(VehicleTuning.STOCK));
        VehicleTuning tuning = new VehicleTuning(0.25f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, "");
        assertTrue(instance.setTuning(tuning));
        assertFalse(instance.setTuning(new VehicleTuning(0.25f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, "")));
        assertTrue(instance.setTuning(null), "null clears back to stock");
        assertEquals(VehicleTuning.STOCK, instance.tuning());
    }

    private static CompoundTag legacyInstance(UUID id, UUID owner, String definitionId) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", id.toString());
        tag.putString("def", definitionId);
        tag.putString("owner", owner.toString());
        tag.putFloat("health", 50f);
        tag.putFloat("fuel", 25f);
        tag.putString("dim", "minecraft:overworld");
        tag.putDouble("x", 1.0);
        tag.putDouble("y", 64.0);
        tag.putDouble("z", 2.0);
        tag.putFloat("yaw", 0f);
        tag.putFloat("pitch", 0f);
        tag.putString("state", "STORED");
        return tag;
    }
}
