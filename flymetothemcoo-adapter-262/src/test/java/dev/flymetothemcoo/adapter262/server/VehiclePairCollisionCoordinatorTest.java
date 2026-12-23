package dev.flymetothemcoo.adapter262.server;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Wall-transfer rules of the vehicle↔vehicle pair coordinator (pure separation planning). */
class VehiclePairCollisionCoordinatorTest {
    private static final double EPSILON = 1.0E-6;

    @Test
    void disabledSwitchNeverTouchesTheServerOrRuntimes() {
        // A null server would NPE if the gate were bypassed; returning normally is the contract.
        VehiclePairCollisionCoordinator.tick(null, false);
    }

    @Test
    void bothFreeKeepTheMassRatioSplit() {
        VehiclePairCollisionCoordinator.SeparationPlan plan =
                VehiclePairCollisionCoordinator.planSeparation(1, 0, 0,
                        -0.3, 0, 0, 0.1, 0, 0, true, true);

        assertEquals(-0.3, plan.separationAX(), EPSILON);
        assertEquals(0.1, plan.separationBX(), EPSILON);
    }

    @Test
    void blockedASideTransfersItsShareToTheFreeSide() {
        VehiclePairCollisionCoordinator.SeparationPlan plan =
                VehiclePairCollisionCoordinator.planSeparation(1, 0, 0,
                        -0.3, 0, 0, 0.1, 0, 0, false, true);

        assertEquals(0.0, plan.separationAX(), EPSILON);
        assertEquals(0.4, plan.separationBX(), EPSILON);
    }

    @Test
    void blockedBSideTransfersItsShareToTheFreeSide() {
        VehiclePairCollisionCoordinator.SeparationPlan plan =
                VehiclePairCollisionCoordinator.planSeparation(1, 0, 0,
                        -0.3, 0, 0, 0.1, 0, 0, true, false);

        assertEquals(-0.4, plan.separationAX(), EPSILON);
        assertEquals(0.0, plan.separationBX(), EPSILON);
    }

    @Test
    void bothBlockedProducesNoForcedWallPenetration() {
        VehiclePairCollisionCoordinator.SeparationPlan plan =
                VehiclePairCollisionCoordinator.planSeparation(1, 0, 0,
                        -0.3, 0, 0, 0.1, 0, 0, false, false);

        assertEquals(0.0, plan.separationAX(), EPSILON);
        assertEquals(0.0, plan.separationBX(), EPSILON);
    }

    @Test
    void transferredSeparationIsCapped() {
        VehiclePairCollisionCoordinator.SeparationPlan plan =
                VehiclePairCollisionCoordinator.planSeparation(0, 1, 0,
                        0, -0.45, 0, 0, 0.45, 0, false, true);

        assertEquals(0.0, plan.separationAX(), EPSILON);
        assertEquals(0.9, plan.separationBY(), EPSILON);
    }
}
