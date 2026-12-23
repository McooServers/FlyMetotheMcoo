package dev.flymetothemcoo.adapter262.server;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
}
