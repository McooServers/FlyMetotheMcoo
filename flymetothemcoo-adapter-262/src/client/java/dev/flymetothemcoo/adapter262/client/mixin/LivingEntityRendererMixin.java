package dev.flymetothemcoo.adapter262.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.flymetothemcoo.adapter262.client.render.PassengerLivingEntityRenderState;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry.ClientProxyState;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mirrors IA 26.2 {@code LivingEntityRendererMixin} (GPL-3.0): captures the ridden proxy's
 * smoothed attitude and tilts the rider in vehicle axes so the player stays glued to the seat.
 *
 * <p>Issue 21: the renderer also carries the proxy's {@code visualSuspensionOffset}, so the
 * third-person rider glides through a step exactly like the chassis instead of teleporting to the
 * authoritative entity Y and bouncing back into the seat.</p>
 */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin<T extends LivingEntity, S extends LivingEntityRenderState> {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;"
            + "Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
            at = @At("TAIL"))
    private void flyme$extractVehicleAttitude(T entity, S state, float tickDelta, CallbackInfo ci) {
        PassengerLivingEntityRenderState passengerState = (PassengerLivingEntityRenderState) state;
        Entity vehicle = entity.getVehicle();
        ClientProxyState proxyState = ClientProxyStateRegistry.get(vehicle);
        if (proxyState != null && proxyState.hasTelemetry) {
            passengerState.flyme$setVehicleAttitude(proxyState.yaw(tickDelta),
                    proxyState.pitch(tickDelta), proxyState.roll(tickDelta),
                    proxyState.visualSuspensionOffset(tickDelta));
        } else {
            passengerState.flyme$clearVehicleAttitude();
        }
    }

    @Inject(method = "setupRotations", at = @At("TAIL"))
    private void flyme$setupVehicleRotations(S state, PoseStack poseStack, float bodyYaw, float scale,
                                             CallbackInfo ci) {
        PassengerLivingEntityRenderState passengerState = (PassengerLivingEntityRenderState) state;
        if (!passengerState.flyme$hasVehicleAttitude()) {
            return;
        }
        applyVehicleHeave(poseStack, passengerState.flyme$vehicleHeave());
        float relativeYaw = bodyYaw - passengerState.flyme$vehicleYaw();
        poseStack.mulPose(Axis.YP.rotationDegrees(relativeYaw));
        poseStack.mulPose(Axis.XP.rotationDegrees(-passengerState.flyme$vehiclePitch()));
        poseStack.mulPose(Axis.ZP.rotationDegrees(-passengerState.flyme$vehicleRoll()));
        poseStack.mulPose(Axis.YP.rotationDegrees(-relativeYaw));
    }

    /**
     * Applies the chassis visual heave in the rider's body space. Verified against MC 26.2
     * {@code LivingEntityRenderer.submit} bytecode: {@code setupRotations} runs <em>before</em>
     * {@code poseStack.scale(-1.0F, -1.0F, 1.0F)}, so a positive translate is world-up and must
     * match {@code ProxyModelRenderer}'s {@code +visualHeave} exactly.
     */
    @Unique
    static void applyVehicleHeave(PoseStack poseStack, float heave) {
        if (heave != 0f && Float.isFinite(heave)) {
            poseStack.translate(0.0, heave, 0.0);
        }
    }
}
