package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** SAT narrow phase and mass-split response for the vehicle↔vehicle OBB collider. */
class VehicleObbColliderTest {
    private static final double EPSILON = 1.0E-6;
    private static final VehicleCollisionBox CAR =
            new VehicleCollisionBox(0f, 0.75f, 0f, 1.0f, 0.75f, 2.0f);

    private static VehicleObbCollider.WorldObb ground(double x, double z, float yaw) {
        VehicleObbCollider.WorldObb obb = new VehicleObbCollider.WorldObb();
        obb.updateGround(x, 0.0, z, yaw, CAR);
        return obb;
    }

    @Test
    void axisAlignedOverlapProducesMinimalHorizontalNormal() {
        VehicleObbCollider.WorldObb a = ground(0, 0, 0f);
        VehicleObbCollider.WorldObb b = ground(0, 3.5, 0f);
        VehicleObbCollider.Contact contact = new VehicleObbCollider.Contact();

        assertTrue(VehicleObbCollider.test(a, b, true, contact));
        assertEquals(0.0, contact.normalX, EPSILON);
        assertEquals(0.0, contact.normalY, EPSILON);
        assertEquals(1.0, contact.normalZ, EPSILON);
        assertEquals(0.5, contact.depth, EPSILON);
    }

    @Test
    void diagonalCarsStillSeparateHorizontally() {
        VehicleObbCollider.WorldObb a = ground(0, 0, 45f);
        VehicleObbCollider.WorldObb b = ground(1.2, 1.2, 45f);
        VehicleObbCollider.Contact contact = new VehicleObbCollider.Contact();

        assertTrue(VehicleObbCollider.test(a, b, true, contact));
        assertEquals(0.0, contact.normalY, EPSILON);
        double length = Math.hypot(contact.normalX, contact.normalZ);
        assertEquals(1.0, length, EPSILON);
    }

    @Test
    void groundPathNeverProducesVerticalNormal() {
        VehicleObbCollider.WorldObb a = ground(0, 0, 0f);
        VehicleObbCollider.WorldObb b = ground(0, 0, 90f);
        VehicleObbCollider.Contact contact = new VehicleObbCollider.Contact();

        assertTrue(VehicleObbCollider.test(a, b, true, contact));
        assertEquals(0.0, contact.normalY, EPSILON);
    }

    @Test
    void verticalSeparationRejectsGroundPairWithoutYOverlap() {
        VehicleObbCollider.WorldObb a = new VehicleObbCollider.WorldObb();
        a.updateGround(0, 0, 0, 0f, new VehicleCollisionBox(0f, 0.5f, 0f, 1f, 0.5f, 1f));
        VehicleObbCollider.WorldObb b = new VehicleObbCollider.WorldObb();
        b.updateGround(0, 4, 0, 0f, new VehicleCollisionBox(0f, 0.5f, 0f, 1f, 0.5f, 1f));
        VehicleObbCollider.Contact contact = new VehicleObbCollider.Contact();

        assertFalse(VehicleObbCollider.test(a, b, true, contact));
    }

    @Test
    void airborneAxesMatchTheSharedSeatTransformRotation() {
        float yaw = 27f;
        float pitch = -13f;
        float roll = 41f;
        VehicleObbCollider.WorldObb obb = new VehicleObbCollider.WorldObb();
        obb.updateAir(0, 0, 0, yaw, pitch, roll, CAR);

        assertAxisMatchesSeat(obb.axisXX, obb.axisXY, obb.axisXZ, yaw, pitch, roll, 1f, 0f, 0f);
        assertAxisMatchesSeat(obb.axisYX, obb.axisYY, obb.axisYZ, yaw, pitch, roll, 0f, 1f, 0f);
        assertAxisMatchesSeat(obb.axisZX, obb.axisZY, obb.axisZZ, yaw, pitch, roll, 0f, 0f, 1f);
    }

    private static void assertAxisMatchesSeat(double x, double y, double z,
                                              float yaw, float pitch, float roll,
                                              float localX, float localY, float localZ) {
        var seat = dev.flymetothemcoo.core.ia.SeatTransform.compute(
                0, 0, 0, yaw, pitch, roll, localX, localY, localZ, 0, 0, 0);
        assertEquals(seat.x(), x, 1.0E-6);
        assertEquals(seat.y(), y, 1.0E-6);
        assertEquals(seat.z(), z, 1.0E-6);
    }

    @Test
    void airbornePitchAndRollAxesRotateTheBox() {
        VehicleObbCollider.WorldObb a = new VehicleObbCollider.WorldObb();
        a.updateAir(0, 0, 0, 0f, 30f, 20f, CAR);
        double axisLength = Math.sqrt(a.axisXX * a.axisXX + a.axisXY * a.axisXY
                + a.axisXZ * a.axisXZ);
        assertEquals(1.0, axisLength, EPSILON);
        double yAxisLength = Math.sqrt(a.axisYX * a.axisYX + a.axisYY * a.axisYY
                + a.axisYZ * a.axisYZ);
        assertEquals(1.0, yAxisLength, EPSILON);
        assertTrue(a.axisZY < -0.1, "pitch must tilt the local Z axis");

        VehicleObbCollider.WorldObb b = new VehicleObbCollider.WorldObb();
        b.updateAir(0, 1.6, 0, 0f, 30f, 20f, CAR);
        VehicleObbCollider.Contact contact = new VehicleObbCollider.Contact();
        assertTrue(VehicleObbCollider.test(a, b, false, contact));
        assertTrue(Math.abs(contact.normalY) > 0.5, "vertical MTV must be allowed for air pairs");
    }

    @Test
    void separationIsSplitByInverseMass() {
        VehicleObbCollider.Contact contact = new VehicleObbCollider.Contact();
        contact.colliding = true;
        contact.depth = 0.4;
        contact.normalX = 1.0;
        VehicleObbCollider.Response response = new VehicleObbCollider.Response();

        VehicleObbCollider.computeResponse(contact, 1000.0, 4000.0,
                0, 0, 0, 0, 0, 0, response);

        assertEquals(-0.32, response.separationAX, EPSILON);
        assertEquals(0.08, response.separationBX, EPSILON);
        assertEquals(0.0, response.separationAY, EPSILON);
    }

    @Test
    void approachingCarPushesParkedCarAndReportsImpactSpeed() {
        VehicleObbCollider.Contact contact = new VehicleObbCollider.Contact();
        contact.colliding = true;
        contact.depth = 0.3;
        contact.normalX = 1.0;
        VehicleObbCollider.Response response = new VehicleObbCollider.Response();

        VehicleObbCollider.computeResponse(contact, 1200.0, 1200.0,
                0, 0, 0, -0.5, 0, 0, response);

        assertEquals(10.0, response.impactSpeedMps, EPSILON);
        assertTrue(response.velocityAX < 0.0, "parked car must be pushed away from the impactor");
        assertTrue(response.velocityBX > -0.5, "impact velocity must be absorbed");
    }

    @Test
    void headOnAddsRelativeSpeedWhileRearEndScrapeDoesNot() {
        VehicleObbCollider.Contact contact = new VehicleObbCollider.Contact();
        contact.colliding = true;
        contact.depth = 0.3;
        contact.normalX = 1.0;
        VehicleObbCollider.Response sameDirection = new VehicleObbCollider.Response();
        VehicleObbCollider.computeResponse(contact, 1200.0, 1200.0,
                0.5, 0, 0, 0.5, 0, 0, sameDirection);
        assertEquals(0.0, sameDirection.impactSpeedMps, EPSILON);

        VehicleObbCollider.Response headOn = new VehicleObbCollider.Response();
        VehicleObbCollider.computeResponse(contact, 1200.0, 1200.0,
                0.5, 0, 0, -0.5, 0, 0, headOn);
        assertEquals(20.0, headOn.impactSpeedMps, EPSILON);
    }

    @Test
    void separatingPairReportsNoImpactSpeed() {
        VehicleObbCollider.Contact contact = new VehicleObbCollider.Contact();
        contact.colliding = true;
        contact.depth = 0.3;
        contact.normalX = 1.0;
        VehicleObbCollider.Response response = new VehicleObbCollider.Response();

        VehicleObbCollider.computeResponse(contact, 1200.0, 1200.0,
                0, 0, 0, 0.5, 0, 0, response);

        assertEquals(0.0, response.impactSpeedMps, EPSILON);
        assertEquals(0.5, response.velocityBX, EPSILON);
    }

    @Test
    void separationCapPreventsTunnellingBounce() {
        VehicleObbCollider.Contact contact = new VehicleObbCollider.Contact();
        contact.colliding = true;
        contact.depth = 8.0;
        contact.normalZ = 1.0;
        VehicleObbCollider.Response response = new VehicleObbCollider.Response();

        VehicleObbCollider.computeResponse(contact, 1000.0, 1000.0,
                0, 0, 0, 0, 0, 0, response);

        assertEquals(-0.225, response.separationAZ, EPSILON);
        assertEquals(0.225, response.separationBZ, EPSILON);
    }

    @Test
    void broadPhaseRejectsDistantBoxes() {
        VehicleObbCollider.WorldObb a = ground(0, 0, 0f);
        VehicleObbCollider.WorldObb b = ground(50, 50, 0f);
        VehicleObbCollider.Contact contact = new VehicleObbCollider.Contact();

        assertFalse(VehicleObbCollider.test(a, b, true, contact));
    }
}
