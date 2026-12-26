package dev.flymetothemcoo.adapter262.server;

import dev.flymetothemcoo.adapter262.definition.DefinitionManager;
import dev.flymetothemcoo.adapter262.definition.LoadedPack.PackAssetData;
import dev.flymetothemcoo.adapter262.net.PayloadWireMetrics;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.DefinitionAssetSummary;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.GuiRequestPayload;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.GuiStatePayload;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.ManifestFileRef;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.ManifestPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ApplyAppearancePayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ApplyGroundTuningPayload;
import dev.flymetothemcoo.core.appearance.VehicleAppearance;
import dev.flymetothemcoo.core.net.VehicleViews.DefView;
import dev.flymetothemcoo.core.net.VehicleViews.FuelView;
import dev.flymetothemcoo.core.net.VehicleViews.InstView;
import dev.flymetothemcoo.core.net.VehicleViews.MatView;
import dev.flymetothemcoo.core.net.VehicleViews.StatsView;
import dev.flymetothemcoo.core.net.VehicleViews.ToggleView;
import dev.flymetothemcoo.core.net.VehicleViews.TuningBoundsView;
import dev.flymetothemcoo.core.net.VehicleViews.TuningStockView;
import dev.flymetothemcoo.core.security.VehicleRequestGate;
import dev.flymetothemcoo.adapter262.store.VehicleStore;
import dev.flymetothemcoo.adapter262.store.VehicleStoreManager;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import dev.flymetothemcoo.core.InstanceState;
import dev.flymetothemcoo.core.MaterialRequirement;
import dev.flymetothemcoo.core.PlayerProfile;
import dev.flymetothemcoo.core.ResultCode;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleInstance;
import dev.flymetothemcoo.core.VehicleToggle;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.actuator.DoorConfig;
import dev.flymetothemcoo.core.economy.MaterialReservation;
import dev.flymetothemcoo.core.ia.SoundAssetBinding;
import dev.flymetothemcoo.core.ia.VehicleStat;
import dev.flymetothemcoo.core.pack.AssetIndexEntry;
import dev.flymetothemcoo.core.physics.AirAdvancedAxes;
import dev.flymetothemcoo.core.physics.AirPhysicsSolver;
import dev.flymetothemcoo.core.physics.DriveLayout;
import dev.flymetothemcoo.core.physics.GroundPhysicsConfig;
import dev.flymetothemcoo.core.physics.GroundTuningBounds;
import dev.flymetothemcoo.core.pack.GlobalAssetIndex;
import dev.flymetothemcoo.core.pack.PackAssetRef;
import dev.flymetothemcoo.core.pack.PackSecurity;
import dev.flymetothemcoo.core.physics.VehicleTuning;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Server-authoritative GUI actions, economy, and structured result feedback.
 *
 * <p>Every {@code GuiRequestPayload} passes the token bucket + replay gate before dispatch.
 * Material and fuel operations are all-or-nothing using {@link InventoryEconomy}. No client
 * request can mutate positions, health, fuel, experience, or unlocks directly.</p>
 */
public final class VehicleService {
    private static final Logger LOGGER = LoggerFactory.getLogger(FlyMeToTheMcoo.MOD_ID + "/service");
    private static final double MAX_SUMMON_DISTANCE = 16.0;
    private static final VehicleRequestGate GATE = VehicleRequestGate.production();

    private VehicleService() {
    }

    static VehicleRequestGate requestGate() {
        return GATE;
    }

    public static void register() {
        ServerPlayNetworking.registerGlobalReceiver(GuiRequestPayload.TYPE,
                (payload, context) -> context.server().execute(() ->
                        handle(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(ApplyGroundTuningPayload.TYPE,
                (payload, context) -> context.server().execute(() ->
                        handleApplyGroundTuning(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(ApplyAppearancePayload.TYPE,
                (payload, context) -> context.server().execute(() ->
                        handleApplyAppearance(context.player(), payload)));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            if (handler.player != null) {
                GATE.onDisconnect(handler.player.getUUID());
            }
        });
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            try {
                int changed = sanitizeTuningsAfterReload(server);
                if (changed > 0) {
                    LOGGER.info("event=tuning.startup_sanitized instances={}", changed);
                }
            } catch (VirtualMachineError error) {
                throw error;
            } catch (Throwable failure) {
                LOGGER.error("event=tuning.startup_sanitize_failed action=continue", failure);
            }
        });
        LOGGER.info("Vehicle service registered (GUI request handler, server-authoritative actions, "
                + "token bucket 8/5s, requestId window 256/30s).");
    }

    private static void handle(ServerPlayer player, GuiRequestPayload request) {
        GuiStatePayload state = process(player, request);
        if (ServerPlayNetworking.canSend(player, GuiStatePayload.TYPE)) {
            ServerPlayNetworking.send(player, state);
        }
        MinecraftServer server = player.level().getServer();
        if (state.ok() && request.action() == VehicleProtocol.ACTION_OPEN
                && ServerPlayNetworking.canSend(player, ManifestPayload.TYPE)) {
            ManifestPayload manifest = buildManifest(PackSyncManager.serverCacheKey(server));
            if (PackSyncManager.sendManifest(player, manifest)) {
                PackSyncManager.enqueueMissingAssets(player, manifest.assets());
            }
        }
    }

    /**
     * Applies security checks, executes the action, and returns a structured snapshot.
     */
    public static GuiStatePayload process(ServerPlayer player, GuiRequestPayload request) {
        ResultCode gate = GATE.checkGuiRequest(player.getUUID(), request.requestId(),
                request.action());
        if (!gate.isOk()) {
            return buildState(player, request.requestId(), gate, defaultMessage(gate));
        }
        ActionResult result;
        try {
            result = dispatch(player, request);
        } catch (RuntimeException exception) {
            LOGGER.error("event=gui.action_failed player={} action={}",
                    player.getScoreboardName(), request.action(), exception);
            result = ActionResult.failure(ResultCode.INVALID_REQUEST);
        }
        return buildState(player, request.requestId(), result.code(), result.message());
    }

    /**
     * Handles the dedicated {@code v4/apply_ground_tuning} channel (Phase 7B Slice 2).
     *
     * <p>The dedicated token bucket and replay window are independent of driving input. A
     * malformed or non-finite frame is rejected before constructing {@link VehicleTuning}, then the
     * Slice 1 server-authoritative {@link #applyGroundTuning} path re-validates ownership, timing,
     * bounds and drivetrain. The refreshed GUI snapshot always mirrors the actual server state.</p>
     */
    public static void handleApplyGroundTuning(ServerPlayer player,
                                               ApplyGroundTuningPayload payload) {
        if (player == null || payload == null) {
            return;
        }
        String requestId = Integer.toString(payload.requestId());
        ResultCode gate = GATE.checkGroundTuningRequest(player.getUUID(), payload.requestId());
        GuiStatePayload state;
        if (!gate.isOk()) {
            state = buildState(player, requestId, gate, defaultMessage(gate));
        } else {
            ResultCode code;
            String messageKey;
            String message;
            try {
                if (!payload.hasValidAxes()) {
                    code = ResultCode.INVALID_REQUEST;
                    messageKey = "flymetothemcoo.gui.tuning.error.invalid";
                    message = "调教数值无效";
                } else {
                    VehicleTuning tuning = payload.toTuning();
                    TuningApplyResult result = applyGroundTuning(player, payload.instanceId(),
                            tuning);
                    if (result.ok()) {
                        LOGGER.info("event=tuning.applied player={} instance={} changed={}",
                                player.getScoreboardName(), payload.instanceId(),
                                result.changed());
                    }
                    code = result.code();
                    messageKey = tuningMessageKey(result);
                    message = tuningMessage(result);
                }
            } catch (RuntimeException exception) {
                LOGGER.warn("event=tuning.apply_failed player={} error={}",
                        player.getScoreboardName(), exception.toString());
                code = ResultCode.INVALID_REQUEST;
                messageKey = "flymetothemcoo.gui.tuning.error.invalid";
                message = "调教数值无效";
            }
            state = buildState(player, requestId, code, messageKey, message);
        }
        if (ServerPlayNetworking.canSend(player, GuiStatePayload.TYPE)) {
            ServerPlayNetworking.send(player, state);
        }
    }

    /**
     * Handles the dedicated {@code v4/apply_appearance} channel (Phase 7A).
     *
     * <p>Recoloring is free: no materials or experience are consumed. The server validates the
     * owner, request replay/rate budget, resolves the current definition, normalizes the draft via
     * {@link VehicleAppearance#sanitize} (GROUND never keeps smoke) and persists it. An online
     * runtime shares the same {@link VehicleInstance}, so it picks the value up immediately; every
     * tracking modded client gets a fresh {@code ProxyAppearancePayload}. The requester always
     * receives a refreshed authoritative {@code GuiStatePayload}.</p>
     */
    public static void handleApplyAppearance(ServerPlayer player, ApplyAppearancePayload payload) {
        if (player == null || payload == null) {
            return;
        }
        String requestId = payload.requestId().isBlank() ? "appearance" : payload.requestId();
        ResultCode gate = GATE.checkGuiRequest(player.getUUID(), "appearance:" + requestId, -1);
        GuiStatePayload state;
        if (!gate.isOk()) {
            state = buildState(player, requestId, gate, defaultMessage(gate));
        } else {
            ResultCode code = ResultCode.OK;
            String messageKey = "flymetothemcoo.gui.appearance.applied";
            String message = "外观已应用";
            try {
                VehicleStore store = store(player);
                InstanceLookup lookup = lookup(store, player.getUUID(), payload.instanceId());
                if (lookup.failureCode() != null) {
                    code = lookup.failureCode();
                    messageKey = code.messageKey();
                    message = defaultMessage(code);
                } else {
                    VehicleDefinition definition = definition(lookup.instance().definitionId());
                    AppearanceApplyResult result = applyAppearanceToStore(store, definition,
                            player.getUUID(), payload.instanceId(), payload.appearance());
                    code = result.code();
                    if (result.ok()) {
                        VehicleRuntime runtime = findRuntime(player.level().getServer(),
                                lookup.instance().instanceId());
                        if (runtime != null) {
                            VehicleRuntimeTransport.broadcastAppearance(runtime);
                        }
                        VehicleAppearance applied = result.applied();
                        LOGGER.info("event=appearance.applied player={} instance={} ambient={} "
                                        + "smoke={} primary={} accent={}",
                                player.getScoreboardName(), lookup.instance().instanceId(),
                                applied.ambientEnabled(), applied.smokeEnabled(),
                                applied.primaryLightRgb(), applied.accentLightRgb());
                    } else {
                        messageKey = code.messageKey();
                        message = defaultMessage(code);
                    }
                }
            } catch (RuntimeException exception) {
                LOGGER.warn("event=appearance.apply_failed player={} error={}",
                        player.getScoreboardName(), exception.toString());
                code = ResultCode.INVALID_REQUEST;
                messageKey = code.messageKey();
                message = defaultMessage(code);
            }
            state = buildState(player, requestId, code, messageKey, message);
        }
        if (ServerPlayNetworking.canSend(player, GuiStatePayload.TYPE)) {
            ServerPlayNetworking.send(player, state);
        }
    }

    /**
     * Store-level appearance application shared with regression tests.
     *
     * <p>Performs the owner lookup, definition capability sanitize and sparse persistence without
     * touching any live player object, so the authority contract is testable in isolation.</p>
     */
    static AppearanceApplyResult applyAppearanceToStore(VehicleStore store,
                                                        VehicleDefinition definition,
                                                        UUID playerId, String instanceId,
                                                        VehicleAppearance appearance) {
        if (playerId == null || appearance == null) {
            return AppearanceApplyResult.failure(ResultCode.INVALID_REQUEST);
        }
        InstanceLookup lookup = lookup(store, playerId, instanceId);
        if (lookup.failureCode() != null) {
            return AppearanceApplyResult.failure(lookup.failureCode());
        }
        if (definition == null) {
            return AppearanceApplyResult.failure(ResultCode.UNKNOWN_DEFINITION);
        }
        VehicleAppearance applied = appearance.sanitize(definition.type());
        lookup.instance().setAppearance(applied);
        if (store != null) {
            store.setDirty();
        }
        return new AppearanceApplyResult(ResultCode.OK, applied);
    }

    /** Result of one server-authoritative appearance apply. */
    record AppearanceApplyResult(ResultCode code, VehicleAppearance applied) {
        static AppearanceApplyResult failure(ResultCode code) {
            return new AppearanceApplyResult(code, VehicleAppearance.DEFAULT);
        }

        boolean ok() {
            return code == ResultCode.OK;
        }
    }

    private static String tuningMessageKey(TuningApplyResult result) {
        if (result.ok()) {
            return "flymetothemcoo.gui.tuning.applied";
        }
        return switch (result.detail()) {
            case "airborne" -> "flymetothemcoo.gui.tuning.error.airborne";
            case "moving" -> "flymetothemcoo.gui.tuning.error.moving";
            case "not_tunable", "not_ground" -> "flymetothemcoo.gui.tuning.error.air";
            case "runtime_missing", "invalid_state" ->
                    "flymetothemcoo.gui.tuning.error.unavailable";
            default -> result.code().messageKey();
        };
    }

    private static String tuningMessage(TuningApplyResult result) {
        if (result.ok()) {
            return "调教已应用";
        }
        return switch (result.detail()) {
            case "airborne" -> "载具必须落地后才能应用调教";
            case "moving" -> "载具必须停稳后才能应用调教";
            case "not_tunable", "not_ground" -> "该载具不支持性能调教";
            case "runtime_missing", "invalid_state" -> "当前载具状态不可调教";
            default -> defaultMessage(result.code());
        };
    }

    private static ActionResult dispatch(ServerPlayer player, GuiRequestPayload request) {
        if (!isSupportedAction(request.action())) {
            return ActionResult.failure(ResultCode.INVALID_REQUEST);
        }
        return switch (request.action()) {
            case VehicleProtocol.ACTION_OPEN -> ActionResult.success("已打开机库");
            case VehicleProtocol.ACTION_RESEARCH -> research(player, request.defId());
            case VehicleProtocol.ACTION_SUBMIT_MATERIALS -> submit(player, request.defId());
            case VehicleProtocol.ACTION_CRAFT -> craft(player, request.defId());
            case VehicleProtocol.ACTION_REPAIR -> repair(player, request.instanceId());
            case VehicleProtocol.ACTION_SUMMON -> summon(player, request.instanceId());
            case VehicleProtocol.ACTION_SET_TOGGLE -> setToggle(player, request);
            case VehicleProtocol.ACTION_SET_FAVORITE -> setFavorite(player, request);
            case VehicleProtocol.ACTION_STORE -> store(player, request.instanceId());
            case VehicleProtocol.ACTION_REFUEL -> refuel(player, request.instanceId());
            default -> ActionResult.failure(ResultCode.INVALID_REQUEST);
        };
    }

    private static ActionResult research(ServerPlayer player, String defId) {
        VehicleDefinition definition = definition(defId);
        VehicleStore store = store(player);
        if (definition == null) {
            return ActionResult.failure(ResultCode.UNKNOWN_DEFINITION);
        }
        if (store == null) {
            return ActionResult.failure(ResultCode.INVALID_REQUEST);
        }
        PlayerProfile profile = store.profile(player.getUUID());
        if (profile.isUnlocked(defId)) {
            return ActionResult.success("已解锁 " + definition.displayName());
        }
        int levels = Math.max(0, definition.researchLevels());
        if (player.experienceLevel < levels) {
            return ActionResult.failure(ResultCode.INSUFFICIENT_XP);
        }
        if (levels > 0) {
            player.giveExperienceLevels(-levels);
        }
        profile.unlock(defId);
        store.setDirty();
        LOGGER.info("event=economy.research player={} def={} levels={}",
                player.getScoreboardName(), defId, levels);
        return ActionResult.success("已解锁 " + definition.displayName());
    }

    private static ActionResult submit(ServerPlayer player, String defId) {
        VehicleDefinition definition = definition(defId);
        VehicleStore store = store(player);
        if (definition == null) {
            return ActionResult.failure(ResultCode.UNKNOWN_DEFINITION);
        }
        if (store == null) {
            return ActionResult.failure(ResultCode.INVALID_REQUEST);
        }
        PlayerProfile profile = store.profile(player.getUUID());
        if (!profile.isUnlocked(defId)) {
            return ActionResult.failure(ResultCode.LOCKED);
        }
        if (isCraftSubmitted(profile, definition)) {
            return ActionResult.success("制造材料已提交");
        }
        if (store.ownedCount(player.getUUID(), defId) >= definition.maxOwned()) {
            return ActionResult.failure(ResultCode.MAX_OWNED);
        }
        List<MaterialRequirement> remaining = remainingCraft(profile, definition);
        InventoryEconomy.Reservation reservation = InventoryEconomy.reserve(player, remaining);
        MaterialReservation.Plan plan = reservation.plan();
        if (!plan.allSatisfied()) {
            return ActionResult.failure(ResultCode.MATERIALS_MISSING);
        }
        if (!InventoryEconomy.applyDeduction(player, reservation.slots(), plan.deductPerSlot())) {
            return ActionResult.failure(ResultCode.INVALID_REQUEST);
        }
        for (MaterialRequirement requirement : definition.craftMaterials()) {
            profile.setSubmitted(defId, requirement.item(), requirement.count());
        }
        store.setDirty();
        LOGGER.info("event=economy.submit player={} def={} items={}",
                player.getScoreboardName(), defId, plan.totalDeducted());
        return ActionResult.success("已提交 " + plan.totalDeducted() + " 件制造材料");
    }

    private static ActionResult craft(ServerPlayer player, String defId) {
        VehicleDefinition definition = definition(defId);
        VehicleStore store = store(player);
        if (definition == null) {
            return ActionResult.failure(ResultCode.UNKNOWN_DEFINITION);
        }
        if (store == null) {
            return ActionResult.failure(ResultCode.INVALID_REQUEST);
        }
        PlayerProfile profile = store.profile(player.getUUID());
        if (!profile.isUnlocked(defId)) {
            return ActionResult.failure(ResultCode.LOCKED);
        }
        if (!isCraftSubmitted(profile, definition)) {
            return ActionResult.failure(ResultCode.MATERIALS_INCOMPLETE);
        }
        if (store.ownedCount(player.getUUID(), defId) >= definition.maxOwned()) {
            return ActionResult.failure(ResultCode.MAX_OWNED);
        }
        ServerLevel level = player.level();
        Vec3 position = player.position();
        float initialFuel = definition.fuelEnabled() ? definition.fuelCapacity() : 0f;
        VehicleInstance instance = VehicleInstance.create(defId, player.getUUID(),
                definition.maxHealth(), initialFuel, level.dimension().identifier().toString(),
                position.x, position.y, position.z, definition.actuators());
        instance.setState(InstanceState.STORED);
        store.put(instance);
        profile.clearCraftSlot(defId);
        store.setDirty();
        LOGGER.info("event=economy.craft player={} def={} instance={}",
                player.getScoreboardName(), defId, instance.instanceId());
        return ActionResult.success("已制造 " + definition.displayName());
    }

    private static ActionResult repair(ServerPlayer player, String instanceId) {
        VehicleStore store = store(player);
        InstanceLookup lookup = lookup(store, player.getUUID(), instanceId);
        if (lookup.failureCode() != null) {
            return ActionResult.failure(lookup.failureCode());
        }
        VehicleInstance instance = lookup.instance();
        VehicleDefinition definition = definition(instance.definitionId());
        if (definition == null) {
            return ActionResult.failure(ResultCode.UNKNOWN_DEFINITION);
        }
        if (InventoryEconomy.repairPrecheck(instance.health(), definition.maxHealth())
                != ResultCode.OK) {
            return ActionResult.failure(ResultCode.HEALTH_FULL);
        }
        InventoryEconomy.Reservation reservation =
                InventoryEconomy.reserve(player, definition.repairMaterials());
        MaterialReservation.Plan plan = reservation.plan();
        if (!plan.allSatisfied()) {
            return ActionResult.failure(ResultCode.MATERIALS_MISSING);
        }
        if (!InventoryEconomy.applyDeduction(player, reservation.slots(), plan.deductPerSlot())) {
            return ActionResult.failure(ResultCode.INVALID_REQUEST);
        }
        float nextHealth = Math.min(definition.maxHealth(),
                instance.health() + definition.repairHealthPerBatch());
        instance.setHealth(nextHealth);
        instance.stats().addRepairMaterialsUsed(plan.totalDeducted());
        instance.stats().incrementRepairCount();
        instance.touch(System.currentTimeMillis());
        applyHealthToRuntime(player.level().getServer(), instance.instanceId(), nextHealth);
        store.put(instance);
        store.setDirty();
        LOGGER.info("event=economy.repair player={} instance={} health={} items={}",
                player.getScoreboardName(), instance.instanceId(), nextHealth, plan.totalDeducted());
        return ActionResult.success("已修复 " + definition.displayName() + " 至 "
                + Math.round(nextHealth) + "/" + Math.round(definition.maxHealth()));
    }

    private static ActionResult refuel(ServerPlayer player, String instanceId) {
        VehicleStore store = store(player);
        InstanceLookup lookup = lookup(store, player.getUUID(), instanceId);
        if (lookup.failureCode() != null) {
            return ActionResult.failure(lookup.failureCode());
        }
        VehicleInstance instance = lookup.instance();
        VehicleDefinition definition = definition(instance.definitionId());
        if (definition == null) {
            return ActionResult.failure(ResultCode.UNKNOWN_DEFINITION);
        }
        ResultCode precheck = InventoryEconomy.refuelPrecheck(definition.fuelEnabled(),
                instance.fuel(), definition.fuelCapacity());
        if (precheck != ResultCode.OK) {
            return ActionResult.failure(precheck);
        }
        InventoryEconomy.FuelSelection selection = InventoryEconomy.findFuel(player, definition);
        if (selection.result() != ResultCode.OK) {
            return ActionResult.failure(selection.result());
        }
        if (!InventoryEconomy.applyDeduction(player, selection.slots(),
                selection.deductPerSlot())) {
            return ActionResult.failure(ResultCode.INVALID_REQUEST);
        }
        VehicleRuntime runtime = findRuntime(player.level().getServer(), instance.instanceId());
        float current = runtime != null ? runtime.snapshot().fuel() : instance.fuel();
        float next = Math.min(definition.fuelCapacity(), current + selection.gain());
        instance.setFuel(next);
        if (runtime != null) {
            runtime.setFuel(next);
        }
        instance.stats().incrementRefuelCount();
        instance.touch(System.currentTimeMillis());
        store.put(instance);
        store.setDirty();
        // A held refuel button succeeds ~10 times per second until full; keep it off INFO so the
        // server console never floods. One-shot economy actions stay at INFO.
        LOGGER.debug("event=economy.refuel player={} instance={} item={} count={} gain={} fuel={}",
                player.getScoreboardName(), instance.instanceId(), selection.itemId(),
                selection.quantity(), selection.gain(), next);
        return ActionResult.success("已加注 +" + Math.round(selection.gain())
                + " 燃料（" + selection.itemId() + "）");
    }

    private static ActionResult summon(ServerPlayer player, String instanceId) {
        VehicleStore store = store(player);
        InstanceLookup lookup = lookup(store, player.getUUID(), instanceId);
        if (lookup.failureCode() != null) {
            return ActionResult.failure(lookup.failureCode());
        }
        VehicleInstance instance = lookup.instance();
        VehicleDefinition definition = definition(instance.definitionId());
        String currentDimension = player.level().dimension().identifier().toString();
        ResultCode precheck = summonPrecheck(instance, definition, player.onGround(), currentDimension);
        if (!precheck.isOk()) {
            if (precheck == ResultCode.DIMENSION_NOT_ALLOWED) {
                LOGGER.info("event=economy.summon_denied reason=dimension_not_allowed player={} def={} dimension={}",
                        player.getScoreboardName(), instance.definitionId(), currentDimension);
            }
            return ActionResult.failure(precheck);
        }
        ServerLevel level = player.level();
        Entity proxy = null;
        Vec3 accepted = null;
        for (Vec3 candidate : ProxyEntityController.summonCandidates(player, definition)) {
            if (player.position().distanceTo(candidate) > MAX_SUMMON_DISTANCE) {
                continue;
            }
            if (!hasSpace(level, definition, candidate)) {
                continue;
            }
            proxy = ProxyEntityController.spawnForInstance(player, instance, definition, candidate);
            if (proxy != null) {
                accepted = candidate;
                break;
            }
        }
        if (proxy == null || accepted == null) {
            return ActionResult.failure(ResultCode.NO_SPACE);
        }
        instance.stats().incrementSummonCount();
        instance.touch(System.currentTimeMillis());
        store.put(instance);
        store.setDirty();
        LOGGER.info("event=economy.summon player={} instance={} def={} proxy={}",
                player.getScoreboardName(), instance.instanceId(), definition.id(), proxy.getId());
        return ActionResult.success("已召唤 " + definition.displayName());
    }

    private static ActionResult store(ServerPlayer player, String instanceId) {
        VehicleStore store = store(player);
        InstanceLookup lookup = lookup(store, player.getUUID(), instanceId);
        if (lookup.failureCode() != null) {
            return ActionResult.failure(lookup.failureCode());
        }
        VehicleInstance instance = lookup.instance();
        if (instance.state() != InstanceState.ACTIVE
                && instance.state() != InstanceState.ACTIVE_DISABLED) {
            return ActionResult.failure(ResultCode.NOT_ACTIVE);
        }
        MinecraftServer server = player.level().getServer();
        for (Entity proxy : VehicleRuntimeRegistry.findAllProxiesByInstance(server,
                instance.instanceId())) {
            if (player.getVehicle() == proxy) {
                player.stopRiding();
            }
            proxy.ejectPassengers();
        }
        // storeVehicle removes every duplicate proxy in every dimension and persists STORED.
        VehicleRuntimeRegistry.storeVehicle(player.level(), instance);
        store.setDirty();
        LOGGER.info("event=economy.store player={} instance={} def={}",
                player.getScoreboardName(), instance.instanceId(), instance.definitionId());
        return ActionResult.success("已收纳 " + instance.definitionId());
    }

    private static ActionResult setToggle(ServerPlayer player, GuiRequestPayload request) {
        VehicleStore store = store(player);
        InstanceLookup lookup = lookup(store, player.getUUID(), request.instanceId());
        if (lookup.failureCode() != null) {
            return ActionResult.failure(lookup.failureCode());
        }
        VehicleInstance instance = lookup.instance();
        VehicleDefinition definition = definition(instance.definitionId());
        if (definition == null) {
            return ActionResult.failure(ResultCode.UNKNOWN_DEFINITION);
        }
        VehicleToggle toggle = VehicleToggle.byName(request.toggle());
        if (toggle == null || !isToggleAllowed(definition, toggle)) {
            return ActionResult.failure(ResultCode.INVALID_REQUEST);
        }
        instance.toggles().set(toggle, request.value());
        instance.applyToggleCapabilities(definition);
        store.put(instance);
        store.setDirty();
        VehicleRuntime runtime = findRuntime(player.level().getServer(), instance.instanceId());
        if (runtime != null) {
            runtime.markDirty();
            VehicleRuntimeRegistry.broadcastConfig(runtime);
        }
        return ActionResult.success("开关 " + toggle.name() + "=" + request.value());
    }

    private static ActionResult setFavorite(ServerPlayer player, GuiRequestPayload request) {
        VehicleDefinition definition = definition(request.defId());
        ResultCode result = setFavorite(store(player), player.getUUID(), definition, request.value());
        if (!result.isOk()) {
            return ActionResult.failure(result);
        }
        return ActionResult.success((request.value() ? "已收藏 " : "已取消收藏 ")
                + definition.id());
    }

    /** Store-side favorite toggle, testable without a live {@link ServerPlayer}. */
    static ResultCode setFavorite(VehicleStore store, UUID playerId, VehicleDefinition definition,
                                  boolean value) {
        if (store == null || definition == null) {
            return ResultCode.UNKNOWN_DEFINITION;
        }
        PlayerProfile profile = store.profile(playerId);
        profile.setFavorite(definition.id(), value);
        store.setDirty();
        return ResultCode.OK;
    }

    /** Pure summon preconditions, preserving the original check order. */
    static ResultCode summonPrecheck(VehicleInstance instance, VehicleDefinition definition,
                                     boolean onGround, String dimension) {
        if (instance.state() != InstanceState.STORED) {
            return ResultCode.ALREADY_ACTIVE;
        }
        if (definition == null) {
            return ResultCode.UNKNOWN_DEFINITION;
        }
        if (!definition.isDimensionAllowed(dimension)) {
            return ResultCode.DIMENSION_NOT_ALLOWED;
        }
        if (!onGround) {
            return ResultCode.AIRBORNE;
        }
        return ResultCode.OK;
    }

    /**
     * Server-authoritative ground tuning application entry point (Phase 7B Slice 1).
     *
     * <p>Slice 2 network handlers, admin commands and future add-on APIs call this method. It
     * validates ownership, definition capabilities, the parked/grounded timing gate and the
     * {@code [-1, 1]} axis validity, independently re-clamps to the pack's authored bounds, persists
     * the change, and immediately refreshes the live runtime plus its ground config payload.</p>
     *
     * @return a structured result; {@link TuningApplyResult#ok()} is false on rejection
     */
    public static TuningApplyResult applyGroundTuning(ServerPlayer player, String instanceId,
                                                      VehicleTuning tuning) {
        if (player == null) {
            return TuningApplyResult.failure(ResultCode.INVALID_REQUEST, "player_missing");
        }
        VehicleStore store = store(player);
        if (store == null) {
            return TuningApplyResult.failure(ResultCode.INVALID_REQUEST, "store_missing");
        }
        MinecraftServer server = player.level().getServer();
        VehicleInstance instance = instance(store, instanceId);
        VehicleDefinition definition = instance == null ? null : definition(instance.definitionId());
        VehicleRuntime runtime = instance == null || server == null
                ? null : findRuntime(server, instance.instanceId());
        TuningApplyResult result = applyGroundTuningToStore(store, definition, player.getUUID(),
                instanceId, tuning, runtime != null, runtime != null && runtime.solver().onGround(),
                runtime != null ? runtime.solver().speedMetersPerSecond() : 0.0);
        if (result.ok() && runtime != null) {
            runtime.refreshEffectivePhysics(definition, result.applied());
            VehicleRuntimeRegistry.broadcastConfig(runtime);
        }
        return result;
    }

    /**
     * Store-level tuning application without any live-player dependency, shared with the
     * regression tests. The caller supplies the resolved definition and the runtime timing probe.
     */
    static TuningApplyResult applyGroundTuningToStore(VehicleStore store,
                                                      VehicleDefinition definition, UUID playerId,
                                                      String instanceId, VehicleTuning tuning,
                                                      boolean runtimePresent, boolean onGround,
                                                      double speedMps) {
        if (playerId == null) {
            return TuningApplyResult.failure(ResultCode.INVALID_REQUEST, "player_missing");
        }
        InstanceLookup lookup = lookup(store, playerId, instanceId);
        if (lookup.failureCode() != null) {
            return TuningApplyResult.failure(lookup.failureCode(), "lookup");
        }
        VehicleInstance instance = lookup.instance();
        if (definition == null) {
            return TuningApplyResult.failure(ResultCode.UNKNOWN_DEFINITION, "definition_missing");
        }
        if (tuning == null || !tuning.hasValidAxes()) {
            return TuningApplyResult.failure(ResultCode.INVALID_REQUEST, "invalid_tuning");
        }
        VehicleTuning applied;
        if (definition.isGround() && definition.groundPhysics() != null) {
            applied = tuning.clampTo(definition.groundPhysics().tuningBounds(),
                    definition.groundPhysics().drivetrain());
        } else if (definition.type() == VehicleType.AIR) {
            // Phase 7C / API 1.13: the same channel serves air tuning; differential axes are always
            // zeroed because no air profile declares a drivetrain. Fixed-wing airplanes keep
            // advanced slots 0..11 for their twelve aero axes, while every other air profile zeroes
            // all advanced slots so a ground preset can never leak into a rotor/spaceship model.
            GroundTuningBounds bounds = definition.airTuningBounds();
            String profile = AirPhysicsSolver.normalizeFlightProfile(definition.flightProfile());
            if (VehicleDefinition.FLIGHT_PROFILE_AIRPLANE.equals(profile)) {
                VehicleTuning base = tuning.clampTo(bounds, null);
                applied = new VehicleTuning(base.gearRatio(), base.driftBalance(), base.brakeBias(),
                        base.suspension(), base.steeringRatio(), 0f, 0f, 0f, base.presetName(),
                        AirAdvancedAxes.fromGroundAxes(tuning.advanced()).toGroundAxes());
            } else {
                applied = tuning.withoutAdvanced().clampTo(bounds, null);
            }
        } else {
            return TuningApplyResult.failure(ResultCode.INVALID_REQUEST, "not_tunable");
        }
        String rejection = groundTuningTimingRejection(instance.state(), runtimePresent, onGround,
                speedMps);
        if (rejection != null) {
            ResultCode code = "airborne".equals(rejection)
                    ? ResultCode.AIRBORNE : ResultCode.INVALID_REQUEST;
            return TuningApplyResult.failure(code, rejection);
        }
        boolean changed = instance.setTuning(applied);
        if (changed) {
            store.put(instance);
        }
        return TuningApplyResult.success(applied, changed);
    }

    /**
     * Pure timing gate: {@code STORED} may always be tuned; an active runtime must be grounded and
     * almost stopped so the effective physics never change mid-air or at speed.
     *
     * @return {@code null} when the application is allowed, otherwise a stable detail token
     */
    static String groundTuningTimingRejection(InstanceState state, boolean runtimePresent,
                                              boolean onGround, double speedMps) {
        if (state == null) {
            return "invalid_state";
        }
        if (state == InstanceState.STORED) {
            return null;
        }
        if (state != InstanceState.ACTIVE && state != InstanceState.ACTIVE_DISABLED) {
            return "invalid_state";
        }
        if (!runtimePresent) {
            return "runtime_missing";
        }
        if (!onGround) {
            return "airborne";
        }
        if (!Double.isFinite(speedMps) || speedMps > 0.5) {
            return "moving";
        }
        return null;
    }

    /**
     * Re-applies every persisted tuning after a pack hot reload (or server start): definitions may
     * have tightened {@code tuning_bounds}, removed a drivetrain, or turned a vehicle non-ground.
     * Changed instances are persisted, and every live runtime refreshes its effective physics and
     * re-broadcasts the ground config. Removed definitions are already handled by D13 cleanup.
     *
     * @return number of instances whose tuning changed
     */
    public static int sanitizeTuningsAfterReload(MinecraftServer server) {
        if (server == null) {
            return 0;
        }
        VehicleStore store = VehicleStoreManager.get(server);
        if (store == null) {
            return 0;
        }
        int changedCount = 0;
        for (VehicleInstance instance : store.instances()) {
            VehicleDefinition definition = DefinitionManager.current()
                    .get(instance.definitionId()).orElse(null);
            if (definition == null) {
                // D13 cleanup already removed instances of deleted definitions; never crash here.
                continue;
            }
            if (instance.sanitizeTuning(definition)) {
                store.put(instance);
                changedCount++;
                LOGGER.info("event=tuning.reload_clamped instance={} def={}",
                        instance.instanceId(), instance.definitionId());
            }
            VehicleRuntime runtime = findRuntime(server, instance.instanceId());
            if (runtime != null) {
                runtime.refreshEffectivePhysics(definition, instance.tuning());
                VehicleRuntimeRegistry.broadcastConfig(runtime);
            }
        }
        if (changedCount > 0) {
            store.setDirty();
        }
        return changedCount;
    }

    static boolean isSupportedAction(int action) {
        return VehicleProtocol.isValidAction(action);
    }

    static boolean isToggleAllowed(VehicleDefinition definition, VehicleToggle toggle) {
        return switch (toggle) {
            case AFTERBURNER -> definition.afterburner().enabled();
            case FLIGHT_SIMULATOR -> !definition.isGround()
                    && definition.flightSimulator().supported();
            case LOW_FUEL_ALERT, LOW_HEALTH_ALERT -> true;
        };
    }

    private static boolean hasSpace(ServerLevel level, VehicleDefinition definition, Vec3 target) {
        double width = Math.max(0.1f, definition.hitbox().width());
        double height = Math.max(0.1f, definition.hitbox().height());
        AABB box = new AABB(target.x - width / 2.0, target.y, target.z - width / 2.0,
                target.x + width / 2.0, target.y + height, target.z + width / 2.0)
                .deflate(1.0e-4);
        return level.noBlockCollision(null, box);
    }

    private static GuiStatePayload buildState(ServerPlayer player, String requestId,
                                              ResultCode resultCode, String message) {
        return buildState(player, requestId, resultCode, resultCode.messageKey(), message);
    }

    private static GuiStatePayload buildState(ServerPlayer player, String requestId,
                                              ResultCode resultCode, String messageKey,
                                              String message) {
        VehicleStore store = store(player);
        List<DefView> defs = new ArrayList<>();
        List<InstView> instances = new ArrayList<>();
        List<String> favorites = List.of();
        int experienceLevel = player.experienceLevel;
        if (store != null) {
            PlayerProfile profile = store.profile(player.getUUID());
            favorites = new ArrayList<>(profile.favorites());
            for (VehicleDefinition definition : DefinitionManager.current().all().values()) {
                boolean unlocked = profile.isUnlocked(definition.id());
                boolean submitted = isCraftSubmitted(profile, definition);
                List<MatView> craftPreview = craftPreview(player, profile, definition);
                MaterialReservation.Plan repairPlan = InventoryEconomy.reserve(player,
                        definition.repairMaterials()).plan();
                List<MatView> repairPreview = new ArrayList<>();
                for (MaterialReservation.RequirementAvailability availability
                        : repairPlan.requirements()) {
                    repairPreview.add(new MatView(availability.itemOrTag(),
                            availability.required(), availability.available(), 0));
                }
                List<FuelView> fuels = InventoryEconomy.fuelPreviews(player, definition);
                int owned = store.ownedCount(player.getUUID(), definition.id());
                boolean craftable = unlocked && submitted && owned < definition.maxOwned();
                float maxSpeed = definition.iaProperties().get(VehicleStat.ENGINE_SPEED)
                        * AirPhysicsSolver.ENGINE_SPEED_TO_MAX_SPEED;
                int maxAltitude = (int) Math.round(definition.maxAltitudeY());
                boolean hasAfterburner = definition.afterburner() != null
                        && definition.afterburner().enabled();
                String description = definition.performanceSummary().getOrDefault(
                        VehicleDefinition.DESCRIPTION_KEY_SUMMARY, definition.description());
                String nameKey = definition.performanceSummary().getOrDefault(
                        VehicleDefinition.NAME_KEY_SUMMARY, "");
                defs.add(new DefView(definition.id(), definition.displayName(), nameKey,
                        definition.type().name(), definition.researchLevels(), unlocked, submitted,
                        craftPreview, repairPreview, fuels, craftable, description,
                        maxSpeed, maxAltitude, definition.maxHealth(), definition.maxOwned(),
                        hasAfterburner, definition.fuelCapacity(),
                        tuningBoundsView(definition), definition.flightProfile(),
                        tuningStockView(definition), definition.tuningPresets(),
                        definition.appearancePresets()));
            }
            for (VehicleInstance instance : store.ownedBy(player.getUUID())) {
                VehicleDefinition definition = DefinitionManager.current()
                        .get(instance.definitionId()).orElse(null);
                if (instance.applyToggleCapabilities(definition)) {
                    store.put(instance);
                }
                if (instance.sanitizeAppearance(definition == null ? null : definition.type())) {
                    store.put(instance);
                }
                String name = definition == null ? instance.definitionId() : definition.displayName();
                String nameKey = definition == null ? "" : definition.performanceSummary()
                        .getOrDefault(VehicleDefinition.NAME_KEY_SUMMARY, "");
                float maxHealth = definition == null ? 100f : definition.maxHealth();
                float maxFuel = definition == null ? 100f : definition.fuelCapacity();
                ToggleView toggles = new ToggleView(instance.toggles().afterburner(),
                        instance.toggles().flightSimulator(), instance.toggles().lowFuelAlert(),
                        instance.toggles().lowHealthAlert());
                StatsView stats = new StatsView(instance.stats().distanceTraveled(),
                        instance.stats().fuelConsumed(), instance.stats().repairMaterialsUsed(),
                        instance.stats().refuelCount(), instance.stats().summonCount(),
                        instance.stats().repairCount());
                instances.add(new InstView(instance.instanceId().toString(), instance.definitionId(),
                        name, nameKey, instance.health(), maxHealth, instance.fuel(), maxFuel,
                        instance.state().name(), toggles, stats, instance.lastUsedAt(),
                        instance.tuning(), instance.appearance()));
            }
        }
        return new GuiStatePayload(requestId, experienceLevel, resultCode,
                messageKey, message, defs, instances, favorites);
    }

    /** Projects a definition's authored tuning bounds and stock drivetrain for the GUI. */
    private static TuningBoundsView tuningBoundsView(VehicleDefinition definition) {
        if (definition == null) {
            return TuningBoundsView.LOCKED;
        }
        if (!definition.isGround()) {
            if (definition.type() != VehicleType.AIR) {
                return TuningBoundsView.LOCKED;
            }
            GroundTuningBounds air = definition.airTuningBounds();
            return new TuningBoundsView(
                    air.gearMin(), air.gearMax(),
                    air.driftMin(), air.driftMax(),
                    air.brakeMin(), air.brakeMax(),
                    air.suspensionMin(), air.suspensionMax(),
                    air.steeringMin(), air.steeringMax(),
                    false, "", 0f, 0f, 0f);
        }
        if (definition.groundPhysics() == null) {
            return TuningBoundsView.LOCKED;
        }
        GroundPhysicsConfig physics = definition.groundPhysics();
        GroundTuningBounds bounds = physics.tuningBounds();
        DriveLayout drivetrain = physics.drivetrain();
        return new TuningBoundsView(
                bounds.gearMin(), bounds.gearMax(),
                bounds.driftMin(), bounds.driftMax(),
                bounds.brakeMin(), bounds.brakeMax(),
                bounds.suspensionMin(), bounds.suspensionMax(),
                bounds.steeringMin(), bounds.steeringMax(),
                drivetrain != null, drivetrain == null ? "" : drivetrain.type().name(),
                drivetrain == null ? 0f : drivetrain.frontTorqueRatio(),
                drivetrain == null ? 0f : drivetrain.lsdAccel(),
                drivetrain == null ? 0f : drivetrain.lsdCoast());
    }

    /**
     * Projects the authored stock physical baseline used by the L2 real-value readouts.
     *
     * <p>Ground definitions read the immutable {@link GroundPhysicsConfig}; air definitions map
     * the profile-specific IA stats onto the same eight slots, matching the exact fields the
     * client-side {@code TuningReadouts} formulas consume.</p>
     */
    static TuningStockView tuningStockView(VehicleDefinition definition) {
        if (definition == null) {
            return TuningStockView.EMPTY;
        }
        if (definition.isGround()) {
            GroundPhysicsConfig physics = definition.groundPhysics();
            if (physics == null) {
                return TuningStockView.EMPTY;
            }
            return new TuningStockView(
                    physics.maxForwardSpeed(), physics.acceleration(), physics.grip(),
                    physics.braking(), physics.suspensionStiffness(), physics.turnRateMax(),
                    0f, 0f);
        }
        if (definition.type() != VehicleType.AIR) {
            return TuningStockView.EMPTY;
        }
        String profile = AirPhysicsSolver.normalizeFlightProfile(definition.flightProfile());
        float speed;
        float braking;
        float stiffness;
        float turnRate;
        float auxiliary;
        float grip = 0f;
        if (VehicleDefinition.FLIGHT_PROFILE_SPACESHIP.equals(profile)) {
            speed = definition.iaProperties().get(VehicleStat.SPACESHIP_FORWARD_SPEED);
            braking = definition.iaProperties().get(VehicleStat.SPACESHIP_BRAKING);
            stiffness = definition.iaProperties().get(VehicleStat.ROTATION_DECAY);
            turnRate = definition.iaProperties().get(VehicleStat.YAW_SPEED);
            auxiliary = definition.iaProperties().get(VehicleStat.SPACESHIP_VERTICAL_SPEED);
        } else if (VehicleDefinition.FLIGHT_PROFILE_HELICOPTER.equals(profile)
                || VehicleDefinition.FLIGHT_PROFILE_ROTORCRAFT.equals(profile)
                || VehicleDefinition.FLIGHT_PROFILE_QUADCOPTER.equals(profile)) {
            speed = definition.iaProperties().get(VehicleStat.HELICOPTER_CLIMB_SPEED);
            braking = definition.iaProperties().get(VehicleStat.HELICOPTER_STRAFE_SPEED);
            stiffness = definition.iaProperties().get(VehicleStat.HELICOPTER_ATTITUDE_DAMPING);
            turnRate = definition.iaProperties().get(VehicleStat.YAW_SPEED);
            auxiliary = definition.iaProperties().get(VehicleStat.HELICOPTER_TILT_RESPONSE);
        } else {
            speed = definition.iaProperties().get(VehicleStat.ENGINE_SPEED)
                    * AirPhysicsSolver.ENGINE_SPEED_TO_MAX_SPEED;
            braking = definition.iaProperties().get(VehicleStat.PITCH_SPEED);
            stiffness = definition.iaProperties().get(VehicleStat.ROTATION_DECAY);
            turnRate = definition.iaProperties().get(VehicleStat.ROLL_FACTOR);
            if (definition.aero() != null) {
                grip = definition.aero().maxLiftG();
                auxiliary = definition.aero().stallAoaDeg();
            } else {
                auxiliary = 0f;
            }
        }
        return new TuningStockView(speed,
                definition.iaProperties().get(VehicleStat.ACCELERATION), grip, braking, stiffness,
                turnRate, definition.fuelConsumption(), auxiliary);
    }

    private static List<MatView> craftPreview(ServerPlayer player, PlayerProfile profile,
                                              VehicleDefinition definition) {
        List<MaterialRequirement> requirements = definition.craftMaterials();
        List<MaterialRequirement> needs = new ArrayList<>();
        int[] needIndex = new int[requirements.size()];
        int[] credited = new int[requirements.size()];
        java.util.Arrays.fill(needIndex, -1);
        for (int i = 0; i < requirements.size(); i++) {
            MaterialRequirement requirement = requirements.get(i);
            int credit = Math.min(requirement.count(),
                    profile.submittedCount(definition.id(), requirement.item()));
            credited[i] = credit;
            int remaining = requirement.count() - credit;
            if (remaining > 0) {
                needIndex[i] = needs.size();
                needs.add(new MaterialRequirement(requirement.item(), remaining));
            }
        }
        MaterialReservation.Plan plan = InventoryEconomy.reserve(player, needs).plan();
        List<MatView> preview = new ArrayList<>(requirements.size());
        boolean wholesale = profile.hasDefinitionLevelSubmission(definition.id());
        for (int i = 0; i < requirements.size(); i++) {
            MaterialRequirement requirement = requirements.get(i);
            int available = wholesale ? requirement.count() : credited[i];
            if (!wholesale && needIndex[i] >= 0) {
                available += plan.requirements().get(needIndex[i]).available();
            }
            preview.add(new MatView(requirement.item(), requirement.count(),
                    Math.min(requirement.count(), available), wholesale
                    ? requirement.count() : credited[i]));
        }
        return List.copyOf(preview);
    }

    private static boolean isCraftSubmitted(PlayerProfile profile, VehicleDefinition definition) {
        if (profile.hasDefinitionLevelSubmission(definition.id())) {
            return true;
        }
        for (MaterialRequirement requirement : definition.craftMaterials()) {
            if (profile.submittedCount(definition.id(), requirement.item()) < requirement.count()) {
                return false;
            }
        }
        return true;
    }

    private static List<MaterialRequirement> remainingCraft(PlayerProfile profile,
                                                            VehicleDefinition definition) {
        List<MaterialRequirement> remaining = new ArrayList<>();
        for (MaterialRequirement requirement : definition.craftMaterials()) {
            int credit = Math.min(requirement.count(),
                    profile.submittedCount(definition.id(), requirement.item()));
            int need = requirement.count() - credit;
            if (need > 0) {
                remaining.add(new MaterialRequirement(requirement.item(), need));
            }
        }
        return remaining;
    }

    private static void applyHealthToRuntime(MinecraftServer server, UUID instanceId, float health) {
        VehicleRuntime runtime = findRuntime(server, instanceId);
        if (runtime != null) {
            runtime.setHealth(health);
        }
    }

    private static VehicleRuntime findRuntime(MinecraftServer server, UUID instanceId) {
        Entity proxy = findProxy(server, instanceId);
        return proxy == null ? null : VehicleRuntimeRegistry.find(proxy);
    }

    private static Entity findProxy(MinecraftServer server, UUID instanceId) {
        if (server == null) {
            return null;
        }
        for (ServerLevel level : server.getAllLevels()) {
            Entity proxy = VehicleRuntimeRegistry.findProxyByInstance(level, instanceId);
            if (proxy != null) {
                return proxy;
            }
        }
        return null;
    }

    static InstanceLookup lookup(VehicleStore store, UUID playerId, String instanceId) {
        if (store == null) {
            return InstanceLookup.failure(ResultCode.INVALID_REQUEST);
        }
        VehicleInstance instance = instance(store, instanceId);
        if (instance == null) {
            return InstanceLookup.failure(ResultCode.UNKNOWN_INSTANCE);
        }
        if (!instance.owner().equals(playerId)) {
            return InstanceLookup.failure(ResultCode.NOT_OWNER);
        }
        return InstanceLookup.success(instance);
    }

    /** Builds the full snapshot without a specific request result (reload broadcasts). */
    public static GuiStatePayload buildStateForPlayer(ServerPlayer player, String message) {
        return buildState(player, "", ResultCode.OK, message == null ? "" : message);
    }

    /**
     * Builds the v3 manifest: globally SHA-256-deduplicated assets plus per-definition asset wiring
     * so clients can resolve {@code definitionId -> modelSha256} without any definition id attached
     * to the transferred bytes. Language overlays are included.
     */
    public static ManifestPayload buildManifest(String serverCacheKey) {
        List<PackAssetRef> refs = new ArrayList<>();
        Map<String, List<PackAssetData>> byDefinition = new HashMap<>();
        for (PackAssetData asset : DefinitionManager.allAssets()) {
            PackAssetRef ref = asset.ref();
            refs.add(ref);
            byDefinition.computeIfAbsent(ref.definitionId(), key -> new ArrayList<>()).add(asset);
        }
        List<DefinitionAssetSummary> summaries = new ArrayList<>();
        for (VehicleDefinition definition : DefinitionManager.current().all().values()) {
            List<PackAssetData> assets = byDefinition.getOrDefault(definition.id(), List.of());
            String modelFile = definition.modelFile() == null ? "" : definition.modelFile();
            String modelSha = "";
            List<ManifestFileRef> textures = new ArrayList<>();
            List<ManifestFileRef> langFiles = new ArrayList<>();
            String lightsSha256 = "";
            Map<String, String> soundByLeaf = new LinkedHashMap<>();
            for (PackAssetData asset : assets) {
                PackAssetRef ref = asset.ref();
                if (PackAssetRef.KIND_MODEL.equals(ref.kind()) && modelSha.isEmpty()) {
                    modelFile = ref.fileName();
                    modelSha = ref.sha256();
                } else if (PackAssetRef.KIND_TEXTURE.equals(ref.kind())) {
                    textures.add(new ManifestFileRef(ref.fileName(), ref.sha256()));
                } else if (PackAssetRef.KIND_LANG.equals(ref.kind())) {
                    langFiles.add(new ManifestFileRef(ref.fileName(), ref.sha256()));
                } else if (PackAssetRef.KIND_LIGHTS.equals(ref.kind()) && lightsSha256.isEmpty()) {
                    lightsSha256 = ref.sha256();
                } else if (PackAssetRef.KIND_SOUND.equals(ref.kind())) {
                    soundByLeaf.put(ref.fileName(), ref.sha256());
                }
            }
            Map<String, List<String>> soundAssetHashes = soundAssetHashes(definition, soundByLeaf);
            summaries.add(new DefinitionAssetSummary(definition.id(), modelFile, modelSha,
                    textures, langFiles, lightsSha256, soundAssetHashes));
        }
        List<AssetIndexEntry> index = GlobalAssetIndex.build(refs);
        return new ManifestPayload(DefinitionManager.current().version(),
                serverCacheKey == null ? "" : serverCacheKey, summaries, index);
    }

    /** True when the encoded manifest stays within the 512 KiB safety cap. */
    public static boolean manifestWithinCap(ManifestPayload manifest) {
        try {
            return PayloadWireMetrics.measure(ManifestPayload.CODEC, manifest).rawWireBytes()
                    <= VehicleProtocol.MAX_MANIFEST_RAW_BYTES;
        } catch (RuntimeException exception) {
            return false;
        }
    }

    /**
     * Maps logical audio keys to the content-addressed SHA-256 list the client must cache. Door
     * sound keys resolve through {@code sound.assets}; direct {@code sounds/.../*.ogg} door
     * references are included under their own key.
     */
    private static Map<String, List<String>> soundAssetHashes(VehicleDefinition definition,
                                                              Map<String, String> soundByLeaf) {
        Map<String, List<String>> result = new LinkedHashMap<>();
        if (soundByLeaf.isEmpty()) {
            return result;
        }
        for (SoundAssetBinding binding : definition.sound().assets()) {
            putSoundHash(result, soundByLeaf, binding.key(), binding.file());
        }
        for (DoorConfig door : definition.actuators().doors()) {
            putDirectSoundHash(result, soundByLeaf, door.openSound());
            putDirectSoundHash(result, soundByLeaf, door.closeSound());
        }
        return result;
    }

    private static void putSoundHash(Map<String, List<String>> result,
                                     Map<String, String> soundByLeaf, String key, String file) {
        if (result.size() >= VehicleProtocol.MAX_SOUND_ASSET_KEYS || file == null) {
            return;
        }
        try {
            String sha = soundByLeaf.get(PackSecurity.sanitizeFileName(file));
            if (sha != null) {
                List<String> hashes = result.computeIfAbsent(key, ignored -> new ArrayList<>());
                if (hashes.size() < VehicleProtocol.MAX_SOUND_HASHES_PER_KEY) {
                    hashes.add(sha);
                }
            }
        } catch (IllegalArgumentException ignored) {
            // Already validated at pack load; a stale definition can only be skipped here.
        }
    }

    private static void putDirectSoundHash(Map<String, List<String>> result,
                                           Map<String, String> soundByLeaf, String key) {
        if (key != null && key.startsWith("sounds/") && key.endsWith(".ogg")) {
            putSoundHash(result, soundByLeaf, key, key);
        }
    }

    private static VehicleStore store(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
        return server == null ? null : VehicleStoreManager.get(server);
    }

    private static VehicleDefinition definition(String defId) {
        return defId == null ? null : DefinitionManager.current().get(defId).orElse(null);
    }

    private static VehicleInstance instance(VehicleStore store, String instanceId) {
        if (store == null || instanceId == null) {
            return null;
        }
        try {
            return store.instance(UUID.fromString(instanceId)).orElse(null);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private static String defaultMessage(ResultCode code) {
        return switch (code) {
            case OK -> "操作成功";
            case UNKNOWN_DEFINITION -> "未知载具定义";
            case UNKNOWN_INSTANCE -> "未知载具实例";
            case NOT_OWNER -> "该载具不属于你";
            case LOCKED -> "载具尚未解锁";
            case INSUFFICIENT_XP -> "经验等级不足";
            case MATERIALS_INCOMPLETE -> "制造材料尚未提交";
            case MATERIALS_MISSING -> "背包材料不足";
            case MAX_OWNED -> "已达到拥有上限";
            case ALREADY_ACTIVE -> "载具已处于召唤状态";
            case NOT_ACTIVE -> "载具未处于召唤状态";
            case AIRBORNE -> "请先落地再召唤";
            case NO_SPACE -> "此处空间不足";
            case FUEL_FULL -> "燃料已满";
            case FUEL_NOT_ACCEPTED -> "背包中没有可接受的燃料";
            case HEALTH_FULL -> "耐久已满";
            case RATE_LIMITED -> "请求过于频繁";
            case REPLAY_REJECTED -> "重复请求已被拒绝";
            case PROTOCOL_REJECTED -> "协议请求被拒绝";
            case INVALID_REQUEST -> "无效请求";
            case DIMENSION_NOT_ALLOWED -> "当前维度禁止召唤该载具";
        };
    }

    private record ActionResult(ResultCode code, String message) {
        private static ActionResult success(String message) {
            return new ActionResult(ResultCode.OK, message);
        }

        private static ActionResult failure(ResultCode code) {
            return new ActionResult(code, defaultMessage(code));
        }
    }

    record InstanceLookup(VehicleInstance instance, ResultCode failureCode) {
        private static InstanceLookup success(VehicleInstance instance) {
            return new InstanceLookup(instance, null);
        }

        private static InstanceLookup failure(ResultCode code) {
            return new InstanceLookup(null, code);
        }
    }

    /**
     * Structured ground-tuning result for the incoming Slice 2 network handler / command layer.
     *
     * @param code    stable result code (OK on success)
     * @param detail  machine-readable rejection detail ({@code moving}, {@code airborne}, ...)
     * @param applied the server-clamped tuning that was (or would be) persisted
     * @param changed true when the stored tuning actually changed
     */
    public record TuningApplyResult(ResultCode code, String detail, VehicleTuning applied,
                                    boolean changed) {
        public TuningApplyResult {
            code = code == null ? ResultCode.INVALID_REQUEST : code;
            detail = detail == null ? "" : detail;
            applied = applied == null ? VehicleTuning.STOCK : applied;
        }

        static TuningApplyResult success(VehicleTuning applied, boolean changed) {
            return new TuningApplyResult(ResultCode.OK, "", applied, changed);
        }

        static TuningApplyResult failure(ResultCode code, String detail) {
            return new TuningApplyResult(code, detail, VehicleTuning.STOCK, false);
        }

        public boolean ok() {
            return code.isOk();
        }
    }
}