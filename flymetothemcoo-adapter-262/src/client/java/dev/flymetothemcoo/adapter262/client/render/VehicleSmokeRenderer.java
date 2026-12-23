package dev.flymetothemcoo.adapter262.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.flymetothemcoo.adapter262.client.config.ClientSettings;
import dev.flymetothemcoo.adapter262.client.render.ProxyModelRenderer.ProxyRenderState;
import dev.flymetothemcoo.adapter262.client.render.VehicleSmokeTrail.Plume;
import dev.flymetothemcoo.adapter262.client.render.VehicleSmokeTrail.Puff;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry.ClientProxyState;
import dev.flymetothemcoo.api.FlyMeApi;
import dev.flymetothemcoo.api.SmokeTrailSnapshot;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Volumetric expanding puff renderer for {@link VehicleSmokeTrail} (Issue 18 redesign).
 *
 * <p>Each puff is an independent camera-facing quad sampling a procedurally generated multi-lobe
 * cloud texture. Puffs grow from a compact nozzle-sized wisp (~0.28 blocks) into a wide turbulent
 * cloud (~2.2 blocks) and drift outward with damped dispersion, which reads like real smoke rather
 * than the old smooth ribbon. The texture is baked with internal lobe shading and a smooth radial
 * alpha falloff, so overlapping quads never expose square edges against the sky.</p>
 *
 * <p>Rendering uses {@link RenderTypes#beaconBeam(Identifier, boolean)} with the authoritative smoke
 * colour. No particles, no payloads, no raw OpenGL. All per-frame maths runs on a per-thread
 * scratch workspace.</p>
 */
final class VehicleSmokeRenderer {
    static final Identifier SMOKE_PUFF_TEXTURE = Identifier.fromNamespaceAndPath(
            FlyMeToTheMcoo.MOD_ID, "dynamic/smoke_puff");
    private static final int TEXTURE_SIZE = 64;
    private static final float LOD_DISTANCE = 90f;
    private static final float RANGE_FADE_START = 150f;
    private static final ThreadLocal<Workspace> SCRATCH = ThreadLocal.withInitial(Workspace::new);
    private static final ThreadLocal<Quaternionf> ATTITUDE =
            ThreadLocal.withInitial(Quaternionf::new);
    private static final ThreadLocal<Vector3f> EMITTER = ThreadLocal.withInitial(Vector3f::new);
    private static boolean textureRegistered;

    /** Six soft lobes; slightly off-centre so the silhouette reads as an organic cloud. */
    private static final float[][] LOBES = {
            {-0.26f, -0.12f, 0.58f},
            {0.22f, -0.18f, 0.55f},
            {0.02f, 0.24f, 0.62f},
            {-0.10f, -0.38f, 0.46f},
            {0.34f, 0.30f, 0.44f},
            {0.05f, -0.02f, 0.70f},
    };

    private VehicleSmokeRenderer() {
    }

    static void submit(VehicleSmokeTrail trail, ProxyRenderState<?> state, PoseStack stack,
                       SubmitNodeCollector collector, Vec3 camera) {
        if (trail == null || camera == null || state == null) {
            return;
        }
        ClientProxyState proxyState = state.proxyState;
        boolean customRequested = FlyMeApi.hasSmokeRenderer();
        boolean smokeActive = smokeActive(proxyState);
        if (!trail.hasTrail() && !(customRequested && smokeActive)) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        if (client == null || (proxyState != null
                && !proxyState.shouldRenderCustomLights(client))) {
            return;
        }
        float lodScale = ClientSettings.get().lodDistanceScale();
        float effectiveViewDistance = Math.clamp(
                (float) VehicleSmokeTrail.VIEW_DISTANCE * lodScale, 100f, 320f);
        if (state.distanceToCameraSq >= effectiveViewDistance * effectiveViewDistance) {
            return;
        }
        if (customRequested) {
            boolean localPlayerPiloting = client.player != null && state.entity != null
                    && state.entity.getFirstPassenger() == client.player;
            SmokeTrailSnapshot snapshot = buildSnapshot(trail, state, proxyState, smokeActive,
                    localPlayerPiloting);
            if (FlyMeApi.submitSmoke(snapshot)) {
                return;
            }
        }
        if (!trail.hasTrail()) {
            return;
        }
        ensureTexture(client);
        collector.submitCustomGeometry(stack, Layer.TRAIL,
                (pose, vertices) -> draw(trail, state, pose, vertices, camera,
                        effectiveViewDistance));
    }

    static boolean smokeActive(ClientProxyState proxyState) {
        return proxyState != null && proxyState.appearance != null
                && proxyState.appearance.smokeEnabled() && proxyState.hasLiveTelemetry();
    }

    /**
     * Pure construction seam for the custom-smoke contract test: resolves every nozzle emitter
     * through the same {@code YP(-yaw) -> XP(pitch) -> ZP(roll)} transform as the default trail.
     */
    static SmokeTrailSnapshot buildSnapshot(VehicleSmokeTrail trail, ProxyRenderState<?> state,
                                            ClientProxyState proxyState, boolean smokeActive,
                                            boolean localPlayerPiloting) {
        String instanceId = proxyState == null || proxyState.config == null
                ? "" : proxyState.config.instanceId();
        String definitionId = proxyState == null || proxyState.config == null
                ? "" : proxyState.config.definitionId();
        int smokeRgb = proxyState == null || proxyState.appearance == null
                ? 0xFFFFFF : proxyState.appearance.smokeRgb();
        float speedBlocksPerTick = (float) Math.sqrt(state.vx * state.vx + state.vy * state.vy
                + state.vz * state.vz);
        java.util.ArrayList<SmokeTrailSnapshot.Emitter> emitters =
                new java.util.ArrayList<>(trail.plumes.length);
        if (trail.plumes.length > 0) {
            Quaternionf attitude = ATTITUDE.get();
            WingWake.rotate(attitude, state.yaw, state.pitch, state.roll);
            Vector3f offset = EMITTER.get();
            for (Plume plume : trail.plumes) {
                attitude.transform(offset.set(plume.emitter.x(), plume.emitter.y(),
                        plume.emitter.z()));
                emitters.add(new SmokeTrailSnapshot.Emitter(plume.emitter.x(), plume.emitter.y(),
                        plume.emitter.z(), state.x + offset.x, state.y + offset.y,
                        state.z + offset.z));
            }
        }
        return new SmokeTrailSnapshot(instanceId, definitionId, localPlayerPiloting, smokeActive,
                smokeRgb, state.x, state.y, state.z, state.yaw, state.pitch, state.roll,
                speedBlocksPerTick * 20.0f, emitters);
    }

    private static void draw(VehicleSmokeTrail trail, ProxyRenderState<?> state,
                             PoseStack.Pose pose, VertexConsumer vertices, Vec3 camera,
                             float effectiveViewDistance) {
        double time = trail.tick - 1.0 + Math.clamp(state.partialTick, 0f, 1f);
        double cameraX = camera.x - state.x;
        double cameraY = camera.y - state.y;
        double cameraZ = camera.z - state.z;
        double distance = Math.sqrt(cameraX * cameraX + cameraY * cameraY + cameraZ * cameraZ);
        // A reduced lodDistanceScale can pull the view distance below the nominal 150-block fade
        // start; keep the fade window ordered so the whole trail never disappears.
        float fadeStart = Math.min(RANGE_FADE_START, effectiveViewDistance - 20f);
        float rangeFade = 1f - WingWakeRenderer.smooth(fadeStart,
                effectiveViewDistance, (float) distance);
        int rgb = state.proxyState == null || state.proxyState.appearance == null
                ? 0xFFFFFF : state.proxyState.appearance.smokeRgb();
        int red = (rgb >> 16) & 0xFF;
        int green = (rgb >> 8) & 0xFF;
        int blue = rgb & 0xFF;
        boolean nearFade = nearCameraFade(state);
        boolean farLod = distance > LOD_DISTANCE;
        Workspace work = SCRATCH.get();
        for (Plume plume : trail.plumes) {
            if (plume.count == 0) {
                continue;
            }
            for (int i = 0; i < plume.count; i++) {
                Puff puff = plume.previous(i);
                double age = time - puff.birthTick;
                if (age < 0.0) {
                    continue;
                }
                if (age >= VehicleSmokeTrail.LIFETIME_TICKS) {
                    break;
                }
                if (farLod && (i & 1) != 0) {
                    continue;
                }
                float life = (float) Math.clamp(
                        age / VehicleSmokeTrail.LIFETIME_TICKS, 0.0, 1.0);
                float driftTime = (float) (age / (1.0 + age * 0.028));
                float localX = (float) (puff.x + puff.vx * driftTime - state.x);
                float localY = (float) (puff.y + puff.vy * driftTime - state.y);
                float localZ = (float) (puff.z + puff.vz * driftTime - state.z);
                float radius = (0.28f + 1.95f * (float) Math.pow(life, 0.72))
                        * puff.sizeScale;
                if (farLod) {
                    radius *= 1.28f;
                }
                work.toCam.set((float) cameraX - localX, (float) cameraY - localY,
                        (float) cameraZ - localZ);
                if (work.toCam.lengthSquared() < 1.0e-6f) {
                    continue;
                }
                work.toCam.normalize();
                work.right.set(0f, 1f, 0f).cross(work.toCam);
                if (work.right.lengthSquared() < 1.0e-6f) {
                    // Looking straight up/down: any stable horizontal axis billboards correctly.
                    work.right.set(1f, 0f, 0f);
                }
                work.right.normalize();
                work.up.set(work.toCam).cross(work.right).normalize();
                float angle = puff.baseRotation + puff.spinRate * (float) age;
                float cosine = (float) Math.cos(angle);
                float sine = (float) Math.sin(angle);
                float rx = work.right.x;
                float ry = work.right.y;
                float rz = work.right.z;
                float ux = work.up.x;
                float uy = work.up.y;
                float uz = work.up.z;
                work.rotRight.set(rx * cosine + ux * sine, ry * cosine + uy * sine,
                        rz * cosine + uz * sine);
                work.rotUp.set(ux * cosine - rx * sine, uy * cosine - ry * sine,
                        uz * cosine - rz * sine);
                float alpha = (0.55f + 0.31f * WingWakeRenderer.smooth(0f, 2f, (float) age))
                        * (1f - WingWakeRenderer.smooth(0.28f, 1f, life)) * rangeFade;
                if (farLod) {
                    alpha *= 1.12f;
                }
                if (nearFade) {
                    double dx = (float) cameraX - localX;
                    double dy = (float) cameraY - localY;
                    double dz = (float) cameraZ - localZ;
                    double distToCamera = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    alpha *= WingWakeRenderer.smooth(1.8f, 2.8f, (float) distToCamera);
                }
                alpha = Math.clamp(alpha, 0f, 1f);
                if (alpha <= 0.004f) {
                    continue;
                }
                quad(vertices, pose, localX, localY, localZ, work.rotRight, work.rotUp,
                        radius, red, green, blue, Math.round(255f * alpha));
            }
        }
    }

    private static void quad(VertexConsumer vertices, PoseStack.Pose pose,
                             float x, float y, float z, Vector3f right, Vector3f up,
                             float radius, int red, int green, int blue, int alpha) {
        vertex(vertices, pose, x - right.x * radius - up.x * radius,
                y - right.y * radius - up.y * radius,
                z - right.z * radius - up.z * radius, red, green, blue, alpha, 0f, 1f);
        vertex(vertices, pose, x + right.x * radius - up.x * radius,
                y + right.y * radius - up.y * radius,
                z + right.z * radius - up.z * radius, red, green, blue, alpha, 1f, 1f);
        vertex(vertices, pose, x + right.x * radius + up.x * radius,
                y + right.y * radius + up.y * radius,
                z + right.z * radius + up.z * radius, red, green, blue, alpha, 1f, 0f);
        vertex(vertices, pose, x - right.x * radius + up.x * radius,
                y - right.y * radius + up.y * radius,
                z - right.z * radius + up.z * radius, red, green, blue, alpha, 0f, 0f);
    }

    private static void vertex(VertexConsumer vertices, PoseStack.Pose pose, float x, float y,
                               float z, int red, int green, int blue, int alpha, float u,
                               float v) {
        vertices.addVertex(pose, x, y, z)
                .setColor(red, green, blue, alpha)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightCoordsUtil.FULL_BRIGHT)
                .setNormal(pose, 0f, 1f, 0f);
    }

    private static boolean nearCameraFade(ProxyRenderState<?> state) {
        Minecraft client = Minecraft.getInstance();
        return client != null && client.options.getCameraType().isFirstPerson()
                && client.player != null && client.getCameraEntity() == client.player
                && state.entity != null && state.entity.getFirstPassenger() == client.player;
    }

    /**
     * Bakes the procedural 64x64 cloud puff: six overlapping soft lobes, a smooth radial boundary
     * that reaches exactly zero alpha at radius 1.0, and subtle upper/core luminance shading.
     */
    static void ensureTexture(Minecraft client) {
        if (client == null) {
            return;
        }
        if (textureRegistered
                && client.getTextureManager().getTexture(SMOKE_PUFF_TEXTURE) != null) {
            return;
        }
        try {
            NativeImage image = new NativeImage(NativeImage.Format.RGBA,
                    TEXTURE_SIZE, TEXTURE_SIZE, false);
            for (int y = 0; y < TEXTURE_SIZE; y++) {
                for (int x = 0; x < TEXTURE_SIZE; x++) {
                    float nx = (x + 0.5f) / TEXTURE_SIZE * 2f - 1f;
                    float ny = (y + 0.5f) / TEXTURE_SIZE * 2f - 1f;
                    float coverage = 0f;
                    for (float[] lobe : LOBES) {
                        float dx = nx - lobe[0];
                        float dy = ny - lobe[1];
                        float distance = (float) Math.sqrt(dx * dx + dy * dy) / lobe[2];
                        coverage += 1f - WingWakeRenderer.smooth(0f, 1f, distance);
                    }
                    coverage = Math.min(1f, coverage);
                    float radial = 1f - WingWakeRenderer.smooth(0.86f, 1f,
                            (float) Math.sqrt(nx * nx + ny * ny));
                    float alpha = Math.clamp(coverage * radial, 0f, 1f);
                    if (alpha <= 0.003f) {
                        image.setPixelABGR(x, y, 0);
                        continue;
                    }
                    float shade = 0.84f + 0.16f * Math.clamp(
                            0.55f - ny * 0.30f + coverage * 0.30f, 0f, 1f);
                    int channel = Math.round(255f * shade);
                    int alphaByte = Math.round(255f * alpha);
                    image.setPixelABGR(x, y, (alphaByte << 24) | (channel << 16)
                            | (channel << 8) | channel);
                }
            }
            DynamicTexture texture = new DynamicTexture(() -> "flyme_smoke_puff", image);
            texture.upload();
            client.getTextureManager().register(SMOKE_PUFF_TEXTURE, texture);
            textureRegistered = true;
        } catch (RuntimeException exception) {
            textureRegistered = false;
        }
    }

    /** Per-render-thread scratch; zero per-frame allocation in the puff hot path. */
    private static final class Workspace {
        final Vector3f toCam = new Vector3f();
        final Vector3f right = new Vector3f();
        final Vector3f up = new Vector3f();
        final Vector3f rotRight = new Vector3f();
        final Vector3f rotUp = new Vector3f();
    }

    private static final class Layer {
        static final RenderType TRAIL = RenderTypes.beaconBeam(SMOKE_PUFF_TEXTURE, true);
    }
}
