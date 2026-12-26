package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.config.ClientSettings;
import dev.flymetothemcoo.adapter262.client.input.VehicleKeyBindings;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.ControlSize;
import dev.hiore.components.KeyConflictPolicy;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreBox;
import dev.hiore.components.OreKeybind;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreModal;
import dev.hiore.components.OreToggle;
import dev.hiore.components.OverlayManager;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.TypeRole;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.KeyMapping;

/**
 * 320×280 advanced camera modal opened from the settings tab.
 *
 * <p>All eight camera switches, the free-camera shortcut and the dynamic FA compatibility hint
 * live here, so the left settings column stays uncluttered and the 2×6 key grid keeps its fixed
 * geometry.</p>
 */
final class CameraSettingsModal {
    static final float WIDTH = 320f;
    static final float HEIGHT = 301f;
    static final float CONTENT_HEIGHT = HEIGHT - 20f;
    private static final float SIDE_PADDING = 8f;
    private static final float ROW_START = 12f;
    private static final float ROW_STEP = 21f;
    private static final float ROW_HEIGHT = 15f;
    private static final float LABEL_WIDTH = WIDTH - SIDE_PADDING * 2f - 36f;
    private static final float KEYBIND_LABEL_Y = 205f;
    private static final float KEYBIND_WIDGET_Y = 216f;
    private static final float KEYBIND_WIDTH = 100f;
    private static final float KEYBIND_HEIGHT = 18f;
    private static final float SEPARATOR_Y = 198f;
    private static final float HINT_ONE_Y = 239f;
    private static final float HINT_TWO_Y = 251f;

    private final VehicleGarageScreen screen;
    private final OreModal modal;
    private final OreBox content;
    private final List<OreToggle> masterChildren = new ArrayList<>();
    private final OreLabel hintOne;
    private final OreLabel hintTwo;
    private final OreKeybind cameraKeybind;
    private final Map<OreToggle, Supplier<Boolean>> setters = new HashMap<>();

    CameraSettingsModal(VehicleGarageScreen screen, ComponentContext context) {
        this.screen = screen;
        this.content = new OreBox(context);
        content.style().position(LayoutStyle.Position.ABSOLUTE)
                .left(0f).top(0f).width(WIDTH).height(CONTENT_HEIGHT);
        content.addChild(new Chrome(context));
        this.modal = new OreModal(context,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.camera.title",
                        "摄像机高级设置")),
                content, WIDTH, HEIGHT);
        modal.setCloseOnBackdropClick(true);
        modal.setOnClose(this::onClosed);

        toggle(context, 0,
                GarageTexts.tr("flymetothemcoo.gui.camera.three_axis", "三轴自由视角"),
                ClientSettings.get()::threeAxisFreeCamera,
                ClientSettings.get()::setThreeAxisFreeCamera);
        masterChildren.add(toggle(context, 1,
                GarageTexts.tr("flymetothemcoo.gui.camera.first_follow", "第一人称姿态跟随"),
                ClientSettings.get()::firstPersonAttitudeFollow,
                ClientSettings.get()::setFirstPersonAttitudeFollow));
        masterChildren.add(toggle(context, 2,
                GarageTexts.tr("flymetothemcoo.gui.camera.third_follow", "第三人称姿态跟随"),
                ClientSettings.get()::thirdPersonAttitudeFollow,
                ClientSettings.get()::setThirdPersonAttitudeFollow));
        masterChildren.add(toggle(context, 3,
                GarageTexts.tr("flymetothemcoo.gui.camera.follow_yaw", "偏航跟随（Yaw）"),
                ClientSettings.get()::followYaw, ClientSettings.get()::setFollowYaw));
        masterChildren.add(toggle(context, 4,
                GarageTexts.tr("flymetothemcoo.gui.camera.follow_pitch", "俯仰跟随（Pitch）"),
                ClientSettings.get()::followPitch, ClientSettings.get()::setFollowPitch));
        masterChildren.add(toggle(context, 5,
                GarageTexts.tr("flymetothemcoo.gui.camera.follow_roll", "横滚跟随（Roll）"),
                ClientSettings.get()::followRoll, ClientSettings.get()::setFollowRoll));
        toggle(context, 6,
                GarageTexts.tr("flymetothemcoo.gui.camera.first_roll_sync",
                        "第一人称 Camera Roll 同步（FA 兼容）"),
                ClientSettings.get()::cameraAttitudeSync,
                ClientSettings.get()::setCameraAttitudeSync);
        toggle(context, 7,
                GarageTexts.tr("flymetothemcoo.gui.camera.third_roll_sync",
                        "第三人称 Camera Roll 同步（FA 兼容）"),
                ClientSettings.get()::thirdPersonRollSync,
                ClientSettings.get()::setThirdPersonRollSync);
        toggle(context, 8,
                GarageTexts.tr("flymetothemcoo.gui.camera.mouse_flight_sync",
                        "鼠标模式时保持姿态同步"),
                ClientSettings.get()::mouseFlightAttitudeSync,
                ClientSettings.get()::setMouseFlightAttitudeSync);

        label(context, GarageTexts.tr("flymetothemcoo.gui.camera.toggle_key",
                "切换三轴自由视角"), SIDE_PADDING, KEYBIND_LABEL_Y,
                WIDTH - SIDE_PADDING * 2f - KEYBIND_WIDTH - 8f);
        this.cameraKeybind = new OreKeybind(context, KeyConflictPolicy.WARN);
        cameraKeybind.setKeyCode(VehicleKeyBindings.boundKeyCode(
                VehicleKeyBindings.TOGGLE_FREE_CAMERA_KEY));
        cameraKeybind.setOnChanged(code -> {
            VehicleKeyBindings.rebind(VehicleKeyBindings.TOGGLE_FREE_CAMERA_KEY, code);
            refreshKeybindConflict();
            screen.refreshCurrentPage();
        });
        GaragePlacement.place(cameraKeybind, WIDTH - SIDE_PADDING - KEYBIND_WIDTH,
                KEYBIND_WIDGET_Y, KEYBIND_WIDTH, KEYBIND_HEIGHT);
        content.addChild(cameraKeybind);

        this.hintOne = hint(context, HINT_ONE_Y);
        this.hintTwo = hint(context, HINT_TWO_Y);
        refresh();
    }

    OreModal modal() {
        return modal;
    }

    boolean isOpen() {
        return modal.isOpen();
    }

    void open() {
        modal.setOpen(true);
        screen.overlayManager().push(modal, OverlayManager.Layer.MODAL);
    }

    void close() {
        modal.setOpen(false);
        screen.overlayManager().remove(modal);
    }

    /** True while the shortcut box captures a key; ESC must cancel instead of closing the screen. */
    boolean isCapturingKeybind() {
        return cameraKeybind.isCapturing();
    }

    /** Re-reads the persisted settings and refreshes disabled states, hints and conflicts. */
    void refresh() {
        ClientSettings settings = ClientSettings.get();
        for (Map.Entry<OreToggle, Supplier<Boolean>> entry : setters.entrySet()) {
            entry.getKey().setOn(entry.getValue().get());
        }
        // The two FA roll-sync switches stay independent of the master switch; only the
        // split-axis follow preferences are greyed out while the master is off.
        for (OreToggle toggle : masterChildren) {
            toggle.setEnabled(settings.threeAxisFreeCamera());
        }
        hintOne.setText(new LiteralText(settings.threeAxisFreeCamera()
                ? GarageTexts.tr("flymetothemcoo.gui.camera.hint.on",
                        "三轴自由视角已开启，按各轴开关独立跟随。")
                : GarageTexts.tr("flymetothemcoo.gui.camera.hint.off",
                        "三轴自由视角已关闭，子开关偏好已保留。")));
        hintTwo.setText(new LiteralText(faHint(settings)));
        refreshKeybindConflict();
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

    private OreToggle toggle(ComponentContext context, int row, String text,
                             Supplier<Boolean> getter,
                             Consumer<Boolean> setter) {
        float y = ROW_START + row * ROW_STEP;
        label(context, text, SIDE_PADDING, y + 1f, LABEL_WIDTH);
        OreToggle toggle = new OreToggle(context);
        toggle.setOn(getter.get());
        toggle.setOnChanged(value -> {
            setter.accept(value);
            refresh();
        });
        GaragePlacement.place(toggle, WIDTH - SIDE_PADDING - 28f, y, 28f, ROW_HEIGHT);
        content.addChild(toggle);
        setters.put(toggle, getter);
        return toggle;
    }

    private OreLabel label(ComponentContext context, String text, float x, float y, float width) {
        OreLabel label = new OreLabel(context, new LiteralText(text), TypeRole.BODY,
                LabelOverflow.ELLIPSIS, Math.max(1, Math.round(width)));
        GaragePlacement.place(label, x, y, width, TypeRole.BODY.lineHeight());
        content.addChild(label);
        return label;
    }

    private OreLabel hint(ComponentContext context, float y) {
        OreLabel label = new OreLabel(context, new LiteralText(""), TypeRole.CAPTION,
                LabelOverflow.ELLIPSIS, Math.max(1, Math.round(WIDTH - SIDE_PADDING * 2f)));
        GaragePlacement.place(label, SIDE_PADDING, y, WIDTH - SIDE_PADDING * 2f,
                TypeRole.CAPTION.lineHeight());
        content.addChild(label);
        return label;
    }

    private void onClosed() {
        screen.onModalClosed();
        screen.refreshCurrentPage();
    }

    static float toggleBottom(int index) {
        return ROW_START + index * ROW_STEP + ROW_HEIGHT;
    }

    static float keybindBottom() {
        return KEYBIND_WIDGET_Y + KEYBIND_HEIGHT;
    }

    static float hintBottom() {
        return HINT_TWO_Y + TypeRole.CAPTION.lineHeight();
    }

    static float separatorTop() {
        return SEPARATOR_Y;
    }

    private static final class Chrome extends GarageWidget {
        private Chrome(ComponentContext context) {
            super(context);
            style().position(LayoutStyle.Position.ABSOLUTE)
                    .left(0f).top(0f).width(WIDTH).height(CONTENT_HEIGHT);
        }

        @Override
        public boolean contains(float x, float y) {
            return false;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            rect(ctx, bounds().x() + SIDE_PADDING, bounds().y() + SEPARATOR_Y,
                    WIDTH - SIDE_PADDING * 2f, 1f, 0xFF2A2B2C);
        }
    }
}