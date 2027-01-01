package dev.flymetothemcoo.adapter262.client.input;

import com.mojang.blaze3d.platform.InputConstants;
import dev.flymetothemcoo.adapter262.client.compat.GroundControlProviderBridge;
import dev.flymetothemcoo.adapter262.client.compat.McooFlightSimCompat;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry;
import java.util.ArrayList;
import dev.flymetothemcoo.adapter262.client.config.ClientSettings;
import dev.flymetothemcoo.adapter262.client.net.ClientGuiState;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import java.util.List;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

/**
 * Single registry for every FlyMe client key binding, sharing the
 * {@code key.category.flymetothemcoo.controls} category so options stay grouped.
 */
public final class VehicleKeyBindings {
    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(
            Identifier.fromNamespaceAndPath(FlyMeToTheMcoo.MOD_ID, "controls"));

    public static final KeyMapping OPEN_GARAGE_KEY = register("open_garage", GLFW.GLFW_KEY_V);
    public static final KeyMapping THROTTLE_UP_KEY = register("throttle_up", GLFW.GLFW_KEY_SPACE);
    public static final KeyMapping THROTTLE_DOWN_KEY = register("throttle_down",
            GLFW.GLFW_KEY_LEFT_SHIFT);
    public static final KeyMapping DISMOUNT_KEY = register("dismount", GLFW.GLFW_KEY_R);
    public static final KeyMapping MOUSE_CONTROL_KEY = register("mouse_control", GLFW.GLFW_KEY_M);
    public static final KeyMapping FREE_LOOK_KEY = register("free_look", GLFW.GLFW_KEY_LEFT_ALT);
    public static final KeyMapping TOGGLE_LIGHTS_KEY = register("toggle_lights", GLFW.GLFW_KEY_L);
    public static final KeyMapping TOGGLE_AMBIENT_LIGHT_KEY = register("toggle_ambient_light",
            GLFW.GLFW_KEY_U);
    public static final KeyMapping TOGGLE_SMOKE_KEY = register("toggle_smoke", GLFW.GLFW_KEY_J);
    public static final KeyMapping TOGGLE_AFTERBURNER_KEY = register("toggle_afterburner", GLFW.GLFW_KEY_I);
    public static final KeyMapping TOGGLE_LANDING_GEAR_KEY = register("toggle_landing_gear",
            GLFW.GLFW_KEY_G);
    public static final KeyMapping PITCH_DOWN_KEY = register("pitch_down", GLFW.GLFW_KEY_W);
    public static final KeyMapping PITCH_UP_KEY = register("pitch_up", GLFW.GLFW_KEY_S);
    public static final KeyMapping STEER_LEFT_KEY = register("steer_left", GLFW.GLFW_KEY_A);
    public static final KeyMapping STEER_RIGHT_KEY = register("steer_right", GLFW.GLFW_KEY_D);
    public static final KeyMapping TOGGLE_FREE_CAMERA_KEY = register("toggle_free_camera",
            GLFW.GLFW_KEY_K);
    public static final KeyMapping STRAFE_LEFT_KEY = register("strafe_left", GLFW.GLFW_KEY_Z);
    public static final KeyMapping STRAFE_RIGHT_KEY = register("strafe_right", GLFW.GLFW_KEY_C);

    /**
     * All eighteen bindings shown in the settings tab's fixed 2×9 grid. Ordered in
     * steer/throttle pairs so opposite controls always sit side by side.
     */
    public static final List<KeyMapping> SETTINGS_GRID_KEYS = List.of(
            PITCH_DOWN_KEY, PITCH_UP_KEY, STEER_LEFT_KEY, STEER_RIGHT_KEY,
            THROTTLE_UP_KEY, THROTTLE_DOWN_KEY, STRAFE_LEFT_KEY, STRAFE_RIGHT_KEY,
            TOGGLE_LIGHTS_KEY, TOGGLE_LANDING_GEAR_KEY,
            TOGGLE_AMBIENT_LIGHT_KEY, TOGGLE_SMOKE_KEY,
            DISMOUNT_KEY, FREE_LOOK_KEY, MOUSE_CONTROL_KEY, TOGGLE_FREE_CAMERA_KEY,
            OPEN_GARAGE_KEY, TOGGLE_AFTERBURNER_KEY);

    /**
     * Every FlyMe key binding, including those configured in vanilla Controls. Aliases the
     * settings grid so a newly registered binding can never be missing from the settings tab.
     */
    public static final List<KeyMapping> ALL = SETTINGS_GRID_KEYS;

    private static final List<KeyMapping> ALWAYS_PILOT = List.of(TOGGLE_LIGHTS_KEY,
            TOGGLE_LANDING_GEAR_KEY, DISMOUNT_KEY, FREE_LOOK_KEY, MOUSE_CONTROL_KEY,
            OPEN_GARAGE_KEY, TOGGLE_FREE_CAMERA_KEY, TOGGLE_AMBIENT_LIGHT_KEY, TOGGLE_SMOKE_KEY,
            TOGGLE_AFTERBURNER_KEY);
    private static final List<KeyMapping> DRIVE = List.of(PITCH_DOWN_KEY, PITCH_UP_KEY,
            STEER_LEFT_KEY, STEER_RIGHT_KEY, THROTTLE_UP_KEY, THROTTLE_DOWN_KEY);

    static boolean acceptsPilotInput(Minecraft client) {
        return client != null && client.gui != null && client.gui.screen() == null && client.gui.overlay() == null
                && client.isWindowActive() && client.mouseHandler.isMouseGrabbed() && !client.isPaused();
    }

    public static List<KeyMapping> priorityKeys(InputConstants.Key key) {
        Minecraft client = Minecraft.getInstance();
        if (key.equals(InputConstants.UNKNOWN) || !acceptsPilotInput(client)) {
            return List.of();
        }
        var vehicle = VehicleInputSender.pilotVehicle(client);
        if (vehicle == null) {
            return List.of();
        }
        var result = new ArrayList<KeyMapping>();
        for (String name : McooFlightSimCompat.priorityKeyMappings()) {
            KeyMapping mapping = KeyMapping.get(name);
            if (mapping != null && mapping.matches(key)) {
                result.add(mapping);
            }
        }
        if (result.isEmpty()) {
            for (String name : GroundControlProviderBridge.priorityKeyMappings()) {
                KeyMapping mapping = KeyMapping.get(name);
                if (mapping != null && mapping.matches(key)) {
                    result.add(mapping);
                }
            }
        }
        if (result.isEmpty()) {
            for (KeyMapping mapping : DRIVE) {
                if (mapping.matches(key)) {
                    result.add(mapping);
                }
            }
            var state = ClientProxyStateRegistry.get(vehicle);
            if (state != null && state.flightParams != null && VehicleInputSender.isSpaceship(state.flightParams)) {
                if (STRAFE_LEFT_KEY.matches(key)) {
                    result.add(STRAFE_LEFT_KEY);
                }
                if (STRAFE_RIGHT_KEY.matches(key)) {
                    result.add(STRAFE_RIGHT_KEY);
                }
            }
        }
        for (KeyMapping mapping : ALWAYS_PILOT) {
            if (mapping.matches(key)) {
                result.add(mapping);
            }
        }
        return result;
    }

    private VehicleKeyBindings() {
    }

    /** Class-load hook: forces registration during client initialization. */
    public static void init() {
    }

    public static void tick(Minecraft client) {
        boolean accepts = client.gui.screen() == null && client.isWindowActive();
        while (OPEN_GARAGE_KEY.consumeClick()) {
            if (!accepts || client.player == null) {
                continue;
            }
            ClientGuiState.requestOpen(client);
        }
        while (TOGGLE_FREE_CAMERA_KEY.consumeClick()) {
            if (!accepts || client.player == null) {
                continue;
            }
            boolean enabled = !ClientSettings.get().threeAxisFreeCamera();
            ClientSettings.get().setThreeAxisFreeCamera(enabled);
            if (ClientSettings.get().actionFeedbackVisible()) {
                client.player.sendOverlayMessage(Component.translatable(enabled
                        ? "flymetothemcoo.camera.free.on"
                        : "flymetothemcoo.camera.free.off"));
            }
        }
    }

    private static KeyMapping register(String name, int defaultKey) {
        return KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.flymetothemcoo." + name,
                com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM,
                defaultKey,
                CATEGORY));
    }

    /** GLFW key code currently bound to {@code mapping}, shared with vanilla Controls. */
    public static int boundKeyCode(KeyMapping mapping) {
        return KeyMappingHelper.getBoundKeyOf(mapping).getValue();
    }

    /**
     * Rebinds the exact same {@link KeyMapping} used by vanilla Controls and persists immediately
     * to {@code options.txt}, so both editors stay in lockstep.
     */
    public static void rebind(KeyMapping mapping, int glfwKeyCode) {
        if (mapping == null) {
            return;
        }
        mapping.setKey(InputConstants.Type.KEYSYM.getOrCreate(glfwKeyCode));
        KeyMapping.resetMapping();
        saveOptions();
    }

    /** Restores every FlyMe binding to its default key. */
    public static void resetToDefaults() {
        for (KeyMapping mapping : ALL) {
            mapping.setKey(mapping.getDefaultKey());
        }
        KeyMapping.resetMapping();
        saveOptions();
    }

    private static void saveOptions() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft != null && minecraft.options != null) {
            minecraft.options.save();
        }
    }
}
