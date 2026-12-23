package dev.flymetothemcoo.core.pack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.ia.ModelConfig;
import dev.flymetothemcoo.core.physics.VehicleCollisionBox;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Model-driven collision envelope extraction (4.x/5.0, cube/mesh, AIR core, fallbacks). */
class BBModelCollisionExtractorTest {
    private static final float EPSILON = 1.0E-4f;

    @Test
    void extractsLegacy4xCubeEnvelope() {
        String json = """
                {
                  "meta": {"format_version": "4.10"},
                  "elements": [
                    {"type": "cube", "uuid": "e1", "name": "body",
                     "from": [0, 0, 0], "to": [16, 16, 16], "origin": [0, 0, 0]}
                  ],
                  "outliner": ["e1"]
                }
                """;

        VehicleCollisionBox box = BBModelCollisionExtractor.extract(
                json, VehicleType.GROUND, null, 2f, 2f, 2f);

        assertEquals(0.5f, box.centerX(), EPSILON);
        assertEquals(0.5f, box.centerY(), EPSILON);
        assertEquals(0.5f, box.centerZ(), EPSILON);
        assertEquals(1.0f, box.width(), EPSILON);
        assertEquals(1.0f, box.height(), EPSILON);
        assertEquals(1.0f, box.length(), EPSILON);
    }

    @Test
    void appliesFiveZeroGroupPivotRotation() {
        String json = """
                {
                  "meta": {"format_version": "5.0"},
                  "elements": [
                    {"type": "cube", "uuid": "e1", "name": "body",
                     "from": [-8, 0, -16], "to": [8, 16, 16], "origin": [0, 0, 0]}
                  ],
                  "groups": [
                    {"name": "root", "uuid": "g1", "origin": [0, 0, 8],
                     "rotation": [0, 90, 0], "visibility": true, "children": []}
                  ],
                  "outliner": [{"uuid": "g1", "children": ["e1"]}]
                }
                """;

        VehicleCollisionBox box = BBModelCollisionExtractor.extract(
                json, VehicleType.GROUND, null, 2f, 2f, 2f);

        assertEquals(-0.5f, box.centerX(), EPSILON);
        assertEquals(0.5f, box.centerY(), EPSILON);
        assertEquals(0.5f, box.centerZ(), EPSILON);
        assertEquals(2.0f, box.width(), EPSILON);
        assertEquals(1.0f, box.length(), EPSILON);
    }

    @Test
    void appliesPackScaleYawAndOriginOffset() {
        String json = """
                {
                  "meta": {"format_version": "4.10"},
                  "elements": [
                    {"type": "cube", "uuid": "e1", "name": "body",
                     "from": [0, 0, 0], "to": [16, 16, 16], "origin": [0, 0, 0]}
                  ],
                  "outliner": ["e1"]
                }
                """;
        ModelConfig config = new ModelConfig("body.bbmodel", List.of(), 2.0f, 48f, 1f,
                ModelConfig.PreviewOffset.ZERO, 90f,
                new ModelConfig.OriginOffset(1f, 2f, 3f), "", 1f);

        VehicleCollisionBox box = BBModelCollisionExtractor.extract(
                json, VehicleType.GROUND, config, 2f, 2f, 2f);

        assertEquals(2.0f, box.centerX(), EPSILON);
        assertEquals(3.0f, box.centerY(), EPSILON);
        assertEquals(2.0f, box.centerZ(), EPSILON);
        assertEquals(2.0f, box.width(), EPSILON);
        assertEquals(2.0f, box.height(), EPSILON);
        assertEquals(2.0f, box.length(), EPSILON);
    }

    @Test
    void airCoreDropsLateralWingWhileGroundKeepsWholeBody() {
        String json = """
                {
                  "meta": {"format_version": "4.10"},
                  "elements": [
                    {"type": "cube", "uuid": "fuselage", "name": "fuselage",
                     "from": [-8, 0, -32], "to": [8, 16, 32], "origin": [0, 0, 0]},
                    {"type": "cube", "uuid": "wing", "name": "wing",
                     "from": [-64, 8, -8], "to": [64, 10, 8], "origin": [0, 0, 0]}
                  ],
                  "outliner": ["fuselage", "wing"]
                }
                """;

        VehicleCollisionBox ground = BBModelCollisionExtractor.extract(
                json, VehicleType.GROUND, null, 2f, 2f, 2f);
        VehicleCollisionBox air = BBModelCollisionExtractor.extract(
                json, VehicleType.AIR, null, 2f, 2f, 2f);

        assertEquals(8.0f, ground.width(), EPSILON);
        assertTrue(air.width() <= 1.5f, "air core must exclude the 8-block wing");
        assertEquals(4.0f, air.length(), EPSILON);
    }

    @Test
    void meshElementsContributeVertices() {
        String json = """
                {
                  "meta": {"format_version": "4.10"},
                  "elements": [
                    {"type": "mesh", "uuid": "m1", "name": "hull", "origin": [0, 0, 0],
                     "vertices": {"a": [-16, 0, -16], "b": [16, 0, -16], "c": [0, 32, 16]}}
                  ],
                  "outliner": ["m1"]
                }
                """;

        VehicleCollisionBox box = BBModelCollisionExtractor.extract(
                json, VehicleType.GROUND, null, 2f, 2f, 2f);

        assertEquals(2.0f, box.width(), EPSILON);
        assertEquals(2.0f, box.height(), EPSILON);
        assertEquals(2.0f, box.length(), EPSILON);
        assertEquals(0.0f, box.centerX(), EPSILON);
        assertEquals(1.0f, box.centerY(), EPSILON);
    }

    @Test
    void hiddenElementsAreIgnored() {
        String json = """
                {
                  "meta": {"format_version": "4.10"},
                  "elements": [
                    {"type": "cube", "uuid": "body", "name": "body", "visibility": true,
                     "from": [-8, 0, -16], "to": [8, 16, 16], "origin": [0, 0, 0]},
                    {"type": "cube", "uuid": "hidden", "name": "hidden", "visibility": false,
                     "from": [-128, -64, -128], "to": [128, 128, 128], "origin": [0, 0, 0]}
                  ],
                  "outliner": ["body", "hidden"]
                }
                """;

        VehicleCollisionBox box = BBModelCollisionExtractor.extract(
                json, VehicleType.GROUND, null, 2f, 2f, 2f);

        assertEquals(1.0f, box.width(), EPSILON);
        assertEquals(1.0f, box.height(), EPSILON);
        assertEquals(2.0f, box.length(), EPSILON);
    }

    @Test
    void corruptJsonFallsBackToHitbox() {
        VehicleCollisionBox box = BBModelCollisionExtractor.extract(
                "{ definitely not json", VehicleType.AIR, null, 2.5f, 1.5f, 4.0f);

        assertEquals(2.5f, box.width(), EPSILON);
        assertEquals(1.5f, box.height(), EPSILON);
        assertEquals(4.0f, box.length(), EPSILON);
        assertEquals(0.75f, box.centerY(), EPSILON);
    }

    @Test
    void wholeModelHelperReturnsNullForBrokenInput() {
        assertNull(BBModelCollisionExtractor.extractWholeModel("[]", null));
        assertNotNull(BBModelCollisionExtractor.extractWholeModel("""
                {"meta":{"format_version":"4.10"},"elements":[{"type":"cube","uuid":"e",
                 "from":[0,0,0],"to":[16,16,16],"origin":[0,0,0]}],"outliner":["e"]}
                """, null));
    }
}
