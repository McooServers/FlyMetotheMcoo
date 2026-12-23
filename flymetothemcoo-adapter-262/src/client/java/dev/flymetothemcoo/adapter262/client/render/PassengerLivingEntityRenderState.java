package dev.flymetothemcoo.adapter262.client.render;

import com.mojang.blaze3d.vertex.PoseStack;

/**
 * Extra per-frame vehicle attitude carried on {@code LivingEntityRenderState}. Ported from IA
 * 26.2 {@code PassengerLivingEntityRenderState} (GPL-3.0).
 */
public interface PassengerLivingEntityRenderState {
    /**
     * Applies the chassis visual heave in the rider's body space. Verified against MC 26.2
     * {@code LivingEntityRenderer.submit} bytecode: {@code setupRotations} runs <em>before</em>
     * {@code poseStack.scale(-1.0F, -1.0F, 1.0F)}, so a positive translate is world-up and must
     * match {@code ProxyModelRenderer}'s {@code +visualHeave} exactly.
     *
     * <p>Kept on this non-mixin interface rather than {@code LivingEntityRendererMixin} because
     * Sponge Mixin rejects non-private static methods on {@code @Mixin} classes at runtime.</p>
     */
    static void applyVehicleHeave(PoseStack poseStack, float heave) {
        if (heave != 0f && Float.isFinite(heave)) {
            poseStack.translate(0.0, heave, 0.0);
        }
    }
    void flyme$setVehicleAttitude(float yaw, float pitch, float roll, float heave);

    /** Backwards-compatible three-argument form; the visual heave defaults to zero. */
    default void flyme$setVehicleAttitude(float yaw, float pitch, float roll) {
        flyme$setVehicleAttitude(yaw, pitch, roll, 0f);
    }

    void flyme$clearVehicleAttitude();

    boolean flyme$hasVehicleAttitude();

    float flyme$vehicleYaw();

    float flyme$vehiclePitch();

    float flyme$vehicleRoll();

    float flyme$vehicleHeave();

    /**
     * Mutable holder used by the render-state mixin and covered by the unit test, so the
     * set/clear contract is exercised without applying Mixin in a headless test JVM.
     */
    final class Store {
        private boolean active;
        private float yaw;
        private float pitch;
        private float roll;
        private float heave;

        public void set(float yaw, float pitch, float roll, float heave) {
            this.yaw = yaw;
            this.pitch = pitch;
            this.roll = roll;
            this.heave = Float.isFinite(heave) ? heave : 0f;
            this.active = true;
        }

        public void clear() {
            this.active = false;
            this.yaw = 0f;
            this.pitch = 0f;
            this.roll = 0f;
            this.heave = 0f;
        }

        public boolean active() {
            return active;
        }

        public float yaw() {
            return yaw;
        }

        public float pitch() {
            return pitch;
        }

        public float roll() {
            return roll;
        }

        public float heave() {
            return heave;
        }
    }
}
