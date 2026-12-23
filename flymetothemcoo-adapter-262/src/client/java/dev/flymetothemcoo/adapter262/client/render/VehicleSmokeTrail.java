package dev.flymetothemcoo.adapter262.client.render;

import dev.flymetothemcoo.adapter262.client.net.ClientModelCache;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBModel;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBModelLoader;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.ExhaustPort;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry.ClientProxyState;
import dev.flymetothemcoo.core.ia.TrailEmitterConfig;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Client-only AIR performance smoke ribbon state (Phase 7A).
 *
 * <p>No particle types and no network traffic: samples are pure client-side positions emitted
 * while the appearance enables smoke and the aircraft is airborne or moving. Turning smoke off
 * simply stops sampling; existing ribbons decay naturally over {@link #LIFETIME_TICKS} ticks.</p>
 */
public final class VehicleSmokeTrail {
    /** 3.0 s at 20 TPS; inside the 50..65 tick design window. */
    static final int LIFETIME_TICKS = 60;
    public static final double VIEW_DISTANCE = 96.0;
    static final double MAX_LENGTH = 64.0;
    private static final double SNAP_DISTANCE = 8.0;
    private static final float RADIANS = (float) (Math.PI / 180.0);

    final Plume[] plumes;
    private final Quaternionf attitude = new Quaternionf();
    private final Vector3f offset = new Vector3f();
    int tick;
    private double lastX = Double.NaN;
    private double lastY;
    private double lastZ;
    private AABB bounds;
    private boolean boundsComputed;

    private VehicleSmokeTrail(List<TrailEmitterConfig> emitters) {
        plumes = new Plume[emitters.size()];
        for (int i = 0; i < plumes.length; i++) {
            plumes[i] = new Plume(emitters.get(i));
        }
    }

    /**
     * Creates the smoke state for an AIR proxy, resolving the nozzle fallback chain:
     * {@code smoke_emitters} → model {@code fly_exhausts} → default tail point.
     */
    public static VehicleSmokeTrail create(ClientProxyState state) {
        if (state == null || state.config == null || !state.config.airplane()) {
            return null;
        }
        return new VehicleSmokeTrail(resolveEmitters(state));
    }

    private static List<TrailEmitterConfig> resolveEmitters(ClientProxyState state) {
        List<TrailEmitterConfig> configured = state.config.smokeEmitters();
        if (configured != null && !configured.isEmpty()) {
            return List.copyOf(configured.subList(0, Math.min(4, configured.size())));
        }
        BBModel model = null;
        try {
            Identifier modelId = ClientModelCache.resolveIdentifier(state.config.modelFile());
            model = BBModelLoader.get(modelId);
        } catch (RuntimeException ignored) {
            // A missing model falls through to the tail-point default.
        }
        if (model != null && !model.exhausts.isEmpty()) {
            int count = Math.min(4, model.exhausts.size());
            List<TrailEmitterConfig> ports = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                ExhaustPort port = model.exhausts.get(i);
                ports.add(new TrailEmitterConfig((float) port.position().x(),
                        (float) port.position().y(), (float) port.position().z(),
                        0.05f, 1, LIFETIME_TICKS, 0.05f));
            }
            return List.copyOf(ports);
        }
        float z = -Math.max(1.2f, state.config.hitboxWidth() * 0.7f);
        return List.of(new TrailEmitterConfig(0f, 0.2f, z, 0.05f, 1, LIFETIME_TICKS, 0.05f));
    }

    public void tick(ClientProxyState state) {
        if (state == null) {
            return;
        }
        tick++;
        boundsComputed = false;
        double x = state.posX;
        double y = state.posY;
        double z = state.posZ;
        if (distanceSquared(lastX, lastY, lastZ, x, y, z) > SNAP_DISTANCE * SNAP_DISTANCE) {
            for (Plume plume : plumes) {
                plume.clear();
            }
        }
        lastX = x;
        lastY = y;
        lastZ = z;
        float speedBlocksPerTick = (float) Math.sqrt(state.vx * state.vx
                + state.vy * state.vy + state.vz * state.vz);
        boolean moving = speedBlocksPerTick > 0.05f || !state.onGround;
        boolean emitting = state.hasLiveTelemetry() && state.appearance != null
                && state.appearance.smokeEnabled() && moving;
        if (!emitting) {
            for (Plume plume : plumes) {
                plume.emitting = false;
            }
            return;
        }
        WingWake.rotate(attitude, state.yaw, state.pitch, state.roll);
        for (Plume plume : plumes) {
            if (!plume.emitting && !plume.hasLiveSample(tick)) {
                plume.run++;
            }
            TrailEmitterConfig emitter = plume.emitter;
            attitude.transform(offset.set(emitter.x(), emitter.y(), emitter.z()));
            plume.add(tick, x + offset.x, y + offset.y, z + offset.z);
            plume.emitting = true;
        }
    }

    public boolean hasTrail() {
        for (Plume plume : plumes) {
            if (plume.count > 0 && (plume.emitting || plume.count >= 2)
                    && tick - plume.newest().tick <= LIFETIME_TICKS + 1) {
                return true;
            }
        }
        return false;
    }

    /** Keeps the ribbon visible while a turn moves the aircraft itself outside the frustum. */
    public boolean isVisible(Frustum frustum, double cameraX, double cameraY, double cameraZ) {
        if (distanceSquared(lastX, lastY, lastZ, cameraX, cameraY, cameraZ)
                >= VIEW_DISTANCE * VIEW_DISTANCE) {
            return false;
        }
        if (!boundsComputed) {
            updateBounds();
        }
        return bounds != null && frustum.isVisible(bounds);
    }

    private void updateBounds() {
        boundsComputed = true;
        double minX = Double.POSITIVE_INFINITY;
        double minY = minX;
        double minZ = minX;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = maxX;
        double maxZ = maxX;
        for (Plume plume : plumes) {
            for (int i = 0; i < plume.count; i++) {
                Sample point = plume.previous(i);
                if (tick - point.tick > LIFETIME_TICKS + 1) {
                    break;
                }
                if (distanceSquared(lastX, lastY, lastZ, point.x, point.y, point.z)
                        <= MAX_LENGTH * MAX_LENGTH) {
                    minX = Math.min(minX, point.x);
                    minY = Math.min(minY, point.y);
                    minZ = Math.min(minZ, point.z);
                    maxX = Math.max(maxX, point.x);
                    maxY = Math.max(maxY, point.y);
                    maxZ = Math.max(maxZ, point.z);
                }
            }
        }
        bounds = minX <= maxX
                ? new AABB(minX - 4.0, minY - 4.0, minZ - 4.0,
                        maxX + 4.0, maxY + 4.0, maxZ + 4.0)
                : null;
    }

    static double distanceSquared(double ax, double ay, double az, double bx, double by, double bz) {
        double dx = ax - bx;
        double dy = ay - by;
        double dz = az - bz;
        return dx * dx + dy * dy + dz * dz;
    }

    static final class Plume {
        final TrailEmitterConfig emitter;
        private final Sample[] buffer;
        private int next;
        int count;
        int run;
        boolean emitting;

        Plume(TrailEmitterConfig emitter) {
            this.emitter = emitter;
            buffer = new Sample[LIFETIME_TICKS + 2];
            for (int i = 0; i < buffer.length; i++) {
                buffer[i] = new Sample();
            }
        }

        Sample newest() {
            return previous(0);
        }

        Sample previous(int ageIndex) {
            return buffer[(next - 1 - ageIndex + buffer.length) % buffer.length];
        }

        boolean hasLiveSample(int tickNow) {
            return count > 0 && tickNow - newest().tick <= LIFETIME_TICKS;
        }

        void add(int tickNow, double x, double y, double z) {
            Sample sample = buffer[next];
            sample.tick = tickNow;
            sample.run = run;
            sample.x = x;
            sample.y = y;
            sample.z = z;
            next = (next + 1) % buffer.length;
            count = Math.min(count + 1, buffer.length);
        }

        void clear() {
            count = 0;
            emitting = false;
        }
    }

    static final class Sample {
        double x;
        double y;
        double z;
        int tick;
        int run;
    }
}
