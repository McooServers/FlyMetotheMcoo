package dev.flymetothemcoo.adapter262.client.net;

import com.mojang.blaze3d.platform.NativeImage;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBModelLoader;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBTexture;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.AssetDataPayload;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.ClientHelloPayload;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.DefinitionAssetSummary;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.ManifestFileRef;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.ManifestPayload;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.ServerHelloAckPayload;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.SyncRequestPayload;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import dev.flymetothemcoo.core.ProxyModelRegistry;
import dev.flymetothemcoo.core.pack.AssetIndexEntry;
import dev.flymetothemcoo.core.pack.PackAssetRef;
import dev.flymetothemcoo.core.pack.PackSecurity;
import dev.flymetothemcoo.core.render.LightDefinition;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Per-server, content-addressed client asset cache for distributed {@code .bbmodel},
 * {@code .png}, and {@code lang/*.json} assets ({@code VEHICLE_PACK_SPEC.md} §6.4/§6.5).
 *
 * <p>Disk layout: {@code config/flymetothemcoo/cache/<serverCacheKey>/<sha256>.bin}. The
 * {@code serverCacheKey} is persisted per server address so warm reconnects can advertise hashes
 * before the hello handshake and achieve a zero-byte delta. Model and texture aliases map multiple
 * definition file names onto one cached SHA-256 blob, so shared textures are registered once.</p>
 */
public final class ClientModelCache {
    private static final Logger LOGGER = LoggerFactory.getLogger(FlyMeToTheMcoo.MOD_ID + "/modelcache");

    /** Global byte quota across every per-server cache directory (256 MiB). */
    static final long DEFAULT_DISK_QUOTA_BYTES = 256L * 1024 * 1024;

    private static final Map<String, AssetIndexEntry> ACTIVE_ASSETS = new ConcurrentHashMap<>();
    private static final Map<String, DefinitionAssetSummary> DEFINITIONS = new ConcurrentHashMap<>();
    private static final Map<String, String> DEFINITION_MODEL_FILES = new ConcurrentHashMap<>();
    private static final Map<String, String> DEFINITION_MODEL_SHAS = new ConcurrentHashMap<>();
    private static final Map<String, Set<String>> DEFINITION_TEXTURE_FILES = new ConcurrentHashMap<>();
    private static final Map<String, Set<String>> DEFINITION_LANG_FILES = new ConcurrentHashMap<>();
    private static final Map<String, String> MODEL_FILE_TO_SHA = new ConcurrentHashMap<>();
    private static final Set<String> DISTRIBUTED_MODELS = ConcurrentHashMap.newKeySet();
    private static final Map<String, Identifier> TEXTURE_SHA_TO_ID = new ConcurrentHashMap<>();
    private static final Map<String, String> TEXTURE_FILE_TO_SHA = new ConcurrentHashMap<>();
    private static final Map<String, byte[]> VERIFIED_DISK_BLOBS = new ConcurrentHashMap<>();
    private static final Map<String, byte[]> SOUND_BLOBS = new ConcurrentHashMap<>();
    private static final Map<String, byte[]> LIGHTS_BLOBS = new ConcurrentHashMap<>();
    /** Parsed light definitions keyed by their content hash; never re-parsed per frame. */
    private static final Map<String, List<LightDefinition>> LIGHTS_PARSED =
            new ConcurrentHashMap<>();
    private static final Map<String, String> DEFINITION_LIGHTS_SHAS = new ConcurrentHashMap<>();
    private static final Map<String, String> DEFINITION_SOUND_SHAS = new ConcurrentHashMap<>();
    /** Reverse indexes: asset SHA-256 -> model/texture alias file names in the active manifest. */
    private static final Map<String, Set<String>> MODEL_FILES_BY_SHA = new ConcurrentHashMap<>();
    private static final Map<String, Set<String>> TEXTURE_FILES_BY_SHA = new ConcurrentHashMap<>();
    private static final AtomicBoolean QUOTA_DIRTY = new AtomicBoolean();
    private static final AtomicBoolean QUOTA_RUNNING = new AtomicBoolean();
    private static final ExecutorService CACHE_MAINTENANCE = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "flymetothemcoo-cache-maintenance");
        thread.setDaemon(true);
        return thread;
    });

    private static volatile long version;
    private static volatile boolean manifestInitialized;
    private static volatile String currentServerKey = "";
    private static volatile String currentServerAddressKey = "";

    private ClientModelCache() {
    }

    public static void init() {
        BBTexture.setDynamicTextureResolver(ClientModelCache::resolveDynamicTexture);
    }

    public static void onJoin(Minecraft client) {
        ClientHandshake.begin();
        releaseInMemoryAssets(client);
        VERIFIED_DISK_BLOBS.clear();
        currentServerAddressKey = addressKey(client);
        String saved = readSavedServerKey(currentServerAddressKey);
        currentServerKey = "";
        if (isValidCacheKey(saved)) {
            currentServerKey = saved;
            scanServerDiskCache(saved);
        }
        maintainDiskQuota(VERIFIED_DISK_BLOBS.keySet());
        LOGGER.info("[modelcache] join addressKey={} serverKey={} diskHashes={}",
                currentServerAddressKey, currentServerKey, VERIFIED_DISK_BLOBS.size());
    }

    public static void tick(Minecraft client) {
        if (!ClientHandshake.dueForHello() || client.level == null) {
            return;
        }
        if (!ClientPlayNetworking.canSend(ClientHelloPayload.TYPE)) {
            ClientHandshake.markUnavailableAttempt();
            LOGGER.info("[modelcache] hello attempt {} unavailable (no v4 channel)",
                    ClientHandshake.attempts());
            return;
        }
        ClientPlayNetworking.send(new ClientHelloPayload(FlyMeToTheMcoo.PROTOCOL_VERSION,
                new ArrayList<>(VERIFIED_DISK_BLOBS.keySet()), ClientHandshake.capabilities()));
        ClientHandshake.markAttemptSent();
        LOGGER.info("[modelcache] sent ClientHello attempt={} serverKey={} knownHashes={} capabilities={}",
                ClientHandshake.attempts(), currentServerKey, VERIFIED_DISK_BLOBS.size(),
                ClientHandshake.capabilities());
    }

    public static void acceptAck(Minecraft client, ServerHelloAckPayload payload) {
        ClientHandshake.accept(payload);
        if (!payload.accepted()) {
            LOGGER.warn("[modelcache] handshake rejected reason={} serverProtocol={}",
                    payload.reason(), payload.serverProtocolVersion());
            return;
        }
        boolean switched = setServerKey(client, payload.serverCacheKey());
        if (switched && ClientPlayNetworking.canSend(ClientHelloPayload.TYPE)) {
            ClientPlayNetworking.send(new ClientHelloPayload(FlyMeToTheMcoo.PROTOCOL_VERSION,
                    new ArrayList<>(VERIFIED_DISK_BLOBS.keySet()), ClientHandshake.capabilities()));
            LOGGER.info("[modelcache] re-sent ClientHello after cache key switch knownHashes={}",
                    VERIFIED_DISK_BLOBS.size());
        }
        LOGGER.info("[modelcache] handshake accepted cacheKey={} switched={} features={}",
                currentServerKey, switched, payload.features());
    }

    public static void accept(Minecraft client, ManifestPayload payload) {
        if (payload.serverCacheKey() != null && !payload.serverCacheKey().isBlank()) {
            setServerKey(client, payload.serverCacheKey());
        }
        version = payload.manifestVersion();

        Set<String> nextAllShas = new HashSet<>();
        Set<String> nextModelFiles = new LinkedHashSet<>();
        Set<String> nextTextureShas = new HashSet<>();
        Set<String> nextLangShas = new HashSet<>();
        Set<String> nextSoundShas = new HashSet<>();
        Set<String> nextLightsShas = new HashSet<>();
        for (AssetIndexEntry entry : payload.assets()) {
            nextAllShas.add(entry.sha256());
            if (PackAssetRef.KIND_MODEL.equals(entry.kind())) {
                nextModelFiles.add(entry.fileName());
            } else if (PackAssetRef.KIND_TEXTURE.equals(entry.kind())) {
                nextTextureShas.add(entry.sha256());
            } else if (PackAssetRef.KIND_LANG.equals(entry.kind())) {
                nextLangShas.add(entry.sha256());
            } else if (PackAssetRef.KIND_SOUND.equals(entry.kind())) {
                nextSoundShas.add(entry.sha256());
            } else if (PackAssetRef.KIND_LIGHTS.equals(entry.kind())) {
                nextLightsShas.add(entry.sha256());
            }
        }
        Map<String, DefinitionAssetSummary> nextDefinitions = new LinkedHashMap<>();
        for (DefinitionAssetSummary summary : payload.definitions()) {
            nextDefinitions.put(summary.id(), summary);
            if (summary.modelFile() != null && !summary.modelFile().isBlank()) {
                nextModelFiles.add(summary.modelFile());
            }
            for (ManifestFileRef texture : summary.textures()) {
                nextTextureShas.add(texture.sha256());
            }
            for (ManifestFileRef lang : summary.langFiles()) {
                nextLangShas.add(lang.sha256());
            }
            if (!summary.lightsSha256().isEmpty()) {
                nextLightsShas.add(summary.lightsSha256());
            }
            for (List<String> hashes : summary.soundAssetHashes().values()) {
                nextSoundShas.addAll(hashes);
            }
        }

        Set<String> previousHashes = new HashSet<>(ACTIVE_ASSETS.keySet());
        boolean firstManifest = !manifestInitialized;
        boolean removedAssets = !nextAllShas.containsAll(previousHashes);

        int prunedModels = pruneModels(nextModelFiles);
        int prunedTextures = pruneTextures(client, nextTextureShas);
        ClientPackLangOverlay.retain(nextLangShas);
        SOUND_BLOBS.keySet().retainAll(nextSoundShas);
        LIGHTS_BLOBS.keySet().retainAll(nextLightsShas);
        LIGHTS_PARSED.keySet().retainAll(nextLightsShas);

        ACTIVE_ASSETS.clear();
        for (AssetIndexEntry entry : payload.assets()) {
            ACTIVE_ASSETS.put(entry.sha256(), entry);
        }
        DEFINITIONS.clear();
        DEFINITIONS.putAll(nextDefinitions);
        rebuildDefinitionMaps(nextDefinitions);
        TEXTURE_FILE_TO_SHA.clear();

        VERIFIED_DISK_BLOBS.keySet().retainAll(nextAllShas);
        if (firstManifest || removedAssets) {
            pruneDiskCache(currentServerKey, nextAllShas);
            requestQuotaMaintenance();
        }
        manifestInitialized = true;

        int cacheHits = 0;
        int pendingDownload = 0;
        List<ClientPackLangOverlay.Asset> langBatch = new ArrayList<>();
        List<AssetIndexEntry> langEntries = new ArrayList<>();
        for (AssetIndexEntry entry : payload.assets()) {
            byte[] cached = VERIFIED_DISK_BLOBS.get(entry.sha256());
            if (cached == null) {
                pendingDownload++;
                continue;
            }
            if (PackAssetRef.KIND_LANG.equals(entry.kind())) {
                langBatch.add(new ClientPackLangOverlay.Asset(
                        entry.sha256(), entry.fileName(), cached));
                langEntries.add(entry);
                continue;
            }
            if (applyAsset(client, entry, cached)) {
                cacheHits++;
            } else {
                pendingDownload++;
                LOGGER.warn("[modelcache] cached asset unusable kind={} file={} sha256={}",
                        entry.kind(), entry.fileName(), entry.sha256());
            }
        }
        if (!langBatch.isEmpty()) {
            Set<String> acceptedLang = ClientPackLangOverlay.acceptAll(langBatch);
            for (AssetIndexEntry entry : langEntries) {
                if (acceptedLang.contains(entry.sha256())) {
                    cacheHits++;
                } else {
                    pendingDownload++;
                    LOGGER.warn("[modelcache] cached asset unusable kind={} file={} sha256={}",
                            entry.kind(), entry.fileName(), entry.sha256());
                }
            }
        }
        mapRegisteredTextureAliases();
        if (cacheHits > 0 && isValidCacheKey(currentServerKey)) {
            // One LRU touch per manifest is enough to keep the whole server cache hot; touching
            // every cached blob here used to issue hundreds of filesystem syscalls on the render
            // thread for every reload even when nothing changed.
            ClientCacheQuota.touchServerKey(cacheRoot(), currentServerKey);
        }
        LOGGER.info("[modelcache] manifest version={} defs={} assets={} cacheHits={} pendingDownload={} "
                        + "prunedModels={} prunedTextures={}",
                version, nextDefinitions.size(), payload.assets().size(), cacheHits, pendingDownload,
                prunedModels, prunedTextures);
    }

    public static void acceptAsset(Minecraft client, AssetDataPayload payload) {
        if (!VehicleProtocol.isValidKind(payload.kind())
                || !PackSecurity.isValidSha256(payload.sha256())) {
            LOGGER.warn("[modelcache] rejected asset kind={} sha256={}", payload.kind(), payload.sha256());
            return;
        }
        String safeFile;
        try {
            safeFile = PackSecurity.sanitizeFlatFileName(payload.fileName());
        } catch (IllegalArgumentException exception) {
            LOGGER.warn("[modelcache] rejected unsafe asset filename {}: {}",
                    payload.fileName(), exception.getMessage());
            return;
        }
        byte[] data = payload.data() == null ? new byte[0] : payload.data();
        String actualSha = PackSecurity.sha256Hex(data);
        if (!actualSha.equals(payload.sha256())) {
            LOGGER.warn("[modelcache] rejected asset {} due to SHA-256 mismatch (expected={}, actual={})",
                    safeFile, payload.sha256(), actualSha);
            return;
        }
        AssetIndexEntry active = ACTIVE_ASSETS.get(actualSha);
        if (active == null) {
            LOGGER.warn("[modelcache] rejected unindexed asset kind={} file={} sha256={}",
                    payload.kind(), safeFile, actualSha);
            return;
        }
        if (!active.kind().equals(payload.kind())) {
            LOGGER.warn("[modelcache] rejected asset kind mismatch expected={} got={} sha256={}",
                    active.kind(), payload.kind(), actualSha);
            return;
        }
        persistToDiskCache(currentServerKey, actualSha, data);
        VERIFIED_DISK_BLOBS.put(actualSha, data);
        requestQuotaMaintenance();
        if (applyAsset(client, active, data)) {
            LOGGER.info("[modelcache] applied kind={} file={} sha256={} bytes={}",
                    payload.kind(), safeFile, actualSha, data.length);
        }
    }

    private static boolean setServerKey(Minecraft client, String key) {
        if (!isValidCacheKey(key) || key.equals(currentServerKey)) {
            return false;
        }
        Map<String, byte[]> carried = new HashMap<>(VERIFIED_DISK_BLOBS);
        releaseInMemoryAssets(client);
        currentServerKey = key;
        saveServerKey(currentServerAddressKey, key);
        ClientCacheQuota.touchServerKey(cacheRoot(), key);
        VERIFIED_DISK_BLOBS.clear();
        scanServerDiskCache(key);
        int carriedCount = 0;
        for (Map.Entry<String, byte[]> entry : carried.entrySet()) {
            if (VERIFIED_DISK_BLOBS.putIfAbsent(entry.getKey(), entry.getValue()) == null) {
                persistToDiskCache(key, entry.getKey(), entry.getValue());
                carriedCount++;
            }
        }
        if (carriedCount > 0) {
            LOGGER.info("[modelcache] carried content-addressed blobs={} into serverKey={}",
                    carriedCount, key);
        }
        maintainDiskQuota(VERIFIED_DISK_BLOBS.keySet());
        return true;
    }

    private static void rebuildDefinitionMaps(Map<String, DefinitionAssetSummary> definitions) {
        DEFINITION_MODEL_FILES.clear();
        DEFINITION_MODEL_SHAS.clear();
        DEFINITION_TEXTURE_FILES.clear();
        DEFINITION_LANG_FILES.clear();
        DEFINITION_LIGHTS_SHAS.clear();
        DEFINITION_SOUND_SHAS.clear();
        MODEL_FILES_BY_SHA.clear();
        TEXTURE_FILES_BY_SHA.clear();
        for (DefinitionAssetSummary summary : definitions.values()) {
            if (summary.modelFile() != null && !summary.modelFile().isBlank()) {
                DEFINITION_MODEL_FILES.put(summary.id(), summary.modelFile());
            }
            if (summary.modelSha256() != null && !summary.modelSha256().isBlank()) {
                DEFINITION_MODEL_SHAS.put(summary.id(), summary.modelSha256());
                if (summary.modelFile() != null && !summary.modelFile().isBlank()) {
                    MODEL_FILES_BY_SHA.computeIfAbsent(summary.modelSha256(),
                            ignored -> ConcurrentHashMap.newKeySet()).add(summary.modelFile());
                }
            }
            Set<String> textures = ConcurrentHashMap.newKeySet();
            for (ManifestFileRef texture : summary.textures()) {
                if (texture.fileName() == null || texture.fileName().isBlank()) {
                    continue;
                }
                textures.add(texture.fileName());
                if (texture.sha256() != null && !texture.sha256().isBlank()) {
                    TEXTURE_FILES_BY_SHA.computeIfAbsent(texture.sha256(),
                            ignored -> ConcurrentHashMap.newKeySet()).add(texture.fileName());
                }
            }
            if (!textures.isEmpty()) {
                DEFINITION_TEXTURE_FILES.put(summary.id(), textures);
            }
            Set<String> lang = ConcurrentHashMap.newKeySet();
            for (ManifestFileRef file : summary.langFiles()) {
                lang.add(file.fileName());
            }
            if (!lang.isEmpty()) {
                DEFINITION_LANG_FILES.put(summary.id(), lang);
            }
            if (!summary.lightsSha256().isEmpty()) {
                DEFINITION_LIGHTS_SHAS.put(summary.id(), summary.lightsSha256());
            }
            for (Map.Entry<String, List<String>> entry : summary.soundAssetHashes().entrySet()) {
                if (!entry.getValue().isEmpty()) {
                    DEFINITION_SOUND_SHAS.put(soundKey(summary.id(), entry.getKey()),
                            entry.getValue().get(0));
                }
            }
        }
    }

    private static int pruneModels(Set<String> nextModelFiles) {
        int pruned = 0;
        for (String oldFile : new ArrayList<>(DISTRIBUTED_MODELS)) {
            if (!nextModelFiles.contains(oldFile)) {
                BBModelLoader.remove(resolveIdentifier(oldFile));
                DISTRIBUTED_MODELS.remove(oldFile);
                MODEL_FILE_TO_SHA.remove(oldFile);
                pruned++;
            }
        }
        return pruned;
    }

    private static int pruneTextures(Minecraft client, Set<String> nextTextureShas) {
        int pruned = 0;
        for (String sha : new ArrayList<>(TEXTURE_SHA_TO_ID.keySet())) {
            if (!nextTextureShas.contains(sha)) {
                Identifier id = TEXTURE_SHA_TO_ID.remove(sha);
                if (id != null && client != null) {
                    client.getTextureManager().release(id);
                }
                pruned++;
            }
        }
        return pruned;
    }

    private static boolean applyAsset(Minecraft client, AssetIndexEntry entry, byte[] data) {
        if (PackAssetRef.KIND_MODEL.equals(entry.kind())) {
            boolean applied = applyModel(entry.fileName(), entry.sha256(), data);
            for (String alias : MODEL_FILES_BY_SHA.getOrDefault(entry.sha256(), Set.of())) {
                if (!alias.equals(entry.fileName())) {
                    applied |= applyModel(alias, entry.sha256(), data);
                }
            }
            return applied;
        }
        if (PackAssetRef.KIND_TEXTURE.equals(entry.kind())) {
            Identifier id = registerTexture(client, entry.sha256(), entry.fileName(), data);
            if (id == null) {
                return false;
            }
            TEXTURE_FILE_TO_SHA.put(entry.fileName(), entry.sha256());
            for (String alias : TEXTURE_FILES_BY_SHA.getOrDefault(entry.sha256(), Set.of())) {
                if (!alias.equals(entry.fileName())) {
                    TEXTURE_FILE_TO_SHA.put(alias, entry.sha256());
                }
            }
            return true;
        }
        if (PackAssetRef.KIND_LANG.equals(entry.kind())) {
            // The manifest index already carries the authoritative flat file name (and therefore
            // its locale); do not re-key the same SHA under summary aliases, which could overwrite
            // this locale's entry with a different one.
            return applyLang(entry.sha256(), entry.fileName(), data);
        }
        if (PackAssetRef.KIND_SOUND.equals(entry.kind())) {
            SOUND_BLOBS.putIfAbsent(entry.sha256(), data);
            return true;
        }
        if (PackAssetRef.KIND_LIGHTS.equals(entry.kind())) {
            // Same hash is immutable; retain the parsed light list across reloads. A hash that is
            // pruned and later re-downloaded is re-parsed once when first requested.
            LIGHTS_BLOBS.putIfAbsent(entry.sha256(), data);
            return true;
        }
        return false;
    }

    private static void mapRegisteredTextureAliases() {
        for (Map.Entry<String, Set<String>> entry : TEXTURE_FILES_BY_SHA.entrySet()) {
            if (!TEXTURE_SHA_TO_ID.containsKey(entry.getKey())) {
                continue;
            }
            for (String fileName : entry.getValue()) {
                TEXTURE_FILE_TO_SHA.put(fileName, entry.getKey());
            }
        }
    }

    /** Cached Ogg bytes for the loop layer controllers (Wave 2 consumes this directly). */
    public static byte[] soundBlob(String sha256) {
        return sha256 == null ? null : SOUND_BLOBS.get(sha256);
    }

    /** Cached lights JSON bytes for the renderer. */
    public static byte[] lightsBlob(String sha256) {
        return sha256 == null ? null : LIGHTS_BLOBS.get(sha256);
    }

    /**
     * Parsed lights for a content hash. Parsing happens once per downloaded blob; callers get a
     * safe empty list for missing or malformed content and never re-read JSON on a render frame.
     */
    public static List<LightDefinition> lightsFor(String sha256) {
        if (sha256 == null || sha256.isEmpty()) {
            return List.of();
        }
        List<LightDefinition> cached = LIGHTS_PARSED.get(sha256);
        if (cached != null) {
            return cached;
        }
        byte[] data = LIGHTS_BLOBS.get(sha256);
        if (data == null || data.length == 0) {
            return List.of();
        }
        List<LightDefinition> parsed;
        try {
            parsed = LightDefinition.parse(new String(data, java.nio.charset.StandardCharsets.UTF_8))
                    .lights();
        } catch (RuntimeException exception) {
            LOGGER.warn("[modelcache] invalid lights JSON sha256={}: {}", sha256,
                    exception.toString());
            parsed = List.of();
        }
        LIGHTS_PARSED.put(sha256, parsed);
        return parsed;
    }

    public static String lightsShaOf(String definitionId) {
        return definitionId == null ? null : DEFINITION_LIGHTS_SHAS.get(definitionId);
    }

    public static String soundShaOf(String definitionId, String key) {
        if (definitionId == null || key == null) {
            return null;
        }
        return DEFINITION_SOUND_SHAS.get(soundKey(definitionId, key));
    }

    private static String soundKey(String definitionId, String key) {
        return definitionId + "\u0000" + key;
    }

    private static boolean applyModel(String fileName, String sha256, byte[] data) {
        if (!ProxyModelRegistry.isSafeModelFileName(fileName)) {
            return false;
        }
        Identifier id = resolveIdentifier(fileName);
        if (id == null) {
            return false;
        }
        if (sha256.equals(MODEL_FILE_TO_SHA.get(fileName)) && BBModelLoader.isAvailable(id)) {
            return true;
        }
        if (BBModelLoader.putBytes(id, data) == null) {
            return false;
        }
        MODEL_FILE_TO_SHA.put(fileName, sha256);
        DISTRIBUTED_MODELS.add(fileName);
        return true;
    }

    private static boolean applyLang(String sha256, String fileName, byte[] data) {
        String safeFile;
        try {
            safeFile = PackSecurity.sanitizeFlatFileName(fileName);
        } catch (IllegalArgumentException exception) {
            return false;
        }
        if (!safeFile.endsWith(".json")) {
            return false;
        }
        return ClientPackLangOverlay.accept(sha256, safeFile, data);
    }

    private static Identifier registerTexture(Minecraft client, String sha256, String fileName, byte[] data) {
        Identifier existing = TEXTURE_SHA_TO_ID.get(sha256);
        if (existing != null) {
            return existing;
        }
        NativeImage image = null;
        try {
            PackSecurity.validatePngHeader(data, PackSecurity.MAX_TEXTURE_DIMENSION);
            image = NativeImage.read(data);
            if (image.getWidth() > PackSecurity.MAX_TEXTURE_DIMENSION
                    || image.getHeight() > PackSecurity.MAX_TEXTURE_DIMENSION) {
                image.close();
                return null;
            }
            String safeLeaf = PackSecurity.sanitizeFlatFileName(fileName);
            Identifier newId = Identifier.fromNamespaceAndPath(FlyMeToTheMcoo.MOD_ID,
                    "pack_tex/" + sha256.substring(0, 16) + "/" + safeLeaf);
            DynamicTexture dynamicTexture = new DynamicTexture(() -> "flyme_" + safeLeaf, image);
            image = null;
            dynamicTexture.upload();
            client.getTextureManager().register(newId, dynamicTexture);
            TEXTURE_SHA_TO_ID.put(sha256, newId);
            LOGGER.info("[modelcache] registered DynamicTexture {} -> {} (sha256={})",
                    safeLeaf, newId, sha256.substring(0, 12));
            return newId;
        } catch (Exception exception) {
            LOGGER.warn("[modelcache] failed to register texture {} ({}): {}",
                    fileName, sha256, exception.toString());
            if (image != null) {
                image.close();
            }
            return null;
        }
    }

    public static Identifier resolveDynamicTexture(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return null;
        }
        String sha = TEXTURE_FILE_TO_SHA.get(fileName);
        return sha == null ? null : TEXTURE_SHA_TO_ID.get(sha);
    }

    public static String modelFileOf(String definitionId) {
        return definitionId == null ? null : DEFINITION_MODEL_FILES.get(definitionId);
    }

    public static String hashOf(String definitionId) {
        return definitionId == null ? null : DEFINITION_MODEL_SHAS.get(definitionId);
    }

    public static Identifier resolveIdentifier(String modelFile) {
        if (!ProxyModelRegistry.isSafeModelFileName(modelFile)) {
            return null;
        }
        return Identifier.fromNamespaceAndPath(FlyMeToTheMcoo.MOD_ID, "objects/" + modelFile);
    }

    /** Resolves third-party pack lang keys; plain names pass through unchanged. */
    public static String langValue(String textOrKey) {
        return ClientPackLangOverlay.resolve(textOrKey);
    }

    public static void clear(Minecraft client) {
        ClientHandshake.reset();
        releaseInMemoryAssets(client);
        VERIFIED_DISK_BLOBS.clear();
        currentServerKey = "";
        currentServerAddressKey = "";
        LOGGER.info("[modelcache] session state cleared (verified disk cache preserved)");
    }

    /**
     * Asks the server to re-validate the manifest and stream any missing assets. The Settings tab's
     * “同步服务端模型” button calls this; the server rate-limits sync requests and the client keeps
     * the existing verified cache until the new manifest arrives.
     */
    public static boolean requestManualSync() {
        if (!ClientHandshake.isOperational() || !ClientPlayNetworking.canSend(SyncRequestPayload.TYPE)) {
            LOGGER.warn("[modelcache] manual sync ignored: handshake state={}", ClientHandshake.state());
            return false;
        }
        int requestId = (int) (System.nanoTime() & 0x7FFFFFFF);
        ClientPlayNetworking.send(new SyncRequestPayload(requestId));
        LOGGER.info("[modelcache] manual sync requested id={} knownHashes={}", requestId,
                VERIFIED_DISK_BLOBS.size());
        return true;
    }

    private static void releaseInMemoryAssets(Minecraft client) {
        for (String modelFile : new ArrayList<>(DISTRIBUTED_MODELS)) {
            BBModelLoader.remove(resolveIdentifier(modelFile));
        }
        DISTRIBUTED_MODELS.clear();
        MODEL_FILE_TO_SHA.clear();
        ACTIVE_ASSETS.clear();
        DEFINITIONS.clear();
        DEFINITION_MODEL_FILES.clear();
        DEFINITION_MODEL_SHAS.clear();
        DEFINITION_TEXTURE_FILES.clear();
        DEFINITION_LANG_FILES.clear();
        DEFINITION_LIGHTS_SHAS.clear();
        DEFINITION_SOUND_SHAS.clear();
        MODEL_FILES_BY_SHA.clear();
        TEXTURE_FILES_BY_SHA.clear();
        manifestInitialized = false;
        QUOTA_DIRTY.set(false);
        SOUND_BLOBS.clear();
        LIGHTS_BLOBS.clear();
        LIGHTS_PARSED.clear();
        List<Identifier> textures = new ArrayList<>(TEXTURE_SHA_TO_ID.values());
        TEXTURE_SHA_TO_ID.clear();
        TEXTURE_FILE_TO_SHA.clear();
        ClientPackLangOverlay.clear();
        if (client != null && !textures.isEmpty()) {
            client.execute(() -> {
                for (Identifier texture : textures) {
                    client.getTextureManager().release(texture);
                }
            });
        }
    }

    public static long version() {
        return version;
    }

    public static int size() {
        return ACTIVE_ASSETS.size();
    }

    public static int modelCount() {
        return DISTRIBUTED_MODELS.size();
    }

    public static int textureCount() {
        return TEXTURE_SHA_TO_ID.size();
    }

    public static int diskBlobCount() {
        return VERIFIED_DISK_BLOBS.size();
    }

    public static String serverCacheKey() {
        return currentServerKey;
    }

    public static String handshakeState() {
        return ClientHandshake.state().name();
    }

    private static String addressKey(Minecraft client) {
        ServerData serverData = client == null ? null : client.getCurrentServer();
        if (serverData == null || serverData.ip == null || serverData.ip.isBlank()) {
            return "local";
        }
        return PackSecurity.sha256Hex(serverData.ip.trim().toLowerCase(Locale.ROOT)).substring(0, 16);
    }

    private static Path cacheRoot() {
        return FabricLoader.getInstance().getConfigDir().resolve(FlyMeToTheMcoo.MOD_ID).resolve("cache");
    }

    private static Path cacheDir(String serverKey) {
        return cacheRoot().resolve(serverKey);
    }

    private static Path serverKeyFile(String addressKey) {
        return cacheRoot().resolve("serverkeys").resolve(addressKey + ".key");
    }

    static boolean isValidCacheKey(String key) {
        if (key == null || key.length() != 16) {
            return false;
        }
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f');
            if (!hex) {
                return false;
            }
        }
        return true;
    }

    private static String readSavedServerKey(String addressKey) {
        Path file = serverKeyFile(addressKey);
        if (!Files.isRegularFile(file)) {
            return "";
        }
        try {
            return Files.readString(file).trim();
        } catch (IOException exception) {
            LOGGER.warn("[modelcache] could not read server key mapping {}: {}",
                    file, exception.toString());
            return "";
        }
    }

    private static void saveServerKey(String addressKey, String serverKey) {
        if (addressKey == null || addressKey.isBlank() || !isValidCacheKey(serverKey)) {
            return;
        }
        try {
            Path file = serverKeyFile(addressKey);
            Files.createDirectories(file.getParent());
            Files.writeString(file, serverKey);
        } catch (IOException exception) {
            LOGGER.warn("[modelcache] could not persist server key mapping: {}", exception.toString());
        }
    }

    private static void scanServerDiskCache(String serverKey) {
        VERIFIED_DISK_BLOBS.clear();
        if (!isValidCacheKey(serverKey)) {
            return;
        }
        Path dir = cacheDir(serverKey);
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.bin")) {
            for (Path file : stream) {
                String name = file.getFileName().toString();
                if (!name.endsWith(".bin")) {
                    continue;
                }
                String hash = name.substring(0, name.length() - 4);
                if (!PackSecurity.isValidSha256(hash) || !Files.isRegularFile(file)) {
                    continue;
                }
                byte[] bytes = Files.readAllBytes(file);
                if (hash.equals(PackSecurity.sha256Hex(bytes))) {
                    VERIFIED_DISK_BLOBS.put(hash, bytes);
                } else {
                    LOGGER.warn("[modelcache] purged corrupt disk cache blob {}", file.getFileName());
                    Files.deleteIfExists(file);
                }
            }
        } catch (IOException exception) {
            LOGGER.warn("[modelcache] failed scanning disk cache {}: {}", dir, exception.toString());
        }
        ClientCacheQuota.touchServerKey(cacheRoot(), serverKey);
    }

    private static void pruneDiskCache(String serverKey, Set<String> keepHashes) {
        if (!isValidCacheKey(serverKey)) {
            return;
        }
        Path dir = cacheDir(serverKey);
        if (!Files.isDirectory(dir)) {
            return;
        }
        int deleted = 0;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.bin")) {
            for (Path file : stream) {
                String name = file.getFileName().toString();
                String hash = name.substring(0, name.length() - 4);
                if (!keepHashes.contains(hash)) {
                    Files.deleteIfExists(file);
                    deleted++;
                }
            }
        } catch (IOException exception) {
            LOGGER.warn("[modelcache] failed pruning disk cache {}: {}", dir, exception.toString());
        }
        if (deleted > 0) {
            LOGGER.info("[modelcache] pruned stale disk blobs={}", deleted);
        }
    }

    private static void persistToDiskCache(String serverKey, String sha256, byte[] data) {
        try {
            String key = isValidCacheKey(serverKey) ? serverKey : "local";
            Path dir = cacheDir(key);
            Files.createDirectories(dir);
            Files.write(dir.resolve(sha256 + ".bin"), data);
            ClientCacheQuota.touchFile(cacheRoot(), key, sha256);
            ClientCacheQuota.touchServerKey(cacheRoot(), key);
        } catch (Exception exception) {
            LOGGER.warn("[modelcache] could not persist asset cache {}: {}", sha256,
                    exception.toString());
        }
    }

    /** Runs one global quota pass; any unexpected failure is isolated from the client tick. */
    private static void maintainDiskQuota(Set<String> pinnedHashes) {
        maintainDiskQuota(currentServerKey, pinnedHashes);
    }

    private static void maintainDiskQuota(String serverKey, Set<String> pinnedHashes) {
        try {
            Set<String> pinned = pinnedHashes == null ? Set.of() : Set.copyOf(pinnedHashes);
            ClientCacheQuota.enforce(cacheRoot(), serverKey, DEFAULT_DISK_QUOTA_BYTES,
                    pinned, LOGGER);
        } catch (RuntimeException exception) {
            LOGGER.warn("[modelcache] disk quota maintenance failed: {}", exception.toString());
        }
    }

    /**
     * Debounces quota maintenance off the render thread. Asset streaming can apply several
     * packets per second; scanning the whole cache tree for each one used to stall reloads on the
     * client main thread. A single daemon worker coalesces bursts and never touches OpenGL state.
     */
    private static void requestQuotaMaintenance() {
        if (!isValidCacheKey(currentServerKey)) {
            return;
        }
        QUOTA_DIRTY.set(true);
        if (!QUOTA_RUNNING.compareAndSet(false, true)) {
            return;
        }
        try {
            CACHE_MAINTENANCE.execute(ClientModelCache::runQuotaMaintenance);
        } catch (RuntimeException exception) {
            QUOTA_RUNNING.set(false);
            LOGGER.warn("[modelcache] disk quota scheduling failed: {}", exception.toString());
        }
    }

    private static void runQuotaMaintenance() {
        try {
            while (QUOTA_DIRTY.getAndSet(false)) {
                String serverKey = currentServerKey;
                if (!isValidCacheKey(serverKey)) {
                    continue;
                }
                Set<String> pinned = Set.copyOf(ACTIVE_ASSETS.keySet());
                maintainDiskQuota(serverKey, pinned);
            }
        } finally {
            QUOTA_RUNNING.set(false);
            if (QUOTA_DIRTY.get()) {
                requestQuotaMaintenance();
            }
        }
    }
}