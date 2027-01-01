package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.config.ClientSettings;
import dev.flymetothemcoo.adapter262.client.gui.vue.CameraSettingsModalAotScene;
import dev.flymetothemcoo.adapter262.client.input.VehicleKeyBindings;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.KeyConflictPolicy;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreBox;
import dev.hiore.components.OreKeybind;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreModal;
import dev.hiore.components.OreToggle;
import dev.hiore.core.geom.Insets;
import dev.hiore.theme.TypeRole;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.KeyMapping;

/**
 * {@code 360×316} Moonlight advanced camera modal powered by Vue 3 AOT
 * ({@code CameraSettingsModal.vue}).
 */
final class CameraSettingsModal {
    static final float WIDTH = 360f;
    static final float HEIGHT = 328f;
    static final float CONTENT_HEIGHT = HEIGHT - StudioModalFrame.HEADER_HEIGHT;
    private static final float TOGGLES_W = 320f;
    private static final float ROW_STEP = 21f;
    private static final float ROW_HEIGHT = 15f;

    private final VehicleGarageScreen screen;
    private final OreModal modal;
    private final CameraSettingsModalAotScene aotScene;
    private final VuePageBridge.Mounted mounted;
    private final List<OreToggle> masterChildren = new ArrayList<>();
    private final OreKeybind cameraKeybind;
    private final Map<OreToggle, Supplier<Boolean>> setters = new HashMap<>();
    private String hintOneText = "";
    private String hintTwoText = "";

    CameraSettingsModal(VehicleGarageScreen screen, ComponentContext context) {
        this.screen = screen;

        OreBox togglesBox = new OreBox(context);
        togglesBox.style().width(TOGGLES_W).height(9 * ROW_STEP).flexShrink(0f);

        toggle(context, togglesBox, 0,
                GarageTexts.tr("flymetothemcoo.gui.camera.three_axis", "三轴自由视角"),
                ClientSettings.get()::threeAxisFreeCamera,
                ClientSettings.get()::setThreeAxisFreeCamera);
        masterChildren.add(toggle(context, togglesBox, 1,
                GarageTexts.tr("flymetothemcoo.gui.camera.first_follow", "第一人称姿态跟随"),
                ClientSettings.get()::firstPersonAttitudeFollow,
                ClientSettings.get()::setFirstPersonAttitudeFollow));
        masterChildren.add(toggle(context, togglesBox, 2,
                GarageTexts.tr("flymetothemcoo.gui.camera.third_follow", "第三人称姿态跟随"),
                ClientSettings.get()::thirdPersonAttitudeFollow,
                ClientSettings.get()::setThirdPersonAttitudeFollow));
        masterChildren.add(toggle(context, togglesBox, 3,
                GarageTexts.tr("flymetothemcoo.gui.camera.follow_yaw", "偏航跟随（Yaw）"),
                ClientSettings.get()::followYaw, ClientSettings.get()::setFollowYaw));
        masterChildren.add(toggle(context, togglesBox, 4,
                GarageTexts.tr("flymetothemcoo.gui.camera.follow_pitch", "俯仰跟随（Pitch）"),
                ClientSettings.get()::followPitch, ClientSettings.get()::setFollowPitch));
        masterChildren.add(toggle(context, togglesBox, 5,
                GarageTexts.tr("flymetothemcoo.gui.camera.follow_roll", "横滚跟随（Roll）"),
                ClientSettings.get()::followRoll, ClientSettings.get()::setFollowRoll));
        toggle(context, togglesBox, 6,
                GarageTexts.tr("flymetothemcoo.gui.camera.first_roll_sync",
                        "第一人称 Camera Roll 同步（FA 兼容）"),
                ClientSettings.get()::cameraAttitudeSync,
                ClientSettings.get()::setCameraAttitudeSync);
        toggle(context, togglesBox, 7,
                GarageTexts.tr("flymetothemcoo.gui.camera.third_roll_sync",
                        "第三人称 Camera Roll 同步（FA 兼容）"),
                ClientSettings.get()::thirdPersonRollSync,
                ClientSettings.get()::setThirdPersonRollSync);
        toggle(context, togglesBox, 8,
                GarageTexts.tr("flymetothemcoo.gui.camera.mouse_flight_sync",
                        "鼠标模式时保持姿态同步"),
                ClientSettings.get()::mouseFlightAttitudeSync,
                ClientSettings.get()::setMouseFlightAttitudeSync);

        this.cameraKeybind = new OreKeybind(context, KeyConflictPolicy.WARN);
        cameraKeybind.setKeyCode(VehicleKeyBindings.boundKeyCode(
                VehicleKeyBindings.TOGGLE_FREE_CAMERA_KEY));
        cameraKeybind.setOnChanged(code -> {
            VehicleKeyBindings.rebind(VehicleKeyBindings.TOGGLE_FREE_CAMERA_KEY, code);
            refreshKeybindConflict();
            screen.refreshCurrentPage();
        });
        cameraKeybind.style().width(104f).height(18f).flexShrink(0f);

        CameraSettingsModalAotScene.CameraHost host = new CameraSettingsModalAotScene.CameraHost() {
            @Override
            public String shortcutLabel() {
                return GarageTexts.tr("flymetothemcoo.gui.camera.toggle_key",
                        "切换三轴自由视角");
            }

            @Override
            public String hintOne() {
                return hintOneText;
            }

            @Override
            public String hintTwo() {
                return hintTwoText;
            }
        };
        this.aotScene = new CameraSettingsModalAotScene(host)
                .slot("camera-toggles", ctx -> togglesBox)
                .slot("camera-keybind", ctx -> cameraKeybind);
        this.mounted = VuePageBridge.mount(aotScene.scene(), context, WIDTH, CONTENT_HEIGHT,
                new Insets(0f, 0f, 0f, 0f), 0f);
        String title = GarageTexts.tr("flymetothemcoo.gui.camera.title", "摄像机高级设置");
        StudioModalFrame frame = new StudioModalFrame(context, title, mounted.root(),
                WIDTH, HEIGHT, this::close);
        this.modal = new OreModal(context, new LiteralText(title), frame, WIDTH, HEIGHT);
        modal.setShowHeader(false);
        modal.setCloseOnBackdropClick(true);
        modal.setOnClose(this::onClosed);
        refresh();
    }

    OreModal modal() {
        return modal;
    }

    boolean isOpen() {
        return modal.isOpen();
    }

    void open() {
        screen.openModal(modal);
    }

    void close() {
        screen.closeModal(modal);
    }

    boolean isCapturingKeybind() {
        return cameraKeybind.isCapturing();
    }

    void refresh() {
        ClientSettings settings = ClientSettings.get();
        for (Map.Entry<OreToggle, Supplier<Boolean>> entry : setters.entrySet()) {
            entry.getKey().setOn(entry.getValue().get());
        }
        for (OreToggle toggle : masterChildren) {
            toggle.setEnabled(settings.threeAxisFreeCamera());
        }
        hintOneText = settings.threeAxisFreeCamera()
                ? GarageTexts.tr("flymetothemcoo.gui.camera.hint.on",
                        "三轴自由视角已开启，按各轴开关独立跟随。")
                : GarageTexts.tr("flymetothemcoo.gui.camera.hint.off",
                        "三轴自由视角已关闭，子开关偏好已保留。");
        hintTwoText = faHint(settings);
        refreshKeybindConflict();
        aotScene.sync(mounted.tree());
    }

    private static String faHint(ClientSettings settings) {
        if (!settings.cameraAttitudeSync()) {
            return GarageTexts.tr("flymetothemcoo.gui.camera.fa.off",
                    "FA 兼容关闭：第一人称无法从相机矩阵读取滚转。");
        }
        if (settings.thirdPersonRollSync()) {
            return GarageTexts.tr("flymetothemcoo.gui.camera.fa.both",
                    "FA 兼容：第一、第三人称均可读取真实 Roll。");
        }
        return GarageTexts.tr("flymetothemcoo.gui.camera.fa.first",
                "FA 兼容：第一人称可读取真实 Roll。");
    }

    private void refreshKeybindConflict() {
        Map<Integer, Integer> counts = new HashMap<>();
        for (KeyMapping mapping : VehicleKeyBindings.ALL) {
            int code = VehicleKeyBindings.boundKeyCode(mapping);
            if (code != 0) {
                counts.merge(code, 1, Integer::sum);
            }
        }
        int code = VehicleKeyBindings.boundKeyCode(
                VehicleKeyBindings.TOGGLE_FREE_CAMERA_KEY);
        cameraKeybind.setConflict(code != 0 && counts.getOrDefault(code, 0) > 1);
    }

    private OreToggle toggle(ComponentContext context, OreBox parent, int row, String text,
                             Supplier<Boolean> getter, Consumer<Boolean> setter) {
        float y = row * ROW_STEP + 2f;
        OreLabel label = new OreLabel(context, new LiteralText(text), TypeRole.BODY,
                LabelOverflow.ELLIPSIS, Math.round(TOGGLES_W - 36f));
        GaragePlacement.place(label, 0f, y + 1f, TOGGLES_W - 36f, TypeRole.BODY.lineHeight());
        parent.addChild(label);
        OreToggle toggle = new OreToggle(context);
        toggle.setOn(getter.get());
        toggle.setOnChanged(value -> {
            setter.accept(value);
            refresh();
        });
        GaragePlacement.place(toggle, TOGGLES_W - 28f, y, 28f, ROW_HEIGHT);
        parent.addChild(toggle);
        setters.put(toggle, getter);
        return toggle;
    }

    private void onClosed() {
        screen.onModalClosed();
        screen.refreshCurrentPage();
    }

    static float toggleBottom(int index) {
        return index * ROW_STEP + ROW_HEIGHT + 2f;
    }

    static float separatorTop() {
        return 194f;
    }

    static float keybindBottom() {
        return 228f;
    }

    static float hintBottom() {
        return 276f;
    }
}
