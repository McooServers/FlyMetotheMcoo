package dev.flymetothemcoo.adapter262.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyModelRenderPayload;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBAnimationVariables;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBModel;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBModelLoader;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.ExhaustPort;
import dev.flymetothemcoo.api.FlyMeApi;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBModelRenderer;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.LodSelection;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.ModelPartContext;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.ModelPartRenderHandler;
import dev.flymetothemcoo.adapter262.client.config.ClientSettings;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry.ClientProxyState;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import dev.flymetothemcoo.core.actuator.DoorConfig;
import dev.flymetothemcoo.core.actuator.LandingGearConfig;
import dev.flymetothemcoo.core.net.GroundTelemetrySmoother;
import dev.flymetothemcoo.core.render.StickAnimationMapping;
import dev.flymetothemcoo.core.runtime.RenderFailureGate;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Dynamic client renderer for proxy entities. Resolves each entity's BlockBench model by
 * server-synced {@code entityId ↔ definitionId} mapping; safely falls back to the vanilla entity
 * renderer when unmapped or when the model is not yet available.
 *
 * <p>Model scale and {@code lod0}/{@code lod1} threshold come from the synced pack configuration
 * ({@code model.scale} / {@code model.lod_distance}); there is no hardcoded 48-block constant.</p>
 */
public final class ProxyModelRenderer<T extends Entity>
        extends EntityRenderer<T, ProxyModelRenderer.ProxyRenderState<T>> {
    private static final Logger LOGGER = LoggerFactory.getLogger(
            FlyMeToTheMcoo.MOD_ID + "/render");
    private static final ModelPartRenderHandler PARTS = ModelPartRenderHandler.platformDefault();
    private static final RenderFailureGate RENDER_FAILURES = new RenderFailureGate(
            ProxyModelRenderer::logRenderFailure);

    private final EntityRenderer<?, ?> fallback;
    /** Reused per renderer: begin() drops any aborted recording; submit() seals vertex chunks. */
    private final DeferredRenderBuffer deferredBuffer = new DeferredRenderBuffer();
    /** Zero-allocation envelope fallback against falling-block burial blackouts. */
    private final VehicleLightSampler lightSampler = new VehicleLightSampler();

    public ProxyModelRenderer(EntityRendererProvider.Context context,
                              EntityRenderer<?, ?> fallback) {
        super(context);
        this.fallback = fallback;
    }

    @Override
    public ProxyRenderState<T> createRenderState() {
        ProxyRenderState<T> state = new ProxyRenderState<>();
        state.fallbackState = ((EntityRenderer<?, ?>) fallback).createRenderState();
        return state;
    }

    @Override
    public boolean shouldRender(T entity, Frustum frustum, double cameraX, double cameraY, double cameraZ) {
        if (super.shouldRender(entity, frustum, cameraX, cameraY, cameraZ)) {
            return true;
        }
        ClientProxyState state = ClientProxyStateRegistry.get(entity);
        return state != null && ((state.wingWake != null && state.wingWake.hasTrail()
                && state.wingWake.isVisible(frustum, cameraX, cameraY, cameraZ))
                || (state.smokeTrail != null && state.smokeTrail.hasTrail()
                && state.smokeTrail.isVisible(frustum, cameraX, cameraY, cameraZ)));
    }

    @Override
    public void extractRenderState(T entity, ProxyRenderState<T> state, float tickDelta) {
        try {
            extractProxyRenderState(entity, state, tickDelta);
        } catch (VirtualMachineError error) {
            throw error;
        } catch (Throwable failure) {
            // A broken model/state degrades this entity to the vanilla proxy renderer; it must not
            // abort the whole frame (Iron Law 10).
            reportRenderFailure(state, entity, failure);
            state.proxy = false;
            state.proxyState = null;
        }
    }

    private void extractProxyRenderState(T entity, ProxyRenderState<T> state, float tickDelta) {
        super.extractRenderState(entity, state, tickDelta);
        Identifier resolvedModel = ClientProxyStateRegistry.resolveModelId(entity).orElse(null);
        state.modelId = resolvedModel;
        state.proxy = resolvedModel != null;
        ClientProxyState proxyState = ClientProxyStateRegistry.get(entity);
        state.proxyState = proxyState;
        state.partialTick = tickDelta;

        // MC 26.2's EntityRenderer lerps xOld/yOld/zOld, while Camera lerps xo/yo/zo. Mixins keep
        // both pairs on the replay clock, but explicitly pinning the render position here makes
        // model/camera lockstep independent of any other vanilla path touching the proxy entity.
        if (proxyState != null && proxyState.posInitialized) {
            state.x = proxyState.posX(tickDelta);
            state.y = proxyState.posY(tickDelta);
            state.z = proxyState.posZ(tickDelta);
        }

        // Keep the vanilla state populated even for proxies so unmapped entities fall back cleanly.
        extractFallback(entity, state.fallbackState, tickDelta);

        if (state.proxy) {
            // MC 26.2's EntityRenderer.extractRenderState computes a minecart-only
            // `passengerOffset` from NewMinecartBehavior's cart lerp position vs the entity pose,
            // and EntityRenderDispatcher adds it on top of state.y. Our proxy overrides state.y
            // with the authoritative 10 Hz replay timeline, so keeping the vanilla offset shifts
            // the whole model down by the cart lerp delta (~0.10-0.18 blocks): every tire sank
            // into flat ground while the splitter clipped it. The proxy owns its full pose, so
            // clear the vanilla-only compensation instead of double-applying two interpolators.
            clearPassengerRenderOffset(state);
            state.entity = entity;
            state.light = lightSampler.resolve(entity,
                    getPackedLightCoords(entity, tickDelta));
            state.time = (entity.level().getGameTime() % 24000 + tickDelta) / 20.0f;

            state.modelScale = 1.0f;
            state.lodDistance = 0.0f;
            if (proxyState != null && proxyState.config != null) {
                state.modelScale = proxyState.config.modelScale();
                state.lodDistance = proxyState.config.lodDistance()
                        * ClientSettings.get().lodDistanceScale();
            }
            if (proxyState != null && proxyState.hasTelemetry) {
                state.yaw = proxyState.yaw(tickDelta);
                state.pitch = proxyState.pitch(tickDelta);
                state.roll = proxyState.roll(tickDelta);
                state.engineRotation = proxyState.engineRotation.getSmooth(tickDelta);
                state.pressingX = proxyState.pressingInterpolatedX.getSmooth(tickDelta);
                state.pressingY = proxyState.pressingInterpolatedY.getSmooth(tickDelta);
                state.pressingZ = proxyState.pressingInterpolatedZ.getSmooth(tickDelta);
                state.vx = proxyState.vx;
                state.vy = proxyState.vy;
                state.vz = proxyState.vz;
                state.enginePower = proxyState.enginePower;
                state.onGround = proxyState.onGround;
            } else {
                state.yaw = entity.getViewYRot(tickDelta);
                state.pitch = entity.getViewXRot(tickDelta);
                state.roll = 0.0f;
                state.engineRotation = 0.0f;
                state.pressingX = 0.0f;
                state.pressingY = 0.0f;
                state.pressingZ = 0.0f;
                state.vx = 0.0f;
                state.vy = 0.0f;
                state.vz = 0.0f;
                state.enginePower = 0.0f;
                state.onGround = entity.onGround();
            }
            state.tickCount = entity.tickCount;
            state.context = new ModelPartContext(state.time, state.engineRotation,
                    state.enginePower, state.tickCount, state.yaw, state.pitch, state.roll,
                    state.pressingX, state.pressingY, state.pressingZ,
                    state.vx, state.vy, state.vz, state.onGround);
        }
    }

    @Override
    public void submit(ProxyRenderState<T> state, PoseStack matrixStack,
                       SubmitNodeCollector collector, CameraRenderState cameraState) {
        try {
            submitProxyModel(state, matrixStack, collector, cameraState);
        } catch (VirtualMachineError error) {
            throw error;
        } catch (Throwable failure) {
            reportRenderFailure(state, state.entity, failure);
            submitFallbackSafely(state.fallbackState, matrixStack, collector, cameraState);
        }
    }

    private void submitProxyModel(ProxyRenderState<T> state, PoseStack matrixStack,
                                  SubmitNodeCollector collector, CameraRenderState cameraState) {
        deferredBuffer.begin();
        Minecraft client = Minecraft.getInstance();
        boolean firstPersonPilot = state.proxy && client.options.getCameraType().isFirstPerson()
                && client.player != null && client.getCameraEntity() == client.player
                && state.entity != null && state.entity.getFirstPassenger() == client.player;
        BBModel model = state.proxy && state.modelId != null ? BBModelLoader.get(state.modelId) : null;
        if (state.proxy && state.proxyState != null && state.proxyState.smokeTrail != null) {
            VehicleSmokeRenderer.submit(state.proxyState.smokeTrail, state, matrixStack, collector,
                    cameraState.pos);
        }
        if (firstPersonPilot && model != null && model.meta.hideInFirstPerson) {
            return;
        }
        if (state.proxy && state.proxyState != null && state.proxyState.wingWake != null) {
            WingWakeRenderer.submit(state.proxyState.wingWake, state, matrixStack, collector, cameraState.pos);
        }
        if (firstPersonPilot && !ClientSettings.get().firstPersonModelVisible()) {
            return;
        }

        if (model == null || model.root.isEmpty()) {
            submitFallback(state.fallbackState, matrixStack, collector, cameraState);
            return;
        }

        BBAnimationVariables.set("time", state.time);
        BBAnimationVariables.set("engine_rotation", state.engineRotation);
        BBAnimationVariables.set("pressing_interpolated_x", state.pressingX);
        BBAnimationVariables.set("pressing_interpolated_y", state.pressingY);
        BBAnimationVariables.set("pressing_interpolated_z", state.pressingZ);
        BBAnimationVariables.set("yaw", state.yaw);
        BBAnimationVariables.set("pitch", state.pitch);
        BBAnimationVariables.set("roll", state.roll);
        BBAnimationVariables.set("velocity_x", state.vx);
        BBAnimationVariables.set("velocity_y", state.vy);
        BBAnimationVariables.set("velocity_z", state.vz);
        BBAnimationVariables.resetAllDynamic();
        BBAnimationVariables.resetReserved();
        writeActuatorVariables(state, state.proxyState, state.partialTick);
        writeGroundVariables(state.proxyState, state.partialTick);
        var engine = state.proxyState;
        if (engine != null && engine.hasLiveTelemetry()) {
            var program = engine.shipProgram();
            BBAnimationVariables.set("flight_phase",program.phase().ordinal());
            BBAnimationVariables.set("is_taking_off",program.isTakingOff() ? 1f : 0f);
            BBAnimationVariables.set("is_landing",program.isLanding() ? 1f : 0f);
            float progress = engine.programProgress(state.partialTick);
            BBAnimationVariables.set("takeoff_progress",program.isTakingOff() ? progress : 0f);
            BBAnimationVariables.set("landing_progress",program.isLanding() ? progress : 0f);
        }
        if (!model.exhausts.isEmpty() && engine != null && engine.config != null && engine.hasLiveTelemetry()) {
            boolean claimed = FlyMeApi.hasExhaustRenderer() && FlyMeApi.submitExhaust(
                    ExhaustPort.snapshot(engine, model.exhausts, state.partialTick));
            float reheat = 0;
            if (!claimed) {
                for (var p : model.exhausts) reheat = Math.max(reheat, p.intensity(engine));
            }
            BBAnimationVariables.set("fly_reheat", reheat);
        }
        PARTS.setTranslucentParts(state.proxyState == null
                ? List.of() : state.proxyState.renderConfig.translucentParts());
        PARTS.setPropellerBlurs(state.proxyState == null
                ? List.of() : state.proxyState.renderConfig.propellerBlurs(), state.enginePower);

        LodSelection lod = LodSelection.select((float) state.distanceToCameraSq,
                state.lodDistance, model.hasLod1Bone);
        ClientProxyStateRegistry.noteLodState(state.entity, lod.renderLod1(),
                state.distanceToCameraSq, state.lodDistance);
        DeferredRenderBuffer buffer = deferredBuffer;
        matrixStack.pushPose();
        try {
            // P6-14: purely visual heave in world Y, applied before the body rotation. The
            // authoritative entity pose and collision box are never touched; flat ground yields
            // exactly zero, so the tyres stay on the floor.
            float visualHeave = state.proxyState == null ? 0f
                    : state.proxyState.visualSuspensionOffset(state.partialTick);
            if (visualHeave != 0f) {
                matrixStack.translate(0.0, visualHeave, 0.0);
            }
            matrixStack.mulPose(Axis.YP.rotationDegrees(-state.yaw));
            // Submit ground underglow before body pitch/roll so the light wash stays strictly
            // parallel to the horizontal ground plane instead of tilting with chassis squat/roll.
            if (state.proxyState != null) {
                VehicleUnderglowRenderer.submit(state.proxyState, state, matrixStack, collector,
                        cameraState.pos, model);
            }
            matrixStack.mulPose(Axis.XP.rotationDegrees(state.pitch));
            matrixStack.mulPose(Axis.ZP.rotationDegrees(state.roll));
            float scale = Float.isFinite(state.modelScale) && state.modelScale > 0f
                    ? state.modelScale : 1.0f;
            ProxyModelRenderPayload modelRender = state.proxyState == null
                    ? ProxyModelRenderPayload.DEFAULT : state.proxyState.modelRender;
            // Pack-space orientation correction: community models usually point at -Z while the
            // platform convention is +Z, so a configurable yaw keeps the geometry untouched.
            matrixStack.translate(modelRender.originX(), modelRender.originY(), modelRender.originZ());
            matrixStack.mulPose(Axis.YP.rotationDegrees(modelRender.yawOffset()));
            matrixStack.scale(scale, scale, scale);
            if (!state.onGround && state.enginePower > .01f && !model.exhausts.isEmpty()
                    && engine != null && engine.hasLiveTelemetry()) {
                ShipPlumeRenderer.submit(matrixStack, collector, model.exhausts, state, engine.afterburner);
            }
            BBModelRenderer.renderWorldModel(model, matrixStack, buffer, state.light, state.time, lod,
                    state.context, PARTS,
                    VehicleLightRenderer.begin(state.proxyState, matrixStack, buffer, cameraState,
                            model, lod, state.context, PARTS, state.time, state.light,
                            state.x, state.y, state.z, state.partialTick),
                    modelRender.animationName(), modelRender.animationSpeed());
        } finally {
            matrixStack.popPose();
        }
        buffer.submit(collector);
    }

    /**
     * Drops vanilla's minecart-only {@code passengerOffset} for a managed proxy.
     *
     * <p>MC 26.2's base {@code EntityRenderer#extractRenderState} fills
     * {@code EntityRenderState.passengerOffset} for {@code AbstractMinecart} from
     * {@code NewMinecartBehavior#getCartLerpPosition} minus the ordinary entity pose, and
     * {@code EntityRenderDispatcher#submit} adds that vector to {@code state.x/y/z}. The proxy
     * renderer already writes the authoritative replay position into {@code state.y}, so leaving
     * the vanilla offset in place applies two independent interpolators and sinks every model by
     * roughly 0.10-0.18 blocks. Package-level {@code model.origin_offset} remains the only
     * intentional vertical trim. Package-private for the regression test.</p>
     */
    static void clearPassengerRenderOffset(EntityRenderState state) {
        if (state != null) {
            state.passengerOffset = null;
        }
    }

    /**
     * Rendered world-space bottom of any model point (P6-6 batch 12, issue 4).
     *
     * <p>{@link #submitProxyModel} applies the pack {@code origin_offset} before the model scale,
     * so a point at model height {@code y} ends up at {@code originY + scale * y} relative to the
     * authoritative entity Y. With the authored {@code originOffsets.y = -0.02} and the wheels
     * prepared to model {@code minY = 0}, the tyres sit exactly 0.02 blocks into the ground (the
     * intended grip trim); the track splitter must stay above +0.05.</p>
     */
    static float renderedModelBottomY(float modelMinY, float originY, float scale) {
        return originY + scale * modelMinY;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void extractFallback(T entity, EntityRenderState state, float tickDelta) {
        ((EntityRenderer) fallback).extractRenderState(entity, state, tickDelta);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void submitFallback(EntityRenderState state, PoseStack matrixStack,
                                SubmitNodeCollector collector, CameraRenderState cameraState) {
        ((EntityRenderer) fallback).submit(state, matrixStack, collector, cameraState);
    }

    private void submitFallbackSafely(EntityRenderState state, PoseStack matrixStack,
                                      SubmitNodeCollector collector, CameraRenderState cameraState) {
        if (state == null) {
            return;
        }
        try {
            submitFallback(state, matrixStack, collector, cameraState);
        } catch (VirtualMachineError error) {
            throw error;
        } catch (Throwable failure) {
            // The vanilla fallback itself failed: skip this entity for this frame only.
            LOGGER.debug("event=render.fallback_failed action=skip_frame");
        }
    }

    private static void reportRenderFailure(ProxyRenderState<?> state, Entity entity,
                                            Throwable failure) {
        int entityId = entity == null ? -1 : entity.getId();
        String defId = state != null && state.proxyState != null
                && state.proxyState.config != null
                ? state.proxyState.config.definitionId() : "unknown";
        RENDER_FAILURES.report(defId + ":" + entityId, failure);
    }

    private static void logRenderFailure(String key, Throwable failure) {
        LOGGER.error("event=render.model_failed model={} action=fallback", key, failure);
    }

    private static void writeActuatorVariables(ProxyRenderState<?> state,
                                               ClientProxyState proxyState, float partialTick) {
        float tick = Float.isFinite(partialTick) ? Math.max(0f, Math.min(1f, partialTick)) : 0f;
        BBAnimationVariables.set("throttle", state.enginePower);
        // CA authors lever_stick as the longitudinal (pitch) axis and lever_stick_z as the lateral
        // axis; the older binding swapped them and crushed left roll with an asymmetric -0.5 clamp.
        BBAnimationVariables.set("lever_stick", StickAnimationMapping.leverStick(state.pressingZ));
        BBAnimationVariables.set("lever_stick_z", StickAnimationMapping.leverStickZ(state.pressingX));
        BBAnimationVariables.set("stick", StickAnimationMapping.stick(state.pressingX));
        BBAnimationVariables.set("stick_animation",
                StickAnimationMapping.stickAnimation(state.pressingX));
        BBAnimationVariables.set("gear_state", 0f);
        if (proxyState == null) {
            return;
        }
        int doorCount = proxyState.actuatorConfig.doorCount();
        for (int i = 0; i < doorCount; i++) {
            DoorConfig door = proxyState.actuatorConfig.door(i);
            if (door == null) {
                continue;
            }
            float progress = net.minecraft.util.Mth.lerp(tick,
                    proxyState.prevDoorProgress[i], proxyState.doorProgress[i]);
            BBAnimationVariables.set(door.variable(), progress);
        }
        LandingGearConfig gear = proxyState.actuatorConfig.landingGear();
        if (gear.enabled()) {
            BBAnimationVariables.set(gear.gearVariable(), net.minecraft.util.Mth.lerp(tick,
                    proxyState.prevGearProgress, proxyState.gearAnimation.gear));
            BBAnimationVariables.set(gear.hatchVariable(), net.minecraft.util.Mth.lerp(tick,
                    proxyState.prevHatchProgress, proxyState.gearAnimation.hatch));
        }
    }

    /**
     * Writes every P6-2 ground variable from the smoothed telemetry. Airborne vehicles (or a
     * ground vehicle whose first telemetry frame has not arrived) get all zeros so a previous
     * model's wheel spin/hood values can never leak into the next render submission.
     */
    private static void writeGroundVariables(ClientProxyState proxyState, float partialTick) {
        if (proxyState == null || proxyState.config == null || proxyState.config.airplane()
                || !proxyState.hasGroundTelemetry
                || !proxyState.groundTelemetry.isInitialized()) {
            BBAnimationVariables.resetGround();
            return;
        }
        GroundTelemetrySmoother telemetry = proxyState.groundTelemetry;
        float tick = Float.isFinite(partialTick) ? Math.max(0f, Math.min(1f, partialTick)) : 0f;
        // The prepare tool binds front-wheel steering to `variable.wheel_steer * 28`, so the
        // normalized variable is the solver's ±28 degree wheel angle divided by 28.
        float wheelSteerNorm = telemetry.wheelSteerDeg(tick) / GROUND_WHEEL_STEER_DEGREES;
        float steeringWheelNorm = telemetry.steeringWheelNorm(tick);
        if (proxyState.localDriverActive
                && ClientProxyStateRegistry.clientTick() - proxyState.localGroundSteerTick <= 1) {
            // The local player's own rack must not wait for the 10 Hz telemetry round-trip: lead
            // the pure visual variables with the request sampled this tick whenever it is ahead
            // of the delayed server value. Remote proxies never enter this branch and authority
            // (position/rotation/physics) is untouched.
            float local = proxyState.prevVisualLocalSteer
                    + (proxyState.visualLocalSteer - proxyState.prevVisualLocalSteer) * tick;
            local = Math.max(-1f, Math.min(1f, local));
            float request = Math.max(-1f, Math.min(1f, proxyState.localGroundSteer));
            if (Math.abs(local - request) + 0.02f < Math.abs(steeringWheelNorm - request)) {
                // Keep the server's normal-vs-full-lock gain (40/28 in wheel-steering mode).
                float gain = Math.abs(steeringWheelNorm) > 0.05f
                        ? Math.clamp(wheelSteerNorm / steeringWheelNorm, 1f,
                                GROUND_WHEEL_FULL_LOCK_DEGREES / GROUND_WHEEL_STEER_DEGREES)
                        : 1f;
                wheelSteerNorm = local * gain;
                steeringWheelNorm = local;
            }
        }
        BBAnimationVariables.set("wheel_steer", wheelSteerNorm);
        BBAnimationVariables.set("wheel_spin", telemetry.wheelSpinDeg(tick));
        BBAnimationVariables.set("steering_wheel", steeringWheelNorm);
        BBAnimationVariables.set("speed", Math.max(0f, telemetry.speedMps(tick)));
        BBAnimationVariables.set("forward_speed", telemetry.forwardSpeedMps(tick));
        BBAnimationVariables.set("brake", proxyState.groundBraking ? 1f : 0f);
        BBAnimationVariables.set("handbrake", proxyState.groundHandbraking ? 1f : 0f);
        BBAnimationVariables.set("drift_angle", telemetry.driftAngleDeg(tick));
        BBAnimationVariables.set("body_pitch_dyn", telemetry.bodyPitchDynDeg(tick));
        BBAnimationVariables.set("body_roll_dyn", telemetry.bodyRollDynDeg(tick));
        BBAnimationVariables.set("suspension_fl", telemetry.suspensionFl(tick));
        BBAnimationVariables.set("suspension_fr", telemetry.suspensionFr(tick));
        BBAnimationVariables.set("suspension_rl", telemetry.suspensionRl(tick));
        BBAnimationVariables.set("suspension_rr", telemetry.suspensionRr(tick));
        BBAnimationVariables.set("on_ground", proxyState.groundOnGround ? 1f : 0f);
        BBAnimationVariables.set("headlights", proxyState.lightsOn() ? 1f : 0f);
        BBAnimationVariables.set("brake_lights",
                proxyState.groundBraking || proxyState.groundHandbraking ? 1f : 0f);
        BBAnimationVariables.set("reverse_lights", proxyState.groundReversing ? 1f : 0f);
        BBAnimationVariables.set("turn_left", proxyState.groundTurnLeft ? 1f : 0f);
        BBAnimationVariables.set("turn_right", proxyState.groundTurnRight ? 1f : 0f);
        BBAnimationVariables.set("hazard", proxyState.groundHazard ? 1f : 0f);
        // Reserved hood/trunk actuators: always present (0 by default) so the prepared
        // `45 * variable.hood` style expressions validate and evaluate without errors.
        BBAnimationVariables.set("hood", 0f);
        BBAnimationVariables.set("trunk", 0f);
    }

    /** Must match {@code GroundPhysicsSolver.MAX_WHEEL_STEER_DEG} and the prepare tool's * 28. */
    private static final float GROUND_WHEEL_STEER_DEGREES = 28f;
    /** Must match {@code WheelMotion.FULL_LOCK}: the wheel-steering mode's front axle lock. */
    private static final float GROUND_WHEEL_FULL_LOCK_DEGREES = 40f;

    public static final class ProxyRenderState<T extends Entity> extends EntityRenderState {
        public T entity;
        public boolean proxy;
        public int light;
        public float yaw;
        public float pitch;
        public float roll;
        public float time;
        public float engineRotation;
        public float enginePower;
        public float pressingX;
        public float pressingY;
        public float pressingZ;
        public float vx;
        public float vy;
        public float vz;
        public boolean onGround;
        public int tickCount;
        public float modelScale = 1.0f;
        public float lodDistance;
        public float partialTick;
        public ModelPartContext context = ModelPartContext.preview(0f);
        public Identifier modelId;
        public ClientProxyState proxyState;
        public EntityRenderState fallbackState;
    }
}
