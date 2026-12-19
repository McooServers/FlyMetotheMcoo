package dev.flymetothemcoo.adapter262.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.adapter262.VehicleNetworking.ControlGroundPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.GroundTuningPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.HornPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyGroundTelemetryPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxySoundRevPayload;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.UUID;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import org.junit.jupiter.api.Test;

/** Wire contracts for the P6-2 ground control, horn and telemetry payloads. */
class GroundPayloadTest {
    @Test void garageTuningRoundTripsLegacyAndAwd() {
        var bounds = new dev.flymetothemcoo.api.GroundTuningBounds(-1,.5f,0,1,-.2f,.5f,-1,1,-1,1);
        var packet = new dev.flymetothemcoo.adapter262.VehicleNetworking.GarageTuningPayload(java.util.Map.of(
                "example:old",new dev.flymetothemcoo.api.GarageTuning.Specs(bounds,null),
                "example:awd",new dev.flymetothemcoo.api.GarageTuning.Specs(bounds,new dev.flymetothemcoo.api.Differential(.45f,.65f,.28f))));
        assertEquals(packet,roundTrip(dev.flymetothemcoo.adapter262.VehicleNetworking.GarageTuningPayload.CODEC,packet));
    }
    private static final float EPSILON = 1.0E-4f;

    @Test
    void identifiersAreVersionedV4Channels() {
        assertEquals("flymetothemcoo:v4/control_ground",
                ControlGroundPayload.TYPE.id().toString());
        assertEquals("flymetothemcoo:v4/control_ground_tuning",
                GroundTuningPayload.TYPE.id().toString());
        assertEquals("flymetothemcoo:v4/horn", HornPayload.TYPE.id().toString());
        assertEquals("flymetothemcoo:v4/proxy_ground_telemetry",
                ProxyGroundTelemetryPayload.TYPE.id().toString());
    }

    @Test
    void controlGroundRoundTripsAndPreservesHandbrake() {
        UUID instance = UUID.randomUUID();
        ControlGroundPayload payload = new ControlGroundPayload(17, instance,
                -0.82f, 0.34f, true, true);
        ControlGroundPayload decoded = roundTrip(ControlGroundPayload.CODEC, payload);
        assertEquals(payload, decoded);
        assertEquals(17, decoded.seq());
        assertEquals(instance, decoded.instanceId());
        assertEquals(-0.82f, decoded.throttle(), EPSILON);
        assertEquals(0.34f, decoded.steer(), EPSILON);
        assertTrue(decoded.brake());
        assertTrue(decoded.handbrake());
    }

    @Test
    void groundTuningRoundTripsAndValidatesBounds() {
        UUID instance = UUID.randomUUID();
        GroundTuningPayload valid = new GroundTuningPayload(instance, -0.5f, 0.8f, 0.25f, -1f, 0.4f);
        assertTrue(valid.hasValidValues());
        assertEquals(valid, roundTrip(GroundTuningPayload.CODEC, valid));
        assertFalse(new GroundTuningPayload(null, 0, 0, 0, 0, 0).hasValidValues());
        assertFalse(new GroundTuningPayload(instance, 1.1f, 0, 0, 0, 0).hasValidValues());
        assertFalse(new GroundTuningPayload(instance, 0, Float.NaN, 0, 0, 0).hasValidValues());
        assertFalse(new GroundTuningPayload(instance, 0, 0, 0, Float.NEGATIVE_INFINITY, 0).hasValidValues());
    }

    @Test
    void controlGroundClampsNonFiniteAndOutOfRangeAxes() {
        ControlGroundPayload payload = new ControlGroundPayload(1, null,
                Float.NaN, Float.POSITIVE_INFINITY, false, false);
        assertEquals(0f, payload.throttle(), EPSILON);
        assertEquals(0f, payload.steer(), EPSILON);
        assertEquals(new UUID(0L, 0L), payload.instanceId());

        ControlGroundPayload bounded = new ControlGroundPayload(2, UUID.randomUUID(),
                9f, -9f, false, false);
        assertEquals(1f, bounded.throttle(), EPSILON);
        assertEquals(-1f, bounded.steer(), EPSILON);

        ControlGroundPayload decoded = roundTrip(ControlGroundPayload.CODEC, bounded);
        assertEquals(bounded, decoded);
        assertEquals(1f, decoded.toInput().throttle(), EPSILON);
        assertEquals(-1f, decoded.toInput().steer(), EPSILON);
        assertTrue(decoded.toInput().handbrake() == false);
    }

    @Test
    void hornRoundTrips() {
        HornPayload payload = new HornPayload(1234);
        assertEquals(payload, roundTrip(HornPayload.CODEC, payload));
    }

    @Test
    void groundTelemetryRoundTripsAllChannels() {
        ProxyGroundTelemetryPayload payload = new ProxyGroundTelemetryPayload(42,
                720.5f, 14f, 0.5f, -12.5f, 4.25f, 1.5f, -2.5f,
                0.1f, -0.2f, 0.3f, -0.4f,
                ProxyGroundTelemetryPayload.FLAG_BRAKING
                        | ProxyGroundTelemetryPayload.FLAG_ON_GROUND
                        | ProxyGroundTelemetryPayload.encodeLaunchCharge(0.65f));
        ProxyGroundTelemetryPayload decoded = roundTrip(
                ProxyGroundTelemetryPayload.CODEC, payload);
        assertEquals(payload, decoded);
        assertEquals(720.5f, decoded.wheelSpinDeg(), EPSILON);
        assertEquals(14f, decoded.wheelSteerDeg(), EPSILON);
        assertEquals(0.5f, decoded.steeringWheelNorm(), EPSILON);
        assertEquals(-12.5f, decoded.forwardSpeedMps(), EPSILON);
        assertEquals(4.25f, decoded.driftAngleDeg(), EPSILON);
        assertEquals(0.65f, decoded.launchCharge(), 0.01f);
        assertTrue(decoded.braking());
        assertFalse(decoded.handbraking());
        assertTrue(decoded.onGround());
    }

    @Test
    void groundTelemetryNormalizesUnsafeValuesAndMasksFlags() {
        ProxyGroundTelemetryPayload payload = new ProxyGroundTelemetryPayload(7,
                Float.NaN, Float.POSITIVE_INFINITY, 5f, Float.NEGATIVE_INFINITY, Float.NaN,
                Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN, 0x7FFFFFFF);
        assertEquals(0f, payload.wheelSpinDeg(), EPSILON);
        assertEquals(0f, payload.wheelSteerDeg(), EPSILON);
        assertEquals(1f, payload.steeringWheelNorm(), EPSILON);
        assertEquals(0f, payload.forwardSpeedMps(), EPSILON);
        assertEquals(0f, payload.driftAngleDeg(), EPSILON);
        assertEquals(1f, payload.launchCharge(), EPSILON);
        assertEquals(ProxyGroundTelemetryPayload.FLAG_MASK,
                payload.flags() & ProxyGroundTelemetryPayload.FLAG_MASK);
        assertEquals(ProxyGroundTelemetryPayload.FLAG_LAUNCH_MASK,
                payload.flags() & ProxyGroundTelemetryPayload.FLAG_LAUNCH_MASK);
        assertTrue(payload.braking());
        assertTrue(payload.reversing());
        assertTrue(payload.handbraking());
        assertTrue(payload.drifting());
        assertTrue(payload.onGround());
    }

    @Test
    void revPayloadRoundTripsAndStaysPerPackConfigurable() {
        ProxySoundRevPayload payload = new ProxySoundRevPayload(42, "Mustang_Rev", 0.95f, 24);
        ProxySoundRevPayload decoded = roundTrip(ProxySoundRevPayload.CODEC, payload);
        assertEquals(payload, decoded);
        assertEquals("mustang_rev", decoded.revKey());
        assertEquals(0.95f, decoded.revVolume(), EPSILON);
        assertEquals(24, decoded.revCooldownTicks());
        assertTrue(decoded.enabled());

        ProxySoundRevPayload jeep = new ProxySoundRevPayload(7, "", 1f, 0);
        assertFalse(jeep.enabled(), "an empty rev key is the silent Jeep contract");
        assertEquals(24, jeep.revCooldownTicks(), "a missing cooldown falls back to 24 ticks");
        assertEquals(0, ProxySoundRevPayload.NONE.entityId());
    }

    @Test
    void revPayloadRejectsUnsafeKeysAndClampsVolume() {
        ProxySoundRevPayload invalid = new ProxySoundRevPayload(1, "../bad key", 9f, 999);
        assertEquals("", invalid.revKey());
        assertEquals(2f, invalid.revVolume(), EPSILON);
        assertEquals(200, invalid.revCooldownTicks());
        ProxySoundRevPayload nan = new ProxySoundRevPayload(2, "ok", Float.NaN, 0);
        assertEquals(1f, nan.revVolume(), EPSILON);
        assertEquals(24, nan.revCooldownTicks());
    }

    @Test
    void automaticSignalBitsRoundTripInTheExistingFlagsVarint() {
        int flags = ProxyGroundTelemetryPayload.FLAG_TURN_LEFT
                | ProxyGroundTelemetryPayload.FLAG_TURN_RIGHT
                | ProxyGroundTelemetryPayload.FLAG_HAZARD
                | ProxyGroundTelemetryPayload.FLAG_ON_GROUND
                | ProxyGroundTelemetryPayload.encodeLaunchCharge(0.3f);
        ProxyGroundTelemetryPayload payload = new ProxyGroundTelemetryPayload(9,
                0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, flags);
        ProxyGroundTelemetryPayload decoded = roundTrip(
                ProxyGroundTelemetryPayload.CODEC, payload);
        assertEquals(flags, decoded.flags());
        assertTrue(decoded.turnLeft());
        assertTrue(decoded.turnRight());
        assertTrue(decoded.hazard());
        assertTrue(decoded.onGround());
        assertEquals(0.3f, decoded.launchCharge(), 0.01f);

        assertEquals(0xE000, ProxyGroundTelemetryPayload.FLAG_SIGNAL_MASK,
                "the three automatic signals occupy bits 13..15");
        assertEquals(0, ProxyGroundTelemetryPayload.FLAG_SIGNAL_MASK
                        & (ProxyGroundTelemetryPayload.FLAG_MASK
                        | ProxyGroundTelemetryPayload.FLAG_LAUNCH_MASK),
                "signal bits must not collide with the legacy bits or the launch-charge byte");

        ProxyGroundTelemetryPayload overflow = new ProxyGroundTelemetryPayload(10,
                0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, -1);
        assertEquals(ProxyGroundTelemetryPayload.FLAG_ALL_MASK,
                overflow.flags() & ProxyGroundTelemetryPayload.FLAG_ALL_MASK,
                "unknown high bits and the signed overflow must be masked off");
        assertTrue(overflow.turnLeft());
        assertTrue(overflow.turnRight());
        assertTrue(overflow.hazard());
    }

    @Test
    void totalSpeedIsNonNegativeAndFinite() {
        ProxyGroundTelemetryPayload forward = new ProxyGroundTelemetryPayload(1,
                0f, 0f, 0f, 10f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0);
        assertEquals(10f, forward.speedMps(), EPSILON);
        ProxyGroundTelemetryPayload reverse = new ProxyGroundTelemetryPayload(1,
                0f, 0f, 0f, -10f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0);
        assertEquals(10f, reverse.speedMps(), EPSILON);
        assertTrue(forward.speedMps() >= 0f);
    }

    private static <T> T roundTrip(
            StreamCodec<RegistryFriendlyByteBuf, T> codec, T payload) {
        ByteBuf raw = Unpooled.buffer();
        try {
            RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(raw, RegistryAccess.EMPTY);
            codec.encode(buffer, payload);
            T result = codec.decode(buffer);
            assertEquals(0, buffer.readableBytes());
            return result;
        } finally {
            raw.release();
        }
    }
}
