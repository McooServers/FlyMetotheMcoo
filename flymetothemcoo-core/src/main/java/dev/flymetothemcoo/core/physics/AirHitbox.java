package dev.flymetothemcoo.core.physics;

/**
 * Reusable displacement from the model origin to the feet of the vanilla AIR proxy box.
 * Rotate its local centre (0, h/2, 0) just like the seat, then subtract the world half
 * height. Keeping the configured dimensions avoids inflating the box when taxiing in yaw.
 */
public final class AirHitbox {
    public double x;
    public double y;
    public double z;

    /** Highest support below a world point, or NaN when its column is unavailable. */
    @FunctionalInterface
    public interface SupportProbe {
        double supportAt(double x, double fromY, double z);
    }

    static boolean inverted(float pitch, float roll) {
        return Math.cos(Math.toRadians(pitch)) * Math.cos(Math.toRadians(roll)) < 0;
    }

    /** Local bounds of the model's highest visible vertices, independent of the SAT core. */
    public record Roof(double minX, double maxX, double y, double minZ, double maxZ) {
        double clearance(double rightY, double upY, double forwardY) {
            return -upY * y - rightY * (rightY < 0 ? maxX : minX)
                    - forwardY * (forwardY < 0 ? maxZ : minZ);
        }

        /**
         * Project the centre and corners in the same order as the seat. Each point has its
         * own ground column. Start the vertical probe at its pre-step height, so a fast
         * descent cannot skip the surface or mistake the bridge above the fin for ground.
         */
        double minimumOriginY(SupportProbe terrain, double x, double previousY, double z,
                              float yaw, float pitch, float roll, float previousPitch, float previousRoll) {
            double a = Math.toRadians(yaw), p = Math.toRadians(pitch), r = Math.toRadians(roll);
            double ca = Math.cos(a), sa = Math.sin(a), cp = Math.cos(p), sp = Math.sin(p);
            double cr = Math.cos(r), sr = Math.sin(r);
            double oldP = Math.toRadians(previousPitch), oldR = Math.toRadians(previousRoll);
            double oldRight = Math.cos(oldP) * Math.sin(oldR);
            double oldUp = Math.cos(oldP) * Math.cos(oldR);
            double oldForward = -Math.sin(oldP);
            double floor = Double.NEGATIVE_INFINITY;
            for (int i = 0; i < 5; i++) {
                double lx = i == 4 ? (minX + maxX) * 0.5 : (i & 1) == 0 ? minX : maxX;
                double lz = i == 4 ? (minZ + maxZ) * 0.5 : (i & 2) == 0 ? minZ : maxZ;
                double side = lx * cr - y * sr;
                double up = lx * sr + y * cr;
                double forward = up * sp + lz * cp;
                double fromY = previousY + lx * oldRight + y * oldUp + lz * oldForward;
                double support = terrain.supportAt(x + side * ca - forward * sa, fromY,
                        z + side * sa + forward * ca);
                if (Double.isFinite(support)) {
                    floor = Math.max(floor, support - (up * cp - lz * sp));
                }
            }
            return floor;
        }
    }

    public void update(float height, float yaw, float pitch, float roll) {
        if (pitch == 0 && roll == 0) {
            x = y = z = 0;
            return;
        }
        double half = height * 0.5;
        double p = Math.toRadians(pitch);
        double r = Math.toRadians(roll);
        double a = Math.toRadians(yaw);
        double side = -half * Math.sin(r);
        double forward = half * Math.cos(r) * Math.sin(p);
        x = side * Math.cos(a) - forward * Math.sin(a);
        y = half * (Math.cos(p) * Math.cos(r) - 1);
        z = side * Math.sin(a) + forward * Math.cos(a);
    }

    /**
     * Required altitude of the model origin above a flat support. The upper face can
     * become the lowest part of the vehicle. Project its two half-widths onto world Y
     * and include the static model top (e.g. a fin above the compact fuselage).
     * The landing gear keeps its normal datum when level and upright.
     */
    public static double clearance(float width, float height, Roof roof, float pitch, float roll) {
        if (pitch == 0 && roll == 0) return 0;
        double p = Math.toRadians(pitch);
        double r = Math.toRadians(roll);
        double cp = Math.cos(p);
        double up = cp * Math.cos(r);
        double box = height * 0.5 * (1 - up);
        double right = cp * Math.sin(r);
        double forward = -Math.sin(p);
        double edge = width * 0.5 * (Math.abs(right) + Math.abs(forward));
        double minimum = Math.max(box, edge - up * height);
        return roof == null ? minimum : Math.max(minimum, roof.clearance(right, up, forward));
    }
}
