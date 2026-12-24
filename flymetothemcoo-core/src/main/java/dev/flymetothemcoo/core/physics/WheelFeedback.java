package dev.flymetothemcoo.core.physics;

import java.util.Arrays;

/** Per-tick tyre state shared by steering and the read-only pilot feedback channel. */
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

    double steeringScale() {
        int front = contacts & 3;
        return front == 0 ? 1 : 1 - .8 * Integer.bitCount(locks & front) / Integer.bitCount(front);
    }

    double maxOverspeed() {
        double peak = 0;
        for (int i = 0; i < 4; i++) if (driven(i) && grounded(i)) peak = Math.max(peak, excessSpeed[i]);
        return peak;
    }

    void finishMotion(boolean spin, double rate) {
        if (!valid) return;
        if (!Float.isFinite((float) rate)) {
            reset();
            return;
        }
        spinning = spin;
        yawRate = (float) rate;
    }

    /** Clears every field unconditionally so an early return can never leak a stale frame. */
    void reset() {
        valid = false;
        spinning = false;
        yawRate = 0f;
        contacts = drives = locks = 0;
        Arrays.fill(slip, 0);
        Arrays.fill(excessSpeed, 0);
    }

    void update(DriveForces forces, DriveLayout layout, double speed, double brake,
                boolean hand, boolean launch, boolean spin, double rate) {
        solveContacts(forces, layout, speed, brake, hand, launch, spin);
        finishMotion(spin, rate);
    }

    void solveContacts(DriveForces forces, DriveLayout layout, double speed, double brake,
                       boolean hand, boolean launch, boolean spin) {
        solveContacts(forces, layout, speed, brake, hand, launch, spin, null, 0, 0, 0);
    }

    void solveContacts(DriveForces forces, DriveLayout layout, double speed, double brake,
                       boolean hand, boolean launch, boolean spin, GroundPhysicsConfig config,
                       double lateral, double omega, double rack) {
        // Solver inputs are normally finite, but a single NaN/Infinity must never poison the
        // observer or make the wire encoder throw; drop to the invalid state instead.
        if (!Double.isFinite(speed) || !Double.isFinite(brake)
                || !Double.isFinite(lateral) || !Double.isFinite(omega) || !Double.isFinite(rack)) {
            reset();
            return;
        }
        valid = true;
        contacts = locks = 0;
        drives = (layout.frontTorqueRatio() > 0 ? 3 : 0) | (layout.frontTorqueRatio() < 1 ? 12 : 0);
        double cs = Math.cos(rack), sn = Math.sin(rack);
        for (int i = 0; i < 4; i++) {
            double capacity = forces.capacity(i);
            if (capacity <= 0 || !Double.isFinite(capacity)) {
                excessSpeed[i] = slip[i] = 0;
                continue;
            }
            contacts |= 1 << i;
            // Longitudinal slip uses each wheel's rolling direction. At broadside
            // the CG can have zero forward speed while a steered wheel is rolling.
            double rolling = speed;
            if (spin && config != null) {
                var patch = config.wheelPositions().get(i);
                rolling -= omega * patch.x();
                if (i < 2) rolling = rolling * cs + (lateral - omega * (patch.z() - DriftDynamics.centreZ(config))) * sn;
            }
            double travel = Math.abs(rolling);
            // Per unit chassis mass. The rolling constraint absorbs the requested impulse
            // up to the contact limit. Residual torque changes rim speed at 20 Hz.
            double drive = launch && driven(i) ? capacity * 2 : brake > 0 ? 0 : Math.abs(forces.request(i));
            double braking = launch ? 0 : brake * (i < 2 ? .3 : .2);
            // A spinning wheel saturates at its own patch limit. The differential
            // can further restrict delivered force on its better-gripping mate.
            double free = excessSpeed[i] + (drive - braking) / (.015 * 20);
            double residual = Math.copySign(Math.max(0, Math.abs(free) - capacity / (.015 * 20)), free);
            boolean held = !launch && hand && i >= 2;
            double delta = held ? -travel : Math.clamp(residual, -travel, 20);
            boolean grounded = (contacts & (1 << i)) != 0;
            if (travel > .1 && delta <= -travel) locks |= 1 << i;
            excessSpeed[i] = delta;
            double ratio = delta / Math.max(.5, Math.max(travel, travel + delta));
            if (spin && delta > 0 && rolling < 0) ratio = Math.min(1, delta / Math.max(.5, travel));
            if (!Double.isFinite(ratio)) ratio = 0.0;
            ratio = Math.clamp(ratio, -1.0, 1.0);
            if (ratio == 0.0) ratio = 0.0;
            // A wheel without contact has neither a lock nor a measurable slip.
            if (!grounded) {
                locks &= ~(1 << i);
                ratio = 0.0;
            }
            slip[i] = (float) ratio;
        }
    }
}
