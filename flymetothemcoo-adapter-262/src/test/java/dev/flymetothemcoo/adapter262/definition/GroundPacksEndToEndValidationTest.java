package dev.flymetothemcoo.adapter262.definition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBAnimationVariables;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBModel;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.ia.FuelEntry;
import dev.flymetothemcoo.core.ia.ModelConfig;
import dev.flymetothemcoo.core.pack.PackAssetRef;
import dev.flymetothemcoo.core.pack.PackModelValidator;
import dev.flymetothemcoo.core.pack.PackReloadPlanner.EntryResult;
import dev.flymetothemcoo.core.pack.PackSecurity;
import dev.flymetothemcoo.core.physics.DriveLayout;
import dev.flymetothemcoo.core.physics.GroundProfile;
import dev.flymetothemcoo.core.render.LightDefinition;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * End-to-end validation for the three Phase 6 ground packs.
 *
 * <p>The local packs are user-owned assets under {@code 载具包/} (ignored by git). On a CI checkout
 * without them the real-pack tests are skipped explicitly; the synthetic pack test always runs and
 * exercises {@code PackZipLoader} + {@code DefinitionLoader} + {@code GroundPhysicsConfig} +
 * {@code LightDefinition} + {@code BBModel} with no external files.</p>
 */
class GroundPacksEndToEndValidationTest {
    private static final Logger LOGGER = LoggerFactory.getLogger("GroundPacksEndToEndValidationTest");
    private static final Pattern ANIMATION_VARIABLE = Pattern.compile("variable\\.([A-Za-z0-9_]+)");
    /** Versioned pack archive contract: {@code <name>_v<digits[.digits]>.zip}. */
    private static final Pattern VERSIONED_ARCHIVE =
            Pattern.compile("^(.+)_v([0-9]+(?:\\.[0-9]+)*)\\.zip$");
    /**
     * Keys are logical pack names. The actual archive is resolved to the newest
     * {@code <name>_v<version>.zip}, so a future 1.1.1 / 1.2.0 bump never silently skips tests.
     */
    private static final Map<String, ExpectedPack> EXPECTED = new LinkedHashMap<>();

    static {
        EXPECTED.put("福特野马65", new ExpectedPack(
                "ford_mustang_65:mustang_65", GroundProfile.STREET, 0.5f, 500.0f, 70.0f,
                0.30f, 1.86f, 1.06f, 2.53f, 1.86f, true, 6));
        EXPECTED.put("福特野马65赛道版", new ExpectedPack(
                "ford_mustang_65_race:mustang_65_race", GroundProfile.RACE, 0.0f, 260.0f, 45.0f,
                0.23f, 1.79f, 1.06f, 2.53f, 1.79f, true, 6));
        EXPECTED.put("侏罗纪公园吉普", new ExpectedPack(
                "jurassic_park_jeep:jurassic_park_jeep", GroundProfile.OFFROAD, 1.0f, 900.0f,
                80.0f, 0.94f, 2.44f, 1.95f, 2.26f, 2.44f, false, 5));
    }

    /** P6-9 batch 15: every ground pack declares its exact vanilla fuel list, in pack order. */
    private static final Map<String, List<String>> EXPECTED_FUELS = Map.of(
            "福特野马65",
            List.of("minecraft:coal", "minecraft:charcoal", "minecraft:coal_block"),
            "福特野马65赛道版",
            List.of("minecraft:coal", "minecraft:coal_block", "minecraft:blaze_rod",
                    "minecraft:blaze_powder"),
            "侏罗纪公园吉普",
            List.of("minecraft:coal", "minecraft:charcoal", "minecraft:coal_block",
                    "minecraft:blaze_rod"));

    private record ExpectedPack(String definitionId, GroundProfile profile, float stepHeight,
                                float fuelCapacity, float blocksPerFuel, float seatY,
                                float eyeHeight, float scale, float hitboxWidth,
                                float hitboxHeight, boolean rev, int soundAssets) {
    }

    @Test
    void realGroundPacksLoadWithTheirProfilesAndTankOrdering() {
        Map<String, LoadedPack> packs = loadRealPacks();

        for (Map.Entry<String, ExpectedPack> entry : EXPECTED.entrySet()) {
            ExpectedPack expected = entry.getValue();
            LoadedPack pack = packs.get(entry.getKey());
            VehicleDefinition definition = pack.definition();
            assertEquals(expected.definitionId(), definition.id());
            assertSame(VehicleType.GROUND, definition.type());
            assertNotNull(definition.groundPhysics(), "ground physics must be parsed");
            assertSame(expected.profile(), definition.groundPhysics().profile());
            assertEquals(expected.stepHeight(), definition.groundPhysics().stepHeight(), 1.0e-6f);
            assertEquals(expected.fuelCapacity(), definition.fuelCapacity(), 1.0e-6f);
            assertEquals(expected.blocksPerFuel(), definition.blocksPerFuel(), 1.0e-6f);
            assertEquals(4, definition.groundPhysics().wheelPositions().size());
            float minBodyLength = entry.getKey().contains("吉普") ? 4.3f : 5.0f;
            assertTrue(definition.groundPhysics().bodyLength() > minBodyLength,
                    () -> entry.getKey() + " body_length="
                            + definition.groundPhysics().bodyLength() + " must exceed "
                            + minBodyLength);
            assertTrue(definition.author().contains("@9greenworks"), definition.author());
            assertEquals("CC-BY-4.0", definition.license());
            assertEquals(expected.seatY(), definition.seatCamera().seatY(), 1.0e-6f,
                    entry.getKey() + " seat height");
            assertEquals(expected.eyeHeight(), definition.seatCamera().eyeHeight(), 1.0e-6f,
                    entry.getKey() + " eye height");
            assertEquals(expected.scale(), definition.model().scale(), 1.0e-6f,
                    entry.getKey() + " model scale");
            assertEquals(expected.hitboxWidth(), definition.hitbox().width(), 1.0e-6f,
                    entry.getKey() + " hitbox width");
            assertEquals(expected.hitboxHeight(), definition.hitbox().height(), 1.0e-6f,
                    entry.getKey() + " hitbox height");
            assertEquals(-0.02f, definition.model().originOffset().y(), 1.0e-6f,
                    entry.getKey() + " ground contact trim");
            assertEquals(expected.rev(), definition.sound().loopProfile().hasRev(),
                    entry.getKey() + " rev declaration");
            List<FuelEntry> fuels = definition.fuelItems();
            assertFalse(fuels.isEmpty(),
                    () -> entry.getKey() + " must declare explicit fuel items");
            assertEquals(EXPECTED_FUELS.get(entry.getKey()),
                    fuels.stream().map(FuelEntry::item).toList(),
                    () -> entry.getKey() + " fuel list/order");
            assertFalse(definition.acceptedFuels()
                            .contains(FuelEntry.VANILLA_FURNACE_FUEL_PRESET),
                    () -> entry.getKey() + " must not rely on the unresolved fuel preset");
            for (FuelEntry fuel : fuels) {
                assertTrue(fuel.count() >= 1,
                        () -> entry.getKey() + " fuel count for " + fuel.item());
                assertTrue(fuel.fuelValue() > 0f,
                        () -> entry.getKey() + " fuel value for " + fuel.item());
            }
        }
        float race = packs.get("福特野马65赛道版").definition().fuelCapacity();
        float street = packs.get("福特野马65").definition().fuelCapacity();
        float offroad = packs.get("侏罗纪公园吉普").definition().fuelCapacity();
        assertTrue(race < street && street < offroad,
                "tank capacities must be RACE < STREET < OFFROAD: " + race + "/" + street + "/"
                        + offroad);
    }

    @Test
    void officialGroundPacksDeclareTheirRealDrivetrain() {
        Map<String, LoadedPack> packs = loadRealPacks();

        DriveLayout street = packs.get("福特野马65").definition().groundPhysics().drivetrain();
        assertNotNull(street, "street Mustang must declare ground.drivetrain");
        assertEquals(DriveLayout.Type.RWD, street.type());
        assertEquals(0.25f, street.lsdAccel(), 1.0e-6f);
        assertEquals(0.10f, street.lsdCoast(), 1.0e-6f);

        DriveLayout race = packs.get("福特野马65赛道版").definition()
                .groundPhysics().drivetrain();
        assertNotNull(race, "track Mustang must declare ground.drivetrain");
        assertEquals(DriveLayout.Type.RWD, race.type());
        assertEquals(0.55f, race.lsdAccel(), 1.0e-6f);
        assertEquals(0.25f, race.lsdCoast(), 1.0e-6f);

        DriveLayout jeep = packs.get("侏罗纪公园吉普").definition()
                .groundPhysics().drivetrain();
        assertNotNull(jeep, "Jurassic Park Jeep must declare ground.drivetrain");
        assertEquals(DriveLayout.Type.AWD, jeep.type());
        assertEquals(0.45f, jeep.frontTorqueRatio(), 1.0e-6f);
        assertEquals(0.40f, jeep.lsdAccel(), 1.0e-6f);
        assertEquals(0.20f, jeep.lsdCoast(), 1.0e-6f);
    }

    @Test
    void realGroundPacksModelsAnimationsLightsAndTexturesAreConsistent() {
        Map<String, LoadedPack> packs = loadRealPacks();
        Set<String> allowedAnimationVariables = new LinkedHashSet<>(
                BBAnimationVariables.GROUND_VARIABLES);
        allowedAnimationVariables.addAll(BBAnimationVariables.DYNAMIC_VARIABLES);

        for (String archive : EXPECTED.keySet()) {
            LoadedPack pack = packs.get(archive);
            VehicleDefinition definition = pack.definition();
            byte[] modelBytes = asset(pack, PackAssetRef.KIND_MODEL);
            String modelJson = new String(modelBytes, StandardCharsets.UTF_8);
            List<String> textureFiles = definition.model().textures().stream()
                    .map(ModelConfig.ModelTexture::file).toList();
            PackModelValidator.Result validation = PackModelValidator.validate(modelJson, textureFiles);
            assertTrue(validation.warnings().isEmpty(),
                    () -> archive + " model warnings: " + validation.warnings());

            BBModel model = parseBbModel(modelJson, definition.id());
            assertNotNull(model.findAnimation("ground_drive"),
                    () -> archive + " must expose the ground_drive animation");
            assertNoDriverOrShadowResidue(archive, modelJson, model);
            assertAnimationVariables(archive, modelJson, allowedAnimationVariables);
            assertLightsResolveToRealBones(archive, pack, model);
            assertTexturesPresent(archive, pack, textureFiles);
        }
    }

    @Test
    void groundDriveHasNoIdleBounceAndSteeringUsesTheCorrectSign() {
        Map<String, LoadedPack> packs = loadRealPacks();
        for (String archive : EXPECTED.keySet()) {
            LoadedPack pack = packs.get(archive);
            JsonObject root = JsonParser.parseString(new String(
                    asset(pack, PackAssetRef.KIND_MODEL), StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject animators = root.getAsJsonArray("animations").get(0).getAsJsonObject()
                    .getAsJsonObject("animators");
            boolean steeringFound = false;
            boolean steerWheelFound = false;
            for (String key : animators.keySet()) {
                JsonObject animator = animators.getAsJsonObject(key);
                String name = animator.get("name").getAsString();
                JsonArray keyframes = animator.getAsJsonArray("keyframes");
                for (JsonElement keyframeElement : keyframes) {
                    JsonObject keyframe = keyframeElement.getAsJsonObject();
                    // Source "running"/"driving" body tracks are position-bounce loops; any
                    // position channel left in ground_drive makes the parked/GUI model shake.
                    assertEquals("rotation", keyframe.get("channel").getAsString(),
                            () -> archive + " keeps a body bounce track on " + name);
                    for (JsonElement pointElement : keyframe.getAsJsonArray("data_points")) {
                        JsonObject point = pointElement.getAsJsonObject();
                        for (String axis : List.of("x", "y", "z")) {
                            if (!point.has(axis)) {
                                continue;
                            }
                            String expression = point.get(axis).getAsString();
                            if (expression.contains("variable.steering_wheel")) {
                                String expectedAxis = archive.contains("吉普") ? "y" : "z";
                                String expectedExpression = archive.contains("吉普")
                                        ? "variable.steering_wheel * 90"
                                        : "variable.steering_wheel * -90";
                                assertEquals(expectedExpression, expression,
                                        () -> archive + " steering wheel sign/axis");
                                assertEquals(expectedAxis, axis,
                                        () -> archive + " steering axis");
                                steeringFound = true;
                            } else if (expression.contains("variable.wheel_steer")) {
                                assertEquals("variable.wheel_steer * 28", expression,
                                        () -> archive + " front wheel steer expression");
                                steerWheelFound = true;
                            }
                        }
                    }
                }
            }
            assertTrue(steeringFound, () -> archive + " has no steering wheel animator");
            assertTrue(steerWheelFound, () -> archive + " has no front wheel steer animator");
        }
    }

    @Test
    void jeepWindshieldGlassPaneIsGoneButTheFrameStays() {
        LoadedPack jeep = loadRealPacks().get("侏罗纪公园吉普");
        JsonObject root = JsonParser.parseString(new String(
                asset(jeep, PackAssetRef.KIND_MODEL), StandardCharsets.UTF_8)).getAsJsonObject();
        // The source has 45 meshes: shadow (removed) and the flat double-sided glass filler
        // (removed). Pillars, wiper and the rest of the body remain.
        assertEquals(43, root.getAsJsonArray("elements").size());
        JsonObject glass = findOutlinerNode(root.getAsJsonArray("outliner"), "jeep-front-glass");
        assertNotNull(glass, "windshield frame bone must stay");
        int frameChildren = 0;
        for (JsonElement child : glass.getAsJsonArray("children")) {
            if (child.isJsonPrimitive() && child.getAsJsonPrimitive().isString()) {
                frameChildren++;
            }
        }
        assertEquals(3, frameChildren, "A-pillars and wiper must remain, glass pane removed");
    }

    @Test
    void groundPacksShipLoopProfileAssetsWithOggHeaders() {
        Map<String, LoadedPack> packs = loadRealPacks();
        for (String archive : EXPECTED.keySet()) {
            ExpectedPack expected = EXPECTED.get(archive);
            LoadedPack pack = packs.get(archive);
            assertFalse(pack.definition().sound().loopProfile().silent(),
                    () -> archive + " must declare a loop_profile");
            assertEquals(4, pack.definition().sound().loopProfile().bands().size(),
                    () -> archive + " needs four RPM bands");
            assertFalse(pack.definition().sound().loopProfile().startKey().isEmpty(),
                    () -> archive + " needs a start cue");
            assertEquals(expected.soundAssets(), pack.definition().sound().assets().size(),
                    () -> archive + " must bind the declared OGG assets");
            long soundAssets = pack.assets().stream()
                    .filter(asset -> PackAssetRef.KIND_SOUND.equals(asset.ref().kind()))
                    .peek(asset -> PackSecurity.validateOggHeader(asset.bytes()))
                    .count();
            assertEquals(expected.soundAssets(), soundAssets, () -> archive + " OGG asset count");
            if (expected.rev()) {
                String revKey = pack.definition().sound().loopProfile().revKey();
                assertFalse(revKey.isEmpty(), () -> archive + " needs a rev key");
                assertEquals(0.95f, pack.definition().sound().loopProfile().revVolume(),
                        1.0e-6f, () -> archive + " rev volume");
                assertEquals(24, pack.definition().sound().loopProfile().revCooldownTicks(),
                        () -> archive + " rev cooldown");
                assertTrue(pack.definition().sound().assets().stream()
                                .anyMatch(asset -> asset.key().equals(revKey)),
                        () -> archive + " rev key must be backed by an OGG asset");
            } else {
                assertEquals("", pack.definition().sound().loopProfile().revKey(),
                        () -> archive + " must not declare rev");
            }
        }
    }

    private static JsonObject findOutlinerNode(JsonArray nodes, String name) {
        for (JsonElement element : nodes) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject node = element.getAsJsonObject();
            if (node.has("name") && name.equals(node.get("name").getAsString())) {
                return node;
            }
            JsonArray children = node.has("children") ? node.getAsJsonArray("children") : new JsonArray();
            JsonObject found = findOutlinerNode(children, name);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    @Test
    void syntheticGroundPackExercisesTheFullLoaderPipeline(@TempDir Path tempDir)
            throws IOException {
        Path zip = tempDir.resolve("synthetic_ground.zip");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip),
                StandardCharsets.UTF_8)) {
            writeEntry(out, "manifest.json", """
                    {"pack_format":1,"pack_id":"example_ground_test","version":"1.0.0",
                     "name":"Synthetic Ground","author":"Test Author","license":"CC-BY-4.0",
                     "vehicle_type":"GROUND","entry":"vehicle.jsonc","minecraft_version":"26.2"}
                    """);
            writeEntry(out, "vehicle.jsonc", """
                    {
                      "schema_version": 4,
                      "id": "example_ground_test:cart",
                      "type": "GROUND",
                      "model": {"file": "test_cart.bbmodel"},
                      "animation": {"name": "ground_drive", "speed": 1.0},
                      "hitbox": {"width": 1.2, "height": 0.9},
                      "passengerPositions": [[{"x": 0.0, "y": 0.1, "z": 0.0}]],
                      "camera": {"third_person": {"distance": 4.0},
                                 "mouse_flight": {"enabled_by_default": false}},
                      "ground": {"profile": "OFFROAD", "step_height": 1.0,
                                 "wheel_positions": [[-0.4,0.3,0.8],[0.4,0.3,0.8],
                                                     [-0.4,0.3,-0.8],[0.4,0.3,-0.8]]},
                      "research": {"levels": 0},
                      "craft": {"materials": [{"item": "minecraft:iron_ingot", "count": 1}]},
                      "repair": {"materials": [{"item": "minecraft:iron_ingot", "count": 1}],
                                 "health_per_batch": 50.0},
                      "fuel_system": {"enabled": true, "capacity": 123.0,
                                      "blocks_per_fuel": 40.0,
                                      "accepted": "vanilla_furnace_fuel"},
                      "limits": {"max_owned": 1, "max_health": 100.0, "min_durability": 1.0},
                      "actuators": {"lights": {"enabled": true, "default_on": false,
                                     "definition_file": "lights/test_cart.json"}}
                    }
                    """);
            writeEntry(out, "models/test_cart.bbmodel", """
                    {
                      "meta": {"format_version":"4.10","model_format":"free","box_uv":false},
                      "resolution": {"width":16,"height":16},
                      "textures": [],
                      "elements": [],
                      "outliner": [{"name":"body","uuid":"body-uuid","origin":[0,0,0],
                                    "children":[]}],
                      "animations": [{"name":"ground_drive","loop":"loop","length":1,
                                      "animators":{"body-uuid":{"name":"body","type":"bone",
                                      "keyframes":[{"channel":"rotation","time":0,
                                      "data_points":[{"x":"variable.wheel_spin","y":"0","z":"0"}]}]}}}]
                    }
                    """);
            writeEntry(out, "lights/test_cart.json", """
                    [
                      {"objectName":"body","color":"FFFFFF","emissive":false,
                       "brightnessAnimations":[{"variable":"headlight"}],
                       "blendableComponents":[{"pos":[0,0.5,1],"axis":[0,0,1],
                                               "flareWidth":0.2,"flareHeight":0.2,
                                               "beamDiameter":1.0,"beamLength":4.0}]},
                      {"objectName":"body","color":"FF0000","independent":true,
                       "brightnessAnimations":[{"variable":"brake_light"}],
                       "blendableComponents":[{"pos":[0,0.5,-1],"axis":[0,0,-1],
                                               "flareWidth":0.2,"flareHeight":0.2}]},
                      {"objectName":"body","color":"E8F6FF","independent":true,
                       "brightnessAnimations":[{"variable":"reverse_light"}],
                       "blendableComponents":[{"pos":[0,0.4,-1],"axis":[0,0,-1],
                                               "flareWidth":0.1,"flareHeight":0.1}]}
                    ]
                    """);
        }

        EntryResult<LoadedPack> result = PackZipLoader.loadZip(zip, LOGGER);
        assertTrue(result.succeeded(), () -> "synthetic pack failed: " + result.error());
        VehicleDefinition definition = result.value().definition();
        assertEquals("example_ground_test:cart", definition.id());
        assertSame(VehicleType.GROUND, definition.type());
        assertSame(GroundProfile.OFFROAD, definition.groundPhysics().profile());
        assertEquals(1.0f, definition.groundPhysics().stepHeight(), 1.0e-6f);
        assertEquals(123.0f, definition.fuelCapacity(), 1.0e-6f);
        assertEquals(4, definition.groundPhysics().wheelPositions().size());
        assertTrue(definition.groundPhysics().bodyLength() >= 2.5f,
                "synthetic wheels z=0.8 and radius 0.45 derive at least 2.5, got "
                        + definition.groundPhysics().bodyLength());
        assertTrue(definition.actuators().lights().enabled());

        byte[] lightsBytes = asset(result.value(), PackAssetRef.KIND_LIGHTS);
        LightDefinition.Result lights = LightDefinition.parse(
                new String(lightsBytes, StandardCharsets.UTF_8));
        Set<String> variables = new LinkedHashSet<>();
        for (LightDefinition light : lights.lights()) {
            for (LightDefinition.BrightnessAnimation animation : light.brightnessAnimations()) {
                variables.add(animation.variable());
            }
        }
        assertTrue(variables.containsAll(Set.of("headlight", "brake_light", "reverse_light")));
        assertTrue(lights.lights().size() >= 3);
        assertTrue(definition.actuators().doors().isEmpty(),
                "these ground packs intentionally expose no door actuators");
    }

    /**
     * Every top-level archive in {@code 载具包/} must follow {@code <name>_v<version>.zip}, carry the
     * same version inside {@code manifest.json}, and load through the public pack pipeline without
     * errors. This deliberately covers all local packs (15 at the time of writing), not only the
     * three ground packs, so a forgotten version bump fails immediately.
     */
    @Test
    void everyLocalPackArchiveIsVersionedAndLoadsThroughThePublicPipeline() {
        Path packsDir = findPacksDir();
        assumeTrue(Files.isDirectory(packsDir), "user-local 载具包/ directory is not present");
        List<Path> archives = listPackArchives(packsDir);
        assertTrue(archives.size() >= 15,
                () -> "expected all local vehicle packs, found only " + archives.size() + " in "
                        + packsDir);
        for (Path archive : archives) {
            String archiveName = archive.getFileName().toString();
            Matcher versioned = VERSIONED_ARCHIVE.matcher(archiveName);
            assertTrue(versioned.matches(),
                    () -> "pack archive must be named <name>_v<version>.zip: " + archiveName);
            String fileVersion = versioned.group(2);
            assertEquals(fileVersion, readManifestVersion(archive),
                    () -> archiveName + " file name version must equal manifest.json version");
            EntryResult<LoadedPack> result = PackZipLoader.loadZip(archive, LOGGER);
            assertTrue(result.succeeded(), () -> archiveName + " failed: " + result.error());
            assertNotNull(result.value(), () -> archiveName + " produced no loaded pack");
            assertNotNull(result.value().definition(), () -> archiveName + " has no definition");
        }
    }

    private static Map<String, LoadedPack> loadRealPacks() {
        Path packsDir = findPacksDir();
        assumeTrue(Files.isDirectory(packsDir), "user-local 载具包/ directory is not present");
        Map<String, LoadedPack> packs = new LinkedHashMap<>();
        for (String logicalName : EXPECTED.keySet()) {
            Path archive = resolveLatestPack(packsDir, logicalName);
            assertNotNull(archive,
                    () -> "no " + logicalName + "_v<version>.zip under " + packsDir);
            EntryResult<LoadedPack> result = PackZipLoader.loadZip(archive, LOGGER);
            assertTrue(result.succeeded(),
                    () -> archive.getFileName() + " failed: " + result.error());
            assertNotNull(result.value());
            packs.put(logicalName, result.value());
        }
        return packs;
    }

    /** Resolves the highest {@code <logicalName>_v<version>.zip}; null when none exists. */
    private static Path resolveLatestPack(Path packsDir, String logicalName) {
        Pattern pattern = Pattern.compile(
                "^" + Pattern.quote(logicalName) + "_v([0-9]+(?:\\.[0-9]+)*)\\.zip$");
        Path latest = null;
        String latestVersion = null;
        for (Path archive : listPackArchives(packsDir)) {
            Matcher matcher = pattern.matcher(archive.getFileName().toString());
            if (!matcher.matches()) {
                continue;
            }
            String version = matcher.group(1);
            if (latest == null || compareVersions(version, latestVersion) > 0) {
                latest = archive;
                latestVersion = version;
            }
        }
        return latest;
    }

    private static List<Path> listPackArchives(Path packsDir) {
        try (Stream<Path> stream = Files.list(packsDir)) {
            return stream.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT)
                            .endsWith(".zip"))
                    .sorted()
                    .toList();
        } catch (IOException exception) {
            throw new UncheckedIOException("cannot list " + packsDir, exception);
        }
    }

    private static String readManifestVersion(Path archive) {
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            ZipEntry entry = zip.getEntry("manifest.json");
            assertNotNull(entry, () -> archive.getFileName() + " has no manifest.json");
            try (InputStream input = zip.getInputStream(entry)) {
                JsonObject manifest = JsonParser.parseString(
                        new String(input.readAllBytes(), StandardCharsets.UTF_8))
                        .getAsJsonObject();
                assertTrue(manifest.has("version") && !manifest.get("version").isJsonNull(),
                        () -> archive.getFileName() + " manifest has no version");
                return manifest.get("version").getAsString();
            }
        } catch (IOException exception) {
            throw new UncheckedIOException("cannot read " + archive, exception);
        }
    }

    private static int compareVersions(String left, String right) {
        String[] leftParts = left.split("\\.");
        String[] rightParts = right.split("\\.");
        int length = Math.max(leftParts.length, rightParts.length);
        for (int index = 0; index < length; index++) {
            int leftValue = index < leftParts.length ? Integer.parseInt(leftParts[index]) : 0;
            int rightValue = index < rightParts.length ? Integer.parseInt(rightParts[index]) : 0;
            if (leftValue != rightValue) {
                return Integer.compare(leftValue, rightValue);
            }
        }
        return 0;
    }

    private static Path findPacksDir() {
        Path cwd = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();
        Path direct = cwd.resolve("载具包");
        if (Files.isDirectory(direct)) {
            return direct;
        }
        return cwd.resolve("..").resolve("载具包").normalize();
    }

    private static byte[] asset(LoadedPack pack, String kind) {
        return pack.assets().stream()
                .filter(asset -> kind.equals(asset.ref().kind()))
                .map(LoadedPack.PackAssetData::bytes)
                .findFirst()
                .orElseThrow(() -> new AssertionError("missing asset kind " + kind + " in "
                        + pack.sourceKey()));
    }

    private static BBModel parseBbModel(String json, String definitionId) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        Identifier id = Identifier.fromNamespaceAndPath("test",
                definitionId.replace(':', '_').replace('/', '_'));
        return new BBModel(root, id);
    }

    private static void assertNoDriverOrShadowResidue(String archive, String modelJson,
                                                      BBModel model) {
        for (String name : model.objectsByName.keySet()) {
            String lower = name.toLowerCase(Locale.ROOT);
            assertFalse(lower.contains("racer") || lower.contains("driver")
                    || lower.contains("shadow"), () -> archive + " still contains " + name);
        }
        JsonArray textures = JsonParser.parseString(modelJson).getAsJsonObject()
                .getAsJsonArray("textures");
        for (JsonElement element : textures) {
            String name = element.getAsJsonObject().get("name").getAsString()
                    .toLowerCase(Locale.ROOT);
            assertFalse(name.contains("racer") || name.contains("driver")
                    || name.contains("shadow"), () -> archive + " texture " + name);
        }
    }

    private static void assertAnimationVariables(String archive, String modelJson,
                                                 Set<String> allowed) {
        JsonArray animations = JsonParser.parseString(modelJson).getAsJsonObject()
                .getAsJsonArray("animations");
        Set<String> used = new LinkedHashSet<>();
        for (JsonElement animation : animations) {
            JsonObject animators = animation.getAsJsonObject().getAsJsonObject("animators");
            for (String key : animators.keySet()) {
                JsonObject animator = animators.getAsJsonObject(key);
                if (!animator.has("keyframes") || !animator.get("keyframes").isJsonArray()) {
                    continue;
                }
                JsonArray keyframes = animator.getAsJsonArray("keyframes");
                for (JsonElement keyframe : keyframes) {
                    if (!keyframe.getAsJsonObject().has("data_points")) {
                        continue;
                    }
                    JsonArray points = keyframe.getAsJsonObject().getAsJsonArray("data_points");
                    for (JsonElement point : points) {
                        for (JsonElement value : point.getAsJsonObject().asMap().values()) {
                            if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
                                Matcher matcher = ANIMATION_VARIABLE.matcher(value.getAsString());
                                while (matcher.find()) {
                                    used.add(matcher.group(1));
                                }
                            }
                        }
                    }
                }
            }
        }
        assertFalse(used.isEmpty(), () -> archive + " ground_drive must reference variables");
        for (String variable : used) {
            assertTrue(allowed.contains(variable),
                    () -> archive + " uses unknown animation variable " + variable);
        }
    }

    private static void assertLightsResolveToRealBones(String archive, LoadedPack pack,
                                                       BBModel model) {
        byte[] lightsBytes = asset(pack, PackAssetRef.KIND_LIGHTS);
        LightDefinition.Result parsed = LightDefinition.parse(
                new String(lightsBytes, StandardCharsets.UTF_8));
        assertFalse(parsed.lights().isEmpty());
        Set<String> names = new LinkedHashSet<>();
        for (String name : model.objectsByName.keySet()) {
            names.add(name.toLowerCase(Locale.ROOT));
        }
        Set<String> variables = new LinkedHashSet<>();
        for (LightDefinition light : parsed.lights()) {
            assertTrue(names.contains(light.objectName().toLowerCase(Locale.ROOT)),
                    () -> archive + " light objectName has no bone/container: "
                            + light.objectName());
            for (LightDefinition.BrightnessAnimation animation : light.brightnessAnimations()) {
                variables.add(animation.variable());
            }
            assertFalse(light.blendableComponents().isEmpty(),
                    () -> archive + " light must author at least one component");
            for (LightDefinition.BlendableComponent component : light.blendableComponents()) {
                for (float value : component.pos()) {
                    assertTrue(Math.abs(value) <= LightDefinition.MAX_COORDINATE,
                            () -> archive + " light pos out of range");
                }
            }
        }
        assertTrue(variables.containsAll(Set.of("headlight", "brake_light", "reverse_light")),
                () -> archive + " light variables: " + variables);
        assertTrue(variables.containsAll(Set.of("turn_left_light", "turn_right_light")),
                () -> archive + " needs automatic turn indicators: " + variables);
    }

    private static void assertTexturesPresent(String archive, LoadedPack pack,
                                              List<String> modelTextureFiles) {
        Map<String, byte[]> textureAssets = new LinkedHashMap<>();
        for (LoadedPack.PackAssetData asset : pack.assets()) {
            if (PackAssetRef.KIND_TEXTURE.equals(asset.ref().kind())) {
                textureAssets.put(asset.ref().fileName(), asset.bytes());
            }
        }
        assertFalse(textureAssets.isEmpty(), () -> archive + " has no external textures");
        for (String file : modelTextureFiles) {
            byte[] bytes = textureAssets.get(file);
            assertNotNull(bytes, () -> archive + " missing texture asset " + file);
            PackSecurity.validatePngHeader(bytes, PackSecurity.MAX_TEXTURE_DIMENSION);
        }
    }

    private static void writeEntry(ZipOutputStream out, String name, String content)
            throws IOException {
        out.putNextEntry(new ZipEntry(name));
        out.write(content.getBytes(StandardCharsets.UTF_8));
        out.closeEntry();
    }
}