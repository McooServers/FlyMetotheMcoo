package dev.flymetothemcoo.adapter262.definition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.physics.DriveLayout;
import dev.flymetothemcoo.core.physics.GroundPhysicsConfig;
import dev.flymetothemcoo.core.physics.GroundProfile;
import dev.flymetothemcoo.core.physics.GroundTuningBounds;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Schema v3 {@code ground} section parsing and back-compatibility for existing GROUND packs. */
class DefinitionLoaderGroundTest {
    private static final Logger LOGGER = LoggerFactory.getLogger("DefinitionLoaderGroundTest");

    @Test
    void optionalTiresPreserveExistingProfiles() {
        for (var profile : GroundProfile.values()) {
            String base = "{\"id\":\"test:car\",\"type\":\"GROUND\",\"ground\":{\"profile\":\"" + profile + "\"";
            var original = parse(base + "}}").groundPhysics();
            var explicit = parse(base + ",\"tire_type\":\"DEFAULT\"}}").groundPhysics();
            assertEquals(original, explicit);
            assertEquals(dev.flymetothemcoo.core.physics.TireType.DEFAULT, original.tireType());
            var a = new dev.flymetothemcoo.core.physics.GroundPhysicsSolver(original,0,64,0,0);
            var b = new dev.flymetothemcoo.core.physics.GroundPhysicsSolver(explicit,0,64,0,0);
            for (int i = 0; i < 300; i++) {
                var control = new dev.flymetothemcoo.core.VehicleInput(i,1,.6f,0,false,i % 100 > 90);
                var frame = new dev.flymetothemcoo.core.physics.VehiclePhysicsInput(control,true,false,false,
                        64,false,0,null,i >= 100,i >= 200);
                a.step(frame);
                b.step(frame);
                assertEquals(a.state(), b.state());
            }
            for (var tire : dev.flymetothemcoo.core.physics.TireType.values()) {
                assertEquals(tire, parse(base + ",\"tire_type\":\"" + tire + "\"}}").groundPhysics().tireType());
            }
            assertThrows(IllegalArgumentException.class, () -> parse(base + ",\"tire_type\":\"UNKNOWN\"}}"));
        }
    }

    @Test
    void groundVehicleWithoutSectionFallsBackToStreetDefaults() {
        VehicleDefinition definition = parse("""
                {"id":"test:legacy_ground","type":"GROUND"}
                """);
        GroundPhysicsConfig config = definition.groundPhysics();
        assertNotNull(config);
        assertEquals(GroundProfile.STREET, config.profile());
        assertEquals(0.5f, config.stepHeight(), 1.0e-6f);
        assertEquals(28.0f, config.maxForwardSpeed(), 1.0e-6f);
    }

    @Test
    void airVehicleWithoutSectionKeepsNullGroundPhysics() {
        VehicleDefinition definition = parse("""
                {"id":"test:legacy_air","type":"AIR"}
                """);
        assertNull(definition.groundPhysics());
    }

    @Test
    void allThreeProfilesParseAndSelectTheirDefaults() {
        assertEquals(GroundProfile.STREET, parse("""
                {"id":"test:street","type":"GROUND","ground":{"profile":"STREET"}}
                """).groundPhysics().profile());
        assertEquals(GroundProfile.RACE, parse("""
                {"id":"test:race","type":"GROUND","ground":{"profile":"RACE"}}
                """).groundPhysics().profile());
        VehicleDefinition offroad = parse("""
                {"id":"test:offroad","type":"GROUND","ground":{"profile":"OFFROAD"}}
                """);
        assertEquals(GroundProfile.OFFROAD, offroad.groundPhysics().profile());
        assertEquals(1.0f, offroad.groundPhysics().stepHeight(), 1.0e-6f);
        assertEquals(21.0f, offroad.groundPhysics().maxForwardSpeed(), 1.0e-6f);
    }

    @Test
    void customValuesAndWheelPositionsOverrideTheProfileTemplate() {
        VehicleDefinition definition = parse("""
                {"id":"test:custom_ground","type":"GROUND","ground":{
                 "profile":"RACE",
                 "max_forward_speed":33.5,
                 "step_height":0.2,
                 "grip":0.71,
                 "wheelbase":2.8,
                 "track_width":1.7,
                 "body_length":5.1,
                 "wheel_positions":[[-0.85,0,1.4],[0.85,0,1.4],[-0.85,0,-1.4],[0.85,0,-1.4]]
                }}
                """);
        GroundPhysicsConfig config = definition.groundPhysics();
        assertEquals(GroundProfile.RACE, config.profile());
        assertEquals(33.5f, config.maxForwardSpeed(), 1.0e-6f);
        assertEquals(0.2f, config.stepHeight(), 1.0e-6f);
        assertEquals(0.71f, config.grip(), 1.0e-6f);
        assertEquals(2.8f, config.wheelbase(), 1.0e-6f);
        assertEquals(1.7f, config.trackWidth(), 1.0e-6f);
        assertEquals(5.1f, config.bodyLength(), 1.0e-6f);
        assertEquals(-0.85f, config.wheelPositions().get(0).x(), 1.0e-6f);
        assertEquals(1.4f, config.wheelPositions().get(1).z(), 1.0e-6f);
    }

    @Test
    void missingBodyLengthDerivesFromThePacksOwnWheels() {
        GroundPhysicsConfig config = parse("""
                {"id":"test:auto_body","type":"GROUND","ground":{
                 "wheel_radius":0.5,
                 "wheel_positions":[[-0.8,0,1.4],[0.8,0,1.4],[-0.8,0,-1.4],[0.8,0,-1.4]]
                }}
                """).groundPhysics();
        assertEquals(3.8f, config.bodyLength(), 1.0e-6f,
                "2 * 1.4 + 2 * 0.5 = 3.8 when body_length is absent");

        IllegalArgumentException negative = assertThrows(IllegalArgumentException.class,
                () -> parse("""
                        {"id":"test:bad_body","type":"GROUND","ground":{"body_length":-0.1}}
                        """));
        assertTrue(negative.getMessage().startsWith("GROUND_INVALID:"),
                negative.getMessage());
    }

    @Test
    void invalidProfileAndOutOfRangeValuesAreRejectedWithGroundInvalid() {
        IllegalArgumentException profile = assertThrows(IllegalArgumentException.class, () -> parse("""
                {"id":"test:bad_profile","type":"GROUND","ground":{"profile":"FLYING"}}
                """));
        assertTrue(profile.getMessage().startsWith("GROUND_INVALID:"), profile.getMessage());

        IllegalArgumentException step = assertThrows(IllegalArgumentException.class, () -> parse("""
                {"id":"test:bad_step","type":"GROUND","ground":{"step_height":2.5}}
                """));
        assertTrue(step.getMessage().startsWith("GROUND_INVALID:"), step.getMessage());

        IllegalArgumentException nan = assertThrows(IllegalArgumentException.class, () -> parse("""
                {"id":"test:bad_nan","type":"GROUND","ground":{"grip":1e999}}
                """));
        assertTrue(nan.getMessage().startsWith("GROUND_INVALID:"), nan.getMessage());
    }

    @Test
    void invalidWheelPositionsAreRejected() {
        IllegalArgumentException count = assertThrows(IllegalArgumentException.class, () -> parse("""
                {"id":"test:bad_wheels","type":"GROUND","ground":{
                 "wheel_positions":[[-0.75,0,1.3],[0.75,0,1.3]]
                }}
                """));
        assertTrue(count.getMessage().startsWith("GROUND_INVALID:"), count.getMessage());

        IllegalArgumentException triplet = assertThrows(IllegalArgumentException.class, () -> parse("""
                {"id":"test:bad_triplet","type":"GROUND","ground":{
                 "wheel_positions":[[-0.75,0,1.3],[0.75,0,1.3],[-0.75,0,-1.3],[0.75,0]]
                }}
                """));
        assertTrue(triplet.getMessage().startsWith("GROUND_INVALID:"), triplet.getMessage());
    }

    @Test
    void optionalTuningBoundsParseAndRejectInvalid() {
        for (var profile : GroundProfile.values()) {
            String base = "{\"id\":\"test:car\",\"type\":\"GROUND\",\"ground\":{\"profile\":\""
                    + profile + "\"";
            var defaults = GroundPhysicsConfig.defaultsFor(profile).tuningBounds();
            assertEquals(defaults, parse(base + "}}").groundPhysics().tuningBounds());
            assertEquals(defaults,
                    parse(base + ",\"tuning_bounds\":{}}}").groundPhysics().tuningBounds(),
                    "an empty block must fall back to the profile defaults");
        }

        GroundPhysicsConfig custom = parse("""
                {"id":"test:tuning","type":"GROUND","ground":{"profile":"STREET",
                 "tuning_bounds":{
                   "gear_ratio":[-0.20,0.40],
                   "drift_balance":[-0.30,0.30],
                   "brake_bias":[-0.10,0.10],
                   "suspension":[-0.50,-0.05],
                   "steering_ratio":[0.00,0.60]
                 }}}
                """).groundPhysics();
        GroundTuningBounds bounds = custom.tuningBounds();
        assertEquals(-0.20f, bounds.gearMin(), 1.0e-6f);
        assertEquals(0.40f, bounds.gearMax(), 1.0e-6f);
        assertEquals(-0.30f, bounds.driftMin(), 1.0e-6f);
        assertEquals(0.30f, bounds.driftMax(), 1.0e-6f);
        assertEquals(-0.10f, bounds.brakeMin(), 1.0e-6f);
        assertEquals(0.10f, bounds.brakeMax(), 1.0e-6f);
        assertEquals(-0.50f, bounds.suspensionMin(), 1.0e-6f);
        assertEquals(-0.05f, bounds.suspensionMax(), 1.0e-6f);
        assertEquals(0.00f, bounds.steeringMin(), 1.0e-6f);
        assertEquals(0.60f, bounds.steeringMax(), 1.0e-6f);

        // A partial block overrides only the listed axes and keeps every other default.
        GroundTuningBounds partial = parse("""
                {"id":"test:partial_tuning","type":"GROUND","ground":{"profile":"RACE",
                 "tuning_bounds":{"gear_ratio":[-0.10,0.20]}}}
                """).groundPhysics().tuningBounds();
        GroundTuningBounds raceDefaults = GroundTuningBounds.defaultsFor(GroundProfile.RACE);
        assertEquals(-0.10f, partial.gearMin(), 1.0e-6f);
        assertEquals(0.20f, partial.gearMax(), 1.0e-6f);
        assertEquals(raceDefaults.driftMin(), partial.driftMin(), 0f);
        assertEquals(raceDefaults.driftMax(), partial.driftMax(), 0f);
        assertEquals(raceDefaults.suspensionMin(), partial.suspensionMin(), 0f);
        assertEquals(raceDefaults.steeringMax(), partial.steeringMax(), 0f);

        String prefix = "{\"id\":\"test:bad_tuning\",\"type\":\"GROUND\",\"ground\":{";
        for (String bad : new String[] {
                "\"tuning_bounds\":{\"gear_ratio\":[0.5,0.1]}",
                "\"tuning_bounds\":{\"gear_ratio\":[0,1.2]}",
                "\"tuning_bounds\":{\"drift_balance\":[-1.2,0]}",
                "\"tuning_bounds\":{\"brake_bias\":[0,1e999]}",
                "\"tuning_bounds\":{\"suspension\":[0]}",
                "\"tuning_bounds\":{\"steering_ratio\":0.5}",
                "\"tuning_bounds\":[]"
        }) {
            IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                    () -> parse(prefix + bad + "}}"), bad);
            assertTrue(exception.getMessage().startsWith("GROUND_INVALID:"),
                    exception.getMessage());
        }

        for (String profile : new String[] {"STREET", "RACE", "OFFROAD"}) {
            assertEquals(profile, parse("{\"id\":\"test:p\",\"type\":\"GROUND\",\"ground\":{"
                    + "\"profile\":\"" + profile + "\",\"tuning_bounds\":{}}}").groundPhysics()
                    .profile().name());
        }
    }

    @Test
    void optionalDrivetrainParsesAllLayoutsAndRejectsInvalid() {
        String prefix = "{\"id\":\"test:drivetrain\",\"type\":\"GROUND\",\"ground\":{";
        assertNull(parse(prefix + "}}").groundPhysics().drivetrain(),
                "a pack without a drivetrain block must stay opt-out");

        DriveLayout fwd = parse(prefix + "\"drivetrain\":{\"layout\":\"FWD\"}}}")
                .groundPhysics().drivetrain();
        assertEquals(DriveLayout.Type.FWD, fwd.type());
        assertEquals(1f, fwd.frontTorqueRatio(), 0f);
        assertEquals(0f, fwd.lsdAccel(), 0f);
        assertEquals(0f, fwd.lsdCoast(), 0f);

        DriveLayout rwd = parse(prefix + "\"drivetrain\":{\"layout\":\"RWD\"}}}")
                .groundPhysics().drivetrain();
        assertEquals(DriveLayout.Type.RWD, rwd.type());
        assertEquals(0f, rwd.frontTorqueRatio(), 0f);

        DriveLayout awd = parse(prefix + "\"drivetrain\":{\"layout\":\"AWD\","
                + "\"front_torque_ratio\":0.35,\"lsd_accel\":0.4,\"lsd_coast\":0.7}}}")
                .groundPhysics().drivetrain();
        assertEquals(DriveLayout.Type.AWD, awd.type());
        assertEquals(0.35f, awd.frontTorqueRatio(), 1.0e-6f);
        assertEquals(0.4f, awd.lsdAccel(), 1.0e-6f);
        assertEquals(0.7f, awd.lsdCoast(), 1.0e-6f);

        DriveLayout awdDefault = parse(prefix + "\"drivetrain\":{\"layout\":\"AWD\"}}}")
                .groundPhysics().drivetrain();
        assertEquals(0.5f, awdDefault.frontTorqueRatio(), 0f);

        // Case-insensitive layout names are accepted like GroundProfile.parse.
        assertEquals(DriveLayout.Type.FWD, parse(prefix
                + "\"drivetrain\":{\"layout\":\"fwd\"}}}").groundPhysics().drivetrain().type());

        for (String bad : new String[] {
                "\"drivetrain\":{\"layout\":\"SUV\"}",
                "\"drivetrain\":{\"layout\":\"AWD\",\"front_torque_ratio\":0.99}",
                "\"drivetrain\":{\"layout\":\"AWD\",\"front_torque_ratio\":0.01}",
                "\"drivetrain\":{\"layout\":\"AWD\",\"front_torque_ratio\":1e999}",
                "\"drivetrain\":{\"layout\":\"FWD\",\"front_torque_ratio\":0.5}",
                "\"drivetrain\":{\"layout\":\"RWD\",\"front_torque_ratio\":0.5}",
                "\"drivetrain\":{\"layout\":\"FWD\",\"lsd_accel\":1.1}",
                "\"drivetrain\":{\"layout\":\"FWD\",\"lsd_coast\":-0.01}",
                "\"drivetrain\":{\"layout\":\"FWD\",\"lsd_accel\":1e999}",
                "\"drivetrain\":\"FWD\"",
                "\"drivetrain\":{}"
        }) {
            IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                    () -> parse(prefix + bad + "}}"), bad);
            assertTrue(exception.getMessage().startsWith("GROUND_INVALID:"),
                    exception.getMessage());
        }
    }

    @Test
    void legacyPackWithoutOptionalFoundationBlocksIsFullyCompatible() {
        for (var profile : GroundProfile.values()) {
            String json = "{\"id\":\"test:legacy_" + profile.name()
                    + "\",\"type\":\"GROUND\",\"ground\":{\"profile\":\"" + profile.name() + "\"}}";
            GroundPhysicsConfig parsed = parse(json).groundPhysics();
            GroundPhysicsConfig defaults = GroundPhysicsConfig.defaultsFor(profile);
            assertEquals(defaults, parsed,
                    "adding optional blocks must not change any legacy field");
            assertEquals(defaults.tuningBounds(), parsed.tuningBounds());
            assertNull(parsed.drivetrain());
        }
        assertNull(parse("""
                {"id":"test:legacy_air2","type":"AIR"}
                """).groundPhysics());
    }

    @Test
    void groundAnimationVariablesAreAllowedByTheDefinitionSchema() {
        assertTrue(DefinitionJsonSupport.KNOWN_ANIMATION_VARIABLES.containsAll(
                        dev.flymetothemcoo.adapter262.client.render.bbmodel.BBAnimationVariables
                                .GROUND_VARIABLES),
                "every registered ground variable must pass DefinitionLoader validation");
        for (String name : new String[] {"wheel_spin", "wheel_steer", "steering_wheel",
                "hood", "trunk", "headlights", "brake_lights", "reverse_lights"}) {
            assertTrue(DefinitionJsonSupport.KNOWN_ANIMATION_VARIABLES.contains(name), name);
        }
    }

    private static VehicleDefinition parse(String json) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        return DefinitionLoader.parseJsonObject(root, "test", false, LOGGER);
    }
}
