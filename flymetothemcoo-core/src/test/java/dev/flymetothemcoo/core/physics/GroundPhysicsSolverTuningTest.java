package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;

/** Phase 7B: the running ground solver must swap its effective config without resetting motion. */
class GroundPhysicsSolverTuningTest {

    @Test
    void reconfigureSwapsTheEffectiveConfigWithoutMovingTheBody() {
        GroundPhysicsConfig base = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        GroundPhysicsSolver solver = new GroundPhysicsSolver(base, 3.0, 64.0, -2.0, 45f);
        VehiclePhysicsState before = solver.state();

        GroundPhysicsConfig tuned = TuningResolver.resolveGround(base,
                new VehicleTuning(0.8f, 0f, 0f, 0.4f, -0.3f, 0f, 0f, 0f, "Stiff"));
        solver.reconfigure(tuned);

        assertSame(tuned, solver.config());
        assertEquals(tuned.maxForwardSpeed(), solver.config().maxForwardSpeed(), 0f);
        assertEquals(before.x(), solver.x(), 0.0);
        assertEquals(before.y(), solver.y(), 0.0);
        assertEquals(before.z(), solver.z(), 0.0);
        assertEquals(before.yaw(), solver.yaw(), 0f);
        assertEquals(before.pitch(), solver.pitch(), 0f);
        assertEquals(before.roll(), solver.roll(), 0f);
    }

    @Test
    void nullReconfigureIsIgnored() {
        GroundPhysicsConfig base = GroundPhysicsConfig.defaultsFor(GroundProfile.OFFROAD);
        GroundPhysicsSolver solver = new GroundPhysicsSolver(base, 0.0, 64.0, 0.0, 0f);
        solver.reconfigure(null);
        assertSame(base, solver.config());
    }
}
