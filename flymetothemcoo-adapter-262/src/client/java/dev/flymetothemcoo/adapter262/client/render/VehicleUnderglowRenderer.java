package dev.flymetothemcoo.adapter262.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyModelRenderPayload;
import dev.flymetothemcoo.adapter262.client.config.ClientSettings;
import dev.flymetothemcoo.adapter262.client.render.ProxyModelRenderer.ProxyRenderState;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBModel;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry.ClientProxyState;
import dev.flymetothemcoo.core.appearance.AmbientLightMode;
import dev.flymetothemcoo.core.appearance.AppearanceColorMath;
import dev.flymetothemcoo.core.appearance.VehicleAppearance;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;

/**
 * Ground-only chassis underbody soft glow (Phase 7A, four inset orb redesign in Issue 20).
 *
 * <p>The effect resolves the real model footprint so four radial flare quads are placed under the
 * inner chassis floor of any vehicle, regardless of model size. Orbs share the radial soft
 * quadratic-falloff flare texture and add pre-multiplied RGB, so their bright centres sit strictly
 * beneath the body and their falloff feathers onto the road without ever reading as a floating
 * rectangle / parking-space outline. AIR vehicles never render a chassis glow at all; their
 * ambient-light capability is rejected server-side.</p>
 *
 * <p>The effect stays client-only: no light blocks, particles, payloads or registry entries are
 * involved. All geometry is submitted through {@link SubmitNodeCollector#submitCustomGeometry}
 * with a Blaze3D glow pipeline; no raw OpenGL is used.</p>
 */
public final class VehicleUnderglowRenderer {
    private static final float GROUND_ORB_HEIGHT = 0.045f;
    private static final float DEFAULT_LOD_DISTANCE = 96.0f;
    private static final float MIN_FOOTPRINT_WIDTH = 0.7f;
    private static final float MAX_FOOTPRINT_WIDTH = 14.0f;
    private static final float MIN_FOOTPRINT_LENGTH = 1.4f;
    private static final float MAX_FOOTPRINT_LENGTH = 24.0f;

    private VehicleUnderglowRenderer() {
    }

    /**
     * World-space horizontal footprint of a model after the pack's {@code model.scale},
     * {@code model.yaw_offset} and {@code model.origin_offset}, in vehicle-local blocks.
     */
    record Footprint(float minX, float maxX, float minZ, float maxZ, float minY) {
        float width() {
            return maxX - minX;
        }

        float length() {
            return maxZ - minZ;
        }
    }

    /**
     * Four inset underbody orb positions plus their feathered radii, all derived from the model
     * footprint so any vehicle size gets a proportionally correct layout.
     */
    record OrbLayout(float centerX, float centerZ, float insetX, float insetZ,
                     float radiusX, float radiusZ) {
    }

    static void submit(ClientProxyState proxyState, ProxyRenderState<?> state, PoseStack stack,
                       SubmitNodeCollector collector, Vec3 camera, BBModel model) {
        if (proxyState == null || proxyState.config == null || !proxyState.hasTelemetry
                || camera == null) {
            return;
        }
        if (proxyState.config.airplane()) {
            return; // AIR vehicles never render chassis ambient light.
        }
        VehicleAppearance appearance = proxyState.appearance;
        if (appearance == null || !appearance.ambientEnabled()
                || appearance.ambientMode() == AmbientLightMode.OFF) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.level == null
                || !proxyState.shouldRenderCustomLights(client)) {
            return;
        }
        if (isFirstPersonHiddenSelf(client, state, model)) {
            return;
        }
        float lodDistance = DEFAULT_LOD_DISTANCE;
        if (proxyState.actuatorConfig.lights().enabled()) {
            lodDistance = proxyState.actuatorConfig.lights().lodDistance();
        }
        lodDistance *= ClientSettings.get().lodDistanceScale();
        if (state.distanceToCameraSq > lodDistance * lodDistance) {
            return;
        }
        double timeSeconds = (client.level.getGameTime()
                + Math.clamp(state.partialTick, 0f, 1f)) / 20.0;
        int rgb = AppearanceColorMath.resolveAmbientRgb(appearance, timeSeconds);
        float alpha = AppearanceColorMath.resolveAmbientAlpha(appearance, timeSeconds);
        if (alpha <= 0.01f) {
            return;
        }
        float fade = 1f;
        if (!proxyState.onGround) {
            fade = 1f - WingWakeRenderer.smooth(0.05, 1.5,
                    proxyState.lightState.terrainDistance());
        }
        float totalAlpha = alpha * Math.max(0f, Math.min(1f, fade));
        if (totalAlpha <= 0.01f) {
            return;
        }
        Footprint footprint = resolveFootprint(model, proxyState.modelRender,
                state.modelScale, proxyState.config.hitboxWidth(), false);
        OrbLayout orbs = computeGroundOrbs(footprint);
        float scale = Math.clamp(totalAlpha * 0.62f, 0f, 1f);
        VehicleLightRenderer.ensureTextures(client);
        collector.submitCustomGeometry(stack,
                GlowRenderTypes.glow(VehicleLightRenderer.FLARE_TEXTURE),
                (pose, vertices) -> {
                    orb(vertices, pose, orbs.centerX() - orbs.insetX(),
                            orbs.centerZ() - orbs.insetZ(), orbs.radiusX(), orbs.radiusZ(),
                            rgb, scale);
                    orb(vertices, pose, orbs.centerX() + orbs.insetX(),
                            orbs.centerZ() - orbs.insetZ(), orbs.radiusX(), orbs.radiusZ(),
                            rgb, scale);
                    orb(vertices, pose, orbs.centerX() - orbs.insetX(),
                            orbs.centerZ() + orbs.insetZ(), orbs.radiusX(), orbs.radiusZ(),
                            rgb, scale);
                    orb(vertices, pose, orbs.centerX() + orbs.insetX(),
                            orbs.centerZ() + orbs.insetZ(), orbs.radiusX(), orbs.radiusZ(),
                            rgb, scale);
                });
    }

    private static boolean isFirstPersonHiddenSelf(Minecraft client, ProxyRenderState<?> state,
                                                   BBModel model) {
        return model != null && model.meta.hideInFirstPerson
                && client.options.getCameraType().isFirstPerson()
                && client.player != null && client.getCameraEntity() == client.player
                && state.entity != null && state.entity.getFirstPassenger() == client.player;
    }

    /**
     * Resolves the four horizontal model corners through the exact same transform order as
     * {@link ProxyModelRenderer}: {@code scale -> Axis.YP(yaw_offset) -> origin_offset}. Extents are
     * clamped to sane physical bounds so a malformed model can never emit kilometre-wide quads.
     *
     * <p>Package-private for the geometry regression test.</p>
     */
    static Footprint resolveFootprint(BBModel model, ProxyModelRenderPayload modelRender,
                                      float modelScale, float fallbackWidth, boolean airplane) {
        float widthInput = Float.isFinite(fallbackWidth) ? Math.max(0.1f, fallbackWidth) : 1.0f;
        if (model != null && Float.isFinite(model.minX) && Float.isFinite(model.maxX)
                && Float.isFinite(model.minZ) && Float.isFinite(model.maxZ)
                && model.maxX > model.minX && model.maxZ > model.minZ) {
            float scale = Float.isFinite(modelScale) && modelScale > 0f ? modelScale : 1f;
            ProxyModelRenderPayload render = modelRender == null
                    ? ProxyModelRenderPayload.DEFAULT : modelRender;
            double yaw = Math.toRadians(render.yawOffset());
            float cosine = (float) Math.cos(yaw);
            float sine = (float) Math.sin(yaw);
            float modelMinX = model.minX * scale;
            float modelMaxX = model.maxX * scale;
            float modelMinZ = model.minZ * scale;
            float modelMaxZ = model.maxZ * scale;
            // Axis.YP: x' = cos*x + sin*z, z' = -sin*x + cos*z.
            float x0 = cosine * modelMinX + sine * modelMinZ;
            float z0 = -sine * modelMinX + cosine * modelMinZ;
            float x1 = cosine * modelMaxX + sine * modelMinZ;
            float z1 = -sine * modelMaxX + cosine * modelMinZ;
            float x2 = cosine * modelMaxX + sine * modelMaxZ;
            float z2 = -sine * modelMaxX + cosine * modelMaxZ;
            float x3 = cosine * modelMinX + sine * modelMaxZ;
            float z3 = -sine * modelMinX + cosine * modelMaxZ;
            float rawMinX = Math.min(Math.min(x0, x1), Math.min(x2, x3)) + render.originX();
            float rawMaxX = Math.max(Math.max(x0, x1), Math.max(x2, x3)) + render.originX();
            float rawMinZ = Math.min(Math.min(z0, z1), Math.min(z2, z3)) + render.originZ();
            float rawMaxZ = Math.max(Math.max(z0, z1), Math.max(z2, z3)) + render.originZ();
            float minY = render.originY() + scale * model.minY;
            if (Float.isFinite(rawMinX) && Float.isFinite(rawMaxX)
                    && Float.isFinite(rawMinZ) && Float.isFinite(rawMaxZ)
                    && Float.isFinite(minY)) {
                float centerX = (rawMinX + rawMaxX) * 0.5f;
                float centerZ = (rawMinZ + rawMaxZ) * 0.5f;
                float halfWidth = Math.clamp((rawMaxX - rawMinX) * 0.5f,
                        MIN_FOOTPRINT_WIDTH * 0.5f, MAX_FOOTPRINT_WIDTH * 0.5f);
                float halfLength = Math.clamp((rawMaxZ - rawMinZ) * 0.5f,
                        MIN_FOOTPRINT_LENGTH * 0.5f, MAX_FOOTPRINT_LENGTH * 0.5f);
                return new Footprint(centerX - halfWidth, centerX + halfWidth,
                        centerZ - halfLength, centerZ + halfLength,
                        Math.clamp(minY, -8f, 8f));
            }
        }
        float halfWidth = widthInput * 0.5f;
        float length = airplane
                ? Math.max(1.4f, widthInput * 1.3f)
                : Math.max(2.0f, widthInput * 1.9f);
        return new Footprint(-halfWidth, halfWidth, -length * 0.5f, length * 0.5f, 0f);
    }

    /**
     * Pure four-orb layout shared with the geometry regression test. Each orb sits at the centre
     * of one chassis quadrant, strictly inside the footprint, with radii proportional to the
     * vehicle so compact coupes, standard sports cars, tall off-roaders and long trucks all read
     * the same.
     */
    static OrbLayout computeGroundOrbs(Footprint footprint) {
        float centerX = (footprint.minX() + footprint.maxX()) * 0.5f;
        float centerZ = (footprint.minZ() + footprint.maxZ()) * 0.5f;
        float halfW = footprint.width() * 0.5f;
        float halfL = footprint.length() * 0.5f;
        return new OrbLayout(centerX, centerZ,
                halfW * 0.48f, halfL * 0.46f,
                Math.clamp(halfW * 0.85f, 0.52f, 2.0f),
                Math.clamp(halfL * 0.60f, 0.62f, 2.4f));
    }

    /** Emits one horizontal radial flare quad centred on {@code (x, z)}. */
    private static void orb(VertexConsumer vertices, PoseStack.Pose pose, float x, float z,
                            float radiusX, float radiusZ, int rgb, float scale) {
        float minX = x - radiusX;
        float maxX = x + radiusX;
        float minZ = z - radiusZ;
        float maxZ = z + radiusZ;
        float red = Math.clamp(AppearanceColorMath.red(rgb) / 255f * scale, 0f, 1f);
        float green = Math.clamp(AppearanceColorMath.green(rgb) / 255f * scale, 0f, 1f);
        float blue = Math.clamp(AppearanceColorMath.blue(rgb) / 255f * scale, 0f, 1f);
        int packedRed = Math.round(red * 255f);
        int packedGreen = Math.round(green * 255f);
        int packedBlue = Math.round(blue * 255f);
        vertex(vertices, pose, minX, GROUND_ORB_HEIGHT, minZ,
                packedRed, packedGreen, packedBlue, 0f, 0f);
        vertex(vertices, pose, maxX, GROUND_ORB_HEIGHT, minZ,
                packedRed, packedGreen, packedBlue, 1f, 0f);
        vertex(vertices, pose, maxX, GROUND_ORB_HEIGHT, maxZ,
                packedRed, packedGreen, packedBlue, 1f, 1f);
        vertex(vertices, pose, minX, GROUND_ORB_HEIGHT, maxZ,
                packedRed, packedGreen, packedBlue, 0f, 1f);
    }

    private static void vertex(VertexConsumer vertices, PoseStack.Pose pose, float x, float y,
                               float z, int red, int green, int blue, float u, float v) {
        // LIGHTNING is SRC_ALPHA, ONE and the flare texture bakes its radial falloff into
        // premultiplied RGB, so the vertex alpha stays fully opaque (same convention as the light
        // flare pass).
        vertices.addVertex(pose, x, y, z)
                .setColor(red, green, blue, 255)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightCoordsUtil.FULL_BRIGHT)
                .setNormal(pose, 0f, 1f, 0f);
    }
}
