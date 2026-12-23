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
 * Client-only AIR performance smoke state (Phase 7A, volumetric redesign in Issue 18).
 *
 * <p>The old trail stored one camera-facing ribbon sample per tick, which is why fast jets looked
 * like a smooth towed band. The redesigned trail keeps a pre-allocated ring buffer of independent
 * puffs per emitter. Each puff carries its own birth tick, turbulent drift velocity, rotation and
 * size scale, and high-speed segments are sub-stepped so no gaps can appear between ticks.</p>
 *
 * <p>No particle types and no network traffic: puffs are pure client-side positions emitted while
 * the appearance enables smoke. Turning smoke off simply stops sampling; existing puffs decay
 * naturally over {@link #LIFETIME_TICKS} ticks (9 seconds at 20 TPS).</p>
 */
public final class VehicleSmokeTrail {
    /** 9.0 s at 20 TPS; three times the previous ribbon lifetime. */
    static final int LIFETIME_TICKS = 180;
    public static final double VIEW_DISTANCE = 220.0;
    static final double MAX_LENGTH = 260.0;
    /** Hard per-plume cap; 320 pre-allocated puffs keep the trail dense and reuse old slots. */
    static final int MAX_PUFFS = 320;
    private static final double SNAP_DISTANCE = 8.0;
    private static final double SUB_STEP_THRESHOLD = 0.45;
    private static final double SUB_STEP_DIVISOR = 0.55;
    private static final int MAX_SUB_STEPS = 3;

    final Plume[] plumes;
    private final Quaternionf attitude = new Quaternionf();
    private final Vector3f offset = new Vector3f();
    int tick;
    private double lastX = Double.NaN;
    private double lastY;
    private double lastZ;
    AABB bounds;
    private boolean boundsComputed;

    VehicleSmokeTrail(List<TrailEmitterConfig> emitters) {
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
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            return;
        }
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
                plume.hasLast = false;
            }
            return;
        }
        WingWake.rotate(attitude, state.yaw, state.pitch, state.roll);
        for (Plume plume : plumes) {
            if (!plume.emitting && !plume.hasLivePuff(tick)) {
                plume.run++;
            }
            TrailEmitterConfig emitter = plume.emitter;
            attitude.transform(offset.set(emitter.x(), emitter.y(), emitter.z()));
            double tipX = x + offset.x;
            double tipY = y + offset.y;
            double tipZ = z + offset.z;
            double segment = plume.hasLast
                    ? Math.sqrt(distanceSquared(plume.lastX, plume.lastY, plume.lastZ,
                    tipX, tipY, tipZ)) : 0.0;
            if (plume.hasLast && segment > SNAP_DISTANCE) {
                // Teleport/respawn: drop history rather than drawing a bridge across the world.
                plume.clear();
                plume.run++;
            }
            if (plume.hasLast && segment > SUB_STEP_THRESHOLD) {
                int steps = Math.min(MAX_SUB_STEPS,
                        (int) Math.ceil(segment / SUB_STEP_DIVISOR));
                steps = Math.max(1, steps);
                for (int step = 1; step <= steps; step++) {
                    float fraction = step / (float) steps;
                    plume.add(tick - 1f + fraction,
                            plume.lastX + (tipX - plume.lastX) * fraction,
                            plume.lastY + (tipY - plume.lastY) * fraction,
                            plume.lastZ + (tipZ - plume.lastZ) * fraction);
                }
            } else {
                plume.add(tick - 1f, tipX, tipY, tipZ);
            }
            plume.lastX = tipX;
            plume.lastY = tipY;
            plume.lastZ = tipZ;
            plume.hasLast = true;
            plume.emitting = true;
        }
    }

    public boolean hasTrail() {
        for (Plume plume : plumes) {
            if (plume.count > 0 && tick - plume.newest().birthTick <= LIFETIME_TICKS + 1) {
                return true;
            }
        }
        return false;
    }

    /** Keeps the puff cloud visible while a turn moves the aircraft itself outside the frustum. */
    public boolean isVisible(Frustum frustum, double cameraX, double cameraY, double cameraZ) {
        if (distanceSquared(lastX, lastY, lastZ, cameraX, cameraY, cameraZ)
                >= VIEW_DISTANCE * VIEW_DISTANCE) {
            return false;
        }
        if (!boundsComputed) {
            updateBounds();
        }
        return frustum != null && bounds != null && frustum.isVisible(bounds);
    }

    void updateBounds() {
        boundsComputed = true;
        double minX = Double.POSITIVE_INFINITY;
        double minY = minX;
        double minZ = minX;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = maxX;
        double maxZ = maxX;
        for (Plume plume : plumes) {
            for (int i = 0; i < plume.count; i++) {
                Puff puff = plume.previous(i);
                if (tick - puff.birthTick > LIFETIME_TICKS + 1) {
                    break;
                }
                if (distanceSquared(lastX, lastY, lastZ, puff.x, puff.y, puff.z)
                        <= MAX_LENGTH * MAX_LENGTH) {
                    minX = Math.min(minX, puff.x);
                    minY = Math.min(minY, puff.y);
                    minZ = Math.min(minZ, puff.z);
                    maxX = Math.max(maxX, puff.x);
                    maxY = Math.max(maxY, puff.y);
                    maxZ = Math.max(maxZ, puff.z);
                }
            }
        }
        // Expanded puffs reach roughly 2.2 blocks radius; 4.5 blocks of padding keeps the whole
        // billowing cloud inside the culling box even at the far end of a 260-block arc.
        bounds = minX <= maxX
                ? new AABB(minX - 4.5, minY - 4.5, minZ - 4.5,
                        maxX + 4.5, maxY + 4.5, maxZ + 4.5)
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
        private final Puff[] buffer;
        private int next;
        int count;
        int run;
        boolean emitting;
        double lastX;
        double lastY;
        double lastZ;
        boolean hasLast;
        private int serial;

        Plume(TrailEmitterConfig emitter) {
            this.emitter = emitter;
            buffer = new Puff[MAX_PUFFS];
            for (int i = 0; i < buffer.length; i++) {
                buffer[i] = new Puff();
            }
        }

        Puff newest() {
            return previous(0);
        }

        Puff previous(int ageIndex) {
            return buffer[(next - 1 - ageIndex + buffer.length) % buffer.length];
        }

        boolean hasLivePuff(int tickNow) {
            return count > 0 && tickNow - newest().birthTick <= LIFETIME_TICKS;
        }

        void add(float birthTick, double x, double y, double z) {
            Puff puff = buffer[next];
            puff.x = x;
            puff.y = y;
            puff.z = z;
            puff.birthTick = birthTick;
            int hash = mix(serial++ * 0x9E3779B9 ^ Float.floatToIntBits(birthTick));
            float spread = 0.025f + unit(hash, 0) * 0.02f;
            puff.vx = signedUnit(hash, 8) * spread;
            puff.vy = signedUnit(hash, 16) * spread * 0.6f + 0.004f;
            puff.vz = signedUnit(hash, 24) * spread;
            int hash2 = mix(hash);
            puff.baseRotation = unit(hash2, 0) * (float) (Math.PI * 2.0);
            float spinMagnitude = 0.02f + unit(hash2, 8) * 0.03f;
            puff.spinRate = unit(hash2, 16) < 0.5f ? -spinMagnitude : spinMagnitude;
            puff.sizeScale = 0.85f + unit(hash2, 24) * 0.4f;
            next = (next + 1) % buffer.length;
            count = Math.min(count + 1, buffer.length);
        }

        void clear() {
            count = 0;
            emitting = false;
            hasLast = false;
        }

        private static int mix(int value) {
            int x = value;
            x ^= x >>> 16;
            x *= 0x7FEB352D;
            x ^= x >>> 15;
            x *= 0x846CA68B;
            x ^= x >>> 16;
            return x;
        }

        private static float unit(int hash, int shift) {
            return ((hash >>> shift) & 0xFF) / 255f;
        }

        private static float signedUnit(int hash, int shift) {
            return unit(hash, shift) * 2f - 1f;
        }
    }

    static final class Puff {
        double x;
        double y;
        double z;
        float vx;
        float vy;
        float vz;
        float birthTick;
        float baseRotation;
        float spinRate;
        float sizeScale;
    }
}
