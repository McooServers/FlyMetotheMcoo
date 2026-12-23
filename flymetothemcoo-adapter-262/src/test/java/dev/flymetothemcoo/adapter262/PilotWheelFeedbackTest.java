package dev.flymetothemcoo.adapter262;

import static org.junit.jupiter.api.Assertions.*;
import dev.flymetothemcoo.api.GroundWheelTelemetry;
import dev.flymetothemcoo.api.WheelTelemetry;
import dev.flymetothemcoo.core.VehicleInput;
import dev.flymetothemcoo.core.physics.DriveLayout;
import dev.flymetothemcoo.core.physics.GroundPhysicsConfig;
import dev.flymetothemcoo.core.physics.GroundPhysicsSolver;
import dev.flymetothemcoo.core.physics.GroundProfile;
import dev.flymetothemcoo.core.physics.GroundTerrainSample;
import dev.flymetothemcoo.core.physics.VehiclePhysicsInput;
import dev.flymetothemcoo.core.physics.WheelFeedback;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

class PilotWheelFeedbackTest {
    @Test void wireRoundTripAndReservedFlags() {
        var wheel = new WheelTelemetry(true, false, true, -1);
        var frame = new GroundWheelTelemetry(42, 1200, true, -56, List.of(wheel, wheel,
                new WheelTelemetry(true, true, false, 1), new WheelTelemetry(false, true, false, 0)));
        var packet = new PilotWheelFeedback(UUID.randomUUID(), frame);
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            PilotWheelFeedback.CODEC.encode(buf, packet);
            assertEquals(packet, PilotWheelFeedback.CODEC.decode(buf));
            assertFalse(buf.isReadable());
            buf.readerIndex(0);
            buf.setByte(buf.writerIndex() - 3, 8);
            assertThrows(IllegalArgumentException.class, () -> PilotWheelFeedback.CODEC.decode(buf));
        } finally { buf.release(); }
    }

    @Test void minimumShortSlipClampsToNegativeOne() {
        var buf = raw(10, 0f, new int[]{1, 1, 1, 1}, new short[]{-32768, 0, 0, 0}, false);
        try {
            var decoded = PilotWheelFeedback.CODEC.decode(buf);
            assertEquals(-1f, decoded.frame().wheels().get(0).slipRatio(),
                    "-32768 / 32767 must clamp instead of overflowing the API bound");
        } finally { buf.release(); }
    }

    @Test void rejectsInvalidTickAndYaw() {
        assertThrows(IllegalArgumentException.class,
                () -> decode(raw(-1, 0f, new int[]{1, 1, 1, 1}, new short[]{0, 0, 0, 0}, false)));
        assertThrows(IllegalArgumentException.class,
                () -> decode(raw(10, Float.NaN, new int[]{1, 1, 1, 1}, new short[]{0, 0, 0, 0}, false)));
        assertThrows(IllegalArgumentException.class,
                () -> decode(raw(10, Float.POSITIVE_INFINITY, new int[]{1, 1, 1, 1},
                        new short[]{0, 0, 0, 0}, false)));
        assertThrows(IllegalArgumentException.class,
                () -> decode(raw(10, Float.NEGATIVE_INFINITY, new int[]{1, 1, 1, 1},
                        new short[]{0, 0, 0, 0}, false)));
    }

    @Test void rejectsAirborneWheelWithLockOrSlip() {
        assertThrows(IllegalArgumentException.class,
                () -> decode(raw(10, 0f, new int[]{4, 1, 1, 1}, new short[]{0, 0, 0, 0}, false)));
        assertThrows(IllegalArgumentException.class,
                () -> decode(raw(10, 0f, new int[]{0, 1, 1, 1}, new short[]{1, 0, 0, 0}, false)));
    }

    @Test void snapshotKeepsFlFrRlRrOrder() {
        var config = withDrivetrain(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET),
                DriveLayout.awd(.5f, 0, 0));
        var car = new GroundPhysicsSolver(config, 0, 64, 0, 0);
        for (int t = 0; t < 40; t++) {
            car.step(new VehiclePhysicsInput(new VehicleInput(t, 1, .2f, 0, false, false),
                    true, false, false, 64, false, 0,
                    GroundTerrainSample.fourWheel(.6f, 63, 64, 64, 64, false), false, true, 0));
        }
        assertTrue(car.wheelFeedback().valid(), "the drivetrain fixture must publish feedback");
        var packet = PilotWheelFeedback.snapshot(UUID.randomUUID(), 7, 900, car.wheelFeedback());
        var wheels = packet.frame().wheels();
        assertEquals(4, wheels.size());
        for (int i = 0; i < 4; i++) {
            assertEquals(car.wheelFeedback().grounded(i), wheels.get(i).grounded(), "grounded " + i);
            assertEquals(car.wheelFeedback().driven(i), wheels.get(i).driven(), "driven " + i);
            assertEquals(car.wheelFeedback().locked(i), wheels.get(i).locked(), "locked " + i);
            assertEquals(car.wheelFeedback().slip(i), wheels.get(i).slipRatio(), "slip " + i);
        }
        assertFalse(wheels.get(0).grounded(), "FL is the lifted wheel");
        assertTrue(wheels.get(1).grounded(), "FR stays in contact");
        assertTrue(wheels.get(2).grounded(), "RL stays in contact");
        assertTrue(wheels.get(3).grounded(), "RR stays in contact");
    }

    @Test void snapshotRejectsInvalidStateAndNegativeTick() {
        var fresh = new WheelFeedback();
        assertThrows(IllegalArgumentException.class,
                () -> PilotWheelFeedback.snapshot(UUID.randomUUID(), 1, 0, fresh));
        var config = withDrivetrain(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET),
                DriveLayout.rwd());
        var car = new GroundPhysicsSolver(config, 0, 64, 0, 0);
        for (int t = 0; t < 20; t++) {
            car.step(new VehiclePhysicsInput(new VehicleInput(t, 1, 0, 0, false, false),
                    true, false, false, 64, false, 0,
                    GroundTerrainSample.fourWheel(.6f, 64, 64, 64, 64, false), false, true, 0));
        }
        assertTrue(car.wheelFeedback().valid());
        assertThrows(IllegalArgumentException.class,
                () -> PilotWheelFeedback.snapshot(UUID.randomUUID(), 1, -1, car.wheelFeedback()));
    }

    @Test void snapshotUsesImmutableFourWheelList() {
        var config = withDrivetrain(GroundPhysicsConfig.defaultsFor(GroundProfile.STREET),
                DriveLayout.rwd());
        var car = new GroundPhysicsSolver(config, 0, 64, 0, 0);
        for (int t = 0; t < 20; t++) {
            car.step(new VehiclePhysicsInput(new VehicleInput(t, 1, 0, 0, false, false),
                    true, false, false, 64, false, 0,
                    GroundTerrainSample.fourWheel(.6f, 64, 64, 64, 64, false), false, true, 0));
        }
        var packet = PilotWheelFeedback.snapshot(UUID.randomUUID(), 1, 5, car.wheelFeedback());
        assertThrows(UnsupportedOperationException.class, () -> packet.frame().wheels().clear());
    }

    private static PilotWheelFeedback decode(FriendlyByteBuf buf) {
        try {
            return PilotWheelFeedback.CODEC.decode(buf);
        } finally {
            buf.release();
        }
    }

    private static FriendlyByteBuf raw(long tick, float yaw, int[] flags, short[] slips,
                                       boolean spinning) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeUUID(UUID.randomUUID());
        buf.writeVarInt(7);
        buf.writeVarLong(tick);
        buf.writeBoolean(spinning);
        buf.writeFloat(yaw);
        for (int i = 0; i < 4; i++) {
            buf.writeByte(flags[i]);
            buf.writeShort(slips[i]);
        }
        return buf;
    }

    private static GroundPhysicsConfig withDrivetrain(GroundPhysicsConfig d, DriveLayout layout) {
        return new GroundPhysicsConfig(d.profile(), d.stepHeight(), d.maxForwardSpeed(),
                d.maxReverseSpeed(), d.acceleration(), d.braking(), d.engineBraking(),
                d.handbrakeDecel(), d.turnRateMax(), d.turnRateHighSpeedFactor(),
                d.steeringSmoothing(), d.grip(), d.driftGrip(), d.driftYawGain(),
                d.surfaceFrictionSensitivity(), d.suspensionTravel(), d.suspensionStiffness(),
                d.suspensionDamping(), d.bodyPitchFactor(), d.bodyRollFactor(), d.massKg(),
                d.rollingResistance(), d.dragCoefficient(), d.steeringDeadzone(), d.climbSpeed(),
                d.wheelRadius(), d.wheelbase(), d.trackWidth(), d.maxPitchDeg(), d.maxRollDeg(),
                d.wheelPositions(), d.bodyLength(), d.launchControlEnabled(),
                d.launchChargeSeconds(), d.launchSpeedRatio(), d.tireType(), d.tuningBounds(),
                layout);
    }
}
