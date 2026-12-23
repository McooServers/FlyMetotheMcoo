package dev.flymetothemcoo.core.physics;

import java.util.Arrays;

/** Read-only observer of the drivetrain. No impulses are fed back into the chassis. */
public final class WheelFeedback {
    private final float[] slip = new float[4];
    private final double[] excessSpeed = new double[4];
    private int contacts, drives, locks;
    private boolean valid, spinning;
    private float yawRate;

    public boolean valid() { return valid; }
    public boolean spinning() { return spinning; }
    public float yawRate() { return yawRate; }
    public boolean grounded(int i) { return (contacts & (1 << i)) != 0; }
    public boolean driven(int i) { return (drives & (1 << i)) != 0; }
    public boolean locked(int i) { return (locks & (1 << i)) != 0; }
    public float slip(int i) { return slip[i]; }

    void reset() {
        if (!valid) return;
        valid = spinning = false;
        contacts = drives = locks = 0;
        yawRate = 0;
        Arrays.fill(slip, 0);
        Arrays.fill(excessSpeed, 0);
    }

    void update(DriveForces forces, DriveLayout layout, double speed, double brake,
                boolean hand, boolean launch, boolean spin, double rate) {
        valid = true;
        spinning = spin;
        yawRate = (float) rate;
        contacts = locks = 0;
        drives = (layout.frontTorqueRatio() > 0 ? 3 : 0) | (layout.frontTorqueRatio() < 1 ? 12 : 0);
        double travel = Math.abs(speed);
        for (int i = 0; i < 4; i++) {
            double capacity = forces.capacity(i);
            if (capacity <= 0) {
                excessSpeed[i] = slip[i] = 0;
                continue;
            }
            contacts |= 1 << i;
            // Per unit chassis mass. The rolling constraint absorbs the requested impulse
            // up to the contact limit. Residual torque changes rim speed at 20 Hz.
            double drive = launch && driven(i) ? capacity * 2 : spin || brake > 0 ? 0 : Math.abs(forces.request(i));
            double braking = launch ? 0 : brake * (i < 2 ? .3 : .2);
            double free = excessSpeed[i] + (drive - braking) / (.015 * 20);
            double residual = Math.copySign(Math.max(0, Math.abs(free) - capacity / (.015 * 20)), free);
            boolean held = !launch && hand && i >= 2;
            double delta = held ? -travel : Math.clamp(residual, -travel, 20);
            if (travel > .1 && delta <= -travel) locks |= 1 << i;
            excessSpeed[i] = delta;
            slip[i] = (float) (delta / Math.max(.5, Math.max(travel, travel + delta)));
        }
    }
}
