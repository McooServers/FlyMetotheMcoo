package dev.flymetothemcoo.adapter262.definition;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import dev.flymetothemcoo.core.MaterialRequirement;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.actuator.ActuatorConfig;
import dev.flymetothemcoo.core.ia.AfterburnerConfig;
import dev.flymetothemcoo.core.ia.FlightSimulatorConfig;
import dev.flymetothemcoo.core.ia.SeatCameraConfig;
import dev.flymetothemcoo.core.ia.SoundConfig;
import dev.flymetothemcoo.core.ia.TrailEmitterConfig;
import dev.flymetothemcoo.core.ia.VehicleProperties;
import dev.flymetothemcoo.core.pack.JsoncStripper;
import dev.flymetothemcoo.core.pack.PackSecurity;
import dev.flymetothemcoo.core.physics.AirPhysicsSolver;
import dev.flymetothemcoo.core.physics.FixedWingAeroConfig;
import dev.flymetothemcoo.core.physics.GroundPhysicsConfig;
import dev.flymetothemcoo.core.physics.GroundTuningBounds;
import dev.flymetothemcoo.core.render.RenderConfig;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;

import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.logDeprecated;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.optInt;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.optString;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.readNonNegativeFloat;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.requireObject;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.requireString;

/**
 * Parses {@code vehicle.json(c)} for schema v1/v2/v3/v4, including in-memory v1/v2 to v3 migration.
 * Pure JSONC/validation rules come from {@code VEHICLE_PACK_SPEC.md} §4 and §4.9.
 */
public final class DefinitionLoader {
    private static final Set<String> KNOWN_ROOT_KEYS = Set.of(
            "schema_version", "id", "type", "flight_profile", "display", "model", "animation",
            "proxy", "hitbox", "bounding_boxes", "boundingBoxes", "passengerPositions", "seats",
            "camera", "properties", "physics", "ground", "altitude", "afterburner",
            "flight_simulator", "trails", "smoke_emitters", "sound", "actuators", "render",
            "inventorySlots",
            "weaponMounts", "upgrades",
            "research", "craft", "repair", "fuel_system", "limits", "allowed_dimensions",
            "collision", "collision_box", "author", "license", "destroy_confirm_seconds",
            "time_seconds",
            "queue_size", "tuning", "appearance_presets");
    private static final Set<String> KNOWN_DISPLAY_KEYS = Set.of(
            "name", "name_key", "description", "description_key", "performance_summary");

    private DefinitionLoader() {
    }

    static VehicleDefinition parse(Path json, Logger logger) throws IOException {
        String content = Files.readString(json, StandardCharsets.UTF_8);
        JsonObject root = JsonParser.parseString(JsoncStripper.strip(content)).getAsJsonObject();
        return parseJsonObject(root, json.toString(), false, logger);
    }

    static VehicleDefinition parseJsonObject(JsonObject root, String sourceLabel, boolean strictPackMode,
                                             Logger logger) {
        ParseOptions options = new ParseOptions(strictPackMode, strictPackMode, null, null,
                true, Map.of(), "", "");
        return parseDefinition(root, sourceLabel, options, logger).definition();
    }

    /**
     * Parses a definition that came from a {@code .zip} pack. For {@code pack_format=1} the manifest
     * supplies the expected namespace/type and the authoritative author/license; legacy
     * {@code pack_format=0} archives keep the PoC rules and may use the internal namespace.
     */
    static VehicleDefinition parsePackDefinition(JsonObject root, String sourceLabel,
                                                 PackManifestInfo manifestInfo,
                                                 Map<String, Map<String, String>> lang,
                                                 Logger logger) {
        return parsePackDefinitionWithWarnings(root, sourceLabel, manifestInfo, lang, logger)
                .definition();
    }

    static PackParseResult parsePackDefinitionWithWarnings(JsonObject root, String sourceLabel,
                                                           PackManifestInfo manifestInfo,
                                                           Map<String, Map<String, String>> lang,
                                                           Logger logger) {
        ParseOptions options = new ParseOptions(true, manifestInfo.legacy(),
                manifestInfo.packId(), manifestInfo.vehicleType(), manifestInfo.legacy(),
                lang, manifestInfo.author(), manifestInfo.license());
        return parseDefinition(root, sourceLabel, options, logger);
    }

    /** Pack parse output: the definition plus non-fatal preset warnings for reload feedback. */
    record PackParseResult(VehicleDefinition definition, List<String> warnings) {
        PackParseResult {
            warnings = warnings == null ? List.of() : List.copyOf(warnings);
        }
    }

    record PackManifestInfo(boolean legacy, String packId, VehicleType vehicleType,
                            String author, String license) {
    }

    private record ParseOptions(boolean strictPack, boolean requireAuthorLicense,
                                String expectedPackId, VehicleType expectedType,
                                boolean allowPlatformNamespace,
                                Map<String, Map<String, String>> lang,
                                String fallbackAuthor, String fallbackLicense) {
    }

    private static PackParseResult parseDefinition(JsonObject root, String sourceLabel,
                                                   ParseOptions options, Logger logger) {
        DefinitionJsonSupport.UnknownKeys unknownKeys = new DefinitionJsonSupport.UnknownKeys();
        int schema = optInt(root, "schema_version", 1);
        boolean v3 = schema >= FlyMeToTheMcoo.MODERN_SCHEMA_VERSION;
        if (schema > FlyMeToTheMcoo.SCHEMA_VERSION) {
            throw new IllegalArgumentException("SCHEMA_UNSUPPORTED: " + schema
                    + " supported=" + FlyMeToTheMcoo.SCHEMA_VERSION);
        }
        if (schema < FlyMeToTheMcoo.MODERN_SCHEMA_VERSION) {
            logger.warn("event=pack.migrate source={} from={} to={}", sourceLabel, schema,
                    FlyMeToTheMcoo.MODERN_SCHEMA_VERSION);
        }
        if (root.has("time_seconds") || root.has("queue_size")) {
            if (v3) {
                throw new IllegalArgumentException("DEPRECATED_SCHEDULING_FIELD");
            }
            for (String field : new String[] {"time_seconds", "queue_size"}) {
                if (root.has(field)) {
                    logger.warn("event=vehicle.deprecated_field source={} field={}", sourceLabel, field);
                }
            }
        }

        String id = requireString(root, "id");
        if (options.strictPack()) {
            PackSecurity.validateDefinitionId(id, options.expectedPackId(), options.allowPlatformNamespace());
        }
        String author = optString(root, "author", options.fallbackAuthor());
        String license = optString(root, "license", options.fallbackLicense());
        if (options.requireAuthorLicense()) {
            if (author.isBlank()) {
                throw new IllegalArgumentException("MANIFEST_INVALID: missing required pack field: author");
            }
            if (license.isBlank()) {
                throw new IllegalArgumentException("MANIFEST_INVALID: missing required pack field: license");
            }
        }

        String rawType = optString(root, "type", options.expectedType() == null
                ? "AIR" : options.expectedType().name());
        if (options.strictPack() && !"AIR".equalsIgnoreCase(rawType)
                && !"GROUND".equalsIgnoreCase(rawType)) {
            throw new IllegalArgumentException("VEHICLE_TYPE_INVALID: " + rawType);
        }
        VehicleType type = VehicleType.fromString(rawType);
        if (options.expectedType() != null && type != options.expectedType()) {
            throw new IllegalArgumentException("VEHICLE_TYPE_MISMATCH: manifest="
                    + options.expectedType() + " definition=" + type);
        }
        if (options.strictPack() && !root.has("type")) {
            throw new IllegalArgumentException("MANIFEST_INVALID: missing required pack field: type");
        }

        Map<String, String> performanceSummary = new LinkedHashMap<>();
        String displayName = id;
        String description = "";
        if (root.has("display")) {
            JsonObject display = requireObject(root, "display", "display");
            for (String key : display.keySet()) {
                if (!KNOWN_DISPLAY_KEYS.contains(key)) {
                    unknownKeys.add("display." + key);
                }
            }
            String name = optString(display, "name", "");
            String nameKey = optString(display, "name_key", "");
            if (!nameKey.isEmpty() && !nameKey.matches("^[a-z0-9_.-]+$")) {
                throw new IllegalArgumentException("DISPLAY_INVALID: name_key must match ^[a-z0-9_.-]+$");
            }
            // displayName must always stay a human-readable fallback: never leak a raw i18n key.
            if (!name.isEmpty()) {
                displayName = name;
            }
            if (!nameKey.isEmpty()) {
                performanceSummary.put(VehicleDefinition.NAME_KEY_SUMMARY, nameKey);
            }
            description = optString(display, "description", "");
            String descriptionKey = optString(display, "description_key", "");
            if (!descriptionKey.isEmpty() && !descriptionKey.matches("^[a-z0-9_.-]+$")) {
                throw new IllegalArgumentException("DISPLAY_INVALID: description_key must match ^[a-z0-9_.-]+$");
            }
            if (description.length() > 512) {
                throw new IllegalArgumentException("DISPLAY_INVALID: description exceeds 512 characters");
            }
            // The client resolves lang keys through ClientPackLangOverlay. Keep the raw
            // description untouched for the pack schema/test contract and carry the key in the
            // performance summary map so VehicleService can prefer it in DefView.
            if (!descriptionKey.isEmpty()) {
                performanceSummary.put(VehicleDefinition.DESCRIPTION_KEY_SUMMARY, descriptionKey);
            }
            if (display.has("performance_summary") && display.get("performance_summary").isJsonObject()) {
                JsonObject summary = display.getAsJsonObject("performance_summary");
                for (Map.Entry<String, JsonElement> entry : summary.entrySet()) {
                    if (entry.getValue().isJsonPrimitive()
                            && entry.getValue().getAsJsonPrimitive().isString()) {
                        performanceSummary.put(entry.getKey(), entry.getValue().getAsString());
                    } else {
                        logger.warn("event=vehicle.compat_field_invalid source={} field=performance_summary.{}",
                                sourceLabel, entry.getKey());
                    }
                }
            }
        }

        String flightProfile = PhysicsSectionReader.readFlightProfile(
                root, type, v3, options.strictPack(), sourceLabel, logger);

        ModelProxyCameraReader.ModelReadResult modelResult = ModelProxyCameraReader.readModel(
                root, v3, options.strictPack(), sourceLabel, logger);
        VehicleProperties properties = PhysicsSectionReader.readProperties(
                root, schema, sourceLabel, unknownKeys, logger);
        properties = PhysicsSectionReader.readRunwayProperties(root, type, flightProfile, properties);
        double maxAltitudeY = PhysicsSectionReader.readAltitude(root, sourceLabel, logger);
        AfterburnerConfig afterburner = PhysicsSectionReader.readAfterburner(root);
        FlightSimulatorConfig flightSimulator = PhysicsSectionReader.readFlightSimulator(root, type);

        JsonObject proxy = root.has("proxy") ? requireObject(root, "proxy", "proxy") : new JsonObject();
        ModelProxyCameraReader.ProxyReadResult proxyResult = ModelProxyCameraReader.readProxy(
                proxy, type, v3, options.strictPack(), sourceLabel, logger);

        ModelProxyCameraReader.BoundingBoxReadResult bounding = ModelProxyCameraReader.readBoundingBoxes(
                root, type, sourceLabel);
        dev.flymetothemcoo.core.physics.VehicleCollisionBox collisionBox =
                ModelProxyCameraReader.readCollisionBox(root, sourceLabel);
        SeatCameraConfig seatCamera = ModelProxyCameraReader.readSeatCamera(
                root, type, bounding.hitbox(), v3, sourceLabel, logger);

        int researchLevels = EconomySectionReader.readResearch(root, options.strictPack());
        List<MaterialRequirement> craftMaterials = EconomySectionReader.readMaterials(root, "craft", v3,
                options.strictPack(), sourceLabel, logger);
        EconomySectionReader.RepairReadResult repair = EconomySectionReader.readRepair(
                root, schema, options.strictPack(), sourceLabel, logger);

        EconomySectionReader.FuelReadResult fuel = EconomySectionReader.readFuel(
                root, v3, options.strictPack(), sourceLabel, logger);
        List<TrailEmitterConfig> trails = MediaActuatorSectionReader.readTrails(root, type);
        List<TrailEmitterConfig> smokeEmitters = MediaActuatorSectionReader.readSmokeEmitters(root);
        SoundConfig sound = MediaActuatorSectionReader.readSound(root, flightProfile, type, unknownKeys);
        ActuatorConfig actuators = MediaActuatorSectionReader.readActuators(root, unknownKeys);
        RenderConfig render = MediaActuatorSectionReader.readRender(root, unknownKeys);
        float engineReactionSpeed = PhysicsSectionReader.readEngineReactionSpeed(root);
        GroundPhysicsConfig groundPhysics = GroundSectionReader.read(root, type, unknownKeys);
        GroundTuningBounds airTuningBounds = PhysicsSectionReader.readAirTuningBounds(
                root, flightProfile, unknownKeys);

        int maxOwned = 1;
        float maxHealth = 100f;
        float minDurability = 1f;
        List<String> allowedDimensions = null;
        float collisionSafeSpeed = VehicleDefinition.DEFAULT_COLLISION_SAFE_SPEED;
        float collisionDamageScale = VehicleDefinition.DEFAULT_COLLISION_DAMAGE_SCALE;
        JsonObject limits = null;
        if (root.has("limits")) {
            limits = requireObject(root, "limits", "limits");
            if (limits.has("stall_speed")) {
                float stall = PhysicsSectionReader.readStallSpeed(limits, type, flightProfile);
                properties = properties.withOverrides(Map.of("stallSpeed", stall));
            }
            PhysicsSectionReader.LimitsReadResult limitsResult =
                    PhysicsSectionReader.readLimits(limits, maxHealth, minDurability, maxOwned,
                            sourceLabel, logger);
            maxHealth = limitsResult.maxHealth();
            minDurability = limitsResult.minDurability();
            maxOwned = limitsResult.maxOwned();
            allowedDimensions = limitsResult.allowedDimensions();
        }
        JsonObject collision = null;
        if (root.has("collision")) {
            JsonElement collisionElement = root.get("collision");
            if (collisionElement == null || !collisionElement.isJsonObject()) {
                throw new IllegalArgumentException("LIMITS_INVALID: collision must be an object");
            }
            collision = collisionElement.getAsJsonObject();
        }
        if (limits != null && limits.has("collision_safe_speed")) {
            collisionSafeSpeed = readNonNegativeFloat(limits.get("collision_safe_speed"),
                    "limits.collision_safe_speed");
        } else if (collision != null && collision.has("safe_speed")) {
            collisionSafeSpeed = readNonNegativeFloat(collision.get("safe_speed"),
                    "collision.safe_speed");
        }
        if (limits != null && limits.has("collision_damage_scale")) {
            collisionDamageScale = readNonNegativeFloat(limits.get("collision_damage_scale"),
                    "limits.collision_damage_scale");
        } else if (collision != null && collision.has("damage_scale")) {
            collisionDamageScale = readNonNegativeFloat(collision.get("damage_scale"),
                    "collision.damage_scale");
        }
        if (allowedDimensions == null && root.has("allowed_dimensions")
                && !root.get("allowed_dimensions").isJsonNull()) {
            allowedDimensions = PhysicsSectionReader.readAllowedDimensions(
                    root.get("allowed_dimensions"));
        }
        if (allowedDimensions == null) {
            allowedDimensions = VehicleDefinition.DEFAULT_ALLOWED_DIMENSIONS;
        }
        // Read after limits so a declared limits.stall_speed can seed the inferred aero config.
        FixedWingAeroConfig aero = PhysicsSectionReader.readFixedWingAero(
                root, type, flightProfile, properties, unknownKeys);
        if (root.has("destroy_confirm_seconds")) {
            // D9 removed the destroy countdown: accepted for legacy packs and ignored.
            logDeprecated(sourceLabel, "destroy_confirm_seconds", logger);
        }
        if (v3 && repair.healthPerBatch() <= 0f) {
            throw new IllegalArgumentException("REPAIR_INVALID: health_per_batch must be > 0");
        }

        ModelProxyCameraReader.validateAnimationVariables(root, v3);

        ModelProxyCameraReader.validateCompatibilityArrays(root, sourceLabel, logger);

        for (String key : root.keySet()) {
            if (!KNOWN_ROOT_KEYS.contains(key)) {
                unknownKeys.add(key);
            }
        }
        unknownKeys.flush(sourceLabel, logger);

        String packId = options.expectedPackId();
        if (packId == null || packId.isBlank()) {
            int colon = id.indexOf(':');
            packId = colon > 0 ? id.substring(0, colon) : "";
        }
        PackPresetParser.Result presets = PackPresetParser.parse(root, type, groundPhysics,
                airTuningBounds, flightProfile, sourceLabel, logger);
        VehicleDefinition definition = new VehicleDefinition(id, type, displayName,
                modelResult.modelFile(), modelResult.textureFile(),
                properties, fuel.enabled(), fuel.capacity(), fuel.consumption(), researchLevels,
                craftMaterials, repair.materials(), maxHealth, minDurability, maxAltitudeY, maxOwned,
                proxyResult.entity(), proxyResult.baby(), proxyResult.glowColor(),
                bounding.hitbox(), bounding.boxes(), seatCamera, author, license, fuel.acceptedFuels(),
                packId, description, performanceSummary, flightProfile, afterburner, flightSimulator,
                modelResult.modelConfig(), fuel.entries(), options.lang(), repair.healthPerBatch(),
                fuel.blocksPerFuel(), allowedDimensions, collisionSafeSpeed, collisionDamageScale,
                trails, sound, actuators, render, engineReactionSpeed, groundPhysics,
                airTuningBounds, smokeEmitters, presets.tuningPresets(), presets.appearancePresets(),
                collisionBox, aero);
        return new PackParseResult(definition, presets.warnings());
    }
}