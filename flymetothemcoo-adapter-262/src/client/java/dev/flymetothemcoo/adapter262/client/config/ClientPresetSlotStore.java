package dev.flymetothemcoo.adapter262.client.config;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.appearance.AmbientLightMode;
import dev.flymetothemcoo.core.appearance.VehicleAppearance;
import dev.flymetothemcoo.core.physics.GroundTuningAxes;
import dev.flymetothemcoo.core.physics.VehicleTuning;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Local four-slot custom preset store (Phase 7A / FR-16).
 *
 * <p>Tuning slots are stored per vehicle in {@code <baseDir>/tuning/<sanitized-id>.json}; appearance
 * slots are shared per vehicle class in {@code <baseDir>/appearance/<ground|air>.json}. Each file is
 * a single small JSON document containing all four slots, so saving one slot never disturbs the
 * others. Reads are defensive: missing/corrupt/oversized files degrade to empty slots instead of
 * throwing into the GUI. Writes use a temp file plus a replace move and reject symlinks so local
 * presets can never escape the config directory.</p>
 *
 * <p>The class has no GUI state and no Minecraft types beyond the Fabric config path, so its file
 * contracts can be unit-tested with an ordinary temporary directory.</p>
 */
public final class ClientPresetSlotStore {
    /** Number of user-visible custom preset slots per vehicle/appearance class. */
    public static final int SLOT_COUNT = 4;
    /** Maximum persisted slot display-name length in Java characters. */
    public static final int MAX_NAME_CHARS = 24;
    /** Hard cap for one preset file. */
    public static final int MAX_FILE_BYTES = 32_768;
    private static final int FORMAT_VERSION = 1;

    /** One saved tuning slot; {@code tuning} is never null. */
    public record TuningSlot(int index, String name, VehicleTuning tuning) {
    }

    /** One saved appearance slot; {@code appearance} is never null. */
    public record AppearanceSlot(int index, String name, VehicleAppearance appearance) {
    }

    private ClientPresetSlotStore() {
    }

    /** {@return the default preset root under the Fabric config directory} */
    public static Path defaultBaseDir() {
        return FabricLoader.getInstance().getConfigDir()
                .resolve(FlyMeToTheMcoo.MOD_ID).resolve("presets");
    }

    public static TuningSlot[] loadTuningSlots(String vehicleId) {
        return loadTuningSlots(defaultBaseDir(), vehicleId);
    }

    public static TuningSlot[] loadTuningSlots(Path baseDir, String vehicleId) {
        TuningSlot[] slots = emptyTuningSlots();
        Path file;
        try {
            file = tuningFile(baseDir, vehicleId);
        } catch (IllegalArgumentException exception) {
            return slots;
        }
        JsonArray array = readSlots(file);
        if (array == null) {
            return slots;
        }
        boolean[] seen = new boolean[SLOT_COUNT];
        for (JsonElement element : array) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject object = element.getAsJsonObject();
            int index = optInt(object, "index", -1);
            if (index < 0 || index >= SLOT_COUNT || seen[index]) {
                continue;
            }
            JsonElement tuningElement = object.get("tuning");
            if (tuningElement == null || !tuningElement.isJsonObject()) {
                continue;
            }
            VehicleTuning tuning = parseTuning(tuningElement.getAsJsonObject());
            if (tuning == null) {
                continue;
            }
            slots[index] = new TuningSlot(index,
                    normalizeName(optString(object, "name", "")), tuning);
            seen[index] = true;
        }
        return slots;
    }

    public static void saveTuningSlot(String vehicleId, int slotIndex, String name,
                                      VehicleTuning tuning) throws IOException {
        saveTuningSlot(defaultBaseDir(), vehicleId, slotIndex, name, tuning);
    }

    public static void saveTuningSlot(Path baseDir, String vehicleId, int slotIndex, String name,
                                      VehicleTuning tuning) throws IOException {
        requireSlotIndex(slotIndex);
        Path file = tuningFile(baseDir, vehicleId);
        prepareDirectory(file.getParent());
        rejectSymlinkTarget(file);
        TuningSlot[] slots = loadTuningSlots(baseDir, vehicleId);
        slots[slotIndex] = new TuningSlot(slotIndex, normalizeName(name),
                sanitizeTuning(tuning));
        writeJson(file, tuningDocument(slots));
    }

    public static void clearTuningSlot(String vehicleId, int slotIndex) throws IOException {
        clearTuningSlot(defaultBaseDir(), vehicleId, slotIndex);
    }

    public static void clearTuningSlot(Path baseDir, String vehicleId, int slotIndex)
            throws IOException {
        requireSlotIndex(slotIndex);
        Path file = tuningFile(baseDir, vehicleId);
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        prepareDirectory(file.getParent());
        rejectSymlinkTarget(file);
        TuningSlot[] slots = loadTuningSlots(baseDir, vehicleId);
        slots[slotIndex] = null;
        writeJson(file, tuningDocument(slots));
    }

    public static AppearanceSlot[] loadAppearanceSlots(VehicleType type) {
        return loadAppearanceSlots(defaultBaseDir(), type);
    }

    public static AppearanceSlot[] loadAppearanceSlots(Path baseDir, VehicleType type) {
        AppearanceSlot[] slots = emptyAppearanceSlots();
        Path file;
        try {
            file = appearanceFile(baseDir, type);
        } catch (IllegalArgumentException exception) {
            return slots;
        }
        JsonArray array = readSlots(file);
        if (array == null) {
            return slots;
        }
        boolean[] seen = new boolean[SLOT_COUNT];
        for (JsonElement element : array) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject object = element.getAsJsonObject();
            int index = optInt(object, "index", -1);
            if (index < 0 || index >= SLOT_COUNT || seen[index]) {
                continue;
            }
            JsonElement appearanceElement = object.get("appearance");
            if (appearanceElement == null || !appearanceElement.isJsonObject()) {
                continue;
            }
            VehicleAppearance appearance = parseAppearance(
                    appearanceElement.getAsJsonObject(), type);
            if (appearance == null) {
                continue;
            }
            slots[index] = new AppearanceSlot(index,
                    normalizeName(optString(object, "name", "")), appearance);
            seen[index] = true;
        }
        return slots;
    }

    public static void saveAppearanceSlot(VehicleType type, int slotIndex, String name,
                                          VehicleAppearance appearance) throws IOException {
        saveAppearanceSlot(defaultBaseDir(), type, slotIndex, name, appearance);
    }

    public static void saveAppearanceSlot(Path baseDir, VehicleType type, int slotIndex,
                                          String name, VehicleAppearance appearance)
            throws IOException {
        requireSlotIndex(slotIndex);
        Path file = appearanceFile(baseDir, type);
        prepareDirectory(file.getParent());
        rejectSymlinkTarget(file);
        AppearanceSlot[] slots = loadAppearanceSlots(baseDir, type);
        slots[slotIndex] = new AppearanceSlot(slotIndex, normalizeName(name),
                sanitizeAppearance(appearance, type));
        writeJson(file, appearanceDocument(slots));
    }

    public static void clearAppearanceSlot(VehicleType type, int slotIndex) throws IOException {
        clearAppearanceSlot(defaultBaseDir(), type, slotIndex);
    }

    public static void clearAppearanceSlot(Path baseDir, VehicleType type, int slotIndex)
            throws IOException {
        requireSlotIndex(slotIndex);
        Path file = appearanceFile(baseDir, type);
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        prepareDirectory(file.getParent());
        rejectSymlinkTarget(file);
        AppearanceSlot[] slots = loadAppearanceSlots(baseDir, type);
        slots[slotIndex] = null;
        writeJson(file, appearanceDocument(slots));
    }

    private static TuningSlot[] emptyTuningSlots() {
        return new TuningSlot[SLOT_COUNT];
    }

    private static AppearanceSlot[] emptyAppearanceSlots() {
        return new AppearanceSlot[SLOT_COUNT];
    }

    private static Path tuningFile(Path baseDir, String vehicleId) {
        Path root = requireBaseDir(baseDir).resolve("tuning").normalize();
        Path file = root.resolve(ClientTuningFileStore.sanitizeVehicleId(vehicleId) + ".json")
                .normalize();
        if (!file.startsWith(root) || file.equals(root)) {
            throw new IllegalArgumentException("PRESET_PATH_INVALID: vehicle id escapes the root");
        }
        return file;
    }

    private static Path appearanceFile(Path baseDir, VehicleType type) {
        Path root = requireBaseDir(baseDir).resolve("appearance").normalize();
        String name = type == VehicleType.GROUND ? "ground" : "air";
        return root.resolve(name + ".json").normalize();
    }

    private static Path requireBaseDir(Path baseDir) {
        if (baseDir == null) {
            throw new IllegalArgumentException("PRESET_PATH_INVALID: base directory is missing");
        }
        return baseDir.toAbsolutePath().normalize();
    }

    private static void requireSlotIndex(int slotIndex) {
        if (slotIndex < 0 || slotIndex >= SLOT_COUNT) {
            throw new IllegalArgumentException("PRESET_SLOT_INVALID: slot index must be 0.."
                    + (SLOT_COUNT - 1) + ", got " + slotIndex);
        }
    }

    private static void prepareDirectory(Path directory) throws IOException {
        if (directory == null) {
            throw new IOException("PRESET_PATH_INVALID: parent directory is missing");
        }
        Files.createDirectories(directory);
        if (Files.isSymbolicLink(directory)) {
            throw new IOException("PRESET_PATH_INVALID: preset directory is a symlink");
        }
    }

    private static void rejectSymlinkTarget(Path target) throws IOException {
        if (Files.isSymbolicLink(target)) {
            throw new IOException("PRESET_PATH_INVALID: preset file is a symlink");
        }
    }

    private static JsonArray readSlots(Path file) {
        if (file == null || Files.isSymbolicLink(file)
                || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            return null;
        }
        try {
            Path parent = file.getParent();
            if (parent == null || Files.isSymbolicLink(parent)) {
                return null;
            }
            long size = Files.size(file);
            if (size > MAX_FILE_BYTES) {
                return null;
            }
            byte[] bytes = Files.readAllBytes(file);
            if (bytes.length > MAX_FILE_BYTES) {
                return null;
            }
            String text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
            JsonElement root = JsonParser.parseString(text);
            if (!root.isJsonObject()) {
                return null;
            }
            JsonElement slots = root.getAsJsonObject().get("slots");
            return slots != null && slots.isJsonArray() ? slots.getAsJsonArray() : null;
        } catch (IOException | RuntimeException exception) {
            return null;
        }
    }

    private static void writeJson(Path file, JsonObject document) throws IOException {
        byte[] bytes = document.toString().getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_FILE_BYTES) {
            throw new IOException("PRESET_FILE_TOO_LARGE: document exceeds "
                    + MAX_FILE_BYTES + " bytes");
        }
        Path parent = file.getParent();
        prepareDirectory(parent);
        rejectSymlinkTarget(file);
        Path temp = Files.createTempFile(parent, ".preset-", ".tmp");
        try {
            Files.write(temp, bytes, StandardOpenOption.WRITE,
                    StandardOpenOption.TRUNCATE_EXISTING);
            try {
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static JsonObject tuningDocument(TuningSlot[] slots) {
        JsonObject root = new JsonObject();
        root.addProperty("format_version", FORMAT_VERSION);
        JsonArray array = new JsonArray();
        for (TuningSlot slot : slots) {
            if (slot == null) {
                continue;
            }
            JsonObject object = new JsonObject();
            object.addProperty("index", slot.index());
            object.addProperty("name", slot.name());
            object.add("tuning", tuningToJson(slot.tuning()));
            array.add(object);
        }
        root.add("slots", array);
        return root;
    }

    private static JsonObject appearanceDocument(AppearanceSlot[] slots) {
        JsonObject root = new JsonObject();
        root.addProperty("format_version", FORMAT_VERSION);
        JsonArray array = new JsonArray();
        for (AppearanceSlot slot : slots) {
            if (slot == null) {
                continue;
            }
            JsonObject object = new JsonObject();
            object.addProperty("index", slot.index());
            object.addProperty("name", slot.name());
            object.add("appearance", appearanceToJson(slot.appearance()));
            array.add(object);
        }
        root.add("slots", array);
        return root;
    }

    private static JsonObject tuningToJson(VehicleTuning tuning) {
        VehicleTuning safe = sanitizeTuning(tuning);
        JsonObject object = new JsonObject();
        object.addProperty("gear_ratio", safe.gearRatio());
        object.addProperty("drift_balance", safe.driftBalance());
        object.addProperty("brake_bias", safe.brakeBias());
        object.addProperty("suspension", safe.suspension());
        object.addProperty("steering_ratio", safe.steeringRatio());
        object.addProperty("diff_split", safe.diffSplit());
        object.addProperty("diff_accel", safe.diffAccel());
        object.addProperty("diff_coast", safe.diffCoast());
        object.addProperty("preset_name", safe.presetName());
        JsonArray advanced = new JsonArray();
        for (float value : safe.advanced().toArray()) {
            advanced.add(value);
        }
        object.add("advanced", advanced);
        return object;
    }

    private static VehicleTuning parseTuning(JsonObject object) {
        try {
            float[] advancedValues = new float[GroundTuningAxes.AXIS_COUNT];
            JsonElement advancedElement = object.get("advanced");
            if (advancedElement != null && advancedElement.isJsonArray()) {
                JsonArray array = advancedElement.getAsJsonArray();
                for (int i = 0; i < advancedValues.length && i < array.size(); i++) {
                    advancedValues[i] = array.get(i).getAsFloat();
                }
            }
            GroundTuningAxes advanced = GroundTuningAxes.fromArray(advancedValues, 0);
            return VehicleTuning.sanitize(
                    optFloat(object, "gear_ratio", 0f),
                    optFloat(object, "drift_balance", 0f),
                    optFloat(object, "brake_bias", 0f),
                    optFloat(object, "suspension", 0f),
                    optFloat(object, "steering_ratio", 0f),
                    optFloat(object, "diff_split", 0f),
                    optFloat(object, "diff_accel", 0f),
                    optFloat(object, "diff_coast", 0f),
                    optString(object, "preset_name", ""), advanced);
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private static JsonObject appearanceToJson(VehicleAppearance appearance) {
        VehicleAppearance safe = appearance == null ? VehicleAppearance.DEFAULT : appearance;
        JsonObject object = new JsonObject();
        object.addProperty("primary_light_rgb", safe.primaryLightRgb());
        object.addProperty("accent_light_rgb", safe.accentLightRgb());
        object.addProperty("ambient_enabled", safe.ambientEnabled());
        object.addProperty("ambient_mode", safe.ambientMode().name());
        object.addProperty("ambient_primary_rgb", safe.ambientPrimaryRgb());
        object.addProperty("ambient_secondary_rgb", safe.ambientSecondaryRgb());
        object.addProperty("ambient_cycle_seconds", safe.ambientCycleSeconds());
        object.addProperty("smoke_enabled", safe.smokeEnabled());
        object.addProperty("smoke_rgb", safe.smokeRgb());
        return object;
    }

    private static VehicleAppearance parseAppearance(JsonObject object, VehicleType type) {
        try {
            return new VehicleAppearance(
                    optInt(object, "primary_light_rgb", -1),
                    optInt(object, "accent_light_rgb", -1),
                    optBoolean(object, "ambient_enabled", false),
                    AmbientLightMode.fromName(optString(object, "ambient_mode", "OFF")),
                    optInt(object, "ambient_primary_rgb",
                            VehicleAppearance.DEFAULT_AMBIENT_PRIMARY_RGB),
                    optInt(object, "ambient_secondary_rgb",
                            VehicleAppearance.DEFAULT_AMBIENT_SECONDARY_RGB),
                    optFloat(object, "ambient_cycle_seconds",
                            VehicleAppearance.DEFAULT_AMBIENT_CYCLE_SECONDS),
                    optBoolean(object, "smoke_enabled", false),
                    optInt(object, "smoke_rgb", VehicleAppearance.DEFAULT_SMOKE_RGB))
                    .sanitize(type);
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private static VehicleTuning sanitizeTuning(VehicleTuning tuning) {
        VehicleTuning value = tuning == null ? VehicleTuning.STOCK : tuning;
        GroundTuningAxes advanced = value.advanced() == null
                ? GroundTuningAxes.STOCK : GroundTuningAxes.fromArray(
                        value.advanced().toArray(), 0);
        return VehicleTuning.sanitize(value.gearRatio(), value.driftBalance(),
                value.brakeBias(), value.suspension(), value.steeringRatio(),
                value.diffSplit(), value.diffAccel(), value.diffCoast(),
                normalizeName(value.presetName()), advanced);
    }

    private static VehicleAppearance sanitizeAppearance(VehicleAppearance appearance,
                                                        VehicleType type) {
        VehicleAppearance value = appearance == null ? VehicleAppearance.DEFAULT : appearance;
        return value.sanitize(type);
    }

    /** Strips control characters, trims, and caps the persisted display name. */
    static String normalizeName(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder(Math.min(raw.length(), MAX_NAME_CHARS));
        int kept = 0;
        for (int index = 0; index < raw.length() && kept < MAX_NAME_CHARS; index++) {
            char c = raw.charAt(index);
            if (Character.isISOControl(c)) {
                continue;
            }
            builder.append(c);
            kept++;
        }
        return builder.toString().trim();
    }

    private static int optInt(JsonObject object, String key, int fallback) {
        try {
            return object.has(key) ? object.get(key).getAsInt() : fallback;
        } catch (RuntimeException exception) {
            return fallback;
        }
    }

    private static float optFloat(JsonObject object, String key, float fallback) {
        try {
            float value = object.has(key) ? object.get(key).getAsFloat() : fallback;
            return Float.isFinite(value) ? value : fallback;
        } catch (RuntimeException exception) {
            return fallback;
        }
    }

    private static boolean optBoolean(JsonObject object, String key, boolean fallback) {
        try {
            return object.has(key) ? object.get(key).getAsBoolean() : fallback;
        } catch (RuntimeException exception) {
            return fallback;
        }
    }

    private static String optString(JsonObject object, String key, String fallback) {
        try {
            return object.has(key) ? object.get(key).getAsString() : fallback;
        } catch (RuntimeException exception) {
            return fallback;
        }
    }
}
