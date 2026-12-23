package dev.flymetothemcoo.adapter262.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.flymetothemcoo.adapter262.definition.LoadedPack;
import dev.flymetothemcoo.adapter262.definition.PackZipLoader;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.pack.BBModelCollisionExtractor;
import dev.flymetothemcoo.core.pack.PackReloadPlanner.EntryResult;
import dev.flymetothemcoo.core.physics.VehicleCollisionBox;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * End-to-end extraction over the real local pack archive set. Prints a per-pack dimension
 * summary and asserts ground bodies match their hitbox/body_length while air cores stay
 * significantly narrower than the authored wingspan (never a full-wing OBB).
 */
class VehiclePairCollisionRealPacksTest {
    private static final Logger LOGGER = LoggerFactory.getLogger("vehicle-collision-real-packs");

    @Test
    void allRealPacksProduceSaneCollisionEnvelopes() throws Exception {
        Path packs = locatePacks();
        assumeTrue(packs != null, "local 载具包 directory is not present in this checkout");
        List<Path> zips = new ArrayList<>();
        try (var stream = Files.list(packs)) {
            stream.filter(path -> path.toString().toLowerCase().endsWith(".zip"))
                    .sorted().forEach(zips::add);
        }
        assumeTrue(!zips.isEmpty(), "no local pack zips to validate");
        int loaded = 0;
        for (Path zip : zips) {
            EntryResult<LoadedPack> result = PackZipLoader.loadZip(zip, LOGGER);
            if (!result.succeeded()) {
                // Archived research/legacy packs in the local folder must not fail this audit;
                // the production loader already isolates them. Only assert loaded definitions.
                LOGGER.warn("pack skipped: {} ({})", zip.getFileName(), result.error());
                continue;
            }
            loaded++;
            VehicleDefinition definition = result.value().definition();
            VehicleCollisionBox box = definition.effectiveCollisionBox();
            assertTrue(box.width() > 0f && box.height() > 0f && box.length() > 0f,
                    zip.getFileName() + " produced a degenerate collision box");
            if (definition.isGround()) {
                assertEquals(definition.hitbox().width(), box.width(),
                        Math.max(0.35f, definition.hitbox().width() * 0.20f),
                        zip.getFileName() + " ground width should match the proxy hitbox");
                float bodyLength = definition.groundPhysics() == null
                        ? 0f : definition.groundPhysics().bodyLength();
                if (bodyLength > 0f) {
                    assertEquals(bodyLength, box.length(), Math.max(0.75f, bodyLength * 0.20f),
                            zip.getFileName() + " ground length should match body_length");
                }
                assertTrue(box.height() <= 3.5f, zip.getFileName() + " car height looks unphysical");
            } else {
                VehicleCollisionBox whole = wholeModel(zip, definition.model());
                if (whole != null) {
                    assertTrue(box.width() <= whole.width() * 0.90f,
                            zip.getFileName() + " air core must stay narrower than the full wingspan: "
                                    + box.width() + " vs " + whole.width());
                    assertTrue(box.length() >= whole.length() * 0.60f,
                            zip.getFileName() + " air core length must not be truncated: "
                                    + box.length() + " vs " + whole.length());
                }
                assertTrue(box.width() >= 0.8f,
                        zip.getFileName() + " air core must never collapse into a stick");
            }
            LOGGER.info(String.format(
                    "OBB %-32s %-6s core=%6.2f x %6.2f x %6.2f centre=(%.2f,%.2f,%.2f)",
                    zip.getFileName(), definition.type(), box.width(), box.height(), box.length(),
                    box.centerX(), box.centerY(), box.centerZ()));
        }
        assertTrue(loaded >= 10, "expected the real local pack set to load, loaded=" + loaded);
    }

    private static Path locatePacks() {
        Path direct = Path.of("载具包");
        if (Files.isDirectory(direct)) {
            return direct;
        }
        Path parent = Path.of("..", "载具包");
        return Files.isDirectory(parent) ? parent : null;
    }

    private static VehicleCollisionBox wholeModel(Path zip,
                                                  dev.flymetothemcoo.core.ia.ModelConfig modelConfig)
            throws Exception {
        String model = null;
        try (InputStream in = Files.newInputStream(zip);
             ZipInputStream stream = new ZipInputStream(in, StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = stream.getNextEntry()) != null) {
                if (entry.getName().toLowerCase().endsWith(".bbmodel")) {
                    model = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
                    break;
                }
            }
        }
        if (model == null) {
            return null;
        }
        return BBModelCollisionExtractor.extractWholeModel(model, modelConfig);
    }
}
