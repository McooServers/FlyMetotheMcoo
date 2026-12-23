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
}
