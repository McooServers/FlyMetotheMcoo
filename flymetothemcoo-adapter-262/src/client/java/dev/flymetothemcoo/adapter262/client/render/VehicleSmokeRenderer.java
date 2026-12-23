package dev.flymetothemcoo.adapter262.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.flymetothemcoo.adapter262.client.render.ProxyModelRenderer.ProxyRenderState;
import dev.flymetothemcoo.adapter262.client.render.VehicleSmokeTrail.Plume;
import dev.flymetothemcoo.adapter262.client.render.VehicleSmokeTrail.Sample;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Camera-facing continuous ribbon renderer for {@link VehicleSmokeTrail}.
 *
 * <p>Uses the same {@code RenderTypes.beaconBeam(wing_wake.png, true)} translucent pipeline as the
 * wing-wake renderer, but with a thicker, slower-dissipating cross-section. Colors come from the
 * authoritative 24-bit {@code smokeRgb}. The first-person pilot's own nozzle samples within 2.5
 * blocks of the camera are faded out so the cockpit view stays unobstructed.</p>
 */
final class VehicleSmokeRenderer {
    private static final ThreadLocal<Workspace> SCRATCH = ThreadLocal.withInitial(Workspace::new);

    private VehicleSmokeRenderer() {
    }

    static void submit(VehicleSmokeTrail trail, ProxyRenderState<?> state, PoseStack stack,
                       SubmitNodeCollector collector, Vec3 camera) {
        if (trail == null || camera == null || !trail.hasTrail()
                || state.distanceToCameraSq
                >= VehicleSmokeTrail.VIEW_DISTANCE * VehicleSmokeTrail.VIEW_DISTANCE) {
            return;
        }
        collector.submitCustomGeometry(stack, Layer.TRAIL,
                (pose, vertices) -> draw(trail, state, pose, vertices, camera));
    }

    private static void draw(VehicleSmokeTrail trail, ProxyRenderState<?> state,
                             PoseStack.Pose pose, VertexConsumer vertices, Vec3 camera) {
        double time = trail.tick - 1.0 + Math.clamp(state.partialTick, 0f, 1f);
        double cameraX = camera.x - state.x;
        double cameraY = camera.y - state.y;
        double cameraZ = camera.z - state.z;
        double distance = Math.sqrt(cameraX * cameraX + cameraY * cameraY + cameraZ * cameraZ);
        float rangeFade = 1f - WingWakeRenderer.smooth(80, VehicleSmokeTrail.VIEW_DISTANCE, distance);
        int rgb = state.proxyState == null ? 0xFFFFFF : state.proxyState.appearance.smokeRgb();
        int red = (rgb >> 16) & 0xFF;
        int green = (rgb >> 8) & 0xFF;
        int blue = rgb & 0xFF;
        boolean nearFade = nearCameraFade(state);
        Workspace work = SCRATCH.get();
        WingWake.rotate(work.attitude, state.yaw, state.pitch, state.roll);
        for (Plume plume : trail.plumes) {
            if (plume.count == 0) {
                continue;
            }
            boolean haveNewer = plume.emitting
                    && time - plume.newest().tick <= VehicleSmokeTrail.LIFETIME_TICKS;
            double newerX = 0;
            double newerY = 0;
            double newerZ = 0;
            float newerWidth = 0f;
            float newerV = 0.05f;
            int newerAlpha = 0;
            int newerRun = Integer.MIN_VALUE;
            if (haveNewer) {
                var emitter = plume.emitter;
                work.attitude.transform(work.offset.set(emitter.x(), emitter.y(), emitter.z()));
                newerX = work.offset.x;
                newerY = work.offset.y;
                newerZ = work.offset.z;
                newerWidth = widthAt(0f);
                newerAlpha = alphaAt(0.0, rangeFade, newerX - cameraX, newerY - cameraY,
                        newerZ - cameraZ, nearFade);
                newerRun = plume.run;
            }
            for (int i = 0; i < plume.count; i++) {
                Sample sample = plume.previous(i);
                double age = time - sample.tick;
                if (age < 0.0) {
                    continue;
                }
                if (age >= VehicleSmokeTrail.LIFETIME_TICKS) {
                    break;
                }
                double x = sample.x - state.x;
                double y = sample.y - state.y;
                double z = sample.z - state.z;
                float life = (float) Math.clamp(age / VehicleSmokeTrail.LIFETIME_TICKS, 0.0, 1.0);
                float width = widthAt(life);
                float textureV = 0.05f + life * 0.88f;
                int alpha = alphaAt(age, rangeFade, x - cameraX, y - cameraY, z - cameraZ, nearFade);
                if (haveNewer && newerRun == sample.run) {
                    quad(vertices, pose, newerX, newerY, newerZ, x, y, z,
                            cameraX, cameraY, cameraZ, newerWidth, width,
                            newerV, textureV, red, green, blue, newerAlpha, alpha);
                }
                haveNewer = true;
                newerX = x;
                newerY = y;
                newerZ = z;
                newerWidth = width;
                newerV = textureV;
                newerAlpha = alpha;
                newerRun = sample.run;
            }
        }
    }

    private static float widthAt(float life) {
        // Visibly thicker than the wing-tip condensation ribbon, then spreads while fading.
        return 0.22f + 0.55f * life;
    }

    private static int alphaAt(double age, float rangeFade, double dx, double dy, double dz,
                               boolean nearCameraFade) {
        float life = (float) Math.clamp(age / VehicleSmokeTrail.LIFETIME_TICKS, 0.0, 1.0);
        float fade = (1f - WingWakeRenderer.smooth(0.10, 1.0, life)) * 0.88f * rangeFade;
        if (nearCameraFade) {
            double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
            fade *= WingWakeRenderer.smooth(2.0, 2.5, distance);
        }
        return Math.round(255f * Math.clamp(fade, 0f, 1f));
    }

    private static boolean nearCameraFade(ProxyRenderState<?> state) {
        Minecraft client = Minecraft.getInstance();
        return client != null && client.options.getCameraType().isFirstPerson()
                && client.player != null && client.getCameraEntity() == client.player
                && state.entity != null && state.entity.getFirstPassenger() == client.player;
    }

    private static void quad(VertexConsumer vertices, PoseStack.Pose pose,
                             double ax, double ay, double az, double bx, double by, double bz,
                             double cameraX, double cameraY, double cameraZ,
                             float widthA, float widthB, float vA, float vB,
                             int red, int green, int blue, int alphaA, int alphaB) {
        double dx = bx - ax;
        double dy = by - ay;
        double dz = bz - az;
        double vx = cameraX - ax;
        double vy = cameraY - ay;
        double vz = cameraZ - az;
        double sx = dy * vz - dz * vy;
        double sy = dz * vx - dx * vz;
        double sz = dx * vy - dy * vx;
        double length = Math.sqrt(sx * sx + sy * sy + sz * sz);
        if (length < 1.0e-5) {
            return;
        }
        float ux = (float) (sx / length);
        float uy = (float) (sy / length);
        float uz = (float) (sz / length);
        // Keep the quad camera-facing regardless of view direction (same trick as WingWake).
        double facing = (uy * dz - uz * dy) * vx
                + (uz * dx - ux * dz) * vy
                + (ux * dy - uy * dx) * vz;
        float edge = facing >= 0.0 ? 1f : -1f;
        vertex(vertices, pose, ax - ux * widthA * edge, ay - uy * widthA * edge,
                az - uz * widthA * edge, red, green, blue, alphaA, 0f, vA);
        vertex(vertices, pose, ax + ux * widthA * edge, ay + uy * widthA * edge,
                az + uz * widthA * edge, red, green, blue, alphaA, 1f, vA);
        vertex(vertices, pose, bx + ux * widthB * edge, by + uy * widthB * edge,
                bz + uz * widthB * edge, red, green, blue, alphaB, 1f, vB);
        vertex(vertices, pose, bx - ux * widthB * edge, by - uy * widthB * edge,
                bz - uz * widthB * edge, red, green, blue, alphaB, 0f, vB);
    }

    private static void vertex(VertexConsumer vertices, PoseStack.Pose pose, double x, double y,
                               double z, int red, int green, int blue, int alpha, float u,
                               float v) {
        vertices.addVertex(pose, (float) x, (float) y, (float) z)
                .setColor(red, green, blue, alpha)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightCoordsUtil.FULL_BRIGHT)
                .setNormal(pose, 0f, 1f, 0f);
    }

    /** Per-render-thread scratch; zero per-frame allocation in the ribbon hot path. */
    private static final class Workspace {
        final Quaternionf attitude = new Quaternionf();
        final Vector3f offset = new Vector3f();
    }

    private static final class Layer {
        static final RenderType TRAIL = RenderTypes.beaconBeam(
                Identifier.fromNamespaceAndPath(FlyMeToTheMcoo.MOD_ID,
                        "textures/effects/wing_wake.png"), true);
    }
}
