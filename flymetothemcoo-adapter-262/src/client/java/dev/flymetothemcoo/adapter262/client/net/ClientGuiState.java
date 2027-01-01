package dev.flymetothemcoo.adapter262.client.net;

import dev.flymetothemcoo.adapter262.client.config.ClientSettings;
import dev.flymetothemcoo.adapter262.client.hiore.HiOreSupport;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ApplyAppearancePayload;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.AssetDataPayload;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.GuiRequestPayload;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.GuiStatePayload;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.ManifestPayload;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.ServerHelloAckPayload;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import dev.flymetothemcoo.core.ResultCode;
import dev.flymetothemcoo.core.VehicleToggle;
import dev.flymetothemcoo.core.appearance.VehicleAppearance;
import java.util.UUID;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ClientGuiState {
    private static final Logger LOGGER = LoggerFactory.getLogger(FlyMeToTheMcoo.MOD_ID + "/gui");
    private static volatile GuiStatePayload latest;
    private static volatile boolean pendingOpen;
    private static volatile int tab;
    private static volatile String search = "";
    private static volatile String lastSelectedDefId;
    private static volatile String lastSelectedInstanceId = "";
    private static final java.util.concurrent.atomic.AtomicInteger GROUND_TUNING_REQUEST_IDS =
            new java.util.concurrent.atomic.AtomicInteger(1);

    private ClientGuiState() {
    }

    public static void register() {
        ClientModelCache.init();
        LegacyV2Discard.register();
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) ->
                client.execute(() -> ClientModelCache.onJoin(client)));
        ClientTickEvents.END_CLIENT_TICK.register(ClientModelCache::tick);
        ClientPlayNetworking.registerGlobalReceiver(ServerHelloAckPayload.TYPE,
                (payload, context) -> context.client().execute(() ->
                        ClientModelCache.acceptAck(context.client(), payload)));
        ClientPlayNetworking.registerGlobalReceiver(GuiStatePayload.TYPE,
                (payload, context) -> context.client().execute(() -> onState(context.client(), payload)));
        ClientPlayNetworking.registerGlobalReceiver(ManifestPayload.TYPE,
                (payload, context) -> context.client().execute(() ->
                        ClientModelCache.accept(context.client(), payload)));
        ClientPlayNetworking.registerGlobalReceiver(AssetDataPayload.TYPE,
                (payload, context) -> context.client().execute(() ->
                        ClientModelCache.acceptAsset(context.client(), payload)));
    }

    public static boolean requestOpen(Minecraft client) {
        if (!HiOreSupport.isAvailable()) {
            HiOreSupport.notifyMissing(client, false);
            return false;
        }
        if (!ClientHandshake.isOperational()) {
            LOGGER.warn("[gui] open ignored: handshake state={} (server has no compatible v4 "
                    + "vehicle channel)", ClientHandshake.state());
            return false;
        }
        pendingOpen = true;
        send(VehicleProtocol.ACTION_OPEN, "", "", "");
        return true;
    }

    public static void send(int action, String defId, String instanceId, String itemId) {
        send(action, defId, instanceId, itemId, "", false);
    }

    public static void setToggle(String instanceId, VehicleToggle toggle, boolean value) {
        if (toggle == null || instanceId == null || instanceId.isBlank()) {
            return;
        }
        send(VehicleProtocol.ACTION_SET_TOGGLE, "", instanceId, "", toggle.name(), value);
    }

    public static void setFavorite(String defId, boolean value) {
        if (defId == null || defId.isBlank()) {
            return;
        }
        send(VehicleProtocol.ACTION_SET_FAVORITE, defId, "", "", "", value);
    }

    /**
     * Sends a ground-tuning draft through the dedicated server-authoritative channel.
     *
     * @return true when the handshake is operational and the payload was handed to Fabric
     */
    public static boolean sendGroundTuning(String instanceId,
                                           dev.flymetothemcoo.core.physics.VehicleTuning tuning) {
        if (instanceId == null || instanceId.isBlank() || tuning == null) {
            return false;
        }
        if (!ClientHandshake.isOperational()
                || !ClientPlayNetworking.canSend(
                dev.flymetothemcoo.adapter262.VehicleNetworking.ApplyGroundTuningPayload.TYPE)) {
            return false;
        }
        int requestId = GROUND_TUNING_REQUEST_IDS.getAndUpdate(value ->
                value >= Integer.MAX_VALUE - 1 ? 1 : value + 1);
        ClientPlayNetworking.send(new dev.flymetothemcoo.adapter262.VehicleNetworking
                .ApplyGroundTuningPayload(instanceId,
                tuning.gearRatio(), tuning.driftBalance(), tuning.brakeBias(),
                tuning.suspension(), tuning.steeringRatio(), tuning.diffSplit(),
                tuning.diffAccel(), tuning.diffCoast(), tuning.presetName(), requestId,
                tuning.advanced()));
        return true;
    }

    /**
     * Sends an appearance draft through the dedicated server-authoritative channel.
     *
     * <p>Step 2's advanced customization screen calls this after editing its local draft; the
     * server normalizes, persists and broadcasts the authoritative result, so the client must not
     * mutate any cached appearance directly.</p>
     *
     * @return true when the handshake is operational and the payload was handed to Fabric
     */
    public static boolean sendApplyAppearance(String instanceId, VehicleAppearance appearance) {
        if (instanceId == null || instanceId.isBlank() || appearance == null) {
            return false;
        }
        if (!ClientHandshake.isOperational() || !ClientPlayNetworking.canSend(
                ApplyAppearancePayload.TYPE)) {
            return false;
        }
        ClientPlayNetworking.send(new ApplyAppearancePayload(instanceId,
                UUID.randomUUID().toString(), appearance));
        return true;
    }

    private static void send(int action, String defId, String instanceId, String itemId,
                             String toggle, boolean value) {
        sendRaw(UUID.randomUUID().toString(), action, defId, instanceId, itemId, toggle, value);
    }

    /**
     * Sends a GUI request with a caller-supplied request id. Used by the dev-only Phase 4A
     * verification autopilot to exercise replay/invalid-request handling.
     */
    static String sendRaw(String requestId, int action, String defId, String instanceId,
                           String itemId) {
        sendRaw(requestId, action, defId, instanceId, itemId, "", false);
        return requestId;
    }

    private static void sendRaw(String requestId, int action, String defId, String instanceId,
                                String itemId, String toggle, boolean value) {
        if (!ClientHandshake.isOperational() || !ClientPlayNetworking.canSend(GuiRequestPayload.TYPE)) {
            return;
        }
        ClientPlayNetworking.send(new GuiRequestPayload(requestId, action,
                defId == null ? "" : defId, instanceId == null ? "" : instanceId,
                itemId == null ? "" : itemId, toggle == null ? "" : toggle, value));
    }

    private static void onState(Minecraft client, GuiStatePayload payload) {
        GuiStatePayload previous = latest;
        latest = payload;
        // A held refuel button yields ~10 state refreshes per second. Keep those expected
        // responses off INFO so neither console floods; only unexpected codes warn.
        ResultCode code = payload.resultCode();
        if (isExpectedRefresh(code)) {
            LOGGER.debug("[gui] req={} result={} key={} msg={}", payload.requestId(),
                    code, payload.messageKey(), payload.message());
        } else {
            LOGGER.warn("[gui] req={} result={} key={} msg={}", payload.requestId(),
                    code, payload.messageKey(), payload.message());
        }
        boolean garageOpen = HiOreSupport.isGarageScreen(client.gui.screen());
        if (garageOpen) {
            pendingOpen = false;
            // Reload broadcasts (empty requestId) often arrive with identical GUI data when no
            // pack changed; skip rebuilding/refreshing the open screen in that no-op case.
            boolean unchangedReload = payload.requestId().isEmpty() && previous != null
                    && sameUiData(previous, payload);
            if (!unchangedReload) {
                // Refresh in place so open modals, selection, search text and the overlay stack live on.
                HiOreSupport.updateGarage(client, payload);
            }
        } else if (pendingOpen) {
            pendingOpen = false;
            HiOreSupport.openGarage(client, latest, tab);
        }
    }

    private static boolean sameUiData(GuiStatePayload first, GuiStatePayload second) {
        return first.experienceLevel() == second.experienceLevel()
                && first.defs().equals(second.defs())
                && first.instances().equals(second.instances())
                && first.favorites().equals(second.favorites());
    }

    /** Routine results caused by normal use (including a held refuel button reaching full). */
    private static boolean isExpectedRefresh(ResultCode code) {
        if (code == null || code.isOk()) {
            return true;
        }
        return switch (code) {
            case FUEL_FULL, MATERIALS_INCOMPLETE, MATERIALS_MISSING, INSUFFICIENT_XP,
                    HEALTH_FULL, RATE_LIMITED, NOT_ACTIVE, ALREADY_ACTIVE -> true;
            default -> false;
        };
    }

    public static GuiStatePayload latest() {
        return latest;
    }

    public static int tab() {
        return tab;
    }

    public static void setTab(int next) {
        tab = next;
    }

    public static String search() {
        return search;
    }

    public static void setSearch(String next) {
        search = next == null ? "" : next;
    }

    /** Last inspected/summoned definition; lazily falls back to the persisted client setting. */
    public static String lastSelectedDefId() {
        String remembered = lastSelectedDefId;
        if (remembered == null) {
            remembered = ClientSettings.get().lastSelectedDefId();
            lastSelectedDefId = remembered == null ? "" : remembered;
        }
        return remembered;
    }

    /** In-memory companion to the persisted definition id (valid for this client session). */
    public static String lastSelectedInstanceId() {
        return lastSelectedInstanceId == null ? "" : lastSelectedInstanceId;
    }

    /**
     * Remembers the current selection in memory for modal/screen refreshes and persists the
     * definition id so closing the garage or restarting the client reopens the same vehicle.
     */
    public static void rememberSelection(String defId, String instanceId) {
        String safeDef = defId == null ? "" : defId;
        lastSelectedInstanceId = instanceId == null ? "" : instanceId;
        if (!safeDef.equals(lastSelectedDefId)) {
            lastSelectedDefId = safeDef;
            ClientSettings.get().setLastSelectedDefId(safeDef);
        }
    }
}