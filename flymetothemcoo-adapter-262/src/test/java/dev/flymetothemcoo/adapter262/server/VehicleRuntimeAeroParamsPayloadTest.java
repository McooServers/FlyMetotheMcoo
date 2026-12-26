package dev.flymetothemcoo.adapter262.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyAeroParamsPayload;
import dev.flymetothemcoo.api.AeroParams;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.actuator.ActuatorConfig;
import dev.flymetothemcoo.core.ia.AfterburnerConfig;
import dev.flymetothemcoo.core.ia.BoundingBoxDescriptor;
import dev.flymetothemcoo.core.ia.SeatCameraConfig;
import dev.flymetothemcoo.core.ia.VehicleProperties;
import dev.flymetothemcoo.core.ia.VehicleStat;
import dev.flymetothemcoo.core.physics.AirTuningMath;
import dev.flymetothemcoo.core.physics.EffectiveAirPhysics;
import dev.flymetothemcoo.core.physics.FixedWingAeroConfig;
import dev.flymetothemcoo.core.physics.GroundTuningBounds;
import dev.flymetothemcoo.core.physics.VehicleTuning;
import dev.flymetothemcoo.core.render.RenderConfig;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** API 1.12 server-side static aero envelope assembly contract. */
class VehicleRuntimeAeroParamsPayloadTest {
    private static final FixedWingAeroConfig AERO = new FixedWingAeroConfig(
            0.32f, 0.085f, 0.55f, 7.5f, 15f, 0.42f, 0.85f, 0.06f, 0.9f, 0.35f, 0.72f,
            1.15f, 1.05f, 0.95f, 0.58f, 0.6f, 0.5f, 0.4f, 0.3f, 42f, 19f, 38f);

    @Test
    void airplaneExportsEveryStaticAeroField() {
        VehicleDefinition definition = airDefinition(
                VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, AERO);
        ProxyAeroParamsPayload payload = VehicleRuntimePayloads.buildAeroParamsPayload(
                42, "instance-a", definition, null);
        assertNotNull(payload);
        assertEquals(42, payload.entityId());
        AeroParams params = payload.params();
        assertEquals("instance-a", params.instanceId());
        assertEquals(definition.id(), params.definitionId());
        assertEquals(AERO.referenceSpeed(), params.referenceSpeed());
        assertEquals(AERO.stallSpeed(), params.stallSpeed());
        assertEquals(AERO.cornerSpeed(), params.cornerSpeed());
        assertEquals(AERO.cl0(), params.cl0());
        assertEquals(AERO.liftSlope(), params.liftSlope());
        assertEquals(AERO.invertedLiftRatio(), params.invertedLiftRatio());
        assertEquals(AERO.maxLiftG(), params.maxLiftG());
        assertEquals(AERO.stallAoaDeg(), params.stallAoaDeg());
        assertEquals(AERO.postStallLiftFloor(), params.postStallLiftFloor());
        assertEquals(AERO.stallNoseDrop(), params.stallNoseDrop());
        assertEquals(AERO.inducedDrag(), params.inducedDrag());
        assertEquals(AERO.sideForceGain(), params.sideForceGain());
        assertEquals(AERO.knifeEdgeLift(), params.knifeEdgeLift());
        assertEquals(AERO.highSpeedAuthority(), params.highSpeedAuthority());
        assertEquals(AERO.rollResponse(), params.rollResponse());
        assertEquals(AERO.pitchResponse(), params.pitchResponse());
        assertEquals(AERO.yawResponse(), params.yawResponse());
        assertEquals(AERO.angularDamping(), params.angularDamping());
    }

    @Test
    void tunedEffectiveAeroWinsOverThePackBaseline() {
        VehicleDefinition definition = airDefinition(
                VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, AERO);
        VehicleTuning tuning = new VehicleTuning(0f, 0.6f, 0f, 0f, 0f, 0f, 0f, 0f, "Agile");
        EffectiveAirPhysics effective = AirTuningMath.apply(definition, tuning);
        assertNotNull(effective.aero(), "an agile tuning must project onto the aero config");
        assertTrue(effective.aero().rollResponse() > AERO.rollResponse(),
                "the tuning must actually change the value under test");

        ProxyAeroParamsPayload payload = VehicleRuntimePayloads.buildAeroParamsPayload(
                7, "instance-b", definition, effective);
        assertNotNull(payload);
        assertEquals(effective.aero().rollResponse(), payload.params().rollResponse());
        assertEquals(effective.aero().yawResponse(), payload.params().yawResponse());
        assertTrue(payload.params().rollResponse() > AERO.rollResponse(),
                "the frame must carry the tuned value, not the pack baseline");
    }

    @Test
    void nonAirplaneOrMissingAeroReturnsNull() {
        VehicleDefinition helicopter = airDefinition(
                VehicleDefinition.FLIGHT_PROFILE_HELICOPTER, AERO);
        assertNull(VehicleRuntimePayloads.buildAeroParamsPayload(
                1, "instance-c", helicopter, null));
        assertNull(VehicleRuntimePayloads.buildAeroParamsPayload(
                2, "instance-d", null, null));

        // A legacy AIRPLANE pack always receives an inferred config in the canonical constructor,
        // so the frame carries that inferred baseline instead of disappearing.
        VehicleDefinition inferred = airDefinition(
                VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, null);
        assertNotNull(inferred.aero(), "the canonical constructor infers a legacy wing config");
        ProxyAeroParamsPayload payload = VehicleRuntimePayloads.buildAeroParamsPayload(
                3, "instance-e", inferred, null);
        assertNotNull(payload);
        assertEquals(inferred.aero().referenceSpeed(), payload.params().referenceSpeed());
    }

    private static VehicleDefinition airDefinition(String flightProfile,
                                                   FixedWingAeroConfig aero) {
        VehicleProperties properties = new VehicleProperties(Map.of(
                VehicleStat.ENGINE_SPEED, 0.03f,
                VehicleStat.YAW_SPEED, 5f,
                VehicleStat.PITCH_SPEED, 4f,
                VehicleStat.LIFT, 0.15f,
                VehicleStat.GLIDE_FACTOR, 0.05f,
                VehicleStat.ROLL_FACTOR, 30f,
                VehicleStat.MASS, 1f,
                VehicleStat.ACCELERATION, 1f));
        GroundTuningBounds airBounds =
                AirTuningMath.defaultBoundsFor(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE);
        return new VehicleDefinition("example:test", VehicleType.AIR, "Test", "", "", properties,
                false, 100f, 1f, 0, List.of(), List.of(), 100f, 1f, 256.0, 1,
                "minecraft:happy_ghast", false, "red",
                BoundingBoxDescriptor.computeUnified(List.of(), 0f, 0f, 1.75f, 0.85f),
                List.of(), SeatCameraConfig.airDefault(), "author", "license",
                List.of("vanilla_furnace_fuel"), "example", "", Map.of(), flightProfile,
                AfterburnerConfig.DISABLED, null, null, List.of(), null, 0f, 0f,
                VehicleDefinition.DEFAULT_ALLOWED_DIMENSIONS,
                VehicleDefinition.DEFAULT_COLLISION_SAFE_SPEED,
                VehicleDefinition.DEFAULT_COLLISION_DAMAGE_SCALE, List.of(), null,
                ActuatorConfig.NONE, RenderConfig.DEFAULT, 0f, null, airBounds,
                List.of(), List.of(), List.of(), null, aero);
    }
}
