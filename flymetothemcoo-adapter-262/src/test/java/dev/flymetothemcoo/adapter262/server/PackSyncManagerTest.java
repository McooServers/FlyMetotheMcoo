package dev.flymetothemcoo.adapter262.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.adapter262.net.VehicleProtocol;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import dev.flymetothemcoo.core.pack.AssetIndexEntry;
import dev.flymetothemcoo.core.pack.AssetTransferScheduler;
import dev.flymetothemcoo.core.pack.ClientHelloGate;
import dev.flymetothemcoo.core.pack.PackAssetRef;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Handshake capability negotiation, delta filtering and per-connection transfer limits. */
class PackSyncManagerTest {
    private static final long SECOND = 1_000_000_000L;

    @Test
    void rejectedHelloNegotiatesNoFeatures() {
        assertEquals(0, PackSyncManager.negotiatedFeatures(false, 0));
        assertEquals(0, PackSyncManager.negotiatedFeatures(false,
                VehicleProtocol.CAPABILITY_CONTROL_AXES | VehicleProtocol.CAPABILITY_BODY_AXES));
    }

    @Test
    void acceptedHelloNegotiatesOnlySupportedCapabilityBits() {
        int base = VehicleProtocol.FEATURE_ASSET_SYNC | VehicleProtocol.FEATURE_GUI_OPS
                | VehicleProtocol.FEATURE_AFTERBURNER | VehicleProtocol.FEATURE_ACTUATORS;

        assertEquals(base, PackSyncManager.negotiatedFeatures(true, 0));
        assertEquals(base | VehicleProtocol.FEATURE_AFTERBURNER_KEY,
                PackSyncManager.negotiatedFeatures(true, VehicleProtocol.CAPABILITY_AFTERBURNER_KEY));
        assertEquals(0, PackSyncManager.negotiatedFeatures(false, VehicleProtocol.CAPABILITY_AFTERBURNER_KEY));
        assertEquals(base, PackSyncManager.negotiatedFeatures(true, 1 << 20));
        assertEquals(base | VehicleProtocol.FEATURE_CONTROL_AXES,
                PackSyncManager.negotiatedFeatures(true, VehicleProtocol.CAPABILITY_CONTROL_AXES));

        int all = VehicleProtocol.CAPABILITY_CONTROL_AXES | VehicleProtocol.CAPABILITY_BODY_AXES
                | VehicleProtocol.CAPABILITY_ROTOR_AXES | VehicleProtocol.CAPABILITY_SPACESHIP_AXES;
        int expected = base | VehicleProtocol.FEATURE_CONTROL_AXES
                | VehicleProtocol.FEATURE_BODY_AXES | VehicleProtocol.FEATURE_ROTOR_AXES
                | VehicleProtocol.FEATURE_SPACESHIP_AXES;
        assertEquals(expected, PackSyncManager.negotiatedFeatures(true, all));

        assertEquals(base | VehicleProtocol.FEATURE_CONTROL_AXES
                        | VehicleProtocol.FEATURE_AERO_TELEMETRY,
                PackSyncManager.negotiatedFeatures(true, VehicleProtocol.CAPABILITY_CONTROL_AXES
                        | VehicleProtocol.CAPABILITY_AERO_TELEMETRY),
                "the server should acknowledge the optional aero telemetry channel");

        // Body/rotor/space bits are gated behind CONTROL_AXES.
        assertEquals(base, PackSyncManager.negotiatedFeatures(true,
                VehicleProtocol.CAPABILITY_BODY_AXES | VehicleProtocol.CAPABILITY_ROTOR_AXES));
    }

    @Test
    void protocolVersionMustMatchExactly() {
        assertTrue(PackSyncManager.protocolMatches(FlyMeToTheMcoo.PROTOCOL_VERSION));
        assertFalse(PackSyncManager.protocolMatches("3"));
        assertFalse(PackSyncManager.protocolMatches(""));
        assertFalse(PackSyncManager.protocolMatches(null));
    }

    @Test
    void retainKnownToManifestDropsHashesOutsideTheAuthoritativeManifest() {
        String first = "a".repeat(64);
        String second = "b".repeat(64);
        String third = "c".repeat(64);
        Set<String> known = new HashSet<>(Set.of(first, second, third));

        PackSyncManager.retainKnownToManifest(known, List.of(entry(first), entry(third)));

        assertEquals(Set.of(first, third), known);
    }

    @Test
    void retainKnownToManifestWithEmptyManifestForgetsEverything() {
        Set<String> known = new HashSet<>(Set.of("d".repeat(64)));
        PackSyncManager.retainKnownToManifest(known, List.of());
        assertTrue(known.isEmpty());
    }

    @Test
    void clientHelloGateAdmitsFirstHelloAndCooldownAfterAck() {
        long now = 3 * SECOND;
        ClientHelloGate gate = new ClientHelloGate(5);

        assertTrue(gate.tryAcquire(now));
        assertFalse(gate.handshakeCompleted());
        gate.markHandshakeCompleted(now);
        assertTrue(gate.handshakeCompleted());
        assertFalse(gate.tryAcquire(now));
        assertFalse(gate.tryAcquire(now + 5 * SECOND - 1));
        assertTrue(gate.tryAcquire(now + 5 * SECOND));
    }

    @Test
    void assetSchedulerCapsTwoAssetsPerPlayerTickAndRemovesDisconnectedPlayers() {
        AssetTransferScheduler scheduler = new AssetTransferScheduler();
        String playerKey = UUID.randomUUID().toString();
        scheduler.enqueue(playerKey, List.of(entry("e".repeat(64)),
                entry("f".repeat(64)), entry("1".repeat(64))));
        assertEquals(3, scheduler.pendingAssetCount(playerKey));

        AssetTransferScheduler.TickResult first = scheduler.tick();
        assertEquals(2, first.assetsOf(playerKey).size());
        assertEquals(1, scheduler.pendingAssetCount(playerKey));

        AssetTransferScheduler.TickResult second = scheduler.tick();
        assertEquals(1, second.assetsOf(playerKey).size());
        assertEquals(0, scheduler.pendingAssetCount(playerKey));

        scheduler.enqueue(playerKey, List.of(entry("2".repeat(64))));
        assertTrue(scheduler.removePlayer(playerKey));
        assertEquals(0, scheduler.pendingAssetCount(playerKey));
        assertEquals(0L, scheduler.pendingBytes(playerKey));
        assertFalse(scheduler.removePlayer(playerKey));
    }

    @Test
    void unknownConnectionsHaveNoFeaturesOrQueuedAssets() {
        UUID player = UUID.randomUUID();
        assertEquals(0, PackSyncManager.sessionFeatures(player));
        assertEquals(0, PackSyncManager.queuedAssets(player));
        assertEquals(0L, PackSyncManager.queuedBytes(player));
        assertEquals(0, PackSyncManager.queuedAssets(null));
        assertEquals(0L, PackSyncManager.queuedBytes(null));
    }

    private static AssetIndexEntry entry(String sha256) {
        return new AssetIndexEntry(sha256, PackAssetRef.KIND_MODEL, "model.bbmodel", 16);
    }
}