package dev.flymetothemcoo.adapter262.client.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.adapter262.net.VehicleProtocol.AssetDataPayload;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.ManifestPayload;
import dev.flymetothemcoo.core.pack.AssetIndexEntry;
import dev.flymetothemcoo.core.pack.PackAssetRef;
import dev.flymetothemcoo.core.pack.PackSecurity;
import dev.flymetothemcoo.core.render.LightDefinition;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

class ClientModelCacheTest {
    private static final Logger LOGGER = LoggerFactory.getLogger("ClientModelCacheTest");
    private static final String KEY_A = "a".repeat(16);
    private static final String KEY_B = "b".repeat(16);
    private static final String KEY_C = "c".repeat(16);
    private static final long KIB = 1024L;
    private static final String LIGHTS_JSON = """
            {
              "objectName": "mustang",
              "color": "E8F4FF",
              "brightnessAnimations": [
                {"variable": "headlight", "animationType": "visibility"}
              ],
              "blendableComponents": [
                {"pos": [-0.8, 0.4, 3.2], "axis": [0, 0, 1],
                 "flareWidth": 0.3, "flareHeight": 0.3,
                 "beamDiameter": 3, "beamLength": 10}
              ]
            }
            """;

    @BeforeEach
    @AfterEach
    void resetSessionState() {
        ClientModelCache.clear(null);
    }

    @Test
    void repeatedManifestReusesParsedLangLightsAndSoundWithoutReparse() {
        byte[] lang = "{\"pack.a.name\":\"Alpha\"}".getBytes(StandardCharsets.UTF_8);
        byte[] lights = LIGHTS_JSON.getBytes(StandardCharsets.UTF_8);
        byte[] sound = new byte[] {1, 2, 3, 4};
        String langSha = PackSecurity.sha256Hex(lang);
        String lightsSha = PackSecurity.sha256Hex(lights);
        String soundSha = PackSecurity.sha256Hex(sound);
        List<AssetIndexEntry> assets = List.of(
                new AssetIndexEntry(langSha, PackAssetRef.KIND_LANG, "en_us.json", lang.length),
                new AssetIndexEntry(lightsSha, PackAssetRef.KIND_LIGHTS, "mustang_lights.json",
                        lights.length),
                new AssetIndexEntry(soundSha, PackAssetRef.KIND_SOUND, "engine.ogg",
                        sound.length));

        ClientModelCache.accept(null, new ManifestPayload(1L, "", List.of(), assets));
        ClientModelCache.acceptAsset(null, new AssetDataPayload(
                langSha, PackAssetRef.KIND_LANG, "en_us.json", lang));
        ClientModelCache.acceptAsset(null, new AssetDataPayload(
                lightsSha, PackAssetRef.KIND_LIGHTS, "mustang_lights.json", lights));
        ClientModelCache.acceptAsset(null, new AssetDataPayload(
                soundSha, PackAssetRef.KIND_SOUND, "engine.ogg", sound));

        List<LightDefinition> parsedLights = ClientModelCache.lightsFor(lightsSha);
        assertFalse(parsedLights.isEmpty());
        byte[] cachedSound = ClientModelCache.soundBlob(soundSha);
        int generation = ClientPackLangOverlay.generation();
        assertEquals("Alpha", ClientPackLangOverlay.resolve("pack.a.name", "en_us", "fallback"));

        // A reload with the same asset hashes but a fresh manifest version must reuse every
        // content-addressed artifact: no lang JSON reparse/rebuild, no light reparse, no sound
        // replacement.
        ClientModelCache.accept(null, new ManifestPayload(2L, "", List.of(), assets));
        assertEquals(generation, ClientPackLangOverlay.generation());
        assertSame(parsedLights, ClientModelCache.lightsFor(lightsSha));
        assertSame(cachedSound, ClientModelCache.soundBlob(soundSha));

        // Pruning still drops removed assets; re-adding parses only the new active payload.
        List<AssetIndexEntry> soundOnly = List.of(assets.get(2));
        ClientModelCache.accept(null, new ManifestPayload(3L, "", List.of(), soundOnly));
        assertTrue(ClientPackLangOverlay.generation() > generation);
        assertTrue(ClientModelCache.lightsFor(lightsSha).isEmpty());
        assertSame(cachedSound, ClientModelCache.soundBlob(soundSha));
    }

    @Test
    void defaultQuotaIs256MiB() {
        assertEquals(256L * 1024 * 1024, ClientModelCache.DEFAULT_DISK_QUOTA_BYTES);
    }

    @Test
    void underQuotaKeepsEveryBlob(@TempDir Path root) throws IOException {
        blob(root, KEY_A, sha(1), 1024);
        blob(root, KEY_B, sha(2), 1024);

        ClientCacheQuota.Result result = ClientCacheQuota.enforce(root, KEY_B, 4 * KIB, Set.of(), LOGGER);

        assertEquals(0, result.evictedFiles());
        assertEquals(2 * KIB, result.remainingBytes());
        assertTrue(Files.isRegularFile(root.resolve(KEY_A).resolve(sha(1) + ".bin")));
        assertTrue(Files.isRegularFile(root.resolve(KEY_B).resolve(sha(2) + ".bin")));
    }

    @Test
    void oldestServerIsEvictedFirstAndItsEmptyDirectoryIsRemoved(@TempDir Path root) throws IOException {
        long base = System.currentTimeMillis() - 10_000_000L;
        Path oldDir = Files.createDirectories(root.resolve(KEY_A));
        for (int index = 0; index < 3; index++) {
            Path file = blob(root, KEY_A, sha(10 + index), 1024);
            Files.setLastModifiedTime(file, FileTime.fromMillis(base + index));
        }
        Files.setLastModifiedTime(oldDir, FileTime.fromMillis(base));
        Path newDir = Files.createDirectories(root.resolve(KEY_B));
        blob(root, KEY_B, sha(20), 1024);
        blob(root, KEY_B, sha(21), 1024);
        Files.setLastModifiedTime(newDir, FileTime.fromMillis(base + 5_000L));

        ClientCacheQuota.Result result = ClientCacheQuota.enforce(root, KEY_B, 2 * KIB, Set.of(), LOGGER);

        assertEquals(3, result.evictedFiles());
        assertEquals(3 * KIB, result.evictedBytes());
        assertEquals(2 * KIB, result.remainingBytes());
        assertFalse(Files.exists(root.resolve(KEY_A)));
        assertTrue(Files.isRegularFile(root.resolve(KEY_B).resolve(sha(20) + ".bin")));
        assertTrue(Files.isRegularFile(root.resolve(KEY_B).resolve(sha(21) + ".bin")));
    }

    @Test
    void touchingAnOldServerProtectsItFromEviction(@TempDir Path root) throws IOException {
        long base = System.currentTimeMillis() - 10_000_000L;
        Path dirA = Files.createDirectories(root.resolve(KEY_A));
        blob(root, KEY_A, sha(30), 1024);
        blob(root, KEY_A, sha(31), 1024);
        Files.setLastModifiedTime(dirA, FileTime.fromMillis(base));
        Path dirB = Files.createDirectories(root.resolve(KEY_B));
        blob(root, KEY_B, sha(32), 1024);
        blob(root, KEY_B, sha(33), 1024);
        Files.setLastModifiedTime(dirB, FileTime.fromMillis(base + 1_000L));

        assertTrue(ClientCacheQuota.touchServerKey(root, KEY_A));
        ClientCacheQuota.Result result = ClientCacheQuota.enforce(root, KEY_C, 2 * KIB, Set.of(), LOGGER);

        assertEquals(2, result.evictedFiles());
        assertEquals(2 * KIB, result.remainingBytes());
        assertTrue(Files.isRegularFile(root.resolve(KEY_A).resolve(sha(30) + ".bin")));
        assertTrue(Files.isRegularFile(root.resolve(KEY_A).resolve(sha(31) + ".bin")));
        assertFalse(Files.exists(root.resolve(KEY_B)));
    }

    @Test
    void withinCurrentServerOldestUnpinnedFileIsEvicted(@TempDir Path root) throws IOException {
        long base = System.currentTimeMillis() - 10_000_000L;
        Path oldest = blob(root, KEY_C, sha(40), 1024);
        Path middle = blob(root, KEY_C, sha(41), 1024);
        Path newest = blob(root, KEY_C, sha(42), 1024);
        Files.setLastModifiedTime(oldest, FileTime.fromMillis(base));
        Files.setLastModifiedTime(middle, FileTime.fromMillis(base + 1_000L));
        Files.setLastModifiedTime(newest, FileTime.fromMillis(base + 2_000L));

        ClientCacheQuota.Result result = ClientCacheQuota.enforce(root, KEY_C, 2 * KIB,
                Set.of(sha(42)), LOGGER);

        assertEquals(1, result.evictedFiles());
        assertEquals(1 * KIB, result.evictedBytes());
        assertEquals(2 * KIB, result.remainingBytes());
        assertFalse(Files.exists(oldest));
        assertTrue(Files.isRegularFile(middle));
        assertTrue(Files.isRegularFile(newest));
    }

    @Test
    void pinnedBlobsAreRetainedEvenWhenTheyExceedTheQuota(@TempDir Path root) throws IOException {
        blob(root, KEY_C, sha(50), 1024);
        blob(root, KEY_C, sha(51), 1024);

        ClientCacheQuota.Result result = ClientCacheQuota.enforce(root, KEY_C, KIB,
                Set.of(sha(50), sha(51)), LOGGER);

        assertEquals(0, result.evictedFiles());
        assertEquals(2 * KIB, result.remainingBytes());
        assertEquals(2, result.pinnedRetainedFiles());
        assertTrue(Files.isRegularFile(root.resolve(KEY_C).resolve(sha(50) + ".bin")));
        assertTrue(Files.isRegularFile(root.resolve(KEY_C).resolve(sha(51) + ".bin")));
    }

    @Test
    void corruptTreeAndMissingRootAreTolerated(@TempDir Path root) throws IOException {
        ClientCacheQuota.Result missing = ClientCacheQuota.enforce(root.resolve("missing"), KEY_A,
                KIB, Set.of(), LOGGER);
        assertEquals(0, missing.evictedFiles());

        Path plainFile = Files.write(root.resolve("plain-file"), new byte[] {1, 2, 3});
        ClientCacheQuota.Result notDirectory = ClientCacheQuota.enforce(plainFile, KEY_A,
                KIB, Set.of(), LOGGER);
        assertEquals(0, notDirectory.evictedFiles());

        Path keyDir = Files.createDirectories(root.resolve(KEY_C));
        blob(root, KEY_C, sha(60), 512);
        Files.write(keyDir.resolve("not-a-sha.bin"), new byte[64]);
        Files.write(keyDir.resolve(".bin"), new byte[64]);
        Files.createDirectories(keyDir.resolve("nested.bin"));
        Files.write(root.resolve(KEY_A), new byte[] {9});

        ClientCacheQuota.Result tolerated = ClientCacheQuota.enforce(root, KEY_C, KIB, Set.of(), LOGGER);

        assertEquals(0, tolerated.evictedFiles());
        assertEquals(512, tolerated.remainingBytes());
        assertTrue(Files.isRegularFile(keyDir.resolve(sha(60) + ".bin")));
        assertTrue(Files.isRegularFile(keyDir.resolve("not-a-sha.bin")));
    }

    @Test
    void touchRefreshesServerAndFileTimestamps(@TempDir Path root) throws IOException {
        long base = System.currentTimeMillis() - 10_000_000L;
        Path dir = Files.createDirectories(root.resolve(KEY_A));
        Path file = blob(root, KEY_A, sha(70), 128);
        Files.setLastModifiedTime(dir, FileTime.fromMillis(base));
        Files.setLastModifiedTime(file, FileTime.fromMillis(base));

        assertTrue(ClientCacheQuota.touchServerKey(root, KEY_A));
        assertTrue(ClientCacheQuota.touchFile(root, KEY_A, sha(70)));

        assertTrue(Files.getLastModifiedTime(dir).toMillis() > base);
        assertTrue(Files.getLastModifiedTime(file).toMillis() > base);
    }

    private static Path blob(Path root, String serverKey, String sha256, int bytes) throws IOException {
        Path dir = Files.createDirectories(root.resolve(serverKey));
        Path file = dir.resolve(sha256 + ".bin");
        Files.write(file, new byte[bytes]);
        return file;
    }

    private static String sha(int value) {
        return String.format("%064x", value);
    }
}
