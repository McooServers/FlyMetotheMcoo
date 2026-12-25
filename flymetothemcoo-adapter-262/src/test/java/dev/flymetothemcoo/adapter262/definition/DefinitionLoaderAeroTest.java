package dev.flymetothemcoo.adapter262.definition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.physics.FixedWingAeroProfile;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Issue #14 {@code physics.aero} parsing, override and per-pack isolation. */
class DefinitionLoaderAeroTest {
    private static final Logger LOGGER = LoggerFactory.getLogger("DefinitionLoaderAeroTest");

    @Test
    void absentAeroBlockInfersTemplateAndSpeedsForLegacyFixedWingPacks() {
        VehicleDefinition definition = parse("""
                {"id":"test:legacy_biplane","type":"AIR","flight_profile":"AIRPLANE",
                 "properties":{"engineSpeed":0.0275,"rollFactor":45,"mass":1}}
                """);
        assertNotNull(definition.aero(), "legacy AIRPLANE must receive an inferred aero config");
        assertEquals(FixedWingAeroProfile.BIPLANE.cl0(), definition.aero().cl0(), 1.0E-6f);
        assertEquals(13.75f, definition.aero().referenceSpeed(), 0.01f);
        assertTrue(definition.aero().stallSpeed() > 0f);
        assertEquals(definition.aero().stallSpeed(), definition.stallSpeed(), 1.0E-6f);
    }

    @Test
    void namedTemplateAndNumericOverridesAreApplied() {
        VehicleDefinition definition = parse("""
                {"id":"test:jet_override","type":"AIR","flight_profile":"AIRPLANE",
                 "properties":{"engineSpeed":0.08,"rollFactor":32},
                 "physics":{"aero":{"profile":"JET","cl0":0.3,
                  "reference_speed":33,"induced_drag":0.02,"assist_auto_level":0.1}}}
                """);
        assertNotNull(definition.aero());
        assertEquals(0.3f, definition.aero().cl0(), 1.0E-6f);
        assertEquals(FixedWingAeroProfile.JET.liftSlope(), definition.aero().liftSlope(), 1.0E-6f);
        assertEquals(33f, definition.aero().referenceSpeed(), 1.0E-6f);
        assertEquals(0.02f, definition.aero().inducedDrag(), 1.0E-6f);
        assertEquals(0.1f, definition.aero().assistAutoLevel(), 1.0E-6f);
    }

    @Test
    void limitsStallSpeedSeedsTheAeroConfigAfterTemplateSelection() {
        VehicleDefinition definition = parse("""
                {"id":"test:stall_override","type":"AIR","flight_profile":"AIRPLANE",
                 "properties":{"engineSpeed":0.05},
                 "limits":{"stall_speed":7.5},
                 "physics":{"aero":{"profile":"CRUISER"}}}
                """);
        assertEquals(FixedWingAeroProfile.CRUISER.cl0(), definition.aero().cl0(), 1.0E-6f);
        assertEquals(7.5f, definition.aero().stallSpeed(), 1.0E-6f);
        assertEquals(7.5f, definition.stallSpeed(), 1.0E-6f);
    }

    @Test
    void templateOnlyPackUsesTemplateDefaults() {
        VehicleDefinition definition = parse("""
                {"id":"test:aerobatic","type":"AIR","flight_profile":"AIRPLANE",
                 "physics":{"aero":{"profile":"aerobatic"}}}
                """);
        assertEquals(FixedWingAeroProfile.AEROBATIC.cl0(), definition.aero().cl0(), 1.0E-6f);
        assertEquals(FixedWingAeroProfile.AEROBATIC.rollResponse(),
                definition.aero().rollResponse(), 1.0E-6f);
    }

    @Test
    void unknownProfileRejectsOnlyThePack() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () -> parse("""
                {"id":"test:bad_profile","type":"AIR","flight_profile":"AIRPLANE",
                 "physics":{"aero":{"profile":"SPACECRAFT"}}}
                """));
        assertTrue(error.getMessage().contains("unknown physics.aero.profile"),
                error.getMessage());
    }

    @Test
    void outOfRangeAndNonNumericValuesRejectOnlyThePack() {
        assertAeroInvalid("""
                {"id":"test:max_lift","type":"AIR","flight_profile":"AIRPLANE",
                 "physics":{"aero":{"max_lift_g":99}}}
                """, "max_lift_g");
        assertAeroInvalid("""
                {"id":"test:not_number","type":"AIR","flight_profile":"AIRPLANE",
                 "physics":{"aero":{"cl0":"hello"}}}
                """, "cl0");
        assertAeroInvalid("""
                {"id":"test:infinite","type":"AIR","flight_profile":"AIRPLANE",
                 "physics":{"aero":{"reference_speed":1e400}}}
                """, "reference_speed");
        assertAeroInvalid("""
                {"id":"test:stall_high","type":"AIR","flight_profile":"AIRPLANE",
                 "physics":{"aero":{"reference_speed":10,"stall_speed":12}}}
                """, "stall_speed");
    }

    @Test
    void aeroBlockOnNonFixedWingIsIgnoredWithoutCrashing() {
        VehicleDefinition ground = parse("""
                {"id":"test:ground_aero","type":"GROUND","flight_profile":"GROUND_BASIC",
                 "physics":{"aero":{"profile":"JET"}}}
                """);
        assertNull(ground.aero());
        VehicleDefinition helicopter = parse("""
                {"id":"test:heli_aero","type":"AIR","flight_profile":"HELICOPTER",
                 "physics":{"aero":{"profile":"JET"}}}
                """);
        assertNull(helicopter.aero());
    }

    private static void assertAeroInvalid(String json, String field) {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> parse(json));
        assertTrue(error.getMessage().contains("physics.aero." + field)
                        || error.getMessage().contains(field),
                "expected field " + field + " in: " + error.getMessage());
    }

    private static VehicleDefinition parse(String json) {
        JsonObject object = JsonParser.parseString(json).getAsJsonObject();
        return DefinitionLoader.parseJsonObject(object, "test", false, LOGGER);
    }
}
