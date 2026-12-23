package dev.flymetothemcoo.adapter262.client.state;

import com.mojang.math.Axis;
import dev.flymetothemcoo.adapter262.client.render.VehicleSmokeTrail;
import dev.flymetothemcoo.adapter262.client.render.WingWake;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry.ClientProxyState;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.ia.TrailEmitterConfig;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * Samples aircraft and spaceship wakes, with vanilla trails for the other profiles and wheels.
 */
final class VehicleTrailController {
    /** Smoke puffs live much farther than the delicate wing-wake ribbon. */
    private static final double SMOKE_DISTANCE_SQ =
            VehicleSmokeTrail.VIEW_DISTANCE * VehicleSmokeTrail.VIEW_DISTANCE;
    private static final double WAKE_DISTANCE_SQ =
            WingWake.VIEW_DISTANCE * WingWake.VIEW_DISTANCE;
    /** Main-thread scratch objects: zero hot-path allocation besides the particles themselves. */
    private static final Matrix4f TRANSFORM = new Matrix4f();
    private static final Vector4f LOCAL = new Vector4f();

    private VehicleTrailController() {
    }

    static void tick(Minecraft client, Map<Integer, ClientProxyState> states) {
        ClientLevel level = client.level;
        if (level == null || states.isEmpty()) {
            return;
        }
        Entity camera = client.getCameraEntity();
        if (camera == null) {
            return;
        }
        for (Map.Entry<Integer, ClientProxyState> entry : states.entrySet()) {
            ClientProxyState state = entry.getValue();
            Entity entity = level.getEntity(entry.getKey());
            if (!state.hasTelemetry || !state.posInitialized || state.config == null
                    || entity == null || entity.isRemoved()) {
                state.wingWake = null;
                state.smokeTrail = null;
                continue;
            }
            double dx = state.posX - camera.getX();
            double dy = state.posY - camera.getY();
            double dz = state.posZ - camera.getZ();
            double distanceSq = dx * dx + dy * dy + dz * dz;
            if (distanceSq > SMOKE_DISTANCE_SQ) {
                state.wingWake = null;
                state.smokeTrail = null;
                continue;
            }
            // AIR performance smoke is independent from the wing-tip trail list and must keep
            // ticking even when the pack declares no trails at all.
            if (state.config.airplane()) {
                if (state.smokeTrail == null) {
                    state.smokeTrail = VehicleSmokeTrail.create(state);
                }
                if (state.smokeTrail != null) {
                    state.smokeTrail.tick(state);
                }
            } else {
                state.smokeTrail = null;
            }
            if (distanceSq > WAKE_DISTANCE_SQ) {
                state.wingWake = null;
                continue;
            }
            if (state.config.trails().isEmpty()) {
                state.wingWake = null;
                continue;
            }
            String profile = state.flightParams == null ? "" : state.flightParams.flightProfile();
            boolean spaceship = VehicleDefinition.FLIGHT_PROFILE_SPACESHIP.equals(profile);
            if (state.config.airplane()
                    && (spaceship || VehicleDefinition.FLIGHT_PROFILE_AIRPLANE.equals(profile))) {
                if (level.dimension() != net.minecraft.world.level.Level.OVERWORLD) {
                    state.wingWake = null;
                    continue;
                }
                if (state.wingWake == null && state.hasLiveTelemetry() && !state.onGround) {
                    state.wingWake = new WingWake(state.config.trails(), spaceship);
                }
                if (state.wingWake != null) {
                    state.wingWake.tick(state);
                }
                continue;
            }
            state.wingWake = null;
            double speedMps = Math.sqrt(state.vx * state.vx + state.vy * state.vy
                    + state.vz * state.vz) * 20.0;
            for (TrailEmitterConfig emitter : state.config.trails()) {
                if (speedMps < emitter.minSpeed()) {
                    continue;
                }
                // Ground packs are wheel trails: only emit while actually rolling on the ground.
                if (!state.config.airplane() && !state.onGround) {
                    continue;
                }
                if (entity.tickCount % emitter.interval() != 0) {
                    continue;
                }
                spawn(client, level, state, emitter);
            }
        }
    }

    private static void spawn(Minecraft client, ClientLevel level, ClientProxyState state,
                              TrailEmitterConfig emitter) {
        TRANSFORM.identity()
                .translate((float) state.posX, (float) state.posY, (float) state.posZ)
                .rotate(Axis.YP.rotationDegrees(-state.yaw))
                .rotate(Axis.XP.rotationDegrees(state.pitch))
                .rotate(Axis.ZP.rotationDegrees(state.roll));
        LOCAL.set(emitter.x(), emitter.y(), emitter.z(), 1.0f);
        TRANSFORM.transform(LOCAL);
        double jitter = emitter.spread();
        double wx = LOCAL.x + level.getRandom().nextDouble() * jitter * 2.0 - jitter;
        double wy = LOCAL.y + level.getRandom().nextDouble() * jitter * 2.0 - jitter;
        double wz = LOCAL.z + level.getRandom().nextDouble() * jitter * 2.0 - jitter;
        Particle particle = client.particleEngine.createParticle(ParticleTypes.FIREWORK,
                wx, wy, wz, -state.vx * 0.10, -state.vy * 0.10, -state.vz * 0.10);
        if (particle != null) {
            particle.setLifetime(emitter.lifetime());
        }
    }

    static void clear() {
        TRANSFORM.identity();
        LOCAL.set(0f, 0f, 0f, 1f);
    }
}
