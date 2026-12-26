package dev.flymetothemcoo.adapter262.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.flymetothemcoo.adapter262.client.render.ProxyModelRenderer.ProxyRenderState;
import dev.flymetothemcoo.adapter262.client.render.WingWake.Ribbon;
import dev.flymetothemcoo.adapter262.client.render.WingWake.Sample;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import dev.flymetothemcoo.core.ia.TrailEmitterConfig;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Adapts IA 26.2 {@code TrailRenderer}'s joined quads to the proxy submit pipeline (GPL-3.0). */
final class WingWakeRenderer {
    private static final ThreadLocal<Workspace> SCRATCH = ThreadLocal.withInitial(Workspace::new);

    private WingWakeRenderer() {
    }

    static void submit(WingWake wake, ProxyRenderState<?> state, PoseStack stack,
                       SubmitNodeCollector collector, Vec3 camera) {
        if (camera == null || !wake.hasTrail()
                || state.distanceToCameraSq >= WingWake.VIEW_DISTANCE * WingWake.VIEW_DISTANCE) {
            return;
        }
        collector.submitCustomGeometry(stack, Layer.TRAIL,
                (pose, vertices) -> draw(wake, state, pose, vertices, camera));
    }

    private static void draw(WingWake wake, ProxyRenderState<?> state, PoseStack.Pose pose,
                             VertexConsumer vertices, Vec3 camera) {
        double time = wake.tick - 1.0 + Math.clamp(state.partialTick, 0f, 1f);
        double cameraX = camera.x - state.x;
        double cameraY = camera.y - state.y;
        double cameraZ = camera.z - state.z;
        double distance = Math.sqrt(cameraX * cameraX + cameraY * cameraY + cameraZ * cameraZ);
        float rangeFade = 1f - smooth(80, WingWake.VIEW_DISTANCE, distance);
        float detail = 1f - smooth(36, 48, distance);
        Workspace work = SCRATCH.get();
        WingWake.rotate(work.attitude, state.yaw, state.pitch, state.roll);

        for (Ribbon ribbon : wake.ribbons) {
            if (ribbon.count == 0) {
                continue;
            }
            Point newer = work.first;
            Point older = work.second;
            boolean haveNewer = ribbon.emitting && time - ribbon.newest().tick <= ribbon.emitter.lifetime();
            double length = 0.0;
            if (haveNewer) {
                work.makeHead(ribbon, state.x, state.y, state.z);
                newer.prepare(work.head, ribbon, 0.0, time, 0.0, state, detail, rangeFade);
                newer.faceCamera(cameraX, cameraY, cameraZ, work.head);
            }
            for (int i = 0; i < ribbon.count; i++) {
                Sample sample = ribbon.previous(i);
                double age = time - sample.tick;
                if (age < 0.0) {
                    continue;
                }
                boolean join = haveNewer && newer.run == sample.run;
                double dx = sample.x - state.x;
                double dy = sample.y - state.y;
                double dz = sample.z - state.z;
                double section = join ? Math.sqrt(WingWake.distanceSquared(dx, dy, dz,
                        newer.rawX, newer.rawY, newer.rawZ)) : 0.0;
                length = join ? length + section : 0.0;
                older.prepare(sample, ribbon, age, time, length, state, detail, rangeFade);
                older.faceCamera(cameraX, cameraY, cameraZ, sample);
                if (join && section > 1.0e-5) {
                    // Keep the two shared edges in the same order across the view axis.
                    if (newer.edgeX * older.edgeX + newer.edgeY * older.edgeY + newer.edgeZ * older.edgeZ < 0f) {
                        older.edgeX = -older.edgeX;
                        older.edgeY = -older.edgeY;
                        older.edgeZ = -older.edgeZ;
                    }
                    double end = 1.0;
                    if (age > ribbon.emitter.lifetime() && age > newer.age) {
                        end = (ribbon.emitter.lifetime() - newer.age) / (age - newer.age);
                    }
                    if (length > WingWake.MAX_LENGTH) {
                        end = Math.min(end, 1.0 - (length - WingWake.MAX_LENGTH) / section);
                    }
                    if (end < 1.0) {
                        older.clip(newer, (float) Math.max(0.0, end));
                    }
                    if (older.alpha != 0 || newer.alpha != 0) {
                        quad(vertices, pose, newer, older, cameraX, cameraY, cameraZ, false);
                    }
                    if (older.curlAlpha != 0 || newer.curlAlpha != 0) {
                        quad(vertices, pose, newer, older, cameraX, cameraY, cameraZ, true);
                    }
                }
                if (age >= ribbon.emitter.lifetime()) {
                    break;
                }
                Point swap = newer;
                newer = older;
                older = swap;
                haveNewer = true;
            }
        }
    }

    private static void quad(VertexConsumer vertices, PoseStack.Pose pose, Point a, Point b,
                             double cameraX, double cameraY, double cameraZ, boolean curl) {
        float x = curl ? a.curlX : a.x;
        float y = curl ? a.curlY : a.y;
        float z = curl ? a.curlZ : a.z;
        float dx = (curl ? b.curlX : b.x) - x;
        float dy = (curl ? b.curlY : b.y) - y;
        float dz = (curl ? b.curlZ : b.z) - z;
        double facing = (a.edgeY * dz - a.edgeZ * dy) * (cameraX - x)
                + (a.edgeZ * dx - a.edgeX * dz) * (cameraY - y)
                + (a.edgeX * dy - a.edgeY * dx) * (cameraZ - z);
        // IA draws both faces for the beacon layer. Pick the camera-facing winding instead.
        float edge = facing >= 0.0 ? 1f : -1f;
        vertex(vertices, pose, a, -edge, curl);
        vertex(vertices, pose, a, edge, curl);
        vertex(vertices, pose, b, edge, curl);
        vertex(vertices, pose, b, -edge, curl);
    }

    private static void vertex(VertexConsumer vertices, PoseStack.Pose pose, Point point, float edge, boolean curl) {
        float x = curl ? point.curlX : point.x;
        float y = curl ? point.curlY : point.y;
        float z = curl ? point.curlZ : point.z;
        float width = curl ? edge * point.curlWidthScale : edge;
        vertices.addVertex(pose, x + point.edgeX * width, y + point.edgeY * width, z + point.edgeZ * width)
                .setColor(250, 253, 255, curl ? point.curlAlpha : point.alpha)
                .setUv(edge < 0f ? 0f : 1f, curl ? point.curlV : point.textureV)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(pose,0f,1f,0f);
    }

    static float smooth(double start, double end, double value) {
        float t = (float) Math.clamp((value - start) / (end - start), 0.0, 1.0);
        return t * t * (3f - 2f * t);
    }

    static final class Point {
        double rawX, rawY, rawZ;
        double age;
        float x, y, z;
        float curlX, curlY, curlZ;
        float edgeX, edgeY, edgeZ;
        float width, curlWidthScale;
        float textureV, curlV;
        int alpha, curlAlpha;
        int run;

        void prepare(Sample sample, Ribbon ribbon, double age, double time, double length,
                     ProxyRenderState<?> state, float cameraDetail, float rangeFade) {
            this.age = age;
            run = sample.run;
            rawX = sample.x - state.x;
            rawY = sample.y - state.y;
            rawZ = sample.z - state.z;
            float life = (float) Math.clamp(age / ribbon.emitter.lifetime(), 0.0, 1.0);
            boolean centerline = ribbon.centerlineVortex;
            float speedDetail = centerline ? smooth(6, 20, sample.speed) : smooth(14, 32, sample.speed);
            float rollUp = speedDetail * smooth(3, 10, age);
            float dispersion = speedDetail * smooth(4, 19, age);
            float billow = 0.5f + 0.5f * (float) Math.sin(age * 0.37 - time * 0.10 + ribbon.handedness * 0.9);
            // Widen and soften the condensation downstream. The pattern moves along the same
            // samples as the air, with a restrained change in density as each patch disperses.
            width = 0.105f + 0.14f * life + dispersion * (0.26f + 0.18f * billow)
                    + (1f - cameraDetail) * 0.035f;
            // API 1.12 high-G / stall boost: only samples emitted under aero load thicken; level
            // flight keeps the exact legacy ribbon because sample.strength is zero.
            float aeroStrength = Float.isFinite(sample.strength)
                    ? Math.clamp(sample.strength, 0f, 1f) : 0f;
            width *= 1f + 0.55f * aeroStrength;
            if (centerline) {
                width *= 0.58f;
            }
            textureV = 0.05f + life * speedDetail * 0.88f;
            float disturbance = dispersion * (0.10f + ribbon.emitter.spread());
            float drift = disturbance * (float) Math.sin(age * 0.44 + time * 0.13) * ribbon.handedness;
            x = (float) rawX + drift * sample.sx;
            y = (float) rawY + drift * sample.sy - (float) age * 0.025f * rollUp;
            z = (float) rawZ + drift * sample.sz;

            float fade = (1f - smooth(0.12, 1.0, life)) * (1f - 0.20f * life) * rangeFade
                    * (1f - smooth(64, WingWake.MAX_LENGTH, length));
            float curlDetail = ribbon.handedness != 0f && ribbon.emitter.interval() <= 3 ? cameraDetail : 0f;
            float visibleRoll = rollUp * curlDetail;
            float bodyAlpha = centerline ? 155f : 226f;
            alpha = Math.min(255, Math.round(fade * (bodyAlpha - 28f * visibleRoll
                    + (billow - 0.5f) * dispersion * 58f + 26f * aeroStrength)));
            curlAlpha = 0;
            curlWidthScale = 0.72f + 0.25f * visibleRoll + 0.20f * aeroStrength;
            curlV = Math.min(1f, textureV + 0.13f * visibleRoll);
            if (visibleRoll > 0f) {
                // Wing vortices rotate in opposite directions. The centerline has a single helix.
                float twist = centerline ? 1.08f : 0.79f;
                double phase = ribbon.handedness * (age * twist / ribbon.emitter.interval() + time * 0.12);
                float radius = rollUp * ribbon.radius * (0.72f + life * 0.5f);
                float sideways = radius * (float) Math.cos(phase);
                float vertical = radius * (float) Math.sin(phase);
                curlX = x + sideways * sample.sx + vertical * sample.ux;
                curlY = y + sideways * sample.sy + vertical * sample.uy;
                curlZ = z + sideways * sample.sz + vertical * sample.uz;
                // Let the visible condensation body follow part of the roll, so the outer
                // wisp grows out of the same expanding cloud even when seen from the side.
                float merge = 0.45f * visibleRoll;
                x = Math.fma(curlX - x, merge, x);
                y = Math.fma(curlY - y, merge, y);
                z = Math.fma(curlZ - z, merge, z);
                curlAlpha = Math.round(fade * visibleRoll * (127f + 43f * billow)
                        * (1f + 0.45f * aeroStrength));
                curlAlpha = Math.min(255, curlAlpha);
            } else {
                curlX = x;
                curlY = y;
                curlZ = z;
            }
        }

        void clip(Point from, float fraction) {
            x = Math.fma(x - from.x, fraction, from.x);
            y = Math.fma(y - from.y, fraction, from.y);
            z = Math.fma(z - from.z, fraction, from.z);
            curlX = Math.fma(curlX - from.curlX, fraction, from.curlX);
            curlY = Math.fma(curlY - from.curlY, fraction, from.curlY);
            curlZ = Math.fma(curlZ - from.curlZ, fraction, from.curlZ);
            alpha = 0;
            curlAlpha = 0;
        }

        void faceCamera(double cx, double cy, double cz, Sample sample) {
            double vx = cx - x, vy = cy - y, vz = cz - z;
            float fx = sample.sy * sample.uz - sample.sz * sample.uy;
            float fy = sample.sz * sample.ux - sample.sx * sample.uz;
            float fz = sample.sx * sample.uy - sample.sy * sample.ux;
            double ax = fy * vz - fz * vy;
            double ay = fz * vx - fx * vz;
            double az = fx * vy - fy * vx;
            double sideLength = Math.sqrt(ax * ax + ay * ay + az * az);
            if (sideLength < 1.0e-4) {
                edgeX = sample.sx * width;
                edgeY = sample.sy * width;
                edgeZ = sample.sz * width;
            } else {
                double scale = width / sideLength;
                edgeX = (float) (ax * scale);
                edgeY = (float) (ay * scale);
                edgeZ = (float) (az * scale);
            }
        }
    }

    private static final class Workspace {
        final Point first = new Point();
        final Point second = new Point();
        final Sample head = new Sample();
        final Quaternionf attitude = new Quaternionf();
        final Vector3f offset = new Vector3f();

        void makeHead(Ribbon ribbon, double x, double y, double z) {
            TrailEmitterConfig emitter = ribbon.emitter;
            attitude.transform(offset.set(emitter.x(), emitter.y(), emitter.z()));
            head.x = x + offset.x;
            head.y = y + offset.y;
            head.z = z + offset.z;
            head.run = ribbon.run;
            Sample sample = ribbon.newest();
            head.sx = sample.sx;
            head.sy = sample.sy;
            head.sz = sample.sz;
            head.ux = sample.ux;
            head.uy = sample.uy;
            head.uz = sample.uz;
            head.speed = sample.speed;
            head.strength = sample.strength;
        }
    }

    private static final class Layer {
        static final RenderType TRAIL = RenderTypes.beaconBeam(
                Identifier.fromNamespaceAndPath(FlyMeToTheMcoo.MOD_ID, "textures/effects/wing_wake.png"), true);
    }
}
