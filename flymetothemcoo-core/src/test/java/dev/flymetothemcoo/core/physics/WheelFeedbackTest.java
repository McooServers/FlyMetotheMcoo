package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.*;
import java.util.List;
import org.junit.jupiter.api.Test;

class WheelFeedbackTest {
    private final GroundPhysicsConfig config = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
    private final DriveForces forces = new DriveForces();
    private final WheelFeedback frame = new WheelFeedback();

    @Test void torqueAndContactFollowTheConfiguredLayout() {
        var road = new GroundTerrainSample(.6f, true, 64, 64, 64, 60, false, .2f, .2f);
        for (var layout : List.of(DriveLayout.fwd(), DriveLayout.rwd(), DriveLayout.awd(.5f, 0, 0))) {
            frame.reset();
            forces.resolve(layout, config, road, 64, 8, 0, 20, 0, false, 0);
            frame.update(forces, layout, 8, 0, false, false, false, -18);
            assertTrue(frame.valid());
            assertEquals(-18f, frame.yawRate());
            assertEquals(layout.frontTorqueRatio() > 0, frame.driven(0));
            assertEquals(layout.frontTorqueRatio() < 1, frame.driven(2));
            for (int i = 0; i < 3; i++) assertEquals(frame.driven(i), frame.slip(i) > 0);
            assertFalse(frame.grounded(3));
            assertEquals(0, frame.slip(3));
            assertFalse(frame.locked(3));
        }
    }

    @Test void brakeLockReleaseAndSpinAreIndependent() {
        var layout = DriveLayout.rwd();
        var road = new GroundTerrainSample(.6f, true, 64, 64, 64, 64, false, 1, 1);
        forces.resolve(layout, config, road, 64, -8, 0, 0, 0, false, 0);
        frame.update(forces, layout, -8, 80, false, false, false, 0);
        assertTrue(frame.locked(0));
        assertEquals(-1, frame.slip(0));
        for (int t = 0; t < 20; t++) frame.update(forces, layout, 8, 0, false, false, true, 8);
        assertFalse(frame.locked(0));
        assertEquals(0, frame.slip(0));
        assertTrue(frame.spinning());
        frame.update(forces, layout, 8, 0, true, false, false, 0);
        assertTrue(frame.locked(2));
        assertFalse(frame.locked(0));
        frame.reset();
        assertFalse(frame.valid());
        assertFalse(frame.spinning());
        assertEquals(0, frame.slip(2));
    }
}
