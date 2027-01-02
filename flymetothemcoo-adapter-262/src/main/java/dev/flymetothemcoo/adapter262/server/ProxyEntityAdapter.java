package dev.flymetothemcoo.adapter262.server;

import dev.flymetothemcoo.adapter262.proxy.EntityProxyAccess;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.ia.BoundingBoxDescriptor;
import dev.flymetothemcoo.core.ia.SeatCameraConfig;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.happyghast.HappyGhast;
import net.minecraft.world.scores.TeamColor;
import org.slf4j.Logger;

/**
 * Unified adapter abstracting vanilla {@code HappyGhast} (AIR) and {@code Minecart} (GROUND)
 * proxy entities: creation, tick-lock invariants, unified hitbox mapping, and seat configuration.
 */
public interface ProxyEntityAdapter {
    ProxyEntityAdapter AIR = new AirProxyAdapter();
    ProxyEntityAdapter GROUND = new GroundProxyAdapter();

    static ProxyEntityAdapter forType(VehicleType type) {
        return type == VehicleType.GROUND ? GROUND : AIR;
    }

    Entity create(ServerLevel level, VehicleDefinition definition, Logger logger);

    void lockTick(Entity entity);

    void applyDefinition(Entity entity, VehicleDefinition definition, Logger logger);

    String teamName();

    TeamColor glowColor();

    default void applyCommonLock(Entity entity) {
        if (entity instanceof Mob mob) {
            mob.setNoAi(true);
            mob.setPersistenceRequired();
        }
        entity.setNoGravity(true);
        entity.setSilent(true);
        entity.setInvulnerable(true);
        entity.noPhysics = true;
        entity.blocksBuilding = true;
    }

    default void applyCommonHitboxAndSeat(Entity entity, VehicleDefinition definition) {
        BoundingBoxDescriptor.UnifiedHitbox hitbox = definition.hitbox();
        SeatCameraConfig seat = definition.seatCamera();
        EntityProxyAccess access = (EntityProxyAccess) entity;
        float eyeHeight = seat.eyeHeight() > 0f ? seat.eyeHeight() : hitbox.eyeHeight();
        access.flyme$setCustomDimensions(hitbox.width(), hitbox.height(), eyeHeight, definition.isAir());
        access.flyme$setSeatOffset(seat.seatX(), seat.seatY(), seat.seatZ());
        entity.refreshDimensions();
        entity.blocksBuilding = true;
    }

    final class AirProxyAdapter implements ProxyEntityAdapter {
        private static final float BABY_HAPPY_GHAST_BASE_WIDTH = 0.95f;

        @Override
        public Entity create(ServerLevel level, VehicleDefinition definition, Logger logger) {
            Entity entity = EntityTypes.HAPPY_GHAST.create(level, EntitySpawnReason.COMMAND);
            if (entity == null) {
                return null;
            }
            lockTick(entity);
            applyDefinition(entity, definition, logger);
            return entity;
        }

        @Override
        public void lockTick(Entity entity) {
            if (entity instanceof HappyGhast ghast) {
                ghast.setBaby(true);
                ghast.setAge(-32768);
            }
            applyCommonLock(entity);
        }

        @Override
        public void applyDefinition(Entity entity, VehicleDefinition definition, Logger logger) {
            if (entity instanceof HappyGhast ghast) {
                ghast.setBaby(definition.proxyBaby());
                if (definition.proxyBaby()) {
                    ghast.setAge(-32768);
                }
                AttributeInstance scaleAttr = ghast.getAttribute(Attributes.SCALE);
                if (scaleAttr != null) {
                    float requestedScale = definition.hitbox().width() / BABY_HAPPY_GHAST_BASE_WIDTH;
                    // HappyGhast#sanitizeScale clamps scale to <= 1.0f on vanilla clients.
                    float clampedScale = Mth.clamp(requestedScale, 0.0625f, 1.0f);
                    scaleAttr.setBaseValue(clampedScale);
                    logger.debug("Applied HappyGhast Attributes.SCALE={} (requested={}, width={}) for {}",
                            clampedScale, requestedScale, definition.hitbox().width(), definition.id());
                }
            }
            applyCommonHitboxAndSeat(entity, definition);
        }

        @Override
        public String teamName() {
            return "flymetothemcoo_air";
        }

        @Override
        public TeamColor glowColor() {
            return TeamColor.RED;
        }
    }

    final class GroundProxyAdapter implements ProxyEntityAdapter {
        @Override
        public Entity create(ServerLevel level, VehicleDefinition definition, Logger logger) {
            Entity entity = EntityTypes.MINECART.create(level, EntitySpawnReason.COMMAND);
            if (entity == null) {
                return null;
            }
            lockTick(entity);
            applyDefinition(entity, definition, logger);
            return entity;
        }

        @Override
        public void lockTick(Entity entity) {
            applyCommonLock(entity);
        }

        @Override
        public void applyDefinition(Entity entity, VehicleDefinition definition, Logger logger) {
            applyCommonHitboxAndSeat(entity, definition);
        }

        @Override
        public String teamName() {
            return "flymetothemcoo_ground";
        }

        @Override
        public TeamColor glowColor() {
            return TeamColor.YELLOW;
        }
    }
}
