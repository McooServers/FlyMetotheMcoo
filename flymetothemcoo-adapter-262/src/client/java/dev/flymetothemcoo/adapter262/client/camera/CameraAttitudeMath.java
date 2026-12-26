package dev.flymetothemcoo.adapter262.client.camera;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * Pure JOML math and policy shared by the camera mixins and their unit tests.
 *
 * <p>The legacy renderer applied the vehicle roll/pitch directly to the projection-side
 * {@code PoseStack} (before the camera view matrix). Sync mode moves exactly that rotation into
 * {@code Camera.rotation}, and therefore must satisfy:</p>
 *
 * <pre>V_new = R_vehicle * V_old</pre>
 *
 * <p>where {@code V_old}/{@code V_new} are the camera view rotations and
 * {@code R_vehicle = Rz(roll) * Rx(pitch)} in the same order the legacy pose stack used. The
 * cockpit offset keeps using a {@code C * T * C^-1} conjugation, with {@code C} switched from the
 * legacy view to the synced view, so the final world transform stays bit-for-bit equivalent
 * (within float precision) to the pre-change pipeline.</p>
 *
 * <p>All angles are degrees. This class has no Minecraft dependency and is exercised directly by
 * JUnit.</p>
 */
public final class CameraAttitudeMath {
    private static final float DEG_TO_RAD = (float) (Math.PI / 180.0);
    private static final float RAD_TO_DEG = (float) (180.0 / Math.PI);
    private static final Vector3fc BASE_FORWARDS = new Vector3f(0.0f, 0.0f, -1.0f);
    private static final Vector3fc BASE_UP = new Vector3f(0.0f, 1.0f, 0.0f);
    private static final Vector3fc BASE_LEFT = new Vector3f(-1.0f, 0.0f, 0.0f);

    private CameraAttitudeMath() {
    }

    /**
     * Returns {@code R_vehicle = Rz(roll) * Rx(pitch)}, matching the legacy
     * {@code mulPose(ZP(roll)); mulPose(XP(pitch))} order.
     */
    public static Quaternionf vehicleLocalRotation(float pitchDegrees, float rollDegrees) {
        return rollRotation(rollDegrees)
                .mul(new Quaternionf().rotationX(pitchDegrees * DEG_TO_RAD));
    }

    private static Quaternionf rollRotation(float degrees) {
        // Continuous rolls cross ±180°. JOML 1.10.8 rotationZ derives cos from the rounded
        // float sine, losing the small half-angle cosine (and thus the bank) near this seam.
        double half = Math.toRadians(degrees) * 0.5;
        return new Quaternionf(0f, 0f, (float) Math.sin(half), (float) Math.cos(half));
    }

    /**
     * Rebuilds the exact Minecraft 26.2 {@code Camera.rotation} quaternion:
     * {@code rotationYXZ(PI - yRot, -xRot, 0)} (angles in radians).
     *
     * <p>This matches {@code Camera#setRotation(float, float)} byte-for-byte, so the horizontal
     * convention is authoritative: {@code yRot = 0°} faces +Z (south), {@code +90°} faces -X
     * (west).</p>
     */
    public static Quaternionf baseCameraRotation(float cameraXRotDegrees,
                                                 float cameraYRotDegrees) {
        return new Quaternionf().rotationYXZ(
                (float) Math.PI - cameraYRotDegrees * DEG_TO_RAD,
                -cameraXRotDegrees * DEG_TO_RAD,
                0.0f);
    }

    /**
     * Rebuilds the Minecraft camera view rotation from Euler angles:
     * {@code Rx(xRot) * Ry(yRot + 180°)}, the conjugate of
     * {@link #baseCameraRotation(float, float)}. This equals the legacy pose stack's
     * {@code Axis.XP.rotationDegrees(xRot).mul(Axis.YP.rotationDegrees(yRot + 180°))}.
     */
    public static Quaternionf baseViewRotation(float cameraXRotDegrees,
                                               float cameraYRotDegrees) {
        return baseCameraRotation(cameraXRotDegrees, cameraYRotDegrees).conjugate();
    }

    /**
     * Returns the synced view rotation {@code V_new = R_vehicle * V_old}.
     *
     * <p>Left multiplication matches where the legacy pose stack applied the rotation relative to
     * the camera view (projection side), which is what keeps the world projection unchanged.</p>
     */
    public static Quaternionf syncedViewRotation(Quaternionfc baseView, float pitchDegrees,
                                                 float rollDegrees) {
        return vehicleLocalRotation(pitchDegrees, rollDegrees)
                .mul(new Quaternionf(baseView));
    }

    /**
     * Returns the view-space counterpart of {@code CameraMixin.flyme$shipLook}. The camera
     * rotation is post-multiplied by {@code Ry(-shipYaw) * Rx(shipPitch)}, so the corresponding
     * view is left-multiplied by {@code Rx(-shipPitch) * Ry(shipYaw)}.
     *
     * <p>Returns the input instance untouched when both angles are zero, keeping the common
     * no-look path allocation-free.</p>
     *
     * @param view view rotation to extend
     * @param shipYawDegrees ship look yaw in degrees, positive right
     * @param shipPitchDegrees ship look pitch in degrees, positive down
     * @return the extended view rotation
     */
    public static Quaternionf withShipLook(Quaternionf view, float shipYawDegrees,
                                           float shipPitchDegrees) {
        if (shipYawDegrees == 0f && shipPitchDegrees == 0f) {
            return view;
        }
        return new Quaternionf().rotationX(-shipPitchDegrees * DEG_TO_RAD)
                .mul(new Quaternionf().rotationY(shipYawDegrees * DEG_TO_RAD))
                .mul(view);
    }

    /**
     * Returns the {@code Camera.rotation} quaternion whose inverse is the synced view:
     * {@code rotation_new = rotation_old * R_vehicle^-1}.
     */
    public static Quaternionf syncedCameraRotation(Quaternionfc baseCameraRotation,
                                                   float pitchDegrees, float rollDegrees) {
        return new Quaternionf(baseCameraRotation)
                .mul(vehicleLocalRotation(pitchDegrees, rollDegrees).conjugate());
    }

    /** Writes the Minecraft camera direction vectors from the synced rotation. */
    public static void updateDirections(Quaternionfc cameraRotation, Vector3f forwards,
                                        Vector3f up, Vector3f left) {
        cameraRotation.transform(BASE_FORWARDS, forwards);
        cameraRotation.transform(BASE_UP, up);
        cameraRotation.transform(BASE_LEFT, left);
    }

    /**
     * Extracts the vehicle roll from the synced view relative to the unmodified base view.
     *
     * <p>{@code V_new * V_old^-1 = R_vehicle = Rz(roll) * Rx(pitch)}, whose roll component is
     * exactly {@code atan2(m01, m00)} regardless of the base yaw/pitch (JOML's {@code m01} is the
     * second row of the first column). Returns degrees in {@code [-180, 180)}.</p>
     */
    public static float extractRoll(Quaternionfc syncedView, Quaternionfc baseView) {
        Matrix4f relative = new Matrix4f().rotation(syncedView)
                .mul(new Matrix4f().rotation(baseView).invert());
        return (float) Math.atan2(relative.m01(), relative.m00()) * RAD_TO_DEG;
    }

    /**
     * Builds the third-person camera rotation from the vehicle attitude and an optional bank.
     *
     * <p>The pitch/yaw Euler pair is authoritative for the view direction and roll is applied
     * around the camera's local view axis ({@code base * Rz(-roll)}), matching how a first-person
     * camera carries the same bank. JOML's rotation conventions are locked to vanilla
     * {@code Camera#setRotation}.</p>
     */
    public static Quaternionf thirdPersonCameraRotation(float pitchDegrees, float yawDegrees,
                                                        float rollDegrees) {
        return baseCameraRotation(pitchDegrees, yawDegrees)
                .mul(rollRotation(-rollDegrees));
    }

    /**
     * Camera-space displacement used by the third-person body-local follow.
     *
     * <p>Matches vanilla {@code Camera#move(float,float,float)}: {@code move(-distance, 0, 0)}
     * backs the camera up along its local forwards axis, then {@code move(0, yOffset, 0)} raises
     * it along the locally rolled up axis. The returned vector is the world-space offset from the
     * eye anchor.</p>
     */
    public static Vector3f thirdPersonOffset(float distance, float yOffset, float pitchDegrees,
                                             float yawDegrees, float rollDegrees) {
        Quaternionf rotation = thirdPersonCameraRotation(pitchDegrees, yawDegrees, rollDegrees);
        Vector3f offset = new Vector3f(0.0f, 0.0f, distance).rotate(rotation);
        offset.add(new Vector3f(0.0f, yOffset, 0.0f).rotate(rotation));
        return offset;
    }

    /**
     * Immutable camera policy resolved once per frame from the client settings.
     *
     * <p>This is the single decision point for every camera-attitude write. It intentionally has
     * no Minecraft dependency so every branch can be exercised by JUnit.</p>
     *
     * @param followYaw           the camera yaw tracks the vehicle (or the free-look yaw does not)
     * @param followPitch         the camera pitch includes the vehicle pitch
     * @param followRoll          the camera matrix includes the vehicle roll
     * @param syncCameraRotation  {@code Camera.rotation} must be rebuilt from the vehicle attitude
     * @param thirdPersonBodyOffset the third-person anchor is recomputed in vehicle-local axes
     */
    public record CameraAxesPolicy(boolean followYaw, boolean followPitch, boolean followRoll,
                                   boolean syncCameraRotation,
                                   boolean thirdPersonBodyOffset) {
        /** Fully detached, level vanilla camera. */
        public static final CameraAxesPolicy NONE =
                new CameraAxesPolicy(false, false, false, false, false);

        /** Seat ticks and partial-tick interpolation need only the heading, without a new policy. */
        static boolean resolveYaw(boolean detached, boolean freeLookDown, boolean threeAxis,
                                  boolean firstFollow, boolean thirdFollow, boolean followYaw) {
            if (freeLookDown) {
                return false;
            }
            return detached ? threeAxis && thirdFollow && followYaw
                    : !threeAxis || !firstFollow || followYaw;
        }

        /**
         * Resolves the effective axes for one camera frame.
         *
         * <p>Default settings ({@code threeAxisFreeCamera=false}, {@code cameraAttitudeSync=true},
         * {@code thirdPersonRollSync=false}) keep the first-person pipeline identical to
         * {@code 26.33.63+26.2} and leave the third-person horizon level.</p>
         */
        public static CameraAxesPolicy resolvePolicy(
                boolean detached,
                boolean localPlayer,
                boolean managed,
                boolean hasTelemetry,
                boolean mouseFlight,
                boolean freeLookDown,
                boolean threeAxisFreeCamera,
                boolean firstPersonFollow,
                boolean thirdPersonFollow,
                boolean followYawSetting,
                boolean followPitchSetting,
                boolean followRollSetting,
                boolean firstPersonRollSync,
                boolean thirdPersonRollSync) {
            return resolvePolicy(detached, localPlayer, managed, hasTelemetry, mouseFlight,
                    freeLookDown, threeAxisFreeCamera, firstPersonFollow, thirdPersonFollow,
                    followYawSetting, followPitchSetting, followRollSetting, firstPersonRollSync,
                    thirdPersonRollSync, false);
        }

        /**
         * Resolves the effective axes for one camera frame, including the optional
         * {@code mouseFlightAttitudeSync} preference that preserves roll-only horizon sync while
         * MouseFlight owns world yaw and pitch.
         */
        public static CameraAxesPolicy resolvePolicy(
                boolean detached,
                boolean localPlayer,
                boolean managed,
                boolean hasTelemetry,
                boolean mouseFlight,
                boolean freeLookDown,
                boolean threeAxisFreeCamera,
                boolean firstPersonFollow,
                boolean thirdPersonFollow,
                boolean followYawSetting,
                boolean followPitchSetting,
                boolean followRollSetting,
                boolean firstPersonRollSync,
                boolean thirdPersonRollSync,
                boolean mouseFlightAttitudeSync) {
            if (!localPlayer || !managed || !hasTelemetry) {
                // Non-local cameras, unmanaged vehicles and missing telemetry keep a level view.
                return NONE;
            }
            if (mouseFlight) {
                if (!mouseFlightAttitudeSync) {
                    return NONE;
                }
                // MouseFlight already drives world yaw and pitch via player yRot/xRot; apply only
                // roll around the view axis so the horizon breaks level without doubling pitch.
                if (!detached) {
                    boolean roll = (threeAxisFreeCamera && firstPersonFollow)
                            ? (followRollSetting || firstPersonRollSync)
                            : firstPersonRollSync;
                    return new CameraAxesPolicy(false, false, roll, roll, false);
                }
                boolean freeActive = threeAxisFreeCamera && thirdPersonFollow && !freeLookDown;
                boolean roll = (freeActive && followRollSetting) || thirdPersonRollSync;
                return new CameraAxesPolicy(false, false, roll, roll, false);
            }
            boolean yaw = resolveYaw(detached, freeLookDown, threeAxisFreeCamera,
                    firstPersonFollow, thirdPersonFollow, followYawSetting);
            if (!detached) {
                if (threeAxisFreeCamera && firstPersonFollow) {
                    boolean pitch = followPitchSetting;
                    boolean roll = followRollSetting || firstPersonRollSync;
                    return new CameraAxesPolicy(yaw, pitch, roll, pitch || roll, false);
                }
                // Legacy first-person pipeline: frame the cockpit with the vehicle roll/pitch.
                boolean roll = firstPersonRollSync;
                return new CameraAxesPolicy(yaw, roll, roll, roll, false);
            }
            boolean freeActive = threeAxisFreeCamera && thirdPersonFollow && !freeLookDown;
            boolean pitch = freeActive && followPitchSetting;
            boolean roll = (freeActive && followRollSetting) || thirdPersonRollSync;
            boolean sync = yaw || pitch || roll;
            return new CameraAxesPolicy(yaw, pitch, roll, sync, freeActive && sync);
        }
    }

    /**
     * Legacy vehicle orientation used to rotate the cockpit offset into world axes:
     * {@code Ry(-yaw) * Rx(pitch) * Rz(roll)}, matching the historical
     * {@code Axis.YP.rotationDegrees(-yaw)} calls ({@code Axis.YP.rotation} applies a positive
     * rotationY in MC 26.2).
     */
    public static Quaternionf vehicleOrientation(float yawDegrees, float pitchDegrees,
                                                 float rollDegrees) {
        return new Quaternionf().rotationY(-yawDegrees * DEG_TO_RAD)
                .mul(new Quaternionf().rotationX(pitchDegrees * DEG_TO_RAD))
                .mul(rollRotation(rollDegrees));
    }

    /**
     * Single predicate controlling every camera-attitude write. Detached (third person), non-local
     * camera entities, unmanaged vehicles, the disabled client setting and MouseFlight all keep
     * the vanilla level camera.
     */
    public static boolean shouldSync(boolean detached, boolean localPlayer, boolean managed,
                                     boolean settingEnabled, boolean mouseFlight) {
        return !detached && localPlayer && managed && settingEnabled && !mouseFlight;
    }
}
