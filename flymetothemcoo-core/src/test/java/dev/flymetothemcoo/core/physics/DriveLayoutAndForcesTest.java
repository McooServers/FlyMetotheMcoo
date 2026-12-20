package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Opt-in drivetrain layout, LSD tuning and four-wheel traction distribution foundation. */
class DriveLayoutAndForcesTest {

    @Test
    void layoutConstructionValidatesEveryAxis() {
        DriveLayout fwd = DriveLayout.fwd();
        DriveLayout rwd = DriveLayout.rwd();
        DriveLayout awd = DriveLayout.awd(0.40f, 0.25f, 0.75f);

        assertEquals(DriveLayout.Type.FWD, fwd.type());
        assertEquals(1f, fwd.frontTorqueRatio(), 0f);
        assertEquals(DriveLayout.Type.RWD, rwd.type());
        assertEquals(0f, rwd.frontTorqueRatio(), 0f);
        assertEquals(0.40f, awd.frontTorqueRatio(), 0f);
        assertTrue(fwd.valid() && rwd.valid() && awd.valid());
        assertTrue(fwd.frontDriven() && !fwd.rearDriven());
        assertTrue(!rwd.frontDriven() && rwd.rearDriven());
        assertTrue(awd.frontDriven() && awd.rearDriven());

        assertThrows(IllegalArgumentException.class,
                () -> new DriveLayout(DriveLayout.Type.FWD, 0.5f, 0f, 0f));
        assertThrows(IllegalArgumentException.class,
                () -> new DriveLayout(DriveLayout.Type.RWD, 0.2f, 0f, 0f));
        assertThrows(IllegalArgumentException.class, () -> DriveLayout.awd(0.01f));
        assertThrows(IllegalArgumentException.class, () -> DriveLayout.awd(0.99f));
        assertThrows(IllegalArgumentException.class, () -> DriveLayout.awd(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> DriveLayout.awd(Float.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class,
                () -> new DriveLayout(DriveLayout.Type.AWD, 0.5f, -0.1f, 0f));
        assertThrows(IllegalArgumentException.class,
                () -> new DriveLayout(DriveLayout.Type.AWD, 0.5f, 0f, 1.1f));
        assertThrows(IllegalArgumentException.class,
                () -> new DriveLayout(DriveLayout.Type.AWD, 0.5f, Float.NaN, 0f));
        assertThrows(IllegalArgumentException.class,
                () -> new DriveLayout(null, 0f, 0f, 0f));
    }

    @Test
    void tuneClampsOffsetsAndNeverChangesFixedLayoutFrontShare() {
        DriveLayout fwd = DriveLayout.fwd();
        DriveLayout tunedFwd = fwd.tune(-1f, 1f, 1f);
        assertEquals(1f, tunedFwd.frontTorqueRatio(), 0f,
                "FWD must keep its fixed front torque share");
        assertEquals(DriveLayout.TUNE_LSD_STEP, tunedFwd.lsdAccel(), 1.0e-6f);
        assertEquals(DriveLayout.TUNE_LSD_STEP, tunedFwd.lsdCoast(), 1.0e-6f);

        DriveLayout tunedRwd = DriveLayout.rwd().tune(1f, -1f, -1f);
        assertEquals(0f, tunedRwd.frontTorqueRatio(), 0f,
                "RWD must keep its fixed front torque share");
        assertEquals(0f, tunedRwd.lsdAccel(), 0f);
        assertEquals(0f, tunedRwd.lsdCoast(), 0f);

        DriveLayout awd = DriveLayout.awd(0.50f);
        assertEquals(0.70f, awd.tune(1f, 0f, 0f).frontTorqueRatio(), 1.0e-6f);
        assertEquals(0.30f, awd.tune(-1f, 0f, 0f).frontTorqueRatio(), 1.0e-6f);
        assertEquals(DriveLayout.MAX_AWD_FRONT_TORQUE_RATIO,
                DriveLayout.awd(0.90f).tune(1f, 0f, 0f).frontTorqueRatio(), 0f);
        assertEquals(DriveLayout.MIN_AWD_FRONT_TORQUE_RATIO,
                DriveLayout.awd(0.10f).tune(-1f, 0f, 0f).frontTorqueRatio(), 0f);
        DriveLayout partiallyLocked = new DriveLayout(DriveLayout.Type.AWD, 0.50f, 0.80f, 0.20f);
        assertEquals(1f, partiallyLocked.tune(0f, 1f, -1f).lsdAccel(), 0f,
                "power-on LSD must clamp at full lock");
        assertEquals(0f, partiallyLocked.tune(0f, -1f, -1f).lsdCoast(), 0f,
                "coast LSD must clamp at the open end");
        assertEquals(DriveLayout.TUNE_LSD_STEP, awd.tune(0f, 1f, 1f).lsdAccel(), 1.0e-6f);

        assertSame(awd, awd.tune(0f, 0f, 0f));
        assertSame(awd, awd.tune(Float.NaN, Float.POSITIVE_INFINITY,
                Float.NEGATIVE_INFINITY));
    }

    @Test
    void openDifferentialSplitsTorqueAcrossTheDrivenAxle() {
        GroundPhysicsConfig config = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        GroundTerrainSample flat = GroundTerrainSample.flat(0.0);

        DriveForces forces = new DriveForces();
        forces.resolve(DriveLayout.fwd(), config, flat, 0f, 10f, 0f, 4f, 0f, false, 0f);
        assertEquals(2f, forces.delivered(0), 1.0e-4f);
        assertEquals(2f, forces.delivered(1), 1.0e-4f);
        assertEquals(0f, forces.delivered(2), 0f);
        assertEquals(0f, forces.delivered(3), 0f);
        assertEquals(4f, forces.acceleration(), 1.0e-4f);

        forces.resolve(DriveLayout.rwd(), config, flat, 0f, 10f, 0f, 4f, 0f, false, 0f);
        assertEquals(0f, forces.delivered(0), 0f);
        assertEquals(0f, forces.delivered(1), 0f);
        assertEquals(2f, forces.delivered(2), 1.0e-4f);
        assertEquals(2f, forces.delivered(3), 1.0e-4f);

        forces.resolve(DriveLayout.awd(0.40f), config, flat, 0f, 10f, 0f, 4f, 0f, false, 0f);
        assertEquals(0.8f, forces.delivered(0), 1.0e-4f);
        assertEquals(0.8f, forces.delivered(1), 1.0e-4f);
        assertEquals(1.2f, forces.delivered(2), 1.0e-4f);
        assertEquals(1.2f, forces.delivered(3), 1.0e-4f);
        assertEquals(4f, forces.acceleration(), 1.0e-4f);
        assertTrue(forces.valid());
    }

    @Test
    void limitedSlipTransfersTorqueFromTheSlippingWheelOnEveryLayout() {
        GroundPhysicsConfig lowGrip = withGrip(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET),
                0.05f);
        GroundTerrainSample flat = GroundTerrainSample.flat(0.0);
        DriveLayout[] openLayouts = {
                new DriveLayout(DriveLayout.Type.FWD, 1f, 0f, 0f),
                new DriveLayout(DriveLayout.Type.RWD, 0f, 0f, 0f),
                new DriveLayout(DriveLayout.Type.AWD, 0.50f, 0f, 0f)
        };
        DriveLayout[] lsdLayouts = {
                new DriveLayout(DriveLayout.Type.FWD, 1f, 1f, 1f),
                new DriveLayout(DriveLayout.Type.RWD, 0f, 1f, 1f),
                new DriveLayout(DriveLayout.Type.AWD, 0.50f, 1f, 1f)
        };
        for (int index = 0; index < openLayouts.length; index++) {
            DriveForces openForces = new DriveForces();
            openForces.resolve(openLayouts[index], lowGrip, flat, 0f, 20f, 1f, 0.5f, 0f,
                    false, 0f);
            DriveForces lsdForces = new DriveForces();
            lsdForces.resolve(lsdLayouts[index], lowGrip, flat, 0f, 20f, 1f, 0.5f, 0f,
                    false, 0f);

            assertTrue(lsdForces.acceleration() > openForces.acceleration() * 1.05f,
                    openLayouts[index].type()
                            + " LSD should recover unused capacity: open="
                            + openForces.acceleration() + " lsd=" + lsdForces.acceleration());
            assertTrue(lsdForces.yawMoment() > openForces.yawMoment(),
                    openLayouts[index].type()
                            + " asymmetric transfer must change the yaw moment");
        }
    }

    @Test
    void resolveSanitizesNonFiniteInputsAndNeverLeaksBadValues() {
        GroundPhysicsConfig config = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        GroundTerrainSample flat = GroundTerrainSample.flat(0.0);
        DriveForces forces = new DriveForces();

        forces.resolve(DriveLayout.awd(0.5f), config, flat, Float.NaN, Float.NaN, Float.NaN,
                Float.NaN, Float.NaN, false, Float.NaN);
        assertTrue(forces.valid());
        assertFiniteOutputs(forces);

        forces.resolve(DriveLayout.awd(0.5f), config, flat, Float.POSITIVE_INFINITY,
                Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY,
                Float.POSITIVE_INFINITY, false, Float.NEGATIVE_INFINITY);
        assertTrue(forces.valid());
        assertFiniteOutputs(forces);

        assertThrows(IllegalArgumentException.class,
                () -> forces.resolve(null, config, flat, 0f, 0f, 0f, 0f, 0f, false, 0f));
        assertThrows(IllegalArgumentException.class,
                () -> forces.resolve(DriveLayout.fwd(), null, flat, 0f, 0f, 0f, 0f, 0f, false, 0f));
        assertThrows(IllegalArgumentException.class,
                () -> forces.resolve(DriveLayout.fwd(), config, null, 0f, 0f, 0f, 0f, 0f, false, 0f));
    }

    @Test
    void handbrakeRemovesRearLateralCapacity() {
        GroundPhysicsConfig config = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        GroundTerrainSample flat = GroundTerrainSample.flat(0.0);
        DriveForces forces = new DriveForces();

        forces.resolve(DriveLayout.rwd(), config, flat, 0f, 10f, 0f, 0f, 5f, false, 0f);
        assertTrue(forces.lateral(0) > 0f);
        assertTrue(forces.lateral(1) > 0f);

        forces.resolve(DriveLayout.rwd(), config, flat, 0f, 10f, 0f, 0f, 5f, true, 0f);
        assertEquals(0f, forces.lateral(1), 0f,
                "handbrake locks the rear axle lateral budget");
        assertTrue(forces.lateral(0) > 0f);
    }

    @Test
    void rearWheelDriveAndLsdMetadataStayConsistent() {
        assertEquals(0.5f, DriveLayout.awd(0.5f).tune(0f, 0f, 0f).frontTorqueRatio(), 0f);
        assertFalse(DriveLayout.fwd().tune(0f, 0f, 0f).type() == DriveLayout.Type.RWD);
        assertTrue(Double.isFinite(DriveLayout.awd(0.5f).lsdAccel()));
    }

    private static void assertFiniteOutputs(DriveForces forces) {
        assertTrue(Float.isFinite(forces.lock()));
        assertTrue(Float.isFinite(forces.acceleration()));
        assertTrue(Float.isFinite(forces.yawMoment()));
        for (int wheel = 0; wheel < DriveForces.WHEEL_COUNT; wheel++) {
            assertTrue(Float.isFinite(forces.capacity(wheel)));
            assertTrue(Float.isFinite(forces.request(wheel)));
            assertTrue(Float.isFinite(forces.delivered(wheel)));
        }
        for (int axle = 0; axle < DriveForces.AXLE_COUNT; axle++) {
            assertTrue(Float.isFinite(forces.lateral(axle)));
        }
    }

    private static GroundPhysicsConfig withGrip(GroundPhysicsConfig d, float grip) {
        return new GroundPhysicsConfig(d.profile(), d.stepHeight(), d.maxForwardSpeed(),
                d.maxReverseSpeed(), d.acceleration(), d.braking(), d.engineBraking(),
                d.handbrakeDecel(), d.turnRateMax(), d.turnRateHighSpeedFactor(),
                d.steeringSmoothing(), grip, d.driftGrip(), d.driftYawGain(),
                d.surfaceFrictionSensitivity(), d.suspensionTravel(), d.suspensionStiffness(),
                d.suspensionDamping(), d.bodyPitchFactor(), d.bodyRollFactor(), d.massKg(),
                d.rollingResistance(), d.dragCoefficient(), d.steeringDeadzone(), d.climbSpeed(),
                d.wheelRadius(), d.wheelbase(), d.trackWidth(), d.maxPitchDeg(), d.maxRollDeg(),
                List.of(new GroundPhysicsConfig.WheelPosition(-0.75f, 0f, 1.3f),
                        new GroundPhysicsConfig.WheelPosition(0.75f, 0f, 1.3f),
                        new GroundPhysicsConfig.WheelPosition(-0.75f, 0f, -1.3f),
                        new GroundPhysicsConfig.WheelPosition(0.75f, 0f, -1.3f)),
                d.bodyLength(), d.launchControlEnabled(), d.launchChargeSeconds(),
                d.launchSpeedRatio(), d.tireType(), d.tuningBounds(), d.drivetrain());
    }
}
