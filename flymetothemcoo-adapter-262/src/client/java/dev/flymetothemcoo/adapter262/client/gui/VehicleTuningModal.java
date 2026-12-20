package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.config.ClientTuningFileStore;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.GuiStatePayload;
import dev.flymetothemcoo.adapter262.tuning.GroundTuningViewMapper;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.gui.GarageViewLogic;
import dev.flymetothemcoo.core.net.VehicleViews.DefView;
import dev.flymetothemcoo.core.net.VehicleViews.InstView;
import dev.flymetothemcoo.core.physics.DriveLayout;
import dev.flymetothemcoo.core.physics.TuningCodec;
import dev.flymetothemcoo.core.physics.VehicleTuning;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.ControlSize;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreBox;
import dev.hiore.components.OreButton;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreModal;
import dev.hiore.components.OreScrollPane;
import dev.hiore.components.OreSlider;
import dev.hiore.components.OreWidget;
import dev.hiore.components.OverlayManager;
import dev.hiore.components.ScrollBarPolicy;
import dev.hiore.components.SliderMode;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.ButtonVariant;
import dev.hiore.theme.TypeRole;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * L2 single-column scrolling ground-tuning editor (Phase 7B Slice 2 / FR-16).
 *
 * <p>Five handling axes plus the optional drivetrain group render as label / {@link OreSlider} /
 * live value rows inside a clipped {@link OreScrollPane}; the four fixed actions stay in the
 * bottom bar. The client never mutates vehicle state: {@code 应用} only sends the draft over the
 * server-authoritative {@code v4/apply_ground_tuning} channel.</p>
 */
final class VehicleTuningModal {
    static final float WIDTH = 320f;
    static final float HEIGHT = 260f;
    static final float SCROLL_TOP = 4f;
    static final float SCROLL_HEIGHT = 204f;
    static final float ACTION_BUTTON_TOP = 214f;
    static final float ACTION_BUTTON_HEIGHT = 20f;
    static final float ROW_HEIGHT = 28f;
    static final float GROUP_HEADER_HEIGHT = 20f;
    static final float LABEL_LEFT = 0f;
    static final float LABEL_WIDTH = 96f;
    static final float SLIDER_LEFT = 102f;
    static final float SLIDER_WIDTH = 134f;
    static final float VALUE_LEFT = 242f;
    static final float VALUE_WIDTH = 50f;
    static final float CONTENT_WIDTH = 292f;

    private static final int AXIS_COUNT = 8;
    private static final int AXIS_DIFF_SPLIT = 5;
    private static final int AXIS_DIFF_ACCEL = 6;
    private static final int AXIS_DIFF_COAST = 7;
    private static final float ACTION_BUTTON_WIDTH = 71f;
    private static final float ACTION_BUTTON_PITCH = 77f;

    private final VehicleGarageScreen screen;
    private final ComponentContext context;
    private final OreModal modal;
    private final OreBox content;
    private final OreScrollPane scrollPane;
    private final OreBox scrollContent;
    private final OreButton resetButton;
    private final OreButton importButton;
    private final OreButton exportButton;
    private final OreButton applyButton;
    private final String instanceId;

    private final float[] draft = new float[AXIS_COUNT];
    private final List<AxisRow> rows = new ArrayList<>();

    private DefView def;
    private InstView instance;
    private String presetName = "";
    private VehicleTuning serverTuning = VehicleTuning.STOCK;
    private float contentHeight = SCROLL_HEIGHT - 8f;

    VehicleTuningModal(VehicleGarageScreen screen, ComponentContext context, DefView def,
                       InstView instance) {
        this.screen = screen;
        this.context = context;
        this.def = def;
        this.instance = instance;
        this.instanceId = instance == null ? "" : instance.instanceId();
        this.serverTuning = instance == null ? VehicleTuning.STOCK : instance.tuning();
        setDraft(serverTuning);
        this.content = new OreBox(context);
        this.scrollContent = new OreBox(context);
        this.scrollContent.style().position(LayoutStyle.Position.ABSOLUTE)
                .left(0f).top(0f).width(CONTENT_WIDTH).height(contentHeight);
        this.scrollPane = new OreScrollPane(context, scrollContent, ScrollBarPolicy.AUTO);
        GaragePlacement.place(scrollPane, 8f, SCROLL_TOP, 300f, SCROLL_HEIGHT);
        content.addChild(scrollPane);
        this.modal = new OreModal(context,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.tuning.title", "性能调教")),
                content, WIDTH, HEIGHT);
        modal.setCloseOnBackdropClick(true);
        modal.setOnClose(screen::onModalClosed);

        resetButton = new OreButton(context, ButtonVariant.SECONDARY, ControlSize.MD,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.tuning.reset", "恢复原厂")),
                this::restoreStock);
        importButton = new OreButton(context, ButtonVariant.SECONDARY, ControlSize.MD,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.tuning.import", "导入")),
                this::openImport);
        exportButton = new OreButton(context, ButtonVariant.SECONDARY, ControlSize.MD,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.tuning.export", "导出")),
                this::exportPreset);
        applyButton = new OreButton(context, ButtonVariant.PRIMARY, ControlSize.MD,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.tuning.apply", "应用")),
                this::applyTuning);
        placeActionButton(resetButton, 0);
        placeActionButton(importButton, 1);
        placeActionButton(exportButton, 2);
        placeActionButton(applyButton, 3);
        content.addChild(resetButton);
        content.addChild(importButton);
        content.addChild(exportButton);
        content.addChild(applyButton);
        rebuild();
    }

    OreModal modal() {
        return modal;
    }

    void open() {
        modal.setOpen(true);
        screen.overlayManager().push(modal, OverlayManager.Layer.MODAL);
    }

    void close() {
        modal.setOpen(false);
        screen.overlayManager().remove(modal);
    }

    /** Server snapshot refresh; never called by GUI {@code tick()}. */
    void update(GuiStatePayload state) {
        if (state == null) {
            return;
        }
        String previousDef = def == null ? "" : def.id();
        InstView nextInstance = instanceId.isBlank() ? null
                : GarageViewLogic.findInstance(state.instances(), instanceId);
        String targetDefId = nextInstance == null ? previousDef : nextInstance.defId();
        DefView nextDef = targetDefId.isBlank() ? null
                : GarageViewLogic.findDef(state.defs(), targetDefId);
        boolean structureChanged;
        if (def == null) {
            structureChanged = nextDef != null;
        } else {
            structureChanged = nextDef == null
                    || !nextDef.tuningBounds().equals(def.tuningBounds())
                    || !Objects.equals(nextDef.flightProfile(), def.flightProfile());
        }
        this.def = nextDef;
        this.instance = nextInstance;
        if (nextInstance != null && !Objects.equals(serverTuning, nextInstance.tuning())) {
            serverTuning = nextInstance.tuning();
            setDraft(serverTuning);
            structureChanged = true;
        }
        if (structureChanged) {
            rebuild();
        } else {
            syncAllSliders();
            updateButtons();
        }
    }

    private void rebuild() {
        for (OreWidget widget : new ArrayList<>(scrollContent.children())) {
            scrollContent.removeChild(widget);
        }
        rows.clear();
        if (def == null) {
            contentHeight = SCROLL_HEIGHT - 8f;
            applyScrollHeight();
            updateButtons();
            return;
        }
        float y = 2f;
        float[] mins;
        float[] maxes;
        if (isAir()) {
            y = addGroupHeader(airGroupKey(), airGroupFallback(), y);
            String[] keys = airLabelKeys();
            String[] fallbacks = airLabelFallbacks();
            mins = new float[] {def.tuningBounds().gearMin(), def.tuningBounds().driftMin(),
                    def.tuningBounds().brakeMin(), def.tuningBounds().suspensionMin(),
                    def.tuningBounds().steeringMin()};
            maxes = new float[] {def.tuningBounds().gearMax(), def.tuningBounds().driftMax(),
                    def.tuningBounds().brakeMax(), def.tuningBounds().suspensionMax(),
                    def.tuningBounds().steeringMax()};
            for (int axis = 0; axis < 5; axis++) {
                y = addAxisRow(axis, GarageTexts.tr(keys[axis], fallbacks[axis]),
                        mins[axis], maxes[axis], false, y);
            }
        } else {
            y = addGroupHeader("flymetothemcoo.gui.tuning.group.power", "动力与操控", y);
            String[] labels = {
                    GarageTexts.tr("flymetothemcoo.gui.tuning.axis.gear_ratio", "终传比倾向"),
                    GarageTexts.tr("flymetothemcoo.gui.tuning.axis.drift_balance", "漂移与抓地"),
                    GarageTexts.tr("flymetothemcoo.gui.tuning.axis.brake_bias", "刹车偏置"),
                    GarageTexts.tr("flymetothemcoo.gui.tuning.axis.suspension", "悬挂软硬"),
                    GarageTexts.tr("flymetothemcoo.gui.tuning.axis.steering_ratio", "转向响应")
            };
            mins = new float[] {def.tuningBounds().gearMin(), def.tuningBounds().driftMin(),
                    def.tuningBounds().brakeMin(), def.tuningBounds().suspensionMin(),
                    def.tuningBounds().steeringMin()};
            maxes = new float[] {def.tuningBounds().gearMax(), def.tuningBounds().driftMax(),
                    def.tuningBounds().brakeMax(), def.tuningBounds().suspensionMax(),
                    def.tuningBounds().steeringMax()};
            for (int axis = 0; axis < 5; axis++) {
                y = addAxisRow(axis, labels[axis], mins[axis], maxes[axis], false, y);
            }
            if (def.tuningBounds().hasDrivetrain()) {
                y += 6f;
                y = addGroupHeader("flymetothemcoo.gui.tuning.group.drivetrain", "驱动与差速器", y);
                boolean awd = "AWD".equals(def.tuningBounds().drivetrainType());
                y = addAxisRow(AXIS_DIFF_SPLIT,
                        GarageTexts.tr("flymetothemcoo.gui.tuning.axis.diff_split", "前轴扭矩分配"),
                        -1f, 1f, !awd, y);
                y = addAxisRow(AXIS_DIFF_ACCEL,
                        GarageTexts.tr("flymetothemcoo.gui.tuning.axis.diff_accel", "加速差速锁止"),
                        -1f, 1f, false, y);
                y = addAxisRow(AXIS_DIFF_COAST,
                        GarageTexts.tr("flymetothemcoo.gui.tuning.axis.diff_coast", "滑行差速锁止"),
                        -1f, 1f, false, y);
            }
        }
        contentHeight = Math.max(SCROLL_HEIGHT - 8f, y + 4f);
        applyScrollHeight();
        updateButtons();
    }

    private boolean isAir() {
        return def != null && "AIR".equals(def.type());
    }

    private String airProfile() {
        return def == null || def.flightProfile() == null
                ? "" : def.flightProfile().toUpperCase(Locale.ROOT);
    }

    private String airGroupKey() {
        return switch (airProfile()) {
            case VehicleDefinition.FLIGHT_PROFILE_SPACESHIP ->
                    "flymetothemcoo.gui.tuning.group.spaceship";
            case VehicleDefinition.FLIGHT_PROFILE_HELICOPTER,
                 VehicleDefinition.FLIGHT_PROFILE_ROTORCRAFT,
                 VehicleDefinition.FLIGHT_PROFILE_QUADCOPTER ->
                    "flymetothemcoo.gui.tuning.group.rotor";
            default -> "flymetothemcoo.gui.tuning.group.airframe";
        };
    }

    private String airGroupFallback() {
        return switch (airProfile()) {
            case VehicleDefinition.FLIGHT_PROFILE_SPACESHIP -> "飞船推进";
            case VehicleDefinition.FLIGHT_PROFILE_HELICOPTER,
                 VehicleDefinition.FLIGHT_PROFILE_ROTORCRAFT,
                 VehicleDefinition.FLIGHT_PROFILE_QUADCOPTER -> "旋翼与操纵";
            default -> "机体与气动";
        };
    }

    private String[] airLabelKeys() {
        return switch (airProfile()) {
            case VehicleDefinition.FLIGHT_PROFILE_SPACESHIP -> new String[] {
                    "flymetothemcoo.gui.tuning.spaceship.axis.speed",
                    "flymetothemcoo.gui.tuning.spaceship.axis.agility",
                    "flymetothemcoo.gui.tuning.spaceship.axis.brake_reverse",
                    "flymetothemcoo.gui.tuning.spaceship.axis.strafe_vertical",
                    "flymetothemcoo.gui.tuning.spaceship.axis.power"
            };
            case VehicleDefinition.FLIGHT_PROFILE_HELICOPTER,
                 VehicleDefinition.FLIGHT_PROFILE_ROTORCRAFT,
                 VehicleDefinition.FLIGHT_PROFILE_QUADCOPTER -> new String[] {
                    "flymetothemcoo.gui.tuning.rotor.axis.climb",
                    "flymetothemcoo.gui.tuning.rotor.axis.tilt",
                    "flymetothemcoo.gui.tuning.rotor.axis.strafe_brake",
                    "flymetothemcoo.gui.tuning.rotor.axis.yaw_damping",
                    "flymetothemcoo.gui.tuning.rotor.axis.power"
            };
            default -> new String[] {
                    "flymetothemcoo.gui.tuning.air.axis.cruise",
                    "flymetothemcoo.gui.tuning.air.axis.agility",
                    "flymetothemcoo.gui.tuning.air.axis.pitch_brake",
                    "flymetothemcoo.gui.tuning.air.axis.damping",
                    "flymetothemcoo.gui.tuning.air.axis.power"
            };
        };
    }

    private String[] airLabelFallbacks() {
        return switch (airProfile()) {
            case VehicleDefinition.FLIGHT_PROFILE_SPACESHIP -> new String[] {
                    "极速/加速倾向", "三轴敏捷", "制动与倒推", "横移与升降", "动力响应与油耗"
            };
            case VehicleDefinition.FLIGHT_PROFILE_HELICOPTER,
                 VehicleDefinition.FLIGHT_PROFILE_ROTORCRAFT,
                 VehicleDefinition.FLIGHT_PROFILE_QUADCOPTER -> new String[] {
                    "爬升/巡航倾向", "倾转敏捷度", "横移与制动", "偏航与阻尼", "动力响应与油耗"
            };
            default -> new String[] {
                    "巡航/起降倾向", "滚转/航向敏捷", "俯仰与刹车", "飞控阻尼", "动力响应与油耗"
            };
        };
    }

    private float addGroupHeader(String key, String fallback, float y) {
        OreLabel header = new OreLabel(context, new LiteralText(GarageTexts.tr(key, fallback)),
                TypeRole.LABEL, LabelOverflow.ELLIPSIS, Math.round(CONTENT_WIDTH));
        GaragePlacement.place(header, 0f, y, CONTENT_WIDTH, GROUP_HEADER_HEIGHT);
        scrollContent.addChild(header);
        return y + GROUP_HEADER_HEIGHT;
    }

    private float addAxisRow(int axis, String labelText, float min, float max, boolean forceLocked,
                             float y) {
        OreLabel label = new OreLabel(context, new LiteralText(labelText), TypeRole.BODY,
                LabelOverflow.ELLIPSIS, Math.round(LABEL_WIDTH));
        GaragePlacement.place(label, LABEL_LEFT, y + 2f, LABEL_WIDTH, 12f);
        scrollContent.addChild(label);

        boolean locked = forceLocked || min == max;
        OreSlider slider = new OreSlider(context, SliderMode.CONTINUOUS);
        slider.setValue(normalize(draft[axis], min, max));
        slider.setEnabled(!locked);
        slider.setOnChanged(next -> {
            draft[axis] = min + clamp01(next) * (max - min);
            refreshValue(axis);
        });
        GaragePlacement.place(slider, SLIDER_LEFT, y + 4f, SLIDER_WIDTH, 12f);
        scrollContent.addChild(slider);

        TuningValueLabel value = new TuningValueLabel(context);
        GaragePlacement.place(value, VALUE_LEFT, y + 2f, VALUE_WIDTH, 12f);
        scrollContent.addChild(value);

        AxisRow row = new AxisRow(axis, min, max, locked, value, slider);
        rows.add(row);
        refreshValue(axis);
        return y + ROW_HEIGHT;
    }

    private void refreshValue(int axis) {
        for (AxisRow row : rows) {
            if (row.axis() != axis) {
                continue;
            }
            float value = draft[axis];
            boolean changed = value != 0f;
            String text;
            if (row.axis() == AXIS_DIFF_SPLIT) {
                float stock = def == null ? 0f : def.tuningBounds().stockFrontTorqueRatio();
                float actual = clamp01(stock + value * DriveLayout.TUNE_FRONT_SHARE_STEP);
                text = row.locked() && def != null
                        && !"AWD".equals(def.tuningBounds().drivetrainType())
                        ? Math.round(stock * 100f) + "%"
                        : Math.round(actual * 100f) + "%";
            } else if (row.axis() == AXIS_DIFF_ACCEL) {
                float stock = def == null ? 0f : def.tuningBounds().stockLsdAccel();
                text = Math.round(clamp01(stock + value * DriveLayout.TUNE_LSD_STEP) * 100f) + "%";
            } else if (row.axis() == AXIS_DIFF_COAST) {
                float stock = def == null ? 0f : def.tuningBounds().stockLsdCoast();
                text = Math.round(clamp01(stock + value * DriveLayout.TUNE_LSD_STEP) * 100f) + "%";
            } else if (row.locked()) {
                text = GarageTexts.tr("flymetothemcoo.gui.tuning.locked", "锁定");
                changed = false;
            } else {
                text = value == 0f
                        ? GarageTexts.tr("flymetothemcoo.gui.tuning.stock", "原厂")
                        : String.format(Locale.ROOT, "%+.2f", value);
            }
            row.value().set(text, changed);
            return;
        }
    }

    private void syncAllSliders() {
        for (AxisRow row : rows) {
            float value = draft[row.axis()];
            if (!row.locked()) {
                row.slider().setValue(normalize(value, row.min(), row.max()));
            }
            refreshValue(row.axis());
        }
    }

    private void applyScrollHeight() {
        scrollContent.style().height(contentHeight);
        scrollContent.markDirty();
    }

    private void placeActionButton(OreButton button, int index) {
        GaragePlacement.button(button, 8f + index * ACTION_BUTTON_PITCH,
                ACTION_BUTTON_TOP, ACTION_BUTTON_WIDTH, ACTION_BUTTON_HEIGHT);
    }

    private void updateButtons() {
        boolean ready = def != null && instance != null;
        resetButton.setEnabled(ready);
        importButton.setEnabled(ready);
        exportButton.setEnabled(ready);
        applyButton.setEnabled(ready && def.tuningBounds().tunable());
        for (int index = 0; index < 4; index++) {
            OreButton button = switch (index) {
                case 0 -> resetButton;
                case 1 -> importButton;
                case 2 -> exportButton;
                default -> applyButton;
            };
            placeActionButton(button, index);
        }
    }

    private void restoreStock() {
        if (def == null) {
            return;
        }
        setDraft(VehicleTuning.STOCK);
        presetName = "";
        syncAllSliders();
    }

    private void openImport() {
        if (def == null || instance == null) {
            return;
        }
        VehicleTuningImportModal importModal = new VehicleTuningImportModal(screen, context, def,
                this::acceptImported);
        importModal.open();
    }

    void acceptImported(TuningCodec.TuningDocument document, String sourceLabel) {
        if (document == null) {
            return;
        }
        var clamped = GroundTuningViewMapper.apiBounds(def == null ? null : def.tuningBounds())
                .clamp(GroundTuningViewMapper.apiTuning(document.tuning()));
        var differential = isAir() ? GroundTuningViewMapper.differentialOffset(VehicleTuning.STOCK)
                : GroundTuningViewMapper.differentialOffset(document.tuning());
        VehicleTuning preview = GroundTuningViewMapper.coreTuning(clamped, differential,
                document.name());
        setDraft(preview);
        presetName = document.name();
        syncAllSliders();
        if (def != null && !document.vehicleId().isBlank()
                && !document.vehicleId().equals(def.id())) {
            screen.showFeedback(GarageTexts.tr("flymetothemcoo.gui.tuning.import_mismatch",
                    "调教属于 %s，已按当前车型范围预览", document.vehicleId()), true);
        } else {
            screen.showFeedback(GarageTexts.tr("flymetothemcoo.gui.tuning.imported",
                    "已导入调教：%s", sourceLabel), false);
        }
    }

    private void exportPreset() {
        if (def == null || instance == null) {
            return;
        }
        VehicleTuning tuning = draftTuning();
        String name = presetName.isBlank() ? def.name() : presetName;
        TuningCodec.TuningDocument document = new TuningCodec.TuningDocument(
                TuningCodec.FORMAT_VERSION, def.id(), name, tuning);
        try {
            String fileName = ClientTuningFileStore.exportTxt(
                    ClientTuningFileStore.defaultBaseDir(), document, name);
            context.clipboard().set(TuningCodec.exportShareCode(document));
            screen.showFeedback(GarageTexts.tr("flymetothemcoo.gui.tuning.exported",
                    "已导出 %s 并复制分享码", fileName), false);
        } catch (IOException | RuntimeException exception) {
            screen.showFeedback(GarageTexts.tr("flymetothemcoo.gui.tuning.export_failed",
                    "导出失败：%s", exception.getMessage() == null ? "" : exception.getMessage()),
                    true);
        }
    }

    private void applyTuning() {
        if (def == null || instance == null) {
            return;
        }
        if (screen.applyTuning(instance.instanceId(), draftTuning())) {
            screen.showFeedback(GarageTexts.tr("flymetothemcoo.gui.tuning.applying",
                    "正在提交调教…"), false);
        } else {
            screen.showFeedback(GarageTexts.tr("flymetothemcoo.gui.tuning.channel_unavailable",
                    "服务器未启用调教通道"), true);
        }
    }

    private VehicleTuning draftTuning() {
        return VehicleTuning.sanitize(draft[0], draft[1], draft[2], draft[3], draft[4],
                draft[AXIS_DIFF_SPLIT], draft[AXIS_DIFF_ACCEL], draft[AXIS_DIFF_COAST],
                presetName);
    }

    private void setDraft(VehicleTuning tuning) {
        VehicleTuning value = tuning == null ? VehicleTuning.STOCK : tuning;
        draft[0] = value.gearRatio();
        draft[1] = value.driftBalance();
        draft[2] = value.brakeBias();
        draft[3] = value.suspension();
        draft[4] = value.steeringRatio();
        draft[5] = value.diffSplit();
        draft[6] = value.diffAccel();
        draft[7] = value.diffCoast();
        presetName = value.presetName();
    }

    private static float normalize(float value, float min, float max) {
        if (max <= min) {
            return 0f;
        }
        return clamp01((value - min) / (max - min));
    }

    private static float clamp01(float value) {
        return Float.isFinite(value) ? Math.max(0f, Math.min(1f, value)) : 0f;
    }

    private record AxisRow(int axis, float min, float max, boolean locked,
                           TuningValueLabel value, OreSlider slider) {
    }

    /** Right-aligned live value; amber when the draft differs from stock. */
    private static final class TuningValueLabel extends GarageWidget {
        private String text = "";
        private boolean highlight;

        private TuningValueLabel(ComponentContext context) {
            super(context);
        }

        private void set(String text, boolean highlight) {
            this.text = text == null ? "" : text;
            this.highlight = highlight;
        }

        @Override
        public boolean contains(float x, float y) {
            return false;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            if (text.isEmpty()) {
                return;
            }
            float x = bounds().x();
            float y = bounds().y();
            float width = textWidth(text, TypeRole.CAPTION);
            text(ctx, text, x + bounds().width() - width, y + 1f, TypeRole.CAPTION,
                    highlight ? 0xFFE0A020 : TEXT_SECONDARY);
        }
    }
}
