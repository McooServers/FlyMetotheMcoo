package dev.flymetothemcoo.adapter262.client.camera;

import dev.flymetothemcoo.adapter262.client.camera.CameraAttitudeMath.CameraAxesPolicy;
import dev.flymetothemcoo.adapter262.client.compat.McooFlightSimCompat;
import dev.flymetothemcoo.adapter262.client.config.ClientSettings;
import dev.flymetothemcoo.api.CameraFollowOptions;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/**
 * Resolves the winning provider's temporary options over the current client preferences, then
 * delegates to the pure {@link CameraAxesPolicy#resolvePolicy} table. All mixins use this entry
 * point so first-person rendering, the cull frustum and the third-person anchor never disagree.
 */
public final class CameraPolicyResolver {
    private CameraPolicyResolver() {
    }

    public static CameraAxesPolicy resolve(boolean detached, boolean localPlayer, boolean managed,
                                           boolean hasTelemetry, boolean mouseFlight) {
        CameraAxesPolicy policy = resolve(detached, localPlayer, managed, hasTelemetry, mouseFlight,
                MouseFlight.FREE_LOOK_KEY.isDown(), ClientSettings.get(),
                McooFlightSimCompat.cameraOverride());
        if (!policy.followPitch() && localPlayer && managed && hasTelemetry && McooFlightSimCompat.viewPitchLocked()) {
            return new CameraAxesPolicy(policy.followYaw(), true, policy.followRoll(), true,
                    policy.thirdPersonBodyOffset());
        }
        return policy;
    }

    static CameraAxesPolicy resolve(boolean detached, boolean localPlayer, boolean managed,
                                    boolean hasTelemetry, boolean mouseFlight, boolean freeLook,
                                    ClientSettings settings, CameraFollowOptions override) {
        if (override != null) {
            return CameraAxesPolicy.resolvePolicy(detached, localPlayer, managed, hasTelemetry,
                    false, freeLook, override.threeAxisFreeCamera(),
                    override.firstPersonAttitudeFollow(), override.thirdPersonAttitudeFollow(),
                    override.followYaw(), override.followPitch(), override.followRoll(),
                    override.cameraAttitudeSync(), override.thirdPersonRollSync());
        }
        return CameraAxesPolicy.resolvePolicy(
                detached,
                localPlayer,
                managed,
                hasTelemetry,
                mouseFlight,
                freeLook,
                settings.threeAxisFreeCamera(),
                settings.firstPersonAttitudeFollow(),
                settings.thirdPersonAttitudeFollow(),
                settings.followYaw(),
                settings.followPitch(),
                settings.followRoll(),
                settings.cameraAttitudeSync(),
                settings.thirdPersonRollSync(),
                settings.mouseFlightAttitudeSync());
    }

    static boolean mouseFlightEnabled(boolean requested, CameraFollowOptions override) {
        return requested && override == null;
    }

    /** Keep the passenger tick and its interpolated view on the same yaw policy. */
    public static boolean suppressSeatYaw(Entity proxy) {
        CameraFollowOptions override = McooFlightSimCompat.cameraOverride();
        if (override != null) {
            return suppressYaw(override);
        }
        if (MouseFlight.isEnabledFor(proxy)) {
            return true;
        }
        boolean detached = !Minecraft.getInstance().options.getCameraType().isFirstPerson();
        return suppressSeatYaw(detached, MouseFlight.FREE_LOOK_KEY.isDown(), ClientSettings.get());
    }

    static boolean suppressSeatYaw(boolean detached, boolean freeLook, ClientSettings settings) {
        if (settings == null) {
            return freeLook;
        }
        return suppressSeatYaw(detached, freeLook, settings.threeAxisFreeCamera(),
                settings.firstPersonAttitudeFollow(), settings.thirdPersonAttitudeFollow(),
                settings.followYaw());
    }

    static boolean suppressSeatYaw(boolean detached, boolean freeLook, boolean threeAxis,
                                   boolean firstFollow, boolean thirdFollow, boolean followYaw) {
        if (freeLook) {
            return true;
        }
        if (!threeAxis) {
            return false;
        }
        return detached
                ? !thirdFollow || !followYaw
                : firstFollow && !followYaw;
    }

    private static boolean suppressYaw(CameraFollowOptions override) {
        boolean detached = !Minecraft.getInstance().options.getCameraType().isFirstPerson();
        return !CameraAxesPolicy.resolveYaw(detached, MouseFlight.FREE_LOOK_KEY.isDown(),
                override.threeAxisFreeCamera(), override.firstPersonAttitudeFollow(),
                override.thirdPersonAttitudeFollow(), override.followYaw());
    }

    /** Outside a lease keep the passenger tick and partial-tick interpolation on the same rule. */
    public static boolean suppressYawInterpolation(Entity proxy) {
        return suppressSeatYaw(proxy);
    }
}
