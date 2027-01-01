package dev.flymetothemcoo.adapter262.definition;

import dev.flymetothemcoo.adapter262.definition.LoadedPack.PackAssetData;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleDefinitionRegistry;
import dev.flymetothemcoo.core.pack.PackAssetRef;
import dev.flymetothemcoo.core.pack.PackReloadPlanner;
import dev.flymetothemcoo.core.pack.PackSecurity;
import dev.flymetothemcoo.core.pack.PackReloadPlanner.EntryResult;
import dev.flymetothemcoo.core.pack.PackReloadPlanner.PlanResult;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;

/**
 * Loads 1-pack-1-vehicle {@code .zip} packs under {@code config/flymetothemcoo/packs/*.zip} with
 * single-pack error isolation and atomic per-pack snapshot replacement.
 *
 * <p>The legacy {@code config/flymetothemcoo/vehicles/<id>/vehicle.json} folder format is no longer
 * loaded. If a non-empty folder is still present, reload logs one migration warning and ignores it;
 * the empty-pack state is valid and the Garage renders its empty-state guidance.</p>
 */
public final class DefinitionManager {
    private static volatile VehicleDefinitionRegistry current = VehicleDefinitionRegistry.empty();
    private static volatile Map<String, LoadedPack> currentPacksBySource = Map.of();
    private static volatile Map<String, LoadedPack> currentPacksByDefId = Map.of();
    private static volatile Map<String, PackAssetData> currentAssetsBySha256 = Map.of();
    private static volatile boolean legacyWarningLogged;
    /**
     * Per-archive parse cache keyed by normalized path and raw archive SHA-256. A reload with many
     * unchanged packs reuses the already validated snapshot instead of decompressing and reparsing
     * every ZIP, JSONC file and .bbmodel collision pass on the server thread.
     */
    private static final Map<Path, CachedPack> PACK_CACHE = new HashMap<>();

    private record CachedPack(String sha256, PackReloadPlanner.EntryResult<LoadedPack> result) {
    }

    private DefinitionManager() {
    }

    public record ReloadReport(
            VehicleDefinitionRegistry registry,
            Set<String> removedDefIds,
            List<String> errors,
            int loadedCount,
            List<String> warnings) {
        public ReloadReport {
            errors = errors == null ? List.of() : List.copyOf(errors);
            warnings = warnings == null ? List.of() : List.copyOf(warnings);
        }

        /** Compatibility constructor for callers that do not carry non-fatal warnings. */
        public ReloadReport(VehicleDefinitionRegistry registry, Set<String> removedDefIds,
                            List<String> errors, int loadedCount) {
            this(registry, removedDefIds, errors, loadedCount, List.of());
        }
    }

    public static VehicleDefinitionRegistry current() {
        return current;
    }

    /** Creates {@code config/flymetothemcoo/packs/} when it is missing. */
    public static void ensurePacksDirectory(Path configRoot, Logger logger) {
        ensureDirectory(configRoot.resolve(FlyMeToTheMcoo.MOD_ID).resolve("packs"), logger);
    }

    public static synchronized VehicleDefinitionRegistry reload(Path configRoot, Logger logger) {
        return reloadWithReport(configRoot, logger).registry();
    }

    public static synchronized ReloadReport reloadWithReport(Path configRoot, Logger logger) {
        List<EntryResult<LoadedPack>> scanned = new ArrayList<>();

        Path packsDir = configRoot.resolve(FlyMeToTheMcoo.MOD_ID).resolve("packs");
        ensurePacksDirectory(configRoot, logger);
        List<Path> zipFiles = new ArrayList<>();
        if (Files.isDirectory(packsDir)) {
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(packsDir,
                    path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip"))) {
                stream.forEach(zipFiles::add);
            } catch (IOException exception) {
                logger.error("Failed to scan vehicle pack directory {}", packsDir, exception);
            }
        }
        zipFiles.sort(Comparator.comparing(path -> path.getFileName().toString().toLowerCase(Locale.ROOT)));
        Set<Path> scannedPaths = new HashSet<>();
        for (Path zipFile : zipFiles) {
            Path cacheKey = zipFile.toAbsolutePath().normalize();
            scannedPaths.add(cacheKey);
            String digest = archiveSha256(zipFile);
            CachedPack cached = PACK_CACHE.get(cacheKey);
            EntryResult<LoadedPack> result;
            if (digest != null && cached != null && digest.equals(cached.sha256())) {
                result = cached.result();
            } else {
                result = PackZipLoader.loadZip(zipFile, logger);
                if (digest != null) {
                    PACK_CACHE.put(cacheKey, new CachedPack(digest, result));
                }
            }
            if (result.succeeded()) {
                logger.info("event=pack.loaded pack={} id={} type={} assets={}",
                        zipFile.getFileName(), result.definitionId(),
                        result.value().definition().type(), result.value().assets().size());
            } else {
                logger.error("event=pack.isolated pack={} detail={}", zipFile.getFileName(), result.error());
            }
            scanned.add(result);
        }
        PACK_CACHE.keySet().retainAll(scannedPaths);

        warnLegacyDirectoryOnce(configRoot, logger);

        PlanResult<LoadedPack> plan = PackReloadPlanner.merge(
                currentPacksBySource, pack -> pack.definition().id(), scanned);
        for (String error : plan.errors()) {
            logger.warn("event=pack.isolated detail={}", error);
        }

        Map<String, VehicleDefinition> defs = new LinkedHashMap<>();
        Map<String, PackAssetData> bySha = new LinkedHashMap<>();
        for (LoadedPack pack : plan.nextByDefId().values()) {
            defs.put(pack.definition().id(), pack.definition());
            for (PackAssetData asset : pack.assets()) {
                bySha.putIfAbsent(asset.ref().sha256(), asset);
            }
        }

        long version = System.currentTimeMillis();
        VehicleDefinitionRegistry nextRegistry = new VehicleDefinitionRegistry(defs, version);
        currentPacksBySource = plan.nextBySource();
        currentPacksByDefId = plan.nextByDefId();
        currentAssetsBySha256 = Collections.unmodifiableMap(bySha);
        current = nextRegistry;

        List<String> warnings = new ArrayList<>();
        for (LoadedPack pack : plan.nextByDefId().values()) {
            warnings.addAll(pack.warnings());
        }
        logger.info("Vehicle definitions reloaded: {} definition(s), {} pack asset(s), "
                        + "{} removed, {} error(s), {} warning(s), version {}",
                nextRegistry.size(), bySha.size(), plan.removedDefIds().size(),
                plan.errors().size(), warnings.size(), version);
        return new ReloadReport(nextRegistry, plan.removedDefIds(), plan.errors(),
                nextRegistry.size(), warnings);
    }

    public static synchronized void set(VehicleDefinitionRegistry registry) {
        current = registry;
        currentPacksBySource = Map.of();
        currentPacksByDefId = Map.of();
        currentAssetsBySha256 = Map.of();
        PACK_CACHE.clear();
    }

    /**
     * Returns every distributable asset ({@code MODEL}, {@code TEXTURE}, and {@code LANG}) across all
     * active packs. v3 asset distribution is content-addressed and includes language overlays.
     */
    public static List<PackAssetData> allAssets() {
        List<PackAssetData> result = new ArrayList<>();
        for (LoadedPack pack : currentPacksByDefId.values()) {
            result.addAll(pack.assets());
        }
        return Collections.unmodifiableList(result);
    }

    /** Language overlay assets. */
    public static List<PackAssetData> allLangAssets() {
        List<PackAssetData> result = new ArrayList<>();
        for (LoadedPack pack : currentPacksByDefId.values()) {
            for (PackAssetData asset : pack.assets()) {
                if (PackAssetRef.KIND_LANG.equals(asset.ref().kind())) {
                    result.add(asset);
                }
            }
        }
        return Collections.unmodifiableList(result);
    }

    public static Optional<PackAssetData> assetBySha256(String sha256) {
        return Optional.ofNullable(sha256 == null ? null : currentAssetsBySha256.get(sha256));
    }

    /**
     * Cheap content fingerprint of a pack archive. Streaming SHA-256 lets an unchanged pack keep
     * its validated snapshot while still detecting same-size rewrites and preserving error
     * isolation for changed archives. Returns {@code null} for non-regular/unreadable/oversized
     * paths so those still go through the authoritative loader validation.
     */
    private static String archiveSha256(Path zipFile) {
        try {
            if (Files.isSymbolicLink(zipFile) || !Files.isRegularFile(zipFile)) {
                return null;
            }
            long size = Files.size(zipFile);
            if (size <= 0L || size > PackSecurity.MAX_ZIP_BYTES) {
                return null;
            }
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[8192];
            try (InputStream input = Files.newInputStream(zipFile)) {
                int read;
                while ((read = input.read(buffer)) != -1) {
                    digest.update(buffer, 0, read);
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (IOException | NoSuchAlgorithmException | RuntimeException ignored) {
            return null;
        }
    }

    private static void ensureDirectory(Path dir, Logger logger) {
        try {
            if (!Files.exists(dir)) {
                Files.createDirectories(dir);
            }
        } catch (IOException exception) {
            logger.warn("Could not create packs directory {}: {}", dir, exception.toString());
        }
    }

    /**
     * Logs exactly once per JVM when the retired folder layout still exists, so admins can migrate
     * their definitions into {@code packs/*.zip} without the old files being silently loaded.
     */
    private static void warnLegacyDirectoryOnce(Path configRoot, Logger logger) {
        if (legacyWarningLogged) {
            return;
        }
        Path vehiclesDir = configRoot.resolve(FlyMeToTheMcoo.MOD_ID).resolve("vehicles");
        if (!Files.isDirectory(vehiclesDir)) {
            return;
        }
        legacyWarningLogged = true;
        int entries = 0;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(vehiclesDir)) {
            for (Path ignored : stream) {
                entries++;
                if (entries > 0) {
                    break;
                }
            }
        } catch (IOException exception) {
            entries = 1;
        }
        if (entries > 0) {
            logger.warn("event=pack.legacy_ignored dir={} action=migrate-to-zip "
                    + "detail=legacy vehicles/ folders are no longer loaded; place pack_format=1 "
                    + "zip files under config/{}/packs/ and run /flymetothemcoo reload",
                    vehiclesDir, FlyMeToTheMcoo.MOD_ID);
        } else {
            logger.info("event=pack.legacy_empty dir={} action=ignored", vehiclesDir);
        }
    }
}