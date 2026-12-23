package dev.flymetothemcoo.adapter262.store;

import com.mojang.serialization.Codec;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import dev.flymetothemcoo.core.InstanceState;
import dev.flymetothemcoo.core.PlayerProfile;
import dev.flymetothemcoo.core.VehicleInstance;
import dev.flymetothemcoo.core.VehicleInstanceStats;
import dev.flymetothemcoo.core.VehicleInstanceToggles;
import dev.flymetothemcoo.core.appearance.AmbientLightMode;
import dev.flymetothemcoo.core.appearance.VehicleAppearance;
import dev.flymetothemcoo.core.physics.GroundTuningAxes;
import dev.flymetothemcoo.core.physics.VehicleTuning;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class VehicleStore extends SavedData {
    private static final Logger LOGGER = LoggerFactory.getLogger(FlyMeToTheMcoo.MOD_ID + "/store");
    public static final Codec<VehicleStore> CODEC =
            CompoundTag.CODEC.xmap(VehicleStore::new, VehicleStore::toTag);
    public static final SavedDataType<VehicleStore> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath(FlyMeToTheMcoo.MOD_ID, "vehicles"),
            VehicleStore::new, CODEC, DataFixTypes.SAVED_DATA_MAP_DATA);

    private static final String KEY_INSTANCES = "instances";
    private static final String KEY_PROFILES = "profiles";
    private static final String KEY_SCHEMA_VERSION = "schema_version";
    private static final String KEY_CRAFT = "craft";
    private static final String KEY_SUBMITTED_CRAFT = "submittedCraft";
    private static final String KEY_TUNING = "tuning";
    private static final String KEY_APPEARANCE = "appearance";
    static final int SCHEMA_VERSION = 3;

    private final Map<UUID, VehicleInstance> instances = new LinkedHashMap<>();
    private final Map<UUID, PlayerProfile> profiles = new LinkedHashMap<>();
    private boolean saveBlocked;
    private boolean saveSkipWarned;
    private String saveBlockedReason = "future_schema";

    public VehicleStore() {
    }

    public VehicleStore(CompoundTag tag) {
        load(tag);
    }

    /**
     * Future-schema saves are read-only for the current session: Minecraft's autosave must not
     * overwrite fields written by a newer version with the older codec's partial snapshot.
     */
    @Override
    public void setDirty() {
        if (saveBlocked) {
            warnSaveSkipped();
            return;
        }
        super.setDirty();
    }

    @Override
    public void setDirty(boolean dirty) {
        if (saveBlocked) {
            warnSaveSkipped();
            return;
        }
        super.setDirty(dirty);
    }

    @Override
    public boolean isDirty() {
        return !saveBlocked && super.isDirty();
    }

    private void warnSaveSkipped() {
        if (!saveSkipWarned) {
            saveSkipWarned = true;
            LOGGER.warn("event=store.save_skipped_{}", saveBlockedReason);
        }
    }

    public Collection<VehicleInstance> instances() {
        return List.copyOf(instances.values());
    }

    public Optional<VehicleInstance> instance(UUID id) {
        return Optional.ofNullable(instances.get(id));
    }

    public Optional<VehicleInstance> instanceForEntity(Collection<String> tags, String prefix) {
        for (String tag : tags) {
            if (tag.startsWith(prefix)) {
                try {
                    return instance(UUID.fromString(tag.substring(prefix.length())));
                } catch (IllegalArgumentException ignored) {
                    return Optional.empty();
                }
            }
        }
        return Optional.empty();
    }

    public Optional<VehicleInstance> activeForOwner(UUID owner) {
        for (VehicleInstance instance : instances.values()) {
            if (instance.owner().equals(owner)
                    && (instance.state() == InstanceState.ACTIVE
                    || instance.state() == InstanceState.ACTIVE_DISABLED)) {
                return Optional.of(instance);
            }
        }
        return Optional.empty();
    }

    public List<VehicleInstance> ownedBy(UUID owner) {
        List<VehicleInstance> result = new ArrayList<>();
        for (VehicleInstance instance : instances.values()) {
            if (instance.owner().equals(owner) && instance.state() != InstanceState.DESTROYED) {
                result.add(instance);
            }
        }
        return result;
    }

    /**
     * Live (non-DESTROYED) instances of one definition owned by the player.
     *
     * <p>{@code max_owned} is a per-definition cap: owning one biplane must not block
     * crafting/gaining a different vehicle.</p>
     */
    public int ownedCount(UUID owner, String definitionId) {
        int count = 0;
        for (VehicleInstance instance : instances.values()) {
            if (instance.owner().equals(owner)
                    && instance.state() != InstanceState.DESTROYED
                    && instance.definitionId().equals(definitionId)) {
                count++;
            }
        }
        return count;
    }

    public void put(VehicleInstance instance) {
        instances.put(instance.instanceId(), instance);
        setDirty();
    }

    public void remove(UUID id) {
        if (instances.remove(id) != null) {
            setDirty();
        }
    }

    public PlayerProfile profile(UUID playerId) {
        return profiles.computeIfAbsent(playerId, id -> {
            setDirty();
            return new PlayerProfile(id);
        });
    }

    public PlayerProfile profileIfPresent(UUID playerId) {
        return profiles.get(playerId);
    }

    public Collection<PlayerProfile> profiles() {
        return List.copyOf(profiles.values());
    }

    private CompoundTag toTag() {
        CompoundTag root = new CompoundTag();
        root.putInt(KEY_SCHEMA_VERSION, SCHEMA_VERSION);
        ListTag instanceList = new ListTag();
        for (VehicleInstance instance : instances.values()) {
            instanceList.add(instanceList.size(), instanceToTag(instance));
        }
        root.put(KEY_INSTANCES, instanceList);
        ListTag profileList = new ListTag();
        for (PlayerProfile profile : profiles.values()) {
            profileList.add(profileList.size(), profileToTag(profile));
        }
        root.put(KEY_PROFILES, profileList);
        return root;
    }

    private void load(CompoundTag root) {
        instances.clear();
        profiles.clear();
        int foundVersion = root.getIntOr(KEY_SCHEMA_VERSION, 0);
        boolean emptyNewStore = foundVersion <= 0
                && isAbsentOrEmptyList(root, KEY_INSTANCES)
                && isAbsentOrEmptyList(root, KEY_PROFILES);
        if (foundVersion > SCHEMA_VERSION) {
            saveBlocked = true;
            saveBlockedReason = "future_schema";
            LOGGER.warn("event=store.future_schema_version found={} supported={}",
                    foundVersion, SCHEMA_VERSION);
        }
        try {
            if (hasWrongListType(root, KEY_INSTANCES) || hasWrongListType(root, KEY_PROFILES)) {
                throw new IllegalArgumentException("root collection has wrong tag type");
            }
            ListTag instanceList = root.getListOrEmpty(KEY_INSTANCES);
            for (int i = 0; i < instanceList.size(); i++) {
                CompoundTag tag = instanceList.getCompoundOrEmpty(i);
                VehicleInstance instance = instanceFromTag(tag);
                if (instance == null) {
                    LOGGER.warn("event=store.corrupt_entry kind=instance index={} reason=invalid_entry",
                            i);
                    continue;
                }
                if (instance.state() == InstanceState.DESTROYED) {
                    LOGGER.info("event=store.migrate_destroyed instance={}", instance.instanceId());
                    continue;
                }
                instances.put(instance.instanceId(), instance);
            }
            ListTag profileList = root.getListOrEmpty(KEY_PROFILES);
            for (int i = 0; i < profileList.size(); i++) {
                PlayerProfile profile = profileFromTag(profileList.getCompoundOrEmpty(i));
                if (profile == null) {
                    LOGGER.warn("event=store.corrupt_entry kind=profile index={} reason=invalid_entry",
                            i);
                    continue;
                }
                profiles.put(profile.playerId(), profile);
            }
            if (!emptyNewStore && foundVersion < SCHEMA_VERSION) {
                LOGGER.info("event=store.migrate from={} to={}", Math.max(1, foundVersion),
                        SCHEMA_VERSION);
                setDirty();
            }
        } catch (VirtualMachineError error) {
            throw error;
        } catch (Throwable throwable) {
            instances.clear();
            profiles.clear();
            saveBlocked = true;
            saveBlockedReason = "corrupt_root";
            LOGGER.error("event=store.corrupt_root reason={}", throwable.toString());
        }
    }

    private static boolean hasWrongListType(CompoundTag root, String key) {
        Tag tag = root.get(key);
        return tag != null && !(tag instanceof ListTag);
    }

    private static boolean isAbsentOrEmptyList(CompoundTag root, String key) {
        Tag tag = root.get(key);
        return tag == null || (tag instanceof ListTag list && list.isEmpty());
    }

    private static CompoundTag instanceToTag(VehicleInstance instance) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", instance.instanceId().toString());
        tag.putString("def", instance.definitionId());
        tag.putString("owner", instance.owner().toString());
        tag.putFloat("health", instance.health());
        tag.putFloat("fuel", instance.fuel());
        tag.putString("dim", instance.dimension() == null ? "" : instance.dimension());
        tag.putDouble("x", instance.x());
        tag.putDouble("y", instance.y());
        tag.putDouble("z", instance.z());
        tag.putFloat("yaw", instance.yaw());
        tag.putFloat("pitch", instance.pitch());
        tag.putString("state", instance.state().name());
        tag.putLong("lastUsedAt", instance.lastUsedAt());
        tag.putInt("actuatorFlags", instance.actuatorFlags());

        CompoundTag toggles = new CompoundTag();
        toggles.putBoolean("afterburner", instance.toggles().afterburner());
        toggles.putBoolean("flightSimulator", instance.toggles().flightSimulator());
        toggles.putBoolean("lowFuelAlert", instance.toggles().lowFuelAlert());
        toggles.putBoolean("lowHealthAlert", instance.toggles().lowHealthAlert());
        tag.put("toggles", toggles);

        CompoundTag stats = new CompoundTag();
        stats.putDouble("distanceTraveled", instance.stats().distanceTraveled());
        stats.putDouble("fuelConsumed", instance.stats().fuelConsumed());
        stats.putLong("repairMaterialsUsed", instance.stats().repairMaterialsUsed());
        stats.putInt("refuelCount", instance.stats().refuelCount());
        stats.putInt("summonCount", instance.stats().summonCount());
        stats.putInt("repairCount", instance.stats().repairCount());
        tag.put("stats", stats);
        // Sparse storage: a stock, unnamed tuning writes no sub-tag at all, so every legacy save
        // and every untuned vehicle keeps the exact historical byte size.
        if (!instance.tuning().isStock() || !instance.tuning().presetName().isEmpty()) {
            tag.put(KEY_TUNING, tuningToTag(instance.tuning()));
        }
        // Sparse appearance: factory-colored vehicles keep the exact historical byte size.
        if (!instance.appearance().isDefault()) {
            tag.put(KEY_APPEARANCE, appearanceToTag(instance.appearance()));
        }
        return tag;
    }

    private static CompoundTag appearanceToTag(VehicleAppearance appearance) {
        CompoundTag tag = new CompoundTag();
        VehicleAppearance defaults = VehicleAppearance.DEFAULT;
        if (appearance.primaryLightRgb() != defaults.primaryLightRgb()) {
            tag.putInt("primary_light_rgb", appearance.primaryLightRgb());
        }
        if (appearance.accentLightRgb() != defaults.accentLightRgb()) {
            tag.putInt("accent_light_rgb", appearance.accentLightRgb());
        }
        if (appearance.ambientEnabled() != defaults.ambientEnabled()) {
            tag.putBoolean("ambient_enabled", appearance.ambientEnabled());
        }
        if (appearance.ambientMode() != defaults.ambientMode()) {
            tag.putInt("ambient_mode", appearance.ambientMode().wireId());
        }
        if (appearance.ambientPrimaryRgb() != defaults.ambientPrimaryRgb()) {
            tag.putInt("ambient_primary_rgb", appearance.ambientPrimaryRgb());
        }
        if (appearance.ambientSecondaryRgb() != defaults.ambientSecondaryRgb()) {
            tag.putInt("ambient_secondary_rgb", appearance.ambientSecondaryRgb());
        }
        if (Float.compare(appearance.ambientCycleSeconds(),
                defaults.ambientCycleSeconds()) != 0) {
            tag.putFloat("ambient_cycle_seconds", appearance.ambientCycleSeconds());
        }
        if (appearance.smokeEnabled() != defaults.smokeEnabled()) {
            tag.putBoolean("smoke_enabled", appearance.smokeEnabled());
        }
        if (appearance.smokeRgb() != defaults.smokeRgb()) {
            tag.putInt("smoke_rgb", appearance.smokeRgb());
        }
        return tag;
    }

    /**
     * Reads the optional appearance sub-tag. Every missing key uses the factory default, so old
     * saves and sparse new saves are both valid; a corrupt sub-tag degrades to
     * {@link VehicleAppearance#DEFAULT} instead of dropping the vehicle.
     */
    private static VehicleAppearance appearanceFromTag(CompoundTag tag) {
        if (tag == null || tag.isEmpty()) {
            return VehicleAppearance.DEFAULT;
        }
        try {
            VehicleAppearance defaults = VehicleAppearance.DEFAULT;
            return new VehicleAppearance(
                    tag.getIntOr("primary_light_rgb", defaults.primaryLightRgb()),
                    tag.getIntOr("accent_light_rgb", defaults.accentLightRgb()),
                    tag.getBooleanOr("ambient_enabled", defaults.ambientEnabled()),
                    AmbientLightMode.fromWireId(tag.getIntOr("ambient_mode",
                            defaults.ambientMode().wireId())),
                    tag.getIntOr("ambient_primary_rgb", defaults.ambientPrimaryRgb()),
                    tag.getIntOr("ambient_secondary_rgb", defaults.ambientSecondaryRgb()),
                    tag.getFloatOr("ambient_cycle_seconds", defaults.ambientCycleSeconds()),
                    tag.getBooleanOr("smoke_enabled", defaults.smokeEnabled()),
                    tag.getIntOr("smoke_rgb", defaults.smokeRgb()));
        } catch (RuntimeException exception) {
            return VehicleAppearance.DEFAULT;
        }
    }

    private static final String[] ADVANCED_TUNING_KEYS = {
            "tire_pressure_front", "tire_pressure_rear", "low_end_torque_bias",
            "camber_front", "camber_rear", "toe_front", "toe_rear", "arb_front", "arb_rear",
            "spring_front", "spring_rear", "damping_bump_front", "damping_bump_rear",
            "damping_rebound_front", "damping_rebound_rear", "ride_height_offset",
            "downforce_front", "downforce_rear", "brake_front_bias", "brake_pressure",
            "lsd_preload"};

    private static CompoundTag tuningToTag(VehicleTuning tuning) {
        CompoundTag tag = new CompoundTag();
        tag.putFloat("gear_ratio", tuning.gearRatio());
        tag.putFloat("drift_balance", tuning.driftBalance());
        tag.putFloat("brake_bias", tuning.brakeBias());
        tag.putFloat("suspension", tuning.suspension());
        tag.putFloat("steering_ratio", tuning.steeringRatio());
        tag.putFloat("diff_split", tuning.diffSplit());
        tag.putFloat("diff_accel", tuning.diffAccel());
        tag.putFloat("diff_coast", tuning.diffCoast());
        GroundTuningAxes advanced = tuning.advanced() == null
                ? GroundTuningAxes.STOCK : tuning.advanced();
        float[] axes = advanced.toArray();
        for (int index = 0; index < ADVANCED_TUNING_KEYS.length; index++) {
            if (axes[index] != 0f) {
                // Sparse by axis: an untouched advanced module adds no NBT bytes at all.
                tag.putFloat(ADVANCED_TUNING_KEYS[index], axes[index]);
            }
        }
        if (!tuning.presetName().isEmpty()) {
            tag.putString("preset_name", tuning.presetName());
        }
        return tag;
    }

    /**
     * Reads the optional tuning sub-tag. A missing tag (every legacy save) maps to stock, and a
     * corrupt/wrong-typed tag is repaired axis by axis into the legal [-1, 1] range so a single bad
     * value can never drop the whole vehicle instance.
     */
    private static VehicleTuning tuningFromTag(CompoundTag tag) {
        if (tag == null || tag.isEmpty()) {
            return VehicleTuning.STOCK;
        }
        try {
            float[] advancedAxes = new float[ADVANCED_TUNING_KEYS.length];
            for (int index = 0; index < ADVANCED_TUNING_KEYS.length; index++) {
                // Old saves simply lack the key and smoothly read as stock 0.
                advancedAxes[index] = tag.getFloatOr(ADVANCED_TUNING_KEYS[index], 0f);
            }
            return VehicleTuning.sanitize(
                    tag.getFloatOr("gear_ratio", 0f),
                    tag.getFloatOr("drift_balance", 0f),
                    tag.getFloatOr("brake_bias", 0f),
                    tag.getFloatOr("suspension", 0f),
                    tag.getFloatOr("steering_ratio", 0f),
                    tag.getFloatOr("diff_split", 0f),
                    tag.getFloatOr("diff_accel", 0f),
                    tag.getFloatOr("diff_coast", 0f),
                    tag.getStringOr("preset_name", ""),
                    GroundTuningAxes.fromArray(advancedAxes, 0));
        } catch (RuntimeException exception) {
            return VehicleTuning.STOCK;
        }
    }

    private static VehicleInstance instanceFromTag(CompoundTag tag) {
        try {
            VehicleInstanceToggles toggles = VehicleInstanceToggles.legacyDefaults();
            CompoundTag togglesTag = tag.getCompound("toggles").orElse(null);
            if (togglesTag != null) {
                toggles.setAfterburner(togglesTag.getBooleanOr("afterburner", false));
                toggles.setFlightSimulator(togglesTag.getBooleanOr("flightSimulator", false));
                toggles.setLowFuelAlert(togglesTag.getBooleanOr("lowFuelAlert", false));
                toggles.setLowHealthAlert(togglesTag.getBooleanOr("lowHealthAlert", false));
            }
            VehicleInstanceStats stats = new VehicleInstanceStats();
            CompoundTag statsTag = tag.getCompound("stats").orElse(null);
            if (statsTag != null) {
                stats = new VehicleInstanceStats(
                        statsTag.getDoubleOr("distanceTraveled", 0.0),
                        statsTag.getDoubleOr("fuelConsumed", 0.0),
                        statsTag.getLongOr("repairMaterialsUsed", 0L),
                        statsTag.getIntOr("refuelCount", 0),
                        statsTag.getIntOr("summonCount", 0),
                        statsTag.getIntOr("repairCount", 0));
            }
            int actuatorFlags = tag.getIntOr("actuatorFlags", Integer.MIN_VALUE);
            boolean hasActuatorFlags = actuatorFlags != Integer.MIN_VALUE;
            VehicleTuning tuning = tuningFromTag(tag.getCompound(KEY_TUNING).orElse(null));
            VehicleInstance instance = new VehicleInstance(
                    UUID.fromString(tag.getStringOr("id", "")),
                    tag.getStringOr("def", ""),
                    UUID.fromString(tag.getStringOr("owner", "")),
                    tag.getFloatOr("health", 0f),
                    tag.getFloatOr("fuel", 0f),
                    tag.getStringOr("dim", ""),
                    tag.getDoubleOr("x", 0.0),
                    tag.getDoubleOr("y", 0.0),
                    tag.getDoubleOr("z", 0.0),
                    tag.getFloatOr("yaw", 0f),
                    tag.getFloatOr("pitch", 0f),
                    parseState(tag.getStringOr("state", "STORED")),
                    toggles,
                    stats,
                    Math.max(0L, tag.getLongOr("lastUsedAt", 0L)),
                    hasActuatorFlags ? actuatorFlags : 0,
                    tuning);
            instance.setAppearance(appearanceFromTag(
                    tag.getCompound(KEY_APPEARANCE).orElse(null)));
            if (!hasActuatorFlags) {
                return new VehicleInstance(instance.instanceId(), instance.definitionId(),
                        instance.owner(), instance.health(), instance.fuel(), instance.dimension(),
                        instance.x(), instance.y(), instance.z(), instance.yaw(), instance.pitch(),
                        instance.state(), instance.toggles(), instance.stats(),
                        instance.lastUsedAt(), tuning);
            }
            return instance;
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private static CompoundTag profileToTag(PlayerProfile profile) {
        CompoundTag tag = new CompoundTag();
        tag.putString("player", profile.playerId().toString());
        ListTag unlocked = new ListTag();
        for (String id : profile.unlocked()) {
            unlocked.add(unlocked.size(), StringTag.valueOf(id));
        }
        tag.put("unlocked", unlocked);
        ListTag favorites = new ListTag();
        for (String id : profile.favorites()) {
            favorites.add(favorites.size(), StringTag.valueOf(id));
        }
        tag.put("favorites", favorites);
        ListTag crafts = new ListTag();
        profile.craftSlots().forEach((definitionId, slot) -> {
            CompoundTag craftTag = new CompoundTag();
            craftTag.putString("def", definitionId);
            ListTag items = new ListTag();
            slot.forEach((itemId, count) -> {
                CompoundTag itemTag = new CompoundTag();
                itemTag.putString("item", itemId);
                itemTag.putInt("count", count);
                items.add(items.size(), itemTag);
            });
            craftTag.put("items", items);
            crafts.add(crafts.size(), craftTag);
        });
        tag.put(KEY_CRAFT, crafts);
        ListTag submittedCraft = new ListTag();
        for (String definitionId : profile.submittedDefinitions()) {
            submittedCraft.add(submittedCraft.size(), StringTag.valueOf(definitionId));
        }
        tag.put(KEY_SUBMITTED_CRAFT, submittedCraft);
        return tag;
    }

    private static PlayerProfile profileFromTag(CompoundTag tag) {
        UUID playerId;
        try {
            playerId = UUID.fromString(tag.getStringOr("player", ""));
        } catch (IllegalArgumentException exception) {
            return null;
        }
        PlayerProfile profile = new PlayerProfile(playerId);
        ListTag unlocked = tag.getListOrEmpty("unlocked");
        for (int i = 0; i < unlocked.size(); i++) {
            profile.unlock(unlocked.getStringOr(i, ""));
        }
        ListTag favorites = tag.getListOrEmpty("favorites");
        for (int i = 0; i < favorites.size(); i++) {
            profile.setFavorite(favorites.getStringOr(i, ""), true);
        }
        ListTag crafts = tag.getListOrEmpty(KEY_CRAFT);
        for (int i = 0; i < crafts.size(); i++) {
            CompoundTag craftTag = crafts.getCompoundOrEmpty(i);
            String definitionId = craftTag.getStringOr("def", "");
            ListTag items = craftTag.getListOrEmpty("items");
            for (int j = 0; j < items.size(); j++) {
                CompoundTag itemTag = items.getCompoundOrEmpty(j);
                profile.setSubmitted(definitionId, itemTag.getStringOr("item", ""),
                        itemTag.getIntOr("count", 0));
            }
        }
        ListTag submittedCraft = tag.getListOrEmpty(KEY_SUBMITTED_CRAFT);
        for (int i = 0; i < submittedCraft.size(); i++) {
            String definitionId = submittedCraft.getStringOr(i, "");
            if (definitionId.isBlank() || profile.hasDefinitionLevelSubmission(definitionId)) {
                continue;
            }
            boolean hasCraftSlot = !profile.submitted(definitionId).isEmpty();
            profile.markSubmitted(definitionId);
            if (!hasCraftSlot) {
                LOGGER.info("event=store.migrate_submitted_craft player={} def={}", playerId,
                        definitionId);
            }
        }
        return profile;
    }

    private static InstanceState parseState(String value) {
        try {
            return InstanceState.valueOf(value);
        } catch (IllegalArgumentException exception) {
            return InstanceState.STORED;
        }
    }
}