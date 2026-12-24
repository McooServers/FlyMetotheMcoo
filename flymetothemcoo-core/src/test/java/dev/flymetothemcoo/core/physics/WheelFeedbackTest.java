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

    @Test void splitSurfaceSpinsOnlyTheOverloadedTyreAndMirrorsWithTheRoad() {
        var layout = DriveLayout.rwd();
        for (int weak : new int[]{2,3}) {
            frame.reset();
            var road = new GroundTerrainSample(.6f, true,64,64,64,64,false,1,.55f,0,
                    1,1,weak==2 ? .1f : 1,weak==3 ? .1f : 1);
            forces.resolve(layout,config,road,64,4,0,2,0,false,0,0,0,true);
            for (int t=0;t<20;t++) frame.update(forces,layout,4,0,false,false,true,0);
            assertTrue(frame.slip(weak) > .5f);
            assertEquals(0, frame.slip(5-weak));
            assertEquals(0, frame.slip(0));
            assertEquals(0, frame.slip(1));
            assertTrue(forces.delivered(weak)>0 && forces.delivered(weak)<=forces.capacity(weak));
        }
    }

    @Test void torqueSplitChangesWhichAxleExceedsItsBudget() {
        for (float front : new float[]{.1f,.9f}) {
            var layout = DriveLayout.awd(front,0,0);
            var road = GroundTerrainSample.fourWheel(.6f,64,64,64,64,false);
            frame.reset();
            forces.resolve(layout,config,road,64,5,0,7.5f,0,false,0,0,0,true);
            for (int t=0;t<20;t++) frame.update(forces,layout,5,0,false,false,true,0);
            for (int i=0;i<4;i++) {
                assertTrue(frame.driven(i));
                assertEquals((i<2)==(front>.5),frame.slip(i)>.5f,"share="+front+" tyre="+i);
            }
        }
    }

    @Test void broadsideDoesNotMakeAllFourWheelsStationary() {
        var layout = DriveLayout.rwd();
        var road = GroundTerrainSample.fourWheel(.6f,64,64,64,64,false);
        forces.resolve(layout, config, road, 64, 0, 0, 0, 80, false, 0);
        frame.solveContacts(forces, layout, 0, 80, false, false, true,
                config, 18, 0, Math.toRadians(-40));
        assertTrue(frame.locked(0) && frame.locked(1));
        assertFalse(frame.locked(2) || frame.locked(3));
        frame.solveContacts(forces, layout, 0, 80, false, false, true,
                config, 18, 2, 0);
        for (int i = 0; i < 4; i++) assertTrue(frame.locked(i));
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

    @Test void nonFiniteInputsResetEveryField() {
        var layout = DriveLayout.rwd();
        var road = new GroundTerrainSample(.6f, true, 64, 64, 64, 64, false, 1, 1);
        forces.resolve(layout, config, road, 64, 8, 0, 20, 0, false, 0);
        frame.update(forces, layout, 8, 0, true, false, true, 12);
        assertTrue(frame.valid());
        for (double bad : new double[]{Double.NaN, Double.POSITIVE_INFINITY,
                Double.NEGATIVE_INFINITY}) {
            frame.update(forces, layout, bad, 0, true, false, true, 12);
            assertReset("speed " + bad);
            frame.update(forces, layout, 8, bad, true, false, true, 12);
            assertReset("brake " + bad);
            frame.update(forces, layout, 8, 0, true, false, true, bad);
            assertReset("rate " + bad);
        }
        // A double rate that overflows the float cast is just as invalid.
        frame.update(forces, layout, 8, 0, true, false, true, 1.0e300);
        assertReset("overflowing rate");
    }

    @Test void nonFiniteSpinKinematicsResetTheFrame() {
        var layout = DriveLayout.rwd();
        var road = GroundTerrainSample.fourWheel(.6f, 64, 64, 64, 64, false);
        forces.resolve(layout, config, road, 64, 8, 0, 20, 0, false, 0);
        for (double bad : new double[]{Double.NaN, Double.POSITIVE_INFINITY,
                Double.NEGATIVE_INFINITY}) {
            frame.update(forces, layout, 8, 0, false, false, true, 12);
            assertTrue(frame.valid());
            frame.solveContacts(forces, layout, 8, 0, false, false, true, config, bad, 0, 0);
            assertReset("lateral " + bad);
            assertEquals(0d, frame.maxOverspeed(), "lateral " + bad + " overspeed");
            frame.update(forces, layout, 8, 0, false, false, true, 12);
            frame.solveContacts(forces, layout, 8, 0, false, false, true, config, 0, bad, 0);
            assertReset("omega " + bad);
            assertEquals(0d, frame.maxOverspeed(), "omega " + bad + " overspeed");
            frame.update(forces, layout, 8, 0, false, false, true, 12);
            frame.solveContacts(forces, layout, 8, 0, false, false, true, config, 0, 0, bad);
            assertReset("rack " + bad);
            assertEquals(0d, frame.maxOverspeed(), "rack " + bad + " overspeed");
        }
    }

    @Test void zeroSpeedZeroCapacityAndExtremeInputsStayBounded() {
        var layout = DriveLayout.awd(.5f, 0, 0);
        var road = new GroundTerrainSample(.6f, true, 64, 64, 64, 64, false, 1, 1);
        forces.resolve(layout, config, road, 64, 0, 0, 0, 0, false, 0);
        frame.update(forces, layout, 0, 0, true, false, false, 0);
        assertTrue(frame.valid());
        assertTrue(Float.isFinite(frame.yawRate()));
        for (int i = 0; i < 4; i++) {
            assertEquals(0f, frame.slip(i), "zero-speed wheel " + i);
            assertTrue(Float.isFinite(frame.slip(i)));
        }

        var lifted = new GroundTerrainSample(.6f, true, -1, 0, 0, 0, false, 1, 1);
        forces.resolve(layout, config, lifted, 0, 8, 0, 20, 0, false, 0);
        frame.update(forces, layout, 8, 0, true, false, true, 8);
        assertTrue(frame.valid());
        assertFalse(frame.grounded(0), "the lifted wheel must lose contact");
        assertEquals(0f, frame.slip(0));
        assertFalse(frame.locked(0));

        forces.resolve(layout, config, road, 64, 1.0e9f, 0, 1.0e9f, Float.MAX_VALUE, false, 0);
        frame.update(forces, layout, 1.0e9, Double.MAX_VALUE, true, false, false, 1.0e30);
        assertTrue(frame.valid());
        assertTrue(Float.isFinite(frame.yawRate()), "finite input must keep yaw finite");
        for (int i = 0; i < 4; i++) {
            assertTrue(Float.isFinite(frame.slip(i)), "slip " + i);
            assertTrue(Math.abs(frame.slip(i)) <= 1f, "slip " + i + " = " + frame.slip(i));
        }
    }

    @Test void capacityZeroAndRepeatedResetClearAllWheelBits() {
        var layout = DriveLayout.fwd();
        var noContact = new GroundTerrainSample(.6f, true, -1, -1, -1, -1, false, 1, 1);
        forces.resolve(layout, config, noContact, 0, 8, 0, 20, 0, false, 0);
        frame.update(forces, layout, 8, 0, true, false, true, 8);
        assertTrue(frame.valid());
        for (int i = 0; i < 4; i++) {
            assertFalse(frame.grounded(i), "wheel " + i);
            assertEquals(i < 2, frame.driven(i), "FWD connection survives wheel " + i);
            assertFalse(frame.locked(i), "wheel " + i);
            assertEquals(0f, frame.slip(i), "wheel " + i);
        }
        frame.reset();
        assertReset("first reset");
        frame.reset();
        assertReset("second reset");
    }

    private void assertReset(String label) {
        assertFalse(frame.valid(), label + " valid");
        assertFalse(frame.spinning(), label + " spinning");
        assertEquals(0f, frame.yawRate(), label + " yawRate");
        for (int i = 0; i < 4; i++) {
            assertFalse(frame.grounded(i), label + " grounded " + i);
            assertFalse(frame.driven(i), label + " driven " + i);
            assertFalse(frame.locked(i), label + " locked " + i);
            assertEquals(0f, frame.slip(i), label + " slip " + i);
        }
    }
}
