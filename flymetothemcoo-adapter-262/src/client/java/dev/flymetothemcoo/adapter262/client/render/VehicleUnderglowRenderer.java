package dev.flymetothemcoo.adapter262.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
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
 * Universal chassis / belly ambient glow (Phase 7A).
 *
 * <p>Renders soft additive quads directly in world space under the proxy origin, so they follow
 * the body yaw/pitch/roll and terrain slope without touching any model geometry. The effect is
 * client-only: no light blocks, particles, payloads or registry entries are involved.</p>
 */
public final class VehicleUnderglowRenderer {
    private static final float GROUND_HEIGHT = 0.06f;
    private static final float AIR_HEIGHT = -0.15f;
    private static final float DEFAULT_LOD_DISTANCE = 96.0f;

    private VehicleUnderglowRenderer() {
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
        float fade = 1f;
        boolean ground = !proxyState.config.airplane();
        if (ground && !proxyState.onGround) {
            fade = 1f - WingWakeRenderer.smooth(0.05, 1.5,
                    proxyState.lightState.terrainDistance());
        }
        float totalAlpha = alpha * Math.max(0f, Math.min(1f, fade));
        if (totalAlpha <= 0.01f) {
            return;
        }
        // The underglow reuses VehicleLightRenderer's dynamically-registered flare texture; packs
        // without a lights.json never initialize it elsewhere, so register it before submitting.
        VehicleLightRenderer.ensureTextures(client);
        float width = Math.max(0.7f, proxyState.config.hitboxWidth());
        if (ground) {
            float length = Math.max(2.0f, width * 1.9f);
            collector.submitCustomGeometry(stack, GlowRenderTypes.glow(
                    VehicleLightRenderer.FLARE_TEXTURE), (pose, vertices) -> {
                        // Three overlapping soft quads along +Z; each covers a third plus overlap.
                        float segment = length * 0.42f;
                        submitGroundQuad(vertices, pose, width, segment, -length * 0.30f,
                                rgb, totalAlpha);
                        submitGroundQuad(vertices, pose, width, segment, 0f, rgb, totalAlpha);
                        submitGroundQuad(vertices, pose, width, segment, length * 0.30f,
                                rgb, totalAlpha);
                    });
        } else {
            float bellyWidth = Math.max(0.6f, width * 0.85f);
            float bellyLength = Math.max(1.2f, width * 1.3f);
            collector.submitCustomGeometry(stack, GlowRenderTypes.glow(
                    VehicleLightRenderer.FLARE_TEXTURE), (pose, vertices) ->
                            submitAirQuad(vertices, pose, bellyWidth, bellyLength, rgb, totalAlpha));
        }
    }

    private static boolean isFirstPersonHiddenSelf(Minecraft client, ProxyRenderState<?> state,
                                                   BBModel model) {
        return model != null && model.meta.hideInFirstPerson
                && client.options.getCameraType().isFirstPerson()
                && client.player != null && client.getCameraEntity() == client.player
                && state.entity != null && state.entity.getFirstPassenger() == client.player;
    }

    private static void submitGroundQuad(VertexConsumer vertices, PoseStack.Pose pose,
                                         float width, float length, float centerZ,
                                         int rgb, float alpha) {
        float halfWidth = width * 0.5f;
        float halfLength = length * 0.5f;
        float y = GROUND_HEIGHT;
        // LIGHTNING is SRC_ALPHA, ONE and FLARE_TEXTURE is premultiplied radial falloff, so bake
        // the opacity into RGB and keep vertex alpha at 255 (same convention as submitFlare).
        float scale = Math.clamp(alpha * 0.78f, 0f, 1f);
        int red = Math.round(AppearanceColorMath.red(rgb) * scale);
        int green = Math.round(AppearanceColorMath.green(rgb) * scale);
        int blue = Math.round(AppearanceColorMath.blue(rgb) * scale);
        // Two triangles are illegal under the QUADS pipeline; emit two overlapping quads instead.
        // Winding is irrelevant because the glow pipeline disables face culling.
        addVertex(vertices, pose, -halfWidth, y, centerZ - halfLength, red, green, blue,
                255, 0f, 0f);
        addVertex(vertices, pose, halfWidth, y, centerZ - halfLength, red, green, blue,
                255, 1f, 0f);
        addVertex(vertices, pose, halfWidth, y, centerZ + halfLength, red, green, blue,
                255, 1f, 1f);
        addVertex(vertices, pose, -halfWidth, y, centerZ + halfLength, red, green, blue,
                255, 0f, 1f);
    }

    private static void submitAirQuad(VertexConsumer vertices, PoseStack.Pose pose,
                                      float width, float length, int rgb, float alpha) {
        float halfWidth = width * 0.5f;
        float halfLength = length * 0.5f;
        float y = AIR_HEIGHT;
        float scale = Math.clamp(alpha * 0.78f, 0f, 1f);
        int red = Math.round(AppearanceColorMath.red(rgb) * scale);
        int green = Math.round(AppearanceColorMath.green(rgb) * scale);
        int blue = Math.round(AppearanceColorMath.blue(rgb) * scale);
        addVertex(vertices, pose, -halfWidth, y, -halfLength, red, green, blue, 255,
                0f, 0f);
        addVertex(vertices, pose, halfWidth, y, -halfLength, red, green, blue, 255,
                1f, 0f);
        addVertex(vertices, pose, halfWidth, y, halfLength, red, green, blue, 255,
                1f, 1f);
        addVertex(vertices, pose, -halfWidth, y, halfLength, red, green, blue, 255,
                0f, 1f);
    }

    private static void addVertex(VertexConsumer vertices, PoseStack.Pose pose, float x, float y,
                                  float z, int red, int green, int blue, int alpha,
                                  float u, float v) {
        vertices.addVertex(pose, x, y, z)
                .setColor(red, green, blue, alpha)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightCoordsUtil.FULL_BRIGHT)
                .setNormal(pose, 0f, 1f, 0f);
    }
}
