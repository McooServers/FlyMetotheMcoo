package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleInput;
import dev.flymetothemcoo.core.VehicleInstance;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.control.NativeShipProcedureCore;
import dev.flymetothemcoo.core.ia.AfterburnerConfig;
import dev.flymetothemcoo.core.ia.BoundingBoxDescriptor;
import dev.flymetothemcoo.core.ia.FlightSimulatorConfig;
import dev.flymetothemcoo.core.ia.ModelConfig;
import dev.flymetothemcoo.core.ia.SeatCameraConfig;
import dev.flymetothemcoo.core.ia.VehicleProperties;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Exercise the same dimension-aware solver as the runtime, including the native procedure. */
class AirGroundContactTest {
    private static final double GROUND = 64;
    private static final float HEIGHT = 3.8f;

    private static VehicleDefinition definition(float height) {
        var props = VehicleProperties.biplaneDefaults().withOverrides(Map.of(
                "pitchSpeed", 2f, "yawSpeed", 2f, "rollFactor", 30f, "wind", 0f));
        return new VehicleDefinition("test:ship", VehicleType.AIR, "ship", "m.bbmodel", "t.png",
                props, false, 100, 0, 0, List.of(), List.of(), 100, 1, 256, 1,
                "minecraft:happy_ghast", true, "red",
                BoundingBoxDescriptor.UnifiedHitbox.of(3.9f, height), List.of(),
                SeatCameraConfig.airDefault(), "test", "GPL-3.0-only",
                List.of("vanilla_furnace_fuel"), "test", "", Map.of(),
                VehicleDefinition.FLIGHT_PROFILE_SPACESHIP, AfterburnerConfig.DISABLED,
                FlightSimulatorConfig.AIR_DEFAULT, ModelConfig.legacy("m.bbmodel", "t.png"),
                List.of(), Map.of(), 100);
    }

    private static AirPhysicsSolver ship(double y) {
        var def = definition(HEIGHT);
        var instance = VehicleInstance.create(def.id(), UUID.randomUUID(), 100, 100,
                "minecraft:overworld", 0.5, y, 0.5);
        return new AirPhysicsSolver(def, instance);
    }

    private static void step(AirPhysicsSolver ship, VehicleInput input, double ground) {
        ship.step(new VehiclePhysicsInput(input, true, false, ground, false));
    }

    private static AirPhysicsSolver landedShip() {
        var ship = ship(GROUND + 6);
        for (int tick = 0; tick < 100; tick++) {
            step(ship, new VehicleInput(tick, -1, 0, 0, false), GROUND);
            if (ship.onGround()) {
                assertTrue(ship.pitch() > 0);
                assertTrue(ship.y() > GROUND);
                return ship;
            }
        }
        throw new AssertionError("ship never touched down");
    }

    @Test
    void levelingAfterLandingKeepsDriveLockedUntilTakeoffIsConfirmed() {
        var ship = landedShip();
        var mode = NativeShipProcedureCore.Mode.NONE;
        int ticks = 0;
        for (int i = 1; i <= 50; i++) {
            var request = VehicleInput.spaceship(i, i > 40 ? 1 : 0, 0, 0, 0, 1, 0, false);
            var result = NativeShipProcedureCore.apply(mode, ticks, request, true, true, false,
                    ship.onGround(), ship.y() - GROUND);
            mode = result.mode();
            ticks = result.ticks();
            step(ship, result.input(), GROUND);
            if (i < 50) {
                assertTrue(ship.onGround(), "lost support at tick " + i);
                assertEquals(0.5, ship.z(), 1e-8);
            }
            if (i == 40) assertEquals(GROUND, ship.y(), 1e-8);
        }
        assertFalse(ship.onGround());
        assertTrue(ship.y() > GROUND);
    }

    @Test
    void removingSupportDoesNotDragTheShipDownWithTheGround() {
        var ship = landedShip();
        step(ship, VehicleInput.idle(0), GROUND - 3);
        assertFalse(ship.onGround());
        assertTrue(ship.y() >= GROUND);
    }

    @Test
    void forcedRollCannotPutTheBoxUnderTheFloorAtTheAltitudeLimit() {
        var ship = ship(GROUND + 1);
        ship.setMaxAltitudeY(GROUND + 1);
        var box = new AirHitbox();
        for (int i = 0; i < 70; i++) {
            step(ship, VehicleInput.spaceship(i, 0, 0, 0, 1, 0).retainShipFlight(), GROUND);
            box.update(HEIGHT, ship.yaw(), ship.pitch(), ship.roll());
            assertTrue(ship.y() <= ship.maxAltitudeY());
            assertTrue(ship.y() + box.y >= GROUND - 1e-8, "buried at tick " + i);
        }
        float bank = ship.roll();
        assertTrue(bank > 0 && bank < 90);
        step(ship, VehicleInput.spaceship(71, 0, 0, 0, -1, 0).retainShipFlight(), GROUND);
        assertTrue(ship.roll() < bank, "quaternion must follow the accepted orientation");
    }

    @Test
    void bothCollisionWritersRespectTheAbsoluteCeiling() {
        var ship = ship(GROUND + 1);
        ship.setMaxAltitudeY(GROUND + 1);
        ship.resolveCollision(0, GROUND + 1.5, 0, 1, 0, 1, false);
        assertEquals(GROUND + 1, ship.y());
        ship.applyVehicleCollision(0, GROUND + 2, 0, 0, 0.1, 0);
        assertEquals(GROUND + 1, ship.y());
        assertEquals(0, ship.vy());
    }

    @Test
    void aRemoteFinSamplesItsOwnStepAndDoesNotFloatAboveADrop() {
        for (double support : new double[] {65, 60, Double.NaN}) {
            var ship = ship(GROUND + 9);
            var roof = new AirHitbox.Roof(-0.05, 0.05, 4.5, -7.4, -7.3);
            ship.configureHitbox(definition(HEIGHT).withCollisionBox(
                    new VehicleCollisionBox(0, 1, 0, 1, 1, 4, roof)));
            AirHitbox.SupportProbe terrain = (x, fromY, z) -> Math.floor(z) == -7 ? support : GROUND;
            for (int i = 0; i < 140; i++) {
                var cmd = VehicleInput.spaceship(i, i > 60 ? 1 : 0, 0, 0, i > 0 && i <= 60 ? 1 : 0, 0);
                ship.step(new VehiclePhysicsInput(cmd.retainShipFlight(), true, false, GROUND, false), terrain);
            }
            assertEquals(support == 65 ? 69.5 : GROUND + HEIGHT, ship.y(), 1e-5);
        }
    }

    @Test
    void invertedSkimmingUsesTheReloadedHeightWithoutLatchingGround() {
        var ship = ship(GROUND + 7);
        for (int i = 0; i < 140; i++) {
            var cmd = VehicleInput.spaceship(i, i > 60 ? 1 : 0, 0, 0, i > 0 && i <= 60 ? 1 : 0, 0);
            step(ship, cmd.retainShipFlight(), GROUND);
        }
        assertEquals(180, Math.abs(ship.roll()), 1e-4);
        assertEquals(GROUND + HEIGHT, ship.y(), 1e-5);
        assertFalse(ship.onGround());
        ship.configureHitbox(definition(2));
        for (int i = 0; i < 30; i++) {
            step(ship, VehicleInput.spaceship(i, 1, 0, 0, 0, 0).retainShipFlight(), GROUND);
        }
        assertEquals(GROUND + 2, ship.y(), 1e-5);
        assertFalse(ship.onGround());
    }
}
