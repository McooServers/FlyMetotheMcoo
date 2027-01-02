package dev.flymetothemcoo.adapter262.client.camera;

import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyConfigPayload;
import dev.flymetothemcoo.adapter262.client.compat.McooFlightSimCompat;
import dev.flymetothemcoo.adapter262.client.config.ClientSettings;
import dev.flymetothemcoo.adapter262.client.input.VehicleKeyBindings;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry.ClientProxyState;
import dev.flymetothemcoo.core.ProxyTags;
import dev.flymetothemcoo.core.input.MouseSteering;
import net.minecraft.client.Camera;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Mouse steering and free-look camera mode ported from ImmersiveAircraft 26.2 {@code MouseFlight}
 * (GPL-3.0) and adapted to vanilla proxy entities.
 */
public final class MouseFlight {
    public static final float CROSSHAIR_HEIGHT = 0.33f;
    private static final double AIM_RETURN_DELAY_SECONDS = 0.15;

    public static final KeyMapping MOUSE_CONTROL_KEY = VehicleKeyBindings.MOUSE_CONTROL_KEY;
    public static final KeyMapping FREE_LOOK_KEY = VehicleKeyBindings.FREE_LOOK_KEY;

    private static Entity activeProxy;
    // The player's per-mount switch survives a provider taking the mouse temporarily.
    private static boolean requested;
    private static boolean enabled;
    private static boolean freeLooking;
    private static boolean defaultApplied;
    private static float targetYaw;
    private static float targetPitch;
    private static double aimIdleSeconds;
    private static float returnYawSide;
    private static float returnPitchSide;

    private MouseFlight() {
    }

    public static void init() {
        // Ensures keybindings register during client initialization.
    }

    public static void tick(Minecraft client) {
        LocalPlayer player = client.player;
        Entity current = player != null && isOwnedOrActiveProxy(player.getRootVehicle())
                ? player.getRootVehicle()
                : null;

        if (current != activeProxy) {
            if (enabled && player != null && activeProxy != null && player.getRootVehicle() == activeProxy) {
                setEnabled(client, player, false);
            }
            requested = false;
            enabled = false;
            freeLooking = false;
            activeProxy = current;
            defaultApplied = false;
            resetAimReturn();
        }

        boolean acceptsInput = client.gui.screen() == null && client.isWindowActive();
        boolean groundVehicle = current != null && isGroundVehicle(current);
        while (MOUSE_CONTROL_KEY.consumeClick()) {
            if (activeProxy == null || player == null || !acceptsInput || groundVehicle) {
                continue;
            }
            setEnabled(client, player, !requested);
            defaultApplied = true;
            player.sendOverlayMessage(Component.translatable(requested
                    ? "flymetothemcoo.mouse_flight.on"
                    : "flymetothemcoo.mouse_flight.off",
                    FREE_LOOK_KEY.getTranslatedKeyMessage()));
        }

        // Apply only the local client preference; the pack's legacy enabled_by_default flag must
        // not silently turn mouse control on again.
        if (player != null && activeProxy != null && !defaultApplied) {
            defaultApplied = true;
            requested = ClientSettings.get().mouseFlightDefault();
        }

        syncCameraOverride(client);
        if (!enabled || player == null || activeProxy == null || !acceptsInput) {
            resetAimReturn();
            return;
        }

        boolean looking = FREE_LOOK_KEY.isDown();
        if (freeLooking && !looking) {
            setView(player, targetYaw, targetPitch);
            resetAimReturn();
        }

        freeLooking = looking;
        if (!freeLooking) {
            targetYaw = player.getYRot();
            targetPitch = player.getXRot();
        }
    }

    /** Runs after vanilla processes the pointer, once per rendered frame while the mouse is grabbed. */
    public static void updateAimReturn(Minecraft client, boolean mouseMoved, double elapsedSeconds) {
        LocalPlayer player = client.player;
        if (mouseMoved || player == null || !isEnabled() || player.getRootVehicle() != activeProxy
                || client.gui.screen() != null || freeLooking || FREE_LOOK_KEY.isDown()) {
            resetAimReturn();
            return;
        }
        if (!Double.isFinite(elapsedSeconds) || elapsedSeconds <= 0) {
            return;
        }
        double frameTime = Math.min(elapsedSeconds, 0.05);
        double previousIdleSeconds = aimIdleSeconds;
        aimIdleSeconds = Math.min(previousIdleSeconds + frameTime,
                AIM_RETURN_DELAY_SECONDS + MouseSteering.AIM_RETURN_RAMP_SECONDS);
        if (aimIdleSeconds <= AIM_RETURN_DELAY_SECONDS) {
            return;
        }

        ClientProxyState state = ClientProxyStateRegistry.get(activeProxy);
        float yaw = player.getYRot();
        float pitch = player.getXRot();
        float vehicleYaw = state != null && state.hasTelemetry ? state.yaw : activeProxy.getYRot();
        float vehiclePitch = state != null && state.hasTelemetry ? state.pitch : activeProxy.getXRot();
        float yawError = Mth.wrapDegrees(yaw - vehicleYaw);
        float pitchError = pitch - Mth.clamp(vehiclePitch, -90.0f, 90.0f);
        if (previousIdleSeconds <= AIM_RETURN_DELAY_SECONDS) {
            frameTime -= AIM_RETURN_DELAY_SECONDS - previousIdleSeconds;
            returnYawSide = Math.signum(yawError);
            returnPitchSide = Math.signum(pitchError);
        }

        double returnAge = Math.max(0.0, previousIdleSeconds - AIM_RETURN_DELAY_SECONDS);
        float yawStep = MouseSteering.aimReturnStep(yawError, returnYawSide, returnAge, frameTime);
        float pitchStep = MouseSteering.aimReturnStep(pitchError, returnPitchSide, returnAge, frameTime);
        if (yawStep == yawError) {
            returnYawSide = 0f;
        }
        if (pitchStep == pitchError) {
            returnPitchSide = 0f;
        }
        if (yawStep != 0f || pitchStep != 0f) {
            setView(player, yaw - yawStep, pitch - pitchStep);
        }
    }

    private static void resetAimReturn() {
        aimIdleSeconds = 0.0;
    }

    public static void setEnabled(Minecraft client, LocalPlayer player, boolean value) {
        requested = value && player != null && activeProxy != null;
        syncCameraOverride(client);
    }

    /**
     * Also called immediately after provider arbitration, before reading native axes. The existing
     * view conversion runs only on the transition and refreshes both targets, so a released mouse
     * never steers toward the pre-override heading.
     */
    public static void syncCameraOverride(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null || activeProxy == null || player.getRootVehicle() != activeProxy) {
            requested = false;
            enabled = false;
            freeLooking = false;
            return;
        }
        // Ground vehicles keep a free look camera: the mouse must never drive steering/pitch,
        // even if the player enabled mouse flight while flying another vehicle earlier.
        boolean value = !isGroundVehicle(activeProxy)
                && CameraPolicyResolver.mouseFlightEnabled(requested,
                McooFlightSimCompat.cameraOverride());
        if (enabled == value) {
            return;
        }
        enabled = value;
        freeLooking = false;
        resetAimReturn();

        Camera camera = client.gameRenderer.mainCamera();
        float tickDelta = camera.getCameraEntityPartialTicks(client.getDeltaTracker());
        ClientProxyState state = ClientProxyStateRegistry.get(activeProxy);
        float proxyYaw = state != null ? state.yaw(tickDelta) : activeProxy.getViewYRot(tickDelta);
        float currentYaw = state != null && state.hasTelemetry
                ? state.yaw : activeProxy.getYRot();
        float proxyPitch = state != null ? state.pitch(tickDelta) : activeProxy.getViewXRot(tickDelta);
        float yawOffset = proxyYaw - currentYaw;
        float pitchOffset = client.options.getCameraType().isFirstPerson() ? proxyPitch : 0.0f;
        float viewOffset = getCameraPitchOffset(camera, tickDelta);
        if (client.options.getCameraType().isMirrored()) {
            viewOffset = -viewOffset;
        }
        float sign = enabled ? 1.0f : -1.0f;
        setView(player, player.getYRot() + sign * yawOffset, player.getXRot() + sign * (pitchOffset - viewOffset));

        targetYaw = player.getYRot();
        targetPitch = player.getXRot();
    }

    public static void forceSetEnabled(Minecraft client, boolean value) {
        LocalPlayer player = client.player;
        activeProxy = player != null && isOwnedOrActiveProxy(player.getRootVehicle())
                ? player.getRootVehicle() : null;
        defaultApplied = true;
        setEnabled(client, player, value);
    }

    private static void setView(LocalPlayer player, float yaw, float pitch) {
        player.setYRot(yaw);
        player.yRotO = yaw;
        player.setXRot(Mth.clamp(pitch, -90.0f, 90.0f));
        player.xRotO = player.getXRot();
        if (activeProxy != null) {
            activeProxy.onPassengerTurned(player);
        }
    }

    public static boolean isEnabledFor(Entity vehicle) {
        return activeProxy == vehicle && !isGroundVehicle(vehicle) && isEnabled();
    }

    /** Ground proxies never let MouseFlight read or move the player's view axes. */
    private static boolean isGroundVehicle(Entity vehicle) {
        if (vehicle == null) {
            return false;
        }
        ClientProxyState state = ClientProxyStateRegistry.get(vehicle);
        return state != null && state.config != null && !state.config.airplane();
    }

    public static boolean isPiloting(Entity vehicle) {
        return activeProxy != null && activeProxy == vehicle;
    }

    public static boolean isEnabled() {
        return activeProxy != null && CameraPolicyResolver.mouseFlightEnabled(enabled,
                McooFlightSimCompat.cameraOverride());
    }

    /** The local mount preference remains editable while the winning provider owns the mouse. */
    public static boolean isRequested() {
        return activeProxy != null && requested;
    }

    public static float targetYaw() {
        return targetYaw;
    }

    public static float targetPitch() {
        return targetPitch;
    }

    public static float getCameraPitchOffset(Camera camera, float tickDelta) {
        float fov = ((CameraFovAccess) camera).flyme$getFov(tickDelta);
        return (float) (Math.atan((1.0 - 2.0 * CROSSHAIR_HEIGHT) * Math.tan(fov * Mth.DEG_TO_RAD * 0.5))
                * Mth.RAD_TO_DEG);
    }

    public static float yawInput(Entity vehicle, float manualInput) {
        Minecraft client = Minecraft.getInstance();
        if (!isEnabledFor(vehicle) || manualInput != 0.0f || client.gui.screen() != null || !client.isWindowActive()) {
            return manualInput;
        }
        ClientProxyState state = ClientProxyStateRegistry.get(vehicle);
        ProxyConfigPayload config = state != null ? state.config : null;
        float speed = config != null ? config.yawSpeed() : 3.5f;
        float sensitivity = (config != null ? config.mouseFlightSensitivity() : 1.0f)
                * ClientSettings.get().mouseFlightSensitivity();
        float deadzone = config != null
                ? config.mouseFlightDeadzone() : MouseSteering.DEFAULT_DEADZONE_FRACTION;
        float vehicleYaw = state != null && state.hasTelemetry ? state.yaw : vehicle.getYRot();
        float pressingX = state != null ? state.pressingInterpolatedX.getSmooth() : 0.0f;
        float error = -Mth.wrapDegrees(targetYaw - vehicleYaw);
        return MouseSteering.axisInput(error, deadzone, 180.0f, speed, sensitivity, pressingX);
    }

    public static float pitchInput(Entity vehicle, float manualInput) {
        Minecraft client = Minecraft.getInstance();
        ClientProxyState state = ClientProxyStateRegistry.get(vehicle);
        boolean airplane = state == null || state.config == null || state.config.airplane();
        boolean onGround = state != null ? state.onGround : vehicle.onGround();
        if (!isEnabledFor(vehicle) || !airplane || onGround || manualInput != 0.0f
                || client.gui.screen() != null || !client.isWindowActive()) {
            return manualInput;
        }
        float speed = state != null && state.config != null ? state.config.pitchSpeed() : 3.5f;
        float sensitivity = (state != null && state.config != null
                ? state.config.mouseFlightSensitivity() : 1.0f)
                * ClientSettings.get().mouseFlightSensitivity();
        float deadzone = state != null && state.config != null
                ? state.config.mouseFlightDeadzone() : MouseSteering.DEFAULT_DEADZONE_FRACTION;
        float vehiclePitch = state != null && state.hasTelemetry ? state.pitch : vehicle.getXRot();
        float pressingZ = state != null ? state.pressingInterpolatedZ.getSmooth() : 0.0f;
        float error = targetPitch - vehiclePitch;
        return MouseSteering.axisInput(error, deadzone, 90.0f, speed, sensitivity, pressingZ);
    }

    /** Both renderers project the same IA marker in their own logical viewport. */
    @FunctionalInterface
    public interface HudPixels {
        void fill(int left, int top, int right, int bottom, int color);
    }

    public static void renderHud(int width, int height, HudPixels graphics) {
        Minecraft client = Minecraft.getInstance();
        if (!isEnabled() || client.gui.screen() != null || client.gui.hud.isHidden()) {
            return;
        }
        Camera camera = client.gameRenderer.mainCamera();
        float tickDelta = camera.getCameraEntityPartialTicks(client.getDeltaTracker());
        double fov = camera.getFov();
        float focalLength = (float) (height / (2.0 * Math.tan(fov * Mth.DEG_TO_RAD * 0.5)));

        // Draw target aim marker when detached (first-person vanilla crosshair is already shifted by HudMixin)
        if (camera.isDetached()) {
            int cx = width / 2;
            int cy = Math.round(height * CROSSHAIR_HEIGHT);
            graphics.fill(cx - 5, cy, cx + 6, cy + 1, 0xCCFFFFFF);
            graphics.fill(cx, cy - 5, cx + 1, cy + 6, 0xCCFFFFFF);
        }

        ClientProxyState state = ClientProxyStateRegistry.get(activeProxy);
        float yaw = state != null ? state.yaw(tickDelta) : activeProxy.getViewYRot(tickDelta);
        float pitch = state != null ? state.pitch(tickDelta) : activeProxy.getViewXRot(tickDelta);
        drawNoseDirection(graphics, width, height, camera, Vec3.directionFromRotation(pitch, yaw), focalLength);
    }

    private static void drawNoseDirection(HudPixels graphics, int width, int height, Camera camera,
                                          Vec3 direction, float focalLength) {
        Vector3f vector = direction.toVector3f();
        float depth = vector.dot(camera.forwardVector());
        if (depth <= 0.0f) {
            return;
        }

        float x = width * 0.5f - vector.dot(camera.leftVector()) * focalLength / depth;
        float y = height * 0.5f - vector.dot(camera.upVector()) * focalLength / depth;
        if (x < 8 || y < 8 || x >= width - 8 || y >= height - 8) {
            return;
        }

        int ix = Math.round(x);
        int iy = Math.round(y);
        int color = 0xFF4ADE80;
        graphics.fill(ix - 4, iy - 4, ix + 5, iy - 3, color);
        graphics.fill(ix - 4, iy + 4, ix + 5, iy + 5, color);
        graphics.fill(ix - 4, iy - 3, ix - 3, iy + 4, color);
        graphics.fill(ix + 4, iy - 3, ix + 5, iy + 4, color);
        graphics.fill(ix, iy, ix + 1, iy + 1, color);
    }

    private static boolean isOwnedOrActiveProxy(Entity entity) {
        if (entity == null) {
            return false;
        }
        if (ClientProxyStateRegistry.isManagedProxy(entity)) {
            return true;
        }
        return entity.getCustomName() != null && ProxyTags.PROXY.equals(entity.getCustomName().getString());
    }
}
