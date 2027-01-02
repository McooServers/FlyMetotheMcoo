package dev.flymetothemcoo.adapter262.client.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.flymetothemcoo.adapter262.client.hud.VehicleHudState;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Local, per-client preferences persisted to {@code config/flymetothemcoo/client.json}.
 *
 * <p>Only presentation/ergonomics live here. Vehicle economy, position, fuel and unlock state are
 * always server-authoritative and are never written by this class.</p>
 */
public final class ClientSettings {
    private static final Logger LOGGER = LoggerFactory.getLogger(FlyMeToTheMcoo.MOD_ID + "/settings");

    public static final float SENSITIVITY_MIN = 0.2f;
    public static final float SENSITIVITY_MAX = 2.5f;
    public static final float SCALE_MIN = 0.5f;
    public static final float SCALE_MAX = 2.0f;

    private static ClientSettings instance;

    public static final int HUD_OFFSET_LIMIT = 512;

    public record HudOffset(int x, int y) {
        public static final HudOffset ZERO = new HudOffset(0, 0);

        public HudOffset {
            x = Math.clamp(x, 0, HUD_OFFSET_LIMIT);
            y = Math.clamp(y, 0, HUD_OFFSET_LIMIT);
        }
    }

    private final EnumMap<VehicleHudState.Corner, HudOffset> offsets = new EnumMap<>(VehicleHudState.Corner.class);
    private boolean hudEnabled = true;
    private VehicleHudState.Corner hudCorner = VehicleHudState.Corner.TOP_RIGHT;
    private boolean alertSoundEnabled = true;
    private boolean firstPersonModelVisible = true;
    private boolean cameraAttitudeSync = true;
    private boolean threeAxisFreeCamera = false;
    private boolean firstPersonAttitudeFollow = true;
    private boolean thirdPersonAttitudeFollow = true;
    private boolean followYaw = true;
    private boolean followPitch = true;
    private boolean followRoll = true;
    private boolean thirdPersonRollSync = false;
    private boolean mouseFlightAttitudeSync = false;
    private boolean mouseFlightDefault = false;
    private boolean wheelSteering;
    private boolean previewAutoRotate = false;
    private boolean hideOtherCustomLights = false;
    private float mouseFlightSensitivity = 1.0f;
    private float thirdPersonDistanceScale = 1.0f;
    private float lodDistanceScale = 1.0f;
    private boolean actionFeedbackVisible = true;
    private String lastSelectedDefId = "";

    private ClientSettings() {
    }

    /** Loads the client configuration once and applies the persisted HUD state. */
    public static ClientSettings load() {
        if (instance != null) {
            applyHud();
            return instance;
        }
        ClientSettings settings = new ClientSettings();
        Path file = configFile();
        if (Files.isRegularFile(file)) {
            try {
                String raw = Files.readString(file, StandardCharsets.UTF_8);
                JsonObject json = JsonParser.parseString(raw).getAsJsonObject();
                settings.read(json);
            } catch (RuntimeException | IOException exception) {
                LOGGER.warn("[settings] ignoring corrupt {}: {}", file, exception.toString());
            }
        }
        instance = settings;
        applyHud();
        return settings;
    }

    public static ClientSettings get() {
        return instance == null ? load() : instance;
    }

    /** Applies the persisted HUD on/off and corner to the live HUD state. */
    public static void applyHud() {
        ClientSettings settings = get();
        VehicleHudState.setCorner(settings.hudEnabled ? settings.hudCorner : VehicleHudState.Corner.OFF);
    }

    public void save() {
        Path file = configFile();
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, toJson().toString(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            LOGGER.warn("[settings] could not persist {}: {}", file, exception.toString());
        }
    }

    private JsonObject toJson() {
        JsonObject json = new JsonObject();
        json.addProperty("hudEnabled", hudEnabled);
        json.addProperty("hudCorner", hudCorner.name());
        offsets.forEach((corner, value) -> {
            json.addProperty("hudOffsetX_" + corner.name(), value.x());
            json.addProperty("hudOffsetY_" + corner.name(), value.y());
        });
        json.addProperty("alertSoundEnabled", alertSoundEnabled);
        json.addProperty("firstPersonModelVisible", firstPersonModelVisible);
        json.addProperty("cameraAttitudeSync", cameraAttitudeSync);
        json.addProperty("threeAxisFreeCamera", threeAxisFreeCamera);
        json.addProperty("firstPersonAttitudeFollow", firstPersonAttitudeFollow);
        json.addProperty("thirdPersonAttitudeFollow", thirdPersonAttitudeFollow);
        json.addProperty("followYaw", followYaw);
        json.addProperty("followPitch", followPitch);
        json.addProperty("followRoll", followRoll);
        json.addProperty("thirdPersonRollSync", thirdPersonRollSync);
        json.addProperty("mouseFlightAttitudeSync", mouseFlightAttitudeSync);
        json.addProperty("mouseFlightDefault", mouseFlightDefault);
        json.addProperty("wheelSteering", wheelSteering);
        json.addProperty("previewAutoRotate", previewAutoRotate);
        json.addProperty("hideOtherCustomLights", hideOtherCustomLights);
        json.addProperty("mouseFlightSensitivity", mouseFlightSensitivity);
        json.addProperty("thirdPersonDistanceScale", thirdPersonDistanceScale);
        json.addProperty("lodDistanceScale", lodDistanceScale);
        json.addProperty("actionFeedbackVisible", actionFeedbackVisible);
        json.addProperty("lastSelectedDefId", lastSelectedDefId);
        return json;
    }

    /** Disk-free parser used by unit tests and by {@link #load()}. */
    static ClientSettings fromJsonForTest(String raw) {
        ClientSettings settings = new ClientSettings();
        try {
            JsonObject json = JsonParser.parseString(raw).getAsJsonObject();
            settings.read(json);
        } catch (RuntimeException exception) {
            LOGGER.warn("[settings] ignoring corrupt client.json: {}", exception.toString());
        }
        return settings;
    }

    /** Disk-free serialiser used by unit tests. */
    String toJsonForTest() {
        return toJson().toString();
    }

    private void read(JsonObject json) {
        hudEnabled = optBoolean(json, "hudEnabled", hudEnabled);
        String corner = optString(json, "hudCorner", hudCorner.name());
        try {
            hudCorner = VehicleHudState.Corner.valueOf(corner);
        } catch (IllegalArgumentException exception) {
            hudCorner = VehicleHudState.Corner.TOP_RIGHT;
        }
        if (hudCorner == VehicleHudState.Corner.OFF) {
            hudEnabled = false;
            hudCorner = VehicleHudState.Corner.TOP_RIGHT;
        }
        for (var anchor : VehicleHudState.Corner.values()) {
            if (anchor == VehicleHudState.Corner.OFF) continue;
            HudOffset offset = new HudOffset(Math.round(optFloat(json, "hudOffsetX_" + anchor.name(), 0)),
                    Math.round(optFloat(json, "hudOffsetY_" + anchor.name(), 0)));
            if (!offset.equals(HudOffset.ZERO)) offsets.put(anchor, offset);
        }
        alertSoundEnabled = optBoolean(json, "alertSoundEnabled", alertSoundEnabled);
        firstPersonModelVisible = optBoolean(json, "firstPersonModelVisible",
                firstPersonModelVisible);
        cameraAttitudeSync = optBoolean(json, "cameraAttitudeSync", cameraAttitudeSync);
        threeAxisFreeCamera = optBoolean(json, "threeAxisFreeCamera", threeAxisFreeCamera);
        firstPersonAttitudeFollow = optBoolean(json, "firstPersonAttitudeFollow",
                firstPersonAttitudeFollow);
        thirdPersonAttitudeFollow = optBoolean(json, "thirdPersonAttitudeFollow",
                thirdPersonAttitudeFollow);
        followYaw = optBoolean(json, "followYaw", followYaw);
        followPitch = optBoolean(json, "followPitch", followPitch);
        followRoll = optBoolean(json, "followRoll", followRoll);
        thirdPersonRollSync = optBoolean(json, "thirdPersonRollSync", thirdPersonRollSync);
        mouseFlightAttitudeSync = optBoolean(json, "mouseFlightAttitudeSync",
                mouseFlightAttitudeSync);
        mouseFlightDefault = optBoolean(json, "mouseFlightDefault", mouseFlightDefault);
        wheelSteering = optBoolean(json, "wheelSteering", wheelSteering);
        previewAutoRotate = optBoolean(json, "previewAutoRotate", previewAutoRotate);
        hideOtherCustomLights = optBoolean(json, "hideOtherCustomLights",
                hideOtherCustomLights);
        mouseFlightSensitivity = clamp(optFloat(json, "mouseFlightSensitivity",
                mouseFlightSensitivity), SENSITIVITY_MIN, SENSITIVITY_MAX);
        thirdPersonDistanceScale = clamp(optFloat(json, "thirdPersonDistanceScale",
                thirdPersonDistanceScale), SCALE_MIN, SCALE_MAX);
        lodDistanceScale = clamp(optFloat(json, "lodDistanceScale", lodDistanceScale),
                SCALE_MIN, SCALE_MAX);
        actionFeedbackVisible = optBoolean(json, "actionFeedbackVisible", actionFeedbackVisible);
        lastSelectedDefId = optString(json, "lastSelectedDefId", lastSelectedDefId);
    }

    private static boolean optBoolean(JsonObject json, String key, boolean fallback) {
        try {
            return json.has(key) ? json.get(key).getAsBoolean() : fallback;
        } catch (RuntimeException exception) {
            return fallback;
        }
    }

    private static float optFloat(JsonObject json, String key, float fallback) {
        try {
            float value = json.has(key) ? json.get(key).getAsFloat() : fallback;
            return Float.isFinite(value) ? value : fallback;
        } catch (RuntimeException exception) {
            return fallback;
        }
    }

    private static String optString(JsonObject json, String key, String fallback) {
        try {
            return json.has(key) ? json.get(key).getAsString() : fallback;
        } catch (RuntimeException exception) {
            return fallback;
        }
    }

    static float clamp(float value, float min, float max) {
        if (!Float.isFinite(value)) {
            return min <= 1f && max >= 1f ? 1f : min;
        }
        return Math.max(min, Math.min(max, value));
    }

    private static Path configFile() {
        return FabricLoader.getInstance().getConfigDir()
                .resolve(FlyMeToTheMcoo.MOD_ID).resolve("client.json");
    }

    public HudOffset hudOffset(VehicleHudState.Corner corner) {
        return offsets.getOrDefault(corner, HudOffset.ZERO);
    }

    public void setHudOffset(int x, int y) {
        var next = new HudOffset(x, y);
        if (next.equals(HudOffset.ZERO)) offsets.remove(hudCorner);
        else offsets.put(hudCorner, next);
        save();
    }

    public boolean hudEnabled() {
        return hudEnabled;
    }

    public void setHudEnabled(boolean value) {
        hudEnabled = value;
        applyHud();
        save();
    }

    public VehicleHudState.Corner hudCorner() {
        return hudCorner;
    }

    public void setHudCorner(VehicleHudState.Corner value) {
        hudCorner = value == null || value == VehicleHudState.Corner.OFF
                ? VehicleHudState.Corner.TOP_RIGHT : value;
        applyHud();
        save();
    }

    public boolean alertSoundEnabled() {
        return alertSoundEnabled;
    }

    public void setAlertSoundEnabled(boolean value) {
        alertSoundEnabled = value;
        save();
    }

    public boolean firstPersonModelVisible() {
        return firstPersonModelVisible;
    }

    public void setFirstPersonModelVisible(boolean value) {
        firstPersonModelVisible = value;
        save();
    }

    /**
     * Whether the first-person camera mirrors the real vehicle roll/pitch. Defaults to true;
     * disabling it keeps the cockpit offset but leaves the camera horizon level, and external
     * HUDs can no longer read roll from the camera matrix.
     */
    public boolean cameraAttitudeSync() {
        return cameraAttitudeSync;
    }

    public void setCameraAttitudeSync(boolean value) {
        cameraAttitudeSync = value;
        save();
    }

    /** Master switch for the split-axis free camera (default off keeps legacy behaviour). */
    public boolean threeAxisFreeCamera() {
        return threeAxisFreeCamera;
    }

    public void setThreeAxisFreeCamera(boolean value) {
        threeAxisFreeCamera = value;
        save();
    }

    public boolean firstPersonAttitudeFollow() {
        return firstPersonAttitudeFollow;
    }

    public void setFirstPersonAttitudeFollow(boolean value) {
        firstPersonAttitudeFollow = value;
        save();
    }

    public boolean thirdPersonAttitudeFollow() {
        return thirdPersonAttitudeFollow;
    }

    public void setThirdPersonAttitudeFollow(boolean value) {
        thirdPersonAttitudeFollow = value;
        save();
    }

    public boolean followYaw() {
        return followYaw;
    }

    public void setFollowYaw(boolean value) {
        followYaw = value;
        save();
    }

    public boolean followPitch() {
        return followPitch;
    }

    public void setFollowPitch(boolean value) {
        followPitch = value;
        save();
    }

    public boolean followRoll() {
        return followRoll;
    }

    public void setFollowRoll(boolean value) {
        followRoll = value;
        save();
    }

    /** Third-person camera matrix mirrors the real roll (independent of the master switch). */
    public boolean thirdPersonRollSync() {
        return thirdPersonRollSync;
    }

    public void setThirdPersonRollSync(boolean value) {
        thirdPersonRollSync = value;
        save();
    }

    /** Keeps horizon roll attitude sync active while MouseFlight steering is enabled. */
    public boolean mouseFlightAttitudeSync() {
        return mouseFlightAttitudeSync;
    }

    public void setMouseFlightAttitudeSync(boolean value) {
        mouseFlightAttitudeSync = value;
        save();
    }

    public boolean mouseFlightDefault() {
        return mouseFlightDefault;
    }

    public void setMouseFlightDefault(boolean value) {
        mouseFlightDefault = value;
        save();
    }

    public boolean wheelSteering() {
        return wheelSteering;
    }

    public void setWheelSteering(boolean value) {
        wheelSteering = value;
        save();
    }

    public boolean previewAutoRotate() {
        return previewAutoRotate;
    }

    public void setPreviewAutoRotate(boolean value) {
        previewAutoRotate = value;
        save();
    }

    /** Hide other players' custom lights / underglow / smoke while keeping your own visible. */
    public boolean hideOtherCustomLights() {
        return hideOtherCustomLights;
    }

    public void setHideOtherCustomLights(boolean value) {
        hideOtherCustomLights = value;
        save();
    }

    public float mouseFlightSensitivity() {
        return mouseFlightSensitivity;
    }

    public void setMouseFlightSensitivity(float value) {
        mouseFlightSensitivity = clamp(value, SENSITIVITY_MIN, SENSITIVITY_MAX);
        save();
    }

    public float thirdPersonDistanceScale() {
        return thirdPersonDistanceScale;
    }

    public void setThirdPersonDistanceScale(float value) {
        thirdPersonDistanceScale = clamp(value, SCALE_MIN, SCALE_MAX);
        save();
    }

    public float lodDistanceScale() {
        return lodDistanceScale;
    }

    public void setLodDistanceScale(float value) {
        lodDistanceScale = clamp(value, SCALE_MIN, SCALE_MAX);
        save();
    }

    public boolean actionFeedbackVisible() {
        return actionFeedbackVisible;
    }

    public void setActionFeedbackVisible(boolean value) {
        actionFeedbackVisible = value;
        save();
    }

    /** Last definition the player inspected or summoned; survives screen close and restart. */
    public String lastSelectedDefId() {
        return lastSelectedDefId;
    }

    public void setLastSelectedDefId(String value) {
        String next = value == null ? "" : value;
        if (next.equals(lastSelectedDefId)) {
            return;
        }
        lastSelectedDefId = next;
        save();
    }

    /** Test seam: replaces the cached singleton (package-private through reflection-free factory). */
    static void installForTest(ClientSettings settings) {
        instance = settings;
    }

    /** Test seam: a blank in-memory instance without touching disk. */
    public static ClientSettings blankForTest() {
        return new ClientSettings();
    }
}
