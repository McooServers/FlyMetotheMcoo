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
    void airCoreCutsWingsAuthoredInsideOneLargeMesh() {
        String json = """
                {
                  "meta": {"format_version": "4.10"},
                  "elements": [
                    {"type": "mesh", "uuid": "m1", "name": "fuselage_and_wings",
                     "origin": [0, 0, 0], "rotation": [0, 0, 0], "visibility": true,
                     "vertices": {
                       "f000": [-8, 0, -32], "f001": [8, 0, -32],
                       "f010": [-8, 16, -32], "f011": [8, 16, -32],
                       "f100": [-8, 0, 32], "f101": [8, 0, 32],
                       "f110": [-8, 16, 32], "f111": [8, 16, 32],
                       "w000": [-64, 8, -8], "w001": [64, 8, -8],
                       "w010": [-64, 10, -8], "w011": [64, 10, -8],
                       "w100": [-64, 8, 8], "w101": [64, 8, 8],
                       "w110": [-64, 10, 8], "w111": [64, 10, 8]
                     },
                     "faces": {
                       "f1": {"vertices": ["f000", "f001", "f011", "f010"]},
                       "f2": {"vertices": ["f100", "f110", "f111", "f101"]},
                       "f3": {"vertices": ["f000", "f100", "f101", "f001"]},
                       "f4": {"vertices": ["f010", "f011", "f111", "f110"]},
                       "f5": {"vertices": ["f000", "f010", "f110", "f100"]},
                       "f6": {"vertices": ["f001", "f101", "f111", "f011"]},
                       "w1": {"vertices": ["w000", "w001", "w011", "w010"]},
                       "w2": {"vertices": ["w100", "w110", "w111", "w101"]},
                       "w3": {"vertices": ["w000", "w100", "w101", "w001"]},
                       "w4": {"vertices": ["w010", "w011", "w111", "w110"]},
                       "w5": {"vertices": ["w000", "w010", "w110", "w100"]},
                       "w6": {"vertices": ["w001", "w101", "w111", "w011"]}
                     }}
                  ],
                  "outliner": ["m1"]
                }
                """;

        VehicleCollisionBox ground = BBModelCollisionExtractor.extract(
                json, VehicleType.GROUND, null, 2f, 2f, 2f);
        VehicleCollisionBox air = BBModelCollisionExtractor.extract(
                json, VehicleType.AIR, null, 2f, 2f, 2f);

        assertEquals(8.0f, ground.width(), EPSILON);
        assertTrue(air.width() <= 1.5f,
                "a wing authored inside the same mesh must not survive the AIR core");
        assertEquals(4.0f, air.length(), EPSILON);
        assertTrue(air.height() <= 1.5f, "thin wings must not inflate the core height");
    }

    @Test
    void airCoreKeepsCompactDropletHull() {
        String json = """
                {
                  "meta": {"format_version": "4.10"},
                  "elements": [
                    {"type": "cube", "uuid": "hull", "name": "droplet",
                     "from": [-17, 0, -28], "to": [17, 34, 28], "origin": [0, 0, 0]}
                  ],
                  "outliner": ["hull"]
                }
                """;

        VehicleCollisionBox air = BBModelCollisionExtractor.extract(
                json, VehicleType.AIR, null, 2f, 2f, 2f);

        assertTrue(air.width() >= 1.7f && air.width() <= 2.25f,
                "a compact hull must not be reduced to a stick");
        assertTrue(air.height() >= 1.7f && air.height() <= 2.25f);
        assertTrue(air.length() >= 3.4f && air.length() <= 3.7f);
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
