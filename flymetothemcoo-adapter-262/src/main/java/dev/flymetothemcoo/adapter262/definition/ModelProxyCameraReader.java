package dev.flymetothemcoo.adapter262.definition;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.ia.BoundingBoxDescriptor;
import dev.flymetothemcoo.core.ia.ModelConfig;
import dev.flymetothemcoo.core.ia.SeatCameraConfig;
import dev.flymetothemcoo.core.pack.PackSecurity;
import dev.flymetothemcoo.core.physics.VehicleCollisionBox;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;

import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.KNOWN_ANIMATION_VARIABLES;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.logDeprecated;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.numberAt;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.optBool;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.optFloat;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.optInt;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.optString;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.requireObject;

/** Reads {@code model}, {@code proxy}, bounding boxes, seat/camera layout and animation variables. */
final class ModelProxyCameraReader {
    private ModelProxyCameraReader() {
    }

    record ModelReadResult(String modelFile, String textureFile, ModelConfig modelConfig) {
    }

    static ModelReadResult readModel(JsonObject root, boolean v3, boolean strictPack,
                                     String sourceLabel, Logger logger) {
        String modelFile = "";
        String textureFile = "";
        List<ModelConfig.ModelTexture> textures = new ArrayList<>();
        float scale = 1.0f;
        float lodDistance = 48.0f;
        float previewScale = 1.0f;
        ModelConfig.PreviewOffset previewOffset = ModelConfig.PreviewOffset.ZERO;
        float yawOffset = 0.0f;
        ModelConfig.OriginOffset originOffset = ModelConfig.OriginOffset.ZERO;

        if (root.has("model")) {
            JsonObject model = requireObject(root, "model", "model");
            modelFile = optString(model, "file", "");
            String legacyTexture = optString(model, "texture", "");
            if (!legacyTexture.isEmpty()) {
                logDeprecated(sourceLabel, "model.texture", logger);
                textures.add(new ModelConfig.ModelTexture(legacyTexture, legacyTexture));
            }
            if (model.has("textures") && model.get("textures").isJsonArray()) {
                JsonArray array = model.getAsJsonArray("textures");
                for (JsonElement element : array) {
                    JsonObject texture = requireObject(element, "model.textures[]");
                    String name = optString(texture, "name", "");
                    String file = optString(texture, "file", "");
                    if (file.isBlank()) {
                        throw new IllegalArgumentException("MODEL_INVALID: model.textures[] requires file");
                    }
                    textures.add(new ModelConfig.ModelTexture(name, file));
                }
            } else if (model.has("textures") && model.get("textures").isJsonObject()) {
                JsonObject object = model.getAsJsonObject("textures");
                for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
                    if (!entry.getValue().isJsonPrimitive()
                            || !entry.getValue().getAsJsonPrimitive().isString()) {
                        throw new IllegalArgumentException("MODEL_INVALID: model.textures values must be strings");
                    }
                    textures.add(new ModelConfig.ModelTexture(entry.getKey(), entry.getValue().getAsString()));
                }
            }
            scale = optFloat(model, "scale", scale);
            lodDistance = optFloat(model, "lod_distance", lodDistance);
            previewScale = optFloat(model, "preview_scale", previewScale);
            if (model.has("lod")) {
                logDeprecated(sourceLabel, "model.lod", logger);
            }
            if (model.has("preview_offset") && model.get("preview_offset").isJsonArray()) {
                JsonArray offset = model.getAsJsonArray("preview_offset");
                if (offset.size() == 3) {
                    previewOffset = new ModelConfig.PreviewOffset(
                            numberAt(offset, 0, 0f), numberAt(offset, 1, 0f), numberAt(offset, 2, 0f));
                }
            }
            yawOffset = readYawOffset(model);
            originOffset = readOriginOffset(model);
        }
        String animationName = "";
        float animationSpeed = 1.0f;
        if (root.has("animation") && root.get("animation").isJsonObject()) {
            JsonObject animation = root.getAsJsonObject("animation");
            animationName = optString(animation, "name", "").trim();
            if (animationName.length() > ModelConfig.MAX_ANIMATION_NAME_LENGTH) {
                throw new IllegalArgumentException("ANIMATION_INVALID: animation.name exceeds "
                        + ModelConfig.MAX_ANIMATION_NAME_LENGTH + " characters");
            }
            animationSpeed = DefinitionJsonSupport.finiteFloat(
                    animation, "speed", 1.0f, true, "ANIMATION_INVALID");
            if (animationSpeed < ModelConfig.MIN_ANIMATION_SPEED
                    || animationSpeed > ModelConfig.MAX_ANIMATION_SPEED) {
                throw new IllegalArgumentException("ANIMATION_INVALID: animation.speed must be within ["
                        + ModelConfig.MIN_ANIMATION_SPEED + ", " + ModelConfig.MAX_ANIMATION_SPEED + "]");
            }
        }
        if (strictPack && modelFile.isBlank()) {
            throw new IllegalArgumentException("MANIFEST_INVALID: missing required pack field: model.file");
        }
        if (!modelFile.isBlank()) {
            String safe = PackSecurity.sanitizeFlatFileName(modelFile);
            if (!safe.endsWith(".bbmodel")) {
                throw new IllegalArgumentException("MODEL_INVALID: model.file must end with .bbmodel");
            }
            modelFile = safe;
        }
        Set<String> seenTextures = new LinkedHashSet<>();
        List<ModelConfig.ModelTexture> normalizedTextures = new ArrayList<>();
        for (ModelConfig.ModelTexture texture : textures) {
            String safe = PackSecurity.sanitizeFlatFileName(texture.file());
            if (!safe.endsWith(".png")) {
                throw new IllegalArgumentException("MODEL_INVALID: texture file must end with .png");
            }
            if (seenTextures.add(safe)) {
                normalizedTextures.add(new ModelConfig.ModelTexture(texture.name(), safe));
            }
        }
        textures = normalizedTextures;
        if (!textures.isEmpty()) {
            textureFile = textures.get(0).file();
        }
        ModelConfig config = new ModelConfig(modelFile, textures, scale, lodDistance, previewScale,
                previewOffset, yawOffset, originOffset, animationName, animationSpeed);
        return new ModelReadResult(modelFile, textureFile, config);
    }

    private static float readYawOffset(JsonObject model) {
        if (!model.has("yaw_offset") || model.get("yaw_offset").isJsonNull()) {
            return 0.0f;
        }
        float value = DefinitionJsonSupport.finiteFloat(
                model, "yaw_offset", 0.0f, true, "MODEL_INVALID");
        if (Math.abs(value) > ModelConfig.MAX_YAW_OFFSET) {
            throw new IllegalArgumentException("MODEL_INVALID: model.yaw_offset must be within [-"
                    + (int) ModelConfig.MAX_YAW_OFFSET + ", " + (int) ModelConfig.MAX_YAW_OFFSET + "]");
        }
        return value;
    }

    private static ModelConfig.OriginOffset readOriginOffset(JsonObject model) {
        if (!model.has("origin_offset") || model.get("origin_offset").isJsonNull()) {
            return ModelConfig.OriginOffset.ZERO;
        }
        JsonElement element = model.get("origin_offset");
        if (!element.isJsonArray() || element.getAsJsonArray().size() != 3) {
            throw new IllegalArgumentException("MODEL_INVALID: model.origin_offset must be [x, y, z]");
        }
        JsonArray array = element.getAsJsonArray();
        float[] values = new float[3];
        for (int i = 0; i < 3; i++) {
            JsonElement entry = array.get(i);
            if (!entry.isJsonPrimitive() || !((JsonPrimitive) entry).isNumber()) {
                throw new IllegalArgumentException("MODEL_INVALID: model.origin_offset values must be numbers");
            }
            float value = entry.getAsFloat();
            if (!Float.isFinite(value) || Math.abs(value) > ModelConfig.MAX_ORIGIN_OFFSET) {
                throw new IllegalArgumentException("MODEL_INVALID: model.origin_offset must be finite within [-"
                        + (int) ModelConfig.MAX_ORIGIN_OFFSET + ", " + (int) ModelConfig.MAX_ORIGIN_OFFSET + "]");
            }
            values[i] = value;
        }
        return new ModelConfig.OriginOffset(values[0], values[1], values[2]);
    }

    record ProxyReadResult(String entity, boolean baby, String glowColor) {
    }

    static ProxyReadResult readProxy(JsonObject proxy, VehicleType type, boolean v3,
                                     boolean strictPack, String sourceLabel, Logger logger) {
        String expectedEntity = type == VehicleType.AIR
                ? "minecraft:happy_ghast" : "minecraft:minecart";
        String entity = optString(proxy, "entity", expectedEntity);
        if (!entity.equals(expectedEntity)) {
            if (v3 || strictPack) {
                throw new IllegalArgumentException("PROXY_ENTITY_INVALID: " + entity);
            }
            logger.warn("event=vehicle.compat_field_invalid source={} field=proxy.entity value={}",
                    sourceLabel, entity);
            entity = expectedEntity;
        }
        boolean baby = optBool(proxy, "baby", type == VehicleType.AIR);
        if (type == VehicleType.AIR && v3 && !baby) {
            throw new IllegalArgumentException("PROXY_BABY_REQUIRED");
        }
        String glowColor = optString(proxy, "glow_color", type == VehicleType.AIR ? "red" : "yellow");
        if (!"red".equals(glowColor) && !"yellow".equals(glowColor)) {
            throw new IllegalArgumentException("PROXY_GLOW_INVALID: " + glowColor);
        }
        int maxPassengers = optInt(proxy, "max_passengers", 1);
        if (maxPassengers > 1) {
            logger.warn("event=vehicle.proxy_clamped source={} field=proxy.max_passengers value={}",
                    sourceLabel, maxPassengers);
        }
        boolean ownerOnly = optBool(proxy, "owner_only", true);
        if (v3 && !ownerOnly) {
            throw new IllegalArgumentException("PROXY_OWNER_ONLY_REQUIRED");
        }
        return new ProxyReadResult(entity, baby, glowColor);
    }

    record BoundingBoxReadResult(List<BoundingBoxDescriptor> boxes,
                                 BoundingBoxDescriptor.UnifiedHitbox hitbox) {
    }

    /**
     * Reads the optional {@code collision_box} override. Returning {@code null} means the server
     * derives the envelope from the pack's {@code .bbmodel}; an authored block always wins.
     */
    static VehicleCollisionBox readCollisionBox(JsonObject root, String sourceLabel) {
        if (!root.has("collision_box") || root.get("collision_box").isJsonNull()) {
            return null;
        }
        JsonObject box = requireObject(root, "collision_box", "collision_box");
        float width = optFloat(box, "width", 0f);
        float height = optFloat(box, "height", 0f);
        float length = optFloat(box, "length", 0f);
        if (!Float.isFinite(width) || !Float.isFinite(height) || !Float.isFinite(length)
                || width <= 0f || height <= 0f || length <= 0f
                || width > PackSecurity.MAX_BBMODEL_COORDINATE
                || height > PackSecurity.MAX_BBMODEL_COORDINATE
                || length > PackSecurity.MAX_BBMODEL_COORDINATE) {
            throw new IllegalArgumentException("COLLISION_BOX_INVALID: " + sourceLabel);
        }
        float offsetX = 0f;
        float offsetY = height * 0.5f;
        float offsetZ = 0f;
        JsonElement offset = box.get("offset");
        if (offset != null && !offset.isJsonNull()) {
            if (offset.isJsonArray()) {
                JsonArray values = offset.getAsJsonArray();
                if (values.size() != 3) {
                    throw new IllegalArgumentException(
                            "COLLISION_BOX_INVALID: offset array needs 3 values");
                }
                offsetX = numberAt(values, 0, 0f);
                offsetY = numberAt(values, 1, height * 0.5f);
                offsetZ = numberAt(values, 2, 0f);
            } else if (offset.isJsonObject()) {
                JsonObject object = offset.getAsJsonObject();
                offsetX = optFloat(object, "x", 0f);
                offsetY = optFloat(object, "y", height * 0.5f);
                offsetZ = optFloat(object, "z", 0f);
            } else {
                throw new IllegalArgumentException(
                        "COLLISION_BOX_INVALID: offset must be an array or object");
            }
            if (!Float.isFinite(offsetX) || !Float.isFinite(offsetY)
                    || !Float.isFinite(offsetZ)) {
                throw new IllegalArgumentException("COLLISION_BOX_INVALID: " + sourceLabel);
            }
        }
        return new VehicleCollisionBox(offsetX, offsetY, offsetZ,
                width * 0.5f, height * 0.5f, length * 0.5f);
    }

    static BoundingBoxReadResult readBoundingBoxes(JsonObject root, VehicleType type,
                                                   String sourceLabel) {
        String key = root.has("boundingBoxes") ? "boundingBoxes"
                : (root.has("bounding_boxes") ? "bounding_boxes" : null);
        List<BoundingBoxDescriptor> boxes = new ArrayList<>();
        if (key != null && root.get(key).isJsonArray()) {
            JsonArray array = root.getAsJsonArray(key);
            if (array.size() > 64) {
                throw new IllegalArgumentException("BOUNDING_BOXES_TOO_MANY: " + array.size());
            }
            for (JsonElement element : array) {
                JsonObject box = requireObject(element, "boundingBoxes[]");
                float width = optFloat(box, "width", 1.0f);
                float height = optFloat(box, "height", 1.0f);
                float x = optFloat(box, "x", 0.0f);
                float y = optFloat(box, "y", 0.0f);
                float z = optFloat(box, "z", 0.0f);
                if (!Float.isFinite(width) || !Float.isFinite(height) || width <= 0f || height <= 0f
                        || Math.abs(x) > PackSecurity.MAX_BBMODEL_COORDINATE
                        || Math.abs(y) > PackSecurity.MAX_BBMODEL_COORDINATE
                        || Math.abs(z) > PackSecurity.MAX_BBMODEL_COORDINATE) {
                    throw new IllegalArgumentException("BOUNDING_BOX_INVALID: " + sourceLabel);
                }
                boxes.add(new BoundingBoxDescriptor(width, height, x, y, z));
            }
        }
        float explicitWidth = 0f;
        float explicitHeight = 0f;
        if (root.has("hitbox") && root.get("hitbox").isJsonObject()) {
            JsonObject hitbox = root.getAsJsonObject("hitbox");
            explicitWidth = optFloat(hitbox, "width", 0f);
            explicitHeight = optFloat(hitbox, "height", 0f);
            if (explicitWidth < 0f || explicitHeight < 0f
                    || !Float.isFinite(explicitWidth) || !Float.isFinite(explicitHeight)) {
                throw new IllegalArgumentException("HITBOX_INVALID: " + sourceLabel);
            }
        }
        float fallbackWidth = type == VehicleType.AIR ? 1.75f : 1.2f;
        float fallbackHeight = type == VehicleType.AIR ? 0.85f : 0.9f;
        BoundingBoxDescriptor.UnifiedHitbox hitbox = BoundingBoxDescriptor.computeUnified(
                boxes, explicitWidth, explicitHeight, fallbackWidth, fallbackHeight);
        return new BoundingBoxReadResult(boxes, hitbox);
    }

    static SeatCameraConfig readSeatCamera(JsonObject root, VehicleType type,
                                           BoundingBoxDescriptor.UnifiedHitbox hitbox,
                                           boolean v3, String sourceLabel, Logger logger) {
        SeatCameraConfig fallback = type == VehicleType.GROUND
                ? SeatCameraConfig.groundDefault() : SeatCameraConfig.airDefault();
        float seatX = fallback.seatX();
        float seatY = fallback.seatY();
        float seatZ = fallback.seatZ();
        float camX = fallback.cameraOffsetX();
        float camY = fallback.cameraOffsetY();
        float camZ = fallback.cameraOffsetZ();
        float distance = fallback.thirdPersonDistance();
        float eyeHeight = hitbox.height() * 0.85f;
        float yOffset = 0f;
        float pitchOffset = 0f;
        boolean mouseEnabled = fallback.mouseFlightEnabled();
        float sensitivity = 1.0f;
        // A 0.5 % dead band = 0.9 deg of yaw / 0.45 deg of pitch. IA's historical 5 % (9 deg)
        // dead band was the visible "minimum steering step" that made runway alignment hard.
        float deadzone = 0.005f;

        if (root.has("passengerPositions") && root.get("passengerPositions").isJsonArray()) {
            JsonArray layouts = root.getAsJsonArray("passengerPositions");
            if (root.has("seats")) {
                logger.warn("event=vehicle.deprecated_field source={} field=seats", sourceLabel);
            }
            if (layouts.size() > 1) {
                logger.warn("event=vehicle.single_driver_clamped source={} field=passengerPositions", sourceLabel);
            }
            if (!layouts.isEmpty() && layouts.get(0).isJsonArray()) {
                JsonArray seats = layouts.get(0).getAsJsonArray();
                if (seats.size() > 1) {
                    logger.warn("event=vehicle.single_driver_clamped source={} field=passengerPositions",
                            sourceLabel);
                }
                if (!seats.isEmpty()) {
                    JsonObject seat = requireObject(seats.get(0), "passengerPositions[0][0]");
                    seatX = optFloat(seat, "x", seatX);
                    seatY = optFloat(seat, "y", seatY);
                    seatZ = optFloat(seat, "z", seatZ);
                    camX = optFloat(seat, "cameraOffsetX", camX);
                    camY = optFloat(seat, "cameraOffsetY", camY);
                    camZ = optFloat(seat, "cameraOffsetZ", camZ);
                }
            }
        } else if (root.has("seats") && root.get("seats").isJsonArray()) {
            JsonArray seats = root.getAsJsonArray("seats");
            logger.warn("event=vehicle.deprecated_field source={} field=seats", sourceLabel);
            if (!seats.isEmpty() && seats.get(0).isJsonObject()) {
                JsonObject seat = seats.get(0).getAsJsonObject();
                seatX = optFloat(seat, "x", seatX);
                seatY = optFloat(seat, "y", seatY);
                seatZ = optFloat(seat, "z", seatZ);
                camX = optFloat(seat, "cameraOffsetX", camX);
                camY = optFloat(seat, "cameraOffsetY", camY);
                camZ = optFloat(seat, "cameraOffsetZ", camZ);
            }
        }

        if (root.has("camera")) {
            JsonObject camera = requireObject(root, "camera", "camera");
            distance = optFloat(camera, "third_person_distance",
                    optFloat(camera, "thirdPersonDistance", distance));
            camX = optFloat(camera, "first_person_offset_x", camX);
            camY = optFloat(camera, "first_person_offset_y", camY);
            camZ = optFloat(camera, "first_person_offset_z", camZ);
            if (camera.has("first_person") && camera.get("first_person").isJsonObject()) {
                JsonObject first = camera.getAsJsonObject("first_person");
                camX = optFloat(first, "x", camX);
                camY = optFloat(first, "y", camY);
                camZ = optFloat(first, "z", camZ);
                eyeHeight = optFloat(first, "eye_height", eyeHeight);
            }
            if (camera.has("third_person") && camera.get("third_person").isJsonObject()) {
                JsonObject third = camera.getAsJsonObject("third_person");
                distance = optFloat(third, "distance", distance);
                yOffset = optFloat(third, "y_offset", yOffset);
                pitchOffset = optFloat(third, "pitch_offset", pitchOffset);
            }
            if (camera.has("mouse_flight") && camera.get("mouse_flight").isJsonObject()) {
                JsonObject mouse = camera.getAsJsonObject("mouse_flight");
                mouseEnabled = optBool(mouse, "enabled_by_default", mouseEnabled);
                sensitivity = optFloat(mouse, "sensitivity", sensitivity);
                deadzone = optFloat(mouse, "deadzone", deadzone);
            }
        }
        if (eyeHeight > hitbox.height()) {
            eyeHeight = hitbox.height();
        }
        return new SeatCameraConfig(seatX, seatY, seatZ, camX, camY, camZ, distance,
                eyeHeight, yOffset, pitchOffset, mouseEnabled, sensitivity, deadzone);
    }

    static void validateAnimationVariables(JsonObject root, boolean v3) {
        if (!root.has("animation") || !root.get("animation").isJsonObject()) {
            return;
        }
        JsonObject animation = root.getAsJsonObject("animation");
        if (!animation.has("variables") || !animation.get("variables").isJsonObject()) {
            return;
        }
        JsonObject variables = animation.getAsJsonObject("variables");
        for (Map.Entry<String, JsonElement> entry : variables.entrySet()) {
            if (!KNOWN_ANIMATION_VARIABLES.contains(entry.getKey())) {
                if (v3) {
                    throw new IllegalArgumentException("UNKNOWN_ANIMATION_VARIABLE: " + entry.getKey());
                }
                continue;
            }
            if (!entry.getValue().isJsonPrimitive()
                    || !((JsonPrimitive) entry.getValue()).isNumber()
                    || !Float.isFinite(entry.getValue().getAsFloat())) {
                throw new IllegalArgumentException("ANIMATION_VARIABLE_INVALID: " + entry.getKey());
            }
        }
    }

    /** Reads optional top-level compatibility arrays with bounded warnings (values are ignored). */
    static void validateCompatibilityArrays(JsonObject root, String sourceLabel, Logger logger) {
        validateCompatibilityArray(root, "inventorySlots", 64, sourceLabel, logger);
        validateCompatibilityArray(root, "weaponMounts", 64, sourceLabel, logger);
        validateCompatibilityArray(root, "upgrades", 32, sourceLabel, logger);
    }

    private static void validateCompatibilityArray(JsonObject root, String field, int maxEntries,
                                                   String sourceLabel, Logger logger) {
        if (!root.has(field)) {
            return;
        }
        JsonElement value = root.get(field);
        if (!value.isJsonArray()) {
            logger.warn("event=vehicle.compat_field_invalid source={} field={}", sourceLabel, field);
            return;
        }
        int size = value.getAsJsonArray().size();
        if (size > maxEntries) {
            logger.warn("event=vehicle.compat_field_limit source={} field={} size={} max={}",
                    sourceLabel, field, size, maxEntries);
        }
    }
}