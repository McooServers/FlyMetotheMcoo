package dev.flymetothemcoo.adapter262.server;

import dev.flymetothemcoo.adapter262.DevHooks;
import dev.flymetothemcoo.adapter262.definition.DefinitionManager;
import dev.flymetothemcoo.adapter262.definition.LoadedPack.PackAssetData;
import dev.flymetothemcoo.adapter262.net.PayloadWireMetrics;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.AssetDataPayload;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.ClientHelloPayload;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.GuiStatePayload;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.HelloReason;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.ManifestPayload;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.ServerHelloAckPayload;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.SyncRequestPayload;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import dev.flymetothemcoo.core.pack.AssetDiff;
import dev.flymetothemcoo.core.pack.AssetIndexEntry;
import dev.flymetothemcoo.core.pack.AssetTransferScheduler;
import dev.flymetothemcoo.core.pack.ClientHelloGate;
import dev.flymetothemcoo.core.pack.CooldownGate;
import dev.flymetothemcoo.core.pack.PackSecurity;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Authoritative v4 handshake and content-addressed asset sync coordinator.
 *
 * <p>All S2C traffic is gated by {@link ServerPlayNetworking#canSend}; vanilla clients never send a
 * {@link ClientHelloPayload} and never receive a vehicle payload. Transfers are scheduled by
 * {@link AssetTransferScheduler} with per-player {@code 2 assets / 256 KiB per tick} and a rotated
 * server-wide {@code 1 MiB per tick} budget.</p>
 */
public final class PackSyncManager {
    private static final Logger LOGGER = LoggerFactory.getLogger(FlyMeToTheMcoo.MOD_ID + "/packsync");
    private static final int SERVER_FEATURES = VehicleProtocol.FEATURE_ASSET_SYNC
            | VehicleProtocol.FEATURE_GUI_OPS
            | VehicleProtocol.FEATURE_AFTERBURNER
            | VehicleProtocol.FEATURE_ACTUATORS;

    private static final Map<UUID, Session> SESSIONS = new ConcurrentHashMap<>();
    private static final AssetTransferScheduler SCHEDULER = new AssetTransferScheduler();
    private static final Set<String> VERIFIED_ASSET_HASHES = ConcurrentHashMap.newKeySet();

    private PackSyncManager() {
    }

    private static final class Session {
        private final Set<String> knownHashes = ConcurrentHashMap.newKeySet();
        private final CooldownGate syncGate = CooldownGate.ofSeconds(5);
        private final CooldownGate manifestGate = CooldownGate.ofSeconds(5);
        private final ClientHelloGate helloGate = new ClientHelloGate(5);
        private volatile ManifestPayload pendingManifest;
        private volatile List<AssetIndexEntry> pendingIndex = List.of();
        private volatile boolean accepted;
        private volatile int features;

        private void rememberHashes(List<String> hashes) {
            if (hashes == null) {
                return;
            }
            int limit = Math.min(VehicleProtocol.MAX_HELLO_HASHES, hashes.size());
            for (int i = 0; i < limit; i++) {
                String hash = hashes.get(i);
                if (PackSecurity.isValidSha256(hash)) {
                    knownHashes.add(hash);
                }
            }
        }
    }

    public static void register() {
        ServerPlayNetworking.registerGlobalReceiver(ClientHelloPayload.TYPE,
                (payload, context) -> context.server().execute(() -> onHello(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(SyncRequestPayload.TYPE,
                (payload, context) -> context.server().execute(() -> onSyncRequest(context.player(), payload)));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID id = handler.getPlayer().getUUID();
            SESSIONS.remove(id);
            SCHEDULER.removePlayer(id.toString());
        });
        ServerTickEvents.END_SERVER_TICK.register(PackSyncManager::tick);
        LOGGER.info("Protocol v4 handshake + SHA-256 content-addressed sync registered "
                + "(2 assets/256 KiB per player, 1 MiB global round-robin, canSend-isolated).");
    }

    /**
     * Stable per-world cache namespace. Deterministic across restarts so warm reconnect can hit the
     * client disk cache ({@code config/flymetothemcoo/cache/<serverCacheKey>/*.bin}).
     */
    public static String serverCacheKey(MinecraftServer server) {
        String levelName = server == null ? "unknown" : server.getWorldData().getLevelName();
        return PackSecurity.sha256Hex("flymetothemcoo-cache|" + levelName).substring(0, 16);
    }

    static int negotiatedFeatures(boolean accepted, int capabilities) {
        if (!accepted) {
            return 0;
        }
        int features = SERVER_FEATURES;
        if ((capabilities & VehicleProtocol.CAPABILITY_AFTERBURNER_KEY) != 0) {
            features |= VehicleProtocol.FEATURE_AFTERBURNER_KEY;
        }
        if ((capabilities & VehicleProtocol.CAPABILITY_CONTROL_AXES) == 0) return features;
        int axes = features | VehicleProtocol.FEATURE_CONTROL_AXES;
        if ((capabilities & VehicleProtocol.CAPABILITY_BODY_AXES) != 0) axes |= VehicleProtocol.FEATURE_BODY_AXES;
        if ((capabilities & VehicleProtocol.CAPABILITY_ROTOR_AXES) != 0) axes |= VehicleProtocol.FEATURE_ROTOR_AXES;
        if ((capabilities & VehicleProtocol.CAPABILITY_SPACESHIP_AXES) != 0) {
            axes |= VehicleProtocol.FEATURE_SPACESHIP_AXES;
        }
        if ((capabilities & VehicleProtocol.CAPABILITY_AERO_TELEMETRY) != 0) {
            axes |= VehicleProtocol.FEATURE_AERO_TELEMETRY;
        }
        return axes;
    }

    /** Zero means no accepted hello for this connection. */
    static int sessionFeatures(UUID playerId) {
        Session session = SESSIONS.get(playerId);
        return session != null && session.accepted ? session.features : 0;
    }

    /** Protocol versions are compared as exact strings; a missing/mismatched version is rejected. */
    static boolean protocolMatches(String clientProtocolVersion) {
        return FlyMeToTheMcoo.PROTOCOL_VERSION.equals(clientProtocolVersion);
    }

    private static void onHello(ServerPlayer player, ClientHelloPayload payload) {
        if (!ServerPlayNetworking.canSend(player, ServerHelloAckPayload.TYPE)) {
            return;
        }
        UUID playerId = player.getUUID();
        Session existingSession = SESSIONS.get(playerId);
        long helloNow = System.nanoTime();
        if (existingSession != null && !existingSession.helloGate.tryAcquire(helloNow)) {
            // Already sent Ack/Manifest inside the 5 s window: short-circuit before any
            // definition/asset traversal so a hello flood cannot rebuild the manifest per packet.
            LOGGER.debug("event=net.rate_hello player={} action=skip_manifest",
                    player.getScoreboardName());
            return;
        }
        MinecraftServer server = player.level().getServer();
        String cacheKey = serverCacheKey(server);
        boolean protocolOk = protocolMatches(payload.protocolVersion());
        // Zero packs is a valid deployment: the handshake still succeeds so clients can open the
        // Garage and render its empty-state guidance instead of being locked out.
        HelloReason reason = protocolOk ? HelloReason.OK : HelloReason.PROTOCOL_MISMATCH;
        boolean accepted = reason == HelloReason.OK;
        int features = negotiatedFeatures(accepted, payload.capabilities());
        ServerPlayNetworking.send(player, new ServerHelloAckPayload(FlyMeToTheMcoo.PROTOCOL_VERSION,
                accepted, reason, cacheKey, features));
        if (!accepted) {
            SESSIONS.remove(player.getUUID());
            SCHEDULER.removePlayer(player.getUUID().toString());
            LOGGER.warn("event=protocol.rejected player={} protocol={} serverProtocol={} reason={}",
                    player.getScoreboardName(), payload.protocolVersion(),
                    FlyMeToTheMcoo.PROTOCOL_VERSION, reason);
            return;
        }

        Session session = SESSIONS.computeIfAbsent(player.getUUID(), key -> new Session());
        session.features = features;
        session.accepted = true;
        // Merge the client's verified set with hashes already sent in this connection. A re-hello
        // after a cache-key switch must never make the scheduler resend an asset that is in flight
        // or already delivered (content-addressed: one SHA-256 transfers once per connection).
        session.rememberHashes(payload.knownHashes());

        ManifestPayload manifest = VehicleService.buildManifest(cacheKey);
        retainKnownToManifest(session, manifest);
        if (DevHooks.enabled()) {
            PayloadWireMetrics.Sizes hello = PayloadWireMetrics.measure(ClientHelloPayload.CODEC, payload);
            PayloadWireMetrics.Sizes manifestSizes = PayloadWireMetrics.measure(
                    ManifestPayload.CODEC, manifest);
            LOGGER.info("[packsync] sizes player={} {} ; {}", player.getScoreboardName(),
                    hello.format("hello"), manifestSizes.format("manifest"));
        }
        boolean sent = sendManifestRateLimited(server, player, session, manifest);
        if (!sent) {
            session.pendingIndex = manifest.assets();
        }
        LOGGER.info("[packsync] hello player={} protocol={} capabilities={} knownHashes={} serverAssets={} "
                        + "deltaAssets={} deltaBytes={} manifestDeferred={}",
                player.getScoreboardName(), payload.protocolVersion(), payload.capabilities(),
                session.knownHashes.size(), manifest.assets().size(),
                SCHEDULER.pendingAssetCount(player.getUUID().toString()),
                SCHEDULER.pendingBytes(player.getUUID().toString()), !sent);
        session.helloGate.markHandshakeCompleted(System.nanoTime());
    }

    private static void onSyncRequest(ServerPlayer player, SyncRequestPayload payload) {
        if (!ServerPlayNetworking.canSend(player, ManifestPayload.TYPE)) {
            return;
        }
        Session session = SESSIONS.get(player.getUUID());
        if (session == null || !session.accepted) {
            return;
        }
        if (!session.syncGate.tryAcquire(System.nanoTime())) {
            LOGGER.debug("event=net.rate_sync player={} requestId={}",
                    player.getScoreboardName(), payload.requestId());
            return;
        }
        ManifestPayload manifest = VehicleService.buildManifest(
                serverCacheKey(player.level().getServer()));
        retainKnownToManifest(session, manifest);
        if (!sendManifest(player, manifest)) {
            return;
        }
        int before = SCHEDULER.pendingAssetCount(player.getUUID().toString());
        enqueueMissing(player, session, manifest.assets());
        LOGGER.info("[packsync] sync player={} requestId={} deltaAssets={} deltaBytes={}",
                player.getScoreboardName(), payload.requestId(),
                SCHEDULER.pendingAssetCount(player.getUUID().toString()) - before,
                SCHEDULER.pendingBytes(player.getUUID().toString()));
    }

    public static void onReload(MinecraftServer server, Set<String> removedDefIds) {
        ManifestPayload manifest = VehicleService.buildManifest(serverCacheKey(server));
        if (DevHooks.enabled()) {
            LOGGER.info("[packsync] sizes reload {}",
                    PayloadWireMetrics.measure(ManifestPayload.CODEC, manifest).format("manifest"));
        }
        // Encoding the manifest to validate the wire cap is O(manifest bytes). Build/broadcast is
        // one manifest for every session, so measure it once instead of once per online player.
        boolean withinCap = VehicleService.manifestWithinCap(manifest);
        if (!withinCap) {
            LOGGER.error("event=manifest.too_large broadcast=reload assets={} definitions={}",
                    manifest.assets().size(), manifest.definitions().size());
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!ServerPlayNetworking.canSend(player, ManifestPayload.TYPE)) {
                continue;
            }
            Session session = SESSIONS.get(player.getUUID());
            if (session == null || !session.accepted) {
                continue;
            }
            // Reload broadcast is exempt from the 1/5 s manifest coalescing (per-player queueing
            // only); the new manifest is written before any new delta asset in the same tick.
            retainKnownToManifest(session, manifest);
            if (!sendManifestUnchecked(player, manifest)) {
                continue;
            }
            SCHEDULER.removePlayer(player.getUUID().toString());
            enqueueMissing(player, session, manifest.assets());
            LOGGER.info("[packsync] reload player={} removedDefs={} deltaAssets={} deltaBytes={}",
                    player.getScoreboardName(), removedDefIds.size(),
                    SCHEDULER.pendingAssetCount(player.getUUID().toString()),
                    SCHEDULER.pendingBytes(player.getUUID().toString()));

            if (ServerPlayNetworking.canSend(player, GuiStatePayload.TYPE)) {
                ServerPlayNetworking.send(player,
                        VehicleService.buildStateForPlayer(player, "Definitions reloaded"));
            }
        }
    }

    /** Sends a manifest immediately; callers are responsible for any cooldown. */
    public static boolean sendManifest(ServerPlayer player, ManifestPayload manifest) {
        if (player == null || manifest == null
                || !ServerPlayNetworking.canSend(player, ManifestPayload.TYPE)) {
            return false;
        }
        if (!VehicleService.manifestWithinCap(manifest)) {
            LOGGER.error("event=manifest.too_large player={} assets={} definitions={}",
                    player.getScoreboardName(), manifest.assets().size(), manifest.definitions().size());
            return false;
        }
        return sendManifestUnchecked(player, manifest);
    }

    /** Caller must have checked channel availability and the raw wire cap for this manifest. */
    private static boolean sendManifestUnchecked(ServerPlayer player, ManifestPayload manifest) {
        if (player == null || manifest == null
                || !ServerPlayNetworking.canSend(player, ManifestPayload.TYPE)) {
            return false;
        }
        ServerPlayNetworking.send(player, manifest);
        Session session = SESSIONS.get(player.getUUID());
        if (session != null) {
            session.manifestGate.tryAcquire(System.nanoTime());
            // A newer manifest supersedes any coalesced older one.
            session.pendingManifest = null;
            session.pendingIndex = List.of();
        }
        return true;
    }

    private static boolean sendManifestRateLimited(MinecraftServer server, ServerPlayer player,
                                                   Session session, ManifestPayload manifest) {
        long now = System.nanoTime();
        if (session.manifestGate.remainingNanos(now) == 0L && session.manifestGate.tryAcquire(now)) {
            if (sendManifest(player, manifest)) {
                session.pendingManifest = null;
                session.pendingIndex = List.of();
                enqueueMissing(player, session, manifest.assets());
                return true;
            }
            return false;
        }
        session.pendingManifest = manifest;
        session.pendingIndex = manifest.assets();
        LOGGER.debug("[packsync] manifest queued player={}", player.getScoreboardName());
        return false;
    }

    /** Enqueues not-yet-known assets for a player, deduplicated by SHA-256. */
    public static void enqueueMissingAssets(ServerPlayer player, List<AssetIndexEntry> index) {
        if (player == null || index == null) {
            return;
        }
        Session session = SESSIONS.get(player.getUUID());
        if (session == null) {
            return;
        }
        enqueueMissing(player, session, index);
    }

    /**
     * D13 / asset removal invalidates previously claimed hashes: if the client pruned a blob locally
     * and the pack is later re-added, the server must be allowed to transfer it again.
     */
    private static void retainKnownToManifest(Session session, ManifestPayload manifest) {
        retainKnownToManifest(session.knownHashes, manifest.assets());
    }

    /** Delta filter: drop client-known hashes that the authoritative manifest no longer contains. */
    static void retainKnownToManifest(Set<String> knownHashes, List<AssetIndexEntry> assets) {
        Set<String> current = new HashSet<>();
        for (AssetIndexEntry entry : assets) {
            current.add(entry.sha256());
        }
        knownHashes.retainAll(current);
    }

    private static void enqueueMissing(ServerPlayer player, Session session, List<AssetIndexEntry> index) {
        List<AssetIndexEntry> missing = AssetDiff.computeMissingUnique(index, session.knownHashes);
        SCHEDULER.enqueue(player.getUUID().toString(), missing);
    }

    private static void tick(MinecraftServer server) {
        flushPendingManifests(server);
        AssetTransferScheduler.TickResult result = SCHEDULER.tick();
        if (result.isEmpty()) {
            return;
        }
        for (AssetTransferScheduler.PlayerSend send : result.sends()) {
            UUID playerId;
            try {
                playerId = UUID.fromString(send.playerKey());
            } catch (IllegalArgumentException exception) {
                SCHEDULER.removePlayer(send.playerKey());
                continue;
            }
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            Session session = SESSIONS.get(playerId);
            if (player == null || session == null
                    || !ServerPlayNetworking.canSend(player, AssetDataPayload.TYPE)) {
                SCHEDULER.removePlayer(send.playerKey());
                continue;
            }
            for (AssetIndexEntry entry : send.assets()) {
                PackAssetData data = DefinitionManager.assetBySha256(entry.sha256()).orElse(null);
                if (data == null || data.bytes().length != entry.sizeBytes()) {
                    LOGGER.warn("event=asset.missing player={} sha256={} file={}",
                            player.getScoreboardName(), entry.sha256(), entry.fileName());
                    continue;
                }
                if (!verifyAssetOnce(entry, data.bytes())) {
                    LOGGER.error("event=asset.hash_mismatch player={} sha256={} file={}",
                            player.getScoreboardName(), entry.sha256(), entry.fileName());
                    continue;
                }
                AssetDataPayload payload = new AssetDataPayload(entry.sha256(), entry.kind(),
                        entry.fileName(), data.bytes());
                if (DevHooks.enabled()) {
                    LOGGER.info("[packsync] sizes player={} {}",
                            player.getScoreboardName(),
                            PayloadWireMetrics.measure(AssetDataPayload.CODEC, payload)
                                    .format("asset file=" + entry.fileName()));
                }
                ServerPlayNetworking.send(player, payload);
                session.knownHashes.add(entry.sha256());
                LOGGER.info("[packsync] sent player={} kind={} file={} sha256={} bytes={}",
                        player.getScoreboardName(), entry.kind(), entry.fileName(),
                        entry.sha256(), data.bytes().length);
            }
        }
        LOGGER.info("[packsync] tick players={} assets={} bytes={} (globalCap={}, perPlayerCap={})",
                result.sends().size(), result.totalAssets(), result.totalBytes(),
                AssetTransferScheduler.MAX_BYTES_GLOBAL_PER_TICK,
                AssetTransferScheduler.MAX_BYTES_PER_PLAYER_PER_TICK);
    }

    private static void flushPendingManifests(MinecraftServer server) {
        for (Map.Entry<UUID, Session> entry : SESSIONS.entrySet()) {
            Session session = entry.getValue();
            ManifestPayload pending = session.pendingManifest;
            if (pending == null) {
                continue;
            }
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                session.pendingManifest = null;
                session.pendingIndex = List.of();
                continue;
            }
            long now = System.nanoTime();
            if (session.manifestGate.remainingNanos(now) == 0L
                    && session.manifestGate.tryAcquire(now)) {
                session.pendingManifest = null;
                List<AssetIndexEntry> index = session.pendingIndex;
                session.pendingIndex = List.of();
                if (sendManifest(player, pending)) {
                    enqueueMissing(player, session, index);
                }
            }
        }
    }

    private static boolean verifyAssetOnce(AssetIndexEntry entry, byte[] bytes) {
        if (!VERIFIED_ASSET_HASHES.add(entry.sha256())) {
            return true;
        }
        boolean valid = PackSecurity.sha256Hex(bytes).equals(entry.sha256());
        if (!valid) {
            VERIFIED_ASSET_HASHES.remove(entry.sha256());
        }
        return valid;
    }

    /** Test/diagnostic accessors. */
    public static int sessionCount() {
        return SESSIONS.size();
    }

    public static int queuedAssets(UUID playerId) {
        return SCHEDULER.pendingAssetCount(playerId == null ? "" : playerId.toString());
    }

    public static long queuedBytes(UUID playerId) {
        return SCHEDULER.pendingBytes(playerId == null ? "" : playerId.toString());
    }
}
