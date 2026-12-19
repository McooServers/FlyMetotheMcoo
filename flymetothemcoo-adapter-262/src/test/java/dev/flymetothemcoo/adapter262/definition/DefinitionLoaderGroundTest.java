package dev.flymetothemcoo.adapter262.definition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.physics.GroundPhysicsConfig;
import dev.flymetothemcoo.core.physics.GroundProfile;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Schema v3 {@code ground} section parsing and back-compatibility for existing GROUND packs. */
class DefinitionLoaderGroundTest {
    @Test void drivetrainGatesAndSplitGrip() {
        String prefix="{\"id\":\"test:car\",\"type\":\"GROUND\",\"ground\":{";
        for (String bad : new String[]{"\"drivetrain\":\"SUV\"","\"lsd_accel\":1.1", "\"drivetrain\":\"RWD\",\"front_torque_ratio\":0.3",
                "\"drivetrain\":\"AWD\",\"front_torque_ratio\":1", "\"drivetrain\":\"FWD\",\"lsd_coast\":-1"}) {
            assertThrows(IllegalArgumentException.class,()->parse(prefix+bad+"}}"));
        }
        for (String type : new String[]{"FWD","RWD","AWD"}) {
            var c=parse(prefix+"\"drivetrain\":\""+type+"\"}}").groundPhysics();
            var stock=new dev.flymetothemcoo.core.physics.GroundPhysicsSolver(parse(prefix+"}}").groundPhysics(),0,64,0,0);
            var open=new dev.flymetothemcoo.core.physics.GroundPhysicsSolver(c,0,64,0,0);
            var lsd=new dev.flymetothemcoo.core.physics.GroundPhysicsSolver(c,0,64,0,0);
            lsd.setDifferential(0,1,0);
            for(int i=0;i<80;i++) {
                var surface=new dev.flymetothemcoo.core.physics.GroundTerrainSample(.6f,true,64,64,64,64,false,.6f,.6f,.2f,1,.2f,1);
                var frame=new dev.flymetothemcoo.core.physics.VehiclePhysicsInput(new dev.flymetothemcoo.core.VehicleInput(i,1,0,0,false),true,false,false,64,false,0,surface,true,i>=40,0);
                stock.step(frame);open.step(frame);lsd.step(frame);
                if(i<40) assertEquals(stock.state(),lsd.state());
            }
            assertTrue(lsd.groundState().speedMps()>open.groundState().speedMps(),type);
            assertEquals(!type.equals("RWD"),lsd.wheelDynamics().patch(0).driven());
            assertEquals(!type.equals("FWD"),lsd.wheelDynamics().patch(3).driven());
        }
    }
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
