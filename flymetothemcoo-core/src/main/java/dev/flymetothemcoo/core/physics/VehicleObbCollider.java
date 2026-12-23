package dev.flymetothemcoo.core.physics;

/**
 * Allocation-free oriented bounding box (OBB) intersection and impulse solver used by the
 * server-authoritative vehicle↔vehicle collision pass.
 *
 * <p>{@link WorldObb}, {@link Contact} and {@link Response} are mutable scratch objects owned by
 * the caller; the static entry points never allocate. The {@code horizontalOnly} path performs a
 * 2D SAT in the XZ plane with a conservative Y-interval gate, so two ground vehicles can never be
 * pushed into the air. The full path runs the standard 15-axis 3D SAT for any pair that contains
 * an airborne vehicle.</p>
 *
 * <p>All velocities are blocks per tick, matching {@link VehiclePhysicsSolver}. The reported
 * {@code impactSpeedMps} is blocks per tick × 20 so it can be compared directly with a pack's
 * {@code collision_safe_speed}.</p>
 */
public final class VehicleObbCollider {
    /** Coefficient of restitution for the low-elastic vehicle-to-vehicle contact. */
    public static final double RESTITUTION = 0.18;
    /** Maximum position correction applied to both bodies in one tick. */
    public static final double MAX_SEPARATION_PER_TICK = 0.45;
    /** Maximum extra position correction granted to one body when the other is wall-blocked. */
    public static final double MAX_TRANSFERRED_SEPARATION = 0.90;
    /** Maximum normal velocity change per body and tick, in blocks per tick. */
    public static final double MAX_IMPULSE_DELTA_V = 0.6;
    /** Cross products shorter than this are treated as parallel-axis degeneracies. */
    private static final double AXIS_EPSILON_SQUARED = 1.0E-8;
    /** Reused SAT scratch; the collider is server-main-thread only. */
    private static final double[][] HORIZONTAL_AXES = new double[4][2];
    private static final double[][] FACE_AXES = new double[6][3];
    private static final double[][] EDGE_AXES = new double[9][3];

    private VehicleObbCollider() {
    }

    /** Mutable world-space OBB with a cached broad-phase AABB. */
    public static final class WorldObb {
        public double centerX;
        public double centerY;
        public double centerZ;
        public double axisXX;
        public double axisXY;
        public double axisXZ;
        public double axisYX;
        public double axisYY;
        public double axisYZ;
        public double axisZX;
        public double axisZY;
        public double axisZZ;
        public double extentX;
        public double extentY;
        public double extentZ;
        public double minX;
        public double minY;
        public double minZ;
        public double maxX;
        public double maxY;
        public double maxZ;

        /**
         * Rebuilds a ground vehicle OBB. The local X axis is the vehicle's right side and local
         * Z is its forward direction, matching both solvers' {@code (-sin yaw, cos yaw)} forward.
         */
        public void updateGround(double x, double y, double z, float yawDegrees,
                                 VehicleCollisionBox box) {
            double yaw = Math.toRadians(yawDegrees);
            double cos = Math.cos(yaw);
            double sin = Math.sin(yaw);
            axisXX = cos;
            axisXY = 0.0;
            axisXZ = sin;
            axisYX = 0.0;
            axisYY = 1.0;
            axisYZ = 0.0;
            axisZX = -sin;
            axisZY = 0.0;
            axisZZ = cos;
            setBody(x, y, z, box, box.centerX(), box.centerY(), box.centerZ());
        }

        /** Rebuilds an airborne OBB with the renderer's yaw/pitch/roll order. */
        public void updateAir(double x, double y, double z, float yawDegrees, float pitchDegrees,
                              float rollDegrees, VehicleCollisionBox box) {
            double yaw = Math.toRadians(yawDegrees);
            double pitch = Math.toRadians(pitchDegrees);
            double roll = Math.toRadians(rollDegrees);
            double cy = Math.cos(yaw);
            double sy = Math.sin(yaw);
            double cp = Math.cos(pitch);
            double sp = Math.sin(pitch);
            double cr = Math.cos(roll);
            double sr = Math.sin(roll);
            // R = Ry(-yaw) * Rx(pitch) * Rz(roll), the exact order used by ProxyModelRenderer.
            // The three fields per row are the local X/Y/Z basis vectors (matrix columns).
            axisXX = cy * cr - sy * sp * sr;
            axisXY = cp * sr;
            axisXZ = sy * cr + cy * sp * sr;
            axisYX = -cy * sr - sy * sp * cr;
            axisYY = cp * cr;
            axisYZ = -sy * sr + cy * sp * cr;
            axisZX = -sy * cp;
            axisZY = -sp;
            axisZZ = cy * cp;
            setBody(x, y, z, box, box.centerX(), box.centerY(), box.centerZ());
        }

        private void setBody(double x, double y, double z, VehicleCollisionBox box,
                             double localX, double localY, double localZ) {
            centerX = x + axisXX * localX + axisYX * localY + axisZX * localZ;
            centerY = y + axisXY * localX + axisYY * localY + axisZY * localZ;
            centerZ = z + axisXZ * localX + axisYZ * localY + axisZZ * localZ;
            extentX = box.halfWidth();
            extentY = box.halfHeight();
            extentZ = box.halfLength();
            double radiusX = Math.abs(axisXX) * extentX + Math.abs(axisYX) * extentY
                    + Math.abs(axisZX) * extentZ;
            double radiusY = Math.abs(axisXY) * extentX + Math.abs(axisYY) * extentY
                    + Math.abs(axisZY) * extentZ;
            double radiusZ = Math.abs(axisXZ) * extentX + Math.abs(axisYZ) * extentY
                    + Math.abs(axisZZ) * extentZ;
            minX = centerX - radiusX;
            maxX = centerX + radiusX;
            minY = centerY - radiusY;
            maxY = centerY + radiusY;
            minZ = centerZ - radiusZ;
            maxZ = centerZ + radiusZ;
        }

        /** @return true when this OBB's world AABB overlaps {@code other}'s AABB */
        public boolean broadPhaseOverlaps(WorldObb other) {
            return minX < other.maxX && other.minX < maxX
                    && minY < other.maxY && other.minY < maxY
                    && minZ < other.maxZ && other.minZ < maxZ;
        }
    }

    /** Reusable narrow-phase result. {@code normal} points from A to B. */
    public static final class Contact {
        public boolean colliding;
        public double depth;
        public double normalX;
        public double normalY;
        public double normalZ;

        public void reset() {
            colliding = false;
            depth = 0.0;
            normalX = 0.0;
            normalY = 0.0;
            normalZ = 0.0;
        }
    }

    /** Reusable impulse/position response. */
    public static final class Response {
        public double separationAX;
        public double separationAY;
        public double separationAZ;
        public double separationBX;
        public double separationBY;
        public double separationBZ;
        public double velocityAX;
        public double velocityAY;
        public double velocityAZ;
        public double velocityBX;
        public double velocityBY;
        public double velocityBZ;
        /** Relative normal closing speed in metres per second (0 when separating). */
        public double impactSpeedMps;

        public void reset() {
            separationAX = 0.0;
            separationAY = 0.0;
            separationAZ = 0.0;
            separationBX = 0.0;
            separationBY = 0.0;
            separationBZ = 0.0;
            velocityAX = 0.0;
            velocityAY = 0.0;
            velocityAZ = 0.0;
            velocityBX = 0.0;
            velocityBY = 0.0;
            velocityBZ = 0.0;
            impactSpeedMps = 0.0;
        }
    }

    /**
     * Narrow-phase test.
     *
     * @param horizontalOnly true for GROUND↔GROUND pairs: 2D XZ SAT with a Y-interval gate
     * @return true when the OBBs overlap; {@code out} then carries the minimum translation axis
     */
    public static boolean test(WorldObb a, WorldObb b, boolean horizontalOnly, Contact out) {
        out.reset();
        if (!a.broadPhaseOverlaps(b)) {
            return false;
        }
        if (horizontalOnly) {
            if (!(a.minY < b.maxY && b.minY < a.maxY)) {
                return false;
            }
            return testHorizontal(a, b, out);
        }
        return test3d(a, b, out);
    }

    private static boolean testHorizontal(WorldObb a, WorldObb b, Contact out) {
        double bestDepth = Double.POSITIVE_INFINITY;
        double bestNormalX = 0.0;
        double bestNormalZ = 0.0;
        // Four candidate axes: A's local X/Z and B's local X/Z (all unit length in XZ).
        HORIZONTAL_AXES[0][0] = a.axisXX;
        HORIZONTAL_AXES[0][1] = a.axisXZ;
        HORIZONTAL_AXES[1][0] = a.axisZX;
        HORIZONTAL_AXES[1][1] = a.axisZZ;
        HORIZONTAL_AXES[2][0] = b.axisXX;
        HORIZONTAL_AXES[2][1] = b.axisXZ;
        HORIZONTAL_AXES[3][0] = b.axisZX;
        HORIZONTAL_AXES[3][1] = b.axisZZ;
        for (double[] axis : HORIZONTAL_AXES) {
            double length = Math.sqrt(axis[0] * axis[0] + axis[1] * axis[1]);
            if (length < 1.0E-9) {
                continue;
            }
            double nx = axis[0] / length;
            double nz = axis[1] / length;
            double radiusA = radius2d(a, nx, nz);
            double radiusB = radius2d(b, nx, nz);
            double distance = (b.centerX - a.centerX) * nx + (b.centerZ - a.centerZ) * nz;
            double overlap = radiusA + radiusB - Math.abs(distance);
            if (overlap <= 0.0) {
                return false;
            }
            if (overlap < bestDepth) {
                bestDepth = overlap;
                double sign = distance >= 0.0 ? 1.0 : -1.0;
                bestNormalX = nx * sign;
                bestNormalZ = nz * sign;
            }
        }
        out.colliding = true;
        out.depth = bestDepth;
        out.normalX = bestNormalX;
        out.normalY = 0.0;
        out.normalZ = bestNormalZ;
        return true;
    }

    private static double radius2d(WorldObb box, double nx, double nz) {
        double dx1 = box.axisXX * nx + box.axisXZ * nz;
        double dz1 = box.axisZX * nx + box.axisZZ * nz;
        return box.extentX * Math.abs(dx1) + box.extentZ * Math.abs(dz1);
    }

    private static boolean test3d(WorldObb a, WorldObb b, Contact out) {
        double bestDepth = Double.POSITIVE_INFINITY;
        double bestNormalX = 0.0;
        double bestNormalY = 0.0;
        double bestNormalZ = 0.0;
        // 6 face axes.
        setAxis(FACE_AXES[0], a.axisXX, a.axisXY, a.axisXZ);
        setAxis(FACE_AXES[1], a.axisYX, a.axisYY, a.axisYZ);
        setAxis(FACE_AXES[2], a.axisZX, a.axisZY, a.axisZZ);
        setAxis(FACE_AXES[3], b.axisXX, b.axisXY, b.axisXZ);
        setAxis(FACE_AXES[4], b.axisYX, b.axisYY, b.axisYZ);
        setAxis(FACE_AXES[5], b.axisZX, b.axisZY, b.axisZZ);
        for (double[] axis : FACE_AXES) {
            double overlap = axisOverlap(a, b, axis[0], axis[1], axis[2]);
            if (overlap < 0.0) {
                return false;
            }
            if (overlap < bestDepth) {
                bestDepth = overlap;
                bestNormalX = axis[0];
                bestNormalY = axis[1];
                bestNormalZ = axis[2];
            }
        }
        // 9 cross-product edge axes.
        crossInto(a.axisXX, a.axisXY, a.axisXZ, b.axisXX, b.axisXY, b.axisXZ, EDGE_AXES[0]);
        crossInto(a.axisXX, a.axisXY, a.axisXZ, b.axisYX, b.axisYY, b.axisYZ, EDGE_AXES[1]);
        crossInto(a.axisXX, a.axisXY, a.axisXZ, b.axisZX, b.axisZY, b.axisZZ, EDGE_AXES[2]);
        crossInto(a.axisYX, a.axisYY, a.axisYZ, b.axisXX, b.axisXY, b.axisXZ, EDGE_AXES[3]);
        crossInto(a.axisYX, a.axisYY, a.axisYZ, b.axisYX, b.axisYY, b.axisYZ, EDGE_AXES[4]);
        crossInto(a.axisYX, a.axisYY, a.axisYZ, b.axisZX, b.axisZY, b.axisZZ, EDGE_AXES[5]);
        crossInto(a.axisZX, a.axisZY, a.axisZZ, b.axisXX, b.axisXY, b.axisXZ, EDGE_AXES[6]);
        crossInto(a.axisZX, a.axisZY, a.axisZZ, b.axisYX, b.axisYY, b.axisYZ, EDGE_AXES[7]);
        crossInto(a.axisZX, a.axisZY, a.axisZZ, b.axisZX, b.axisZY, b.axisZZ, EDGE_AXES[8]);
        for (double[] axis : EDGE_AXES) {
            double lengthSquared = axis[0] * axis[0] + axis[1] * axis[1] + axis[2] * axis[2];
            if (lengthSquared < AXIS_EPSILON_SQUARED) {
                continue;
            }
            double inverseLength = 1.0 / Math.sqrt(lengthSquared);
            double nx = axis[0] * inverseLength;
            double ny = axis[1] * inverseLength;
            double nz = axis[2] * inverseLength;
            double overlap = axisOverlap(a, b, nx, ny, nz);
            if (overlap < 0.0) {
                return false;
            }
            if (overlap < bestDepth) {
                bestDepth = overlap;
                bestNormalX = nx;
                bestNormalY = ny;
                bestNormalZ = nz;
            }
        }
        // Normal points from A to B.
        double direction = (b.centerX - a.centerX) * bestNormalX
                + (b.centerY - a.centerY) * bestNormalY
                + (b.centerZ - a.centerZ) * bestNormalZ;
        if (direction < 0.0) {
            bestNormalX = -bestNormalX;
            bestNormalY = -bestNormalY;
            bestNormalZ = -bestNormalZ;
        }
        out.colliding = true;
        out.depth = bestDepth;
        out.normalX = bestNormalX;
        out.normalY = bestNormalY;
        out.normalZ = bestNormalZ;
        return true;
    }

    private static double axisOverlap(WorldObb a, WorldObb b, double nx, double ny, double nz) {
        double radiusA = projectionRadius(a, nx, ny, nz);
        double radiusB = projectionRadius(b, nx, ny, nz);
        double distance = (b.centerX - a.centerX) * nx
                + (b.centerY - a.centerY) * ny
                + (b.centerZ - a.centerZ) * nz;
        return radiusA + radiusB - Math.abs(distance);
    }

    private static double projectionRadius(WorldObb box, double nx, double ny, double nz) {
        double dotX = box.axisXX * nx + box.axisXY * ny + box.axisXZ * nz;
        double dotY = box.axisYX * nx + box.axisYY * ny + box.axisYZ * nz;
        double dotZ = box.axisZX * nx + box.axisZY * ny + box.axisZZ * nz;
        return box.extentX * Math.abs(dotX) + box.extentY * Math.abs(dotY)
                + box.extentZ * Math.abs(dotZ);
    }

    private static void setAxis(double[] axis, double x, double y, double z) {
        axis[0] = x;
        axis[1] = y;
        axis[2] = z;
    }

    private static void crossInto(double ax, double ay, double az,
                                  double bx, double by, double bz, double[] out) {
        out[0] = ay * bz - az * by;
        out[1] = az * bx - ax * bz;
        out[2] = ax * by - ay * bx;
    }

    /**
     * Computes position separation and the low-elastic normal impulse.
     *
     * <p>Separation is split by inverse mass (heavier vehicles move less). When both bodies are
     * free the total correction is capped at {@link #MAX_SEPARATION_PER_TICK}; a wall-blocked side
     * can have its share transferred by the caller up to {@link #MAX_TRANSFERRED_SEPARATION}.
     * The impulse only fires while the pair is closing ({@code vRel,n < 0}).</p>
     */
    public static void computeResponse(Contact contact, double massA, double massB,
                                       double velocityAX, double velocityAY, double velocityAZ,
                                       double velocityBX, double velocityBY, double velocityBZ,
                                       Response out) {
        out.reset();
        double safeMassA = Double.isFinite(massA) && massA > 0.0 ? massA : 1.0;
        double safeMassB = Double.isFinite(massB) && massB > 0.0 ? massB : 1.0;
        double inverseMassA = 1.0 / safeMassA;
        double inverseMassB = 1.0 / safeMassB;
        double inverseSum = inverseMassA + inverseMassB;
        double nx = contact.normalX;
        double ny = contact.normalY;
        double nz = contact.normalZ;
        double totalSeparation = Math.min(
                Math.max(0.0, contact.depth), MAX_SEPARATION_PER_TICK);
        double shareA = inverseMassA / inverseSum;
        double shareB = inverseMassB / inverseSum;
        double separationA = totalSeparation * shareA;
        double separationB = totalSeparation * shareB;
        out.separationAX = -nx * separationA;
        out.separationAY = -ny * separationA;
        out.separationAZ = -nz * separationA;
        out.separationBX = nx * separationB;
        out.separationBY = ny * separationB;
        out.separationBZ = nz * separationB;

        double relativeNormal = (velocityBX - velocityAX) * nx
                + (velocityBY - velocityAY) * ny
                + (velocityBZ - velocityAZ) * nz;
        double approach = -relativeNormal;
        if (approach > 0.0) {
            double magnitude = (1.0 + RESTITUTION) * approach / inverseSum;
            double deltaA = Math.min(MAX_IMPULSE_DELTA_V, magnitude * inverseMassA);
            double deltaB = Math.min(MAX_IMPULSE_DELTA_V, magnitude * inverseMassB);
            out.velocityAX = velocityAX - nx * deltaA;
            out.velocityAY = velocityAY - ny * deltaA;
            out.velocityAZ = velocityAZ - nz * deltaA;
            out.velocityBX = velocityBX + nx * deltaB;
            out.velocityBY = velocityBY + ny * deltaB;
            out.velocityBZ = velocityBZ + nz * deltaB;
            out.impactSpeedMps = approach * 20.0;
        } else {
            out.velocityAX = velocityAX;
            out.velocityAY = velocityAY;
            out.velocityAZ = velocityAZ;
            out.velocityBX = velocityBX;
            out.velocityBY = velocityBY;
            out.velocityBZ = velocityBZ;
        }
    }
}
