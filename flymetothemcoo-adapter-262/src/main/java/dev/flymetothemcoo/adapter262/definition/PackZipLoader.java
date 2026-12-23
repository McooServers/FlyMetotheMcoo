package dev.flymetothemcoo.adapter262.definition;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.flymetothemcoo.adapter262.definition.DefinitionLoader.PackManifestInfo;
import dev.flymetothemcoo.adapter262.definition.LoadedPack.PackAssetData;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.actuator.DoorConfig;
import dev.flymetothemcoo.core.actuator.LightsConfig;
import dev.flymetothemcoo.core.ia.ModelConfig;
import dev.flymetothemcoo.core.ia.SoundAssetBinding;
import dev.flymetothemcoo.core.pack.JsoncStripper;
import dev.flymetothemcoo.core.pack.PackAssetRef;
import dev.flymetothemcoo.core.pack.PackManifest;
import dev.flymetothemcoo.core.pack.PackModelValidator;
import dev.flymetothemcoo.core.pack.PackReloadPlanner.EntryResult;
import dev.flymetothemcoo.core.pack.PackSecurity;
import dev.flymetothemcoo.core.pack.StrictJson;
import dev.flymetothemcoo.core.render.LightDefinition;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.slf4j.Logger;

/**
 * Loads a 1-pack-1-vehicle {@code .zip} archive with manifest/schema v3-or-v4 validation, zip-bomb,
 * symlink, executable and path safety checks, JSONC stripping, model/PNG validation, and SHA-256
 * hashing of {@code .bbmodel}, external {@code .png}, {@code lang/*.json}, {@code lights/*.json},
 * and {@code sounds/**}{@code /*.ogg} assets.
 */
public final class PackZipLoader {
    private static final Set<String> KNOWN_MANIFEST_FIELDS = Set.of(
            "pack_format", "pack_id", "version", "name", "author", "license", "vehicle_type",
            "entry", "minecraft_version", "min_platform_version", "description", "homepage",
            "credits");

    private PackZipLoader() {
    }

    public static EntryResult<LoadedPack> loadZip(Path zipPath, Logger logger) {
        String archiveName = zipPath.getFileName().toString();
        String sourceKey = "zip:" + archiveName;
        try {
            PackSecurity.validateArchiveFileName(archiveName);
            if (Files.isSymbolicLink(zipPath)) {
                return EntryResult.failure(sourceKey,
                        "event=pack.reject reason=unsafe_archive detail=symbolic_link_archive archive=" + archiveName);
            }
            if (!Files.isRegularFile(zipPath)) {
                return EntryResult.failure(sourceKey,
                        "event=pack.reject reason=unsafe_archive detail=not_regular_file archive=" + archiveName);
            }
            PackSecurity.inspectZipArchive(zipPath);
            Map<String, byte[]> entries = readZipEntriesSafely(zipPath);

            ManifestReadResult manifestResult = readManifest(entries, archiveName, logger);
            String entryName = resolveEntryName(manifestResult, entries, archiveName, logger);
            byte[] vehicleBytes = entries.get(entryName);
            if (vehicleBytes == null || vehicleBytes.length == 0) {
                return EntryResult.failure(sourceKey,
                        "event=pack.reject reason=missing_entry archive=" + archiveName
                                + " entry=" + entryName);
            }
            if (vehicleBytes.length > PackSecurity.MAX_VEHICLE_BYTES) {
                return EntryResult.failure(sourceKey,
                        "event=pack.reject reason=pack_file_too_large archive=" + archiveName
                                + " entry=" + entryName);
            }

            String stripped = JsoncStripper.strip(new String(vehicleBytes, StandardCharsets.UTF_8));
            StrictJson.parse(stripped, PackSecurity.MAX_VEHICLE_JSON_DEPTH);
            JsonObject root = JsonParser.parseString(stripped).getAsJsonObject();

            LangReadResult lang;
            try {
                lang = readLang(entries);
            } catch (RuntimeException exception) {
                return EntryResult.failure(sourceKey,
                        "event=pack.reject reason=invalid_lang archive=" + archiveName
                                + " detail=" + safeMessage(exception));
            }

            PackManifestInfo manifestInfo = manifestResult.info();
            DefinitionLoader.PackParseResult parsed = DefinitionLoader.parsePackDefinitionWithWarnings(
                    root, sourceKey + "!" + entryName, manifestInfo, lang.lang(), logger);
            VehicleDefinition definition = parsed.definition();

            VehicleType manifestType = manifestResult.manifest() == null
                    ? null : manifestResult.manifest().vehicleType();
            if (manifestType != null && manifestType != definition.type()) {
                return EntryResult.failure(sourceKey,
                        "event=pack.reject reason=vehicle_type_mismatch archive=" + archiveName
                                + " manifest=" + manifestType + " definition=" + definition.type());
            }

            List<PackAssetData> assets = new ArrayList<>();
            String modelFile = definition.modelFile();
            if (modelFile == null || modelFile.isBlank()) {
                return EntryResult.failure(sourceKey,
                        "event=pack.reject reason=model_missing archive=" + archiveName);
            }
            byte[] modelBytes = findEntryBytes(entries,
                    "models/" + modelFile,
                    "objects/" + modelFile,
                    "assets/flymetothemcoo/objects/" + modelFile,
                    modelFile);
            if (modelBytes == null || modelBytes.length == 0) {
                return EntryResult.failure(sourceKey,
                        "event=pack.reject reason=model_missing archive=" + archiveName
                                + " file=" + modelFile);
            }
            if (modelBytes.length > PackSecurity.MAX_BBMODEL_BYTES) {
                return EntryResult.failure(sourceKey,
                        "event=pack.reject reason=model_too_large archive=" + archiveName
                                + " file=" + modelFile);
            }
            String modelJson = new String(modelBytes, StandardCharsets.UTF_8);
            PackModelValidator.Result modelResult;
            try {
                modelResult = PackModelValidator.validate(modelJson, textureEntryNames(entries));
            } catch (RuntimeException exception) {
                return EntryResult.failure(sourceKey, "event=model.reject archive=" + archiveName
                        + " file=" + modelFile + " reason=" + safeMessage(exception));
            }
            for (String warning : modelResult.warnings()) {
                logger.warn("event=model.compat archive={} file={} detail={}", archiveName, modelFile, warning);
            }
            JsonObject bbJson = JsonParser.parseString(modelJson).getAsJsonObject();
            if (definition.collisionBox() == null) {
                // The authored model is the source of truth unless the pack explicitly declares a
                // collision_box. Extraction failure must never block the pack: the core
                // extractor already returns the hitbox fallback for malformed geometry.
                var extracted = dev.flymetothemcoo.core.pack.BBModelCollisionExtractor.extract(
                        modelJson, definition.type(), definition.model(),
                        definition.hitbox().width(), definition.hitbox().height(),
                        definition.groundPhysics() == null
                                ? 0f : definition.groundPhysics().bodyLength());
                definition = definition.withCollisionBox(extracted);
                logger.info("event=model.collision_box archive={} def={} size={}x{}x{} offset={},{}",
                        archiveName, definition.id(), extracted.width(), extracted.height(),
                        extracted.length(), extracted.centerX(), extracted.centerY());
            }
            assets.add(new PackAssetData(
                    new PackAssetRef(definition.id(), PackAssetRef.KIND_MODEL, modelFile,
                            PackSecurity.sha256Hex(modelBytes), modelBytes.length),
                    modelBytes));

            Set<String> requiredTextures = collectExternalTextures(definition, bbJson);
            for (String texRef : requiredTextures) {
                String texLeaf;
                try {
                    texLeaf = PackSecurity.sanitizeFlatFileName(texRef);
                } catch (IllegalArgumentException exception) {
                    return EntryResult.failure(sourceKey,
                            "event=pack.reject reason=texture_invalid archive=" + archiveName
                                    + " file=" + texRef);
                }
                byte[] texBytes = findEntryBytes(entries,
                        "textures/" + texLeaf,
                        "textures/entity/" + texLeaf,
                        texLeaf,
                        "assets/flymetothemcoo/textures/entity/" + texLeaf);
                if (texBytes == null || texBytes.length == 0) {
                    return EntryResult.failure(sourceKey,
                            "event=pack.reject reason=texture_missing archive=" + archiveName
                                    + " file=" + texRef);
                }
                try {
                    PackSecurity.validatePngHeader(texBytes, PackSecurity.MAX_TEXTURE_DIMENSION);
                } catch (RuntimeException exception) {
                    return EntryResult.failure(sourceKey,
                            "event=pack.reject reason=texture_invalid archive=" + archiveName
                                    + " file=" + texRef + " detail=" + safeMessage(exception));
                }
                assets.add(new PackAssetData(
                        new PackAssetRef(definition.id(), PackAssetRef.KIND_TEXTURE, texLeaf,
                                PackSecurity.sha256Hex(texBytes), texBytes.length),
                        texBytes));
            }
            assets.addAll(buildLangAssets(definition.id(), lang));
            try {
                assets.addAll(buildActuatorAssets(entries, definition, archiveName, logger));
            } catch (RuntimeException exception) {
                return EntryResult.failure(sourceKey,
                        "event=pack.reject reason=actuator_asset_invalid archive=" + archiveName
                                + " detail=" + safeMessage(exception));
            }

            logger.info("event=pack.load archive={} id={} type={} pack_format={} entries={} assets={}",
                    archiveName, definition.id(), definition.type(),
                    manifestResult.manifest() == null ? 0 : manifestResult.manifest().packFormat(),
                    entries.size(), assets.size());
            return EntryResult.success(sourceKey, definition.id(),
                    new LoadedPack(sourceKey, manifestResult.manifest(), definition, assets,
                            parsed.warnings()));
        } catch (IllegalArgumentException exception) {
            return EntryResult.failure(sourceKey, "event=pack.reject archive=" + archiveName
                    + " reason=" + safeMessage(exception));
        } catch (Exception exception) {
            return EntryResult.failure(sourceKey, "event=pack.reject archive=" + archiveName
                    + " reason=" + safeMessage(exception));
        }
    }

    private record ManifestReadResult(PackManifest manifest, PackManifestInfo info) {
    }

    private record LangReadResult(Map<String, Map<String, String>> lang, List<LangAssetBytes> files) {
    }

    private record LangAssetBytes(String locale, String fileName, byte[] bytes) {
    }

    private static ManifestReadResult readManifest(Map<String, byte[]> entries, String archiveName,
                                                   Logger logger) {
        byte[] jsonBytes = entries.get("manifest.json");
        byte[] jsoncBytes = entries.get("manifest.jsonc");
        if (jsonBytes != null && jsoncBytes != null) {
            throw new IllegalArgumentException("AMBIGUOUS_MANIFEST: both manifest.json and manifest.jsonc exist");
        }
        if (jsonBytes == null && jsoncBytes == null) {
            logger.warn("event=pack.legacy archive={} pack_format=0", archiveName);
            return new ManifestReadResult(null, new PackManifestInfo(true, null, null, "", ""));
        }
        byte[] bytes = jsonBytes != null ? jsonBytes : jsoncBytes;
        String stripped = JsoncStripper.strip(new String(bytes, StandardCharsets.UTF_8));
        StrictJson.parse(stripped, PackSecurity.MAX_MANIFEST_JSON_DEPTH);
        JsonObject root = JsonParser.parseString(stripped).getAsJsonObject();
        for (String key : root.keySet()) {
            if (!KNOWN_MANIFEST_FIELDS.contains(key)) {
                logger.warn("event=manifest.unknown_field archive={} field={}", archiveName, key);
            }
        }
        int packFormat = root.has("pack_format") ? root.get("pack_format").getAsInt() : 0;
        if (packFormat > FlyMeToTheMcoo.PACK_FORMAT_VERSION) {
            throw new IllegalArgumentException("PACK_FORMAT_UNSUPPORTED: " + packFormat
                    + " supported=" + FlyMeToTheMcoo.PACK_FORMAT_VERSION);
        }
        String rawType = root.has("vehicle_type") && !root.get("vehicle_type").isJsonNull()
                ? root.get("vehicle_type").getAsString() : "";
        VehicleType type = null;
        if (!rawType.isEmpty()) {
            if (!"AIR".equalsIgnoreCase(rawType) && !"GROUND".equalsIgnoreCase(rawType)) {
                throw new IllegalArgumentException("VEHICLE_TYPE_INVALID: " + rawType);
            }
            type = VehicleType.fromString(rawType);
        }
        PackManifest manifest = new PackManifest(packFormat,
                optString(root, "pack_id", ""),
                optString(root, "version", ""),
                optString(root, "name", ""),
                optString(root, "author", ""),
                optString(root, "license", ""),
                type,
                optString(root, "entry", ""),
                optString(root, "minecraft_version", ""),
                optString(root, "min_platform_version", ""),
                optString(root, "description", ""),
                optString(root, "homepage", ""),
                optString(root, "credits", ""));
        if (manifest.legacy()) {
            logger.warn("event=pack.legacy archive={} pack_format=0", archiveName);
            return new ManifestReadResult(manifest,
                    new PackManifestInfo(true, manifest.packId(), manifest.vehicleType(),
                            manifest.author(), manifest.license()));
        }
        return new ManifestReadResult(manifest,
                new PackManifestInfo(false, manifest.packId(), manifest.vehicleType(),
                        manifest.author(), manifest.license()));
    }

    private static String resolveEntryName(ManifestReadResult manifestResult,
                                           Map<String, byte[]> entries,
                                           String archiveName, Logger logger) {
        boolean hasJsonc = entries.containsKey("vehicle.jsonc");
        boolean hasJson = entries.containsKey("vehicle.json");
        PackManifest manifest = manifestResult.manifest();
        if (manifest != null && manifest.packFormat() >= FlyMeToTheMcoo.PACK_FORMAT_VERSION) {
            String entry = manifest.entry();
            if (!entries.containsKey(entry)) {
                throw new IllegalArgumentException("ENTRY_MISSING: " + entry);
            }
            String other = PackManifest.ENTRY_JSONC.equals(entry)
                    ? PackManifest.ENTRY_JSON : PackManifest.ENTRY_JSONC;
            if (entries.containsKey(other)) {
                logger.warn("event=pack.entry_ignored archive={} entry={} ignored={}",
                        archiveName, entry, other);
            }
            return entry;
        }
        if (manifest != null && !manifest.entry().isEmpty()) {
            logger.warn("event=pack.legacy_entry_ignored archive={} entry={}", archiveName, manifest.entry());
        }
        if (hasJsonc && hasJson) {
            throw new IllegalArgumentException("AMBIGUOUS_ENTRY: both vehicle.jsonc and vehicle.json exist");
        }
        if (!hasJsonc && !hasJson) {
            throw new IllegalArgumentException("MISSING_ENTRY: vehicle.jsonc / vehicle.json missing");
        }
        return hasJsonc ? PackManifest.ENTRY_JSONC : PackManifest.ENTRY_JSON;
    }

    private static LangReadResult readLang(Map<String, byte[]> entries) {
        Map<String, Map<String, String>> lang = new LinkedHashMap<>();
        List<LangAssetBytes> files = new ArrayList<>();
        for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
            String name = entry.getKey();
            if (!name.startsWith("lang/") || !name.endsWith(".json")) {
                continue;
            }
            String fileName = name.substring("lang/".length());
            if (fileName.isEmpty() || fileName.contains("/")) {
                throw new IllegalArgumentException("LANG_INVALID: " + name);
            }
            String locale = fileName.substring(0, fileName.length() - ".json".length());
            if (!locale.matches("^[a-z0-9_]+$")) {
                throw new IllegalArgumentException("LANG_INVALID: " + name);
            }
            Object parsed = StrictJson.parse(stripBom(new String(entry.getValue(), StandardCharsets.UTF_8)),
                    PackSecurity.MAX_VEHICLE_JSON_DEPTH);
            Map<String, Object> object = StrictJson.requireObject(parsed, name);
            Map<String, String> translations = new LinkedHashMap<>();
            for (Map.Entry<String, Object> translation : object.entrySet()) {
                if (!(translation.getValue() instanceof String text)) {
                    throw new IllegalArgumentException("LANG_INVALID: " + name + " key=" + translation.getKey());
                }
                translations.put(translation.getKey(), text);
            }
            lang.put(locale, Map.copyOf(translations));
            files.add(new LangAssetBytes(locale, fileName, entry.getValue()));
        }
        return new LangReadResult(Map.copyOf(lang), List.copyOf(files));
    }

    private static List<PackAssetData> buildLangAssets(String definitionId, LangReadResult lang) {
        List<PackAssetData> assets = new ArrayList<>(lang.files().size());
        for (LangAssetBytes file : lang.files()) {
            assets.add(new PackAssetData(
                    new PackAssetRef(definitionId, PackAssetRef.KIND_LANG, file.fileName(),
                            PackSecurity.sha256Hex(file.bytes()), file.bytes().length),
                    file.bytes()));
        }
        return assets;
    }

    /**
     * Collects optional {@code lights/*.json} and {@code sounds/.../*.ogg} assets. The sound set is
     * the union of {@code sound.assets} bindings and door open/close keys so a door cue can never
     * reference bytes that were not hashed and distributed. Identical bytes are deduplicated by
     * SHA-256 later in the global manifest.
     */
    private static List<PackAssetData> buildActuatorAssets(Map<String, byte[]> entries,
                                                           VehicleDefinition definition,
                                                           String archiveName, Logger logger) {
        List<PackAssetData> assets = new ArrayList<>();
        LightsConfig lights = definition.actuators().lights();
        if (lights.enabled() && !lights.definitionFile().isBlank()) {
            byte[] lightBytes = findEntryBytes(entries, lights.definitionFile(),
                    "assets/flymetothemcoo/" + lights.definitionFile());
            if (lightBytes == null || lightBytes.length == 0) {
                throw new IllegalArgumentException("LIGHTS_MISSING: " + lights.definitionFile());
            }
            if (lightBytes.length > PackSecurity.MAX_LIGHTS_BYTES) {
                throw new IllegalArgumentException("LIGHTS_TOO_LARGE: " + lights.definitionFile());
            }
            LightDefinition.Result parsed = LightDefinition.parse(
                    new String(lightBytes, StandardCharsets.UTF_8));
            for (String warning : parsed.warnings()) {
                logger.warn("event=lights.warning archive={} file={} detail={}",
                        archiveName, lights.definitionFile(), warning);
            }
            if (parsed.lights().isEmpty()) {
                throw new IllegalArgumentException("LIGHTS_INVALID: empty definition set");
            }
            String leaf = PackSecurity.sanitizeFileName(lights.definitionFile());
            assets.add(new PackAssetData(
                    new PackAssetRef(definition.id(), PackAssetRef.KIND_LIGHTS, leaf,
                            PackSecurity.sha256Hex(lightBytes), lightBytes.length),
                    lightBytes));
        }

        Map<String, String> filesByKey = new LinkedHashMap<>();
        for (SoundAssetBinding binding : definition.sound().assets()) {
            filesByKey.put(binding.key(), binding.file());
        }
        Set<String> requiredFiles = new LinkedHashSet<>();
        for (SoundAssetBinding binding : definition.sound().assets()) {
            requiredFiles.add(binding.file());
        }
        for (DoorConfig door : definition.actuators().doors()) {
            collectDoorSound(door.openSound(), filesByKey, requiredFiles);
            collectDoorSound(door.closeSound(), filesByKey, requiredFiles);
        }
        long totalSoundBytes = 0L;
        for (String file : requiredFiles) {
            byte[] soundBytes = findEntryBytes(entries, file,
                    "assets/flymetothemcoo/" + file);
            if (soundBytes == null || soundBytes.length == 0) {
                throw new IllegalArgumentException("SOUND_MISSING: " + file);
            }
            PackSecurity.validateOggHeader(soundBytes);
            totalSoundBytes += soundBytes.length;
            if (totalSoundBytes > PackSecurity.MAX_PACK_SOUNDS_BYTES) {
                throw new IllegalArgumentException("SOUND_PACK_TOO_LARGE: " + totalSoundBytes);
            }
            String leaf = PackSecurity.sanitizeFileName(file);
            assets.add(new PackAssetData(
                    new PackAssetRef(definition.id(), PackAssetRef.KIND_SOUND, leaf,
                            PackSecurity.sha256Hex(soundBytes), soundBytes.length),
                    soundBytes));
        }
        return assets;
    }

    private static void collectDoorSound(String key, Map<String, String> filesByKey,
                                         Set<String> requiredFiles) {
        if (key == null || key.isBlank()) {
            return;
        }
        String file = filesByKey.get(key);
        if (file == null && key.startsWith("sounds/") && key.endsWith(".ogg")) {
            file = PackSecurity.normalizePackAssetPath(key, "sounds/", ".ogg");
        }
        if (file != null) {
            requiredFiles.add(file);
            return;
        }
        // Namespaced vanilla sound events carry no pack bytes and are intentionally allowed.
        if (key.contains(":")) {
            return;
        }
        throw new IllegalArgumentException("SOUND_INVALID: door sound key has no asset: " + key);
    }

    private static Map<String, byte[]> readZipEntriesSafely(Path zipPath) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        long totalUncompressed = 0L;
        int entryCount = 0;
        byte[] buffer = new byte[8192];

        try (InputStream raw = Files.newInputStream(zipPath);
             ZipInputStream zis = new ZipInputStream(raw, StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (++entryCount > PackSecurity.MAX_ENTRIES) {
                    throw new IllegalArgumentException("ARCHIVE_TOO_MANY_ENTRIES");
                }
                String normalized = PackSecurity.normalizeZipEntryPath(entry.getName());
                if (PackSecurity.isForbiddenExecutableEntry(normalized)) {
                    throw new IllegalArgumentException("EXECUTABLE_CONTENT_FORBIDDEN: " + normalized);
                }
                if (entry.isDirectory()) {
                    zis.closeEntry();
                    continue;
                }
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                int entryBytes = 0;
                int read;
                while ((read = zis.read(buffer)) != -1) {
                    entryBytes += read;
                    totalUncompressed += read;
                    if (entryBytes > PackSecurity.MAX_ENTRY_BYTES) {
                        throw new IllegalArgumentException("ZIP_ENTRY_TOO_LARGE: " + normalized);
                    }
                    if (totalUncompressed > PackSecurity.MAX_UNCOMPRESSED_TOTAL_BYTES) {
                        throw new IllegalArgumentException("ARCHIVE_UNCOMPRESSED_TOO_LARGE");
                    }
                    baos.write(buffer, 0, read);
                }
                if (isCappedEntryTooLarge(normalized, entryBytes)) {
                    throw new IllegalArgumentException("PACK_FILE_TOO_LARGE: " + normalized);
                }
                String entryKey = normalized.toLowerCase(Locale.ROOT);
                if (entries.containsKey(entryKey)) {
                    throw new IllegalArgumentException("DUPLICATE_ENTRY: " + normalized);
                }
                entries.put(entryKey, baos.toByteArray());
                zis.closeEntry();
            }
        }
        return entries;
    }

    private static boolean isCappedEntryTooLarge(String normalized, int bytes) {
        String lower = normalized.toLowerCase(Locale.ROOT);
        String leaf = lower.contains("/") ? lower.substring(lower.lastIndexOf('/') + 1) : lower;
        long cap = PackSecurity.MAX_ENTRY_BYTES;
        if ("manifest.json".equals(lower) || "manifest.jsonc".equals(lower)) {
            cap = PackSecurity.MAX_MANIFEST_BYTES;
        } else if ("vehicle.json".equals(lower) || "vehicle.jsonc".equals(lower)) {
            cap = PackSecurity.MAX_VEHICLE_BYTES;
        } else if (lower.startsWith("lang/") && leaf.endsWith(".json")) {
            cap = PackSecurity.MAX_LANG_BYTES;
        } else if (lower.startsWith("lights/") && leaf.endsWith(".json")) {
            cap = PackSecurity.MAX_LIGHTS_BYTES;
        } else if (leaf.endsWith(".ogg")) {
            cap = PackSecurity.MAX_SOUND_BYTES;
        } else if (leaf.endsWith(".bbmodel")) {
            cap = PackSecurity.MAX_BBMODEL_BYTES;
        }
        return bytes > cap;
    }

    private static byte[] findEntryBytes(Map<String, byte[]> entries, String... candidates) {
        for (String candidate : candidates) {
            if (candidate == null || candidate.isBlank()) {
                continue;
            }
            byte[] found = entries.get(candidate.toLowerCase(Locale.ROOT));
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static Set<String> collectExternalTextures(VehicleDefinition definition, JsonObject bbJson) {
        Set<String> result = new LinkedHashSet<>();
        if (definition.model() != null) {
            for (ModelConfig.ModelTexture texture : definition.model().textures()) {
                if (!texture.file().isBlank() && !texture.file().contains(":")) {
                    result.add(texture.file());
                }
            }
        }
        if (definition.textureFile() != null && !definition.textureFile().isBlank()
                && !definition.textureFile().contains(":")) {
            result.add(definition.textureFile());
        }
        if (bbJson.has("textures") && bbJson.get("textures").isJsonArray()) {
            JsonArray array = bbJson.getAsJsonArray("textures");
            for (JsonElement element : array) {
                if (!element.isJsonObject()) {
                    continue;
                }
                JsonObject texture = element.getAsJsonObject();
                if (texture.has("name") && !texture.get("name").isJsonNull()) {
                    String name = texture.get("name").getAsString();
                    if (!name.isBlank() && !name.contains(":")) {
                        result.add(name);
                    }
                }
            }
        }
        return result;
    }

    /** Leaf file names of every {@code textures/} entry, used by the validator's warning pass. */
    private static Set<String> textureEntryNames(Map<String, byte[]> entries) {
        Set<String> names = new LinkedHashSet<>();
        for (String entry : entries.keySet()) {
            String normalized = entry.replace('\\', '/');
            if (!normalized.toLowerCase(Locale.ROOT).contains("textures/")) {
                continue;
            }
            int slash = normalized.lastIndexOf('/');
            names.add(slash >= 0 ? normalized.substring(slash + 1) : normalized);
        }
        return names;
    }

    private static String optString(JsonObject object, String key, String fallback) {
        return object.has(key) && !object.get(key).isJsonNull()
                ? object.get(key).getAsString() : fallback;
    }

    private static String safeMessage(Throwable throwable) {
        String message = throwable.getMessage();
        return message == null || message.isBlank() ? throwable.getClass().getSimpleName() : message;
    }

    private static String stripBom(String value) {
        return value.startsWith("\uFEFF") ? value.substring(1) : value;
    }
}