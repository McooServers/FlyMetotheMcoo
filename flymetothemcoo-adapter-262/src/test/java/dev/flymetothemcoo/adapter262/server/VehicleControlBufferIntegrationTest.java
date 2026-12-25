package dev.flymetothemcoo.adapter262.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.adapter262.VehicleNetworking.ControlAxesPayload;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol;
import dev.flymetothemcoo.core.InstanceState;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleInput;
import dev.flymetothemcoo.core.VehicleInstance;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.control.VehicleControlBuffer;
import dev.flymetothemcoo.core.ia.FlightSimulatorConfig;
import dev.flymetothemcoo.core.ia.VehicleProperties;
import dev.flymetothemcoo.core.ia.VehicleStat;
import dev.flymetothemcoo.core.physics.VehiclePhysicsInput;
import dev.flymetothemcoo.core.physics.VehiclePhysicsSolverRegistry;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;

/** Adapter-side integration checks kept next to the payload codec and physics registry. */
class VehicleControlBufferIntegrationTest {
    private static final int ADVANCED = PackSyncManager.negotiatedFeatures(true,
            VehicleProtocol.CAPABILITY_CONTROL_AXES);
    private static final VehicleDefinition PLANE = definition(VehicleType.AIR, "AIRPLANE", true);
    private final UUID pilot = UUID.randomUUID();
    private final VehicleInstance instance = new VehicleInstance(UUID.randomUUID(), PLANE.id(),
            pilot, 100, 100, "minecraft:overworld", 0, 100, 0, 0, 0, InstanceState.ACTIVE);
    private final UUID target = instance.instanceId();
    private final VehicleControlBuffer buffer = new VehicleControlBuffer(instance, PLANE);

    private static VehicleDefinition definition(VehicleType type, String profile, boolean supported) {
        return new VehicleDefinition("sample:airframe", type, "test", "", "",
                VehicleProperties.biplaneDefaults().withOverrides(Map.of("wind", 0f)),
                false, 100f, 0f, 0, List.of(), List.of(), 100f, 0f, 256, 1, null,
                false, null, null, List.of(), null, "", "", List.of(), "", "", Map.of(),
                profile, null, new FlightSimulatorConfig(supported), null, List.of(), Map.of(), 0f);
    }

    @Test
    void packetToSolverPreservesEachAxisWithSimulatorToggleOff() {
        assertEquals("flymetothemcoo:v4/control_axes", ControlAxesPayload.TYPE.id().toString());
        assertFalse(instance.toggles().flightSimulator());
        for (int i = 0; i < 3; i++) {
            var bytes = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
            try {
                var axes = new ControlAxesPayload(i, target, 0.25f, i == 0 ? 1 : 0,
                        i == 1 ? -1 : 0, i == 2 ? 1 : 0, false);
                ControlAxesPayload.CODEC.encode(bytes, axes);
                assertEquals(34, bytes.readableBytes()); // 1 byte seq, UUID, 4 floats, boolean
                var received = ControlAxesPayload.CODEC.decode(bytes);
                assertFalse(bytes.isReadable());
                assertEquals(axes, received);
                assertEquals(VehicleControlBuffer.Result.ACCEPTED,
                        buffer.submit(pilot, true, ADVANCED, received.instanceId(),
                                received.toInput()));
                var solver = VehiclePhysicsSolverRegistry.defaults().create(PLANE, instance);
                // The solver starts grounded until its first terrain probe. Measure airborne deltas.
                solver.step(VehiclePhysicsInput.idle(0));
                assertFalse(solver.onGround());
                float initialPitch = solver.pitch();
                solver.step(new VehiclePhysicsInput(buffer.next(ADVANCED), true, false, 0, false));
                if (i == 0) {
                    assertTrue(solver.yaw() > 0.02f, "yaw axis must reach the unified solver");
                } else if (i == 1) {
                    assertTrue(solver.pitch() - initialPitch < -0.02f,
                            "pitch axis must reach the unified solver");
                } else {
                    assertTrue(solver.roll() > 0.02f, "roll axis must reach the unified solver");
                }
            } finally {
                bytes.release();
            }
        }
        assertFalse(instance.toggles().flightSimulator());
    }

    @Test
    void advertisedLimitsMatchTheSimpleSolverAndDistinguishAbsentTaxiSpeed() {
        var limits = VehicleRuntime.flightLimits(5, target, PLANE);
        assertEquals(55f, limits.maxSpeed());
        assertEquals(256, limits.maxAltitude());
        assertEquals(75f, limits.maxPitch());
        assertEquals(Math.abs(PLANE.iaProperties().get(VehicleStat.ROLL_FACTOR)),
                limits.maxRoll());
        assertEquals(PLANE.collisionSafeSpeed(), limits.collisionSafeSpeed());
        assertTrue(Float.isNaN(limits.stallSpeed()));
        assertTrue(Float.isNaN(limits.groundTaxiSpeed()));
        var heli = VehicleRuntime.flightLimits(6, target,
                definition(VehicleType.AIR, "HELICOPTER", false));
        assertEquals(45f, heli.maxPitch());
        assertTrue(heli.maxRoll() >= 46f && heli.maxRoll() <= 48f);
        var ground = VehicleRuntime.flightLimits(7, target,
                definition(VehicleType.GROUND, "", false));
        assertTrue(Float.isNaN(ground.maxSpeed()));
        assertTrue(Double.isNaN(ground.maxAltitude()));
        assertTrue(Float.isNaN(ground.maxRoll()));
    }
}
