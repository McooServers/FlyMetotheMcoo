package dev.flymetothemcoo.adapter262.definition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.physics.VehicleCollisionBox;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Optional {@code collision_box} parsing and its hitbox fallback contract. */
class DefinitionLoaderCollisionBoxTest {
    private static final Logger LOGGER = LoggerFactory.getLogger("DefinitionLoaderCollisionBoxTest");

    @Test
    void absentBlockLeavesTheDefinitionWithoutAnOverride() {
        VehicleDefinition definition = parse("""
                {"id":"test:no-collision-box","type":"GROUND","hitbox":{"width":2.5,"height":1.8}}
                """);

        assertNull(definition.collisionBox());
        VehicleCollisionBox fallback = definition.effectiveCollisionBox();
        assertNotNull(fallback);
        assertEquals(2.5f, fallback.width(), 1.0E-4f);
        assertEquals(1.8f, fallback.height(), 1.0E-4f);
    }

    @Test
    void explicitArrayOffsetIsParsed() {
        VehicleDefinition definition = parse("""
                {"id":"test:array","type":"GROUND",
                 "hitbox":{"width":2.0,"height":1.0},
                 "collision_box":{"width":3.0,"height":2.0,"length":5.0,"offset":[0.1,1.0,-0.2]}}
                """);

        VehicleCollisionBox box = definition.effectiveCollisionBox();
        assertEquals(3.0f, box.width(), 1.0E-4f);
        assertEquals(2.0f, box.height(), 1.0E-4f);
        assertEquals(5.0f, box.length(), 1.0E-4f);
        assertEquals(0.1f, box.centerX(), 1.0E-4f);
        assertEquals(1.0f, box.centerY(), 1.0E-4f);
        assertEquals(-0.2f, box.centerZ(), 1.0E-4f);
    }

    @Test
    void explicitObjectOffsetIsParsedAndDefaultsYToHalfHeight() {
        VehicleDefinition objectOffset = parse("""
                {"id":"test:object","type":"AIR",
                 "collision_box":{"width":2.0,"height":1.0,"length":4.0,"offset":{"x":0.5,"z":0.25}}}
                """);
        VehicleCollisionBox box = objectOffset.effectiveCollisionBox();
        assertEquals(0.5f, box.centerX(), 1.0E-4f);
        assertEquals(0.5f, box.centerY(), 1.0E-4f);
        assertEquals(0.25f, box.centerZ(), 1.0E-4f);

        VehicleDefinition defaultOffset = parse("""
                {"id":"test:default-offset","type":"AIR",
                 "collision_box":{"width":2.0,"height":1.0,"length":4.0}}
                """);
        assertEquals(0.5f, defaultOffset.effectiveCollisionBox().centerY(), 1.0E-4f);
    }

    @Test
    void malformedCollisionBoxIsRejected() {
        assertInvalid("""
                {"id":"test:missing","type":"GROUND","collision_box":{"height":1.0,"length":2.0}}
                """);
        assertInvalid("""
                {"id":"test:negative","type":"GROUND",
                 "collision_box":{"width":-1.0,"height":1.0,"length":2.0}}
                """);
        assertInvalid("""
                {"id":"test:offset","type":"GROUND",
                 "collision_box":{"width":1.0,"height":1.0,"length":2.0,"offset":[1,2]}}
                """);
        assertInvalid("""
                {"id":"test:type","type":"GROUND",
                 "collision_box":{"width":1.0,"height":1.0,"length":2.0,"offset":"bad"}}
                """);
    }

    private static void assertInvalid(String json) {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> parse(json));
        assertTrue(error.getMessage().startsWith("COLLISION_BOX_INVALID:"), error.getMessage());
    }

    private static VehicleDefinition parse(String json) {
        JsonObject object = JsonParser.parseString(json).getAsJsonObject();
        return DefinitionLoader.parseJsonObject(object, "test", false, LOGGER);
    }
}
