package dev.flymetothemcoo.core.physics;

/** Per-solver contact patch model. SI units, positive local X is positive steer. */
public final class WheelDynamics {
    private static final double G = 9.81;
    private final Patch[] patches = {new Patch(), new Patch(), new Patch(), new Patch()};
    private boolean valid;
    DriveForces forces;

    /** Reused physics state. Copy to an immutable sample before handing it to another thread. */
    public static final class Patch {
        private double x, y, z, rim, weight;
        private double rollingSpeed, contactForce, lateralPower;
        private boolean grounded, locked;
        private boolean driven;
        public boolean driven() { return driven; }
        private float steer, load, compression, mu, ratio, angle, usage, power;

        public double x() { return x; }
        public double y() { return y; }
        public double z() { return z; }
        public boolean grounded() { return grounded; }
        public boolean locked() { return locked; }
        public float steer() { return steer; }
        public float rimSpeed() { return (float) rim; }
        public float load() { return load; }
        public float compression() { return compression; }
        public float mu() { return mu; }
        public float ratio() { return ratio; }
        public float angle() { return angle; }
        public float usage() { return usage; }
        public float power() { return power; }

        private void solve(double longitudinal, double lateral, double drive, double brake,
                           double mass, boolean burnout, boolean hand, boolean seed) {
            if (seed) rim = longitudinal;
            locked = false;
            ratio = angle = usage = power = 0;
            // Integrate the wheel in rim coordinates (equivalent mass I/r²). A rolling
            // constraint removes relative motion only if the available impulse permits it.
            double effectiveMass = mass * .015;
            double overspeed = Math.max(0, Math.abs(rim) - Math.abs(longitudinal));
            double torqueScale = Math.max(0, 1 - overspeed / 18);
            double free = rim + drive * torqueScale / (20 * effectiveMass);
            free = Math.copySign(Math.max(0, Math.abs(free) - brake / (20 * effectiveMass)), free);
            if (!grounded) {
                rim = Math.clamp(free * .99, -100, 100);
                return;
            }
            double capacity = load * mu;
            double slip = Math.atan2(lateral, Math.max(.5, Math.abs(longitudinal)));
            double fy = -capacity * Math.tanh(4 * slip);
            double limit = Math.sqrt(Math.max(0, capacity * capacity - fy * fy));
            double fx = Math.clamp((free - longitudinal) * effectiveMass * 20, -limit, limit);
            rim = Math.clamp(free - fx / (20 * effectiveMass), -100, 100);
            if (burnout) {
                rim = Math.max(rim, free);
                fx = limit;
            } else if (hand || brake > 0 && free == 0 && brake >= limit) {
                rim = 0;
                fx = longitudinal == 0 ? 0 : -Math.copySign(limit, longitudinal);
                locked = Math.abs(longitudinal) > .1;
            }
            if (Math.abs(rim - longitudinal) < 1e-5) rim = longitudinal;
            rollingSpeed=longitudinal;
            contactForce=fx;
            lateralPower=-fy*lateral;
            angle = (float) Math.toDegrees(slip);
            usage = capacity > 0 ? (float) Math.min(1, Math.hypot(fx, fy) / capacity) : 0;
            updateSlip();
        }

        private void updateSlip() {
            if (!grounded) return;
            double longitudinal=rollingSpeed;
            double direction = Math.abs(longitudinal) > .05 ? Math.signum(longitudinal) : Math.signum(rim);
            ratio = (float) Math.clamp((rim - longitudinal) * direction
                    / Math.max(.5, Math.max(Math.abs(rim), Math.abs(longitudinal))), -1, 1);
            power = (float) Math.max(0, contactForce * (rim - longitudinal) + lateralPower);
        }
    }

    public boolean valid() { return valid; }
    public Patch patch(int index) { return patches[index]; }
    void reset() { valid = false; }

    void step(GroundPhysicsConfig c, GroundTerrainSample terrain, GroundSuspensionDynamics suspension,
              double x, double y, double z, double yaw, boolean grounded, double speed, double side,
              double yawRate, float steer, double drive, double brake, boolean hand, boolean burnout) {
        if (!terrain.hasFourWheelHeights()) {
            reset();
            return;
        }
        double sin = Math.sin(yaw), cos = Math.cos(yaw);
        double omega = Math.toRadians(yawRate);
        double aero = c.downforce() * Math.min(2.5, speed * speed / 900);
        double total = c.massKg() * G * (1 + aero / (1.18 * c.grip()));
        double front = Math.clamp(.5 - .18 * (drive - brake * Math.signum(speed)) / G, .3, .7);
        double outside = Math.clamp(.5 + .25 * speed * omega / G, .08, .92);
        double sum = 0;
        for (int i=0; i<4; i++) {
            var w = c.wheelPositions().get(i);
            var p = patches[i];
            p.x = x + w.x() * cos - w.z() * sin;
            p.z = z + w.x() * sin + w.z() * cos;
            p.y = switch (i) {
                case 0 -> terrain.flHeight(); case 1 -> terrain.frHeight();
                case 2 -> terrain.rlHeight(); default -> terrain.rrHeight();
            };
            p.grounded = grounded && p.y >= y - c.suspensionTravel() - .1 && p.y <= y + c.stepHeight() + .05;
            p.steer = i < 2 ? steer : 0;
            p.compression = c.suspensionTravel() > 0 && p.grounded
                    ? (float) Math.clamp(.5 + .5 * suspension.offset(i) / c.suspensionTravel(), 0, 1) : 0;
            p.mu = p.grounded ? (float) (c.grip() * 1.18 * Math.clamp(1 - (1 - terrain.gripAt(i))
                    * c.surfaceFrictionSensitivity(), .12, 1.1)) : 0;
            p.weight = p.grounded ? (i < 2 ? front : 1-front) * (i%2 == 0 ? 1-outside : outside)
                    * (.5 + p.compression) : 0;
            sum += p.weight;
        }
        for (int i=0; i<4; i++) {
            var p = patches[i];
            var w = c.wheelPositions().get(i);
            p.load = sum > 0 ? (float) (total * p.weight / sum) : 0;
            double a = Math.toRadians(p.steer);
            double f = speed + omega * w.x(), l = side - omega * w.z();
            double longitudinal = f * Math.cos(a) + l * Math.sin(a);
            double lateral = l * Math.cos(a) - f * Math.sin(a);
            p.driven=forces==null ? i>=2 : i<2 ? forces.layout.front()>0 : forces.layout.front()<1;
            double wheelDrive=forces==null ? (i<2 ? 0 : drive*.5) : forces.request[i];
            p.solve(longitudinal, lateral, wheelDrive*c.massKg(),
                    brake * c.massKg() * (i<2 ? .3 : .2), c.massKg(), burnout && p.driven,
                    hand && !burnout && i>=2, !valid);
        }
        if (forces!=null && !hand) for (int i=0;i<4;i+=2) {
            Patch a=patches[i], b=patches[i+1];
            if (!a.driven || a.locked || b.locked) continue;
            double correction=(a.rim-b.rim)*.5*forces.lock;
            a.rim-=correction;
            b.rim+=correction;
            a.updateSlip();
            b.updateSlip();
        }
        valid = true;
    }
}
