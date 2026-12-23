package dev.flymetothemcoo.adapter262.definition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.adapter262.definition.DefinitionManager.ReloadReport;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.DefinitionAssetSummary;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.ManifestPayload;
import dev.flymetothemcoo.adapter262.server.VehicleService;
import dev.flymetothemcoo.core.PlayerProfile;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleDefinitionRegistry;
import dev.flymetothemcoo.core.VehicleInstance;
import dev.flymetothemcoo.core.ia.FuelEntry;
import dev.flymetothemcoo.core.ia.VehicleStat;
import dev.flymetothemcoo.core.pack.PackAssetRef;
import dev.flymetothemcoo.core.pack.PackCleanupPlan;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

class PackZipLoaderTest {
    private static final Logger LOGGER = LoggerFactory.getLogger("PackZipLoaderTest");

    @Test
    void loadsValidJsoncZipWithExternalPngAndMultiFuelAndIsolatesFailures(@TempDir Path root) throws Exception {
        DefinitionManager.set(dev.flymetothemcoo.core.VehicleDefinitionRegistry.empty());
        Path packsDir = root.resolve("flymetothemcoo/packs");
        Files.createDirectories(packsDir);

        byte[] pngA1 = minimalPng(4, 4, (byte) 0x10);
        byte[] pngB1 = minimalPng(4, 4, (byte) 0x40);
        Path packA = packsDir.resolve("pack_alpha.zip");
        Path packB = packsDir.resolve("pack_beta.zip");
        writeZip(packA, validManifestJsonc("t2test:alpha", "alpha.bbmodel", "alpha_tex.png",
                "[\"minecraft:coal\", \"minecraft:charcoal\"]"),
                "alpha.bbmodel", minimalBbmodel("alpha_tex.png"),
                "textures/alpha_tex.png", pngA1);
        writeZip(packB, validManifestJsonc("t2test:beta", "beta.bbmodel", "beta_tex.png",
                "\"vanilla_furnace_fuel\""),
                "beta.bbmodel", minimalBbmodel("beta_tex.png"),
                "textures/beta_tex.png", pngB1);

        ReloadReport first = DefinitionManager.reloadWithReport(root, LOGGER);
        assertEquals(0, first.errors().size());
        assertEquals(2, first.loadedCount());
        var alpha = first.registry().get("t2test:alpha").orElseThrow();
        assertEquals("FlyMe Test", alpha.author());
        assertEquals("GPL-3.0-only", alpha.license());
        assertEquals(List.of("minecraft:coal", "minecraft:charcoal"), alpha.acceptedFuels());
        assertEquals(4, DefinitionManager.allAssets().size());
        assertTrue(DefinitionManager.allAssets().stream()
                .anyMatch(a -> PackAssetRef.KIND_TEXTURE.equals(a.ref().kind())
                        && "alpha_tex.png".equals(a.ref().fileName())));

        // 2) Corrupt alpha.zip while updating beta.zip -> alpha retains snapshot, beta updates
        Files.writeString(packA, "not-a-zip-archive", StandardCharsets.UTF_8);
        byte[] pngB2 = minimalPng(4, 4, (byte) 0x99);
        writeZip(packB, validManifestJsonc("t2test:beta", "beta.bbmodel", "beta_tex.png",
                "\"minecraft:blaze_rod\""),
                "beta.bbmodel", minimalBbmodel("beta_tex.png"),
                "textures/beta_tex.png", pngB2);

        ReloadReport second = DefinitionManager.reloadWithReport(root, LOGGER);
        assertEquals(1, second.errors().size());
        assertEquals(2, second.loadedCount());
        assertTrue(second.registry().contains("t2test:alpha"));
        assertEquals(List.of("minecraft:blaze_rod"),
                second.registry().get("t2test:beta").orElseThrow().acceptedFuels());

        // 3) Delete pack_beta.zip -> reload reports t2test:beta in removedDefIds
        Files.deleteIfExists(packB);
        ReloadReport third = DefinitionManager.reloadWithReport(root, LOGGER);
        assertEquals(Set.of("t2test:beta"), third.removedDefIds());
        assertFalse(third.registry().contains("t2test:beta"));
        assertTrue(third.registry().contains("t2test:alpha"));
    }

    @Test
    void excessPackPresetsStillLoadWithNonFatalWarnings(@TempDir Path root) throws Exception {
        Path pack = root.resolve("preset_pack.zip");
        String base = validManifestJsonc("t2test:preset_pack", "p.bbmodel", "p.png",
                "\"vanilla_furnace_fuel\"");
        String presets = """
                  "tuning": {"presets": [
                    {"name": "T1"}, {"name": "T2"}, {"name": "T3"},
                    {"name": "T4"}, {"name": "T5"}, {"name": "T6"}
                  ]},
                  "appearance_presets": [
                    {"name": "A1"}, {"name": "A2"}, {"name": "A3"},
                    {"name": "A4"}, {"name": "A5"}, {"name": "A6"}
                  ]
                }
                """;
        String json = base.substring(0, base.lastIndexOf('}')) + presets;
        writeZip(pack, json, "p.bbmodel", minimalBbmodel("p.png"),
                "textures/p.png", minimalPng(2, 2, (byte) 0x20));

        var result = PackZipLoader.loadZip(pack, LOGGER);
        assertTrue(result.succeeded(), () -> "capped presets must not reject the pack: " + result.error());
        assertTrue(result.value().warnings().size() >= 2,
                "both lists must expose non-fatal cap warnings");
        assertEquals(4, result.value().definition().tuningPresets().size());
        assertEquals(4, result.value().definition().appearancePresets().size());

        Path packsDir = root.resolve("flymetothemcoo/packs");
        Files.createDirectories(packsDir);
        Files.move(pack, packsDir.resolve("preset_pack.zip"));
        DefinitionManager.set(VehicleDefinitionRegistry.empty());
        ReloadReport report = DefinitionManager.reloadWithReport(root, LOGGER);
        assertEquals(1, report.loadedCount());
        assertTrue(report.warnings().size() >= 2,
                "reload report must carry the non-fatal preset warnings");
    }

    @Test
    void rejectsPathTraversalAndMissingLicenseOrMaterials(@TempDir Path root) throws Exception {
        Path evilZip = root.resolve("evil.zip");
        Map<String, byte[]> evilEntries = new LinkedHashMap<>();
        evilEntries.put("../escape.txt", "pwnd".getBytes(StandardCharsets.UTF_8));
        evilEntries.put("vehicle.json", validManifestJsonc("t2test:evil", "e.bbmodel", "e.png",
                "\"vanilla_furnace_fuel\"").getBytes(StandardCharsets.UTF_8));
        writeRawZip(evilZip, evilEntries);
        var evilResult = PackZipLoader.loadZip(evilZip, LOGGER);
        assertFalse(evilResult.succeeded());

        Path missingMetaZip = root.resolve("missing_license.zip");
        writeZip(missingMetaZip, """
                {
                  "schema_version": 2,
                  "id": "t2test:no_license",
                  "type": "AIR",
                  "model": { "file": "n.bbmodel", "texture": "n.png" },
                  "research": { "levels": 1 },
                  "craft": { "materials": [ { "item": "minecraft:bamboo", "count": 4 } ] },
                  "repair": { "materials": [ { "item": "minecraft:bamboo", "count": 2 } ] },
                  "fuel_system": { "enabled": true, "accepted": "vanilla_furnace_fuel" }
                }
                """, "n.bbmodel", minimalBbmodel("n.png"), "textures/n.png", minimalPng(2, 2, (byte) 0x20));
        var metaResult = PackZipLoader.loadZip(missingMetaZip, LOGGER);
        assertFalse(metaResult.succeeded());
    }

    private static String validManifestJsonc(String id, String model, String texture, String acceptedFuelJson) {
        return """
                {
                  // JSONC pack manifest comment
                  "schema_version": 2,
                  "id": "%s",
                  "author": "FlyMe Test",
                  "license": "GPL-3.0-only",
                  "type": "AIR",
                  /* block comment */
                  "display": { "name": "Test %s" },
                  "model": { "file": "%s", "texture": "%s" },
                  "research": { "levels": 2 },
                  "craft": { "materials": [ { "item": "minecraft:bamboo", "count": 8 } ] },
                  "repair": { "materials": [ { "item": "minecraft:bamboo", "count": 4 } ] },
                  "fuel_system": { "enabled": true, "capacity": 100, "consumption": 1.0, "accepted": %s },
                }
                """.formatted(id, id, model, texture, acceptedFuelJson);
    }

    private static String minimalBbmodel(String textureName) {
        return """
                {
                  "meta": { "format_version": "4.5", "model_format": "free", "box_uv": false },
                  "resolution": { "width": 16, "height": 16 },
                  "elements": [],
                  "outliner": [],
                  "textures": [
                    { "uuid": "11111111-1111-1111-1111-111111111111", "id": "0", "name": "%s", "width": 4, "height": 4, "uv_width": 16, "uv_height": 16 }
                  ]
                }
                """.formatted(textureName);
    }

    private static void writeZip(Path zipPath, String jsonc, String modelName, String modelJson,
                                 String texEntry, byte[] pngBytes) throws Exception {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("vehicle.jsonc", jsonc.getBytes(StandardCharsets.UTF_8));
        entries.put(modelName, modelJson.getBytes(StandardCharsets.UTF_8));
        entries.put(texEntry, pngBytes);
        writeRawZip(zipPath, entries);
    }

    private static void writeRawZip(Path zipPath, Map<String, byte[]> entries) throws Exception {
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(zipPath), StandardCharsets.UTF_8)) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                zos.putNextEntry(new ZipEntry(entry.getKey()));
                zos.write(entry.getValue());
                zos.closeEntry();
            }
        }
    }

    private static byte[] minimalPng(int width, int height, byte fill) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A});
        ByteBuffer ihdr = ByteBuffer.allocate(13);
        ihdr.putInt(width).putInt(height).put((byte) 8).put((byte) 6).put((byte) 0).put((byte) 0).put((byte) 0);
        writeChunk(out, "IHDR", ihdr.array());

        byte[] raw = new byte[height * (1 + width * 4)];
        for (int y = 0; y < height; y++) {
            int row = y * (1 + width * 4);
            raw[row] = 0;
            for (int x = 0; x < width; x++) {
                int p = row + 1 + x * 4;
                raw[p] = fill;
                raw[p + 1] = fill;
                raw[p + 2] = fill;
                raw[p + 3] = (byte) 0xFF;
            }
        }
        Deflater deflater = new Deflater();
        deflater.setInput(raw);
        deflater.finish();
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        byte[] buf = new byte[256];
        while (!deflater.finished()) {
            compressed.write(buf, 0, deflater.deflate(buf));
        }
        deflater.end();
        writeChunk(out, "IDAT", compressed.toByteArray());
        writeChunk(out, "IEND", new byte[0]);
        return out.toByteArray();
    }

    private static void writeChunk(ByteArrayOutputStream out, String type, byte[] data) throws Exception {
        byte[] typeBytes = type.getBytes(StandardCharsets.US_ASCII);
        out.write(ByteBuffer.allocate(4).putInt(data.length).array());
        out.write(typeBytes);
        out.write(data);
        CRC32 crc = new CRC32();
        crc.update(typeBytes);
        crc.update(data);
        out.write(ByteBuffer.allocate(4).putInt((int) crc.getValue()).array());
    }

    @Test
    void loadsPackFormatV1SchemaV3ThirdPartyZipWithLangTagMaterialsAndCamera(@TempDir Path root)
            throws Exception {
        DefinitionManager.set(VehicleDefinitionRegistry.empty());
        Path packsDir = root.resolve("flymetothemcoo/packs");
        Files.createDirectories(packsDir);
        Path pack = packsDir.resolve("example_sky_hopper.zip");
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("manifest.jsonc", manifestV1().getBytes(StandardCharsets.UTF_8));
        entries.put("vehicle.jsonc", vehicleV3().getBytes(StandardCharsets.UTF_8));
        entries.put("models/sky_hopper.bbmodel", bbmodel410("sky_hopper.png")
                .getBytes(StandardCharsets.UTF_8));
        entries.put("textures/sky_hopper.png", minimalPng(4, 4, (byte) 0x33));
        entries.put("textures/sky_hopper_wing.png", minimalPng(4, 4, (byte) 0x34));
        entries.put("lang/zh_cn.json", """
                { "vehicle.example.sky_hopper.name": "天跃者" }
                """.getBytes(StandardCharsets.UTF_8));
        entries.put("lang/en_us.json", """
                { "vehicle.example.sky_hopper.name": "Sky Hopper" }
                """.getBytes(StandardCharsets.UTF_8));
        writeEntriesZip(pack, entries);

        var direct = PackZipLoader.loadZip(pack, LOGGER);
        assertTrue(direct.succeeded(), direct.error());
        assertEquals(5, direct.value().assets().size());

        ReloadReport report = DefinitionManager.reloadWithReport(root, LOGGER);
        assertEquals(0, report.errors().size(), String.join(", ", report.errors()));
        assertEquals(1, report.loadedCount());

        VehicleDefinition definition = report.registry().get("example:sky_hopper").orElseThrow();
        assertEquals("example", definition.packId());
        assertEquals("Sky Hopper", definition.displayName());
        assertEquals("vehicle.example.sky_hopper.name",
                definition.performanceSummary().get(VehicleDefinition.NAME_KEY_SUMMARY));
        assertEquals("AIRPLANE", definition.flightProfile());
        assertEquals(256.0, definition.maxAltitudeY(), 0.001);
        assertEquals(120f, definition.maxHealth(), 0.001f);
        assertTrue(definition.afterburner().enabled());
        assertEquals(1.5f, definition.afterburner().speedMultiplier(), 0.001f);
        assertEquals(2.0f, definition.afterburner().fuelMultiplier(), 0.001f);
        assertTrue(definition.flightSimulator().supported());
        assertEquals(0.72f, definition.seatCamera().eyeHeight(), 0.001f);
        assertEquals(3.0f, definition.seatCamera().thirdPersonDistance(), 0.001f);
        assertEquals(0.1f, definition.seatCamera().thirdPersonYOffset(), 0.001f);
        assertTrue(definition.seatCamera().mouseFlightEnabled());
        assertEquals(2.0f, definition.seatCamera().mouseFlightSensitivity(), 0.001f);
        assertEquals(2, definition.craftMaterials().size());
        assertTrue(definition.craftMaterials().get(1).isTag());
        assertEquals("#minecraft:planks", definition.craftMaterials().get(1).item());
        assertEquals(1, definition.repairMaterials().size());
        assertEquals(50f, definition.repairHealthPerBatch(), 0.001f);
        assertEquals(2, definition.fuelItems().size());
        assertTrue(definition.fuelItems().get(1).isTag());
        assertEquals("#minecraft:coals", definition.fuelItems().get(1).item());
        assertEquals(80f, definition.fuelItems().get(1).fuelValue(), 0.001f);
        assertEquals(2, definition.lang().size());
        assertEquals("天跃者", definition.lang().get("zh_cn").get("vehicle.example.sky_hopper.name"));
        assertEquals(0.032f, definition.iaProperties().get(VehicleStat.ENGINE_SPEED), 0.0001f);
        assertEquals(-1.0f, definition.iaProperties().get(VehicleStat.HUD), 0.0001f);
        assertEquals(1.0f, definition.iaProperties().get(VehicleStat.DIALS), 0.0001f);
        assertEquals(3, DefinitionManager.allAssets().stream()
                .filter(a -> !PackAssetRef.KIND_LANG.equals(a.ref().kind())).count());
        assertEquals(2, DefinitionManager.allLangAssets().size());
        assertEquals(2, DefinitionManager.allAssets().stream()
                .filter(a -> PackAssetRef.KIND_TEXTURE.equals(a.ref().kind()))
                .count());
        assertTrue(DefinitionManager.allLangAssets().stream()
                .allMatch(a -> PackAssetRef.KIND_LANG.equals(a.ref().kind())
                        && "example:sky_hopper".equals(a.ref().definitionId())));
    }

    @Test
    void rejectsAmbiguousManifestAmbiguousLegacyEntryAndMissingEntry(@TempDir Path root) throws Exception {
        Map<String, byte[]> ambiguousManifest = new LinkedHashMap<>();
        ambiguousManifest.put("manifest.json", manifestV1().getBytes(StandardCharsets.UTF_8));
        ambiguousManifest.put("manifest.jsonc", manifestV1().getBytes(StandardCharsets.UTF_8));
        ambiguousManifest.put("vehicle.jsonc", vehicleV3().getBytes(StandardCharsets.UTF_8));
        Path manifestZip = root.resolve("ambiguous_manifest.zip");
        writeEntriesZip(manifestZip, ambiguousManifest);
        assertTrue(PackZipLoader.loadZip(manifestZip, LOGGER).error().contains("AMBIGUOUS_MANIFEST"));

        Map<String, byte[]> ambiguousEntry = new LinkedHashMap<>();
        String legacyDefinition = vehicleV3().replace("\"schema_version\": 3", "\"schema_version\": 2");
        ambiguousEntry.put("vehicle.jsonc", legacyDefinition.getBytes(StandardCharsets.UTF_8));
        ambiguousEntry.put("vehicle.json", legacyDefinition.getBytes(StandardCharsets.UTF_8));
        ambiguousEntry.put("models/sky_hopper.bbmodel", bbmodel410("sky_hopper.png")
                .getBytes(StandardCharsets.UTF_8));
        ambiguousEntry.put("textures/sky_hopper.png", minimalPng(4, 4, (byte) 0x31));
        Path entryZip = root.resolve("ambiguous_entry.zip");
        writeEntriesZip(entryZip, ambiguousEntry);
        assertTrue(PackZipLoader.loadZip(entryZip, LOGGER).error().contains("AMBIGUOUS_ENTRY"));

        Map<String, byte[]> missingEntry = new LinkedHashMap<>();
        missingEntry.put("manifest.jsonc", manifestV1().getBytes(StandardCharsets.UTF_8));
        missingEntry.put("vehicle.json", vehicleV3().getBytes(StandardCharsets.UTF_8));
        missingEntry.put("models/sky_hopper.bbmodel", bbmodel410("sky_hopper.png")
                .getBytes(StandardCharsets.UTF_8));
        missingEntry.put("textures/sky_hopper.png", minimalPng(4, 4, (byte) 0x32));
        Path missingZip = root.resolve("missing_entry.zip");
        writeEntriesZip(missingZip, missingEntry);
        assertTrue(PackZipLoader.loadZip(missingZip, LOGGER).error().contains("ENTRY_MISSING"));

        Map<String, byte[]> namespaceMismatch = new LinkedHashMap<>();
        namespaceMismatch.put("manifest.jsonc", manifestV1().getBytes(StandardCharsets.UTF_8));
        namespaceMismatch.put("vehicle.jsonc", vehicleV3().replace("\"id\": \"example:sky_hopper\"",
                "\"id\": \"other:sky_hopper\"").getBytes(StandardCharsets.UTF_8));
        Path namespaceZip = root.resolve("namespace_mismatch.zip");
        writeEntriesZip(namespaceZip, namespaceMismatch);
        assertTrue(PackZipLoader.loadZip(namespaceZip, LOGGER).error()
                .contains("DEFINITION_ID_NAMESPACE_MISMATCH"));

        Map<String, byte[]> deprecatedScheduling = new LinkedHashMap<>();
        deprecatedScheduling.put("manifest.jsonc", manifestV1().getBytes(StandardCharsets.UTF_8));
        deprecatedScheduling.put("vehicle.jsonc", vehicleV3().replace("\"schema_version\": 3,",
                "\"schema_version\": 3,\n  \"time_seconds\": 5,").getBytes(StandardCharsets.UTF_8));
        Path schedulingZip = root.resolve("deprecated_scheduling.zip");
        writeEntriesZip(schedulingZip, deprecatedScheduling);
        assertTrue(PackZipLoader.loadZip(schedulingZip, LOGGER).error()
                .contains("DEPRECATED_SCHEDULING_FIELD"));
    }

    @Test
    void preservesPreviousSnapshotWhenPackFormatSchemaOrTypeIsRejected(@TempDir Path root)
            throws Exception {
        DefinitionManager.set(VehicleDefinitionRegistry.empty());
        Path packsDir = root.resolve("flymetothemcoo/packs");
        Files.createDirectories(packsDir);
        Path pack = packsDir.resolve("example_sky_hopper.zip");
        writeV1Pack(pack, vehicleV3());

        ReloadReport first = DefinitionManager.reloadWithReport(root, LOGGER);
        assertEquals(0, first.errors().size());
        String firstDescription = first.registry().get("example:sky_hopper").orElseThrow().description();
        assertFalse(firstDescription.isBlank());

        writeV1Pack(pack, vehicleV3().replace("\"schema_version\": 3", "\"schema_version\": 5"));
        ReloadReport newerSchema = DefinitionManager.reloadWithReport(root, LOGGER);
        assertEquals(1, newerSchema.errors().size());
        assertEquals(firstDescription,
                newerSchema.registry().get("example:sky_hopper").orElseThrow().description());

        Map<String, byte[]> futureFormat = new LinkedHashMap<>();
        futureFormat.put("manifest.jsonc", manifestV1().replace("\"pack_format\": 1",
                "\"pack_format\": 2").getBytes(StandardCharsets.UTF_8));
        futureFormat.put("vehicle.jsonc", vehicleV3().getBytes(StandardCharsets.UTF_8));
        futureFormat.put("models/sky_hopper.bbmodel", bbmodel410("sky_hopper.png")
                .getBytes(StandardCharsets.UTF_8));
        futureFormat.put("textures/sky_hopper.png", minimalPng(4, 4, (byte) 0x44));
        writeEntriesZip(pack, futureFormat);
        ReloadReport newerFormat = DefinitionManager.reloadWithReport(root, LOGGER);
        assertEquals(1, newerFormat.errors().size());
        assertTrue(newerFormat.errors().get(0).contains("PACK_FORMAT_UNSUPPORTED"));
        assertEquals(firstDescription,
                newerFormat.registry().get("example:sky_hopper").orElseThrow().description());

        Map<String, byte[]> typeMismatch = new LinkedHashMap<>();
        typeMismatch.put("manifest.jsonc", manifestV1().replace("\"vehicle_type\": \"AIR\"",
                "\"vehicle_type\": \"GROUND\"").getBytes(StandardCharsets.UTF_8));
        typeMismatch.put("vehicle.jsonc", vehicleV3().getBytes(StandardCharsets.UTF_8));
        typeMismatch.put("models/sky_hopper.bbmodel", bbmodel410("sky_hopper.png")
                .getBytes(StandardCharsets.UTF_8));
        typeMismatch.put("textures/sky_hopper.png", minimalPng(4, 4, (byte) 0x45));
        typeMismatch.put("textures/sky_hopper_wing.png", minimalPng(4, 4, (byte) 0x46));
        writeEntriesZip(pack, typeMismatch);
        ReloadReport mismatch = DefinitionManager.reloadWithReport(root, LOGGER);
        assertEquals(1, mismatch.errors().size());
        assertTrue(mismatch.errors().get(0).contains("VEHICLE_TYPE_MISMATCH"));
        assertEquals(firstDescription,
                mismatch.registry().get("example:sky_hopper").orElseThrow().description());
    }

    @Test
    void rejectsZipSymlinksAndIsolatesDuplicateDefinitionIdsByFilenameOrder(@TempDir Path root)
            throws Exception {
        DefinitionManager.set(VehicleDefinitionRegistry.empty());
        Path symlinkZip = root.resolve("symlink.zip");
        writeEntriesZip(symlinkZip, Map.of("link", "target".getBytes(StandardCharsets.UTF_8)));
        patchExternalAttributes(symlinkZip, "link", 0xA1FF0000);
        assertTrue(PackZipLoader.loadZip(symlinkZip, LOGGER).error().contains("symbolic link"));

        Path packsDir = root.resolve("flymetothemcoo/packs");
        Files.createDirectories(packsDir);
        writeV1Pack(packsDir.resolve("a_pack.zip"), vehicleV3().replace("轻型双翼飞行载具", "alpha"));
        writeV1Pack(packsDir.resolve("b_pack.zip"), vehicleV3().replace("轻型双翼飞行载具", "beta"));

        ReloadReport report = DefinitionManager.reloadWithReport(root, LOGGER);
        assertEquals(1, report.loadedCount());
        assertTrue(report.errors().stream().anyMatch(e -> e.contains("duplicate_definition_id")));
        assertEquals("alpha", report.registry().get("example:sky_hopper").orElseThrow().description());
    }

    @Test
    void toleratesUnknownPropertiesAndMigratesLegacyPackFormatZeroSchemaTwo(@TempDir Path root)
            throws Exception {
        Path pack = root.resolve("legacy.zip");
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("vehicle.json", legacyV2().getBytes(StandardCharsets.UTF_8));
        entries.put("n.bbmodel", minimalBbmodel("n.png").getBytes(StandardCharsets.UTF_8));
        entries.put("textures/n.png", minimalPng(4, 4, (byte) 0x55));
        writeEntriesZip(pack, entries);

        var result = PackZipLoader.loadZip(pack, LOGGER);
        assertTrue(result.succeeded(), result.error());
        VehicleDefinition definition = result.value().definition();
        assertEquals("t2test:legacy_hopper", definition.id());
        assertEquals(0.021f, definition.iaProperties().get(VehicleStat.ENGINE_SPEED), 0.0001f);
        assertEquals(0.97f, definition.iaProperties().get(VehicleStat.LAVA_FRICTION), 0.0001f);
        assertEquals("AIRPLANE", definition.flightProfile());
        assertTrue(definition.fuelItems().isEmpty());
        assertTrue(definition.acceptedFuels().contains("vanilla_furnace_fuel"));
    }

    @Test
    void d13RemovedPackClearsInstancesCraftSlotsUnlocksAndFavoritesWithZeroRefund(@TempDir Path root)
            throws Exception {
        DefinitionManager.set(VehicleDefinitionRegistry.empty());
        Path packsDir = root.resolve("flymetothemcoo/packs");
        Files.createDirectories(packsDir);
        Path pack = packsDir.resolve("example_sky_hopper.zip");
        writeV1Pack(pack, vehicleV3());
        assertEquals(1, DefinitionManager.reloadWithReport(root, LOGGER).loadedCount());

        UUID owner = UUID.randomUUID();
        VehicleInstance instance = VehicleInstance.create("example:sky_hopper", owner,
                120f, 100f, "minecraft:overworld", 0, 64, 0);
        PlayerProfile profile = new PlayerProfile(owner);
        profile.unlock("example:sky_hopper");
        profile.addSubmitted("example:sky_hopper", "minecraft:bamboo", 128);
        profile.setFavorite("example:sky_hopper", true);

        Files.delete(pack);
        ReloadReport removed = DefinitionManager.reloadWithReport(root, LOGGER);
        assertEquals(Set.of("example:sky_hopper"), removed.removedDefIds());
        assertFalse(removed.registry().contains("example:sky_hopper"));

        PackCleanupPlan.Result result = PackCleanupPlan.purgeRemovedDefinitions(
                removed.removedDefIds(), List.of(instance), List.of(profile));
        assertEquals(Set.of(instance.instanceId()), result.instanceIdsToRemove());
        assertEquals(1, result.craftSlotsCleared());
        assertEquals(1, result.unlocksRevoked());
        assertEquals(1, result.favoritesCleared());
        assertTrue(profile.submitted("example:sky_hopper").isEmpty());
        assertFalse(profile.isUnlocked("example:sky_hopper"));
        assertFalse(profile.isFavorite("example:sky_hopper"));
    }

    @Test
    void ignoresRetiredLegacyVehicleFoldersAndAcceptsAnEmptyPackDirectory(@TempDir Path root)
            throws Exception {
        DefinitionManager.set(VehicleDefinitionRegistry.empty());
        Path packsDir = root.resolve("flymetothemcoo/packs");
        Files.createDirectories(packsDir);
        Path pack = packsDir.resolve("example_sky_hopper.zip");
        writeV1Pack(pack, vehicleV3());

        Path legacyDir = root.resolve("flymetothemcoo/vehicles/legacy");
        Files.createDirectories(legacyDir);
        Files.writeString(legacyDir.resolve("vehicle.json"), vehicleV3()
                .replace("\"id\": \"example:sky_hopper\"", "\"id\": \"flymetothemcoo:legacy\""));

        ReloadReport report = DefinitionManager.reloadWithReport(root, LOGGER);
        assertEquals(0, report.errors().size(), String.join(", ", report.errors()));
        assertEquals(1, report.loadedCount());
        assertTrue(report.registry().contains("example:sky_hopper"));
        assertFalse(report.registry().contains("flymetothemcoo:legacy"));
        assertEquals(3, DefinitionManager.allAssets().stream()
                .filter(a -> !PackAssetRef.KIND_LANG.equals(a.ref().kind())).count());

        Files.deleteIfExists(pack);
        ReloadReport empty = DefinitionManager.reloadWithReport(root, LOGGER);
        assertEquals(0, empty.loadedCount());
        assertEquals(0, empty.errors().size());
        assertTrue(empty.registry().all().isEmpty());
    }

    @Test
    void loadsAndValidatesSoundAndLightsAssets(@TempDir Path root) throws Exception {
        Path packsDir = root.resolve("flymetothemcoo/packs");
        Files.createDirectories(packsDir);
        Path pack = packsDir.resolve("example_heli.zip");
        writeActuatorPack(pack, lightsJson(), oggBytes(1));

        var result = PackZipLoader.loadZip(pack, LOGGER);
        assertTrue(result.succeeded(), result.error());
        VehicleDefinition definition = result.value().definition();
        assertEquals(VehicleDefinition.FLIGHT_PROFILE_HELICOPTER, definition.flightProfile());
        assertEquals(30.0f, definition.engineReactionSpeed(), 0.001f);
        assertEquals(1, definition.actuators().doorCount());
        assertEquals("door_open", definition.actuators().doors().get(0).openSound());
        assertTrue(definition.actuators().lights().enabled());
        assertEquals("lights/vehicle.json",
                definition.actuators().lights().definitionFile());
        assertEquals(1, definition.render().propellerBlurs().size());
        assertEquals(1, definition.sound().loopProfile().bands().size());

        assertEquals(3, result.value().assets().stream()
                .filter(asset -> PackAssetRef.KIND_SOUND.equals(asset.ref().kind())).count());
        assertEquals(1, result.value().assets().stream()
                .filter(asset -> PackAssetRef.KIND_LIGHTS.equals(asset.ref().kind())).count());

        DefinitionManager.set(VehicleDefinitionRegistry.empty());
        ReloadReport report = DefinitionManager.reloadWithReport(root, LOGGER);
        assertEquals(0, report.errors().size(), String.join(", ", report.errors()));
        ManifestPayload manifest = VehicleService.buildManifest("0123456789abcdef");
        DefinitionAssetSummary summary = manifest.definitions().stream()
                .filter(def -> "example:sky_hopper".equals(def.id()))
                .findFirst().orElseThrow();
        assertFalse(summary.lightsSha256().isEmpty(),
                "manifest must wire the lights JSON hash to the definition");
        assertEquals(1, summary.soundAssetHashes().get("heli_loop").size());
        assertFalse(summary.soundAssetHashes().isEmpty(),
                "manifest must wire logical sound keys to content hashes");

        Path badSound = root.resolve("example_bad_sound.zip");
        writeActuatorPack(badSound, lightsJson(), new byte[] {1, 2, 3, 4});
        var badSoundResult = PackZipLoader.loadZip(badSound, LOGGER);
        assertFalse(badSoundResult.succeeded());
        assertTrue(badSoundResult.error().contains("SOUND_INVALID"),
                badSoundResult.error());

        Path badLights = root.resolve("example_bad_lights.zip");
        writeActuatorPack(badLights, "{\"lights\":[{\"objectName\":\"\"}]}", oggBytes(2));
        var badLightsResult = PackZipLoader.loadZip(badLights, LOGGER);
        assertFalse(badLightsResult.succeeded());
        assertTrue(badLightsResult.error().contains("LIGHTS_INVALID"),
                badLightsResult.error());
    }

    private static void writeActuatorPack(Path pack, String lightsJson, byte[] loopOgg)
            throws Exception {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("manifest.jsonc", manifestV1().getBytes(StandardCharsets.UTF_8));
        entries.put("vehicle.jsonc", actuatorVehicleJson().getBytes(StandardCharsets.UTF_8));
        entries.put("models/sky_hopper.bbmodel", bbmodel410("sky_hopper.png")
                .getBytes(StandardCharsets.UTF_8));
        entries.put("textures/sky_hopper.png", minimalPng(4, 4, (byte) 0x21));
        entries.put("textures/sky_hopper_wing.png", minimalPng(4, 4, (byte) 0x22));
        entries.put("lights/vehicle.json", lightsJson.getBytes(StandardCharsets.UTF_8));
        entries.put("sounds/heli/loop.ogg", loopOgg);
        entries.put("sounds/door/open.ogg", oggBytes(3));
        entries.put("sounds/door/close.ogg", oggBytes(4));
        writeEntriesZip(pack, entries);
    }

    private static String actuatorVehicleJson() {
        String actuatorSections = """
                "physics": { "engine_reaction_speed": 30.0 },
                  "actuators": {
                    "doors": [
                      {
                        "id": "left",
                        "variable": "door_l",
                        "move_ticks": 12,
                        "reach": 3.5,
                        "closed_hitbox": { "center": [0.0, 1.0, 0.0],
                                           "half": [0.4, 0.7, 0.2] },
                        "auto_close_on_mount": true,
                        "auto_close_on_engine_start": true,
                        "open_sound": "door_open",
                        "close_sound": "door_close"
                      }
                    ],
                    "lights": {
                      "enabled": true,
                      "default_on": false,
                      "definition_file": "lights/vehicle.json",
                      "lod_distance": 96.0
                    },
                    "landing_gear": {
                      "enabled": true,
                      "deployed_by_default": true,
                      "gear_variable": "landing_gear",
                      "hatch_variable": "gear_hatch",
                      "move_ticks": 8
                    }
                  },
                  "render": {
                    "translucent_parts": ["#translucent_3prop_mblur"],
                    "propeller_blurs": [
                      { "blade_bone": "propeller", "blur_bone": "blur_propeller",
                        "blur_start": 0.35, "blur_full": 0.75 }
                    ]
                  },
                  "sound": {
                    "loop_profile": {
                      "start_key": "engine_start",
                      "bands": [
                        { "center": 0.25, "width": 0.5, "pitch_min": 0.9,
                          "pitch_max": 1.2, "volume": 0.8, "exterior": "heli_loop" }
                      ],
                      "distant_start": 24.0,
                      "far_distant_start": 64.0,
                      "max_distance": 140.0
                    },
                    "assets": [
                      { "key": "heli_loop", "file": "sounds/heli/loop.ogg" },
                      { "key": "door_open", "file": "sounds/door/open.ogg" },
                      { "key": "door_close", "file": "sounds/door/close.ogg" }
                    ]
                  },
                  "vendor_extension": true
                """;
        return vehicleV3()
                .replace("\"schema_version\": 3", "\"schema_version\": 4")
                .replace("\"flight_profile\": \"AIRPLANE\"",
                        "\"flight_profile\": \"HELICOPTER\"")
                .replace("\"vendor_extension\": true", actuatorSections);
    }

    private static String lightsJson() {
        return """
                [
                  {
                    "objectName": "&NavigationLight",
                    "emissive": true,
                    "color": "FF0000",
                    "center": [0.0, 1.0, 0.0],
                    "brightnessAnimations": [
                      { "variable": "engines_on", "animationType": "visibility",
                        "clampMin": 0.0, "clampMax": 1.0, "axis": [0.0, 1.0, 0.0],
                        "offset": 0.0 }
                    ],
                    "blendableComponents": [
                      { "pos": [0.0, 1.0, 0.0], "axis": [0.0, 1.0, 0.0],
                        "flareWidth": 0.2, "flareHeight": 0.2 }
                    ]
                  }
                ]
                """;
    }

    private static byte[] oggBytes(int seed) {
        return new byte[] {'O', 'g', 'g', 'S', (byte) seed, (byte) (seed + 1), 0, 0};
    }

    @Test
    void stallAdvisoryIsOptionalValidatedAndNeverChangesLift(@TempDir Path root) throws Exception {
        Path pack = root.resolve("flight.zip");
        writeV1Pack(pack, vehicleV3());
        var initial = PackZipLoader.loadZip(pack, LOGGER).value().definition().iaProperties();
        assertTrue(Float.isNaN(initial.get(VehicleStat.STALL_SPEED)));
        String advisory = vehicleV3().replace("\"limits\": {", "\"limits\": { \"stall_speed\": 6.25,");
        writeV1Pack(pack, advisory);
        var properties = PackZipLoader.loadZip(pack, LOGGER).value().definition().iaProperties();
        assertEquals(6.25f, properties.get(VehicleStat.STALL_SPEED));
        assertEquals(initial.get(VehicleStat.LIFT), properties.get(VehicleStat.LIFT));
        for (String invalid : new String[]{"0", "-1", "55.1", "1e99", "\"bad\""}) {
            writeV1Pack(pack, advisory.replace("6.25,", invalid + ","));
            assertFalse(PackZipLoader.loadZip(pack, LOGGER).succeeded(), invalid);
        }
        writeV1Pack(pack, advisory.replace("AIRPLANE", "HELICOPTER"));
        assertFalse(PackZipLoader.loadZip(pack, LOGGER).succeeded());
    }

    @Test
    void runwayDistancesAreOptionalAndInvalidReloadRetainsSnapshot(@TempDir Path root) throws Exception {
        DefinitionManager.set(VehicleDefinitionRegistry.empty());
        Path packs = Files.createDirectories(root.resolve("flymetothemcoo/packs"));
        Path pack = packs.resolve("flight.zip");
        String vehicle = vehicleV3().replace("\"limits\": {", """
                "physics": {"takeoff_roll_distance": 90.5, "landing_brake_distance": 80},
                "limits": {""");
        writeV1Pack(pack, vehicle);
        ReloadReport first = DefinitionManager.reloadWithReport(root, LOGGER);
        assertEquals(0, first.errors().size());
        var definition = first.registry().all().values().iterator().next();
        assertEquals(90.5f, definition.iaProperties().get(VehicleStat.TAKEOFF_ROLL_DISTANCE));
        assertEquals(80f, definition.iaProperties().get(VehicleStat.LANDING_BRAKE_DISTANCE));

        for (String invalid : List.of("0", "0.999999999", "1024.1", "1e99", "null", "\"80\"")) {
            writeV1Pack(pack, vehicle.replace("distance\": 80", "distance\": " + invalid));
            ReloadReport rejected = DefinitionManager.reloadWithReport(root, LOGGER);
            assertEquals(1, rejected.errors().size(), invalid);
            assertSame(definition, rejected.registry().get(definition.id()).orElseThrow());
        }
        writeV1Pack(pack, vehicle.replace("AIRPLANE", "HELICOPTER"));
        assertFalse(PackZipLoader.loadZip(pack, LOGGER).succeeded());

        writeV1Pack(pack, vehicle.replace(", \"landing_brake_distance\": 80", ""));
        var properties = PackZipLoader.loadZip(pack, LOGGER).value().definition().iaProperties();
        assertEquals(90.5f, properties.get(VehicleStat.TAKEOFF_ROLL_DISTANCE));
        assertEquals(0f, properties.get(VehicleStat.LANDING_BRAKE_DISTANCE));
    }

    private static void writeV1Pack(Path pack, String vehicleJson) throws Exception {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("manifest.jsonc", manifestV1().getBytes(StandardCharsets.UTF_8));
        entries.put("vehicle.jsonc", vehicleJson.getBytes(StandardCharsets.UTF_8));
        entries.put("models/sky_hopper.bbmodel", bbmodel410("sky_hopper.png")
                .getBytes(StandardCharsets.UTF_8));
        entries.put("textures/sky_hopper.png", minimalPng(4, 4, (byte) 0x21));
        entries.put("textures/sky_hopper_wing.png", minimalPng(4, 4, (byte) 0x22));
        writeEntriesZip(pack, entries);
    }

    private static String manifestV1() {
        return """
                {
                  "pack_format": 1,
                  "pack_id": "example",
                  "version": "1.0.0",
                  "name": "Sky Hopper Pack",
                  "author": "Example Author",
                  "license": "MIT",
                  "vehicle_type": "AIR",
                  "entry": "vehicle.jsonc",
                  "minecraft_version": "26.2",
                  "description": "Third-party pack",
                  "homepage": "https://example.com/sky",
                  "future_field": "tolerated"
                }
                """;
    }

    private static String vehicleV3() {
        return """
                {
                  "schema_version": 3,
                  "id": "example:sky_hopper",
                  "type": "AIR",
                  "flight_profile": "AIRPLANE",
                  "display": {
                    "name": "Sky Hopper",
                    "name_key": "vehicle.example.sky_hopper.name",
                    "description": "轻型双翼飞行载具",
                    "description_key": "vehicle.example.sky_hopper.description",
                    "performance_summary": { "max_speed": "13 blocks/s" }
                  },
                  "model": {
                    "file": "sky_hopper.bbmodel",
                    "textures": [ { "name": "sky_hopper.png", "file": "sky_hopper.png" },
                                  { "name": "sky_hopper_wing.png", "file": "sky_hopper_wing.png" } ],
                    "scale": 1.0,
                    "lod_distance": 48.0,
                    "preview_scale": 1.0,
                    "preview_offset": [0.0, 0.0, 0.0]
                  },
                  "animation": {
                    "name": "animation",
                    "variables": { "engine_rotation": 0.0, "turret_yaw": 0.0 }
                  },
                  "proxy": {
                    "entity": "minecraft:happy_ghast",
                    "baby": true,
                    "glow_color": "red",
                    "max_passengers": 1,
                    "owner_only": true
                  },
                  "hitbox": { "width": 1.75, "height": 0.85 },
                  "boundingBoxes": [
                    { "width": 1.0, "height": 0.7, "x": 0.0, "y": 0.65, "z": 1.125 }
                  ],
                  "passengerPositions": [
                    [
                      {
                        "x": 0.0, "y": 0.375, "z": -0.6,
                        "cameraOffsetX": 0.0, "cameraOffsetY": 0.2, "cameraOffsetZ": 0.1
                      }
                    ]
                  ],
                  "camera": {
                    "first_person": { "x": 0.0, "y": 0.2, "z": 0.1, "eye_height": 0.72 },
                    "third_person": { "distance": 3.0, "y_offset": 0.1, "pitch_offset": 0.0 },
                    "mouse_flight": {
                      "enabled_by_default": true, "sensitivity": 2.0, "deadzone": 0.05
                    }
                  },
                  "properties": {
                    "engineSpeed": 0.032,
                    "hud": -1.0,
                    "dials": 1.0,
                    "fraction": 0.12,
                    "wasterFriction": 0.4
                  },
                  "altitude": { "max_y": 256.0 },
                  "afterburner": {
                    "enabled": true, "speed_multiplier": 1.5, "fuel_multiplier": 2.0
                  },
                  "flight_simulator": { "supported": true },
                  "research": { "levels": 5 },
                  "craft": {
                    "materials": [
                      { "item": "minecraft:bamboo", "count": 128 },
                      { "tag": "#minecraft:planks", "count": 8 }
                    ]
                  },
                  "repair": {
                    "materials": [ { "item": "minecraft:iron_ingot", "count": 4 } ],
                    "health_per_batch": 50.0
                  },
                  "fuel_system": {
                    "enabled": true,
                    "capacity": 120.0,
                    "consumption": 2.0,
                    "accepted": [
                      { "item": "minecraft:coal", "count": 1, "fuel_value": 80.0 },
                      { "tag": "#minecraft:coals", "count": 1, "fuel_value": 80.0 }
                    ]
                  },
                  "limits": { "max_owned": 1, "max_health": 120.0, "min_durability": 1.0 },
                  "vendor_extension": true
                }
                """;
    }

    private static String legacyV2() {
        return """
                {
                  "schema_version": 2,
                  "id": "t2test:legacy_hopper",
                  "author": "FlyMe Test",
                  "license": "GPL-3.0-only",
                  "type": "AIR",
                  "display": { "name": "Legacy Hopper" },
                  "model": { "file": "n.bbmodel", "texture": "n.png" },
                  "physics": {
                    "engineSpeed": 0.021,
                    "lavaFriction": 0.97,
                    "fraction": 0.2,
                    "wasterFriction": 0.4
                  },
                  "seats": [
                    { "x": 0.0, "y": 0.5, "z": 0.0, "cameraOffsetX": 0.1,
                      "cameraOffsetY": 0.2, "cameraOffsetZ": 0.3 }
                  ],
                  "research": { "levels": 1 },
                  "craft": { "materials": [ { "item": "minecraft:bamboo", "count": 4 } ],
                             "instant": true, "time_seconds": 30 },
                  "repair": { "materials": [ { "item": "minecraft:bamboo", "count": 2 } ],
                              "instant": true },
                  "fuel_system": { "enabled": true, "accepted": "vanilla_furnace_fuel" },
                  "limits": { "max_health": 90, "destroy_confirm_seconds": 7,
                              "max_altitude_y": 200.0 }
                }
                """;
    }

    private static String bbmodel410(String textureName) {
        return """
                {
                  "meta": { "format_version": "4.10", "model_format": "free" },
                  "resolution": { "width": 16, "height": 16 },
                  "elements": [],
                  "outliner": [],
                  "textures": [
                    { "uuid": "11111111-1111-1111-1111-111111111111", "id": "0",
                      "name": "%s", "width": 4, "height": 4 },
                    { "uuid": "22222222-2222-2222-2222-222222222222", "id": "1",
                      "name": "sky_hopper_wing.png", "width": 4, "height": 4 }
                  ]
                }
                """.formatted(textureName);
    }

    private static void writeEntriesZip(Path zipPath, Map<String, byte[]> entries) throws Exception {
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(zipPath),
                StandardCharsets.UTF_8)) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                zos.putNextEntry(new ZipEntry(entry.getKey()));
                zos.write(entry.getValue());
                zos.closeEntry();
            }
        }
    }

    private static void patchExternalAttributes(Path zipPath, String entryName, int attributes)
            throws IOException {
        byte[] zip = Files.readAllBytes(zipPath);
        int eocd = findEocd(zip);
        long centralOffset = readU32(zip, eocd + 16);
        int entries = readU16(zip, eocd + 10);
        int cursor = (int) centralOffset;
        for (int i = 0; i < entries; i++) {
            int nameLength = readU16(zip, cursor + 28);
            int extraLength = readU16(zip, cursor + 30);
            int commentLength = readU16(zip, cursor + 32);
            String name = new String(zip, cursor + 46, nameLength, StandardCharsets.UTF_8);
            if (entryName.equals(name)) {
                writeU32(zip, cursor + 38, attributes);
                break;
            }
            cursor += 46 + nameLength + extraLength + commentLength;
        }
        Files.write(zipPath, zip);
    }

    private static int findEocd(byte[] zip) {
        for (int i = zip.length - 22; i >= 0; i--) {
            if (readU32(zip, i) == 0x06054B50L) {
                return i;
            }
        }
        throw new IllegalStateException("EOCD not found");
    }

    private static int readU16(byte[] bytes, int offset) {
        return (bytes[offset] & 0xFF) | ((bytes[offset + 1] & 0xFF) << 8);
    }

    private static long readU32(byte[] bytes, int offset) {
        return ((long) (bytes[offset] & 0xFF))
                | ((long) (bytes[offset + 1] & 0xFF) << 8)
                | ((long) (bytes[offset + 2] & 0xFF) << 16)
                | ((long) (bytes[offset + 3] & 0xFF) << 24);
    }

    private static void writeU32(byte[] bytes, int offset, int value) {
        bytes[offset] = (byte) value;
        bytes[offset + 1] = (byte) (value >>> 8);
        bytes[offset + 2] = (byte) (value >>> 16);
        bytes[offset + 3] = (byte) (value >>> 24);
    }
}
