package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Wall-clock benchmark for the 100-vehicle OBB pair pass (Iron Rule 11 budget: &lt; 1 ms/tick).
 * Run with {@code ./gradlew :flymetothemcoo-core:benchmarkTest}.
 */
@Tag("benchmark")
class VehicleObbCollisionBenchmarkTest {
    private static final int VEHICLES = 100;
    private static final int WARMUP_PASSES = 2_000;
    private static final int MEASURED_PASSES = 5_000;

    @Test
    void hundredVehiclePairScanStaysWellBelowOneMillisecond() {
        VehicleCollisionBox box = new VehicleCollisionBox(0f, 0.75f, 0f, 1.1f, 0.75f, 2.2f);
        VehicleObbCollider.WorldObb[] obbs = new VehicleObbCollider.WorldObb[VEHICLES];
        for (int index = 0; index < VEHICLES; index++) {
            VehicleObbCollider.WorldObb obb = new VehicleObbCollider.WorldObb();
            int row = index / 10;
            int column = index % 10;
            obb.updateGround(column * 3.6, 0.0, row * 6.0, (index * 17) % 360, box);
            obbs[index] = obb;
        }
        VehicleObbCollider.Contact contact = new VehicleObbCollider.Contact();
        for (int pass = 0; pass < WARMUP_PASSES; pass++) {
            scan(obbs, contact);
        }
        long start = System.nanoTime();
        int contacts = 0;
        for (int pass = 0; pass < MEASURED_PASSES; pass++) {
            contacts += scan(obbs, contact);
        }
        long elapsed = System.nanoTime() - start;
        double millisecondsPerPass = elapsed / 1_000_000.0 / MEASURED_PASSES;
        System.out.printf("OBB benchmark: %d vehicles, %d pairs/pass, %.3f us/pass, contacts=%d%n",
                VEHICLES, VEHICLES * (VEHICLES - 1) / 2, millisecondsPerPass * 1000.0,
                contacts / MEASURED_PASSES);
        assertTrue(millisecondsPerPass < 1.0,
                "100-vehicle OBB pair pass must stay below 1 ms/tick, was " + millisecondsPerPass);
    }

    private static int scan(VehicleObbCollider.WorldObb[] obbs, VehicleObbCollider.Contact contact) {
        int contacts = 0;
        for (int first = 0; first < obbs.length; first++) {
            for (int second = first + 1; second < obbs.length; second++) {
                if (VehicleObbCollider.test(obbs[first], obbs[second], true, contact)) {
                    contacts++;
                }
            }
        }
        return contacts;
    }
}
