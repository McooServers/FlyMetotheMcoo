package dev.flymetothemcoo.adapter262.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.flymetothemcoo.adapter262.client.net.ClientModelCache;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBAnimationVariables;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBBone;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBFace;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBFaceContainer;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBModel;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBModelRenderer;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.LodSelection;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.ModelPartContext;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.ModelPartRenderHandler;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry.ClientProxyState;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.actuator.LightsConfig;
import dev.flymetothemcoo.core.appearance.LightCustomSlot;
import dev.flymetothemcoo.core.appearance.LightSlotClassifier;
import dev.flymetothemcoo.core.render.LightDefinition;
import dev.flymetothemcoo.core.render.LightEvaluator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Independent GPL-3.0 additive vehicle-light renderer.
 *
 * <p>The data contract mirrors the authored Civilian Aviation light sets: every light names a
 * model object, an optional model-space {@code center}, brightness conditions, and blendable
 * components with both {@code flare*} and {@code beam*} dimensions. The renderer is invoked from
 * {@link BBModelRenderer.ObjectRenderHook}, i.e. at the exact object-local pose inside the animated
 * bone graph. This matters for lamps on doors, gear and other moving parts: deriving the position
 * from a flat model-space coordinate a second time detaches them from their parent transform.</p>
 *
 * <p>No raw OpenGL. Flares and beams use a {@link GlowRenderTypes#ADDITIVE_GLOW
 * alpha-weighted additive emissive pipeline} ({@code BlendFunction.LIGHTNING}); lamp faces reuse the
 * model's own geometry with a solid-white texture. Flares use pre-multiplied radial RGB. Beams use
 * the solid texture with near-ring colours and a far-ring of {@code (0,0,0,0)}, so the cone fades
 * through vertex interpolation without depending on texture v-axis orientation. QUADS buffers only
 * ever receive four vertices per emitted quad.</p>
 */
public final class VehicleLightRenderer {
    static final Identifier FLARE_TEXTURE = Identifier.fromNamespaceAndPath(
            FlyMeToTheMcoo.MOD_ID, "dynamic/light_flare");
    private static final Identifier SOLID_TEXTURE = Identifier.fromNamespaceAndPath(
            FlyMeToTheMcoo.MOD_ID, "dynamic/light_solid");
    private static final int TEXTURE_SIZE = 32;
    private static final int BEAM_SEGMENTS = 16;
    private static final float BEAM_START_RADIUS = 0.15f;
    private static final float FLARE_SIZE_SCALE = 1.2f;
    private static final float BEAM_BRIGHTNESS_SCALE = 0.35f;
    private static final LightEvaluator.Brightness BRIGHTNESS = new LightEvaluator.Brightness();
    private static final Vector3f TOWARD_CAMERA = new Vector3f();
    private static final Vector3f RIGHT = new Vector3f();
    private static final Vector3f UP = new Vector3f();
    private static final Matrix4f INVERSE = new Matrix4f();
    // Render-thread scratch objects: light emission is sequential, so these remove the per-lamp
    // Vector3f allocations from the per-frame path without changing any visual math.
    private static final Vector3f SCRATCH_AXIS = new Vector3f();
    private static final Vector3f SCRATCH_CENTER = new Vector3f();
    private static final Vector3f SCRATCH_FLARE_CENTER = new Vector3f();
    private static final Vector3f SCRATCH_COMPONENT = new Vector3f();
    private static final Vector3f SCRATCH_DIRECTION = new Vector3f();
    private static final Vector3f SCRATCH_START = new Vector3f();
    private static final Vector3f SCRATCH_END = new Vector3f();
    private static final Vector3f SCRATCH_UP = new Vector3f();
    private static final Vector3f SCRATCH_SIDE = new Vector3f();
    private static final Vector3f SCRATCH_SIDE2 = new Vector3f();
    private static final Vector3f SCRATCH_RING0 = new Vector3f();
    private static final Vector3f SCRATCH_RING1 = new Vector3f();
    private static final Vector3f SCRATCH_RING2 = new Vector3f();
    private static final Vector3f SCRATCH_RING3 = new Vector3f();
    /** Parsed light list identity -> name index; the list itself is content-cache owned. */
    private static final Map<List<LightDefinition>, Map<String, List<LightDefinition>>> BY_NAME_CACHE =
            new WeakHashMap<>();
    /** Parsed light list identity -> per-light customization slot (immutable content cache). */
    private static final Map<List<LightDefinition>, Map<LightDefinition, LightCustomSlot>>
            CLASSIFY_CACHE = new WeakHashMap<>();
    private static boolean texturesRegistered;

    private VehicleLightRenderer() {
    }

    /** Creates the shared textures and registers the additive pipeline during client startup. */
    public static void init() {
        GlowRenderTypes.register();
        Minecraft client = Minecraft.getInstance();
        if (client != null) {
            ensureTextures(client);
            VehicleUnderglowRenderer.ensureStripTexture(client);
        }
    }

    private static boolean hasIndependentLight(List<LightDefinition> definitions) {
        for (LightDefinition light : definitions) {
            if (light != null && light.independent()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Starts one light pass and returns the hook that must be given to
     * {@link BBModelRenderer#renderWorldModel}. Returns {@code null} when the vehicle has no active
     * light set, so callers can skip the hook entirely.
     */
    public static BBModelRenderer.ObjectRenderHook begin(
            ClientProxyState proxyState, PoseStack matrixStack, DeferredRenderBuffer buffer,
            CameraRenderState cameraState, BBModel model, LodSelection selection,
            ModelPartContext context, ModelPartRenderHandler parts, float time, int packedLight,
            double entityX, double entityY, double entityZ, float partialTick) {
        if (proxyState == null || proxyState.config == null || model == null) {
            return null;
        }
        LightsConfig lights = proxyState.actuatorConfig.lights();
        if (!lights.enabled()) {
            return null;
        }
        List<LightDefinition> definitions = ClientModelCache.lightsFor(
                proxyState.config.actuators().lights().lightsSha256());
        if (definitions.isEmpty() || (!proxyState.lightsOn()
                && !hasIndependentLight(definitions))) {
            return null;
        }
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.level == null) {
            return null;
        }
        ensureTextures(client);
        float distanceSq = (float) cameraState.pos.distanceToSqr(entityX, entityY, entityZ);
        float lodDistance = lights.lodDistance();
        if (distanceSq > lodDistance * lodDistance) {
            return null;
        }
        int skyDarken = client.level.getSkyDarken();
        float darkness = 1f + 0.5f * Mth.clamp(skyDarken / 11f, 0f, 1f);
        return new LightPass(proxyState, definitions, buffer, packedLight, time, darkness,
                selection, context, parts);
    }

    /** Per-pass state; one instance per vehicle per frame, never shared across renders. */
    private static final class LightPass implements BBModelRenderer.ObjectRenderHook {
        private final ClientProxyState proxyState;
        private final List<LightDefinition> definitions;
        private final Map<String, List<LightDefinition>> byName;
        private final DeferredRenderBuffer buffer;
        private final int packedLight;
        private final float time;
        private final float darkness;
        private final float flightSpeedMps;
        private final LightEvaluator.GroundLightState groundLightState;
        private final LodSelection selection;
        private final ModelPartContext context;
        private final ModelPartRenderHandler parts;
        private final Vector3f cameraLocal = new Vector3f();
        private final boolean customLights;
        private final VehicleType vehicleType;
        private final Map<LightDefinition, LightCustomSlot> classification;

        private LightPass(ClientProxyState proxyState, List<LightDefinition> definitions,
                          DeferredRenderBuffer buffer, int packedLight, float time, float darkness,
                          LodSelection selection, ModelPartContext context,
                          ModelPartRenderHandler parts) {
            this.proxyState = proxyState;
            this.definitions = definitions;
            this.buffer = buffer;
            this.packedLight = packedLight;
            this.time = time;
            this.darkness = darkness;
            Minecraft client = Minecraft.getInstance();
            this.customLights = proxyState.shouldRenderCustomLights(client);
            this.vehicleType = proxyState.config != null && proxyState.config.airplane()
                    ? VehicleType.AIR : VehicleType.GROUND;
            this.classification = classifyCache(definitions);
            this.flightSpeedMps = proxyState.hasLiveTelemetry() && !proxyState.onGround
                    ? 20f * (float) Math.sqrt(proxyState.vx * proxyState.vx
                        + proxyState.vy * proxyState.vy + proxyState.vz * proxyState.vz) : 0f;
            this.groundLightState = new LightEvaluator.GroundLightState(
                    proxyState.groundBraking, proxyState.groundHandbraking,
                    proxyState.groundReversing, proxyState.groundTurnLeft,
                    proxyState.groundTurnRight, proxyState.groundHazard);
            this.selection = selection;
            this.context = context;
            this.parts = parts;
            this.byName = byNameIndex(definitions);
        }

        @Override
        public void onFaceContainer(BBModel model, BBFaceContainer container,
                                    PoseStack matrixStack, float ignoredTime, LodSelection ignored,
                                    ModelPartContext ignoredContext,
                                    ModelPartRenderHandler ignoredParts) {
            List<LightDefinition> matches = byName.get(container.getName().toLowerCase(Locale.ROOT));
            if (matches == null || matches.isEmpty()) {
                return;
            }
            Matrix4f matrix = matrixStack.last().pose();
            // EntityRenderDispatcher already translated by (entityPos - cameraPos), so the pose
            // maps model-local coordinates into camera space. The inverse origin is the camera in
            // this object's local space; feeding (cameraPos - entityPos) through the inverse would
            // add that translation twice and shift the flare's facing test.
            LightCameraAnchor.inverseOrigin(matrix, INVERSE, cameraLocal);
            Vector3f center = containerCenter(container);
            long tick = gameTick();

            for (LightDefinition light : matches) {
                if (!prepareLight(light, tick)) {
                    continue;
                }
                float brightness = BRIGHTNESS.brightness;
                int color = resolveLightColor(light);
                float red = ((color >> 16) & 0xFF) / 255f;
                float green = ((color >> 8) & 0xFF) / 255f;
                float blue = (color & 0xFF) / 255f;
                if (light.emissive()) {
                    renderLampFaces(container, matrix, red, green, blue, brightness);
                }
                emitComponents(light, matrix, center, red, green, blue, brightness);
            }
        }

        /**
         * Bone-anchored lights. The callback runs with the pose origin at the bone origin, so a
         * pack author can point {@code objectName} at a body group (for example {@code mustang2})
         * and hang two headlight flares/beams from {@code blendableComponents[].pos} without
         * splitting the vehicle model into per-lamp meshes.
         */
        @Override
        public void onBone(BBModel model, BBBone bone, PoseStack matrixStack, float ignoredTime,
                           LodSelection ignored, ModelPartContext ignoredContext,
                           ModelPartRenderHandler ignoredParts) {
            List<LightDefinition> matches = byName.get(bone.name.toLowerCase(Locale.ROOT));
            if (matches == null || matches.isEmpty()) {
                return;
            }
            Matrix4f matrix = matrixStack.last().pose();
            LightCameraAnchor.inverseOrigin(matrix, INVERSE, cameraLocal);
            long tick = gameTick();
            for (LightDefinition light : matches) {
                if (!prepareLight(light, tick)) {
                    continue;
                }
                float brightness = BRIGHTNESS.brightness;
                int color = resolveLightColor(light);
                float red = ((color >> 16) & 0xFF) / 255f;
                float green = ((color >> 8) & 0xFF) / 255f;
                float blue = (color & 0xFF) / 255f;
                for (LightDefinition.BlendableComponent component : light.blendableComponents()) {
                    boneComponentLocal(component.pos(), light.center(), SCRATCH_COMPONENT);
                    emitComponent(matrix, SCRATCH_COMPONENT, component,
                            red, green, blue, brightness);
                }
            }
        }

        /**
         * Applies the player's custom primary/accent slot color when the classifier allows it and
         * the appearance defines a color; otherwise the pack's factory color is preserved.
         */
        private int resolveLightColor(LightDefinition light) {
            if (!customLights || proxyState.appearance == null) {
                return light.colorRgb();
            }
            LightCustomSlot slot = classification.getOrDefault(light, LightCustomSlot.NONE);
            if (slot == LightCustomSlot.PRIMARY && proxyState.appearance.primaryLightRgb() >= 0) {
                return proxyState.appearance.primaryLightRgb();
            }
            if (slot == LightCustomSlot.ACCENT && proxyState.appearance.accentLightRgb() >= 0) {
                return proxyState.appearance.accentLightRgb();
            }
            return light.colorRgb();
        }

        /** Builds the object-name index once per parsed light list instead of once per frame. */
        private static Map<String, List<LightDefinition>> byNameIndex(
                List<LightDefinition> definitions) {
            Map<String, List<LightDefinition>> cached = BY_NAME_CACHE.get(definitions);
            if (cached != null) {
                return cached;
            }
            Map<String, List<LightDefinition>> index = new HashMap<>();
            for (LightDefinition light : definitions) {
                if (light != null) {
                    index.computeIfAbsent(light.objectName().toLowerCase(Locale.ROOT),
                            key -> new ArrayList<>(2)).add(light);
                }
            }
            BY_NAME_CACHE.put(definitions, index);
            return index;
        }

        /** Per-light customization slots are content-stable; classify once per parsed list. */
        private Map<LightDefinition, LightCustomSlot> classifyCache(
                List<LightDefinition> definitions) {
            Map<LightDefinition, LightCustomSlot> cached = CLASSIFY_CACHE.get(definitions);
            if (cached != null) {
                return cached;
            }
            Map<LightDefinition, LightCustomSlot> index =
                    new java.util.IdentityHashMap<>(definitions.size());
            for (LightDefinition light : definitions) {
                if (light != null) {
                    index.put(light, LightSlotClassifier.classify(light, vehicleType));
                }
            }
            CLASSIFY_CACHE.put(definitions, index);
            return index;
        }

        /** Applies the master/independent gate and brightness animations; false skips the light. */
        private boolean prepareLight(LightDefinition light, long tick) {
            if (!proxyState.lightsOn() && !light.independent()) {
                return false;
            }
            LightEvaluator.applyAnimations(light.brightnessAnimations(), BRIGHTNESS,
                    proxyState.lightsOn(), proxyState.lightState.nearGround(),
                    proxyState.lightState.terrainDistance(), fuelRatio(proxyState),
                    proxyState.gearDeployed(), proxyState.gearMoving, tick, flightSpeedMps,
                    groundLightState);
            return BRIGHTNESS.brightness > 0.01f;
        }

        /**
         * Face-container anchors keep the original CA semantics: without {@code center} the
         * component sits at the container centre; with {@code center} its {@code pos} is an
         * offset from the authored model-space pivot.
         */
        private void emitComponents(LightDefinition light, Matrix4f matrix, Vector3f base,
                                    float red, float green, float blue, float brightness) {
            float[] definedCenter = light.center();
            for (LightDefinition.BlendableComponent component : light.blendableComponents()) {
                float[] pos = component.pos();
                float offsetX = definedCenter == null ? 0f : pos[0] - definedCenter[0];
                float offsetY = definedCenter == null ? 0f : pos[1] - definedCenter[1];
                float offsetZ = definedCenter == null ? 0f : pos[2] - definedCenter[2];
                SCRATCH_COMPONENT.set(base.x + offsetX, base.y + offsetY, base.z + offsetZ);
                emitComponent(matrix, SCRATCH_COMPONENT, component, red, green, blue, brightness);
            }
        }

        private void emitComponent(Matrix4f matrix, Vector3f local,
                                   LightDefinition.BlendableComponent component,
                                   float red, float green, float blue, float brightness) {
            float[] axis = component.axis();
            submitFlare(matrix, local, axis, component.flareWidth(), component.flareHeight(),
                    red, green, blue, brightness);
            if (component.beamLength() > 0f && component.beamDiameter() > 0f
                    && darkness > 0.05f) {
                submitBeam(matrix, local, axis, component.beamLength(),
                        component.beamDiameter(), red, green, blue, brightness);
            }
        }

        private static long gameTick() {
            Minecraft client = Minecraft.getInstance();
            return client == null || client.level == null ? 0L : client.level.getGameTime();
        }

        private void renderLampFaces(BBFaceContainer container, Matrix4f matrix,
                                     float red, float green, float blue, float brightness) {
            VertexConsumer vertices = buffer.getBuffer(GlowRenderTypes.glow(SOLID_TEXTURE));
            float scale = Mth.clamp(brightness, 0f, 1f);
            int packedRed = Math.round(255f * Mth.clamp(red * scale, 0f, 1f));
            int packedGreen = Math.round(255f * Mth.clamp(green * scale, 0f, 1f));
            int packedBlue = Math.round(255f * Mth.clamp(blue * scale, 0f, 1f));
            for (BBFace face : container.getFaces()) {
                if (face.vertices.length != 4) {
                    continue;
                }
                for (BBFace.BBVertex vertex : face.vertices) {
                    vertices.addVertex(matrix, vertex.x, vertex.y, vertex.z)
                            .setColor(packedRed, packedGreen, packedBlue, 255)
                            .setUv(0.5f, 0.5f)
                            .setOverlay(OverlayTexture.NO_OVERLAY)
                            .setLight(LightCoordsUtil.FULL_BRIGHT)
                            .setNormal(0f, 1f, 0f);
                }
            }
        }

        /**
         * Physically-facing sprite disc. The authored {@code axis} gates the flare exactly like the
         * source contract: a lamp only glows toward the hemisphere it faces. This is why navigation
         * lights (axis +/-X) must not emit a beam, but still produce a billboard flare when seen
         * from their side.
         */
        private void submitFlare(Matrix4f matrix, Vector3f center, float[] axis,
                                 float flareWidth, float flareHeight, float red, float green,
                                 float blue, float brightness) {
            if (flareWidth <= 0f || flareHeight <= 0f) {
                return;
            }
            SCRATCH_AXIS.set(axis[0], axis[1], axis[2]);
            if (SCRATCH_AXIS.lengthSquared() < 1.0E-6f) {
                return;
            }
            SCRATCH_AXIS.normalize();
            // Recessed lamp housings swallow a flare emitted exactly at the authored center
            // (the Mustang tail cube protrudes one pixel past its lens). Pull it outward along
            // the authored axis with a size-proportional, bounded bias.
            float axisOffset = flareAxisOffset(flareWidth, flareHeight);
            Vector3f flareCenter = SCRATCH_FLARE_CENTER.set(center)
                    .add(SCRATCH_AXIS.x * axisOffset, SCRATCH_AXIS.y * axisOffset,
                            SCRATCH_AXIS.z * axisOffset);
            TOWARD_CAMERA.set(cameraLocal).sub(flareCenter);
            if (TOWARD_CAMERA.lengthSquared() < 1.0E-6f) {
                return;
            }
            TOWARD_CAMERA.normalize();
            float facing = SCRATCH_AXIS.dot(TOWARD_CAMERA);
            if (facing <= 0f) {
                return;
            }
            float alpha = brightness * (float) Math.pow(facing, 0.6) * (1f + 0.6f * darkness);
            alpha = Mth.clamp(alpha, 0f, 1f);
            if (alpha <= 0.01f) {
                return;
            }
            RIGHT.set(TOWARD_CAMERA).cross(0f, 1f, 0f);
            if (RIGHT.lengthSquared() < 1.0E-6f) {
                RIGHT.set(1f, 0f, 0f);
            }
            RIGHT.normalize();
            UP.set(RIGHT).cross(TOWARD_CAMERA).normalize();
            float width = flareWidth * FLARE_SIZE_SCALE;
            float height = flareHeight * FLARE_SIZE_SCALE;
            int packedRed = Math.round(255f * Mth.clamp(red * alpha, 0f, 1f));
            int packedGreen = Math.round(255f * Mth.clamp(green * alpha, 0f, 1f));
            int packedBlue = Math.round(255f * Mth.clamp(blue * alpha, 0f, 1f));
            VertexConsumer vertices = buffer.getBuffer(GlowRenderTypes.glow(FLARE_TEXTURE));
            addCorner(vertices, matrix, flareCenter, RIGHT, UP, -width, -height,
                    packedRed, packedGreen, packedBlue, 0f, 0f);
            addCorner(vertices, matrix, flareCenter, RIGHT, UP, width, -height,
                    packedRed, packedGreen, packedBlue, 1f, 0f);
            addCorner(vertices, matrix, flareCenter, RIGHT, UP, width, height,
                    packedRed, packedGreen, packedBlue, 1f, 1f);
            addCorner(vertices, matrix, flareCenter, RIGHT, UP, -width, height,
                    packedRed, packedGreen, packedBlue, 0f, 1f);
        }

        /**
         * Soft truncated cone. It is emitted as {@link #BEAM_SEGMENTS} independent quads (four
         * vertices each); mixing triangles into a QUADS consumer was the direct cause of the
         * mangled grey shards in the Round 8 screenshots. The near ring carries the light colour
         * and the far ring is exactly {@code (0,0,0,0)}; vertex interpolation provides the axial
         * fade with the solid texture, independent of texture v-axis convention.
         */
        private void submitBeam(Matrix4f matrix, Vector3f center, float[] axis,
                                float beamLength, float beamDiameter, float red, float green,
                                float blue, float brightness) {
            Vector3f direction = SCRATCH_DIRECTION.set(axis[0], axis[1], axis[2]);
            if (direction.lengthSquared() < 1.0E-6f) {
                return;
            }
            direction.normalize();
            Vector3f start = SCRATCH_START.set(direction).mul(0.02f).add(center);
            Vector3f end = SCRATCH_END.set(direction).mul(beamLength).add(center);
            Vector3f up = Math.abs(direction.y()) < 0.9f
                    ? SCRATCH_UP.set(0f, 1f, 0f) : SCRATCH_UP.set(1f, 0f, 0f);
            Vector3f side = SCRATCH_SIDE.set(up).cross(direction).normalize();
            Vector3f side2 = SCRATCH_SIDE2.set(direction).cross(side).normalize();
            float startRadius = BEAM_START_RADIUS;
            float endRadius = Math.max(0.001f, beamDiameter * 0.5f);
            float alpha = Mth.clamp(brightness * BEAM_BRIGHTNESS_SCALE * darkness, 0f, 1f);
            if (alpha <= 0.01f) {
                return;
            }
            int packedRed = Math.round(255f * Mth.clamp(red * alpha, 0f, 1f));
            int packedGreen = Math.round(255f * Mth.clamp(green * alpha, 0f, 1f));
            int packedBlue = Math.round(255f * Mth.clamp(blue * alpha, 0f, 1f));
            VertexConsumer vertices = buffer.getBuffer(GlowRenderTypes.glow(SOLID_TEXTURE));
            for (int i = 0; i < BEAM_SEGMENTS; i++) {
                float angle0 = (float) (Math.PI * 2.0 * i / BEAM_SEGMENTS);
                float angle1 = (float) (Math.PI * 2.0 * (i + 1) / BEAM_SEGMENTS);
                Vector3f p0 = ringPoint(start, side, side2, startRadius, angle0, SCRATCH_RING0);
                Vector3f p1 = ringPoint(start, side, side2, startRadius, angle1, SCRATCH_RING1);
                Vector3f q0 = ringPoint(end, side, side2, endRadius, angle0, SCRATCH_RING2);
                Vector3f q1 = ringPoint(end, side, side2, endRadius, angle1, SCRATCH_RING3);
                float u0 = i / (float) BEAM_SEGMENTS;
                float u1 = (i + 1) / (float) BEAM_SEGMENTS;
                addBeamVertex(vertices, matrix, p0, u0, 0f,
                        packedRed, packedGreen, packedBlue, 255);
                addBeamVertex(vertices, matrix, q0, u0, 1f, 0, 0, 0, 0);
                addBeamVertex(vertices, matrix, q1, u1, 1f, 0, 0, 0, 0);
                addBeamVertex(vertices, matrix, p1, u1, 0f,
                        packedRed, packedGreen, packedBlue, 255);
            }
        }

        private float fuelRatio(ClientProxyState state) {
            Minecraft client = Minecraft.getInstance();
            if (client.player == null || client.player.getVehicle() == null || state.config == null
                    || client.player.getVehicle().getId() != state.config.entityId()) {
                return 0f;
            }
            dev.flymetothemcoo.adapter262.VehicleNetworking.HudPayload hud =
                    dev.flymetothemcoo.adapter262.client.hud.VehicleHudState.payload();
            if (hud == null || hud.maxFuel() <= 0f) {
                return 0f;
            }
            return Mth.clamp(hud.fuel() / hud.maxFuel(), 0f, 1f);
        }
    }

    /**
     * Outward bias applied to a flare along its authored axis so a recessed lamp lens is not
     * swallowed by the opaque housing in front of it.
     *
     * <p>Proportional to the largest flare dimension with a hard floor for tiny cockpit
     * indicators and a ceiling for oversized beacons. Package-private for the regression test.</p>
     */
    static float flareAxisOffset(float flareWidth, float flareHeight) {
        float largest = Math.max(flareWidth, flareHeight);
        if (!Float.isFinite(largest) || largest <= 0f) {
            return 0.02f;
        }
        return Math.clamp(largest * 0.28f, 0.02f, 0.075f);
    }

    /**
     * Converts one authored component position into bone-local coordinates (P6-2).
     *
     * <p>With no authored {@code center}, {@code pos} is already relative to the bone origin and
     * is used as-is. With a {@code center}, the light set is authored in model space, so the
     * component's offset from that pivot is what belongs in bone-local space:
     * {@code pos - center}. Pure math, covered by {@code VehicleLightAnchorMathTest}.</p>
     */
    static float[] boneComponentLocal(float[] componentPos, float[] center) {
        if (componentPos == null || componentPos.length < 3) {
            return new float[] {0f, 0f, 0f};
        }
        if (center == null || center.length < 3) {
            return new float[] {componentPos[0], componentPos[1], componentPos[2]};
        }
        return new float[] {
                componentPos[0] - center[0],
                componentPos[1] - center[1],
                componentPos[2] - center[2]};
    }

    /** Allocation-free variant used by the per-frame bone hook. */
    static Vector3f boneComponentLocal(float[] componentPos, float[] center, Vector3f out) {
        if (componentPos == null || componentPos.length < 3) {
            return out.set(0f, 0f, 0f);
        }
        if (center == null || center.length < 3) {
            return out.set(componentPos[0], componentPos[1], componentPos[2]);
        }
        return out.set(componentPos[0] - center[0], componentPos[1] - center[1],
                componentPos[2] - center[2]);
    }

    private static Vector3f containerCenter(BBFaceContainer container) {
        float x = 0f;
        float y = 0f;
        float z = 0f;
        int count = 0;
        for (BBFace face : container.getFaces()) {
            for (BBFace.BBVertex vertex : face.vertices) {
                x += vertex.x;
                y += vertex.y;
                z += vertex.z;
                count++;
            }
        }
        return count == 0 ? SCRATCH_CENTER.set(0f, 0f, 0f)
                : SCRATCH_CENTER.set(x / count, y / count, z / count);
    }

    private static Vector3f ringPoint(Vector3f center, Vector3f side, Vector3f side2,
                                      float radius, float angle, Vector3f out) {
        float cosine = (float) Math.cos(angle);
        float sine = (float) Math.sin(angle);
        return out.set(side.x * cosine * radius + side2.x * sine * radius + center.x,
                side.y * cosine * radius + side2.y * sine * radius + center.y,
                side.z * cosine * radius + side2.z * sine * radius + center.z);
    }

    private static void addCorner(VertexConsumer vertices, Matrix4f matrix, Vector3f center,
                                  Vector3f right, Vector3f up, float rightAmount, float upAmount,
                                  int red, int green, int blue, float u, float v) {
        float x = center.x + right.x * rightAmount + up.x * upAmount;
        float y = center.y + right.y * rightAmount + up.y * upAmount;
        float z = center.z + right.z * rightAmount + up.z * upAmount;
        vertices.addVertex(matrix, x, y, z)
                .setColor(red, green, blue, 255)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightCoordsUtil.FULL_BRIGHT)
                .setNormal(0f, 0f, 1f);
    }

    private static void addBeamVertex(VertexConsumer vertices, Matrix4f matrix,
                                      Vector3f position, float u, float v,
                                      int red, int green, int blue, int alpha) {
        vertices.addVertex(matrix, position.x, position.y, position.z)
                .setColor(red, green, blue, alpha)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightCoordsUtil.FULL_BRIGHT)
                .setNormal(0f, 1f, 0f);
    }

    static void ensureTextures(Minecraft client) {
        if (texturesRegistered && client.getTextureManager().getTexture(FLARE_TEXTURE) != null
                && client.getTextureManager().getTexture(SOLID_TEXTURE) != null) {
            return;
        }
        try {
            NativeImage solid = new NativeImage(NativeImage.Format.RGBA, TEXTURE_SIZE, TEXTURE_SIZE,
                    false);
            for (int y = 0; y < TEXTURE_SIZE; y++) {
                for (int x = 0; x < TEXTURE_SIZE; x++) {
                    solid.setPixelABGR(x, y, 0xFFFFFFFF);
                }
            }
            DynamicTexture solidTexture = new DynamicTexture(() -> "flyme_light_solid", solid);
            solidTexture.upload();
            client.getTextureManager().register(SOLID_TEXTURE, solidTexture);

            NativeImage flare = new NativeImage(NativeImage.Format.RGBA, TEXTURE_SIZE, TEXTURE_SIZE,
                    false);
            float center = (TEXTURE_SIZE - 1) / 2f;
            for (int y = 0; y < TEXTURE_SIZE; y++) {
                for (int x = 0; x < TEXTURE_SIZE; x++) {
                    float dx = (x - center) / center;
                    float dy = (y - center) / center;
                    float distance = (float) Math.sqrt(dx * dx + dy * dy);
                    float falloff = Math.max(0f, 1f - distance);
                    // LIGHTNING is SRC_ALPHA, ONE. Keep alpha opaque and bake the radial falloff
                    // into pre-multiplied RGB so the sprite has no hard-edged white square.
                    int value = Math.round(255f * falloff * falloff);
                    flare.setPixelABGR(x, y, 0xFF000000 | (value << 16) | (value << 8) | value);
                }
            }
            DynamicTexture flareTexture = new DynamicTexture(() -> "flyme_light_flare", flare);
            flareTexture.upload();
            client.getTextureManager().register(FLARE_TEXTURE, flareTexture);
            texturesRegistered = true;
        } catch (RuntimeException exception) {
            texturesRegistered = false;
        }
    }
}
