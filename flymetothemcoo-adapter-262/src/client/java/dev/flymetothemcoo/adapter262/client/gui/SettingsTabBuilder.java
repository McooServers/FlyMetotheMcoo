package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.VehicleNetworking;
import dev.flymetothemcoo.adapter262.client.config.ClientSettings;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import dev.flymetothemcoo.adapter262.client.hud.VehicleHudState;
import dev.flymetothemcoo.adapter262.client.input.VehicleKeyBindings;
import dev.flymetothemcoo.adapter262.client.net.ClientModelCache;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.ControlSize;
import dev.hiore.components.KeyConflictPolicy;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.LiteralText;
import dev.hiore.components.Orientation;
import dev.hiore.components.OreBox;
import dev.hiore.components.OreButton;
import dev.hiore.components.OreDivider;
import dev.hiore.components.OreKeybind;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreSlider;
import dev.hiore.components.OreToggle;
import dev.hiore.components.OreWidget;
import dev.hiore.components.SliderMode;
import dev.hiore.components.TextAlign;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.ButtonVariant;
import dev.hiore.theme.TypeRole;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.KeyMapping;

/**
 * Settings tab: three 178-wide columns. Column A holds display/experience/feedback, column B
 * holds the controls and the model diagnostics, and column C is dedicated to the 2×9 key-binding
 * grid (17 bindings) plus the reset button.
 */
final class SettingsTabBuilder {
    private static final float LEFT_X = 44f;
    private static final float MID_X = 313f;
    private static final float RIGHT_X = 581f;
    private static final float COL_W = 178f;
    private static final float KEYBIND_GAP = 6f;
    private static final float KEYBIND_CELL_W = (COL_W - KEYBIND_GAP) * 0.5f;
    private static final float KEYBIND_GRID_Y = 62f;
    private static final float KEYBIND_ROW_HEIGHT = 31f;
    private static final float KEYBIND_CAPTION_TO_CONTROL = 11f;
    private static final float KEYBIND_HEIGHT = 18f;
    private static final float RESET_BUTTON_Y = 349f;
    /** "摄像机高级设置..." button below the first-person attitude sync toggle. */
    private static final float CAMERA_BUTTON_Y = 272f;
    private static final float FEEDBACK_HEADING_Y = 298f;
    private static final float FEEDBACK_TOGGLE_Y = 322f;
    private static final float HIDE_OTHER_LIGHTS_TOGGLE_Y = 348f;
    private static final float DIVIDER_TOP = 36f;
    private static final float DIVIDER_HEIGHT = 342f;
    /** Bottom of the last controls slider; the model block starts below it with a clear gap. */
    private static final float CONTROLS_LAST_BOTTOM = 206f;
    private static final float MODEL_HEADING_Y = 220f;
    private static final String[] KEYBIND_FALLBACKS = {
            "Pitch Down / Forward", "Pitch Up / Backward", "Steer Left", "Steer Right",
            "Throttle Up", "Throttle Down / Brake", "Strafe Left", "Strafe Right",
            "Toggle Lights", "Toggle Landing Gear",
            "Toggle Ambient Light", "Toggle Smoke",
            "Dismount", "Free Look", "Mouse Control", "Toggle Free Camera", "Open Garage"};
    private static final VehicleHudState.Corner[] CORNERS = {
            VehicleHudState.Corner.TOP_LEFT, VehicleHudState.Corner.TOP_RIGHT,
            VehicleHudState.Corner.BOTTOM_LEFT, VehicleHudState.Corner.BOTTOM_RIGHT};
    private static final String[] CORNER_KEYS = {
            "flymetothemcoo.gui.settings.corner_tl", "flymetothemcoo.gui.settings.corner_tr",
            "flymetothemcoo.gui.settings.corner_bl", "flymetothemcoo.gui.settings.corner_br"};
    private static final String[] CORNER_FALLBACKS = {"左上", "右上", "左下", "右下"};

    private final VehicleGarageScreen screen;
    private final ComponentContext context;
    private final OreBox page;
    private final List<KeybindBinding> keybindBindings = new ArrayList<>();

    SettingsTabBuilder(VehicleGarageScreen screen, ComponentContext context) {
        this.screen = screen;
        this.context = context;
        this.page = new OreBox(context);
        page.style().position(LayoutStyle.Position.ABSOLUTE)
                .left(0f).top(41f).width(800f).height(409f);
        build();
    }

    OreBox page() {
        return page;
    }

    /** True while any key-binding box is capturing input; ESC must cancel instead of closing. */
    boolean isCapturingKeybind() {
        for (KeybindBinding binding : keybindBindings) {
            if (binding.widget().isCapturing()) {
                return true;
            }
        }
        return false;
    }

    /** Top edge of key-binding cell {@code index} (two cells per row, 17 cells = 9 rows). */
    static float keybindCellTop(int index) {
        return KEYBIND_GRID_Y + (index / 2) * KEYBIND_ROW_HEIGHT;
    }

    /** Bottom edge (caption + control) of key-binding cell {@code index}. */
    static float keybindCellBottom(int index) {
        return keybindCellTop(index) + KEYBIND_CAPTION_TO_CONTROL + KEYBIND_HEIGHT;
    }

    static float resetButtonTop() {
        return RESET_BUTTON_Y;
    }

    static float resetButtonBottom() {
        return RESET_BUTTON_Y + KEYBIND_HEIGHT;
    }

    static float modelHeadingTop() {
        return MODEL_HEADING_Y;
    }

    static float controlsLastBottom() {
        return CONTROLS_LAST_BOTTOM;
    }

    static int keybindCount() {
        // Kept independent of VehicleKeyBindings static init: the layout test runs without a
        // Minecraft client and the grid is a fixed 2×9 contract.
        return KEYBIND_FALLBACKS.length;
    }

    static float cameraButtonTop() {
        return CAMERA_BUTTON_Y;
    }

    static float cameraButtonBottom() {
        return CAMERA_BUTTON_Y + KEYBIND_HEIGHT;
    }

    static float feedbackHeadingTop() {
        return FEEDBACK_HEADING_Y;
    }

    static float leftColumnLastBottom() {
        return HIDE_OTHER_LIGHTS_TOGGLE_Y + 15f;
    }

    static float dividerBottom() {
        return DIVIDER_TOP + DIVIDER_HEIGHT;
    }

    static float pageBottom() {
        return 450f;
    }

    /** Kept for the screen tick contract; the 2×2 buttons update immediately. */
    void poll() {
    }

    private void build() {
        addVerticalDivider(266f);
        addVerticalDivider(533f);

        // Column A --------------------------------------------------------------------------
        heading(GarageTexts.tr("flymetothemcoo.gui.settings.group_a", "显示"), LEFT_X, 40f);
        toggleRow(GarageTexts.tr("flymetothemcoo.gui.settings.hud", "HUD 显示"), LEFT_X, 64f,
                ClientSettings.get().hudEnabled(), ClientSettings.get()::setHudEnabled);
        label(GarageTexts.tr("flymetothemcoo.gui.settings.hud_corner", "HUD 四角位置"),
                LEFT_X, 92f, COL_W);
        buildCornerButtons();
        heading(GarageTexts.tr("flymetothemcoo.gui.settings.group_b", "体验"), LEFT_X, 168f);
        toggleRow(GarageTexts.tr("flymetothemcoo.gui.settings.alert_sound",
                "低燃料/低耐久告警音效"), LEFT_X, 192f, ClientSettings.get().alertSoundEnabled(),
                ClientSettings.get()::setAlertSoundEnabled);
        toggleRow(GarageTexts.tr("flymetothemcoo.gui.settings.first_person_model",
                "第一人称显示载具模型"), LEFT_X, 220f,
                ClientSettings.get().firstPersonModelVisible(),
                ClientSettings.get()::setFirstPersonModelVisible);
        toggleRow(GarageTexts.tr("flymetothemcoo.gui.settings.camera_attitude_sync",
                "载具视角姿态同步"), LEFT_X, 248f,
                ClientSettings.get().cameraAttitudeSync(),
                ClientSettings.get()::setCameraAttitudeSync);
        OreButton camera = new OreButton(context, ButtonVariant.SECONDARY, ControlSize.MD,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.settings.camera_advanced",
                        "摄像机高级设置...")), screen::openCameraSettings);
        GaragePlacement.button(camera, LEFT_X, CAMERA_BUTTON_Y, COL_W, KEYBIND_HEIGHT);
        page.addChild(camera);
        heading(GarageTexts.tr("flymetothemcoo.gui.settings.group_d", "反馈"), LEFT_X,
                FEEDBACK_HEADING_Y);
        toggleRow(GarageTexts.tr("flymetothemcoo.gui.settings.feedback", "显示操作结果提示"),
                LEFT_X, FEEDBACK_TOGGLE_Y, ClientSettings.get().actionFeedbackVisible(),
                ClientSettings.get()::setActionFeedbackVisible);
        toggleRow(GarageTexts.tr("flymetothemcoo.gui.settings.hide_other_custom_lights",
                        "屏蔽他人自定义灯光"),
                LEFT_X, HIDE_OTHER_LIGHTS_TOGGLE_Y,
                ClientSettings.get().hideOtherCustomLights(),
                ClientSettings.get()::setHideOtherCustomLights);

        // Column B --------------------------------------------------------------------------
        heading(GarageTexts.tr("flymetothemcoo.gui.settings.group_c", "操作"),
                MID_X, 40f);
        toggleRow(GarageTexts.tr("flymetothemcoo.gui.settings.mouse_control",
                "鼠标控制模式"), MID_X, 64f, ClientSettings.get().mouseFlightDefault(),
                ClientSettings.get()::setMouseFlightDefault);
        boolean supported = ClientPlayNetworking.canSend(VehicleNetworking.WheelSteeringPayload.TYPE);
        String wheels = supported ? GarageTexts.tr("flymetothemcoo.gui.settings.wheels", "轮式转向")
                : GarageTexts.tr("flymetothemcoo.gui.settings.wheels_unavailable", "轮式转向需更新服务端");
        toggleRow(wheels, MID_X, 88f, supported && ClientSettings.get().wheelSteering(),
                ClientSettings.get()::setWheelSteering).setEnabled(supported);
        sliderRow(GarageTexts.tr("flymetothemcoo.gui.settings.sensitivity", "鼠标飞行灵敏度"),
                MID_X, 114f, 126f,
                (ClientSettings.get().mouseFlightSensitivity() - ClientSettings.SENSITIVITY_MIN)
                        / (ClientSettings.SENSITIVITY_MAX - ClientSettings.SENSITIVITY_MIN),
                value -> ClientSettings.get().setMouseFlightSensitivity(
                        ClientSettings.SENSITIVITY_MIN
                                + value * (ClientSettings.SENSITIVITY_MAX
                                - ClientSettings.SENSITIVITY_MIN)),
                () -> format(ClientSettings.get().mouseFlightSensitivity()));
        sliderRow(GarageTexts.tr("flymetothemcoo.gui.settings.third_person", "第三人称距离倍率"),
                MID_X, 148f, 160f,
                (ClientSettings.get().thirdPersonDistanceScale() - ClientSettings.SCALE_MIN)
                        / (ClientSettings.SCALE_MAX - ClientSettings.SCALE_MIN),
                value -> ClientSettings.get().setThirdPersonDistanceScale(
                        ClientSettings.SCALE_MIN + value * (ClientSettings.SCALE_MAX
                                - ClientSettings.SCALE_MIN)),
                () -> format(ClientSettings.get().thirdPersonDistanceScale()));
        sliderRow(GarageTexts.tr("flymetothemcoo.gui.settings.lod_rate", "LOD 距离倍率"),
                MID_X, 182f, 194f,
                (ClientSettings.get().lodDistanceScale() - ClientSettings.SCALE_MIN)
                        / (ClientSettings.SCALE_MAX - ClientSettings.SCALE_MIN),
                value -> ClientSettings.get().setLodDistanceScale(
                        ClientSettings.SCALE_MIN + value * (ClientSettings.SCALE_MAX
                                - ClientSettings.SCALE_MIN)),
                () -> format(ClientSettings.get().lodDistanceScale()));
        heading(GarageTexts.tr("flymetothemcoo.gui.settings.group_e", "模型"),
                MID_X, MODEL_HEADING_Y);
        toggleRow(GarageTexts.tr("flymetothemcoo.gui.settings.preview_rotate", "预览自动旋转"),
                MID_X, 244f, ClientSettings.get().previewAutoRotate(),
                ClientSettings.get()::setPreviewAutoRotate);
        OreButton sync = new OreButton(context, ButtonVariant.SECONDARY, ControlSize.MD,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.settings.sync",
                        "同步服务端模型")), ClientModelCache::requestManualSync);
        GaragePlacement.button(sync, MID_X, 270f, COL_W, 20f);
        page.addChild(sync);
        diagnostic(GarageTexts.tr("flymetothemcoo.gui.settings.version", "定义版本：%s",
                ClientModelCache.version()), MID_X, 302f);
        diagnostic(GarageTexts.tr("flymetothemcoo.gui.settings.definitions", "定义条目：%s",
                ClientModelCache.size()), MID_X, 320f);
        diagnostic(GarageTexts.tr("flymetothemcoo.gui.settings.models", "已缓存模型：%s",
                ClientModelCache.modelCount()), MID_X, 338f);
        diagnostic(GarageTexts.tr("flymetothemcoo.gui.settings.textures", "已缓存纹理：%s",
                ClientModelCache.textureCount()), MID_X, 356f);

        // Column C: the whole column is the 2×9 key-binding grid plus reset -----------------
        heading(GarageTexts.tr("flymetothemcoo.gui.settings.keybinds", "按键绑定"),
                RIGHT_X, 40f);
        buildKeybinds();
        OreButton reset = new OreButton(context, ButtonVariant.SECONDARY, ControlSize.MD,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.settings.reset_keys",
                        "恢复默认按键")),
                () -> {
                    VehicleKeyBindings.resetToDefaults();
                    screen.refreshCurrentPage();
                });
        GaragePlacement.button(reset, RIGHT_X, RESET_BUTTON_Y, COL_W, KEYBIND_HEIGHT);
        page.addChild(reset);
    }

    private void buildKeybinds() {
        List<KeyMapping> mappings = VehicleKeyBindings.SETTINGS_GRID_KEYS;
        for (int index = 0; index < mappings.size(); index++) {
            KeyMapping mapping = mappings.get(index);
            int column = index % 2;
            float x = RIGHT_X + column * (KEYBIND_CELL_W + KEYBIND_GAP);
            float y = keybindCellTop(index);
            String fallback = index < KEYBIND_FALLBACKS.length
                    ? KEYBIND_FALLBACKS[index] : mapping.getName();
            label(GarageTexts.tr(mapping.getName(), fallback), x, y, KEYBIND_CELL_W);
            OreKeybind widget = new OreKeybind(context, KeyConflictPolicy.WARN);
            widget.setKeyCode(VehicleKeyBindings.boundKeyCode(mapping));
            widget.setOnChanged(code -> {
                VehicleKeyBindings.rebind(mapping, code);
                refreshKeybindConflicts();
            });
            GaragePlacement.place(widget, x, y + KEYBIND_CAPTION_TO_CONTROL, KEYBIND_CELL_W,
                    KEYBIND_HEIGHT);
            page.addChild(widget);
            keybindBindings.add(new KeybindBinding(widget, mapping));
        }
        refreshKeybindConflicts();
    }

    /**
     * Recomputes real duplicates among all FlyMe bindings after every capture. HiOre's WARN
     * policy flags self-represses of the old key; this overwrite clears that false positive while
     * keeping the authentic red {@code !} for actual duplicate bindings.
     */
    private void refreshKeybindConflicts() {
        Map<Integer, Integer> counts = new HashMap<>();
        for (KeyMapping mapping : VehicleKeyBindings.ALL) {
            int code = VehicleKeyBindings.boundKeyCode(mapping);
            if (code != 0) {
                counts.merge(code, 1, Integer::sum);
            }
        }
        for (KeybindBinding binding : keybindBindings) {
            int code = VehicleKeyBindings.boundKeyCode(binding.mapping());
            binding.widget().setConflict(code != 0 && counts.getOrDefault(code, 0) > 1);
        }
    }

    private void buildCornerButtons() {
        VehicleHudState.Corner current = ClientSettings.get().hudCorner();
        for (int i = 0; i < CORNERS.length; i++) {
            VehicleHudState.Corner corner = CORNERS[i];
            ButtonVariant variant = corner == current ? ButtonVariant.PRIMARY
                    : ButtonVariant.SECONDARY;
            OreButton button = new OreButton(context, variant, ControlSize.MD,
                    new LiteralText(GarageTexts.tr(CORNER_KEYS[i], CORNER_FALLBACKS[i])),
                    () -> {
                        ClientSettings.get().setHudCorner(corner);
                        screen.refreshCurrentPage();
                    });
            float x = LEFT_X + (i % 2) * 92f;
            float y = 108f + (i / 2) * 26f;
            GaragePlacement.button(button, x, y, 86f, 20f);
            page.addChild(button);
        }
    }

    private void addVerticalDivider(float x) {
        OreDivider divider = new OreDivider(context, Orientation.VERTICAL);
        GaragePlacement.place(divider, x, DIVIDER_TOP, 2f, DIVIDER_HEIGHT);
        page.addChild(divider);
    }

    private void heading(String text, float x, float y) {
        GarageHeading heading = new GarageHeading(context, text, 0xFFFFFFFF);
        GaragePlacement.place(heading, x, y, COL_W, 20f);
        page.addChild(heading);
    }

    private OreLabel label(String text, float x, float y, float width) {
        OreLabel label = new OreLabel(context, new LiteralText(text), TypeRole.BODY,
                LabelOverflow.ELLIPSIS, Math.max(1, Math.round(width)));
        GaragePlacement.place(label, x, y, width, TypeRole.BODY.lineHeight());
        page.addChild(label);
        return label;
    }

    private void diagnostic(String text, float x, float y) {
        OreLabel label = new OreLabel(context, new LiteralText(text), TypeRole.CAPTION,
                LabelOverflow.ELLIPSIS, Math.max(1, Math.round(COL_W)));
        GaragePlacement.place(label, x, y, COL_W, TypeRole.CAPTION.lineHeight());
        page.addChild(label);
    }

    private OreToggle toggleRow(String text, float x, float y, boolean on, Consumer<Boolean> onChanged) {
        label(text, x, y + 1f, COL_W - 36f);
        OreToggle toggle = new OreToggle(context);
        toggle.setOn(on);
        toggle.setOnChanged(onChanged);
        GaragePlacement.place(toggle, x + COL_W - 28f, y, 28f, 15f);
        page.addChild(toggle);
        return toggle;
    }

    private void sliderRow(String text, float x, float labelY, float sliderY, float initial,
                           Consumer<Float> onChange, Supplier<String> valueText) {
        label(text, x, labelY, COL_W - 80f);
        OreLabel value = new OreLabel(context, new LiteralText(valueText.get()),
                TypeRole.CAPTION, LabelOverflow.ELLIPSIS, 80, 1, TextAlign.END);
        GaragePlacement.place(value, x + COL_W - 80f, labelY, 80f,
                TypeRole.CAPTION.lineHeight());
        page.addChild(value);
        OreSlider slider = new OreSlider(context, SliderMode.CONTINUOUS);
        slider.setValue(Math.max(0f, Math.min(1f, initial)));
        slider.setOnChanged(next -> {
            onChange.accept(next);
            value.setText(new LiteralText(valueText.get()));
        });
        GaragePlacement.place(slider, x, sliderY, COL_W, 12f);
        page.addChild(slider);
    }

    private static String format(float value) {
        return String.format(java.util.Locale.ROOT, "%.2f", value) + "×";
    }

    private record KeybindBinding(OreKeybind widget, KeyMapping mapping) {
    }
}
