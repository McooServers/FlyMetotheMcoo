package dev.flymetothemcoo.adapter262.definition;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.UnknownKeys;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.actuator.ActuatorConfig;
import dev.flymetothemcoo.core.actuator.DoorConfig;
import dev.flymetothemcoo.core.actuator.DoorHitbox;
import dev.flymetothemcoo.core.actuator.LandingGearConfig;
import dev.flymetothemcoo.core.actuator.LightsConfig;
import dev.flymetothemcoo.core.ia.LoopSoundProfile;
import dev.flymetothemcoo.core.ia.RpmBand;
import dev.flymetothemcoo.core.ia.SoundAssetBinding;
import dev.flymetothemcoo.core.ia.SoundConfig;
import dev.flymetothemcoo.core.ia.TrailEmitterConfig;
import dev.flymetothemcoo.core.pack.PackSecurity;
import dev.flymetothemcoo.core.render.PropellerBlurConfig;
import dev.flymetothemcoo.core.render.RenderConfig;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.KNOWN_ANIMATION_VARIABLES;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.firstPresent;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.firstString;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.optBool;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.optFloat;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.optInt;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.optString;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.readSoundNumber;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.readStringArray;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.readTrailInt;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.readTrailNumber;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.readTriplet;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.requireArray;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.requireObject;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.requireString;

/** Reads {@code trails}, {@code sound}, {@code actuators} and {@code render} sections. */
final class MediaActuatorSectionReader {
    private MediaActuatorSectionReader() {
    }

    /**
     * Reads the optional {@code trails} array. Each entry is a local firework emitter. The IA
     * visual keys {@code size}/{@code rotate}/{@code gray} are ignored and IA's {@code length} is
     * accepted as a lifetime fallback ({@code length / 2}, clamped 2..100 ticks).
     */
    static List<TrailEmitterConfig> readTrails(JsonObject root, VehicleType type) {
        return readEmitterArray(root, "trails", TrailEmitterConfig.MAX_TRAILS,
                "TRAILS_INVALID", type);
    }

    /**
     * Reads the optional {@code smoke_emitters} root array for AIR performance smoke nozzles.
     *
     * <p>Same entry grammar as {@code trails}; at most
     * {@link VehicleDefinition#MAX_SMOKE_EMITTERS} nozzles are accepted and omitted values use the
     * AIR trail defaults. A malformed entry rejects the whole pack (single-pack isolation).</p>
     */
    static List<TrailEmitterConfig> readSmokeEmitters(JsonObject root) {
        return readEmitterArray(root, "smoke_emitters", VehicleDefinition.MAX_SMOKE_EMITTERS,
                "SMOKE_EMITTERS_INVALID", VehicleType.AIR);
    }

    private static List<TrailEmitterConfig> readEmitterArray(JsonObject root, String key, int max,
                                                             String errorPrefix, VehicleType type) {
        if (!root.has(key) || root.get(key).isJsonNull()) {
            return List.of();
        }
        JsonElement element = root.get(key);
        if (!element.isJsonArray()) {
            throw new IllegalArgumentException(errorPrefix + ": " + key + " must be an array");
        }
        JsonArray array = element.getAsJsonArray();
        if (array.size() > max) {
            throw new IllegalArgumentException(errorPrefix + ": at most " + max
                    + " emitters are allowed");
        }
        List<TrailEmitterConfig> trails = new ArrayList<>(array.size());
        for (JsonElement entry : array) {
            if (entry == null || !entry.isJsonObject()) {
                throw new IllegalArgumentException(
                        errorPrefix + ": each emitter must be an object");
            }
            JsonObject object = entry.getAsJsonObject();
            float x = readTrailNumber(object, "x", Float.NaN);
            float y = readTrailNumber(object, "y", Float.NaN);
            float z = readTrailNumber(object, "z", Float.NaN);
            if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) {
                throw new IllegalArgumentException(
                        errorPrefix + ": x, y and z must be finite numbers");
            }
            float minSpeed = readTrailNumber(object, "min_speed",
                    TrailEmitterConfig.defaultMinSpeed(type == VehicleType.AIR));
            if (minSpeed < 0f) {
                throw new IllegalArgumentException(
                        errorPrefix + ": min_speed must be >= 0");
            }
            int interval = readTrailInt(object, "interval", TrailEmitterConfig.DEFAULT_INTERVAL);
            int lifetime;
            if (object.has("lifetime")) {
                lifetime = readTrailInt(object, "lifetime", TrailEmitterConfig.DEFAULT_LIFETIME);
                if (lifetime < 0) {
                    throw new IllegalArgumentException(errorPrefix + ": lifetime must be >= 0");
                }
            } else if (object.has("length")) {
                int length = readTrailInt(object, "length", TrailEmitterConfig.DEFAULT_LIFETIME * 2);
                if (length < 0) {
                    throw new IllegalArgumentException(errorPrefix + ": length must be >= 0");
                }
                lifetime = Math.max(TrailEmitterConfig.MIN_LIFETIME,
                        Math.min(TrailEmitterConfig.MAX_LIFETIME, length / 2));
            } else {
                lifetime = TrailEmitterConfig.DEFAULT_LIFETIME;
            }
            float spread = readTrailNumber(object, "spread", TrailEmitterConfig.DEFAULT_SPREAD);
            if (spread < 0f) {
                throw new IllegalArgumentException(errorPrefix + ": spread must be >= 0");
            }
            trails.add(new TrailEmitterConfig(x, y, z, minSpeed, interval, lifetime, spread));
        }
        return List.copyOf(trails);
    }

    /**
     * Reads the optional {@code sound} block. Omitted fields inherit the {@code flight_profile}
     * default; an empty preset string disables that cue. Invalid presets/ranges reject the whole
     * pack before any snapshot swap.
     */
    static SoundConfig readSound(JsonObject root, String flightProfile, VehicleType type,
                                 UnknownKeys unknownKeys) {
        SoundConfig defaults = SoundConfig.defaultsFor(flightProfile, type);
        JsonElement element = root.get("sound");
        if (element == null || element.isJsonNull()) {
            return defaults;
        }
        if (!element.isJsonObject()) {
            throw new IllegalArgumentException("SOUND_INVALID: sound must be an object");
        }
        JsonObject object = element.getAsJsonObject();
        for (String key : object.keySet()) {
            if (!Set.of("engine", "engine_start", "volume", "pitch",
                    "loop_profile", "assets").contains(key)) {
                unknownKeys.add("sound." + key);
            }
        }
        String engine = readSoundPreset(object, "engine", defaults.engineSound());
        String engineStart = readSoundPreset(object, "engine_start", defaults.engineStartSound());
        float volume = readSoundNumber(object, "volume", defaults.volume(), 0f, 2f);
        float pitch = readSoundNumber(object, "pitch", defaults.pitch(), 0.25f, 2f);
        LoopSoundProfile loopProfile = readLoopProfile(object);
        List<SoundAssetBinding> assets = readSoundAssets(object);
        return new SoundConfig(engine, engineStart, volume, pitch, loopProfile, assets);
    }

    private static LoopSoundProfile readLoopProfile(JsonObject sound) {
        JsonElement element = sound.get("loop_profile");
        if (element == null || element.isJsonNull()) {
            return LoopSoundProfile.NONE;
        }
        JsonObject object = requireObject(element, "sound.loop_profile");
        try {
            JsonElement bandsElement = object.get("bands");
            List<RpmBand> bands = new ArrayList<>();
            if (bandsElement != null && !bandsElement.isJsonNull()) {
                JsonArray array = requireArray(bandsElement, "sound.loop_profile.bands");
                if (array.size() > LoopSoundProfile.MAX_BANDS) {
                    throw new IllegalArgumentException("too many bands: " + array.size());
                }
                for (int i = 0; i < array.size(); i++) {
                    bands.add(readRpmBand(requireObject(array.get(i),
                            "sound.loop_profile.bands[" + i + "]")));
                }
            }
            return new LoopSoundProfile(
                    optString(object, "start_key", ""),
                    optString(object, "stop_key", ""),
                    optString(object, "sputter_key", ""),
                    optString(object, "crank_key", ""),
                    optString(object, "crank_inside_key", ""),
                    bands,
                    optFloat(object, "distant_start", LoopSoundProfile.DEFAULT_DISTANT_START),
                    optFloat(object, "far_distant_start",
                            LoopSoundProfile.DEFAULT_FAR_DISTANT_START),
                    optFloat(object, "max_distance", LoopSoundProfile.DEFAULT_MAX_DISTANCE),
                    optFloat(object, "interior_mix", 1f),
                    optFloat(object, "exterior_mix", 1f),
                    optString(object, "rev", ""),
                    optFloat(object, "rev_volume", LoopSoundProfile.DEFAULT_REV_VOLUME),
                    optInt(object, "rev_cooldown_ticks",
                            LoopSoundProfile.DEFAULT_REV_COOLDOWN_TICKS));
        } catch (IllegalArgumentException exception) {
            throw soundInvalid(exception);
        }
    }

    private static RpmBand readRpmBand(JsonObject object) {
        return new RpmBand(
                firstString(object, "exterior", "exterior_key"),
                firstString(object, "interior", "interior_key"),
                firstString(object, "distant", "distant_key"),
                firstString(object, "far_distant", "far_distant_key"),
                optFloat(object, "center", RpmBand.DEFAULT_CENTER),
                optFloat(object, "width", RpmBand.DEFAULT_WIDTH),
                optFloat(object, "pitch_min", RpmBand.DEFAULT_PITCH_MIN),
                optFloat(object, "pitch_max", RpmBand.DEFAULT_PITCH_MAX),
                optFloat(object, "volume", RpmBand.DEFAULT_VOLUME));
    }

    private static List<SoundAssetBinding> readSoundAssets(JsonObject sound) {
        JsonElement element = sound.get("assets");
        if (element == null || element.isJsonNull()) {
            return List.of();
        }
        JsonArray array = requireArray(element, "sound.assets");
        if (array.size() > PackSecurity.MAX_SOUND_ASSETS) {
            throw new IllegalArgumentException("SOUND_INVALID: too many sound assets: "
                    + array.size() + " > " + PackSecurity.MAX_SOUND_ASSETS);
        }
        List<SoundAssetBinding> assets = new ArrayList<>(array.size());
        Set<String> keys = new LinkedHashSet<>();
        for (int i = 0; i < array.size(); i++) {
            JsonObject object = requireObject(array.get(i), "sound.assets[" + i + "]");
            try {
                SoundAssetBinding binding = new SoundAssetBinding(
                        requireString(object, "key"), requireString(object, "file"));
                if (!keys.add(binding.key())) {
                    throw new IllegalArgumentException("SOUND_INVALID: duplicate asset key: "
                            + binding.key());
                }
                assets.add(binding);
            } catch (IllegalArgumentException exception) {
                throw soundInvalid(exception);
            }
        }
        return List.copyOf(assets);
    }

    static ActuatorConfig readActuators(JsonObject root, UnknownKeys unknownKeys) {
        JsonElement element = root.get("actuators");
        if (element == null || element.isJsonNull()) {
            return ActuatorConfig.NONE;
        }
        JsonObject object = requireObject(element, "actuators");
        for (String key : object.keySet()) {
            if (!Set.of("doors", "lights", "landing_gear", "landingGear").contains(key)) {
                unknownKeys.add("actuators." + key);
            }
        }
        try {
            List<DoorConfig> doors = readDoors(object.get("doors"));
            LightsConfig lights = readLights(object.get("lights"));
            LandingGearConfig gear = readLandingGear(firstPresent(object,
                    "landing_gear", "landingGear"));
            for (DoorConfig door : doors) {
                if (!KNOWN_ANIMATION_VARIABLES.contains(door.variable())) {
                    throw new IllegalArgumentException("UNKNOWN_ANIMATION_VARIABLE: "
                            + door.variable());
                }
            }
            if (!KNOWN_ANIMATION_VARIABLES.contains(gear.gearVariable())
                    || !KNOWN_ANIMATION_VARIABLES.contains(gear.hatchVariable())) {
                throw new IllegalArgumentException("UNKNOWN_ANIMATION_VARIABLE: landing gear");
            }
            return new ActuatorConfig(doors, lights, gear);
        } catch (IllegalArgumentException exception) {
            throw actuatorInvalid(exception);
        }
    }

    private static List<DoorConfig> readDoors(JsonElement element) {
        if (element == null || element.isJsonNull()) {
            return List.of();
        }
        JsonArray array = requireArray(element, "actuators.doors");
        if (array.size() > PackSecurity.MAX_DOORS) {
            throw new IllegalArgumentException("too many doors: " + array.size() + " > "
                    + PackSecurity.MAX_DOORS);
        }
        List<DoorConfig> doors = new ArrayList<>(array.size());
        Set<String> ids = new LinkedHashSet<>();
        for (int i = 0; i < array.size(); i++) {
            JsonObject object = requireObject(array.get(i), "actuators.doors[" + i + "]");
            DoorConfig door = new DoorConfig(
                    requireString(object, "id"),
                    optString(object, "variable", ""),
                    optInt(object, "move_ticks", 0),
                    optFloat(object, "reach", DoorConfig.DEFAULT_REACH),
                    readDoorHitbox(firstPresent(object, "closed_hitbox", "closedHitbox")),
                    readDoorHitbox(firstPresent(object, "open_hitbox", "openHitbox")),
                    optBool(object, "auto_close_on_mount", false),
                    optBool(object, "auto_close_on_engine_start", true),
                    optString(object, "open_sound", ""),
                    optString(object, "close_sound", ""));
            if (!ids.add(door.id())) {
                throw new IllegalArgumentException("duplicate door id: " + door.id());
            }
            doors.add(door);
        }
        return List.copyOf(doors);
    }

    private static DoorHitbox readDoorHitbox(JsonElement element) {
        if (element == null || element.isJsonNull()) {
            return DoorHitbox.DEFAULT;
        }
        JsonObject object = requireObject(element, "door hitbox");
        float[] center = readTriplet(object.get("center"), 0f, 0f, 0f);
        float[] half = readTriplet(object.get("half"), 0.5f, 0.5f, 0.5f);
        center[0] = optFloat(object, "center_x", center[0]);
        center[1] = optFloat(object, "center_y", center[1]);
        center[2] = optFloat(object, "center_z", center[2]);
        half[0] = optFloat(object, "half_x", half[0]);
        half[1] = optFloat(object, "half_y", half[1]);
        half[2] = optFloat(object, "half_z", half[2]);
        return DoorHitbox.of(center, half);
    }

    private static LightsConfig readLights(JsonElement element) {
        if (element == null || element.isJsonNull()) {
            return LightsConfig.disabled();
        }
        JsonObject object = requireObject(element, "actuators.lights");
        return new LightsConfig(
                optBool(object, "enabled", false),
                optBool(object, "default_on", false),
                optString(object, "definition_file", ""),
                optFloat(object, "lod_distance", LightsConfig.DEFAULT_LOD_DISTANCE));
    }

    private static LandingGearConfig readLandingGear(JsonElement element) {
        if (element == null || element.isJsonNull()) {
            return LandingGearConfig.disabled();
        }
        JsonObject object = requireObject(element, "actuators.landing_gear");
        return new LandingGearConfig(
                optBool(object, "enabled", false),
                optBool(object, "deployed_by_default", true),
                optString(object, "gear_variable", ""),
                optString(object, "hatch_variable", ""),
                optInt(object, "move_ticks", 0));
    }

    static RenderConfig readRender(JsonObject root, UnknownKeys unknownKeys) {
        JsonElement element = root.get("render");
        if (element == null || element.isJsonNull()) {
            return RenderConfig.DEFAULT;
        }
        JsonObject object = requireObject(element, "render");
        for (String key : object.keySet()) {
            if (!Set.of("translucent_parts", "translucentParts", "propeller_blurs",
                    "propellerBlurs").contains(key)) {
                unknownKeys.add("render." + key);
            }
        }
        try {
            List<String> translucent = readStringArray(firstPresent(object,
                    "translucent_parts", "translucentParts"), PackSecurity.MAX_TRANSLUCENT_PARTS,
                    "render.translucent_parts");
            List<PropellerBlurConfig> blurs = new ArrayList<>();
            JsonElement blursElement = firstPresent(object, "propeller_blurs", "propellerBlurs");
            if (blursElement != null && !blursElement.isJsonNull()) {
                JsonArray array = requireArray(blursElement, "render.propeller_blurs");
                if (array.size() > PackSecurity.MAX_PROPELLER_BLURS) {
                    throw new IllegalArgumentException("too many propeller blurs: " + array.size());
                }
                for (int i = 0; i < array.size(); i++) {
                    JsonObject blur = requireObject(array.get(i), "render.propeller_blurs[" + i + "]");
                    blurs.add(new PropellerBlurConfig(
                            requireString(blur, "blade_bone"),
                            requireString(blur, "blur_bone"),
                            optFloat(blur, "blur_start", PropellerBlurConfig.DEFAULT_BLUR_START),
                            optFloat(blur, "blur_full", PropellerBlurConfig.DEFAULT_BLUR_FULL)));
                }
            }
            return new RenderConfig(translucent, blurs);
        } catch (IllegalArgumentException exception) {
            throw renderInvalid(exception);
        }
    }

    private static String readSoundPreset(JsonObject object, String key, String fallback) {
        JsonElement element = object.get(key);
        if (element == null || element.isJsonNull()) {
            return fallback;
        }
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException("SOUND_INVALID: " + key + " must be a preset string");
        }
        String value = element.getAsString().trim();
        if (value.isEmpty()) {
            return "";
        }
        if (!SoundConfig.isAllowedPreset(value)) {
            throw new IllegalArgumentException("SOUND_INVALID: " + key
                    + " must be one of " + SoundConfig.PRESETS + " or empty, got: " + value);
        }
        return value;
    }

    private static IllegalArgumentException soundInvalid(IllegalArgumentException cause) {
        if (cause.getMessage() != null && cause.getMessage().startsWith("SOUND_INVALID:")) {
            return cause;
        }
        return new IllegalArgumentException("SOUND_INVALID: " + cause.getMessage(), cause);
    }

    private static IllegalArgumentException actuatorInvalid(IllegalArgumentException cause) {
        String message = cause.getMessage() == null ? "" : cause.getMessage();
        if (message.startsWith("ACTUATORS_INVALID:")) {
            return cause;
        }
        return new IllegalArgumentException("ACTUATORS_INVALID: " + message, cause);
    }

    private static IllegalArgumentException renderInvalid(IllegalArgumentException cause) {
        String message = cause.getMessage() == null ? "" : cause.getMessage();
        if (message.startsWith("RENDER_INVALID:")) {
            return cause;
        }
        return new IllegalArgumentException("RENDER_INVALID: " + message, cause);
    }
}