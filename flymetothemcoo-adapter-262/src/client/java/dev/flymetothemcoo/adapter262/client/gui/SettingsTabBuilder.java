package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.VehicleNetworking;
import dev.flymetothemcoo.adapter262.client.config.ClientSettings;
import dev.flymetothemcoo.adapter262.client.gui.vue.SettingsTabAotScene;
import dev.flymetothemcoo.adapter262.client.hud.VehicleHudState;
import dev.flymetothemcoo.adapter262.client.input.VehicleKeyBindings;
import dev.flymetothemcoo.adapter262.client.net.ClientModelCache;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.ControlSize;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreBox;
import dev.hiore.components.OreButton;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreSurface;
import dev.hiore.components.SurfaceVariant;
import dev.hiore.components.OreSlider;
import dev.hiore.components.OreToggle;
import dev.hiore.components.OreWidget;
import dev.hiore.components.TextAlign;
import dev.hiore.core.geom.Insets;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.ButtonVariant;
import dev.hiore.theme.TypeRole;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;

/**
 * Frameless 3-card Moonlight Settings tab powered by HiOre 2.0 Vue 3 AOT ({@code SettingsTab.vue}).
 *
 * <p>Three floating frosted-glass cards hover directly over the GPU-blurred world:
 * Display &amp; Experience, Controls &amp; Models, and the full 2×9 18-keybinding grid with
 * real-time conflict highlighting.</p>
 */
final class SettingsTabBuilder {
    static final float PAGE_WIDTH = 880f;
    static final float PAGE_HEIGHT = 432f;
    static final float OUTER_MARGIN_X = GarageTopBar.MARGIN_X;
    private static final float COL_W = 252f;
    private static final float KEYBIND_GAP = 8f;
    private static final float KEYBIND_CELL_W = (COL_W - KEYBIND_GAP) * 0.5f;
    private static final float KEYBIND_ROW_HEIGHT = 38f;
    private static final float KEYBIND_CAPTION_TO_CONTROL = TypeRole.BODY.lineHeight() + 4f;
    private static final float KEYBIND_HEIGHT = 18f;
    private static final float CAMERA_BUTTON_Y = 236f;
    private static final float FEEDBACK_HEADING_Y = 264f;
    private static final float CONTROLS_LAST_BOTTOM = 178f;
    private static final float MODEL_HEADING_Y = 192f;

    private static final String[] KEYBIND_FALLBACKS = {
            "Pitch Down / Forward", "Pitch Up / Backward", "Steer Left", "Steer Right",
            "Throttle Up", "Throttle Down / Brake", "Strafe Left", "Strafe Right",
            "Toggle Lights", "Toggle Landing Gear",
            "Toggle Ambient Light", "Toggle Smoke",
            "Dismount", "Free Look", "Mouse Control", "Toggle Free Camera", "Open Garage",
            "Toggle Afterburner"};
    private static final VehicleHudState.Corner[] CORNERS = {
            VehicleHudState.Corner.TOP_LEFT, VehicleHudState.Corner.TOP_RIGHT,
            VehicleHudState.Corner.BOTTOM_LEFT, VehicleHudState.Corner.BOTTOM_RIGHT};
    private static final String[] CORNER_KEYS = {
            "flymetothemcoo.gui.settings.corner_tl", "flymetothemcoo.gui.settings.corner_tr",
            "flymetothemcoo.gui.settings.corner_bl", "flymetothemcoo.gui.settings.corner_br"};
    private static final String[] CORNER_FALLBACKS = {"左上", "右上", "左下", "右下"};

    private final VehicleGarageScreen screen;
    private final ComponentContext context;
    private final OreWidget page;
    private final List<KeybindBinding> keybindBindings = new ArrayList<>();

    SettingsTabBuilder(VehicleGarageScreen screen, ComponentContext context) {
        this.screen = screen;
        this.context = context;

        OreBox col1 = buildDisplayCard();
        OreBox col2 = buildControlsCard();
        OreBox col3 = buildKeybindsCard();

        SettingsTabAotScene.SettingsHost host = new SettingsTabAotScene.SettingsHost() {
            @Override
            public String col1Title() {
                return GarageTexts.tr("flymetothemcoo.gui.settings.card_display", "显示与体验");
            }

            @Override
            public String col2Title() {
                return GarageTexts.tr("flymetothemcoo.gui.settings.card_controls", "操控与模型");
            }

            @Override
            public String col3Title() {
                return GarageTexts.tr("flymetothemcoo.gui.settings.keybinds", "按键绑定");
            }

            @Override
            public String resetKeysLabel() {
                return GarageTexts.tr("flymetothemcoo.gui.settings.reset_keys", "恢复默认按键");
            }

            @Override
            public void onResetKeys() {
                VehicleKeyBindings.resetToDefaults();
                screen.refreshCurrentPage();
            }
        };

        SettingsTabAotScene aotScene = new SettingsTabAotScene(host)
                .slot("col1-body", ctx -> col1)
                .slot("col2-body", ctx -> col2)
                .slot("col3-body", ctx -> col3);
        VuePageBridge.Mounted mounted = VuePageBridge.mount(aotScene.scene(context.theme()), context,
                PAGE_WIDTH, PAGE_HEIGHT, new Insets(4f, OUTER_MARGIN_X, 12f, OUTER_MARGIN_X), 0f);
        mounted.root().style().position(LayoutStyle.Position.ABSOLUTE)
                .left(0f).top(52f).width(PAGE_WIDTH).height(PAGE_HEIGHT);
        aotScene.sync(mounted.tree());
        this.page = mounted.root();
    }

    OreWidget page() {
        return page;
    }

    StudioKeybind capturingKeybind() {
        for (KeybindBinding binding : keybindBindings) {
            if (binding.widget().isCapturing()) {
                return binding.widget();
            }
        }
        return null;
    }

    static float keybindCellTop(int index) {
        return (index / 2) * KEYBIND_ROW_HEIGHT;
    }

    static float keybindControlTop(int index) {
        return keybindCellTop(index) + KEYBIND_CAPTION_TO_CONTROL;
    }

    static float keybindCellBottom(int index) {
        return keybindControlTop(index) + KEYBIND_HEIGHT;
    }

    static float resetButtonTop() {
        return keybindCellBottom(keybindCount() - 1) + 4f;
    }

    static float resetButtonBottom() {
        return resetButtonTop() + ControlSize.MD.height();
    }

    static float modelHeadingTop() {
        return MODEL_HEADING_Y;
    }

    static float controlsLastBottom() {
        return CONTROLS_LAST_BOTTOM;
    }

    static int keybindCount() {
        return KEYBIND_FALLBACKS.length;
    }

    static float cameraButtonBottom() {
        return CAMERA_BUTTON_Y + 20f;
    }

    static float feedbackHeadingTop() {
        return FEEDBACK_HEADING_Y;
    }

    static float leftColumnLastBottom() {
        return 328f;
    }

    static float columnBodyHeight() {
        return PAGE_HEIGHT - 16f - 24f - TypeRole.HEADING.lineHeight() - 4f;
    }

    static float pageBottom() {
        return VehicleGarageScreen.SCENE_HEIGHT;
    }

    private OreBox buildDisplayCard() {
        OreBox box = new OreBox(context);
        box.style().width(COL_W).height(338f).flexShrink(0f);

        toggleRow(box, GarageTexts.tr("flymetothemcoo.gui.settings.hud", "HUD 显示"), 8f,
                ClientSettings.get().hudEnabled(), ClientSettings.get()::setHudEnabled);
        label(box, GarageTexts.tr("flymetothemcoo.gui.settings.hud_corner", "HUD 四角位置"),
                0f, 34f, COL_W);
        VehicleHudState.Corner current = ClientSettings.get().hudCorner();
        float bw = (COL_W - 8f) * 0.5f;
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
            GaragePlacement.button(button, (i % 2) * (bw + 8f), 50f + (i / 2) * 26f, bw, 20f);
            box.addChild(button);
        }

        sectionLabel(box, GarageTexts.tr("flymetothemcoo.gui.settings.group_b", "体验"), 116f);
        toggleRow(box, GarageTexts.tr("flymetothemcoo.gui.settings.alert_sound",
                "低燃料/低耐久告警音效"), 142f, ClientSettings.get().alertSoundEnabled(),
                ClientSettings.get()::setAlertSoundEnabled);
        toggleRow(box, GarageTexts.tr("flymetothemcoo.gui.settings.first_person_model",
                "第一人称显示载具模型"), 172f,
                ClientSettings.get().firstPersonModelVisible(),
                ClientSettings.get()::setFirstPersonModelVisible);
        toggleRow(box, GarageTexts.tr("flymetothemcoo.gui.settings.camera_attitude_sync",
                "载具视角姿态同步"), 202f,
                ClientSettings.get().cameraAttitudeSync(),
                ClientSettings.get()::setCameraAttitudeSync);
        OreButton camera = new OreButton(context, ButtonVariant.SECONDARY, ControlSize.MD,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.settings.camera_advanced",
                        "摄像机高级设置...")), screen::openCameraSettings);
        GaragePlacement.button(camera, 0f, CAMERA_BUTTON_Y, COL_W, 20f);
        box.addChild(camera);

        sectionLabel(box, GarageTexts.tr("flymetothemcoo.gui.settings.group_d", "反馈"),
                FEEDBACK_HEADING_Y);
        toggleRow(box, GarageTexts.tr("flymetothemcoo.gui.settings.feedback", "显示操作结果提示"),
                288f, ClientSettings.get().actionFeedbackVisible(),
                ClientSettings.get()::setActionFeedbackVisible);
        toggleRow(box, GarageTexts.tr("flymetothemcoo.gui.settings.hide_other_custom_lights",
                "屏蔽他人自定义灯光"), 313f,
                ClientSettings.get().hideOtherCustomLights(),
                ClientSettings.get()::setHideOtherCustomLights);
        return box;
    }

    private OreBox buildControlsCard() {
        OreBox box = new OreBox(context);
        box.style().width(COL_W).height(338f).flexShrink(0f);

        toggleRow(box, GarageTexts.tr("flymetothemcoo.gui.settings.mouse_control",
                "鼠标控制模式"), 8f, ClientSettings.get().mouseFlightDefault(),
                ClientSettings.get()::setMouseFlightDefault);
        boolean supported = ClientPlayNetworking.canSend(VehicleNetworking.WheelSteeringPayload.TYPE);
        String wheels = supported ? GarageTexts.tr("flymetothemcoo.gui.settings.wheels", "轮式转向")
                : GarageTexts.tr("flymetothemcoo.gui.settings.wheels_unavailable", "轮式转向需更新服务端");
        toggleRow(box, wheels, 36f, supported && ClientSettings.get().wheelSteering(),
                ClientSettings.get()::setWheelSteering).setEnabled(supported);

        sliderRow(box, GarageTexts.tr("flymetothemcoo.gui.settings.sensitivity", "鼠标飞行灵敏度"),
                70f, 84f,
                (ClientSettings.get().mouseFlightSensitivity() - ClientSettings.SENSITIVITY_MIN)
                        / (ClientSettings.SENSITIVITY_MAX - ClientSettings.SENSITIVITY_MIN),
                value -> ClientSettings.get().setMouseFlightSensitivity(
                        ClientSettings.SENSITIVITY_MIN
                                + value * (ClientSettings.SENSITIVITY_MAX
                                - ClientSettings.SENSITIVITY_MIN)),
                () -> format(ClientSettings.get().mouseFlightSensitivity()));
        sliderRow(box, GarageTexts.tr("flymetothemcoo.gui.settings.third_person", "第三人称距离倍率"),
                108f, 122f,
                (ClientSettings.get().thirdPersonDistanceScale() - ClientSettings.SCALE_MIN)
                        / (ClientSettings.SCALE_MAX - ClientSettings.SCALE_MIN),
                value -> ClientSettings.get().setThirdPersonDistanceScale(
                        ClientSettings.SCALE_MIN + value * (ClientSettings.SCALE_MAX
                                - ClientSettings.SCALE_MIN)),
                () -> format(ClientSettings.get().thirdPersonDistanceScale()));
        sliderRow(box, GarageTexts.tr("flymetothemcoo.gui.settings.lod_rate", "LOD 距离倍率"),
                146f, 160f,
                (ClientSettings.get().lodDistanceScale() - ClientSettings.SCALE_MIN)
                        / (ClientSettings.SCALE_MAX - ClientSettings.SCALE_MIN),
                value -> ClientSettings.get().setLodDistanceScale(
                        ClientSettings.SCALE_MIN + value * (ClientSettings.SCALE_MAX
                                - ClientSettings.SCALE_MIN)),
                () -> format(ClientSettings.get().lodDistanceScale()));

        sectionLabel(box, GarageTexts.tr("flymetothemcoo.gui.settings.group_e", "模型"),
                MODEL_HEADING_Y);
        toggleRow(box, GarageTexts.tr("flymetothemcoo.gui.settings.preview_rotate", "预览自动旋转"),
                216f, ClientSettings.get().previewAutoRotate(),
                ClientSettings.get()::setPreviewAutoRotate);
        OreButton sync = new OreButton(context, ButtonVariant.SECONDARY, ControlSize.MD,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.settings.sync",
                        "同步服务端模型")), ClientModelCache::requestManualSync);
        GaragePlacement.button(sync, 0f, 242f, COL_W, 20f);
        box.addChild(sync);

        diagnostic(box, GarageTexts.tr("flymetothemcoo.gui.settings.version", "定义版本：%s",
                ClientModelCache.version()), 272f);
        diagnostic(box, GarageTexts.tr("flymetothemcoo.gui.settings.definitions", "定义条目：%s",
                ClientModelCache.size()), 289f);
        diagnostic(box, GarageTexts.tr("flymetothemcoo.gui.settings.models", "已缓存模型：%s",
                ClientModelCache.modelCount()), 306f);
        diagnostic(box, GarageTexts.tr("flymetothemcoo.gui.settings.textures", "已缓存纹理：%s",
                ClientModelCache.textureCount()), 323f);
        return box;
    }

    private OreBox buildKeybindsCard() {
        OreBox box = new OreBox(context);
        box.style().width(COL_W).height(keybindCellBottom(keybindCount() - 1)).flexShrink(0f);

        List<KeyMapping> mappings = VehicleKeyBindings.SETTINGS_GRID_KEYS;
        for (int index = 0; index < mappings.size(); index++) {
            KeyMapping mapping = mappings.get(index);
            float x = (index % 2) * (KEYBIND_CELL_W + KEYBIND_GAP);
            float y = keybindCellTop(index);
            String fallback = index < KEYBIND_FALLBACKS.length
                    ? KEYBIND_FALLBACKS[index] : mapping.getName();
            label(box, GarageTexts.tr(mapping.getName(), fallback), x, y, KEYBIND_CELL_W);
            StudioKeybind widget = new StudioKeybind(context);
            widget.control().setKeyCode(VehicleKeyBindings.boundKeyCode(mapping));
            widget.control().setOnChanged(code -> {
                VehicleKeyBindings.rebind(mapping, code);
                refreshKeybindConflicts();
            });
            GaragePlacement.place(widget, x, keybindControlTop(index), KEYBIND_CELL_W,
                    KEYBIND_HEIGHT);
            box.addChild(widget);
            keybindBindings.add(new KeybindBinding(widget, mapping));
        }
        refreshKeybindConflicts();
        return box;
    }

    private void refreshKeybindConflicts() {
        Map<Integer, Integer> counts = new HashMap<>();
        for (KeyMapping mapping : VehicleKeyBindings.ALL) {
            int code = VehicleKeyBindings.boundKeyCode(mapping);
            if (code > 0) {
                counts.merge(code, 1, Integer::sum);
            }
        }
        for (KeybindBinding binding : keybindBindings) {
            int code = VehicleKeyBindings.boundKeyCode(binding.mapping());
            binding.widget().control().setConflict(code > 0 && counts.getOrDefault(code, 0) > 1);
        }
    }

    private void sectionLabel(OreBox parent, String text, float y) {
        OreLabel lbl = new OreLabel(context, new LiteralText(text), TypeRole.LABEL,
                LabelOverflow.ELLIPSIS, Math.round(COL_W));
        lbl.setColorOverride(dev.hiore.theme.ColorRole.ACCENT_HIGHLIGHT);
        OreSurface mark = new OreSurface(context, SurfaceVariant.PANEL);
        mark.style().padding(Insets.uniform(0f)).gap(0f);
        mark.setPanelStyle(GarageMaterials.SECTION_MARK);
        GaragePlacement.place(mark, 0f, y + 1f, 2f, TypeRole.LABEL.lineHeight() - 2f);
        parent.addChild(mark);
        GaragePlacement.place(lbl, 6f, y, COL_W - 6f, TypeRole.LABEL.lineHeight());
        parent.addChild(lbl);
    }

    private OreLabel label(OreBox parent, String text, float x, float y, float width) {
        OreLabel label = new OreLabel(context, new LiteralText(text), TypeRole.BODY,
                LabelOverflow.ELLIPSIS, Math.max(1, Math.round(width)));
        GaragePlacement.place(label, x, y, width, TypeRole.BODY.lineHeight());
        parent.addChild(label);
        return label;
    }

    private void diagnostic(OreBox parent, String text, float y) {
        OreLabel label = new OreLabel(context, new LiteralText(text), TypeRole.CAPTION,
                LabelOverflow.ELLIPSIS, Math.round(COL_W));
        GaragePlacement.place(label, 0f, y, COL_W, TypeRole.CAPTION.lineHeight());
        parent.addChild(label);
    }

    private OreToggle toggleRow(OreBox parent, String text, float y, boolean on,
                                Consumer<Boolean> onChanged) {
        label(parent, text, 0f, y + 1f, COL_W - 36f);
        OreToggle toggle = GarageMaterials.toggle(context, on, onChanged);
        GaragePlacement.place(toggle, COL_W - 28f, y, 28f, 15f);
        parent.addChild(toggle);
        return toggle;
    }

    private void sliderRow(OreBox parent, String text, float labelY, float sliderY, float initial,
                           Consumer<Float> onChange, Supplier<String> valueText) {
        label(parent, text, 0f, labelY, COL_W - 64f);
        OreLabel value = new OreLabel(context, new LiteralText(valueText.get()),
                TypeRole.CAPTION, LabelOverflow.ELLIPSIS, 64, 1, TextAlign.END);
        GaragePlacement.place(value, COL_W - 64f, labelY, 64f, TypeRole.CAPTION.lineHeight());
        parent.addChild(value);
        OreSlider slider = GarageMaterials.slider(context);
        slider.setValue(Math.max(0f, Math.min(1f, initial)));
        slider.setOnChanged(next -> {
            onChange.accept(next);
            value.setText(new LiteralText(valueText.get()));
        });
        GaragePlacement.place(slider, 0f, sliderY, COL_W, 12f);
        parent.addChild(slider);
    }

    private static String format(float value) {
        return String.format(java.util.Locale.ROOT, "%.2f", value) + "×";
    }

    private record KeybindBinding(StudioKeybind widget, KeyMapping mapping) {
    }
}
