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

    /** Local bounds of the model's highest visible vertices, independent of the SAT core. */
    public record Roof(double minX, double maxX, double y, double minZ, double maxZ) {
        double clearance(double rightY, double upY, double forwardY) {
            return -upY * y - rightY * (rightY < 0 ? maxX : minX)
                    - forwardY * (forwardY < 0 ? maxZ : minZ);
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
