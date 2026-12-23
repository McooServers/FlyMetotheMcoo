package dev.flymetothemcoo.adapter262.server;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.flymetothemcoo.adapter262.DevHooks;
import dev.flymetothemcoo.adapter262.definition.DefinitionManager;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol;
import dev.flymetothemcoo.adapter262.proxy.EntityProxyAccess;
import dev.flymetothemcoo.adapter262.store.VehicleStore;
import dev.flymetothemcoo.adapter262.store.VehicleStoreManager;
import dev.flymetothemcoo.core.CommandInput;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import dev.flymetothemcoo.core.InstanceState;
import dev.flymetothemcoo.core.ProxyTags;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleInput;
import dev.flymetothemcoo.core.VehicleInstance;
import dev.flymetothemcoo.core.VehicleState;
import dev.flymetothemcoo.core.VehicleType;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.Team;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ProxyEntityController {
    private static final Logger LOGGER = LoggerFactory.getLogger(FlyMeToTheMcoo.MOD_ID + "/proxy");
    private static final Set<Entity> PROXIES = new HashSet<>();

    private ProxyEntityController() {
    }

    /**
     * Single authoritative server-side pose write for a managed proxy entity (Iron Law 7).
     *
     * <p>All parameters are primitives, so the per-tick control path performs no allocation. The
     * runtime tick must call this method instead of touching proxy position, velocity, head
     * rotation or flight attitude directly.</p>
     */
    public static void applyPose(Entity proxy, double x, double y, double z,
                                 float yaw, float pitch, float roll,
                                 double velocityX, double velocityY, double velocityZ,
                                 boolean onGround) {
        proxy.setPos(x, y, z);
        EntityProxyAccess access = (EntityProxyAccess) proxy;
        access.flyme$setRot(yaw, pitch);
        access.flyme$setFlightAttitude(yaw, pitch, roll);
        proxy.setYHeadRot(yaw);
        proxy.setDeltaMovement(velocityX, velocityY, velocityZ);
        access.flyme$setOnGround(onGround);
    }

public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, selection) -> {
            var root = Commands.literal(FlyMeToTheMcoo.MOD_ID)
                    // Must use the vanilla PermissionCheck wrapper: a bare lambda is not
                    // serializable by the 26.2 command-tree packet and makes the whole
                    // subtree invisible to connected clients.
                    .requires(Commands.hasPermission(Commands.LEVEL_MODERATORS))
                    .then(Commands.literal("reload").executes(context ->
                            reloadDefinitions(context.getSource())));
            AdminVehicleCommands.register(root);
            if (DevHooks.enabled()) {
                root.then(VehicleBenchmark.command());
                root.then(Commands.literal("proxy")
                                .then(Commands.literal("air").executes(context ->
                                        spawnDebug(context.getSource(), true)))
                                .then(Commands.literal("ground").executes(context ->
                                        spawnDebug(context.getSource(), false)))
                                .then(Commands.literal("def")
                                        .then(Commands.argument("definitionId", StringArgumentType.greedyString())
                                                .executes(context -> spawnByDefinition(context.getSource(),
                                                        StringArgumentType.getString(context,
                                                                "definitionId"))))))
                        .then(Commands.literal("store").executes(context ->
                                storeCurrent(context.getSource())))
                        .then(Commands.literal("fuel")
                                .then(Commands.literal("add")
                                        .then(Commands.argument("amount", FloatArgumentType.floatArg(0.1f, 10000f))
                                                .executes(context -> addFuel(context.getSource(),
                                                        FloatArgumentType.getFloat(context, "amount")))))
                                .then(Commands.literal("set")
                                        .then(Commands.argument("amount", FloatArgumentType.floatArg(0f, 10000f))
                                                .executes(context -> setFuel(context.getSource(),
                                                        FloatArgumentType.getFloat(context, "amount"))))))
                        .then(Commands.literal("drive")
                                .then(Commands.argument("throttle", FloatArgumentType.floatArg(-1f, 1f))
                                        .then(Commands.argument("steer", FloatArgumentType.floatArg(-1f, 1f))
                                                .then(Commands.argument("pitch", FloatArgumentType.floatArg(-1f, 1f))
                                                        .then(Commands.argument("ticks",
                                                                        IntegerArgumentType.integer(1, 600))
                                                                .executes(context -> debugDrive(
                                                                        context.getSource(),
                                                                        FloatArgumentType.getFloat(context, "throttle"),
                                                                        FloatArgumentType.getFloat(context, "steer"),
                                                                        FloatArgumentType.getFloat(context, "pitch"),
                                                                        IntegerArgumentType.getInteger(context,
                                                                                "ticks"))))))))
                        .then(Commands.literal("maxy")
                                .then(Commands.argument("altitude", DoubleArgumentType.doubleArg(-64.0, 512.0))
                                        .executes(context -> setMaxAltitude(context.getSource(),
                                                DoubleArgumentType.getDouble(context, "altitude")))))
                        .then(Commands.literal("testplace")
                                .then(Commands.argument("dx", IntegerArgumentType.integer(-16, 16))
                                        .then(Commands.argument("dy", IntegerArgumentType.integer(-16, 16))
                                                .then(Commands.argument("dz", IntegerArgumentType.integer(-16, 16))
                                                        .executes(context -> testPlace(context.getSource(),
                                                                IntegerArgumentType.getInteger(context, "dx"),
                                                                IntegerArgumentType.getInteger(context, "dy"),
                                                                IntegerArgumentType.getInteger(context, "dz")))))))
                        .then(Commands.literal("state").executes(context ->
                                reportState(context.getSource())))
                        .then(Commands.literal("toggle")
                                .then(Commands.argument("toggle", StringArgumentType.word())
                                        .then(Commands.argument("value", BoolArgumentType.bool())
                                                .executes(context -> debugToggle(context.getSource(),
                                                        StringArgumentType.getString(context, "toggle"),
                                                        BoolArgumentType.getBool(context, "value"))))))
                        .then(Commands.literal("summon")
                                .then(Commands.argument("instanceId", StringArgumentType.greedyString())
                                        .executes(context -> debugSummon(context.getSource(), CommandInput.unwrapQuotes(
                                                StringArgumentType.getString(context, "instanceId"))))))
                        .then(Commands.literal("damage")
                                .then(Commands.argument("amount", FloatArgumentType.floatArg(0.1f, 10000f))
                                        .executes(context -> damage(context.getSource(),
                                                FloatArgumentType.getFloat(context, "amount")))))
                        .then(Commands.literal("debug")
                                .then(Commands.literal("seedslot")
                                        .then(Commands.argument("definitionId", StringArgumentType.greedyString())
                                                .executes(context -> debugSeedSlot(context.getSource(),
                                                        StringArgumentType.getString(context, "definitionId")))))
                                .then(Commands.literal("storestats")
                                        .then(Commands.argument("definitionId", StringArgumentType.greedyString())
                                                .executes(context -> debugStoreStats(context.getSource(),
                                                        StringArgumentType.getString(context,
                                                                "definitionId"))))));
            }
            dispatcher.register(root);
        });

        UseEntityCallback.EVENT.register((player, level, hand, entity, hitResult) -> {
            if (level.isClientSide() || !ProxyTags.isProxy(entity.entityTags())) {
                return InteractionResult.PASS;
            }

            if (!ProxyTags.isOwner(entity.entityTags(), player.getUUID())) {
                if (player instanceof ServerPlayer serverPlayer) {
                    serverPlayer.sendSystemMessage(Component.translatableWithFallback(
                            "flymetothemcoo.hint.not_owner", "该载具属于其他玩家"), true);
                }
                return InteractionResult.FAIL;
            }

            if (player.getVehicle() == entity) {
                return InteractionResult.SUCCESS_SERVER;
            }

            if (player instanceof ServerPlayer serverPlayer
                    && ActuatorRequestHandler.consumeDoorInteractionGuard(serverPlayer, entity,
                    level.getGameTime())) {
                return InteractionResult.SUCCESS_SERVER;
            }

            if (!player.startRiding(entity, true, true)) {
                return InteractionResult.FAIL;
            }
            if (player instanceof ServerPlayer serverPlayer) {
                autoCloseDoorsOnMount(serverPlayer, entity);
            }
            return InteractionResult.SUCCESS_SERVER;
        });

        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
                !ProxyTags.isProxy(entity.entityTags()));

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            PROXIES.removeIf(Entity::isRemoved);
            PROXIES.forEach(ProxyEntityController::lockProxy);
        });

        LOGGER.info("Proxy controller registered (unified adapter, owner-only, glowing teams, no registry entries).");
    }

    public static Entity spawnVehicle(ServerPlayer player, VehicleDefinition definition) {
        VehicleInstance instance = VehicleInstance.create(definition.id(), player.getUUID(),
                definition.maxHealth(), definition.fuelCapacity(), "", 0.0, 0.0, 0.0,
                definition.actuators());
        instance.setState(InstanceState.STORED);
        return spawnForInstance(player, instance, definition);
    }

    public static Entity spawnForInstance(ServerPlayer player, VehicleInstance instance,
                                          VehicleDefinition definition) {
        return spawnForInstance(player, instance, definition, spawnPosition(player));
    }

    /** Spawns at an already validated position so summon probing and creation cannot diverge. */
    public static Entity spawnForInstance(ServerPlayer player, VehicleInstance instance,
                                          VehicleDefinition definition, Vec3 position) {
        ServerLevel level = player.level();
        MinecraftServer server = level.getServer();
        if (server == null) {
            return null;
        }
        VehicleStore store = VehicleStoreManager.get(server);
        if (store == null) {
            return null;
        }
        // Iron rule 9: a new summon stores every previous active instance AND sweeps any stale
        // proxy for this owner before creating the replacement entity.
        VehicleRuntimeRegistry.storeAllActiveForOwner(server, store, player.getUUID());

        instance.setDimension(level.dimension().identifier().toString());
        instance.setPosition(position.x, position.y, position.z);
        // Every summon faces the owner's current horizontal look direction. This must overwrite
        // both a brand-new instance's 0 yaw and any stale yaw persisted by a previous storage.
        float summonYaw = summonYaw(player.getYRot());
        instance.setRotation(summonYaw, 0.0f);
        instance.setState(InstanceState.ACTIVE);

        Entity proxy = createProxy(level, definition);
        if (proxy == null) {
            return null;
        }
        proxy.setPos(position.x, position.y, position.z);
        proxy.setYRot(summonYaw);
        proxy.yRotO = summonYaw;
        proxy.setXRot(0.0f);
        proxy.xRotO = 0.0f;
        proxy.setYHeadRot(summonYaw);
        proxy.setYBodyRot(summonYaw);
        proxy.addTag(ProxyTags.instanceTag(instance.instanceId()));
        proxy.addTag(ProxyTags.ownerTag(player.getUUID()));
        store.put(instance);
        level.addFreshEntity(proxy);
        PROXIES.add(proxy);
        VehicleRuntimeRegistry.attach(proxy, instance, definition);
        applyTeam(level, proxy, definition);
        player.startRiding(proxy, true, true);
        autoCloseDoorsOnMount(player, proxy);
        return proxy;
    }

    private static InteractionResult mountSuccess(ServerPlayer player, Entity proxy) {
        autoCloseDoorsOnMount(player, proxy);
        return InteractionResult.SUCCESS_SERVER;
    }

    /** Pack-driven convenience: doors flagged {@code auto_close_on_mount} snap closed once the owner
     * is actually seated. The authoritative bit set is persisted immediately.
     */
    private static void autoCloseDoorsOnMount(ServerPlayer player, Entity proxy) {
        VehicleRuntime runtime = VehicleRuntimeRegistry.find(proxy);
        if (runtime == null || !runtime.owner().equals(player.getUUID())) {
            return;
        }
        int closed = runtime.autoCloseDoorsOnMount();
        if (closed > 0) {
            runtime.markDirty();
            markStoreDirty(player);
            LOGGER.info("event=actuator.mount_auto_close player={} instance={} doors={} flags={}",
                    player.getScoreboardName(), runtime.instance().instanceId(), closed,
                    runtime.actuatorFlags());
        }
    }

    /** Shared summon position: two blocks in front of the player, one above the feet. */
    public static Vec3 spawnPosition(ServerPlayer player) {
        return spawnPositionFor(player.getX(), player.getY(), player.getZ(), player.getYRot());
    }

    /**
     * Normalises the owner's horizontal look direction into the {@code [-180, 180)} yaw range used
     * by both the persisted instance and the proxy entity.
     */
    static float summonYaw(float playerYRot) {
        return Mth.wrapDegrees(playerYRot);
    }

    /**
     * Horizontal-only spawn anchor. Using {@code directionFromRotation(0, yaw)} deliberately avoids
     * the old 3D look vector, which drove the target into the floor whenever a player looked down.
     */
    static Vec3 spawnPositionFor(double x, double y, double z, float yaw) {
        Vec3 forward = Vec3.directionFromRotation(0.0f, yaw);
        return new Vec3(x + forward.x * 2.0, y + 0.05, z + forward.z * 2.0);
    }

    /**
     * Candidate positions in preference order: horizontal forward distance, gentle height lifts and
     * finally the player's own feet. The caller tests each with {@code noBlockCollision} and passes
     * the accepted coordinate directly to {@link #spawnForInstance}.
     */
    public static List<Vec3> summonCandidates(ServerPlayer player, VehicleDefinition definition) {
        return summonCandidates(player.getX(), player.getY(), player.getZ(), player.getYRot(),
                definition.hitbox().width());
    }

    static List<Vec3> summonCandidates(double x, double y, double z, float yaw, double width) {
        Vec3 forward = Vec3.directionFromRotation(0.0f, yaw);
        double distance = Math.max(2.5, width * 0.5 + 0.8);
        double[] distances = {distance, distance + 1.2};
        double[] heights = {0.05, 0.55, 1.05};
        List<Vec3> candidates = new java.util.ArrayList<>(distances.length * heights.length + 1);
        for (double step : distances) {
            for (double lift : heights) {
                candidates.add(new Vec3(x + forward.x * step, y + lift, z + forward.z * step));
            }
        }
        candidates.add(new Vec3(x, y + 0.05, z));
        return List.copyOf(candidates);
    }

    private static Entity createProxy(ServerLevel level, VehicleDefinition definition) {
        ProxyEntityAdapter adapter = ProxyEntityAdapter.forType(definition.type());
        Entity proxy = adapter.create(level, definition, LOGGER);
        if (proxy == null) {
            return null;
        }
        proxy.setGlowingTag(true);
        proxy.addTag(ProxyTags.PROXY);
        proxy.addTag(definition.type() == VehicleType.AIR ? ProxyTags.TYPE_AIR : ProxyTags.TYPE_GROUND);
        proxy.setCustomName(Component.literal(ProxyTags.PROXY));
        proxy.setCustomNameVisible(false);
        return proxy;
    }

    private static int spawnDebug(CommandSourceStack source, boolean air) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        VehicleDefinition definition = debugDefinition(air);
        if (definition == null) {
            source.sendFailure(Component.literal("No suitable vehicle definition available."));
            return 0;
        }
        Entity proxy = spawnVehicle(player, definition);
        if (proxy == null) {
            source.sendFailure(Component.literal("Could not create proxy entity."));
            return 0;
        }
        AABB box = proxy.getBoundingBox();
        source.sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "Summoned %s (hitbox=%.2fx%.2f, aabb=%.2fx%.2fx%.2f).",
                definition.id(), definition.hitbox().width(), definition.hitbox().height(),
                box.getXsize(), box.getYsize(), box.getZsize())), true);
        return 1;
    }

    private static int spawnByDefinition(CommandSourceStack source, String rawId) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        String resolvedId = CommandInput.resolveDefinitionId(rawId, FlyMeToTheMcoo.MOD_ID);
        Optional<VehicleDefinition> found = DefinitionManager.current().get(resolvedId);
        if (found.isEmpty()) {
            source.sendFailure(Component.literal("Unknown vehicle definition: " + resolvedId));
            return 0;
        }
        VehicleDefinition definition = found.get();
        Entity proxy = spawnVehicle(player, definition);
        if (proxy == null) {
            source.sendFailure(Component.literal("Could not create proxy entity."));
            return 0;
        }
        AABB box = proxy.getBoundingBox();
        source.sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "Summoned %s (entityId=%d, model=%s, aabb=%.2fx%.2fx%.2f).",
                definition.id(), proxy.getId(), definition.modelFile(),
                box.getXsize(), box.getYsize(), box.getZsize())), true);
        return 1;
    }

    private static int storeCurrent(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        ServerLevel level = player.level();
        MinecraftServer server = level.getServer();
        VehicleStore store = server == null ? null : VehicleStoreManager.get(server);
        if (store == null) {
            source.sendFailure(Component.literal("No vehicle store."));
            return 0;
        }
        Optional<VehicleInstance> active = store.activeForOwner(player.getUUID());
        if (active.isEmpty()) {
            source.sendFailure(Component.literal("No active owned vehicle."));
            return 0;
        }
        VehicleInstance instance = active.get();
        VehicleRuntimeRegistry.storeVehicle(level, instance);
        store.setDirty();
        source.sendSuccess(() -> Component.literal("Stored " + instance.definitionId()), true);
        return 1;
    }

    /** Dev-only helper: uses the first loaded definition of the requested type, never a built-in. */
    private static VehicleDefinition debugDefinition(boolean air) {
        VehicleType type = air ? VehicleType.AIR : VehicleType.GROUND;
        for (VehicleDefinition definition : DefinitionManager.current().all().values()) {
            if (definition.type() == type) {
                return definition;
            }
        }
        return null;
    }

    private static int addFuel(CommandSourceStack source, float amount) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        VehicleRuntime runtime = VehicleRuntimeRegistry.current(player);
        if (runtime == null) {
            source.sendFailure(Component.literal("You are not riding a vehicle."));
            return 0;
        }
        runtime.addFuel(amount);
        runtime.instance().setFuel(runtime.snapshot().fuel());
        markStoreDirty(player);
        VehicleState state = runtime.snapshot();
        source.sendSuccess(() -> Component.literal("Fuel: " + Math.round(state.fuel()) + "/"
                + Math.round(state.maxFuel())), true);
        return 1;
    }

    private static int setFuel(CommandSourceStack source, float amount) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        VehicleRuntime runtime = VehicleRuntimeRegistry.current(player);
        if (runtime == null) {
            source.sendFailure(Component.literal("You are not riding a vehicle."));
            return 0;
        }
        runtime.setFuel(amount);
        runtime.instance().setFuel(amount);
        markStoreDirty(player);
        VehicleState state = runtime.snapshot();
        source.sendSuccess(() -> Component.literal("Fuel: " + Math.round(state.fuel()) + "/"
                + Math.round(state.maxFuel())), true);
        return 1;
    }

    private static void markStoreDirty(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
        VehicleStore store = server == null ? null : VehicleStoreManager.get(server);
        if (store != null) {
            store.setDirty();
        }
    }

    private static int setMaxAltitude(CommandSourceStack source, double altitude) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        VehicleRuntime runtime = VehicleRuntimeRegistry.current(player);
        if (runtime == null) {
            source.sendFailure(Component.literal("You are not riding a vehicle."));
            return 0;
        }
        runtime.setMaxAltitudeY(altitude);
        source.sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "Set maxAltitudeY=%.2f for %s.", altitude, runtime.definition().id())), true);
        return 1;
    }

    private static int testPlace(CommandSourceStack source, int dx, int dy, int dz) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        VehicleRuntime runtime = VehicleRuntimeRegistry.current(player);
        Entity proxy = runtime != null ? runtime.proxy() : null;
        if (proxy == null) {
            for (Entity entity : PROXIES) {
                if (!entity.isRemoved() && ProxyTags.isOwner(entity.entityTags(), player.getUUID())) {
                    proxy = entity;
                    break;
                }
            }
        }
        if (proxy == null) {
            source.sendFailure(Component.literal("No active owned proxy vehicle found."));
            return 0;
        }
        ServerLevel level = player.level();
        BlockPos target = proxy.blockPosition().offset(dx, dy, dz);
        boolean allowed = level.isUnobstructed(Blocks.STONE.defaultBlockState(), target, CollisionContext.empty());
        AABB aabb = proxy.getBoundingBox();
        double scaleVal = proxy instanceof LivingEntity living && living.getAttribute(Attributes.SCALE) != null
                ? living.getAttributeValue(Attributes.SCALE)
                : 1.0;
        source.sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "testplace (%d,%d,%d) @ %s -> %s | aabb=[%.2f..%.2f, %.2f..%.2f, %.2f..%.2f] size=(%.2f x %.2f x %.2f) scale=%.3f",
                dx, dy, dz, target.toShortString(), allowed ? "ALLOWED" : "BLOCKED",
                aabb.minX, aabb.maxX, aabb.minY, aabb.maxY, aabb.minZ, aabb.maxZ,
                aabb.getXsize(), aabb.getYsize(), aabb.getZsize(), scaleVal)), false);
        return 1;
    }

    private static int debugDrive(CommandSourceStack source, float throttle, float steer, float pitch,
                                  int ticks) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        VehicleRuntime runtime = VehicleRuntimeRegistry.current(player);
        if (runtime == null) {
            source.sendFailure(Component.literal("You are not riding a vehicle."));
            return 0;
        }
        runtime.debugInput(new VehicleInput(0, throttle, steer, pitch, false), ticks);
        source.sendSuccess(() -> Component.literal("Drive input applied for " + ticks + " ticks."), true);
        return 1;
    }

    private static int debugSummon(CommandSourceStack source, String instanceId)
            throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        VehicleProtocol.GuiRequestPayload request = new VehicleProtocol.GuiRequestPayload(
                UUID.randomUUID().toString(), VehicleProtocol.ACTION_SUMMON, "", instanceId, "");
        VehicleProtocol.GuiStatePayload state = VehicleService.process(player, request);
        if (state != null && ServerPlayNetworking.canSend(player, VehicleProtocol.GuiStatePayload.TYPE)) {
            ServerPlayNetworking.send(player, state);
        }
        String message = state == null ? "no state" : state.resultCode() + ": " + state.message();
        source.sendSuccess(() -> Component.literal("Summon request: " + message), true);
        return 1;
    }

    private static int debugToggle(CommandSourceStack source, String toggle, boolean value)
            throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        VehicleRuntime runtime = VehicleRuntimeRegistry.current(player);
        if (runtime == null) {
            source.sendFailure(Component.literal("You are not riding a vehicle."));
            return 0;
        }
        VehicleProtocol.GuiRequestPayload request = new VehicleProtocol.GuiRequestPayload(
                UUID.randomUUID().toString(), VehicleProtocol.ACTION_SET_TOGGLE, "",
                runtime.instance().instanceId().toString(), "",
                toggle.toUpperCase(Locale.ROOT), value);
        VehicleProtocol.GuiStatePayload state = VehicleService.process(player, request);
        if (state != null && ServerPlayNetworking.canSend(player, VehicleProtocol.GuiStatePayload.TYPE)) {
            ServerPlayNetworking.send(player, state);
        }
        source.sendSuccess(() -> Component.literal(
                "Toggle " + toggle.toUpperCase(Locale.ROOT) + "=" + value), true);
        return 1;
    }

    private static int reportState(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        VehicleRuntime runtime = VehicleRuntimeRegistry.current(player);
        if (runtime == null) {
            source.sendFailure(Component.literal("You are not riding a vehicle."));
            return 0;
        }
        VehicleState state = runtime.snapshot();
        AABB aabb = runtime.proxy().getBoundingBox();
        source.sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "speed=%.2f fuel=%.1f/%.1f health=%.1f/%.1f powered=%s pos=%.2f,%.2f,%.2f rot=(yaw=%.1f,pitch=%.1f,roll=%.1f) engine=%.2f onGround=%s maxY=%.1f bb=%.2fx%.2fx%.2f",
                state.speed(), state.fuel(), state.maxFuel(), state.health(), state.maxHealth(),
                state.powered(), state.x(), state.y(), state.z(),
                state.yaw(), state.pitch(), state.roll(),
                runtime.enginePower(), runtime.onGround(), runtime.maxAltitudeY(),
                aabb.getXsize(), aabb.getYsize(), aabb.getZsize())), false);
        return 1;
    }

    private static int damage(CommandSourceStack source, float amount) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        ServerLevel level = player.level();
        MinecraftServer server = level.getServer();
        VehicleStore store = server == null ? null : VehicleStoreManager.get(server);
        if (store == null) {
            source.sendFailure(Component.literal("No vehicle store."));
            return 0;
        }
        var owned = store.ownedBy(player.getUUID());
        if (owned.isEmpty()) {
            source.sendFailure(Component.literal("No vehicle owned."));
            return 0;
        }
        VehicleRuntime current = VehicleRuntimeRegistry.current(player);
        VehicleInstance instance = current != null ? current.instance() : owned.get(0);
        float next = Math.max(0f, instance.health() - amount);
        instance.setHealth(next);
        store.put(instance);
        if (current != null) {
            current.setHealth(next);
        } else {
            Entity proxy = VehicleRuntimeRegistry.findProxyByInstance(level, instance.instanceId());
            if (proxy != null) {
                VehicleRuntime runtime = VehicleRuntimeRegistry.find(proxy);
                if (runtime != null) {
                    runtime.setHealth(next);
                }
            }
        }
        var state = VehicleService.process(player, new VehicleProtocol.GuiRequestPayload(
                UUID.randomUUID().toString(), VehicleProtocol.ACTION_OPEN, "", "", ""));
        if (ServerPlayNetworking.canSend(player, VehicleProtocol.GuiStatePayload.TYPE)) {
            ServerPlayNetworking.send(player, state);
        }
        source.sendSuccess(() -> Component.literal("Damaged " + instance.definitionId()
                + " to " + Math.round(next)), true);
        return 1;
    }

    private static int reloadDefinitions(CommandSourceStack source) {
        var report = DefinitionManager.reloadWithReport(
                net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir(), LOGGER);
        ServerConfig.reload();
        MinecraftServer server = source.getServer();
        var cleanupStats = VehicleCleanup.cleanupRemovedDefinitions(server, report.removedDefIds());
        int sanitizedTunings = VehicleService.sanitizeTuningsAfterReload(server);
        PackSyncManager.onReload(server, report.removedDefIds());
        LOGGER.info("event=admin.reload actor={} loaded={} errors={} removed={} "
                        + "proxiesRemoved={} instancesRemoved={} tuningsSanitized={}",
                source.getTextName(), report.loadedCount(), report.errors().size(),
                report.removedDefIds().size(), cleanupStats.proxiesRemoved(),
                cleanupStats.instancesRemoved(), sanitizedTunings, report.warnings());
        List<Component> feedback = ReloadFeedbackFormatter.format(
                report.loadedCount(), report.errors().size(), report.errors(),
                report.removedDefIds().size(), cleanupStats.proxiesRemoved(),
                cleanupStats.instancesRemoved(), sanitizedTunings, report.warnings());
        for (Component line : feedback) {
            source.sendSuccess(() -> line, false);
        }
        return 1;
    }

    private static int debugSeedSlot(CommandSourceStack source, String rawId) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        String defId = CommandInput.resolveDefinitionId(rawId, FlyMeToTheMcoo.MOD_ID);
        VehicleStore store = VehicleStoreManager.get(source.getServer());
        if (store == null) {
            source.sendFailure(Component.literal("No vehicle store."));
            return 0;
        }
        var profile = store.profile(player.getUUID());
        profile.unlock(defId);
        profile.addSubmitted(defId, "minecraft:bamboo", 16);
        store.setDirty();
        source.sendSuccess(() -> Component.literal("Seeded unlock & craft slot for " + defId), true);
        return 1;
    }

    private static int debugStoreStats(CommandSourceStack source, String rawId) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        String defId = CommandInput.resolveDefinitionId(rawId, FlyMeToTheMcoo.MOD_ID);
        VehicleStore store = VehicleStoreManager.get(source.getServer());
        if (store == null) {
            source.sendFailure(Component.literal("No vehicle store."));
            return 0;
        }
        int instances = 0;
        for (VehicleInstance inst : store.instances()) {
            if (defId.equals(inst.definitionId())) {
                instances++;
            }
        }
        var profile = store.profileIfPresent(player.getUUID());
        int craftSlots = profile != null && profile.isSubmitted(defId) ? 1 : 0;
        boolean unlocked = profile != null && profile.isUnlocked(defId);
        int proxies = 0;
        for (ServerLevel level : source.getServer().getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (ProxyTags.isProxy(entity.entityTags())) {
                    VehicleRuntime rt = VehicleRuntimeRegistry.find(entity);
                    if (rt != null && defId.equals(rt.definition().id())) {
                        proxies++;
                    }
                }
            }
        }
        boolean mounted = player.getVehicle() != null && ProxyTags.isProxy(player.getVehicle().entityTags());
        final int fInst = instances;
        final int fProxies = proxies;
        source.sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "stats def=%s instances=%d craftSlots=%d unlocked=%s proxies=%d mounted=%s",
                defId, fInst, craftSlots, unlocked, fProxies, mounted)), false);
        return 1;
    }

    static void trackProxy(Entity proxy) {
        PROXIES.add(proxy);
    }

    static void untrackProxy(Entity proxy) {
        PROXIES.remove(proxy);
    }

    private static void lockProxy(Entity entity) {
        VehicleType type = entity.entityTags().contains(ProxyTags.TYPE_GROUND)
                ? VehicleType.GROUND
                : VehicleType.AIR;
        ProxyEntityAdapter.forType(type).lockTick(entity);
    }

    private static void applyTeam(Level level, Entity proxy, VehicleDefinition definition) {
        ProxyEntityAdapter adapter = ProxyEntityAdapter.forType(definition.type());
        Scoreboard scoreboard = level.getScoreboard();
        String teamName = adapter.teamName();
        PlayerTeam team = scoreboard.getPlayerTeam(teamName);
        if (team == null) {
            team = scoreboard.addPlayerTeam(teamName);
            team.setColor(Optional.of(adapter.glowColor()));
            team.setNameTagVisibility(Team.Visibility.NEVER);
            team.setDeathMessageVisibility(Team.Visibility.NEVER);
            team.setCollisionRule(Team.CollisionRule.NEVER);
            team.setAllowFriendlyFire(false);
        }
        scoreboard.addPlayerToTeam(proxy.getScoreboardName(), team);
    }
}
