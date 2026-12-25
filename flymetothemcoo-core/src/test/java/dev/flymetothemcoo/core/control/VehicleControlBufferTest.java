package dev.flymetothemcoo.core.control;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.InstanceState;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleInput;
import dev.flymetothemcoo.core.VehicleInstance;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.control.VehicleControlBuffer.Result;
import dev.flymetothemcoo.core.ia.FlightSimulatorConfig;
import dev.flymetothemcoo.core.ia.VehicleProperties;
import dev.flymetothemcoo.core.ia.VehicleStat;
import dev.flymetothemcoo.core.net.ProtocolConstants;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class VehicleControlBufferTest {
    private static final int LEGACY = 1;
    private static final int ADVANCED = ProtocolConstants.FEATURE_CONTROL_AXES;
    private static final int ROTOR = ADVANCED | ProtocolConstants.FEATURE_ROTOR_AXES;
    private static final VehicleDefinition PLANE = definition(VehicleType.AIR, "AIRPLANE", true);
    private final UUID pilot = UUID.randomUUID();
    private final VehicleInstance instance = new VehicleInstance(UUID.randomUUID(), PLANE.id(),
            pilot, 100, 100, "minecraft:overworld", 0, 100, 0, 0, 0, InstanceState.ACTIVE);
    private final UUID target = instance.instanceId();
    private final VehicleControlBuffer buffer = new VehicleControlBuffer(instance, PLANE);
    private final VehicleInput roll = VehicleInput.axes(0, 0, 0, 0, 1, false);

    private static VehicleDefinition definition(VehicleType type, String profile, boolean supported) {
        return new VehicleDefinition("sample:airframe", type, "test", "", "",
                VehicleProperties.biplaneDefaults().withOverrides(Map.of("wind", 0f)),
                false, 100f, 0f, 0, List.of(), List.of(), 100f, 0f, 256, 1, null,
                false, null, null, List.of(), null, "", "", List.of(), "", "", Map.of(),
                profile, null, new FlightSimulatorConfig(supported), null, List.of(), Map.of(), 0f);
    }

    @Test
    void helicopterPayloadSharesTheSequenceAndRequiresNegotiationAndValidAxes() {
        var helicopter = new VehicleControlBuffer(instance, definition(VehicleType.AIR, "HELICOPTER", true));
        var command = VehicleInput.rotor(1, 0.2f, 0f, 0.3f, -0.4f, 0.7f);
        assertEquals(0.7f, command.lateral());
        assertEquals(Result.UNSUPPORTED, buffer.submit(pilot, true, ROTOR, target, command));
        assertEquals(Result.UNSUPPORTED, helicopter.submit(pilot, true, ADVANCED, target, command));
        assertEquals(Result.INVALID_AXES, helicopter.submit(pilot, true, ROTOR, target,
                VehicleInput.rotor(1, 0, 0, 0, 0, Float.NaN)));
        assertEquals(Result.ACCEPTED, helicopter.submit(pilot, true, ROTOR, target, command));
        assertEquals(command, helicopter.next(ROTOR));
        assertEquals(Result.STALE, helicopter.submit(pilot, true, ROTOR, target, roll));
        assertTrue(helicopter.next(ADVANCED).isIdle());
    }

    @Test
    void spaceshipChannelRequiresTheProfileAndNegotiatedCapability() {
        int features = ADVANCED | ProtocolConstants.FEATURE_SPACESHIP_AXES;
        var ship = new VehicleControlBuffer(instance, definition(VehicleType.AIR, "SPACESHIP", true));
        var command = VehicleInput.spaceship(1, .2f, 0f, .3f, -.4f, -.8f, .7f, true);
        assertEquals(-.8f, command.longitudinal());
        assertEquals(.7f, command.lateral());
        assertTrue(command.bodyAxes());
        assertEquals(Result.UNSUPPORTED, buffer.submit(pilot, true, features, target, command));
        assertEquals(Result.UNSUPPORTED, ship.submit(pilot, true, ADVANCED, target, command));
        assertEquals(Result.INVALID_AXES, ship.submit(pilot, true, features, target,
                VehicleInput.spaceship(1, 0, 0, 0, 0, 0, Float.NaN, true)));
        assertEquals(Result.ACCEPTED, ship.submit(pilot, true, features, target, command));
        assertEquals(command, ship.next(features));
        assertTrue(ship.next(ADVANCED).isIdle());
        assertEquals(Result.ACCEPTED,
                ship.submit(pilot, true, LEGACY, null, new VehicleInput(2, 0, 0, 1, false)));
    }

    @Test
    void coastExpiresAndCannotReplayAfterTimeout() {
        int features = ADVANCED | ProtocolConstants.FEATURE_SPACESHIP_AXES;
        var ship = new VehicleControlBuffer(instance, definition(VehicleType.AIR, "SPACESHIP", true));
        var frame = VehicleInput.spaceship(1, 0, 1, 0, 0, 0).coastSpaceship();
        assertEquals(Result.UNSUPPORTED, ship.submit(pilot, true, ADVANCED, target, frame));
        assertEquals(Result.ACCEPTED, ship.submit(pilot, true, features, target, frame));
        for (int i = 0; i < 5; i++) assertTrue(ship.next(features).shipCoast());
        assertFalse(ship.next(features).shipCoast());
        assertEquals(Result.STALE, ship.submit(pilot, true, features, target, frame));
    }

    @Test
    void disablingFlightSimulatorKeepsNativeSpaceshipAxes() {
        int features = ADVANCED | ProtocolConstants.FEATURE_BODY_AXES
                | ProtocolConstants.FEATURE_SPACESHIP_AXES;
        var ship = new VehicleControlBuffer(instance, definition(VehicleType.AIR, "SPACESHIP", false));
        var nativeFrame = VehicleInput.spaceship(1, 1, 0, 0, 0, 0, .75f, false);
        assertEquals(Result.UNSUPPORTED, ship.submit(pilot, true, ADVANCED, target, nativeFrame));
        assertEquals(Result.UNSUPPORTED, ship.submit(pilot, true, features, target,
                VehicleInput.spaceship(1, 1, 0, 1, 1, 0, .75f, true)));
        assertEquals(Result.ACCEPTED, ship.submit(pilot, true, features, target, nativeFrame));
        assertEquals(nativeFrame, ship.next(features));

        var legacy = new VehicleInput(2, 1, 0, 0, false);
        assertEquals(Result.ACCEPTED, ship.submit(pilot, true, LEGACY, null, legacy));
        assertEquals(legacy, ship.next(LEGACY));
    }

    @Test
    void legacyClientsKeepTheirWireFormatAndCannotInjectAdvancedFrames() {
        assertEquals(0, LEGACY & ProtocolConstants.FEATURE_CONTROL_AXES);
        assertEquals(Result.NO_SESSION, buffer.submit(pilot, true, 0, target, roll));
        assertEquals(Result.UNSUPPORTED, buffer.submit(pilot, true, LEGACY, target, roll));
        var legacy = new VehicleInput(0, 1f, -0.75f, 0.25f, true);
        assertEquals(Result.ACCEPTED, buffer.submit(pilot, true, LEGACY, null, legacy));
        assertEquals(new VehicleInput(0, 1f, -0.75f, 0.25f, true), buffer.next(LEGACY));
    }

    @Test
    void requiresOwnerSeatCurrentInstanceAndAllowedProfile() {
        assertEquals(Result.NOT_PILOT, buffer.submit(UUID.randomUUID(), true, ADVANCED, target, roll));
        assertEquals(Result.NOT_PILOT, buffer.submit(pilot, false, ADVANCED, target, roll));
        assertEquals(Result.WRONG_INSTANCE, buffer.submit(pilot, true, ADVANCED, UUID.randomUUID(), roll));
        for (var unsupported : List.of(definition(VehicleType.AIR, "AIRSHIP", true),
                definition(VehicleType.AIR, "AIRPLANE", false),
                definition(VehicleType.GROUND, "AIRPLANE", true))) {
            var blocked = new VehicleControlBuffer(instance, unsupported);
            assertEquals(Result.UNSUPPORTED, blocked.submit(pilot, true, ADVANCED, target, roll));
            assertEquals(Result.ACCEPTED, blocked.submit(pilot, true, LEGACY, null, VehicleInput.idle(0)));
        }
        instance.setState(InstanceState.STORED);
        assertEquals(Result.NOT_PILOT, buffer.submit(pilot, true, ADVANCED, target, roll));
        assertFalse(buffer.next(ADVANCED).advanced());
    }

    @Test
    void invalidFramesCannotAdvanceSequenceOrRefreshTheTimeout() {
        assertEquals(Result.ACCEPTED, buffer.submit(pilot, true, ADVANCED, target, roll));
        assertEquals(roll, buffer.next(ADVANCED));
        for (float bad : new float[]{1.01f, -2f, Float.NaN, Float.POSITIVE_INFINITY}) {
            for (VehicleInput invalid : List.of(VehicleInput.axes(1, bad, 0, 0, 0, false),
                    VehicleInput.axes(1, 0, bad, 0, 0, false), VehicleInput.axes(1, 0, 0, bad, 0, false),
                    VehicleInput.axes(1, 0, 0, 0, bad, false), new VehicleInput(1, 0, bad, 0, false))) {
                assertEquals(Result.INVALID_AXES, buffer.submit(pilot, true, ADVANCED, target, invalid));
            }
            assertEquals(roll, buffer.next(ADVANCED));
        }
        assertEquals(VehicleInput.idle(0), buffer.next(ADVANCED));
        assertEquals(Result.STALE, buffer.submit(pilot, true, ADVANCED, null, VehicleInput.idle(0)));
        assertEquals(Result.ACCEPTED, buffer.submit(pilot, true, ADVANCED, null, VehicleInput.idle(1)));
    }

    @Test
    void channelSwitchDowngradeAndDismountReleaseAxes() {
        assertEquals(Result.ACCEPTED, buffer.submit(pilot, true, ADVANCED, target, roll));
        assertEquals(Result.ACCEPTED, buffer.submit(pilot, true, ADVANCED, null, VehicleInput.idle(1)));
        assertFalse(buffer.next(ADVANCED).advanced());
        assertEquals(Result.STALE, buffer.submit(pilot, true, ADVANCED, target, roll));
        VehicleInput newer = VehicleInput.axes(2, 1, 1, 0, 0, false);
        assertEquals(Result.ACCEPTED, buffer.submit(pilot, true, ADVANCED, target, newer));
        assertEquals(VehicleInput.idle(2), buffer.next(LEGACY));
        assertEquals(Result.STALE, buffer.submit(pilot, true, ADVANCED, target, newer));
        assertFalse(buffer.next(0).advanced());
        assertEquals(Result.ACCEPTED, buffer.submit(pilot, true, ADVANCED, target, roll));
        buffer.reset();
        assertFalse(buffer.next(ADVANCED).advanced());
    }

    @Test
    void expiryReportsNeutralizedOnceForTheAdapterProgramSnapshot() {
        assertEquals(Result.ACCEPTED, buffer.submit(pilot, true, ADVANCED, target, roll));
        assertEquals(roll, buffer.next(ADVANCED));
        assertFalse(buffer.consumeNeutralized());
        for (int i = 0; i < 5; i++) {
            buffer.next(ADVANCED);
        }
        assertTrue(buffer.consumeNeutralized());
        assertFalse(buffer.consumeNeutralized());
    }
}
