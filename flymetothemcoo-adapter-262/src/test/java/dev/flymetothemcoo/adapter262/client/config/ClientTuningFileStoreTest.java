package dev.flymetothemcoo.adapter262.client.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.physics.TuningCodec;
import dev.flymetothemcoo.core.physics.VehicleTuning;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Path, size and encoding safety contracts for the local tuning preset store. */
class ClientTuningFileStoreTest {
    @TempDir
    Path tempDir;

    @Test
    void vehicleIdIsNormalizedIntoASafeSingleDirectoryName() {
        assertEquals("fmtm__mustang65", ClientTuningFileStore.sanitizeVehicleId("fmtm:mustang65"));
        assertEquals("a_b", ClientTuningFileStore.sanitizeVehicleId("a/b"));
        assertEquals("_", ClientTuningFileStore.sanitizeVehicleId(null));
        assertEquals("_", ClientTuningFileStore.sanitizeVehicleId("   "));
        assertEquals("____", ClientTuningFileStore.sanitizeVehicleId("...."));
        assertFalse(ClientTuningFileStore.sanitizeVehicleId("../evil").contains(".."));
        assertFalse(ClientTuningFileStore.sanitizeVehicleId("../evil").contains("/"));
        assertFalse(ClientTuningFileStore.sanitizeVehicleId("../evil").contains("\\"));
    }

    @Test
    void exportWritesTxtAndAvoidsOverwritingExistingPresets() throws IOException {
        TuningCodec.TuningDocument document = new TuningCodec.TuningDocument(
                TuningCodec.FORMAT_VERSION, "fmtm:mustang65", "Hill Climb",
                new VehicleTuning(0.2f, -0.3f, 0f, 0.4f, 0f, 0f, 0f, 0f, "Hill Climb"));
        String first = ClientTuningFileStore.exportTxt(tempDir, document, "Hill Climb");
        String second = ClientTuningFileStore.exportTxt(tempDir, document, "Hill Climb");
        assertEquals("Hill Climb.txt", first);
        assertEquals("Hill Climb_2.txt", second);
        Path dir = ClientTuningFileStore.vehicleDir(tempDir, "fmtm:mustang65");
        assertTrue(Files.isRegularFile(dir.resolve(first)));
        assertTrue(Files.isRegularFile(dir.resolve(second)));
        String exported = Files.readString(dir.resolve(first), StandardCharsets.UTF_8);
        assertTrue(exported.contains("gearing.final_drive_offset=0.2"));
        assertTrue(exported.contains("vehicle_id=fmtm:mustang65"));
    }

    @Test
    void exportNameCollapsesRepeatedWhitespaceFromDisplayNames() throws IOException {
        TuningCodec.TuningDocument document = new TuningCodec.TuningDocument(
                TuningCodec.FORMAT_VERSION, "fmtm:mustang65", "Ford Mustang '65 / 福特野马 65",
                VehicleTuning.STOCK);
        String fileName = ClientTuningFileStore.exportTxt(tempDir, document,
                "Ford Mustang '65  福特野马 65");
        assertEquals("Ford Mustang 65 福特野马 65.txt", fileName);
        assertFalse(fileName.contains("  "), "export file name must not contain double spaces");
    }

    @Test
    void listOnlyAcceptedExtensionsAndSortByName() throws IOException {
        Path dir = ClientTuningFileStore.vehicleDir(tempDir, "fmtm:mustang65");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("b.json"), "{}", StandardCharsets.UTF_8);
        Files.writeString(dir.resolve("a.txt"), "format_version=1", StandardCharsets.UTF_8);
        Files.writeString(dir.resolve("c.jsonc"), "{}", StandardCharsets.UTF_8);
        Files.writeString(dir.resolve("ignore.md"), "x", StandardCharsets.UTF_8);
        Files.createDirectory(dir.resolve("nested.txt"));
        List<String> files = ClientTuningFileStore.listFiles(tempDir, "fmtm:mustang65");
        assertEquals(List.of("a.txt", "b.json", "c.jsonc"), files);
    }

    @Test
    void importParsesTxtAndRejectsOverlongOrInvalidInput() throws IOException {
        Path dir = ClientTuningFileStore.vehicleDir(tempDir, "fmtm:mustang65");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("ok.txt"),
                "format_version=1\nvehicle_id=fmtm:mustang65\nname=Ok\ntuning.gear_ratio=-0.4\n",
                StandardCharsets.UTF_8);
        TuningCodec.TuningParseResult ok = ClientTuningFileStore.importFile(tempDir,
                "fmtm:mustang65", "ok.txt");
        assertTrue(ok.ok());
        assertEquals(-0.4f, ok.document().tuning().gearRatio());

        byte[] tooLarge = new byte[ClientTuningFileStore.MAX_FILE_BYTES + 1];
        java.util.Arrays.fill(tooLarge, (byte) 'a');
        Files.write(dir.resolve("big.txt"), tooLarge);
        assertEquals("TEXT_TOO_LARGE", ClientTuningFileStore.importFile(tempDir,
                "fmtm:mustang65", "big.txt").errorCode());

        Files.write(dir.resolve("bad.txt"), new byte[] {(byte) 0xC3, (byte) 0x28});
        assertEquals("INVALID_ENCODING", ClientTuningFileStore.importFile(tempDir,
                "fmtm:mustang65", "bad.txt").errorCode());

        assertEquals("INVALID_FILE_NAME", ClientTuningFileStore.importFile(tempDir,
                "fmtm:mustang65", "../secret.txt").errorCode());
        assertEquals("INVALID_FILE_NAME", ClientTuningFileStore.importFile(tempDir,
                "fmtm:mustang65", "C:\\secret.txt").errorCode());
        assertEquals("INVALID_FILE_NAME", ClientTuningFileStore.importFile(tempDir,
                "fmtm:mustang65", "ok.exe").errorCode());
        assertEquals("FILE_NOT_FOUND", ClientTuningFileStore.importFile(tempDir,
                "fmtm:mustang65", "missing.txt").errorCode());
    }

    @Test
    void symlinkedVehicleDirectoryIsRejected() throws IOException {
        Path outside = tempDir.resolve("outside");
        Files.createDirectories(outside);
        Files.writeString(outside.resolve("evil.txt"), "format_version=1", StandardCharsets.UTF_8);
        Path root = tempDir.resolve("root");
        Files.createDirectories(root);
        Path link = root.resolve(ClientTuningFileStore.sanitizeVehicleId("fmtm:linked"));
        try {
            Files.createSymbolicLink(link, outside);
        } catch (UnsupportedOperationException | IOException | SecurityException exception) {
            return; // Windows test environments without symlink privilege: not testable here.
        }
        assertTrue(ClientTuningFileStore.listFiles(root, "fmtm:linked").isEmpty());
        assertEquals("INVALID_FILE_NAME", ClientTuningFileStore.importFile(root, "fmtm:linked",
                "evil.txt").errorCode());
    }

    @Test
    void vehicleDirNeverEscapesTheProvidedRoot() {
        assertThrows(IllegalArgumentException.class,
                () -> ClientTuningFileStore.vehicleDir(null, "fmtm:car"));
        assertEquals("INVALID_FILE_NAME", ClientTuningFileStore.importFile(tempDir, "fmtm:car",
                "..\\..\\evil.txt").errorCode());
    }
}
