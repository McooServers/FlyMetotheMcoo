package dev.flymetothemcoo.adapter262.definition;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.appearance.AmbientLightMode;
import dev.flymetothemcoo.core.appearance.OfficialAppearancePresets;
import dev.flymetothemcoo.core.appearance.VehicleAppearance;
import dev.flymetothemcoo.core.physics.AirAdvancedAxes;
import dev.flymetothemcoo.core.physics.AirPhysicsSolver;
import dev.flymetothemcoo.core.physics.AirTuningMath;
import dev.flymetothemcoo.core.physics.GroundPhysicsConfig;
import dev.flymetothemcoo.core.physics.GroundProfile;
import dev.flymetothemcoo.core.physics.GroundTuningAxes;
import dev.flymetothemcoo.core.physics.GroundTuningBounds;
import dev.flymetothemcoo.core.physics.OfficialTuningPresets;
import dev.flymetothemcoo.core.physics.VehicleTuning;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;

/**
 * Parses optional pack-authored presets from {@code vehicle.jsonc}.
 *
 * <p>The parser never rejects a pack for a malformed preset: individual entries are skipped with
 * a non-fatal warning, and each list is capped at {@link OfficialTuningPresets#MAX_PRESETS} entries
 * in top-to-bottom order. All values are sanitized and then clamped through the vehicle's authored
 * tuning bounds/drivetrain (or air tuning bounds) before they reach the GUI protocol.</p>
 */
final class PackPresetParser {
    private static final int MAX_NAME_CHARS = 32;
    private static final int MAX_DESCRIPTION_CHARS = 80;
    private static final int MAX_ID_CHARS = 64;
    private static final int MAX_KEY_CHARS = 256;

    private static final String[] ADVANCED_KEYS = {
            "tire_pressure_front", "tire_pressure_rear", "low_end_torque_bias",
            "camber_front", "camber_rear", "toe_front", "toe_rear",
            "arb_front", "arb_rear", "spring_front", "spring_rear",
            "damping_bump_front", "damping_bump_rear",
            "damping_rebound_front", "damping_rebound_rear",
            "ride_height_offset", "downforce_front", "downforce_rear",
            "brake_front_bias", "brake_pressure", "lsd_preload"
    };

    record Result(List<OfficialTuningPresets.TuningPreset> tuningPresets,
                  List<OfficialAppearancePresets.AppearancePreset> appearancePresets,
                  List<String> warnings) {
        Result {
            tuningPresets = tuningPresets == null ? List.of() : List.copyOf(tuningPresets);
            appearancePresets = appearancePresets == null
                    ? List.of() : List.copyOf(appearancePresets);
            warnings = warnings == null ? List.of() : List.copyOf(warnings);
        }
    }

    private PackPresetParser() {
    }

    /**
     * Compatibility overload for callers that predate the flight-profile argument. A blank profile
     * normalizes to {@code AIRPLANE}, matching the historic parser fallback.
     */
    static Result parse(JsonObject root, VehicleType type, GroundPhysicsConfig groundPhysics,
                        GroundTuningBounds airTuningBounds, String sourceLabel, Logger logger) {
        return parse(root, type, groundPhysics, airTuningBounds, null, sourceLabel, logger);
    }

    static Result parse(JsonObject root, VehicleType type, GroundPhysicsConfig groundPhysics,
                        GroundTuningBounds airTuningBounds, String flightProfile,
                        String sourceLabel, Logger logger) {
        List<String> warnings = new ArrayList<>();
        List<OfficialTuningPresets.TuningPreset> tuningPresets = parseTuningPresets(
                root, type, groundPhysics, airTuningBounds, flightProfile, sourceLabel, warnings,
                logger);
        List<OfficialAppearancePresets.AppearancePreset> appearancePresets = parseAppearancePresets(
                root, type, sourceLabel, warnings, logger);
        return new Result(tuningPresets, appearancePresets, warnings);
    }

    private static List<OfficialTuningPresets.TuningPreset> parseTuningPresets(
            JsonObject root, VehicleType type, GroundPhysicsConfig groundPhysics,
            GroundTuningBounds airTuningBounds, String flightProfile, String sourceLabel,
            List<String> warnings, Logger logger) {
        JsonElement tuningElement = root.get("tuning");
        if (tuningElement == null || tuningElement.isJsonNull()) {
            return List.of();
        }
        if (!tuningElement.isJsonObject()) {
            warnSkippedList(sourceLabel, "tuning", warnings, logger, "必须为对象");
            return List.of();
        }
        JsonElement presetsElement = tuningElement.getAsJsonObject().get("presets");
        if (presetsElement == null || presetsElement.isJsonNull()) {
            return List.of();
        }
        if (!presetsElement.isJsonArray()) {
            warnSkippedList(sourceLabel, "tuning.presets", warnings, logger, "必须为数组");
            return List.of();
        }
        JsonArray array = presetsElement.getAsJsonArray();
        warnIfCapped(sourceLabel, "tuning.presets", array.size(),
                OfficialTuningPresets.MAX_PRESETS, warnings, logger);
        List<OfficialTuningPresets.TuningPreset> result = new ArrayList<>(
                Math.min(array.size(), OfficialTuningPresets.MAX_PRESETS));
        for (int index = 0; index < array.size(); index++) {
            try {
                OfficialTuningPresets.TuningPreset preset = parseTuningEntry(
                        array.get(index), index, type, groundPhysics, airTuningBounds,
                        flightProfile);
                if (result.size() < OfficialTuningPresets.MAX_PRESETS) {
                    result.add(preset);
                }
            } catch (RuntimeException exception) {
                warnSkippedEntry(sourceLabel, "tuning.presets", index,
                        messageOf(exception), warnings, logger);
            }
        }
        return List.copyOf(result);
    }

    private static OfficialTuningPresets.TuningPreset parseTuningEntry(
            JsonElement element, int index, VehicleType type, GroundPhysicsConfig groundPhysics,
            GroundTuningBounds airTuningBounds, String flightProfile) {
        if (element == null || !element.isJsonObject()) {
            throw new IllegalArgumentException("条目不是对象");
        }
        JsonObject object = element.getAsJsonObject();
        String name = normalizeText(readString(object, "name", ""), MAX_NAME_CHARS);
        if (name.isBlank()) {
            throw new IllegalArgumentException("缺少非空的 name");
        }
        String id = normalizeId(readString(object, "id", ""),
                "pack_tuning_" + (index + 1));
        String nameKey = normalizeText(readString(object, "name_key", ""), MAX_KEY_CHARS);
        String description = normalizeText(readString(object, "description", ""),
                MAX_DESCRIPTION_CHARS);
        String descriptionKey = normalizeText(readString(object, "description_key", ""),
                MAX_KEY_CHARS);

        float[] legacy = new float[8];
        legacy[0] = readFloat(object, "gear_ratio", 0f);
        legacy[1] = readFloat(object, "drift_balance", 0f);
        legacy[2] = readFloat(object, "brake_bias", 0f);
        legacy[3] = readFloat(object, "suspension", 0f);
        legacy[4] = readFloat(object, "steering_ratio", 0f);
        legacy[5] = readFloat(object, "diff_split", 0f);
        legacy[6] = readFloat(object, "diff_accel", 0f);
        legacy[7] = readFloat(object, "diff_coast", 0f);
        GroundTuningAxes advanced = readAdvanced(object);
        VehicleTuning tuning = VehicleTuning.sanitize(legacy[0], legacy[1], legacy[2],
                legacy[3], legacy[4], legacy[5], legacy[6], legacy[7], name, advanced);
        tuning = clampTuning(tuning, type, groundPhysics, airTuningBounds, flightProfile);
        if (type == VehicleType.GROUND) {
            tuning = clampOneSidedAdvanced(tuning);
        }
        return new OfficialTuningPresets.TuningPreset(id, nameKey, name, descriptionKey,
                description, tuning);
    }

    /**
     * Reads the shared advanced carrier from a preset entry. Ground module keys fill slots
     * {@code 0..20}; fixed-wing keys from {@code advanced}, {@code air_aero}, {@code air_control},
     * {@code air_assist} or top level fill slots {@code 0..11} and win over a same-slot ground key.
     */
    private static GroundTuningAxes readAdvanced(JsonObject object) {
        float[] values = new float[GroundTuningAxes.AXIS_COUNT];
        readGroundAdvanced(object, values);
        readAirAdvanced(object, values);
        return GroundTuningAxes.fromArray(values, 0);
    }

    private static void readGroundAdvanced(JsonObject object, float[] values) {
        JsonObject source = object;
        JsonElement nested = object.get("advanced");
        if (nested != null && !nested.isJsonNull()) {
            if (!nested.isJsonObject()) {
                throw new IllegalArgumentException("advanced 必须为对象");
            }
            source = nested.getAsJsonObject();
        }
        for (int index = 0; index < ADVANCED_KEYS.length; index++) {
            JsonElement value = source.get(ADVANCED_KEYS[index]);
            if (value == null || value.isJsonNull()) {
                value = object.get(ADVANCED_KEYS[index]);
            }
            values[index] = readNumber(value, 0f);
        }
    }

    private static void readAirAdvanced(JsonObject object, float[] values) {
        JsonObject advanced = jsonObjectOrNull(object.get("advanced"), "advanced");
        JsonObject airAero = jsonObjectOrNull(object.get("air_aero"), "air_aero");
        JsonObject airControl = jsonObjectOrNull(object.get("air_control"), "air_control");
        JsonObject airAssist = jsonObjectOrNull(object.get("air_assist"), "air_assist");
        setIfPresent(values, 0, object, advanced, airAero, "wing_camber");
        setIfPresent(values, 1, object, advanced, airAero, "wing_aspect");
        setIfPresent(values, 2, object, advanced, airAero, "knife_edge");
        setIfPresent(values, 3, object, advanced, airAero, "corner_speed_bias");
        setIfPresent(values, 4, object, advanced, airAero, "high_speed_authority");
        setIfPresent(values, 5, object, advanced, airControl, "roll_response");
        setIfPresent(values, 6, object, advanced, airControl, "pitch_response");
        setIfPresent(values, 7, object, advanced, airControl, "yaw_response");
        setIfPresent(values, 8, object, advanced, airAssist,
                "auto_level", "assist_auto_level");
        setIfPresent(values, 9, object, advanced, airAssist,
                "coord_turn", "assist_coord_turn");
        setIfPresent(values, 10, object, advanced, airAssist,
                "auto_trim", "assist_auto_trim");
        setIfPresent(values, 11, object, advanced, airAssist,
                "aoa_cushion", "assist_aoa_cushion");
    }

    /**
     * Writes the first present fixed-wing key into {@code values[index]}, keeping the value that
     * the ground reader already populated when no fixed-wing key exists for this slot.
     */
    private static void setIfPresent(float[] values, int index, JsonObject object,
                                     JsonObject advanced, JsonObject group, String... keys) {
        for (String key : keys) {
            JsonElement element = group == null ? null : group.get(key);
            if (element == null || element.isJsonNull()) {
                element = advanced == null ? null : advanced.get(key);
            }
            if (element == null || element.isJsonNull()) {
                element = object.get(key);
            }
            if (element != null && !element.isJsonNull()) {
                values[index] = readNumber(element, values[index]);
                return;
            }
        }
    }

    private static JsonObject jsonObjectOrNull(JsonElement element, String field) {
        if (element == null || element.isJsonNull()) {
            return null;
        }
        if (!element.isJsonObject()) {
            throw new IllegalArgumentException(field + " 必须为对象");
        }
        return element.getAsJsonObject();
    }

    private static VehicleTuning clampTuning(VehicleTuning tuning, VehicleType type,
                                              GroundPhysicsConfig groundPhysics,
                                              GroundTuningBounds airTuningBounds,
                                              String flightProfile) {
        if (type == VehicleType.GROUND) {
            GroundPhysicsConfig physics = groundPhysics == null
                    ? GroundPhysicsConfig.defaultsFor(GroundProfile.STREET) : groundPhysics;
            return tuning.clampTo(physics.tuningBounds(), physics.advancedTuning(),
                    physics.drivetrain());
        }
        GroundTuningBounds bounds = airTuningBounds == null
                ? AirTuningMath.defaultBoundsFor("AIRPLANE") : airTuningBounds;
        String profile = AirPhysicsSolver.normalizeFlightProfile(flightProfile);
        if (VehicleDefinition.FLIGHT_PROFILE_AIRPLANE.equals(profile)) {
            VehicleTuning clamped = tuning.clampTo(bounds, null);
            return new VehicleTuning(clamped.gearRatio(), clamped.driftBalance(),
                    clamped.brakeBias(), clamped.suspension(), clamped.steeringRatio(),
                    0f, 0f, 0f, clamped.presetName(),
                    AirAdvancedAxes.fromGroundAxes(tuning.advanced()).toGroundAxes());
        }
        return tuning.withoutAdvanced().clampTo(bounds, null);
    }

    /** Downforce and LSD preload are one-sided physical quantities: keep them inside [0, 1]. */
    private static VehicleTuning clampOneSidedAdvanced(VehicleTuning tuning) {
        GroundTuningAxes advanced = tuning.advanced();
        if (advanced == null || advanced.isStock()) {
            return tuning;
        }
        return tuning.withAdvanced(advanced
                .withAxis(16, Math.clamp(advanced.downforceFront(), 0f, 1f))
                .withAxis(17, Math.clamp(advanced.downforceRear(), 0f, 1f))
                .withAxis(20, Math.clamp(advanced.lsdPreload(), 0f, 1f)));
    }

    private static List<OfficialAppearancePresets.AppearancePreset> parseAppearancePresets(
            JsonObject root, VehicleType type, String sourceLabel, List<String> warnings,
            Logger logger) {
        JsonElement element = root.get("appearance_presets");
        if (element == null || element.isJsonNull()) {
            return List.of();
        }
        if (!element.isJsonArray()) {
            warnSkippedList(sourceLabel, "appearance_presets", warnings, logger, "必须为数组");
            return List.of();
        }
        JsonArray array = element.getAsJsonArray();
        warnIfCapped(sourceLabel, "appearance_presets", array.size(),
                OfficialAppearancePresets.MAX_PRESETS, warnings, logger);
        List<OfficialAppearancePresets.AppearancePreset> result = new ArrayList<>(
                Math.min(array.size(), OfficialAppearancePresets.MAX_PRESETS));
        for (int index = 0; index < array.size(); index++) {
            try {
                OfficialAppearancePresets.AppearancePreset preset = parseAppearanceEntry(
                        array.get(index), index, type);
                if (result.size() < OfficialAppearancePresets.MAX_PRESETS) {
                    result.add(preset);
                }
            } catch (RuntimeException exception) {
                warnSkippedEntry(sourceLabel, "appearance_presets", index,
                        messageOf(exception), warnings, logger);
            }
        }
        return List.copyOf(result);
    }

    private static OfficialAppearancePresets.AppearancePreset parseAppearanceEntry(
            JsonElement element, int index, VehicleType type) {
        if (element == null || !element.isJsonObject()) {
            throw new IllegalArgumentException("条目不是对象");
        }
        JsonObject object = element.getAsJsonObject();
        String name = normalizeText(readString(object, "name", ""), MAX_NAME_CHARS);
        if (name.isBlank()) {
            throw new IllegalArgumentException("缺少非空的 name");
        }
        String id = normalizeId(readString(object, "id", ""),
                "pack_appearance_" + (index + 1));
        String nameKey = normalizeText(readString(object, "name_key", ""), MAX_KEY_CHARS);
        String description = normalizeText(readString(object, "description", ""),
                MAX_DESCRIPTION_CHARS);
        String descriptionKey = normalizeText(readString(object, "description_key", ""),
                MAX_KEY_CHARS);
        VehicleAppearance appearance = new VehicleAppearance(
                readColor(object, "primary_light_rgb", VehicleAppearance.DEFAULT_RGB),
                readColor(object, "accent_light_rgb", VehicleAppearance.DEFAULT_RGB),
                readBoolean(object, "ambient_enabled", false),
                AmbientLightMode.fromName(readString(object, "ambient_mode", "OFF")),
                readColor(object, "ambient_primary_rgb",
                        VehicleAppearance.DEFAULT_AMBIENT_PRIMARY_RGB),
                readColor(object, "ambient_secondary_rgb",
                        VehicleAppearance.DEFAULT_AMBIENT_SECONDARY_RGB),
                readFloat(object, "ambient_cycle_seconds",
                        VehicleAppearance.DEFAULT_AMBIENT_CYCLE_SECONDS),
                readBoolean(object, "smoke_enabled", false),
                readColor(object, "smoke_rgb", VehicleAppearance.DEFAULT_SMOKE_RGB))
                .sanitize(type);
        return new OfficialAppearancePresets.AppearancePreset(id, nameKey, name,
                descriptionKey, description, appearance);
    }

    private static void warnIfCapped(String sourceLabel, String listName, int count, int max,
                                     List<String> warnings, Logger logger) {
        if (count <= max) {
            return;
        }
        String warning = sourceLabel + ": " + listName + " 包含 " + count
                + " 套预设，超出上限 " + max + " 套，已仅识别前 " + max
                + " 套（不影响使用）";
        warnings.add(warning);
        logger.warn("event=pack.presets_capped source={} list={} count={} kept={}",
                sourceLabel, listName, count, max);
    }

    private static void warnSkippedList(String sourceLabel, String listName,
                                        List<String> warnings, Logger logger, String reason) {
        String warning = sourceLabel + ": " + listName + " 无效，已忽略（" + reason + "）";
        warnings.add(warning);
        logger.warn("event=pack.presets_invalid source={} list={} reason={}",
                sourceLabel, listName, reason);
    }

    private static void warnSkippedEntry(String sourceLabel, String listName, int index,
                                         String reason, List<String> warnings, Logger logger) {
        String warning = sourceLabel + ": " + listName + "[" + index + "] 无效，已跳过（"
                + reason + "）";
        warnings.add(warning);
        logger.warn("event=pack.preset_skipped source={} list={} index={} reason={}",
                sourceLabel, listName, index, reason);
    }

    private static String messageOf(RuntimeException exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank() ? "格式错误" : message;
    }

    private static String readString(JsonObject object, String key, String fallback) {
        JsonElement element = object.get(key);
        if (element == null || element.isJsonNull()) {
            return fallback;
        }
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException(key + " 必须为字符串");
        }
        return element.getAsString();
    }

    private static float readFloat(JsonObject object, String key, float fallback) {
        return readNumber(object.get(key), fallback);
    }

    private static float readNumber(JsonElement element, float fallback) {
        if (element == null || element.isJsonNull()) {
            return fallback;
        }
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("必须为数字");
        }
        float value = element.getAsFloat();
        return Float.isFinite(value) ? value : fallback;
    }

    private static boolean readBoolean(JsonObject object, String key, boolean fallback) {
        JsonElement element = object.get(key);
        if (element == null || element.isJsonNull()) {
            return fallback;
        }
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isBoolean()) {
            throw new IllegalArgumentException(key + " 必须为布尔值");
        }
        return element.getAsBoolean();
    }

    private static int readColor(JsonObject object, String key, int fallback) {
        JsonElement element = object.get(key);
        if (element == null || element.isJsonNull()) {
            return fallback;
        }
        if (!element.isJsonPrimitive()) {
            throw new IllegalArgumentException(key + " 必须为颜色");
        }
        JsonPrimitive primitive = element.getAsJsonPrimitive();
        if (primitive.isNumber()) {
            int value = element.getAsInt();
            return value < 0 ? fallback : value & 0xFFFFFF;
        }
        if (primitive.isString()) {
            String raw = element.getAsString().trim();
            if (raw.matches("^#[0-9a-fA-F]{6}$")) {
                return Integer.parseInt(raw.substring(1), 16);
            }
        }
        throw new IllegalArgumentException(key + " 必须为 #RRGGBB 或整数颜色");
    }

    private static String normalizeId(String raw, String fallback) {
        String value = normalizeText(raw, MAX_ID_CHARS);
        return value.isBlank() ? fallback : value;
    }

    private static String normalizeText(String raw, int maxChars) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder(Math.min(raw.length(), maxChars));
        int kept = 0;
        for (int index = 0; index < raw.length() && kept < maxChars; index++) {
            char c = raw.charAt(index);
            if (Character.isISOControl(c)) {
                continue;
            }
            builder.append(c);
            kept++;
        }
        return builder.toString().trim();
    }
}
