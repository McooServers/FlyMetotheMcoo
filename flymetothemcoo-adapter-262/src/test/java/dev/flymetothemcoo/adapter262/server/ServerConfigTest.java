package dev.flymetothemcoo.adapter262.server;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Disk-isolated tests for {@code config/flymetothemcoo/server.json} loading and defaults. */
class ServerConfigTest {
    @Test
    void dynamicDrivingDefaultsToSpinUnlessExplicitlyDisabled() {
        assertTrue(ServerConfig.fromJsonForTest("{}").driftSpin());
        assertTrue(ServerConfig.fromJsonForTest("{\"broadcastVehicleDestroyed\":false}").driftSpin());
        var disabled = ServerConfig.fromJsonForTest("{\"driftSpin\":false}");
        assertFalse(ServerConfig.fromJsonForTest(disabled.toJsonForTest()).driftSpin());
        assertFalse(ServerConfig.fromJsonForTest("{\"driftSpin\":\"true\"}").driftSpin());
        var config = ServerConfig.fromJsonForTest("{\"driftSpin\":true}");
        assertTrue(ServerConfig.fromJsonForTest(config.toJsonForTest()).driftSpin());
        assertTrue(config.broadcastVehicleDestroyed());
    }

    @TempDir
    Path directory;

    @Test
    void firstBootCreatesAPrettyPrintedFileWithBroadcastEnabled() throws IOException {
        Path file = directory.resolve("server.json");

        ServerConfig config = ServerConfig.loadFrom(file);

        assertTrue(config.broadcastVehicleDestroyed(), "broadcast defaults to enabled");
        assertTrue(Files.isRegularFile(file), "the default file must be created on first boot");
        String raw = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(raw.contains("\"broadcastVehicleDestroyed\": true"));
        assertTrue(raw.contains("\"driftSpin\": true"));
        assertTrue(raw.contains("\n"), "pretty printing keeps the file readable");
        assertTrue(raw.contains("  "), "pretty printing indents nested members");
    }

    @Test
    void readsStandardKeyFalse() {
        ServerConfig config = ServerConfig.fromJsonForTest("{\"broadcastVehicleDestroyed\":false}");

        assertFalse(config.broadcastVehicleDestroyed());
    }

    @Test
    void readsLegacySnakeCaseAlias() {
        assertFalse(ServerConfig.fromJsonForTest(
                "{\"broadcast_vehicle_destroyed\":false}").broadcastVehicleDestroyed());
        assertTrue(ServerConfig.fromJsonForTest(
                "{\"broadcast_vehicle_destroyed\":true}").broadcastVehicleDestroyed());
    }

    @Test
    void standardKeyWinsWhenBothSpellingsArePresent() {
        ServerConfig config = ServerConfig.fromJsonForTest("""
                {"broadcastVehicleDestroyed": true, "broadcast_vehicle_destroyed": false}
                """);

        assertTrue(config.broadcastVehicleDestroyed());
    }

    @Test
    void missingKeyFallsBackToTheEnabledDefault() {
        assertTrue(ServerConfig.fromJsonForTest("{}").broadcastVehicleDestroyed());
    }

    @Test
    void corruptJsonFallsBackToDefaultsAndIsNeverOverwritten() throws IOException {
        Path file = directory.resolve("server.json");
        String corrupt = "{not valid json";
        Files.writeString(file, corrupt, StandardCharsets.UTF_8);

        ServerConfig config = ServerConfig.loadFrom(file);

        assertTrue(config.broadcastVehicleDestroyed(), "a corrupt file must fall back to defaults");
        assertTrue(Files.readString(file, StandardCharsets.UTF_8).equals(corrupt),
                "the owner's file must be left untouched for manual repair");
    }

    @Test
    void corruptInMemoryJsonFallsBackToDefaults() {
        assertTrue(ServerConfig.fromJsonForTest("null").broadcastVehicleDestroyed());
        assertTrue(ServerConfig.fromJsonForTest("[1, 2]").broadcastVehicleDestroyed());
        assertTrue(ServerConfig.fromJsonForTest("{\"broadcastVehicleDestroyed\":null}")
                .broadcastVehicleDestroyed());
    }

    @Test
    void serialisesOnlyTheStandardCamelCaseKeyWithPrettyPrinting() {
        String json = ServerConfig.fromJsonForTest("{}").toJsonForTest();

        assertTrue(json.contains("\"broadcastVehicleDestroyed\": true"));
        assertFalse(json.contains("broadcast_vehicle_destroyed"));
        assertTrue(json.contains("\n"));
    }

    @Test
    void legacyDiskFileWithoutDriftSpinDefaultsToTrue() throws IOException {
        Path file = directory.resolve("legacy-server.json");
        Files.writeString(file, "{\"broadcastVehicleDestroyed\": false}", StandardCharsets.UTF_8);

        ServerConfig config = ServerConfig.loadFrom(file);

        assertFalse(config.broadcastVehicleDestroyed(), "existing keys keep their value");
        assertTrue(config.driftSpin(), "an old file without driftSpin keeps the true default");
    }

    @Test
    void explicitFalseSurvivesDiskWriteAndReload() throws IOException {
        Path file = directory.resolve("server.json");
        Files.writeString(file, ServerConfig.fromJsonForTest("{\"driftSpin\":false}").toJsonForTest(),
                StandardCharsets.UTF_8);

        ServerConfig first = ServerConfig.loadFrom(file);
        assertFalse(first.driftSpin());
        assertTrue(first.toJsonForTest().contains("\"driftSpin\": false"));

        Files.writeString(file, first.toJsonForTest(), StandardCharsets.UTF_8);
        assertFalse(ServerConfig.loadFrom(file).driftSpin(), "the false value must survive a reload");
    }

    @Test
    void nonBooleanDiskValuesDisableDriftSpin() throws IOException {
        Path file = directory.resolve("server.json");
        for (String raw : new String[]{"{\"driftSpin\":1}", "{\"driftSpin\":\"true\"}",
                "{\"driftSpin\":null}", "{\"driftSpin\":{}}"}) {
            Files.writeString(file, raw, StandardCharsets.UTF_8);
            assertFalse(ServerConfig.loadFrom(file).driftSpin(), raw);
        }
    }

    @Test
    void updatingBroadcastFlagDoesNotChangeDriftSpin() {
        ServerConfig config = ServerConfig.fromJsonForTest("{\"driftSpin\":false}");

        config.setBroadcastVehicleDestroyed(true);

        assertTrue(config.broadcastVehicleDestroyed());
        assertFalse(config.driftSpin(), "an unrelated server setting must not reset the drift policy");
    }

    @Test
    void vehicleCollisionDefaultsToTrueAndOnlyAnExplicitBooleanFalseDisablesIt() {
        assertTrue(ServerConfig.fromJsonForTest("{}").vehicleCollision());
        assertTrue(ServerConfig.fromJsonForTest(
                "{\"vehicleCollision\":true}").vehicleCollision());
        assertFalse(ServerConfig.fromJsonForTest(
                "{\"vehicleCollision\":false}").vehicleCollision());
        assertFalse(ServerConfig.fromJsonForTest(
                "{\"vehicleCollision\":\"true\"}").vehicleCollision());
        assertFalse(ServerConfig.fromJsonForTest(
                "{\"vehicleCollision\":1}").vehicleCollision());
        assertFalse(ServerConfig.fromJsonForTest(
                "{\"vehicleCollision\":null}").vehicleCollision());
    }

    @Test
    void vehicleCollisionIsPersistedAndSurvivesADiskReload() throws IOException {
        Path file = directory.resolve("server.json");
        ServerConfig defaults = ServerConfig.loadFrom(file);
        assertTrue(defaults.vehicleCollision());
        assertTrue(Files.readString(file, StandardCharsets.UTF_8)
                .contains("\"vehicleCollision\": true"));

        Files.writeString(file, "{\"vehicleCollision\":false}", StandardCharsets.UTF_8);
        ServerConfig reloaded = ServerConfig.loadFrom(file);
        assertFalse(reloaded.vehicleCollision());
        assertTrue(reloaded.toJsonForTest().contains("\"vehicleCollision\": false"));
    }

    @Test
    void reloadPicksUpVehicleCollisionChangesFromDisk() throws IOException {
        Path file = directory.resolve("hot-reload-server.json");
        Files.writeString(file, "{\"vehicleCollision\":false}", StandardCharsets.UTF_8);
        ServerConfig first = ServerConfig.loadFrom(file);
        assertFalse(first.vehicleCollision());

        Files.writeString(file, "{\"vehicleCollision\":true}", StandardCharsets.UTF_8);
        ServerConfig second = ServerConfig.loadFrom(file);
        assertTrue(second.vehicleCollision(), "a reload must re-read the new value");
    }

    @Test
    void backfillsMissingCanonicalKeysWhileKeepingAnExplicitFalse() throws IOException {
        Path file = directory.resolve("old-server.json");
        Files.writeString(file, "{\"broadcastVehicleDestroyed\": false}", StandardCharsets.UTF_8);

        ServerConfig config = ServerConfig.loadFrom(file);

        assertFalse(config.broadcastVehicleDestroyed(), "the existing false must be preserved");
        assertTrue(config.driftSpin(), "a missing driftSpin keeps the true default");
        assertTrue(config.vehicleCollision(), "a missing vehicleCollision keeps the true default");
        JsonObject rewritten = JsonParser.parseString(
                Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
        assertFalse(rewritten.get("broadcastVehicleDestroyed").getAsBoolean());
        assertTrue(rewritten.get("driftSpin").getAsBoolean());
        assertTrue(rewritten.get("vehicleCollision").getAsBoolean());
    }

    @Test
    void backfillsLegacySpellingWithTheResolvedBooleanValue() throws IOException {
        Path file = directory.resolve("legacy-alias-server.json");
        Files.writeString(file, "{\"broadcast_vehicle_destroyed\": false}", StandardCharsets.UTF_8);

        ServerConfig config = ServerConfig.loadFrom(file);

        assertFalse(config.broadcastVehicleDestroyed());
        JsonObject rewritten = JsonParser.parseString(
                Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
        assertFalse(rewritten.get("broadcastVehicleDestroyed").getAsBoolean(),
                "the canonical key must mirror the legacy false");
        assertTrue(rewritten.get("driftSpin").getAsBoolean());
        assertTrue(rewritten.get("vehicleCollision").getAsBoolean());
        assertTrue(rewritten.has("broadcast_vehicle_destroyed"),
                "the legacy entry itself must be preserved");
    }

    @Test
    void completeFileIsNeverRewritten() throws IOException {
        Path file = directory.resolve("complete-server.json");
        String original = "{\"broadcastVehicleDestroyed\": true, \"driftSpin\": \"bad\", \"vehicleCollision\": false}";
        Files.writeString(file, original, StandardCharsets.UTF_8);
        byte[] before = Files.readAllBytes(file);

        ServerConfig config = ServerConfig.loadFrom(file);

        assertTrue(config.broadcastVehicleDestroyed());
        assertFalse(config.driftSpin(), "non-boolean values keep their existing meaning");
        assertFalse(config.vehicleCollision());
        assertArrayEquals(before, Files.readAllBytes(file),
                "a file that already has every canonical key must not be rewritten");
    }

    @Test
    void completeFileKeepsItsLastModifiedTime() throws IOException {
        Path file = directory.resolve("mtime-server.json");
        Files.writeString(file,
                "{\"broadcastVehicleDestroyed\": true, \"driftSpin\": true, \"vehicleCollision\": true}",
                StandardCharsets.UTF_8);
        FileTime pinned = FileTime.fromMillis(1_700_000_000_000L);
        Files.setLastModifiedTime(file, pinned);

        ServerConfig.loadFrom(file);

        assertEquals(pinned.toMillis(), Files.getLastModifiedTime(file).toMillis(),
                "a complete file must not be rewritten (mtime untouched)");
    }

    @Test
    void corruptFileIsNeverBackfilledOrOverwritten() throws IOException {
        Path file = directory.resolve("corrupt-server.json");
        String corrupt = "{not valid json";
        Files.writeString(file, corrupt, StandardCharsets.UTF_8);

        ServerConfig config = ServerConfig.loadFrom(file);

        assertTrue(config.broadcastVehicleDestroyed());
        assertTrue(config.driftSpin());
        assertTrue(config.vehicleCollision());
        assertArrayEquals(corrupt.getBytes(StandardCharsets.UTF_8), Files.readAllBytes(file),
                "a corrupt file must stay untouched for manual repair");
    }

    @Test
    void nonObjectJsonFileIsNeverBackfilledOrOverwritten() throws IOException {
        Path file = directory.resolve("array-server.json");
        String array = "[1, 2, 3]";
        Files.writeString(file, array, StandardCharsets.UTF_8);

        ServerConfig config = ServerConfig.loadFrom(file);

        assertTrue(config.broadcastVehicleDestroyed());
        assertTrue(config.driftSpin());
        assertTrue(config.vehicleCollision());
        assertArrayEquals(array.getBytes(StandardCharsets.UTF_8), Files.readAllBytes(file),
                "a non-object JSON document must stay untouched");
    }

    @Test
    void backfillPreservesUnknownCustomFields() throws IOException {
        Path file = directory.resolve("custom-server.json");
        Files.writeString(file,
                "{\"driftSpin\": false, \"myCustomFlag\": \"keep-me\", \"nested\": {\"x\": 1}}",
                StandardCharsets.UTF_8);

        ServerConfig config = ServerConfig.loadFrom(file);

        assertFalse(config.driftSpin());
        JsonObject rewritten = JsonParser.parseString(
                Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
        assertEquals("keep-me", rewritten.get("myCustomFlag").getAsString());
        assertEquals(1, rewritten.getAsJsonObject("nested").get("x").getAsInt());
        assertFalse(rewritten.get("driftSpin").getAsBoolean());
        assertTrue(rewritten.get("broadcastVehicleDestroyed").getAsBoolean());
        assertTrue(rewritten.get("vehicleCollision").getAsBoolean());
    }
}
