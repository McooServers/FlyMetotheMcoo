package dev.flymetothemcoo.adapter262.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyModelRenderPayload;
import dev.flymetothemcoo.adapter262.client.config.ClientSettings;
import dev.flymetothemcoo.adapter262.client.render.ProxyModelRenderer.ProxyRenderState;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBModel;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry.ClientProxyState;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import dev.flymetothemcoo.core.appearance.AmbientLightMode;
import dev.flymetothemcoo.core.appearance.AppearanceColorMath;
import dev.flymetothemcoo.core.appearance.VehicleAppearance;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;

/**
 * Universal chassis / belly ambient glow (Phase 7A, full-perimeter redesign in Issue 18).
 *
 * <p>The old implementation emitted three circular flare quads sized to the hitbox width, so the
 * bright centre of each flare sat underneath the opaque body and the radial falloff had already
 * reached zero before the outer skirt. The redesign resolves the real model footprint and draws a
 * continuous neon strip ring: a wide ground spill plus a crisp under-skirt LED tube on all four
 * sides, and longitudinal belly / wing-root strips for aircraft.</p>
 *
 * <p>The effect stays client-only: no light blocks, particles, payloads or registry entries are
 * involved. All geometry is submitted through {@link SubmitNodeCollector#submitCustomGeometry}
 * with a Blaze3D glow pipeline; no raw OpenGL is used.</p>
 */
public final class VehicleUnderglowRenderer {
    /** Identifier of the procedurally generated 64x64 light-strip texture. */
    static final Identifier UNDERGLOW_STRIP_TEXTURE = Identifier.fromNamespaceAndPath(
            FlyMeToTheMcoo.MOD_ID, "dynamic/underglow_strip");
    private static final int STRIP_TEXTURE_SIZE = 64;
    private static final float GROUND_SPILL_HEIGHT = 0.045f;
    private static final float GROUND_CORE_HEIGHT = 0.11f;
    private static final float DEFAULT_LOD_DISTANCE = 96.0f;
    private static final float MIN_FOOTPRINT_WIDTH = 0.7f;
    private static final float MAX_FOOTPRINT_WIDTH = 14.0f;
    private static final float MIN_FOOTPRINT_LENGTH = 1.4f;
    private static final float MAX_FOOTPRINT_LENGTH = 24.0f;
    private static boolean stripTextureRegistered;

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

    static void submit(ClientProxyState proxyState, ProxyRenderState<?> state, PoseStack stack,
                       SubmitNodeCollector collector, Vec3 camera, BBModel model) {
        if (proxyState == null || proxyState.config == null || !proxyState.hasTelemetry
                || camera == null) {
            return;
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
        boolean ground = !proxyState.config.airplane();
        float fade = 1f;
        if (ground && !proxyState.onGround) {
            fade = 1f - WingWakeRenderer.smooth(0.05, 1.5,
                    proxyState.lightState.terrainDistance());
        }
        float totalAlpha = alpha * Math.max(0f, Math.min(1f, fade));
        if (totalAlpha <= 0.01f) {
            return;
        }
        Footprint footprint = resolveFootprint(model, proxyState.modelRender,
                state.modelScale, proxyState.config.hitboxWidth(), !ground);
        ensureStripTexture(client);
        collector.submitCustomGeometry(stack, GlowRenderTypes.glow(UNDERGLOW_STRIP_TEXTURE),
                (pose, vertices) -> {
                    if (ground) {
                        submitGroundRing(vertices, pose, footprint, rgb, totalAlpha);
                    } else {
                        submitAirStrips(vertices, pose, footprint, rgb, totalAlpha);
                    }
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

    private static void submitGroundRing(VertexConsumer vertices, PoseStack.Pose pose,
                                         Footprint footprint, int rgb, float alpha) {
        float width = footprint.width();
        float length = footprint.length();
        float spillOut = Math.clamp(Math.min(width, length) * 0.10f, 0.45f, 0.75f);
        float spillIn = 0.25f;
        float coreHalf = 0.14f;
        float spillScale = Math.clamp(alpha * 0.55f, 0f, 1f);
        float coreScale = Math.clamp(alpha * 0.92f, 0f, 1f);
        // Wide ground spill hugging the complete chassis perimeter. Neighbouring strips overlap
        // by spillOut at every corner so the ring reads as one continuous pool of light.
        strip(vertices, pose, footprint.minX() - spillOut, footprint.minX() + spillIn,
                footprint.minZ() - spillOut, footprint.maxZ() + spillOut,
                GROUND_SPILL_HEIGHT, rgb, spillScale, false);
        strip(vertices, pose, footprint.maxX() - spillIn, footprint.maxX() + spillOut,
                footprint.minZ() - spillOut, footprint.maxZ() + spillOut,
                GROUND_SPILL_HEIGHT, rgb, spillScale, false);
        strip(vertices, pose, footprint.minX() - spillOut, footprint.maxX() + spillOut,
                footprint.maxZ() - spillIn, footprint.maxZ() + spillOut,
                GROUND_SPILL_HEIGHT, rgb, spillScale, true);
        strip(vertices, pose, footprint.minX() - spillOut, footprint.maxX() + spillOut,
                footprint.minZ() - spillOut, footprint.minZ() + spillIn,
                GROUND_SPILL_HEIGHT, rgb, spillScale, true);
        // Crisp under-skirt LED tube, slightly inset/flush with the body edge.
        strip(vertices, pose, footprint.minX() - coreHalf, footprint.minX() + coreHalf,
                footprint.minZ() - coreHalf, footprint.maxZ() + coreHalf,
                GROUND_CORE_HEIGHT, rgb, coreScale, false);
        strip(vertices, pose, footprint.maxX() - coreHalf, footprint.maxX() + coreHalf,
                footprint.minZ() - coreHalf, footprint.maxZ() + coreHalf,
                GROUND_CORE_HEIGHT, rgb, coreScale, false);
        strip(vertices, pose, footprint.minX() - coreHalf, footprint.maxX() + coreHalf,
                footprint.maxZ() - coreHalf, footprint.maxZ() + coreHalf,
                GROUND_CORE_HEIGHT, rgb, coreScale, true);
        strip(vertices, pose, footprint.minX() - coreHalf, footprint.maxX() + coreHalf,
                footprint.minZ() - coreHalf, footprint.minZ() + coreHalf,
                GROUND_CORE_HEIGHT, rgb, coreScale, true);
    }

    private static void submitAirStrips(VertexConsumer vertices, PoseStack.Pose pose,
                                        Footprint footprint, int rgb, float alpha) {
        float y = Math.clamp(footprint.minY() - 0.08f, -0.35f, 0.15f);
        float centerX = (footprint.minX() + footprint.maxX()) * 0.5f;
        float centerZ = (footprint.minZ() + footprint.maxZ()) * 0.5f;
        float width = footprint.width();
        float length = footprint.length();
        float bellyHalf = Math.clamp(width * 0.12f, 0.18f, 0.75f);
        float bellyScale = Math.clamp(alpha * 0.82f, 0f, 1f);
        strip(vertices, pose, centerX - bellyHalf, centerX + bellyHalf,
                footprint.minZ(), footprint.maxZ(), y, rgb, bellyScale, false);
        if (width > 2.2f) {
            float rootHalf = Math.clamp(width * 0.05f, 0.10f, 0.35f);
            float rootLength = length * 0.42f;
            float rootCenterZ = centerZ + length * 0.05f;
            float offset = Math.min(width * 0.5f - rootHalf, width * 0.28f);
            float rootScale = Math.clamp(alpha * 0.48f, 0f, 1f);
            strip(vertices, pose, centerX - offset - rootHalf, centerX - offset + rootHalf,
                    rootCenterZ - rootLength * 0.5f, rootCenterZ + rootLength * 0.5f,
                    y, rgb, rootScale, false);
            strip(vertices, pose, centerX + offset - rootHalf, centerX + offset + rootHalf,
                    rootCenterZ - rootLength * 0.5f, rootCenterZ + rootLength * 0.5f,
                    y, rgb, rootScale, false);
        }
    }

    /**
     * Emits one horizontal strip quad. When {@code alongX} the strip runs along X, so the texture
     * u axis maps across Z and v runs along X; otherwise u maps across X and v runs along Z.
     */
    private static void strip(VertexConsumer vertices, PoseStack.Pose pose,
                              float minX, float maxX, float minZ, float maxZ, float y,
                              int rgb, float scale, boolean alongX) {
        if (Math.abs(maxX - minX) < 1.0e-4f || Math.abs(maxZ - minZ) < 1.0e-4f) {
            return;
        }
        float red = Math.clamp(AppearanceColorMath.red(rgb) / 255f * scale, 0f, 1f);
        float green = Math.clamp(AppearanceColorMath.green(rgb) / 255f * scale, 0f, 1f);
        float blue = Math.clamp(AppearanceColorMath.blue(rgb) / 255f * scale, 0f, 1f);
        int packedRed = Math.round(red * 255f);
        int packedGreen = Math.round(green * 255f);
        int packedBlue = Math.round(blue * 255f);
        if (alongX) {
            vertex(vertices, pose, minX, y, minZ, packedRed, packedGreen, packedBlue, 0f, 0f);
            vertex(vertices, pose, maxX, y, minZ, packedRed, packedGreen, packedBlue, 0f, 1f);
            vertex(vertices, pose, maxX, y, maxZ, packedRed, packedGreen, packedBlue, 1f, 1f);
            vertex(vertices, pose, minX, y, maxZ, packedRed, packedGreen, packedBlue, 1f, 0f);
        } else {
            vertex(vertices, pose, minX, y, minZ, packedRed, packedGreen, packedBlue, 0f, 0f);
            vertex(vertices, pose, maxX, y, minZ, packedRed, packedGreen, packedBlue, 1f, 0f);
            vertex(vertices, pose, maxX, y, maxZ, packedRed, packedGreen, packedBlue, 1f, 1f);
            vertex(vertices, pose, minX, y, maxZ, packedRed, packedGreen, packedBlue, 0f, 1f);
        }
    }

    private static void vertex(VertexConsumer vertices, PoseStack.Pose pose, float x, float y,
                               float z, int red, int green, int blue, float u, float v) {
        // LIGHTNING is SRC_ALPHA, ONE and the strip texture bakes its falloff into premultiplied
        // RGB, so the vertex alpha stays fully opaque (same convention as the light flare pass).
        vertices.addVertex(pose, x, y, z)
                .setColor(red, green, blue, 255)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightCoordsUtil.FULL_BRIGHT)
                .setNormal(pose, 0f, 1f, 0f);
    }

    /**
     * Registers the procedural 64x64 underglow strip texture. Safe to call every frame: the
     * texture-manager lookup short-circuits once the dynamic texture is live.
     */
    static void ensureStripTexture(Minecraft client) {
        if (client == null) {
            return;
        }
        if (stripTextureRegistered
                && client.getTextureManager().getTexture(UNDERGLOW_STRIP_TEXTURE) != null) {
            return;
        }
        try {
            NativeImage image = new NativeImage(NativeImage.Format.RGBA,
                    STRIP_TEXTURE_SIZE, STRIP_TEXTURE_SIZE, false);
            for (int y = 0; y < STRIP_TEXTURE_SIZE; y++) {
                for (int x = 0; x < STRIP_TEXTURE_SIZE; x++) {
                    float u = (x + 0.5f) / STRIP_TEXTURE_SIZE;
                    float v = (y + 0.5f) / STRIP_TEXTURE_SIZE;
                    float across = Math.abs(u - 0.5f) * 2f;
                    float core = Math.max(0f, 1f - across / 0.34f);
                    core *= core;
                    float spill = Math.max(0f, 1f - across);
                    spill = spill * spill * 0.55f;
                    float taper;
                    if (v < 0.12f) {
                        taper = 0.5f - 0.5f * (float) Math.cos(Math.PI * v / 0.12);
                    } else if (v > 0.88f) {
                        taper = 0.5f - 0.5f * (float) Math.cos(Math.PI * (1f - v) / 0.12);
                    } else {
                        taper = 1f;
                    }
                    float value = Math.clamp(Math.max(core, spill) * taper, 0f, 1f);
                    int channel = Math.round(255f * value);
                    image.setPixelABGR(x, y,
                            0xFF000000 | (channel << 16) | (channel << 8) | channel);
                }
            }
            DynamicTexture texture = new DynamicTexture(() -> "flyme_underglow_strip", image);
            texture.upload();
            client.getTextureManager().register(UNDERGLOW_STRIP_TEXTURE, texture);
            stripTextureRegistered = true;
        } catch (RuntimeException exception) {
            stripTextureRegistered = false;
        }
    }
}
