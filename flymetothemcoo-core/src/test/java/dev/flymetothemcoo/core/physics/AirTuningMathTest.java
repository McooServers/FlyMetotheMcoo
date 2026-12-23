package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleInstance;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.actuator.ActuatorConfig;
import dev.flymetothemcoo.core.ia.AfterburnerConfig;
import dev.flymetothemcoo.core.ia.BoundingBoxDescriptor;
import dev.flymetothemcoo.core.ia.SeatCameraConfig;
import dev.flymetothemcoo.core.ia.VehicleProperties;
import dev.flymetothemcoo.core.ia.VehicleStat;
import dev.flymetothemcoo.core.render.RenderConfig;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Phase 7C: airborne tuning trade-offs, safety clamps and stock zero-allocation fast path. */
class AirTuningMathTest {
    private static final String[] PROFILES = {
            VehicleDefinition.FLIGHT_PROFILE_AIRPLANE,
            VehicleDefinition.FLIGHT_PROFILE_AIRSHIP,
            VehicleDefinition.FLIGHT_PROFILE_HELICOPTER,
            VehicleDefinition.FLIGHT_PROFILE_ROTORCRAFT,
            VehicleDefinition.FLIGHT_PROFILE_QUADCOPTER,
            VehicleDefinition.FLIGHT_PROFILE_SPACESHIP
    };

    @Test
    void stockReturnsTheDefinitionPropertiesByReference() {
        VehicleDefinition definition = definition(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE,
                properties(), null);
        EffectiveAirPhysics nullTuning = AirTuningMath.apply(definition, null);
        EffectiveAirPhysics stock = AirTuningMath.apply(definition, VehicleTuning.STOCK);
        assertSame(definition.iaProperties(), nullTuning.properties());
        assertSame(definition.iaProperties(), stock.properties());
        assertEquals(definition.fuelConsumption(), stock.fuelConsumption(), 0f);
        assertEquals(definition.engineReactionSpeed(), stock.engineReactionSpeed(), 0f);
    }

    @Test
    void wingAxesTradeOffInBothDirections() {
        VehicleDefinition definition = definition(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE,
                properties(), null);
        VehicleProperties base = definition.iaProperties();

        EffectiveAirPhysics cruise = AirTuningMath.apply(definition, tuning(1f, 0f, 0f, 0f, 0f));
        assertTrue(cruise.get(VehicleStat.ENGINE_SPEED) > base.get(VehicleStat.ENGINE_SPEED));
        assertTrue(cruise.get(VehicleStat.FRICTION) < base.get(VehicleStat.FRICTION));
        assertTrue(cruise.get(VehicleStat.LIFT) < base.get(VehicleStat.LIFT));
        assertTrue(cruise.get(VehicleStat.GLIDE_FACTOR) < base.get(VehicleStat.GLIDE_FACTOR));

        EffectiveAirPhysics stol = AirTuningMath.apply(definition, tuning(-1f, 0f, 0f, 0f, 0f));
        assertTrue(stol.get(VehicleStat.ENGINE_SPEED) < base.get(VehicleStat.ENGINE_SPEED));
        assertTrue(stol.get(VehicleStat.FRICTION) > base.get(VehicleStat.FRICTION));
        assertTrue(stol.get(VehicleStat.LIFT) > base.get(VehicleStat.LIFT));
        assertTrue(stol.get(VehicleStat.GLIDE_FACTOR) > base.get(VehicleStat.GLIDE_FACTOR));

        VehicleDefinition airship = definition(VehicleDefinition.FLIGHT_PROFILE_AIRSHIP,
                properties(), null);
        VehicleProperties airshipBase = airship.iaProperties();
        EffectiveAirPhysics airshipCruise = AirTuningMath.apply(airship,
                tuning(1f, 0f, 0f, 0f, 0f));
        assertTrue(airshipCruise.get(VehicleStat.ENGINE_SPEED)
                > airshipBase.get(VehicleStat.ENGINE_SPEED));
        assertTrue(airshipCruise.get(VehicleStat.LIFT) < airshipBase.get(VehicleStat.LIFT));
        EffectiveAirPhysics airshipStol = AirTuningMath.apply(airship,
                tuning(-1f, 0f, 0f, 0f, 0f));
        assertTrue(airshipStol.get(VehicleStat.LIFT) > airshipBase.get(VehicleStat.LIFT));

        EffectiveAirPhysics agile = AirTuningMath.apply(definition, tuning(0f, 1f, 0f, 0f, 0f));
        assertTrue(agile.get(VehicleStat.ROLL_FACTOR) > base.get(VehicleStat.ROLL_FACTOR));
        assertTrue(agile.get(VehicleStat.YAW_SPEED) > base.get(VehicleStat.YAW_SPEED));
        assertTrue(agile.get(VehicleStat.STABILIZER) < base.get(VehicleStat.STABILIZER));
        EffectiveAirPhysics calm = AirTuningMath.apply(definition, tuning(0f, -1f, 0f, 0f, 0f));
        assertTrue(calm.get(VehicleStat.STABILIZER) > base.get(VehicleStat.STABILIZER));

        EffectiveAirPhysics sharp = AirTuningMath.apply(definition, tuning(0f, 0f, 1f, 0f, 0f));
        assertTrue(sharp.get(VehicleStat.PITCH_SPEED) > base.get(VehicleStat.PITCH_SPEED));
        assertTrue(sharp.get(VehicleStat.BRAKE_FACTOR) < base.get(VehicleStat.BRAKE_FACTOR),
                "stronger braking means a smaller retained-velocity factor");

        EffectiveAirPhysics damped = AirTuningMath.apply(definition, tuning(0f, 0f, 0f, 1f, 0f));
        assertTrue(damped.get(VehicleStat.ROTATION_DECAY) > base.get(VehicleStat.ROTATION_DECAY));
        assertTrue(damped.get(VehicleStat.ROTATION_DECAY) <= 0.998f);
        assertTrue(damped.get(VehicleStat.HORIZONTAL_DECAY) <= 0.998f);
        assertTrue(damped.get(VehicleStat.VERTICAL_DECAY) <= 0.998f);

        EffectiveAirPhysics aggressive = AirTuningMath.apply(definition,
                tuning(0f, 0f, 0f, 0f, 1f));
        assertTrue(aggressive.get(VehicleStat.ACCELERATION) > base.get(VehicleStat.ACCELERATION));
        assertTrue(aggressive.fuelConsumption() > definition.fuelConsumption());
        assertTrue(aggressive.engineReactionSpeed() > 0f);
        EffectiveAirPhysics economy = AirTuningMath.apply(definition,
                tuning(0f, 0f, 0f, 0f, -1f));
        assertTrue(economy.fuelConsumption() < definition.fuelConsumption());
        assertEquals(0f, economy.engineReactionSpeed(), 0f,
                "negative response keeps the automatic spool path");
    }

    @Test
    void rotorAndSpaceshipAxesTradeOff() {
        VehicleDefinition helicopter = definition(VehicleDefinition.FLIGHT_PROFILE_HELICOPTER,
                properties(), null);
        VehicleProperties base = helicopter.iaProperties();
        EffectiveAirPhysics climb = AirTuningMath.apply(helicopter, tuning(1f, 0f, 0f, 0f, 0f));
        assertTrue(climb.get(VehicleStat.HELICOPTER_CLIMB_SPEED)
                > base.get(VehicleStat.HELICOPTER_CLIMB_SPEED));
        assertTrue(climb.get(VehicleStat.HELICOPTER_FORWARD_BOOST)
                < base.get(VehicleStat.HELICOPTER_FORWARD_BOOST));
        EffectiveAirPhysics tilt = AirTuningMath.apply(helicopter, tuning(0f, 1f, 0f, 0f, 0f));
        assertTrue(tilt.get(VehicleStat.HELICOPTER_TILT_RESPONSE)
                > base.get(VehicleStat.HELICOPTER_TILT_RESPONSE));
        assertTrue(tilt.get(VehicleStat.HELICOPTER_ATTITUDE_DAMPING)
                < base.get(VehicleStat.HELICOPTER_ATTITUDE_DAMPING));
        EffectiveAirPhysics strafe = AirTuningMath.apply(helicopter, tuning(0f, 0f, 1f, 0f, 0f));
        assertTrue(strafe.get(VehicleStat.HELICOPTER_STRAFE_SPEED)
                > base.get(VehicleStat.HELICOPTER_STRAFE_SPEED));
        assertTrue(strafe.get(VehicleStat.HELICOPTER_BRAKE_ACCELERATION)
                > base.get(VehicleStat.HELICOPTER_BRAKE_ACCELERATION));
        EffectiveAirPhysics yaw = AirTuningMath.apply(helicopter, tuning(0f, 0f, 0f, 1f, 0f));
        assertTrue(yaw.get(VehicleStat.YAW_SPEED) > base.get(VehicleStat.YAW_SPEED));
        assertTrue(yaw.get(VehicleStat.ROTATION_DECAY) > base.get(VehicleStat.ROTATION_DECAY));

        VehicleDefinition spaceship = definition(VehicleDefinition.FLIGHT_PROFILE_SPACESHIP,
                properties(), null);
        VehicleProperties shipBase = spaceship.iaProperties();
        EffectiveAirPhysics speed = AirTuningMath.apply(spaceship, tuning(1f, 0f, 0f, 0f, 0f));
        assertTrue(speed.get(VehicleStat.SPACESHIP_FORWARD_SPEED)
                > shipBase.get(VehicleStat.SPACESHIP_FORWARD_SPEED));
        assertTrue(speed.get(VehicleStat.SPACESHIP_ACCELERATION)
                < shipBase.get(VehicleStat.SPACESHIP_ACCELERATION));
        EffectiveAirPhysics brake = AirTuningMath.apply(spaceship, tuning(0f, 0f, 1f, 0f, 0f));
        assertTrue(brake.get(VehicleStat.SPACESHIP_BRAKING)
                > shipBase.get(VehicleStat.SPACESHIP_BRAKING));
        assertTrue(brake.get(VehicleStat.SPACESHIP_REVERSE_SPEED)
                > shipBase.get(VehicleStat.SPACESHIP_REVERSE_SPEED));
        EffectiveAirPhysics lateral = AirTuningMath.apply(spaceship, tuning(0f, 0f, 0f, 1f, 0f));
        assertTrue(lateral.get(VehicleStat.SPACESHIP_STRAFE_SPEED)
                > shipBase.get(VehicleStat.SPACESHIP_STRAFE_SPEED));
        assertTrue(lateral.get(VehicleStat.SPACESHIP_VERTICAL_SPEED)
                > shipBase.get(VehicleStat.SPACESHIP_VERTICAL_SPEED));
    }

    @Test
    void extremeTuningsStayFiniteAndNeverTouchTheBlacklist() {
        for (String profile : PROFILES) {
            VehicleDefinition definition = definition(profile, properties(), null);
            float maxHealth = definition.maxHealth();
            float fuelCapacity = definition.fuelCapacity();
            double maxAltitude = definition.maxAltitudeY();
            List<String> dimensions = definition.allowedDimensions();
            float safeSpeed = definition.collisionSafeSpeed();
            float damageScale = definition.collisionDamageScale();
            for (float sign : new float[] {-1f, 1f}) {
                EffectiveAirPhysics effective = AirTuningMath.apply(definition,
                        new VehicleTuning(sign, sign, sign, sign, sign, sign, sign, sign, "extreme"));
                for (Map.Entry<VehicleStat, Float> entry : effective.properties().rawValues()
                        .entrySet()) {
                    assertTrue(Float.isFinite(entry.getValue()),
                            profile + " " + entry.getKey().name() + " must be finite");
                }
                assertTrue(effective.get(VehicleStat.ENGINE_SPEED) > 0f, profile);
                assertTrue(effective.get(VehicleStat.ACCELERATION) > 0f, profile);
                assertTrue(effective.get(VehicleStat.FRICTION) >= 0.0001f, profile);
                for (VehicleStat decay : List.of(VehicleStat.ROTATION_DECAY,
                        VehicleStat.HORIZONTAL_DECAY, VehicleStat.VERTICAL_DECAY)) {
                    float value = effective.get(decay);
                    assertTrue(value >= 0.80f && value <= 0.998f,
                            profile + " " + decay.name() + "=" + value);
                }
                assertEquals(maxHealth, definition.maxHealth(), 0f);
                assertEquals(fuelCapacity, definition.fuelCapacity(), 0f);
                assertEquals(maxAltitude, definition.maxAltitudeY(), 0.0);
                assertEquals(dimensions, definition.allowedDimensions());
                assertEquals(safeSpeed, definition.collisionSafeSpeed(), 0f);
                assertEquals(damageScale, definition.collisionDamageScale(), 0f);
                assertFalse(effective.properties().rawValues().containsKey(VehicleStat.HUD));
            }
        }
    }

    @Test
    void lockedBoundsCollapseToTheStockReference() {
        VehicleDefinition definition = definition(VehicleDefinition.FLIGHT_PROFILE_AIRPLANE,
                properties(), GroundTuningBounds.LOCKED);
        EffectiveAirPhysics effective = AirTuningMath.apply(definition,
                new VehicleTuning(1f, -1f, 1f, -1f, 1f, 1f, 1f, 1f, "blocked"));
        assertSame(definition.iaProperties(), effective.properties());
    }

    @Test
    void vehicleInstanceSanitizesAirTuningAndZeroesDifferentialAxes() {
        GroundTuningBounds narrow = new GroundTuningBounds(
                -0.2f, 0.2f, -0.3f, 0.3f, -0.1f, 0.1f, -0.4f, 0.4f, -0.5f, 0.5f);
        VehicleDefinition definition = definition(VehicleDefinition.FLIGHT_PROFILE_HELICOPTER,
                properties(), narrow);
        VehicleInstance instance = VehicleInstance.create("example:test", UUID.randomUUID(),
                100f, 50f, "minecraft:overworld", 0.0, 64.0, 0.0);
        instance.setTuning(new VehicleTuning(1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, "Wide"));
        assertTrue(instance.sanitizeTuning(definition));
        assertEquals(0.2f, instance.tuning().gearRatio(), 0f);
        assertEquals(0.3f, instance.tuning().driftBalance(), 0f);
        assertEquals(0.1f, instance.tuning().brakeBias(), 0f);
        assertEquals(0.4f, instance.tuning().suspension(), 0f);
        assertEquals(0.5f, instance.tuning().steeringRatio(), 0f);
        assertEquals(0f, instance.tuning().diffSplit(), 0f);
        assertEquals(0f, instance.tuning().diffAccel(), 0f);
        assertEquals(0f, instance.tuning().diffCoast(), 0f);
        assertEquals("Wide", instance.tuning().presetName());
        assertFalse(instance.sanitizeTuning(definition));
    }

    @Test
    void defaultBoundsAreConservativeAndProfileSpecific() {
        for (String profile : PROFILES) {
            GroundTuningBounds bounds = AirTuningMath.defaultBoundsFor(profile);
            assertTrue(bounds.gearMin() >= -0.8f && bounds.gearMax() <= 0.8f, profile);
            assertTrue(bounds.gearMin() < bounds.gearMax(), profile);
        }
        assertEquals(-0.8f, AirTuningMath.defaultBoundsFor("UNKNOWN").gearMin(), 0f);
        assertEquals(0.8f, AirTuningMath.defaultBoundsFor(null).steeringMax(), 0f);
    }

    private static VehicleTuning tuning(float a0, float a1, float a2, float a3, float a4) {
        return new VehicleTuning(a0, a1, a2, a3, a4, 0f, 0f, 0f, "");
    }

    private static VehicleProperties properties() {
        return new VehicleProperties(Map.ofEntries(
                Map.entry(VehicleStat.ENGINE_SPEED, 0.03f),
                Map.entry(VehicleStat.FRICTION, 0.01f),
                Map.entry(VehicleStat.LIFT, 0.15f),
                Map.entry(VehicleStat.GLIDE_FACTOR, 0.05f),
                Map.entry(VehicleStat.ROLL_FACTOR, 30f),
                Map.entry(VehicleStat.YAW_SPEED, 5f),
                Map.entry(VehicleStat.PITCH_SPEED, 4f),
                Map.entry(VehicleStat.STABILIZER, 0.1f),
                Map.entry(VehicleStat.BRAKE_FACTOR, 0.95f),
                Map.entry(VehicleStat.ACCELERATION, 1f),
                Map.entry(VehicleStat.HELICOPTER_STRAFE_SPEED, 0.5f),
                Map.entry(VehicleStat.ROTATION_DECAY, 0.97f),
                Map.entry(VehicleStat.HORIZONTAL_DECAY, 0.97f),
                Map.entry(VehicleStat.VERTICAL_DECAY, 0.97f)));
    }

    private static VehicleDefinition definition(String flightProfile, VehicleProperties properties,
                                                GroundTuningBounds airBounds) {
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
                ActuatorConfig.NONE, RenderConfig.DEFAULT, 0f, null, airBounds, List.of());
    }
}
