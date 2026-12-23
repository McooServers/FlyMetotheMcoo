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
 * Ground-only chassis underbody soft glow (Phase 7A, dual side strips since Issue 21).
 *
 * <p>The effect resolves the real model footprint and lays one feathered glow strip under each
 * rocker panel, spanning between the wheel arches. The procedural strip texture is transparent at
 * both transverse edges and at both longitudinal tips, so the light reads as a soft underbody
 * wash rather than four radial orbs or a floating parking-space outline. The strip height is
 * adaptive: it starts at a strictly-above-one-pixel clearance and adds a bounded lift while the
 * body pitches/rolls under braking, acceleration or cornering so a low-slung race car can never
 * sink its glow into the ground block.</p>
 *
 * <p>AIR vehicles never render a chassis glow at all; their ambient-light capability is rejected
 * server-side.</p>
 *
 * <p>The effect stays client-only: no light blocks, particles, payloads or registry entries are
 * involved. All geometry is submitted through {@link SubmitNodeCollector#submitCustomGeometry}
 * with a Blaze3D glow pipeline; no raw OpenGL is used.</p>
 */
public final class VehicleUnderglowRenderer {
    /** Strictly above one Minecraft pixel (1/16 = 0.0625) plus an anti-z-fighting margin. */
    static final float MIN_GROUND_CLEARANCE = 0.072f;
    /** Flat-ground clearance cap for tall off-roaders so their glow never floats visibly. */
    private static final float MAX_FLAT_CLEARANCE = 0.14f;
    /** Bounded suspension-tilt compensation for braking squat / body roll. */
    private static final float MAX_TILT_LIFT = 0.10f;
    /** Absolute strip-height ceiling, including the tilt lift. */
    private static final float MAX_STRIP_HEIGHT = 0.22f;
    private static final float STRIP_LENGTH_FACTOR = 0.76f;
    private static final float STRIP_EDGE_FACTOR = 0.92f;
    private static final float DEFAULT_LOD_DISTANCE = 96.0f;
    private static final float MIN_FOOTPRINT_WIDTH = 0.7f;
    private static final float MAX_FOOTPRINT_WIDTH = 14.0f;
    private static final float MIN_FOOTPRINT_LENGTH = 1.4f;
    private static final float MAX_FOOTPRINT_LENGTH = 24.0f;
    /** Dedicated 64x64 strip: transverse soft glow x longitudinal rounded-tip fade. */
    static final Identifier UNDERGLOW_STRIP_TEXTURE = Identifier.fromNamespaceAndPath(
            FlyMeToTheMcoo.MOD_ID, "dynamic/underglow_strip");
    private static final int STRIP_TEXTURE_SIZE = 64;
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

    /**
     * Left/right side-strip extents and shared height. Both strips share {@code minZ/maxZ}; the
     * left strip spans {@code [leftMinX, leftMaxX]} and the right one
     * {@code [rightMinX, rightMaxX]}, mirror-symmetric around the footprint centre.
     */
    record SideStripLayout(float leftMinX, float leftMaxX, float rightMinX, float rightMaxX,
                           float minZ, float maxZ, float y) {
        float leftWidth() {
            return leftMaxX - leftMinX;
        }

        float rightWidth() {
            return rightMaxX - rightMinX;
        }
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
        float pitchDeg = bodyTiltDegrees(proxyState, state.partialTick, true, state.pitch);
        float rollDeg = bodyTiltDegrees(proxyState, state.partialTick, false, state.roll);
        Footprint footprint = resolveFootprint(model, proxyState.modelRender,
                state.modelScale, proxyState.config.hitboxWidth(), false);
        SideStripLayout strips = computeSideStrips(footprint, pitchDeg, rollDeg);
        float scale = Math.clamp(totalAlpha * 0.82f, 0f, 1f);
        ensureStripTexture(client);
        collector.submitCustomGeometry(stack,
                GlowRenderTypes.glow(UNDERGLOW_STRIP_TEXTURE),
                (pose, vertices) -> {
                    strip(vertices, pose, strips.leftMinX(), strips.leftMaxX(),
                            strips.minZ(), strips.maxZ(), strips.y(), rgb, scale);
                    strip(vertices, pose, strips.rightMinX(), strips.rightMaxX(),
                            strips.minZ(), strips.maxZ(), strips.y(), rgb, scale);
                });
    }

    /**
     * Prefers the smoothed dynamic body attitude (suspension squat / body roll only) so a car
     * parked on a slope does not lift its ground glow by the terrain angle itself. Falls back to
     * the full render attitude when ground telemetry is unavailable.
     */
    private static float bodyTiltDegrees(ClientProxyState proxyState, float partialTick,
                                         boolean pitchAxis, float fallbackDegrees) {
        if (proxyState.hasGroundTelemetry && proxyState.groundTelemetry.isInitialized()) {
            float dynamic = pitchAxis
                    ? proxyState.groundTelemetry.bodyPitchDynDeg(partialTick)
                    : proxyState.groundTelemetry.bodyRollDynDeg(partialTick);
            if (Float.isFinite(dynamic)) {
                return dynamic;
            }
        }
        return Float.isFinite(fallbackDegrees) ? fallbackDegrees : 0f;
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
     * Pure dual-side-strip layout shared with the geometry regression test.
     *
     * <p>Each strip hugs one rocker-panel edge ({@code edgeX = halfW * 0.92}) and feathers both
     * inward under the skirt and outward onto the road. The strips span 76% of the footprint
     * length, ending well inside the bumpers, so they never form a parking-space rectangle.</p>
     *
     * <p>Height: the flat-ground base clears one full Minecraft pixel ({@link
     * #MIN_GROUND_CLEARANCE} = 0.072 > 1/16) plus the model's authored {@code minY}; tall models
     * are capped at 0.14 so the glow stays under the chassis. A bounded tilt lift (max 0.10)
     * compensates brake dive / acceleration squat / body roll, with an absolute 0.22 ceiling.</p>
     */
    static SideStripLayout computeSideStrips(Footprint footprint, float pitchDeg, float rollDeg) {
        float centerX = (footprint.minX() + footprint.maxX()) * 0.5f;
        float centerZ = (footprint.minZ() + footprint.maxZ()) * 0.5f;
        float halfW = footprint.width() * 0.5f;
        float halfL = footprint.length() * 0.5f;
        float edgeX = halfW * STRIP_EDGE_FACTOR;
        float inward = Math.clamp(halfW * 0.42f, 0.25f, 0.70f);
        float outward = Math.clamp(halfW * 0.45f, 0.32f, 0.62f);
        float stripHalfLen = halfL * STRIP_LENGTH_FACTOR;
        float baseY = Math.clamp(footprint.minY() + MIN_GROUND_CLEARANCE,
                MIN_GROUND_CLEARANCE, MAX_FLAT_CLEARANCE);
        float sinPitch = Math.abs((float) Math.sin(Math.toRadians(
                Float.isFinite(pitchDeg) ? pitchDeg : 0f)));
        float sinRoll = Math.abs((float) Math.sin(Math.toRadians(
                Float.isFinite(rollDeg) ? rollDeg : 0f)));
        float tiltDrop = stripHalfLen * sinPitch + (edgeX + outward) * sinRoll;
        float y = Math.clamp(baseY + Math.min(MAX_TILT_LIFT, tiltDrop),
                MIN_GROUND_CLEARANCE, MAX_STRIP_HEIGHT);
        return new SideStripLayout(
                centerX - edgeX - outward, centerX - edgeX + inward,
                centerX + edgeX - inward, centerX + edgeX + outward,
                centerZ - stripHalfLen, centerZ + stripHalfLen, y);
    }

    /** Emits one horizontal side strip quad with the soft transverse/tip texture. */
    private static void strip(VertexConsumer vertices, PoseStack.Pose pose,
                              float minX, float maxX, float minZ, float maxZ, float y,
                              int rgb, float scale) {
        float red = Math.clamp(AppearanceColorMath.red(rgb) / 255f * scale, 0f, 1f);
        float green = Math.clamp(AppearanceColorMath.green(rgb) / 255f * scale, 0f, 1f);
        float blue = Math.clamp(AppearanceColorMath.blue(rgb) / 255f * scale, 0f, 1f);
        int packedRed = Math.round(red * 255f);
        int packedGreen = Math.round(green * 255f);
        int packedBlue = Math.round(blue * 255f);
        vertex(vertices, pose, minX, y, minZ,
                packedRed, packedGreen, packedBlue, 0f, 0f);
        vertex(vertices, pose, maxX, y, minZ,
                packedRed, packedGreen, packedBlue, 1f, 0f);
        vertex(vertices, pose, maxX, y, maxZ,
                packedRed, packedGreen, packedBlue, 1f, 1f);
        vertex(vertices, pose, minX, y, maxZ,
                packedRed, packedGreen, packedBlue, 0f, 1f);
    }

    private static void vertex(VertexConsumer vertices, PoseStack.Pose pose, float x, float y,
                               float z, int red, int green, int blue, float u, float v) {
        // LIGHTNING is SRC_ALPHA, ONE and the strip texture bakes its soft falloff into
        // premultiplied RGB, so the vertex alpha stays fully opaque (same convention as the light
        // flare pass).
        vertices.addVertex(pose, x, y, z)
                .setColor(red, green, blue, 255)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightCoordsUtil.FULL_BRIGHT)
                .setNormal(pose, 0f, 1f, 0f);
    }

    /**
     * Creates/registers the 64x64 dual-strip glow texture. Transverse profile is a smooth cubic
     * window peaking at u=0.5 and reaching exact zero at both u edges; longitudinal profile is a
     * bright body with cosine-smoothed rounded tips. All falloff is baked into premultiplied RGB
     * with alpha 255, matching {@link GlowRenderTypes}' LIGHTNING blend.
     */
    static void ensureStripTexture(Minecraft client) {
        if (stripTextureRegistered
                && client.getTextureManager().getTexture(UNDERGLOW_STRIP_TEXTURE) != null) {
            return;
        }
        try {
            NativeImage image = new NativeImage(NativeImage.Format.RGBA, STRIP_TEXTURE_SIZE,
                    STRIP_TEXTURE_SIZE, false);
            for (int y = 0; y < STRIP_TEXTURE_SIZE; y++) {
                float v = (y + 0.5f) / STRIP_TEXTURE_SIZE;
                float tip = tipFade(v);
                for (int x = 0; x < STRIP_TEXTURE_SIZE; x++) {
                    float u = (x + 0.5f) / STRIP_TEXTURE_SIZE;
                    int value = Math.round(255f * transverseFade(u) * tip);
                    image.setPixelABGR(x, y,
                            0xFF000000 | (value << 16) | (value << 8) | value);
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

    private static float transverseFade(float u) {
        float distance = 1f - Math.abs(2f * Math.clamp(u, 0f, 1f) - 1f);
        float smooth = distance * distance * (3f - 2f * distance);
        return smooth * smooth;
    }

    private static float tipFade(float v) {
        if (v <= 0.16f || v >= 0.84f) {
            return 0f;
        }
        float t = (v - 0.16f) / 0.68f;
        float rise = cosineRamp(t / 0.22f);
        float fall = 1f - cosineRamp((t - 0.78f) / 0.22f);
        return rise * fall;
    }

    private static float cosineRamp(float value) {
        float t = Math.clamp(value, 0f, 1f);
        return 0.5f - 0.5f * (float) Math.cos(Math.PI * t);
    }
}
