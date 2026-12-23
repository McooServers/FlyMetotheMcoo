package dev.flymetothemcoo.adapter262.client.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.appearance.AmbientLightMode;
import dev.flymetothemcoo.core.appearance.VehicleAppearance;
import dev.flymetothemcoo.core.physics.GroundTuningAxes;
import dev.flymetothemcoo.core.physics.VehicleTuning;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** File-format, safety and graceful-recovery contracts for the four-slot preset store. */
class ClientPresetSlotStoreTest {
    @TempDir
    Path tempDir;

    @Test
    void tuningSlotsRoundTripOverwriteAndClear() throws IOException {
        VehicleTuning tuning = tuning();
        ClientPresetSlotStore.saveTuningSlot(tempDir, "fmtm:car", 1, "  A\u0001B  ", tuning);
        ClientPresetSlotStore.TuningSlot[] slots =
                ClientPresetSlotStore.loadTuningSlots(tempDir, "fmtm:car");
        assertEquals(4, slots.length);
        assertNull(slots[0]);
        assertNotNull(slots[1]);
        assertEquals(1, slots[1].index());
        assertEquals("AB", slots[1].name());
        assertEquals(tuning, slots[1].tuning());
        assertTrue(Files.isRegularFile(tempDir.resolve("tuning").resolve("fmtm__car.json")));

        ClientPresetSlotStore.saveTuningSlot(tempDir, "fmtm:car", 1, "Second", tuning);
        slots = ClientPresetSlotStore.loadTuningSlots(tempDir, "fmtm:car");
        assertEquals("Second", slots[1].name());

        ClientPresetSlotStore.clearTuningSlot(tempDir, "fmtm:car", 1);
        slots = ClientPresetSlotStore.loadTuningSlots(tempDir, "fmtm:car");
        assertNull(slots[1]);
    }

    @Test
    void appearanceSlotsRoundTripAndTypeCapabilitiesAreSanitized() throws IOException {
        VehicleAppearance source = new VehicleAppearance(0x112233, 0x445566, true,
                AmbientLightMode.RAINBOW, 0x778899, 0xAABBCC, 5.5f, true, 0x00FF00);
        ClientPresetSlotStore.saveAppearanceSlot(tempDir, VehicleType.AIR, 2, "Air", source);
        ClientPresetSlotStore.AppearanceSlot[] loaded =
                ClientPresetSlotStore.loadAppearanceSlots(tempDir, VehicleType.AIR);
        assertNotNull(loaded[2]);
        assertEquals(source.sanitize(VehicleType.AIR), loaded[2].appearance());
        assertFalse(loaded[2].appearance().ambientEnabled(),
                "AIR appearance slots must sanitize ambient light off");
        assertEquals(AmbientLightMode.OFF, loaded[2].appearance().ambientMode());
        assertTrue(loaded[2].appearance().smokeEnabled(),
                "AIR appearance slots must keep performance smoke");
        assertTrue(Files.isRegularFile(tempDir.resolve("appearance").resolve("air.json")));

        ClientPresetSlotStore.saveAppearanceSlot(tempDir, VehicleType.GROUND, 0, "Ground",
                source);
        loaded = ClientPresetSlotStore.loadAppearanceSlots(tempDir, VehicleType.GROUND);
        assertNotNull(loaded[0]);
        assertFalse(loaded[0].appearance().smokeEnabled());
        assertTrue(loaded[0].appearance().ambientEnabled(),
                "GROUND appearance slots must keep ambient light");
        assertEquals(source.sanitize(VehicleType.GROUND), loaded[0].appearance());

        ClientPresetSlotStore.clearAppearanceSlot(tempDir, VehicleType.AIR, 2);
        loaded = ClientPresetSlotStore.loadAppearanceSlots(tempDir, VehicleType.AIR);
        assertNull(loaded[2]);
    }

    @Test
    void slotNamesAreStrippedTrimmedAndCapped() throws IOException {
        ClientPresetSlotStore.saveTuningSlot(tempDir, "car", 0,
                "x".repeat(60) + "\n", tuning());
        ClientPresetSlotStore.TuningSlot[] slots =
                ClientPresetSlotStore.loadTuningSlots(tempDir, "car");
        assertEquals(ClientPresetSlotStore.MAX_NAME_CHARS, slots[0].name().length());
        assertFalse(slots[0].name().contains("\n"));
    }

    @Test
    void corruptAndOversizedFilesDegradeToEmptySlots() throws IOException {
        Path tuningDir = tempDir.resolve("tuning");
        Files.createDirectories(tuningDir);
        Files.writeString(tuningDir.resolve("bad.json"), "{not-json",
                StandardCharsets.UTF_8);
        ClientPresetSlotStore.TuningSlot[] tuning =
                ClientPresetSlotStore.loadTuningSlots(tempDir, "bad");
        assertEquals(4, tuning.length);
        for (ClientPresetSlotStore.TuningSlot slot : tuning) {
            assertNull(slot);
        }

        Path appearanceDir = tempDir.resolve("appearance");
        Files.createDirectories(appearanceDir);
        Files.writeString(appearanceDir.resolve("ground.json"), "{oops", StandardCharsets.UTF_8);
        ClientPresetSlotStore.AppearanceSlot[] corruptGround =
                ClientPresetSlotStore.loadAppearanceSlots(tempDir, VehicleType.GROUND);
        for (ClientPresetSlotStore.AppearanceSlot slot : corruptGround) {
            assertNull(slot);
        }
        byte[] tooLarge = new byte[ClientPresetSlotStore.MAX_FILE_BYTES + 1];
        java.util.Arrays.fill(tooLarge, (byte) 'x');
        Files.write(appearanceDir.resolve("air.json"), tooLarge);
        ClientPresetSlotStore.AppearanceSlot[] appearance =
                ClientPresetSlotStore.loadAppearanceSlots(tempDir, VehicleType.AIR);
        assertEquals(4, appearance.length);
        for (ClientPresetSlotStore.AppearanceSlot slot : appearance) {
            assertNull(slot);
        }
    }

    @Test
    void invalidSlotIndicesAreRejected() {
        VehicleTuning tuning = tuning();
        assertThrows(IllegalArgumentException.class,
                () -> ClientPresetSlotStore.saveTuningSlot(tempDir, "car", -1, "Bad", tuning));
        assertThrows(IllegalArgumentException.class,
                () -> ClientPresetSlotStore.saveTuningSlot(tempDir, "car",
                        ClientPresetSlotStore.SLOT_COUNT, "Bad", tuning));
        assertThrows(IllegalArgumentException.class,
                () -> ClientPresetSlotStore.clearTuningSlot(tempDir, "car",
                        ClientPresetSlotStore.SLOT_COUNT));
        assertThrows(IllegalArgumentException.class,
                () -> ClientPresetSlotStore.saveAppearanceSlot(tempDir, VehicleType.AIR, -1,
                        "Bad", VehicleAppearance.DEFAULT));
    }

    @Test
    void symlinkedFilesAreRejectedOnReadAndWrite() throws IOException {
        Path outside = tempDir.resolve("outside.json");
        Files.writeString(outside, "{\"slots\":[]}", StandardCharsets.UTF_8);
        Path tuningDir = tempDir.resolve("tuning");
        Files.createDirectories(tuningDir);
        Path link = tuningDir.resolve("fmtm__linked.json");
        try {
            Files.createSymbolicLink(link, outside);
        } catch (UnsupportedOperationException | IOException | SecurityException exception) {
            return; // Windows test environments without symlink privilege: not testable here.
        }
        ClientPresetSlotStore.TuningSlot[] slots =
                ClientPresetSlotStore.loadTuningSlots(tempDir, "fmtm:linked");
        for (ClientPresetSlotStore.TuningSlot slot : slots) {
            assertNull(slot);
        }
        assertThrows(IOException.class, () -> ClientPresetSlotStore.saveTuningSlot(
                tempDir, "fmtm:linked", 0, "Link", tuning()));
    }

    private static VehicleTuning tuning() {
        GroundTuningAxes advanced = new GroundTuningAxes(
                0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f, 0.9f, 1f, -1f,
                0.25f, -0.25f, 0.5f, -0.5f, 0.75f, 0.33f, 0.66f, -0.33f, 0.4f, 0.2f);
        return new VehicleTuning(0.3f, -0.4f, 0.2f, -0.6f, 0.7f, 0.1f, -0.2f, 0.3f,
                "My Tune", advanced);
    }
}
