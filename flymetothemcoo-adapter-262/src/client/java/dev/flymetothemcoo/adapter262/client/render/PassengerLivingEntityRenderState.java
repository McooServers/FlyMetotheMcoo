package dev.flymetothemcoo.adapter262.client.render;

/**
 * Extra per-frame vehicle attitude carried on {@code LivingEntityRenderState}. Ported from IA
 * 26.2 {@code PassengerLivingEntityRenderState} (GPL-3.0).
 */
public interface PassengerLivingEntityRenderState {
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
