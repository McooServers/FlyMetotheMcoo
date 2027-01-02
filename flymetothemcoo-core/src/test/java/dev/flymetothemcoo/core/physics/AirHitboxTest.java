package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.ia.ModelConfig;
import dev.flymetothemcoo.core.ia.SeatTransform;
import dev.flymetothemcoo.core.pack.BBModelCollisionExtractor;
import java.util.List;
import org.junit.jupiter.api.Test;

class AirHitboxTest {
    @Test
    void followsTheRenderedCentreThroughBanksLoopsAndYaw() {
        AirHitbox offset = new AirHitbox();
        for (int yaw : new int[] {-105, 0, 90}) {
            for (int pitch : new int[] {-90, -15, 0, 35, 90, 180}) {
                for (int roll = -180; roll <= 180; roll += 5) {
                    offset.update(3.8f, yaw, pitch, roll);
                    var seat = SeatTransform.compute(3, 40, -2, yaw, pitch, roll, 0, 1.9f, 0, 0, 0, 0);
                    assertEquals(seat.x(), 3 + offset.x, 1e-7);
                    assertEquals(seat.y(), 40 + offset.y + 1.9f, 1e-7);
                    assertEquals(seat.z(), -2 + offset.z, 1e-7);
                    double floor = AirHitbox.clearance(3.9f, 3.8f, null, pitch, roll);
                    assertTrue(floor + offset.y >= -1e-7);
                    for (float x : new float[] {-1.95f, 1.95f}) {
                        for (float z : new float[] {-1.95f, 1.95f}) {
                            var corner = SeatTransform.compute(0, floor, 0, yaw, pitch, roll, x, 3.8f, z, 0, 0, 0);
                            assertTrue(corner.y() >= -1e-7);
                        }
                    }
                }
            }
        }
    }

    @Test
    void uprightRestoresDatumAfterEitherDirectionOfInversion() {
        AirHitbox offset = new AirHitbox();
        for (int sign : new int[] {-1, 1}) {
            offset.update(3, 76, 0, sign * 180);
            assertEquals(-3, offset.y, 1e-7);
            assertEquals(3, AirHitbox.clearance(2, 3, null, 0, sign * 180), 1e-7);
            offset.update(3, 76, 0, 0);
            assertEquals(0, offset.x);
            assertEquals(0, offset.y);
            assertEquals(0, offset.z);
            assertEquals(0, AirHitbox.clearance(2, 3, null, 0, 0));
        }
    }

    @Test
    void tallFinKeepsItsLongitudinalOffsetAndPackTransform() {
        var config = new ModelConfig("fin.bbmodel", List.of(), 2, 48, 1, null,
                90, new ModelConfig.OriginOffset(0, 1, -1), "", 1);
        var box = BBModelCollisionExtractor.extract("""
                {"elements":[{"uuid":"fin","type":"cube","from":[40,0,-1],"to":[48,24,1]}],
                 "outliner":["fin"]}
                """, VehicleType.AIR, config, 2, 3, 2);
        var roof = box.roof();
        assertEquals(4, roof.y(), 1e-7);
        assertEquals(-7, roof.minZ(), 1e-7);
        assertEquals(4, AirHitbox.clearance(2, 3, roof, 0, 180), 1e-7);
        double pitch = Math.toRadians(-6);
        assertEquals(4 * Math.cos(pitch) - 7 * Math.sin(pitch),
                AirHitbox.clearance(2, 3, roof, -6, 180), 1e-7);
    }
}
