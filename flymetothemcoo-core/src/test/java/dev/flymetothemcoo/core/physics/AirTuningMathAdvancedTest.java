package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleDefinition;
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
import org.junit.jupiter.api.Test;

/** API 1.13: twelve fixed-wing axes, bipolar assists and extreme-combination safety. */
class AirTuningMathAdvancedTest {

    @Test
    void stockAdvancedLeavesTheLegacyProjectionBitForBitIdentical() {
        VehicleDefinition definition = definition("AIRPLANE",
                FixedWingAeroConfig.template(FixedWingAeroProfile.CRUISER));
        VehicleTuning base = new VehicleTuning(0.3f, -0.2f, 0.1f, 0.4f, -0.35f, 0f, 0f, 0f, "");
        VehicleTuning withStock = new VehicleTuning(base.gearRatio(), base.driftBalance(),
                base.brakeBias(), base.suspension(), base.steeringRatio(), 0f, 0f, 0f, "",
                AirAdvancedAxes.STOCK.toGroundAxes());
        EffectiveAirPhysics legacy = AirTuningMath.apply(definition, base);
        EffectiveAirPhysics advanced = AirTuningMath.apply(definition, withStock);
        assertEquals(legacy.aero(), advanced.aero());
        assertEquals(legacy.properties().rawValues(), advanced.properties().rawValues());
        assertEquals(legacy.fuelConsumption(), advanced.fuelConsumption(), 0f);
    }

    @Test
    void advancedOnlyTuningKeepsTheStockPropertyReferences() {
        VehicleDefinition definition = definition("AIRPLANE",
                FixedWingAeroConfig.template(FixedWingAeroProfile.CRUISER));
        VehicleTuning onlyAdvanced = new VehicleTuning(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, "",
                AirAdvancedAxes.STOCK.withAxis(0, 0.7f).toGroundAxes());
        EffectiveAirPhysics effective = AirTuningMath.apply(definition, onlyAdvanced);
        assertSame(definition.iaProperties(), effective.properties());
        assertEquals(definition.fuelConsumption(), effective.fuelConsumption(), 0f);
        assertTrue(effective.aero().cl0() > definition.aero().cl0());
    }

    @Test
    void everyAxisMovesItsPhysicalTargetInBothDirections() {
        FixedWingAeroConfig base = FixedWingAeroConfig.template(FixedWingAeroProfile.CRUISER);

        FixedWingAeroConfig plus = axis(base, 0, 1f);
        FixedWingAeroConfig minus = axis(base, 0, -1f);
        assertTrue(plus.cl0() > base.cl0());
        assertTrue(plus.invertedLiftRatio() < base.invertedLiftRatio());
        assertTrue(minus.cl0() < base.cl0());
        assertTrue(minus.invertedLiftRatio() > base.invertedLiftRatio());

        plus = axis(base, 1, 1f);
        minus = axis(base, 1, -1f);
        assertTrue(plus.liftSlope() > base.liftSlope());
        assertTrue(plus.inducedDrag() < base.inducedDrag());
        assertTrue(plus.maxLiftG() < base.maxLiftG());
        assertTrue(minus.liftSlope() < base.liftSlope());
        assertTrue(minus.inducedDrag() > base.inducedDrag());
        assertTrue(minus.maxLiftG() > base.maxLiftG());

        plus = axis(base, 2, 1f);
        minus = axis(base, 2, -1f);
        assertTrue(plus.knifeEdgeLift() > base.knifeEdgeLift());
        assertTrue(plus.sideForceGain() > base.sideForceGain());
        assertTrue(minus.knifeEdgeLift() < base.knifeEdgeLift());

        plus = axis(base, 3, 1f);
        minus = axis(base, 3, -1f);
        assertTrue(plus.cornerSpeed() > base.cornerSpeed());
        assertTrue(minus.cornerSpeed() < base.cornerSpeed());

        plus = axis(base, 4, 1f);
        minus = axis(base, 4, -1f);
        assertTrue(plus.highSpeedAuthority() > base.highSpeedAuthority());
        assertTrue(minus.highSpeedAuthority() < base.highSpeedAuthority());

        for (int index = 5; index <= 7; index++) {
            assertTrue(axis(base, index, 1f).rollResponse()
                    >= axis(base, index, -1f).rollResponse());
        }
        assertTrue(axis(base, 5, 1f).rollResponse() > base.rollResponse());
        assertTrue(axis(base, 5, -1f).rollResponse() < base.rollResponse());
        assertTrue(axis(base, 6, 1f).pitchResponse() > base.pitchResponse());
        assertTrue(axis(base, 6, -1f).pitchResponse() < base.pitchResponse());
        assertTrue(axis(base, 7, 1f).yawResponse() > base.yawResponse());
        assertTrue(axis(base, 7, -1f).yawResponse() < base.yawResponse());
    }

    @Test
    void assistBlendReachesExactOffAndFullAndPreservesStockAtZero() {
        FixedWingAeroConfig base = FixedWingAeroConfig.template(FixedWingAeroProfile.CRUISER);
        for (int index = 8; index <= 11; index++) {
            FixedWingAeroConfig off = axis(base, index, -1f);
            FixedWingAeroConfig full = axis(base, index, 1f);
            FixedWingAeroConfig zero = axis(base, index, 0f);
            assertEquals(0f, assist(off, index), 0f, "axis " + index + " must reach OFF at -1");
            assertEquals(1f, assist(full, index), 0f, "axis " + index + " must reach MAX at +1");
            assertEquals(assist(base, index), assist(zero, index), 0f);
        }
        assertEquals(base.stallAoaDeg() * 1.15f, axis(base, 11, -1f).stallAoaDeg(), 1.0e-4f,
                "negative AoA cushion widens the stall margin");
        assertEquals(base.stallAoaDeg() * 0.85f, axis(base, 11, 1f).stallAoaDeg(), 1.0e-4f);
    }

    @Test
    void extremeAdvancedCombinationsNeverThrowAcrossEveryTemplateAndSpeed() {
        // FixedWingAeroConfig caps reference_speed at AirPhysicsSolver.MAX_AIR_SPEED_MPS (55 m/s),
        // so the physical extreme band is 6..55 for every legal template.
        for (FixedWingAeroProfile profile : FixedWingAeroProfile.values()) {
            for (float speed : new float[] {6f, 15f, 55f}) {
                FixedWingAeroConfig base = FixedWingAeroConfig.template(profile)
                        .withReferenceSpeed(speed);
                for (AirAdvancedAxes axes : List.of(AirAdvancedAxes.MIN, AirAdvancedAxes.MAX)) {
                    FixedWingAeroConfig tuned = AirTuningMath.tuneWingAeroAdvanced(base, axes);
                    assertNotNull(tuned, profile + " " + speed);
                    assertTrue(tuned.isValid(), profile + " " + speed + " must stay valid");
                    assertTrue(tuned.cornerSpeed() >= tuned.stallSpeed() * 1.05f,
                            profile + " corner speed must stay above stall");
                }
            }
            FixedWingAeroConfig base = FixedWingAeroConfig.template(profile);
            for (int index = 0; index < AirAdvancedAxes.AXIS_COUNT; index++) {
                for (float value : new float[] {-1f, 1f}) {
                    FixedWingAeroConfig tuned = axis(base, index, value);
                    assertTrue(tuned.isValid(), profile + " axis " + index + "=" + value);
                }
            }
        }
    }

    @Test
    void fullProjectionSurvivesExtremeAdvancedTuningsOnEveryTemplate() {
        for (FixedWingAeroProfile profile : FixedWingAeroProfile.values()) {
            VehicleDefinition definition = definition("AIRPLANE",
                    FixedWingAeroConfig.template(profile));
            for (AirAdvancedAxes axes : List.of(AirAdvancedAxes.MIN, AirAdvancedAxes.MAX)) {
                VehicleTuning tuning = new VehicleTuning(1f, -1f, 1f, -1f, 1f, 0f, 0f, 0f,
                        "", axes.toGroundAxes());
                EffectiveAirPhysics effective = AirTuningMath.apply(definition, tuning);
                assertNotNull(effective.aero(), profile.name());
                assertTrue(effective.aero().isValid(), profile.name());
                for (Map.Entry<VehicleStat, Float> entry
                        : effective.properties().rawValues().entrySet()) {
                    assertTrue(Float.isFinite(entry.getValue()),
                            profile + " " + entry.getKey() + " must be finite");
                }
            }
        }
    }

    @Test
    void nonAirplaneProfilesIgnoreAdvancedAxes() {
        for (String profile : List.of("HELICOPTER", "ROTORCRAFT", "QUADCOPTER", "SPACESHIP",
                "AIRSHIP")) {
            VehicleDefinition definition = definition(profile, null);
            VehicleTuning base = new VehicleTuning(0.3f, -0.2f, 0.1f, 0.4f, -0.35f, 0f, 0f, 0f, "");
            VehicleTuning withAdvanced = new VehicleTuning(base.gearRatio(), base.driftBalance(),
                    base.brakeBias(), base.suspension(), base.steeringRatio(), 0f, 0f, 0f, "",
                    AirAdvancedAxes.MAX.toGroundAxes());
            EffectiveAirPhysics expected = AirTuningMath.apply(definition, base);
            EffectiveAirPhysics actual = AirTuningMath.apply(definition, withAdvanced);
            assertEquals(expected.properties().rawValues(), actual.properties().rawValues(),
                    profile + " must ignore advanced axes");
            assertEquals(expected.aero(), actual.aero(), profile);
        }
    }

    @Test
    void officialFixedWingPresetsResolveCleanlyOnEveryTemplate() {
        for (FixedWingAeroProfile profile : FixedWingAeroProfile.values()) {
            VehicleDefinition definition = definition("AIRPLANE",
                    FixedWingAeroConfig.template(profile));
            for (OfficialTuningPresets.TuningPreset preset
                    : OfficialTuningPresets.forVehicle(VehicleType.AIR, "AIRPLANE")) {
                EffectiveAirPhysics effective = AirTuningMath.apply(definition, preset.tuning());
                assertNotNull(effective.aero(), preset.id() + " " + profile);
                assertTrue(effective.aero().isValid(), preset.id() + " " + profile);
                assertFalse(effective.aero().equals(definition.aero()) && preset.tuning()
                        .advanced().isStock(), "preset advanced axes must alter the aero config");
            }
        }
    }

    private static FixedWingAeroConfig axis(FixedWingAeroConfig base, int index, float value) {
        return AirTuningMath.tuneWingAeroAdvanced(base,
                AirAdvancedAxes.STOCK.withAxis(index, value));
    }

    private static float assist(FixedWingAeroConfig config, int index) {
        return switch (index) {
            case 8 -> config.assistAutoLevel();
            case 9 -> config.assistCoordTurn();
            case 10 -> config.assistAutoTrim();
            case 11 -> config.assistAoaCushion();
            default -> 0f;
        };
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
                Map.entry(VehicleStat.ROTATION_DECAY, 0.97f),
                Map.entry(VehicleStat.HORIZONTAL_DECAY, 0.97f),
                Map.entry(VehicleStat.VERTICAL_DECAY, 0.97f)));
    }

    private static VehicleDefinition definition(String flightProfile,
                                                FixedWingAeroConfig aero) {
        return new VehicleDefinition("example:test", VehicleType.AIR, "Test", "", "", properties(),
                false, 100f, 1f, 0, List.of(), List.of(), 100f, 1f, 256.0, 1,
                "minecraft:happy_ghast", false, "red",
                BoundingBoxDescriptor.computeUnified(List.of(), 0f, 0f, 1.75f, 0.85f),
                List.of(), SeatCameraConfig.airDefault(), "author", "license",
                List.of("vanilla_furnace_fuel"), "example", "", Map.of(), flightProfile,
                AfterburnerConfig.DISABLED, null, null, List.of(), null, 0f, 0f,
                VehicleDefinition.DEFAULT_ALLOWED_DIMENSIONS,
                VehicleDefinition.DEFAULT_COLLISION_SAFE_SPEED,
                VehicleDefinition.DEFAULT_COLLISION_DAMAGE_SCALE, List.of(), null,
                ActuatorConfig.NONE, RenderConfig.DEFAULT, 0f, null, null, List.of(),
                List.of(), List.of(), null, aero);
    }
}
