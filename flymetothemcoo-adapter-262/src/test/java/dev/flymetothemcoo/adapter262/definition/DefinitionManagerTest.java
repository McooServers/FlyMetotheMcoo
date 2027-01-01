package dev.flymetothemcoo.adapter262.definition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.adapter262.definition.DefinitionManager.ReloadReport;
import dev.flymetothemcoo.adapter262.definition.LoadedPack.PackAssetData;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleDefinitionRegistry;
import dev.flymetothemcoo.core.pack.PackAssetRef;
import dev.flymetothemcoo.core.pack.PackSecurity;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Hot-reload contract: empty state, SHA-256 asset index, per-pack isolation and deletion. */
class DefinitionManagerTest {
    private static final Logger LOGGER = LoggerFactory.getLogger("DefinitionManagerTest");
    private static final String DEFINITION_ID = "manager_test:sky_hopper";

    @BeforeEach
    @AfterEach
    void resetStaticSnapshot() {
        DefinitionManager.set(VehicleDefinitionRegistry.empty());
    }

    @Test
    void emptyPacksDirectoryLoadsZeroDefinitionsAndCreatesIt(@TempDir Path root) {
        ReloadReport report = DefinitionManager.reloadWithReport(root, LOGGER);

        assertEquals(0, report.loadedCount());
        assertEquals(0, report.errors().size());
        assertTrue(report.removedDefIds().isEmpty());
        assertTrue(report.registry().all().isEmpty());
        assertTrue(DefinitionManager.allAssets().isEmpty());
        assertTrue(DefinitionManager.allLangAssets().isEmpty());
        assertTrue(Files.isDirectory(root.resolve("flymetothemcoo/packs")));
    }

    @Test
    void validPackRegistersDefinitionAndContentAddressedAssets(@TempDir Path root) throws Exception {
        Path packs = packsDir(root);
        Path pack = packs.resolve("manager_pack.zip");
        writePack(pack);

        ReloadReport report = DefinitionManager.reloadWithReport(root, LOGGER);

        assertEquals(0, report.errors().size(), String.join(", ", report.errors()));
        assertEquals(1, report.loadedCount());
        VehicleDefinition definition = report.registry().get(DEFINITION_ID).orElseThrow();
        assertEquals("Manager Sky Hopper", definition.displayName());
        assertEquals("manager_test", definition.packId());
        assertTrue(definition.isDimensionAllowed("overworld"));

        List<PackAssetData> assets = DefinitionManager.allAssets();
        assertEquals(2, assets.size());
        PackAssetData model = assets.stream()
                .filter(asset -> PackAssetRef.KIND_MODEL.equals(asset.ref().kind()))
                .findFirst().orElseThrow();
        assertEquals("sky_hopper.bbmodel", model.ref().fileName());
        assertEquals(PackSecurity.sha256Hex(model.bytes()), model.ref().sha256());
        assertEquals(model.bytes().length, model.ref().sizeBytes());

        PackAssetData resolved = DefinitionManager.assetBySha256(model.ref().sha256()).orElseThrow();
        assertEquals(model.ref(), resolved.ref());
        assertTrue(DefinitionManager.assetBySha256("0".repeat(64)).isEmpty());
        assertTrue(DefinitionManager.assetBySha256(null).isEmpty());
    }

    @Test
    void repeatedReloadReusesUnchangedPackSnapshotAndReparsesChangedArchive(@TempDir Path root)
            throws Exception {
        Path pack = packsDir(root).resolve("manager_pack.zip");
        writePack(pack);

        ReloadReport first = DefinitionManager.reloadWithReport(root, LOGGER);
        assertEquals(0, first.errors().size());
        VehicleDefinition firstDefinition = first.registry().get(DEFINITION_ID).orElseThrow();
        PackAssetData firstModel = DefinitionManager.allAssets().stream()
                .filter(asset -> PackAssetRef.KIND_MODEL.equals(asset.ref().kind()))
                .findFirst().orElseThrow();

        // Unchanged archive bytes must reuse the already validated LoadedPack snapshot instead
        // of decompressing/parsing every JSONC/bbmodel on every admin reload.
        ReloadReport second = DefinitionManager.reloadWithReport(root, LOGGER);
        assertEquals(0, second.errors().size());
        assertEquals(1, second.loadedCount());
        assertSame(firstDefinition, second.registry().get(DEFINITION_ID).orElseThrow());
        assertSame(firstModel.bytes(), DefinitionManager.assetBySha256(
                firstModel.ref().sha256()).orElseThrow().bytes());

        // Same path, different content must still be fully re-validated and atomically replaced.
        writePack(pack, vehicleJson().replace("Manager Sky Hopper", "Manager Sky Hopper Mk2"));
        ReloadReport third = DefinitionManager.reloadWithReport(root, LOGGER);
        assertEquals(0, third.errors().size());
        VehicleDefinition updated = third.registry().get(DEFINITION_ID).orElseThrow();
        assertNotSame(firstDefinition, updated);
        assertEquals("Manager Sky Hopper Mk2", updated.displayName());
    }

    @Test
    void corruptSiblingIsIsolatedAndFailedPackKeepsItsPreviousSnapshot(@TempDir Path root)
            throws Exception {
        Path packs = packsDir(root);
        Path good = packs.resolve("a_good.zip");
        Path broken = packs.resolve("b_broken.zip");
        writePack(good);
        Files.writeString(broken, "not-a-zip-archive", StandardCharsets.UTF_8);

        ReloadReport first = DefinitionManager.reloadWithReport(root, LOGGER);
        assertEquals(1, first.loadedCount());
        assertEquals(1, first.errors().size());
        VehicleDefinition original = first.registry().get(DEFINITION_ID).orElseThrow();
        assertEquals("Manager Sky Hopper", original.displayName());
        assertEquals(2, DefinitionManager.allAssets().size());

        Files.writeString(good, "not-a-zip-any-more", StandardCharsets.UTF_8);
        ReloadReport second = DefinitionManager.reloadWithReport(root, LOGGER);

        assertEquals(1, second.loadedCount());
        // Both archives are now unreadable, but the good pack keeps its previous snapshot.
        assertEquals(2, second.errors().size());
        assertEquals(original, second.registry().get(DEFINITION_ID).orElseThrow());
        assertEquals(2, DefinitionManager.allAssets().size());
    }

    @Test
    void deletedPackReportsRemovedDefinitionsAndDropsAssets(@TempDir Path root) throws Exception {
        Path packs = packsDir(root);
        Path pack = packs.resolve("manager_pack.zip");
        writePack(pack);
        assertEquals(1, DefinitionManager.reloadWithReport(root, LOGGER).loadedCount());

        Files.delete(pack);
        ReloadReport removed = DefinitionManager.reloadWithReport(root, LOGGER);

        assertEquals(Set.of(DEFINITION_ID), removed.removedDefIds());
        assertFalse(removed.registry().contains(DEFINITION_ID));
        assertEquals(0, removed.loadedCount());
        assertTrue(DefinitionManager.allAssets().isEmpty());
        assertTrue(DefinitionManager.assetBySha256("0".repeat(64)).isEmpty());
    }

    @Test
    void legacyVehicleFoldersAreIgnoredAndDoNotPolluteTheRegistry(@TempDir Path root)
            throws Exception {
        Path legacy = root.resolve("flymetothemcoo/vehicles/legacy");
        Files.createDirectories(legacy);
        Files.writeString(legacy.resolve("vehicle.json"), vehicleJson()
                .replace(DEFINITION_ID, "manager_test:legacy"), StandardCharsets.UTF_8);
        writePack(packsDir(root).resolve("manager_pack.zip"));

        ReloadReport report = DefinitionManager.reloadWithReport(root, LOGGER);

        assertEquals(0, report.errors().size(), String.join(", ", report.errors()));
        assertEquals(1, report.loadedCount());
        assertTrue(report.registry().contains(DEFINITION_ID));
        assertFalse(report.registry().contains("manager_test:legacy"));
        assertEquals(2, DefinitionManager.allAssets().size());
    }

    private static Path packsDir(Path root) throws Exception {
        Path packs = root.resolve("flymetothemcoo/packs");
        Files.createDirectories(packs);
        return packs;
    }

    private static void writePack(Path pack) throws Exception {
        writePack(pack, vehicleJson());
    }

    private static void writePack(Path pack, String vehicleJson) throws Exception {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("manifest.jsonc", manifestJson().getBytes(StandardCharsets.UTF_8));
        entries.put("vehicle.jsonc", vehicleJson.getBytes(StandardCharsets.UTF_8));
        entries.put("models/sky_hopper.bbmodel",
                bbmodelJson().getBytes(StandardCharsets.UTF_8));
        entries.put("textures/sky_hopper.png", minimalPng(4, 4, (byte) 0x21));
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(pack),
                StandardCharsets.UTF_8)) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                zos.putNextEntry(new ZipEntry(entry.getKey()));
                zos.write(entry.getValue());
                zos.closeEntry();
            }
        }
    }

    private static String manifestJson() {
        return """
                {
                  "pack_format": 1,
                  "pack_id": "manager_test",
                  "version": "1.0.0",
                  "name": "Manager Test Pack",
                  "author": "Test Author",
                  "license": "GPL-3.0-only",
                  "vehicle_type": "AIR",
                  "entry": "vehicle.jsonc"
                }
                """;
    }

    private static String vehicleJson() {
        return """
                {
                  "schema_version": 3,
                  "id": "manager_test:sky_hopper",
                  "type": "AIR",
                  "display": { "name": "Manager Sky Hopper" },
                  "model": {
                    "file": "sky_hopper.bbmodel",
                    "textures": [ { "name": "sky_hopper.png", "file": "sky_hopper.png" } ]
                  },
                  "proxy": {
                    "entity": "minecraft:happy_ghast",
                    "baby": true,
                    "owner_only": true
                  },
                  "research": { "levels": 1 },
                  "craft": { "materials": [ { "item": "minecraft:bamboo", "count": 4 } ] },
                  "repair": {
                    "materials": [ { "item": "minecraft:bamboo", "count": 2 } ],
                    "health_per_batch": 50.0
                  },
                  "fuel_system": {
                    "enabled": true,
                    "capacity": 100,
                    "blocks_per_fuel": 40,
                    "accepted": "vanilla_furnace_fuel"
                  }
                }
                """;
    }

    private static String bbmodelJson() {
        return """
                {
                  "meta": { "format_version": "4.5", "model_format": "free", "box_uv": false },
                  "resolution": { "width": 16, "height": 16 },
                  "elements": [],
                  "outliner": [],
                  "textures": [
                    { "uuid": "11111111-1111-1111-1111-111111111111", "id": "0",
                      "name": "sky_hopper.png", "width": 4, "height": 4,
                      "uv_width": 16, "uv_height": 16 }
                  ]
                }
                """;
    }

    private static byte[] minimalPng(int width, int height, byte fill) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A});
        ByteBuffer ihdr = ByteBuffer.allocate(13);
        ihdr.putInt(width).putInt(height).put((byte) 8).put((byte) 6).put((byte) 0).put((byte) 0)
                .put((byte) 0);
        writeChunk(out, "IHDR", ihdr.array());

        byte[] raw = new byte[height * (1 + width * 4)];
        for (int y = 0; y < height; y++) {
            int row = y * (1 + width * 4);
            for (int x = 0; x < width; x++) {
                int pixel = row + 1 + x * 4;
                raw[pixel] = fill;
                raw[pixel + 1] = fill;
                raw[pixel + 2] = fill;
                raw[pixel + 3] = (byte) 0xFF;
            }
        }
        Deflater deflater = new Deflater();
        deflater.setInput(raw);
        deflater.finish();
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        byte[] buffer = new byte[256];
        while (!deflater.finished()) {
            compressed.write(buffer, 0, deflater.deflate(buffer));
        }
        deflater.end();
        writeChunk(out, "IDAT", compressed.toByteArray());
        writeChunk(out, "IEND", new byte[0]);
        return out.toByteArray();
    }

    private static void writeChunk(ByteArrayOutputStream out, String type, byte[] data) {
        byte[] typeBytes = type.getBytes(StandardCharsets.US_ASCII);
        out.write(ByteBuffer.allocate(4).putInt(data.length).array(), 0, 4);
        out.write(typeBytes, 0, typeBytes.length);
        out.write(data, 0, data.length);
        CRC32 crc = new CRC32();
        crc.update(typeBytes);
        crc.update(data);
        out.write(ByteBuffer.allocate(4).putInt((int) crc.getValue()).array(), 0, 4);
    }
}