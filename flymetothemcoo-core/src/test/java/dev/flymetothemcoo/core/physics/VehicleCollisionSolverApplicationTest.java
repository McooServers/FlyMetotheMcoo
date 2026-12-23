package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.ia.AfterburnerConfig;
import dev.flymetothemcoo.core.ia.VehicleProperties;
import org.junit.jupiter.api.Test;

/** Authoritative solver write-back after a validated vehicle↔vehicle separation. */
class VehicleCollisionSolverApplicationTest {
    private static final double GROUND_Y = 64.0;

    @Test
    void groundCollisionWakesParkedCarAndFrictionStopsTheSlide() {
        GroundPhysicsSolver car = new GroundPhysicsSolver(
                GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), 0, GROUND_Y, 0, 0f);

        car.applyVehicleCollision(0.4, GROUND_Y, 0.0, 0.5, 0.0, 0.0);

        assertEquals(0.4, car.x(), 1.0E-6);
        assertEquals(0.5, car.vx(), 1.0E-6);
        for (int tick = 0; tick < 200; tick++) {
            car.step(VehiclePhysicsInput.idle(GROUND_Y));
        }
        assertTrue(car.x() > 0.4, "the parked car must visibly slide forward");
        assertTrue(car.speedMetersPerSecond() < 0.2,
                "injected impact velocity must decay to a natural stop");
    }

    @Test
    void groundCollisionOverridesStaleForwardSpeed() {
        GroundPhysicsSolver car = new GroundPhysicsSolver(
                GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), 0, GROUND_Y, 0, 0f);
        for (int tick = 0; tick < 60; tick++) {
            car.step(new VehiclePhysicsInput(
                    new dev.flymetothemcoo.core.VehicleInput(tick, 1f, 0f, 0f, false),
                    true, false, false, GROUND_Y, false, 0f, null));
        }
        assertTrue(car.speedMetersPerSecond() > 1.0);

        car.applyVehicleCollision(car.x(), GROUND_Y, car.z(), -0.2, 0.0, 0.0);
        car.step(VehiclePhysicsInput.idle(GROUND_Y));

        assertTrue(car.vx() < 0.0,
                "the next idle step must keep the impact velocity, not restore the old drive state");
    }

    @Test
    void airCollisionWritesPositionAndThreeDimensionalVelocity() {
        AirPhysicsSolver plane = new AirPhysicsSolver(VehicleProperties.biplaneDefaults(),
                VehicleDefinition.FLIGHT_PROFILE_AIRPLANE, 100f, 0f, false, 100f, 1f, 512.0,
                0.0, 100.0, 0.0, 0f, 0f, 100f, 100f, AfterburnerConfig.DISABLED, 0f);

        plane.applyVehicleCollision(3.0, 101.0, -2.0, 0.2, 0.1, -0.1);

        VehiclePhysicsState state = plane.state();
        assertEquals(3.0, state.x(), 1.0E-6);
        assertEquals(101.0, state.y(), 1.0E-6);
        assertEquals(-2.0, state.z(), 1.0E-6);
        assertEquals(0.2, state.velocityX(), 1.0E-6);
        assertEquals(0.1, state.velocityY(), 1.0E-6);
        assertEquals(-0.1, state.velocityZ(), 1.0E-6);
    }

    @Test
    void nonFiniteCollisionWriteIsIgnored() {
        GroundPhysicsSolver car = new GroundPhysicsSolver(
                GroundPhysicsConfig.defaultsFor(GroundProfile.STREET), 1.0, GROUND_Y, 2.0, 0f);

        car.applyVehicleCollision(Double.NaN, GROUND_Y, 2.0, 0.5, 0.0, 0.0);

        assertEquals(1.0, car.x(), 1.0E-6);
        assertEquals(2.0, car.z(), 1.0E-6);
        assertEquals(0.0, car.vx(), 1.0E-6);
    }
}
