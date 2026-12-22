package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.config.ClientTuningFileStore;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.GuiStatePayload;
import dev.flymetothemcoo.adapter262.tuning.GroundTuningViewMapper;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.gui.GarageViewLogic;
import dev.flymetothemcoo.core.gui.TuningDraftSyncLogic;
import dev.flymetothemcoo.core.net.VehicleViews.DefView;
import dev.flymetothemcoo.core.net.VehicleViews.InstView;
import dev.flymetothemcoo.core.physics.DriveLayout;
import dev.flymetothemcoo.core.physics.TuningCodec;
import dev.flymetothemcoo.core.physics.TuningReadouts;
import dev.flymetothemcoo.core.physics.VehicleTuning;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.ControlSize;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreBox;
import dev.hiore.components.OreButton;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreModal;
import dev.hiore.components.OreSlider;
import dev.hiore.components.OreWidget;
import dev.hiore.components.OverlayManager;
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
 * 320×224 L2 single-column scrolling tuning editor (Phase 7B Slice 2 / Phase 7C / FR-16).
 *
 * <p>Five handling axes plus the optional drivetrain group render as grouped title / newcomer
 * intro / indented label + {@link OreSlider} + live real-unit value rows inside a transparent
 * {@link GarageScrollViewport}; the four fixed actions stay in the bottom bar at y=180..200 so
 * they can never be clipped by the scrolling content. The client never mutates vehicle state:
 * {@code 应用} only sends the draft over the server-authoritative {@code v4/apply_ground_tuning}
 * channel.</p>
 */
final class VehicleTuningModal {
    static final float WIDTH = 320f;
    static final float HEIGHT = 224f;
    /** Transparent viewport: x=8, y=4, w=296, h=172; bottom 176 < fixed bar 180. */
    static final float SCROLL_LEFT = 8f;
    static final float SCROLL_TOP = 4f;
    static final float SCROLL_WIDTH = 296f;
    static final float SCROLL_HEIGHT = 172f;
    /** Scroll content width leaves the right 4px for the slim scrollbar. */
    static final float CONTENT_WIDTH = 292f;
    static final float ACTION_BUTTON_TOP = 180f;
    static final float ACTION_BUTTON_HEIGHT = 20f;
    static final float ROW_HEIGHT = 22f;
    static final float GROUP_TITLE_HEIGHT = 14f;
    static final float GROUP_INTRO_HEIGHT = 10f;
    static final float GROUP_GAP = 8f;
    static final float LABEL_LEFT = 6f;
    static final float LABEL_WIDTH = 74f;
    static final float SLIDER_LEFT = 84f;
    static final float SLIDER_WIDTH = 148f;
    static final float VALUE_LEFT = 234f;
    static final float VALUE_WIDTH = 56f;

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
    private final GarageScrollViewport viewport;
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
    private float contentHeight = SCROLL_HEIGHT;

    VehicleTuningModal(VehicleGarageScreen screen, ComponentContext context, DefView def,
                       InstView instance) {
        this.screen = screen;
        this.context = context;
        this.def = def;
        this.instance = instance;
        this.instanceId = instance == null ? "" : instance.instanceId();
        this.serverTuning = TuningDraftSyncLogic.initialDraft(instance);
        setDraft(serverTuning);
        this.content = new OreBox(context);
        this.viewport = new GarageScrollViewport(context);
        GaragePlacement.place(viewport, SCROLL_LEFT, SCROLL_TOP, SCROLL_WIDTH, SCROLL_HEIGHT);
        content.addChild(viewport);
        this.modal = new OreModal(context,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.tuning.title", "高级调校")),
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
                    || !Objects.equals(nextDef.flightProfile(), def.flightProfile())
                    || !Objects.equals(nextDef.stockValues(), def.stockValues());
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
        viewport.clearEntries();
        rows.clear();
        if (def == null) {
            contentHeight = SCROLL_HEIGHT;
            viewport.setContentHeight(contentHeight);
            updateButtons();
            return;
        }
        float y = 4f;
        if (isAir()) {
            y = buildAirGroups(y);
        } else {
            y = buildGroundGroups(y);
        }
        contentHeight = Math.max(SCROLL_HEIGHT, y + 4f);
        viewport.setContentHeight(contentHeight);
        updateButtons();
    }

    private float buildGroundGroups(float y) {
        float[] mins = new float[] {def.tuningBounds().gearMin(), def.tuningBounds().driftMin(),
                def.tuningBounds().brakeMin(), def.tuningBounds().suspensionMin(),
                def.tuningBounds().steeringMin()};
        float[] maxes = new float[] {def.tuningBounds().gearMax(), def.tuningBounds().driftMax(),
                def.tuningBounds().brakeMax(), def.tuningBounds().suspensionMax(),
                def.tuningBounds().steeringMax()};
        y = addGroup("flymetothemcoo.gui.tuning.group.gearing", "传动与速度",
                "flymetothemcoo.gui.tuning.group.gearing.desc", "决定起步有多猛、极速有多高。", y);
        y = addAxisRow(0, axisLabel("gear_ratio", "终传比"), mins[0], maxes[0], false, y);
        y += GROUP_GAP;
        y = addGroup("flymetothemcoo.gui.tuning.group.tires", "轮胎与漂移",
                "flymetothemcoo.gui.tuning.group.tires.desc", "决定抓地力与漂移手感的平衡。", y);
        y = addAxisRow(1, axisLabel("drift_balance", "漂移平衡"), mins[1], maxes[1], false, y);
        y += GROUP_GAP;
        y = addGroup("flymetothemcoo.gui.tuning.group.brakes", "刹车系统",
                "flymetothemcoo.gui.tuning.group.brakes.desc", "决定刹车力度与前后轮分配。", y);
        y = addAxisRow(2, axisLabel("brake_bias", "刹车偏置"), mins[2], maxes[2], false, y);
        y += GROUP_GAP;
        y = addGroup("flymetothemcoo.gui.tuning.group.suspension", "悬挂与转向",
                "flymetothemcoo.gui.tuning.group.suspension.desc", "影响过坎舒适性与转向手感。", y);
        y = addAxisRow(3, axisLabel("suspension", "悬挂硬度"), mins[3], maxes[3], false, y);
        y = addAxisRow(4, axisLabel("steering_ratio", "转向响应"), mins[4], maxes[4], false, y);
        if (def.tuningBounds().hasDrivetrain()) {
            y += GROUP_GAP;
            y = addGroup("flymetothemcoo.gui.tuning.group.drivetrain", "驱动与差速器",
                    "flymetothemcoo.gui.tuning.group.drivetrain.desc",
                    "决定动力如何分到车轮、出弯是否打滑。", y);
            boolean awd = "AWD".equals(def.tuningBounds().drivetrainType());
            y = addAxisRow(AXIS_DIFF_SPLIT, axisLabel("diff_split", "前轴分配"),
                    -1f, 1f, !awd, y);
            y = addAxisRow(AXIS_DIFF_ACCEL, axisLabel("diff_accel", "加速锁止"),
                    -1f, 1f, false, y);
            y = addAxisRow(AXIS_DIFF_COAST, axisLabel("diff_coast", "滑行锁止"),
                    -1f, 1f, false, y);
        }
        return y;
    }

    private float buildAirGroups(float y) {
        float[] mins = new float[] {def.tuningBounds().gearMin(), def.tuningBounds().driftMin(),
                def.tuningBounds().brakeMin(), def.tuningBounds().suspensionMin(),
                def.tuningBounds().steeringMin()};
        float[] maxes = new float[] {def.tuningBounds().gearMax(), def.tuningBounds().driftMax(),
                def.tuningBounds().brakeMax(), def.tuningBounds().suspensionMax(),
                def.tuningBounds().steeringMax()};
        String[] keys = airLabelKeys();
        String[] fallbacks = airLabelFallbacks();
        String profile = airProfile();
        String prefix;
        String[][] titles;
        if (VehicleDefinition.FLIGHT_PROFILE_SPACESHIP.equals(profile)) {
            prefix = "flymetothemcoo.gui.tuning.spaceship";
            titles = new String[][] {
                    {"flymetothemcoo.gui.tuning.group.spaceship.speed", "推进与巡航",
                            "flymetothemcoo.gui.tuning.group.spaceship.speed.desc",
                            "决定极速与加速的取舍。"},
                    {"flymetothemcoo.gui.tuning.group.spaceship.attitude", "姿态与制动",
                            "flymetothemcoo.gui.tuning.group.spaceship.attitude.desc",
                            "决定三轴转向与制动权限。"},
                    {"flymetothemcoo.gui.tuning.group.spaceship.vertical", "升降与阻尼",
                            "flymetothemcoo.gui.tuning.group.spaceship.vertical.desc",
                            "决定垂直机动与姿态回稳。"},
                    {"flymetothemcoo.gui.tuning.group.spaceship.power", "动力与油耗",
                            "flymetothemcoo.gui.tuning.group.spaceship.power.desc",
                            "油门响应与油耗的取舍。"}
            };
        } else if (isRotorProfile(profile)) {
            prefix = "flymetothemcoo.gui.tuning.rotor";
            titles = new String[][] {
                    {"flymetothemcoo.gui.tuning.group.rotor.lift", "升力与巡航",
                            "flymetothemcoo.gui.tuning.group.rotor.lift.desc",
                            "决定爬升与前进速度的取舍。"},
                    {"flymetothemcoo.gui.tuning.group.rotor.attitude", "姿态与制动",
                            "flymetothemcoo.gui.tuning.group.rotor.attitude.desc",
                            "决定倾转、横移与制动的灵敏度。"},
                    {"flymetothemcoo.gui.tuning.group.rotor.damping", "偏航与阻尼",
                            "flymetothemcoo.gui.tuning.group.rotor.damping.desc",
                            "控制偏航回正的快慢。"},
                    {"flymetothemcoo.gui.tuning.group.rotor.power", "动力与油耗",
                            "flymetothemcoo.gui.tuning.group.rotor.power.desc",
                            "油门响应与油耗的取舍。"}
            };
        } else {
            prefix = "flymetothemcoo.gui.tuning.air";
            titles = new String[][] {
                    {"flymetothemcoo.gui.tuning.group.air.cruise", "气动与巡航",
                            "flymetothemcoo.gui.tuning.group.air.cruise.desc",
                            "决定巡航速度与起降表现的取舍。"},
                    {"flymetothemcoo.gui.tuning.group.air.attitude", "飞控姿态",
                            "flymetothemcoo.gui.tuning.group.air.attitude.desc",
                            "决定滚转、俯仰与制动的响应。"},
                    {"flymetothemcoo.gui.tuning.group.air.damping", "稳定与阻尼",
                            "flymetothemcoo.gui.tuning.group.air.damping.desc",
                            "控制姿态回稳的快慢。"},
                    {"flymetothemcoo.gui.tuning.group.air.power", "动力与油耗",
                            "flymetothemcoo.gui.tuning.group.air.power.desc",
                            "油门响应与油耗的取舍。"}
            };
        }
        y = addGroup(titles[0][0], titles[0][1], titles[0][2], titles[0][3], y);
        y = addAxisRow(0, GarageTexts.tr(keys[0], fallbacks[0]), mins[0], maxes[0], false, y);
        y += GROUP_GAP;
        y = addGroup(titles[1][0], titles[1][1], titles[1][2], titles[1][3], y);
        y = addAxisRow(1, GarageTexts.tr(keys[1], fallbacks[1]), mins[1], maxes[1], false, y);
        y = addAxisRow(2, GarageTexts.tr(keys[2], fallbacks[2]), mins[2], maxes[2], false, y);
        y += GROUP_GAP;
        y = addGroup(titles[2][0], titles[2][1], titles[2][2], titles[2][3], y);
        y = addAxisRow(3, GarageTexts.tr(keys[3], fallbacks[3]), mins[3], maxes[3], false, y);
        y += GROUP_GAP;
        y = addGroup(titles[3][0], titles[3][1], titles[3][2], titles[3][3], y);
        y = addAxisRow(4, GarageTexts.tr(keys[4], fallbacks[4]), mins[4], maxes[4], false, y);
        return y;
    }

    private boolean isAir() {
        return def != null && "AIR".equals(def.type());
    }

    private static boolean isRotorProfile(String profile) {
        return VehicleDefinition.FLIGHT_PROFILE_HELICOPTER.equals(profile)
                || VehicleDefinition.FLIGHT_PROFILE_ROTORCRAFT.equals(profile)
                || VehicleDefinition.FLIGHT_PROFILE_QUADCOPTER.equals(profile);
    }

    private String airProfile() {
        return def == null || def.flightProfile() == null
                ? "" : def.flightProfile().toUpperCase(Locale.ROOT);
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
                    "极速", "三轴敏捷", "制动", "升降", "油门"
            };
            case VehicleDefinition.FLIGHT_PROFILE_HELICOPTER,
                 VehicleDefinition.FLIGHT_PROFILE_ROTORCRAFT,
                 VehicleDefinition.FLIGHT_PROFILE_QUADCOPTER -> new String[] {
                    "爬升", "倾转", "横移", "偏航", "油门"
            };
            default -> new String[] {
                    "巡航", "滚转", "俯仰", "阻尼", "油门"
            };
        };
    }

    private static String axisLabel(String key, String fallback) {
        return GarageTexts.tr("flymetothemcoo.gui.tuning.axis." + key, fallback);
    }

    private float addGroup(String titleKey, String titleFallback, String introKey,
                           String introFallback, float y) {
        OreLabel title = new OreLabel(context, new LiteralText(
                GarageTexts.tr(titleKey, titleFallback)), TypeRole.LABEL,
                LabelOverflow.ELLIPSIS, Math.round(CONTENT_WIDTH));
        viewport.addEntry(title, 0f, y, CONTENT_WIDTH, GROUP_TITLE_HEIGHT);
        OreLabel intro = new OreLabel(context, new LiteralText(
                GarageTexts.tr(introKey, introFallback)), TypeRole.CAPTION,
                LabelOverflow.ELLIPSIS, Math.round(CONTENT_WIDTH));
        viewport.addEntry(intro, 0f, y + GROUP_TITLE_HEIGHT, CONTENT_WIDTH, GROUP_INTRO_HEIGHT);
        return y + GROUP_TITLE_HEIGHT + GROUP_INTRO_HEIGHT;
    }

    private float addAxisRow(int axis, String labelText, float min, float max, boolean forceLocked,
                             float y) {
        OreLabel label = new OreLabel(context, new LiteralText(labelText), TypeRole.BODY,
                LabelOverflow.ELLIPSIS, Math.round(LABEL_WIDTH));
        viewport.addEntry(label, LABEL_LEFT, y + 4f, LABEL_WIDTH, 12f);

        boolean locked = forceLocked || min == max;
        OreSlider slider = new OreSlider(context, SliderMode.CONTINUOUS);
        slider.setValue(normalize(draft[axis], min, max));
        slider.setEnabled(!locked);
        slider.setOnChanged(next -> {
            draft[axis] = min + clamp01(next) * (max - min);
            refreshValue(axis);
        });
        viewport.addEntry(slider, SLIDER_LEFT, y + 5f, SLIDER_WIDTH, 12f);

        TuningValueLabel value = new TuningValueLabel(context);
        viewport.addEntry(value, VALUE_LEFT, y + 4f, VALUE_WIDTH, 12f);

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
            String text = axisValueText(def, axis, draft[axis], row.locked());
            boolean changed = !row.locked() && draft[axis] != 0f;
            row.value().set(text, changed);
            return;
        }
    }

    /**
     * Real-unit readout for one axis; also the unit-test seam that proves the default readout is
     * a physical value rather than the old "原厂" placeholder.
     */
    static String axisValueText(DefView def, int axis, float value, boolean locked) {
        if (axis == AXIS_DIFF_SPLIT) {
            float stock = def == null ? 0f : def.tuningBounds().stockFrontTorqueRatio();
            float actual = clamp01(stock + value * DriveLayout.TUNE_FRONT_SHARE_STEP);
            if (locked && def != null
                    && !"AWD".equals(def.tuningBounds().drivetrainType())) {
                return Math.round(stock * 100f) + "%";
            }
            return Math.round(actual * 100f) + "%";
        }
        if (axis == AXIS_DIFF_ACCEL) {
            float stock = def == null ? 0f : def.tuningBounds().stockLsdAccel();
            return Math.round(clamp01(stock + value * DriveLayout.TUNE_LSD_STEP) * 100f) + "%";
        }
        if (axis == AXIS_DIFF_COAST) {
            float stock = def == null ? 0f : def.tuningBounds().stockLsdCoast();
            return Math.round(clamp01(stock + value * DriveLayout.TUNE_LSD_STEP) * 100f) + "%";
        }
        if (locked) {
            return GarageTexts.tr("flymetothemcoo.gui.tuning.locked", "锁定");
        }
        if (def == null || def.stockValues().isEmpty()) {
            return String.format(Locale.ROOT, "%+.2f", value);
        }
        if ("AIR".equals(def.type())) {
            return TuningReadouts.airAxis(def.flightProfile(), def.stockValues(), axis, value);
        }
        return TuningReadouts.groundAxis(def.stockValues(), axis, value);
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

    private void placeActionButton(OreButton button, int index) {
        GaragePlacement.button(button, 8f + index * ACTION_BUTTON_PITCH,
                ACTION_BUTTON_TOP, ACTION_BUTTON_WIDTH, ACTION_BUTTON_HEIGHT);
    }

    /** Right edge of action button {@code index}, used by the layout contract test. */
    static float actionButtonRight(int index) {
        return 8f + index * ACTION_BUTTON_PITCH + ACTION_BUTTON_WIDTH;
    }

    private void updateButtons() {
        boolean ready = def != null && instance != null;
        resetButton.setEnabled(ready);
        importButton.setEnabled(ready);
        exportButton.setEnabled(ready);
        applyButton.setEnabled(ready
                && (def.tuningBounds().tunable() || def.tuningBounds().hasDrivetrain()));
        placeActionButton(resetButton, 0);
        placeActionButton(importButton, 1);
        placeActionButton(exportButton, 2);
        placeActionButton(applyButton, 3);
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
