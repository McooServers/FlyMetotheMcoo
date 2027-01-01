package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.config.ClientPresetSlotStore;
import dev.flymetothemcoo.adapter262.client.gui.vue.TuningWorkshopShellAotScene;
import dev.flymetothemcoo.adapter262.client.config.ClientPresetSlotStore.TuningSlot;
import dev.flymetothemcoo.adapter262.client.config.ClientTuningFileStore;
import dev.flymetothemcoo.adapter262.client.net.ClientPackLangOverlay;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.GuiStatePayload;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.gui.GarageViewLogic;
import dev.flymetothemcoo.core.gui.TuningDraftSyncLogic;
import dev.flymetothemcoo.core.net.VehicleViews.DefView;
import dev.flymetothemcoo.core.net.VehicleViews.InstView;
import dev.flymetothemcoo.core.net.VehicleViews.TuningStockView;
import dev.flymetothemcoo.core.physics.AirAdvancedAxes;
import dev.flymetothemcoo.core.physics.AirPhysicsSolver;
import dev.flymetothemcoo.core.physics.DriveLayout;
import dev.flymetothemcoo.core.physics.GroundTuningAxes;
import dev.flymetothemcoo.core.physics.OfficialTuningPresets;
import dev.flymetothemcoo.core.physics.OfficialTuningPresets.TuningPreset;
import dev.flymetothemcoo.core.physics.TuningCodec;
import dev.flymetothemcoo.core.physics.TuningReadouts;
import dev.flymetothemcoo.core.physics.TuningTelemetrySimulator;
import dev.flymetothemcoo.core.physics.VehicleTuning;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.ControlSize;
import dev.hiore.components.InputValidation;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreBox;
import dev.hiore.components.OreButton;
import dev.hiore.components.OreModal;
import dev.hiore.components.OreSlider;
import dev.hiore.components.OreTextField;
import dev.hiore.components.OreWidget;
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
import net.minecraft.client.Minecraft;

/**
 * Standalone 680x380 professional tuning workshop modal.
 *
 * <p>Left column hosts categorized groups with concise beginner descriptions and long sliders
 * displaying real unit-bearing physical values inside a transparent native-scissor viewport
 * (no {@code OreScrollPane} black surface or nested clip defect). Right column renders live
 * simulated metrics, a handling balance bar, three switchable dual-series vector charts and a
 * top-down four-wheel chassis diagram via {@link TuningTelemetryPanel}.</p>
 */
final class VehicleTuningModal {
    static final float WIDTH = 680f;
    static final float HEIGHT = 390f;
    static final float CONTENT_HEIGHT = HEIGHT - StudioModalFrame.HEADER_HEIGHT;

    static final float LEFT_X = 10f;
    static final float LEFT_WIDTH = 342f;
    static final float CATEGORY_TOP = 6f;
    static final float CATEGORY_HEIGHT = 20f;
    static final float SCROLL_TOP = 30f;
    static final float SCROLL_HEIGHT = 288f;
    static final float CONTENT_WIDTH = 334f;

    static final float DIVIDER_X = 358f;
    static final float RIGHT_X = 366f;
    static final float RIGHT_TOP = 6f;
    static final float RIGHT_WIDTH = TuningTelemetryPanel.WIDTH;
    static final float RIGHT_HEIGHT = TuningTelemetryPanel.HEIGHT;

    static final float FOOTER_LINE_Y = 324f;
    static final float ACTION_BUTTON_TOP = 332f;
    static final float ACTION_BUTTON_HEIGHT = 20f;

    static final float GROUP_HEADER_HEIGHT = 32f;
    static final float ROW_HEIGHT = 22f;
    static final float LABEL_LEFT = 6f;
    static final float LABEL_WIDTH = 78f;
    static final float SLIDER_LEFT = 88f;
    static final float SLIDER_WIDTH = 180f;
    static final float VALUE_LEFT = 272f;
    static final float VALUE_WIDTH = 60f;

    static final int CATEGORY_PRESETS = 4;

    private static final int BASE_AXIS_COUNT = 8;
    private static final int TOTAL_AXIS_COUNT = BASE_AXIS_COUNT + GroundTuningAxes.AXIS_COUNT;
    private static final int AXIS_DIFF_SPLIT = 5;
    private static final int AXIS_DIFF_ACCEL = 6;
    private static final int AXIS_DIFF_COAST = 7;

    // Advanced ground axes mapped into draft[8..28] in GroundTuningAxes order.
    private static final int ADV_TIRE_PRESSURE_F = BASE_AXIS_COUNT + 0;
    private static final int ADV_TIRE_PRESSURE_R = BASE_AXIS_COUNT + 1;
    private static final int ADV_LOW_END_TORQUE = BASE_AXIS_COUNT + 2;
    private static final int ADV_CAMBER_F = BASE_AXIS_COUNT + 3;
    private static final int ADV_CAMBER_R = BASE_AXIS_COUNT + 4;
    private static final int ADV_TOE_F = BASE_AXIS_COUNT + 5;
    private static final int ADV_TOE_R = BASE_AXIS_COUNT + 6;
    private static final int ADV_ARB_F = BASE_AXIS_COUNT + 7;
    private static final int ADV_ARB_R = BASE_AXIS_COUNT + 8;
    private static final int ADV_SPRING_F = BASE_AXIS_COUNT + 9;
    private static final int ADV_SPRING_R = BASE_AXIS_COUNT + 10;
    private static final int ADV_BUMP_F = BASE_AXIS_COUNT + 11;
    private static final int ADV_BUMP_R = BASE_AXIS_COUNT + 12;
    private static final int ADV_REBOUND_F = BASE_AXIS_COUNT + 13;
    private static final int ADV_REBOUND_R = BASE_AXIS_COUNT + 14;
    private static final int ADV_RIDE_HEIGHT = BASE_AXIS_COUNT + 15;
    private static final int ADV_DOWNFORCE_F = BASE_AXIS_COUNT + 16;
    private static final int ADV_DOWNFORCE_R = BASE_AXIS_COUNT + 17;
    private static final int ADV_BRAKE_FRONT_BIAS = BASE_AXIS_COUNT + 18;
    private static final int ADV_BRAKE_PRESSURE = BASE_AXIS_COUNT + 19;
    private static final int ADV_LSD_PRELOAD = BASE_AXIS_COUNT + 20;

    // Fixed-wing advanced axes mapped into draft[8..19] in AirAdvancedAxes order.
    private static final int ADV_AIR_CAMBER = BASE_AXIS_COUNT + 0;
    private static final int ADV_AIR_ASPECT = BASE_AXIS_COUNT + 1;
    private static final int ADV_AIR_KNIFE_EDGE = BASE_AXIS_COUNT + 2;
    private static final int ADV_AIR_CORNER_SPEED = BASE_AXIS_COUNT + 3;
    private static final int ADV_AIR_HIGH_SPEED = BASE_AXIS_COUNT + 4;
    private static final int ADV_AIR_ROLL_RESP = BASE_AXIS_COUNT + 5;
    private static final int ADV_AIR_PITCH_RESP = BASE_AXIS_COUNT + 6;
    private static final int ADV_AIR_YAW_RESP = BASE_AXIS_COUNT + 7;
    private static final int ADV_AIR_AUTO_LEVEL = BASE_AXIS_COUNT + 8;
    private static final int ADV_AIR_COORD_TURN = BASE_AXIS_COUNT + 9;
    private static final int ADV_AIR_AUTO_TRIM = BASE_AXIS_COUNT + 10;
    private static final int ADV_AIR_AOA_CUSHION = BASE_AXIS_COUNT + 11;

    private static final float ACTION_LEFT_W = 76f;
    private static final float ACTION_LEFT_GAP = 6f;
    private static final float APPLY_BUTTON_W = 84f;
    private static final float APPLY_BUTTON_X = WIDTH - 10f - APPLY_BUTTON_W;

    private final VehicleGarageScreen screen;
    private final ComponentContext context;
    private final OreModal modal;
    private final OreBox content;
    private final WorkshopChrome chrome;
    private final CategoryStrip categoryStrip;
    private final GarageScrollViewport viewport;
    private final OreBox presetPane;
    private final List<OreWidget> presetChildren = new ArrayList<>();
    private final TuningTelemetryPanel telemetryPanel;
    private final OreButton resetButton;
    private final OreButton importButton;
    private final OreButton exportButton;
    private final OreButton applyButton;
    private final String instanceId;

    private final float[] draft = new float[TOTAL_AXIS_COUNT];
    private final List<AxisRow> rows = new ArrayList<>();

    private DefView def;
    private InstView instance;
    private String presetName = "";
    private VehicleTuning serverTuning = VehicleTuning.STOCK;
    private int activeCategory;
    private boolean viewportMounted = true;
    private OreTextField presetNameField;
    private OreBox leftColumn;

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
        this.chrome = new WorkshopChrome(context);
        GaragePlacement.place(chrome, 0f, 0f, WIDTH, CONTENT_HEIGHT);
        content.addChild(chrome);

        this.leftColumn = new OreBox(context);
        leftColumn.style().width(LEFT_WIDTH).height(RIGHT_HEIGHT).flexShrink(0f);

        this.categoryStrip = new CategoryStrip(context, this::selectCategory);
        GaragePlacement.place(categoryStrip, 0f, 0f, LEFT_WIDTH, CATEGORY_HEIGHT);
        leftColumn.addChild(categoryStrip);

        this.viewport = new GarageScrollViewport(context);
        GaragePlacement.place(viewport, 0f, SCROLL_TOP - CATEGORY_TOP, LEFT_WIDTH, SCROLL_HEIGHT);
        leftColumn.addChild(viewport);

        this.presetPane = new OreBox(context);
        GaragePlacement.place(presetPane, 0f, SCROLL_TOP - CATEGORY_TOP, LEFT_WIDTH, SCROLL_HEIGHT);

        this.telemetryPanel = new TuningTelemetryPanel(context);
        this.telemetryPanel.style().width(RIGHT_WIDTH).height(RIGHT_HEIGHT).flexShrink(0f);

        OreBox footerBar = new OreBox(context);
        footerBar.style().width(WIDTH - 16f).height(ACTION_BUTTON_HEIGHT + 4f).flexShrink(0f);

        resetButton = new OreButton(context, ButtonVariant.SECONDARY, ControlSize.MD,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.tuning.reset", "恢复原厂")),
                this::restoreStock);
        importButton = new OreButton(context, ButtonVariant.SECONDARY, ControlSize.MD,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.tuning.import", "导入配置")),
                this::openImport);
        exportButton = new OreButton(context, ButtonVariant.SECONDARY, ControlSize.MD,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.tuning.export", "导出分享")),
                this::exportPreset);
        applyButton = new OreButton(context, ButtonVariant.PRIMARY, ControlSize.MD,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.tuning.apply", "应用保存")),
                this::applyTuning);
        TuningWorkshopShellAotScene shell = new TuningWorkshopShellAotScene(
                () -> buildModalTitle(def))
                .slot("left-column", ctx -> leftColumn)
                .slot("right-panel", ctx -> telemetryPanel)
                .slot("footer-bar", ctx -> footerBar);
        VuePageBridge.Mounted shellMounted = VuePageBridge.mount(shell.scene(), context,
                WIDTH, CONTENT_HEIGHT, new dev.hiore.core.geom.Insets(0f, 0f, 0f, 0f), 0f);
        GaragePlacement.place(shellMounted.root(), 0f, 0f, WIDTH, CONTENT_HEIGHT);
        content.addChild(shellMounted.root());
        shell.sync(shellMounted.tree());

        placeActionButtons();
        content.addChild(resetButton);
        content.addChild(importButton);
        content.addChild(exportButton);
        content.addChild(applyButton);

        String title = buildModalTitle(def);
        StudioModalFrame frame = new StudioModalFrame(context, title, content,
                WIDTH, HEIGHT, this::close);
        this.modal = new OreModal(context, new LiteralText(title), frame, WIDTH, HEIGHT);
        modal.setShowHeader(false);
        modal.setCloseOnBackdropClick(true);
        modal.setOnClose(screen::onModalClosed);

        rebuild();
        refreshTelemetry();
    }

    private static String buildModalTitle(DefView def) {
        String base = GarageTexts.tr("flymetothemcoo.gui.tuning.workshop_title", "高级改装工坊");
        if (def == null) {
            return base;
        }
        String name = ClientPackLangOverlay.resolve(def.nameKey(), def.name());
        return name == null || name.isBlank() ? base : base + " · " + name;
    }

    OreModal modal() {
        return modal;
    }

    void open() {
        screen.openModal(modal);
    }

    void close() {
        if (presetNameField != null) {
            presetNameField.setFocused(false);
        }
        screen.closeModal(modal);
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
        boolean structureChanged = def == null
                ? nextDef != null
                : nextDef == null
                || !nextDef.tuningBounds().equals(def.tuningBounds())
                || !nextDef.stockValues().equals(def.stockValues())
                || !Objects.equals(nextDef.flightProfile(), def.flightProfile());
        this.def = nextDef;
        this.instance = nextInstance;
        VehicleTuning nextServer = TuningDraftSyncLogic.initialDraft(nextInstance);
        if (nextInstance != null && !Objects.equals(serverTuning, nextServer)) {
            serverTuning = nextServer;
            setDraft(serverTuning);
            structureChanged = true;
        }
        if (structureChanged) {
            rebuild();
        } else {
            syncAllSliders();
            updateButtons();
        }
        refreshTelemetry();
    }

    private void selectCategory(int index) {
        int clamped = Math.max(0, Math.min(CATEGORY_PRESETS, index));
        if (clamped == activeCategory) {
            return;
        }
        activeCategory = clamped;
        viewport.resetScroll();
        rebuild();
    }

    private void setLeftPaneMode(boolean showPresets) {
        if (showPresets && viewportMounted) {
            leftColumn.removeChild(viewport);
            leftColumn.addChild(presetPane);
            viewportMounted = false;
        } else if (!showPresets && !viewportMounted) {
            leftColumn.removeChild(presetPane);
            leftColumn.addChild(viewport);
            viewportMounted = true;
        }
    }

    private void rebuild() {
        viewport.clearEntries();
        rows.clear();
        clearPresetChildren();
        CategoryStrip.TabMode tabMode = !isAir()
                ? CategoryStrip.TabMode.GROUND
                : (isFixedWing() ? CategoryStrip.TabMode.FIXED_WING : CategoryStrip.TabMode.SIMPLE_AIR);
        if (tabMode == CategoryStrip.TabMode.FIXED_WING
                && activeCategory >= 3 && activeCategory != CATEGORY_PRESETS) {
            activeCategory = 0;
        } else if (tabMode == CategoryStrip.TabMode.SIMPLE_AIR
                && activeCategory != 0 && activeCategory != CATEGORY_PRESETS) {
            activeCategory = 0;
        }
        categoryStrip.setState(tabMode, activeCategory, airSubtitle());
        if (def == null) {
            setLeftPaneMode(false);
            viewport.setContentHeight(SCROLL_HEIGHT);
            updateButtons();
            return;
        }
        if (activeCategory == CATEGORY_PRESETS) {
            setLeftPaneMode(true);
            buildPresetPane();
            updateButtons();
            updateDirtyStatus();
            return;
        }
        setLeftPaneMode(false);
        float y = 2f;
        if (isAir()) {
            y = isFixedWing() ? buildFixedWingCategory(y) : buildAirGroups(y);
        } else {
            y = buildGroundCategory(y);
        }
        viewport.setContentHeight(Math.max(SCROLL_HEIGHT, y + 6f));
        updateButtons();
        updateDirtyStatus();
    }

    private void clearPresetChildren() {
        if (presetNameField != null) {
            presetNameField.setFocused(false);
        }
        for (OreWidget child : presetChildren) {
            presetPane.removeChild(child);
        }
        presetChildren.clear();
        presetNameField = null;
    }

    private void addPresetChild(OreWidget widget) {
        presetChildren.add(widget);
        presetPane.addChild(widget);
    }

    private void buildPresetPane() {
        VehicleType type = isAir() ? VehicleType.AIR : VehicleType.GROUND;
        boolean packPresets = def != null && !def.packTuningPresets().isEmpty();
        List<TuningPreset> official = packPresets
                ? def.packTuningPresets()
                : OfficialTuningPresets.forVehicle(type, def == null ? "" : def.flightProfile());
        VehicleTuning currentDraft = draftTuning();

        WorkshopPresetWidgets.SectionHeader officialHeader = new WorkshopPresetWidgets.SectionHeader(
                context,
                packPresets
                        ? GarageTexts.tr("flymetothemcoo.gui.preset.pack_title", "载具包专属预设")
                        : GarageTexts.tr("flymetothemcoo.gui.preset.official_title", "官方推荐预设"),
                packPresets
                        ? GarageTexts.tr("flymetothemcoo.gui.preset.badge_pack", "载具包")
                        : GarageTexts.tr("flymetothemcoo.gui.preset.badge_official", "预设"),
                "",
                packPresets ? 0xFF38BDF8 : 0xFF4ADE80);
        GaragePlacement.place(officialHeader, 0f, WorkshopPresetWidgets.OFFICIAL_HEADER_Y,
                LEFT_WIDTH, WorkshopPresetWidgets.OFFICIAL_HEADER_H);
        addPresetChild(officialHeader);

        List<WorkshopPresetWidgets.PresetCardItem> cardItems = new ArrayList<>(official.size());
        for (TuningPreset preset : official) {
            VehicleTuning clamped = clampPreviewToDef(preset.tuning());
            String title = resolvePresetText(preset.nameKey(), preset.fallbackName());
            String desc = resolvePresetText(preset.descKey(), preset.fallbackDesc());
            cardItems.add(new WorkshopPresetWidgets.PresetCardItem(
                    preset.id(), title, desc, sameTuningAxes(clamped, currentDraft), null));
        }
        WorkshopPresetWidgets.OfficialPresetGrid grid = new WorkshopPresetWidgets.OfficialPresetGrid(
                context, cardItems, idx -> {
                    if (idx >= 0 && idx < official.size()) {
                        TuningPreset chosen = official.get(idx);
                        VehicleTuning clamped = clampPreviewToDef(chosen.tuning());
                        setDraft(clamped);
                        presetName = resolvePresetText(chosen.nameKey(), chosen.fallbackName());
                        refreshTelemetry();
                        rebuild();
                    }
                }, packPresets ? 0xFF38BDF8 : 0xFF4ADE80);
        GaragePlacement.place(grid, 0f, WorkshopPresetWidgets.OFFICIAL_GRID_Y,
                LEFT_WIDTH, WorkshopPresetWidgets.OFFICIAL_GRID_H);
        addPresetChild(grid);

        WorkshopPresetWidgets.SectionHeader customHeader = new WorkshopPresetWidgets.SectionHeader(
                context,
                GarageTexts.tr("flymetothemcoo.gui.preset.custom_title", "我的自定义槽位"),
                "",
                GarageTexts.tr("flymetothemcoo.gui.preset.custom_hint", "本地保存，可跨存档生效"),
                0xFF38BDF8);
        GaragePlacement.place(customHeader, 0f, WorkshopPresetWidgets.CUSTOM_HEADER_Y,
                LEFT_WIDTH, WorkshopPresetWidgets.CUSTOM_HEADER_H);
        addPresetChild(customHeader);

        WorkshopPresetWidgets.NameRowBackdrop nameRow = new WorkshopPresetWidgets.NameRowBackdrop(
                context,
                GarageTexts.tr("flymetothemcoo.gui.preset.name_label", "方案命名"),
                GarageTexts.tr("flymetothemcoo.gui.preset.name_hint", "存入时生效"));
        GaragePlacement.place(nameRow, 0f, WorkshopPresetWidgets.NAME_ROW_Y,
                LEFT_WIDTH, WorkshopPresetWidgets.NAME_ROW_H);
        addPresetChild(nameRow);

        presetNameField = GarageContext.newTextField(context, InputValidation.TEXT,
                ClientPresetSlotStore.MAX_NAME_CHARS);
        GaragePlacement.place(presetNameField, WorkshopPresetWidgets.NAME_FIELD_X,
                WorkshopPresetWidgets.NAME_ROW_Y, WorkshopPresetWidgets.NAME_FIELD_W,
                WorkshopPresetWidgets.NAME_ROW_H);
        addPresetChild(presetNameField);

        TuningSlot[] loaded = ClientPresetSlotStore.loadTuningSlots(def.id());
        List<WorkshopPresetWidgets.CustomSlotItem> slotItems = new ArrayList<>(
                ClientPresetSlotStore.SLOT_COUNT);
        for (int i = 0; i < ClientPresetSlotStore.SLOT_COUNT; i++) {
            TuningSlot slot = loaded[i];
            if (slot == null) {
                slotItems.add(new WorkshopPresetWidgets.CustomSlotItem(i, false, "", "", false,
                        null));
            } else {
                String label = slot.name().isBlank()
                        ? GarageTexts.tr("flymetothemcoo.gui.preset.default_slot_name",
                        "方案 %d", i + 1)
                        : slot.name();
                VehicleTuning clamped = clampPreviewToDef(slot.tuning());
                int modCount = countTuningAxes(clamped);
                String meta = modCount == 0
                        ? GarageTexts.tr("flymetothemcoo.gui.tuning.legend.stock", "原厂")
                        : GarageTexts.tr("flymetothemcoo.gui.preset.axis_count",
                        "%d 项", modCount);
                slotItems.add(new WorkshopPresetWidgets.CustomSlotItem(i, true, label, meta,
                        sameTuningAxes(clamped, currentDraft), null));
            }
        }
        WorkshopPresetWidgets.CustomSlotListWidget slotList =
                new WorkshopPresetWidgets.CustomSlotListWidget(context, slotItems,
                        new WorkshopPresetWidgets.SlotActionHandler() {
                            @Override
                            public void onLoad(int slotIndex) {
                                loadTuningCustomSlot(slotIndex);
                            }

                            @Override
                            public void onSave(int slotIndex) {
                                saveTuningCustomSlot(slotIndex);
                            }

                            @Override
                            public void onClear(int slotIndex) {
                                clearTuningCustomSlot(slotIndex);
                            }
                        });
        GaragePlacement.place(slotList, 0f, WorkshopPresetWidgets.CUSTOM_LIST_Y,
                LEFT_WIDTH, WorkshopPresetWidgets.CUSTOM_LIST_H);
        addPresetChild(slotList);
    }

    private void loadTuningCustomSlot(int slotIndex) {
        if (def == null) {
            return;
        }
        TuningSlot[] slots = ClientPresetSlotStore.loadTuningSlots(def.id());
        if (slotIndex < 0 || slotIndex >= slots.length || slots[slotIndex] == null) {
            return;
        }
        TuningSlot slot = slots[slotIndex];
        setDraft(clampPreviewToDef(slot.tuning()));
        presetName = slot.name();
        refreshTelemetry();
        rebuild();
    }

    private void saveTuningCustomSlot(int slotIndex) {
        if (def == null) {
            return;
        }
        String rawName = presetNameField == null ? "" : presetNameField.text();
        String name = rawName == null || rawName.isBlank()
                ? GarageTexts.tr("flymetothemcoo.gui.preset.default_slot_name",
                "方案 %d", slotIndex + 1)
                : rawName.trim();
        try {
            ClientPresetSlotStore.saveTuningSlot(def.id(), slotIndex, name, draftTuning());
            screen.showFeedback(GarageTexts.tr("flymetothemcoo.gui.preset.saved_slot",
                    "已存入自定义槽位 #%d：%s", slotIndex + 1, name), false);
            rebuild();
        } catch (IOException | IllegalArgumentException exception) {
            screen.showFeedback(GarageTexts.tr("flymetothemcoo.gui.preset.save_failed",
                    "保存槽位失败：%s", exception.getMessage()), true);
        }
    }

    private void clearTuningCustomSlot(int slotIndex) {
        if (def == null) {
            return;
        }
        try {
            ClientPresetSlotStore.clearTuningSlot(def.id(), slotIndex);
            screen.showFeedback(GarageTexts.tr("flymetothemcoo.gui.preset.cleared_slot",
                    "已清空自定义槽位 #%d", slotIndex + 1), false);
            rebuild();
        } catch (IOException | IllegalArgumentException exception) {
            screen.showFeedback(GarageTexts.tr("flymetothemcoo.gui.preset.clear_failed",
                    "清空槽位失败：%s", exception.getMessage()), true);
        }
    }

    private VehicleTuning clampPreviewToDef(VehicleTuning raw) {
        VehicleTuning base = raw == null ? VehicleTuning.STOCK : raw;
        if (def == null) {
            return base;
        }
        var b = def.tuningBounds();
        if (isAir()) {
            GroundTuningAxes airAdv = isFixedWing()
                    ? AirAdvancedAxes.fromGroundAxes(base.advanced()).toGroundAxes()
                    : GroundTuningAxes.STOCK;
            return VehicleTuning.sanitize(
                    clampRange(base.gearRatio(), b.gearMin(), b.gearMax()),
                    clampRange(base.driftBalance(), b.driftMin(), b.driftMax()),
                    clampRange(base.brakeBias(), b.brakeMin(), b.brakeMax()),
                    clampRange(base.suspension(), b.suspensionMin(), b.suspensionMax()),
                    clampRange(base.steeringRatio(), b.steeringMin(), b.steeringMax()),
                    0f, 0f, 0f, base.presetName(), airAdv);
        }
        boolean hasDrivetrain = b.hasDrivetrain();
        boolean awd = "AWD".equals(b.drivetrainType());
        GroundTuningAxes adv = base.advanced() == null ? GroundTuningAxes.STOCK : base.advanced();
        if (!hasDrivetrain && adv.lsdPreload() != 0f) {
            adv = adv.withAxis(20, 0f);
        }
        return VehicleTuning.sanitize(
                clampRange(base.gearRatio(), b.gearMin(), b.gearMax()),
                clampRange(base.driftBalance(), b.driftMin(), b.driftMax()),
                clampRange(base.brakeBias(), b.brakeMin(), b.brakeMax()),
                clampRange(base.suspension(), b.suspensionMin(), b.suspensionMax()),
                clampRange(base.steeringRatio(), b.steeringMin(), b.steeringMax()),
                awd ? base.diffSplit() : 0f,
                hasDrivetrain ? base.diffAccel() : 0f,
                hasDrivetrain ? base.diffCoast() : 0f,
                base.presetName(), adv);
    }

    private static float clampRange(float value, float min, float max) {
        if (!Float.isFinite(value)) {
            return 0f;
        }
        if (min >= max) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }

    private static boolean sameTuningAxes(VehicleTuning a, VehicleTuning b) {
        if (a == null || b == null) {
            return false;
        }
        if (!near(a.gearRatio(), b.gearRatio()) || !near(a.driftBalance(), b.driftBalance())
                || !near(a.brakeBias(), b.brakeBias()) || !near(a.suspension(), b.suspension())
                || !near(a.steeringRatio(), b.steeringRatio())
                || !near(a.diffSplit(), b.diffSplit()) || !near(a.diffAccel(), b.diffAccel())
                || !near(a.diffCoast(), b.diffCoast())) {
            return false;
        }
        float[] advA = a.advanced().toArray();
        float[] advB = b.advanced().toArray();
        for (int i = 0; i < advA.length; i++) {
            if (!near(advA[i], advB[i])) {
                return false;
            }
        }
        return true;
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) <= 0.006f;
    }

    private static int countTuningAxes(VehicleTuning tuning) {
        if (tuning == null) {
            return 0;
        }
        int count = 0;
        float[] base = {
                tuning.gearRatio(), tuning.driftBalance(), tuning.brakeBias(),
                tuning.suspension(), tuning.steeringRatio(), tuning.diffSplit(),
                tuning.diffAccel(), tuning.diffCoast()
        };
        for (float v : base) {
            if (Math.abs(v) > 1.0E-4f) {
                count++;
            }
        }
        for (float v : tuning.advanced().toArray()) {
            if (Math.abs(v) > 1.0E-4f) {
                count++;
            }
        }
        return count;
    }

    private static String resolvePresetText(String key, String fallback) {
        if (key == null || key.isBlank()) {
            return fallback == null ? "" : fallback;
        }
        String packResolved = ClientPackLangOverlay.resolve(key, "");
        if (packResolved != null && !packResolved.isBlank() && !packResolved.equals(key)) {
            return packResolved;
        }
        return GarageTexts.tr(key, fallback == null ? "" : fallback);
    }

    private float buildGroundCategory(float y) {
        var bounds = def.tuningBounds();
        boolean hasDrivetrain = bounds.hasDrivetrain();
        boolean awd = "AWD".equals(bounds.drivetrainType());
        switch (activeCategory) {
            case 1 -> {
                y = addGroup("flymetothemcoo.gui.tuning.group.alignment", "四轮定位",
                        "flymetothemcoo.gui.tuning.desc.alignment",
                        "调节车轮外倾角与束角，平衡弯道侧向抓地、入弯锐度与直线稳定。", y);
                y = addAxisRow(ADV_CAMBER_F, tr("flymetothemcoo.gui.tuning.adv.camber_f", "前外倾角"),
                        -1f, 1f, false, y);
                y = addAxisRow(ADV_CAMBER_R, tr("flymetothemcoo.gui.tuning.adv.camber_r", "后外倾角"),
                        -1f, 1f, false, y);
                y = addAxisRow(ADV_TOE_F, tr("flymetothemcoo.gui.tuning.adv.toe_f", "前束角"),
                        -1f, 1f, false, y);
                y = addAxisRow(ADV_TOE_R, tr("flymetothemcoo.gui.tuning.adv.toe_r", "后束角"),
                        -1f, 1f, false, y);

                y += 10f;
                y = addGroup("flymetothemcoo.gui.tuning.group.arb", "防倾杆",
                        "flymetothemcoo.gui.tuning.desc.arb",
                        "控制过弯车身侧倾与前后轴载荷转移：前硬偏推头，后硬偏甩尾。", y);
                y = addAxisRow(ADV_ARB_F, tr("flymetothemcoo.gui.tuning.adv.arb_f", "前防倾杆"),
                        -1f, 1f, false, y);
                y = addAxisRow(ADV_ARB_R, tr("flymetothemcoo.gui.tuning.adv.arb_r", "后防倾杆"),
                        -1f, 1f, false, y);
            }
            case 2 -> {
                y = addGroup("flymetothemcoo.gui.tuning.group.springs", "弹簧与车高",
                        "flymetothemcoo.gui.tuning.desc.springs",
                        "硬弹簧适合平坦赛道精准支撑，软弹簧提升起伏与越野路面贴地性。", y);
                y = addAxisRow(3, tr("flymetothemcoo.gui.tuning.axis.suspension", "综合软硬"),
                        bounds.suspensionMin(), bounds.suspensionMax(), false, y);
                y = addAxisRow(ADV_SPRING_F, tr("flymetothemcoo.gui.tuning.adv.spring_f", "前弹簧刚度"),
                        -1f, 1f, false, y);
                y = addAxisRow(ADV_SPRING_R, tr("flymetothemcoo.gui.tuning.adv.spring_r", "后弹簧刚度"),
                        -1f, 1f, false, y);
                y = addAxisRow(ADV_RIDE_HEIGHT, tr("flymetothemcoo.gui.tuning.adv.ride_height", "车高微调"),
                        -1f, 1f, false, y);

                y += 10f;
                y = addGroup("flymetothemcoo.gui.tuning.group.damping", "压缩与回弹阻尼",
                        "flymetothemcoo.gui.tuning.desc.damping",
                        "分别控制过坑下压速度与弹簧回伸速度，抑制落地弹跳与多余晃动。", y);
                y = addAxisRow(ADV_BUMP_F, tr("flymetothemcoo.gui.tuning.adv.bump_f", "前压缩阻尼"),
                        -1f, 1f, false, y);
                y = addAxisRow(ADV_BUMP_R, tr("flymetothemcoo.gui.tuning.adv.bump_r", "后压缩阻尼"),
                        -1f, 1f, false, y);
                y = addAxisRow(ADV_REBOUND_F, tr("flymetothemcoo.gui.tuning.adv.rebound_f", "前回弹阻尼"),
                        -1f, 1f, false, y);
                y = addAxisRow(ADV_REBOUND_R, tr("flymetothemcoo.gui.tuning.adv.rebound_r", "后回弹阻尼"),
                        -1f, 1f, false, y);
            }
            case 3 -> {
                y = addGroup("flymetothemcoo.gui.tuning.group.aero", "空气动力学",
                        "flymetothemcoo.gui.tuning.desc.aero",
                        "增加下压力可显著提升高速过弯抓地，但会增加风阻并略降极速。", y);
                y = addAxisRow(ADV_DOWNFORCE_F, tr("flymetothemcoo.gui.tuning.adv.aero_f", "前下压力"),
                        0f, 1f, false, y);
                y = addAxisRow(ADV_DOWNFORCE_R, tr("flymetothemcoo.gui.tuning.adv.aero_r", "后下压力"),
                        0f, 1f, false, y);

                y += 10f;
                y = addGroup("flymetothemcoo.gui.tuning.group.brake", "刹车系统",
                        "flymetothemcoo.gui.tuning.desc.brake",
                        "调节制动响应力度与前后轴制动力分配，偏前稳健、偏后利于重刹入弯。", y);
                y = addAxisRow(2, tr("flymetothemcoo.gui.tuning.axis.brake_bias", "制动响应"),
                        bounds.brakeMin(), bounds.brakeMax(), false, y);
                y = addAxisRow(ADV_BRAKE_FRONT_BIAS, tr("flymetothemcoo.gui.tuning.adv.brake_front", "前刹车偏置"),
                        -1f, 1f, false, y);
                y = addAxisRow(ADV_BRAKE_PRESSURE, tr("flymetothemcoo.gui.tuning.adv.brake_pressure", "制动力度"),
                        -1f, 1f, false, y);

                if (hasDrivetrain) {
                    y += 10f;
                    y = addGroup("flymetothemcoo.gui.tuning.group.drivetrain", "驱动与差速器",
                            "flymetothemcoo.gui.tuning.desc.drivetrain",
                            "分配前后驱动扭矩并调整限滑差速器锁止与预载，决定出弯牵引表现。", y);
                    y = addAxisRow(AXIS_DIFF_SPLIT, tr("flymetothemcoo.gui.tuning.axis.diff_split", "前轴扭矩"),
                            -1f, 1f, !awd, y);
                    y = addAxisRow(AXIS_DIFF_ACCEL, tr("flymetothemcoo.gui.tuning.axis.diff_accel", "加速锁止"),
                            -1f, 1f, false, y);
                    y = addAxisRow(AXIS_DIFF_COAST, tr("flymetothemcoo.gui.tuning.axis.diff_coast", "滑行锁止"),
                            -1f, 1f, false, y);
                    y = addAxisRow(ADV_LSD_PRELOAD, tr("flymetothemcoo.gui.tuning.adv.lsd_preload", "差速预载"),
                            0f, 1f, false, y);
                }
            }
            default -> {
                y = addGroup("flymetothemcoo.gui.tuning.group.gearing", "传动与操控",
                        "flymetothemcoo.gui.tuning.desc.gearing",
                        "在起步爆发与极速巡航之间权衡终传比，并微调低速动力带与转向灵敏度。", y);
                y = addAxisRow(0, tr("flymetothemcoo.gui.tuning.axis.gear_ratio", "终传比"),
                        bounds.gearMin(), bounds.gearMax(), false, y);
                y = addAxisRow(ADV_LOW_END_TORQUE, tr("flymetothemcoo.gui.tuning.adv.low_torque", "低扭倾向"),
                        -1f, 1f, false, y);
                y = addAxisRow(4, tr("flymetothemcoo.gui.tuning.axis.steering_ratio", "转向灵敏"),
                        bounds.steeringMin(), bounds.steeringMax(), false, y);

                y += 10f;
                y = addGroup("flymetothemcoo.gui.tuning.group.tires", "轮胎与抓地",
                        "flymetothemcoo.gui.tuning.desc.tires",
                        "低胎压提升机械抓地，高胎压反馈更敏锐；抓地倾向平衡赛道贴地与漂移甩尾。", y);
                y = addAxisRow(1, tr("flymetothemcoo.gui.tuning.axis.drift_balance", "抓地倾向"),
                        bounds.driftMin(), bounds.driftMax(), false, y);
                y = addAxisRow(ADV_TIRE_PRESSURE_F, tr("flymetothemcoo.gui.tuning.adv.tire_f", "前轮胎压"),
                        -1f, 1f, false, y);
                y = addAxisRow(ADV_TIRE_PRESSURE_R, tr("flymetothemcoo.gui.tuning.adv.tire_r", "后轮胎压"),
                        -1f, 1f, false, y);
            }
        }
        return y;
    }

    private float buildFixedWingCategory(float y) {
        var bounds = def.tuningBounds();
        switch (activeCategory) {
            case 1 -> {
                y = addGroup("flymetothemcoo.gui.tuning.group.air.attitude", "综合舵面与阻尼",
                        "flymetothemcoo.gui.tuning.desc.air.attitude",
                        "调整滚转/俯仰舵面敏捷度与姿态旋转阻尼，决定特技灵活或巡航稳态。", y);
                y = addAxisRow(1, tr("flymetothemcoo.gui.tuning.air.axis.agility", "滚转敏捷"),
                        bounds.driftMin(), bounds.driftMax(), false, y);
                y = addAxisRow(2, tr("flymetothemcoo.gui.tuning.air.axis.pitch_brake", "俯仰刹车"),
                        bounds.brakeMin(), bounds.brakeMax(), false, y);
                y = addAxisRow(3, tr("flymetothemcoo.gui.tuning.air.axis.damping", "飞控阻尼"),
                        bounds.suspensionMin(), bounds.suspensionMax(), false, y);

                y += 10f;
                y = addGroup("flymetothemcoo.gui.tuning.group.air.axis_resp", "三轴独立响应与高速压舵",
                        "flymetothemcoo.gui.tuning.desc.air.axis_resp",
                        "分别微调三轴起停脆度，并控制高速状态下的舵面操纵权威。", y);
                y = addAxisRow(ADV_AIR_ROLL_RESP,
                        tr("flymetothemcoo.gui.tuning.air_adv.roll_resp", "滚转响应"),
                        -1f, 1f, false, y);
                y = addAxisRow(ADV_AIR_PITCH_RESP,
                        tr("flymetothemcoo.gui.tuning.air_adv.pitch_resp", "俯仰响应"),
                        -1f, 1f, false, y);
                y = addAxisRow(ADV_AIR_YAW_RESP,
                        tr("flymetothemcoo.gui.tuning.air_adv.yaw_resp", "偏航响应"),
                        -1f, 1f, false, y);
                y = addAxisRow(ADV_AIR_HIGH_SPEED,
                        tr("flymetothemcoo.gui.tuning.air_adv.high_speed", "高速舵面"),
                        -1f, 1f, false, y);
            }
            case 2 -> {
                y = addGroup("flymetothemcoo.gui.tuning.group.air.assist", "原生飞控护栏",
                        "flymetothemcoo.gui.tuning.desc.air.assist",
                        "左拉彻底关闭实现纯手工特技/倒飞，右拉增强巡航稳态与防失速保护。", y);
                y = addAxisRow(ADV_AIR_AUTO_LEVEL,
                        tr("flymetothemcoo.gui.tuning.air_adv.auto_level", "自动回平"),
                        -1f, 1f, false, y);
                y = addAxisRow(ADV_AIR_COORD_TURN,
                        tr("flymetothemcoo.gui.tuning.air_adv.coord_turn", "协调转弯"),
                        -1f, 1f, false, y);
                y = addAxisRow(ADV_AIR_AUTO_TRIM,
                        tr("flymetothemcoo.gui.tuning.air_adv.auto_trim", "自动配平"),
                        -1f, 1f, false, y);
                y = addAxisRow(ADV_AIR_AOA_CUSHION,
                        tr("flymetothemcoo.gui.tuning.air_adv.aoa_cushion", "迎角保护"),
                        -1f, 1f, false, y);
            }
            default -> {
                y = addGroup("flymetothemcoo.gui.tuning.group.air.wing_shape", "气动构型与翼型",
                        "flymetothemcoo.gui.tuning.desc.air.wing_shape",
                        "权衡高弯度巡航升力与对称翼倒飞、高展弦比续航与高过载盘旋。", y);
                y = addAxisRow(0, tr("flymetothemcoo.gui.tuning.air.axis.cruise", "巡航倾向"),
                        bounds.gearMin(), bounds.gearMax(), false, y);
                y = addAxisRow(ADV_AIR_CAMBER,
                        tr("flymetothemcoo.gui.tuning.air_adv.wing_camber", "翼型倒飞"),
                        -1f, 1f, false, y);
                y = addAxisRow(ADV_AIR_ASPECT,
                        tr("flymetothemcoo.gui.tuning.air_adv.wing_aspect", "机翼展弦"),
                        -1f, 1f, false, y);
                y = addAxisRow(ADV_AIR_KNIFE_EDGE,
                        tr("flymetothemcoo.gui.tuning.air_adv.knife_edge", "刀锋垂尾"),
                        -1f, 1f, false, y);

                y += 10f;
                y = addGroup("flymetothemcoo.gui.tuning.group.air.power_corner", "动力与盘旋速度段",
                        "flymetothemcoo.gui.tuning.desc.air.power_corner",
                        "调节油门响应与油耗权衡，并偏移最佳盘旋空速适应低速狗斗或高速截击。", y);
                y = addAxisRow(4, tr("flymetothemcoo.gui.tuning.air.axis.power", "动力响应"),
                        bounds.steeringMin(), bounds.steeringMax(), false, y);
                y = addAxisRow(ADV_AIR_CORNER_SPEED,
                        tr("flymetothemcoo.gui.tuning.air_adv.corner_speed", "盘旋速度"),
                        -1f, 1f, false, y);
            }
        }
        return y;
    }

    private float buildAirGroups(float y) {
        var bounds = def.tuningBounds();
        String profile = airProfile();
        if (VehicleDefinition.FLIGHT_PROFILE_SPACESHIP.equals(profile)) {
            y = addGroup("flymetothemcoo.gui.tuning.group.spaceship.thrust", "推进与制动",
                    "flymetothemcoo.gui.tuning.desc.spaceship.thrust",
                    "权衡前向极速与加速爆发，并调整反推制动与三向机动能力。", y);
            y = addAxisRow(0, tr("flymetothemcoo.gui.tuning.spaceship.axis.speed", "极速倾向"),
                    bounds.gearMin(), bounds.gearMax(), false, y);
            y = addAxisRow(2, tr("flymetothemcoo.gui.tuning.spaceship.axis.brake_reverse", "反推制动"),
                    bounds.brakeMin(), bounds.brakeMax(), false, y);
            y = addAxisRow(3, tr("flymetothemcoo.gui.tuning.spaceship.axis.strafe_vertical", "横移升降"),
                    bounds.suspensionMin(), bounds.suspensionMax(), false, y);
            y += 10f;
            y = addGroup("flymetothemcoo.gui.tuning.group.spaceship.attitude", "姿态与能耗",
                    "flymetothemcoo.gui.tuning.desc.spaceship.attitude",
                    "调节三轴转向敏捷度以及油门响应与燃料消耗比例。", y);
            y = addAxisRow(1, tr("flymetothemcoo.gui.tuning.spaceship.axis.agility", "三轴敏捷"),
                    bounds.driftMin(), bounds.driftMax(), false, y);
            y = addAxisRow(4, tr("flymetothemcoo.gui.tuning.spaceship.axis.power", "动力响应"),
                    bounds.steeringMin(), bounds.steeringMax(), false, y);
            return y;
        }
        if (VehicleDefinition.FLIGHT_PROFILE_HELICOPTER.equals(profile)
                || VehicleDefinition.FLIGHT_PROFILE_ROTORCRAFT.equals(profile)
                || VehicleDefinition.FLIGHT_PROFILE_QUADCOPTER.equals(profile)) {
            y = addGroup("flymetothemcoo.gui.tuning.group.rotor.lift", "升力与巡航",
                    "flymetothemcoo.gui.tuning.desc.rotor.lift",
                    "权衡垂直爬升速度与前飞巡航能力，并控制机身倾转响应。", y);
            y = addAxisRow(0, tr("flymetothemcoo.gui.tuning.rotor.axis.climb", "爬升倾向"),
                    bounds.gearMin(), bounds.gearMax(), false, y);
            y = addAxisRow(1, tr("flymetothemcoo.gui.tuning.rotor.axis.tilt", "倾转敏捷"),
                    bounds.driftMin(), bounds.driftMax(), false, y);
            y += 10f;
            y = addGroup("flymetothemcoo.gui.tuning.group.rotor.control", "横移与偏航",
                    "flymetothemcoo.gui.tuning.desc.rotor.control",
                    "调整侧飞/制动效率与尾桨偏航阻尼手感。", y);
            y = addAxisRow(2, tr("flymetothemcoo.gui.tuning.rotor.axis.strafe_brake", "横移制动"),
                    bounds.brakeMin(), bounds.brakeMax(), false, y);
            y = addAxisRow(3, tr("flymetothemcoo.gui.tuning.rotor.axis.yaw_damping", "偏航阻尼"),
                    bounds.suspensionMin(), bounds.suspensionMax(), false, y);
            y += 10f;
            y = addGroup("flymetothemcoo.gui.tuning.group.air.power", "动力与油耗",
                    "flymetothemcoo.gui.tuning.desc.air.power",
                    "调节旋翼动力响应速度与巡航燃料消耗之间的平衡。", y);
            y = addAxisRow(4, tr("flymetothemcoo.gui.tuning.rotor.axis.power", "动力响应"),
                    bounds.steeringMin(), bounds.steeringMax(), false, y);
            return y;
        }
        y = addGroup("flymetothemcoo.gui.tuning.group.air.aero", "气动与巡航",
                "flymetothemcoo.gui.tuning.desc.air.aero",
                "在高速巡航低阻力与短距起降高升力滑翔之间寻找平衡。", y);
        y = addAxisRow(0, tr("flymetothemcoo.gui.tuning.air.axis.cruise", "巡航倾向"),
                bounds.gearMin(), bounds.gearMax(), false, y);
        y += 10f;
        y = addGroup("flymetothemcoo.gui.tuning.group.air.attitude", "飞控姿态",
                "flymetothemcoo.gui.tuning.desc.air.attitude",
                "调整滚转/俯仰舵面敏捷度与姿态旋转阻尼，决定特技灵活或巡航稳态。", y);
        y = addAxisRow(1, tr("flymetothemcoo.gui.tuning.air.axis.agility", "滚转敏捷"),
                bounds.driftMin(), bounds.driftMax(), false, y);
        y = addAxisRow(2, tr("flymetothemcoo.gui.tuning.air.axis.pitch_brake", "俯仰刹车"),
                bounds.brakeMin(), bounds.brakeMax(), false, y);
        y = addAxisRow(3, tr("flymetothemcoo.gui.tuning.air.axis.damping", "飞控阻尼"),
                bounds.suspensionMin(), bounds.suspensionMax(), false, y);
        y += 10f;
        y = addGroup("flymetothemcoo.gui.tuning.group.air.power", "动力与油耗",
                "flymetothemcoo.gui.tuning.desc.air.power",
                "调节发动机油门响应速度与巡航燃料消耗之间的权衡。", y);
        y = addAxisRow(4, tr("flymetothemcoo.gui.tuning.air.axis.power", "动力响应"),
                bounds.steeringMin(), bounds.steeringMax(), false, y);
        return y;
    }

    private float addGroup(String titleKey, String titleFallback, String descKey,
                           String descFallback, float y) {
        GroupHeaderWidget header = new GroupHeaderWidget(context,
                GarageTexts.tr(titleKey, titleFallback),
                GarageTexts.tr(descKey, descFallback));
        viewport.addEntry(header, 0f, y, CONTENT_WIDTH, GROUP_HEADER_HEIGHT);
        return y + GROUP_HEADER_HEIGHT;
    }

    private float addAxisRow(int axis, String labelText, float min, float max, boolean forceLocked,
                             float y) {
        boolean locked = forceLocked || min == max;
        AxisLabelWidget label = new AxisLabelWidget(context, labelText, locked);
        viewport.addEntry(label, LABEL_LEFT, y + 5f, LABEL_WIDTH, 12f);

        OreSlider slider = new OreSlider(context, SliderMode.CONTINUOUS);
        slider.setValue(normalize(draft[axis], min, max));
        slider.setEnabled(!locked);
        slider.setOnChanged(next -> {
            float updated = min + clamp01(next) * (max - min);
            draft[axis] = Math.abs(updated) < 0.005f ? 0f : updated;
            refreshValue(axis);
            refreshTelemetry();
            updateDirtyStatus();
        });
        viewport.addEntry(slider, SLIDER_LEFT, y + 5f, SLIDER_WIDTH, 12f);

        TuningValueLabel value = new TuningValueLabel(context);
        viewport.addEntry(value, VALUE_LEFT, y + 5f, VALUE_WIDTH, 12f);

        rows.add(new AxisRow(axis, min, max, locked, value, slider));
        refreshValue(axis);
        return y + ROW_HEIGHT;
    }

    private void refreshValue(int axis) {
        for (AxisRow row : rows) {
            if (row.axis() != axis) {
                continue;
            }
            float value = draft[axis];
            boolean changed = !row.locked() && Math.abs(value) > 1.0E-4f;
            String text = axisValueText(def, axis, value, row.locked());
            row.value().set(text, changed);
            return;
        }
    }

    private void refreshTelemetry() {
        if (def == null) {
            telemetryPanel.setSnapshot(null);
            return;
        }
        telemetryPanel.setSnapshot(TuningTelemetrySimulator.simulateFromView(def, draftTuning()));
    }

    private void updateDirtyStatus() {
        int changedCount = countModifiedAxes();
        chrome.setStatus(changedCount, !draftTuning().equals(serverTuning));
    }

    private int countModifiedAxes() {
        int count = 0;
        for (float v : draft) {
            if (Math.abs(v) > 1.0E-4f) {
                count++;
            }
        }
        return count;
    }

    /**
     * Pure real-value formatter shared with {@code GarageLayoutTest}. Always returns a concrete
     * physical value with unit — never a vague "stock" placeholder.
     */
    static String axisValueText(DefView def, int axis, float value, boolean locked) {
        if (def == null) {
            return "--";
        }
        if (axis == AXIS_DIFF_SPLIT) {
            float stock = def.tuningBounds().stockFrontTorqueRatio();
            float actual = locked && !"AWD".equals(def.tuningBounds().drivetrainType())
                    ? stock : clamp01(stock + value * DriveLayout.TUNE_FRONT_SHARE_STEP);
            return Math.round(actual * 100f) + "%";
        }
        if (axis == AXIS_DIFF_ACCEL) {
            float stock = def.tuningBounds().stockLsdAccel();
            return Math.round(clamp01(stock + value * DriveLayout.TUNE_LSD_STEP) * 100f) + "%";
        }
        if (axis == AXIS_DIFF_COAST) {
            float stock = def.tuningBounds().stockLsdCoast();
            return Math.round(clamp01(stock + value * DriveLayout.TUNE_LSD_STEP) * 100f) + "%";
        }
        if (axis >= BASE_AXIS_COUNT && axis < TOTAL_AXIS_COUNT) {
            if ("AIR".equals(def.type())
                    && VehicleDefinition.FLIGHT_PROFILE_AIRPLANE.equals(
                    AirPhysicsSolver.normalizeFlightProfile(def.flightProfile()))) {
                return TuningReadouts.airAdvancedAxis(def.stockValues(),
                        axis - BASE_AXIS_COUNT, value);
            }
            return formatAdvancedAxis(axis, value);
        }
        if (locked) {
            return GarageTexts.tr("flymetothemcoo.gui.tuning.locked", "锁定");
        }
        TuningStockView stock = def.stockValues();
        if ("AIR".equals(def.type())) {
            return TuningReadouts.airAxis(def.flightProfile(), stock, axis, value);
        }
        return TuningReadouts.groundAxis(stock, axis, value);
    }

    private static String formatAdvancedAxis(int axis, float value) {
        return switch (axis) {
            case ADV_TIRE_PRESSURE_F, ADV_TIRE_PRESSURE_R ->
                    String.format(Locale.ROOT, "%.1f PSI", TuningReadouts.tirePressurePsi(value));
            case ADV_LOW_END_TORQUE ->
                    String.format(Locale.ROOT, "%+.0f%%", value * 100f);
            case ADV_CAMBER_F, ADV_CAMBER_R ->
                    String.format(Locale.ROOT, "%.1f\u00B0", TuningReadouts.camberDegrees(value));
            case ADV_TOE_F, ADV_TOE_R ->
                    String.format(Locale.ROOT, "%+.2f\u00B0", TuningReadouts.toeDegrees(value));
            case ADV_ARB_F, ADV_ARB_R ->
                    String.format(Locale.ROOT, "%.1f", TuningReadouts.arbStiffness(value));
            case ADV_SPRING_F, ADV_SPRING_R ->
                    String.format(Locale.ROOT, "%.0f N/mm", TuningReadouts.springRateNPerMm(value));
            case ADV_BUMP_F, ADV_BUMP_R, ADV_REBOUND_F, ADV_REBOUND_R ->
                    String.format(Locale.ROOT, "%.1f kN", TuningReadouts.dampingKnSPerM(value));
            case ADV_RIDE_HEIGHT ->
                    String.format(Locale.ROOT, "%+.2f m", value * 0.08f);
            case ADV_DOWNFORCE_F, ADV_DOWNFORCE_R ->
                    String.format(Locale.ROOT, "%.0f kgf", TuningReadouts.downforceKgf(value));
            case ADV_BRAKE_FRONT_BIAS ->
                    String.format(Locale.ROOT, "%.0f%%", TuningReadouts.brakeFrontPercent(value));
            case ADV_BRAKE_PRESSURE ->
                    String.format(Locale.ROOT, "%.0f%%", TuningReadouts.brakePressurePercent(value));
            case ADV_LSD_PRELOAD ->
                    String.format(Locale.ROOT, "%.0f%%", TuningReadouts.lsdPreloadPercent(value));
            default -> "--";
        };
    }

    static float actionButtonRight(int index) {
        return switch (index) {
            case 0 -> LEFT_X + ACTION_LEFT_W;
            case 1 -> LEFT_X + (ACTION_LEFT_W + ACTION_LEFT_GAP) + ACTION_LEFT_W;
            case 2 -> LEFT_X + 2f * (ACTION_LEFT_W + ACTION_LEFT_GAP) + ACTION_LEFT_W;
            default -> APPLY_BUTTON_X + APPLY_BUTTON_W;
        };
    }

    private void placeActionButtons() {
        GaragePlacement.button(resetButton, LEFT_X, ACTION_BUTTON_TOP,
                ACTION_LEFT_W, ACTION_BUTTON_HEIGHT);
        GaragePlacement.button(importButton, LEFT_X + ACTION_LEFT_W + ACTION_LEFT_GAP,
                ACTION_BUTTON_TOP, ACTION_LEFT_W, ACTION_BUTTON_HEIGHT);
        GaragePlacement.button(exportButton, LEFT_X + 2f * (ACTION_LEFT_W + ACTION_LEFT_GAP),
                ACTION_BUTTON_TOP, ACTION_LEFT_W, ACTION_BUTTON_HEIGHT);
        GaragePlacement.button(applyButton, APPLY_BUTTON_X, ACTION_BUTTON_TOP,
                APPLY_BUTTON_W, ACTION_BUTTON_HEIGHT);
    }

    private void updateButtons() {
        boolean ready = def != null && instance != null;
        boolean canApply = ready && (def.tuningBounds().tunable()
                || def.tuningBounds().hasDrivetrain() || isFixedWing());
        resetButton.setEnabled(ready);
        importButton.setEnabled(ready);
        exportButton.setEnabled(ready);
        applyButton.setEnabled(canApply);
        placeActionButtons();
        updateDirtyStatus();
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

    private void restoreStock() {
        if (def == null) {
            return;
        }
        setDraft(VehicleTuning.STOCK);
        presetName = "";
        if (activeCategory == CATEGORY_PRESETS) {
            rebuild();
        } else {
            syncAllSliders();
        }
        refreshTelemetry();
        updateDirtyStatus();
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
        VehicleTuning imported = document.tuning() == null ? VehicleTuning.STOCK : document.tuning();
        VehicleTuning preview = isAir()
                ? (isFixedWing() ? clampPreviewToDef(imported) : imported.withoutAdvanced())
                : imported;
        setDraft(preview);
        presetName = document.name();
        syncAllSliders();
        refreshTelemetry();
        updateDirtyStatus();
        if (def != null && !document.vehicleId().isBlank()
                && !document.vehicleId().equals(def.id())) {
            screen.showFeedback(GarageTexts.tr("flymetothemcoo.gui.tuning.import_mismatch",
                    "调校属于 %s，已按当前车型范围预览", document.vehicleId()), true);
        } else {
            screen.showFeedback(GarageTexts.tr("flymetothemcoo.gui.tuning.imported",
                    "已导入调校：%s（请点击应用保存）", sourceLabel), false);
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
                    ClientTuningFileStore.defaultBaseDir(), document, name, isFixedWing());
            String shareCode = TuningCodec.exportShareCode(document);
            Minecraft client = Minecraft.getInstance();
            if (client != null && client.keyboardHandler != null) {
                client.keyboardHandler.setClipboard(shareCode);
            }
            screen.showFeedback(GarageTexts.tr("flymetothemcoo.gui.tuning.exported",
                    "已导出 %s，并复制分享码到剪贴板", fileName), false);
        } catch (IOException | IllegalArgumentException exception) {
            screen.showFeedback(GarageTexts.tr("flymetothemcoo.gui.tuning.export_failed",
                    "导出失败：%s", exception.getMessage()), true);
        }
    }

    private void applyTuning() {
        if (def == null || instance == null) {
            return;
        }
        if (!screen.applyTuning(instance.instanceId(), draftTuning())) {
            screen.showFeedback(GarageTexts.tr("flymetothemcoo.gui.tuning.send_failed",
                    "当前连接不可用，无法发送调校请求"), true);
        }
    }

    private VehicleTuning draftTuning() {
        GroundTuningAxes advanced;
        if (!isAir()) {
            advanced = GroundTuningAxes.fromArray(draft, BASE_AXIS_COUNT);
        } else if (isFixedWing()) {
            advanced = AirAdvancedAxes.fromArray(draft, BASE_AXIS_COUNT).toGroundAxes();
        } else {
            advanced = GroundTuningAxes.STOCK;
        }
        return VehicleTuning.sanitize(draft[0], draft[1], draft[2], draft[3], draft[4],
                isAir() ? 0f : draft[AXIS_DIFF_SPLIT],
                isAir() ? 0f : draft[AXIS_DIFF_ACCEL],
                isAir() ? 0f : draft[AXIS_DIFF_COAST],
                presetName, advanced);
    }

    private void setDraft(VehicleTuning tuning) {
        VehicleTuning safe = tuning == null ? VehicleTuning.STOCK : tuning;
        draft[0] = safe.gearRatio();
        draft[1] = safe.driftBalance();
        draft[2] = safe.brakeBias();
        draft[3] = safe.suspension();
        draft[4] = safe.steeringRatio();
        draft[AXIS_DIFF_SPLIT] = safe.diffSplit();
        draft[AXIS_DIFF_ACCEL] = safe.diffAccel();
        draft[AXIS_DIFF_COAST] = safe.diffCoast();
        float[] adv = safe.advanced().toArray();
        System.arraycopy(adv, 0, draft, BASE_AXIS_COUNT, GroundTuningAxes.AXIS_COUNT);
        presetName = safe.presetName();
    }

    private boolean isAir() {
        return def != null && "AIR".equals(def.type());
    }

    private boolean isFixedWing() {
        return isAir() && VehicleDefinition.FLIGHT_PROFILE_AIRPLANE.equals(
                AirPhysicsSolver.normalizeFlightProfile(def.flightProfile()));
    }

    private String airProfile() {
        return def == null || def.flightProfile() == null
                ? "" : def.flightProfile().toUpperCase(Locale.ROOT);
    }

    private String airSubtitle() {
        return switch (airProfile()) {
            case VehicleDefinition.FLIGHT_PROFILE_SPACESHIP ->
                    tr("flymetothemcoo.gui.tuning.group.spaceship", "飞船推进与姿态系统");
            case VehicleDefinition.FLIGHT_PROFILE_HELICOPTER,
                 VehicleDefinition.FLIGHT_PROFILE_ROTORCRAFT,
                 VehicleDefinition.FLIGHT_PROFILE_QUADCOPTER ->
                    tr("flymetothemcoo.gui.tuning.group.rotor", "旋翼升力与姿态系统");
            default -> tr("flymetothemcoo.gui.tuning.group.airframe", "固定翼气动与飞控系统");
        };
    }

    private static String tr(String key, String fallback) {
        return GarageTexts.tr(key, fallback);
    }

    private static float normalize(float value, float min, float max) {
        if (max <= min) {
            return 0.5f;
        }
        return clamp01((value - min) / (max - min));
    }

    private static float clamp01(float value) {
        if (!Float.isFinite(value)) {
            return 0f;
        }
        return Math.max(0f, Math.min(1f, value));
    }

    private record AxisRow(int axis, float min, float max, boolean locked,
                           TuningValueLabel value, OreSlider slider) {
    }

    /** Clean static structural hairlines and bottom status badge. */
    private static final class WorkshopChrome extends GarageWidget {
        private int modifiedCount;
        private boolean dirty;

        private WorkshopChrome(ComponentContext context) {
            super(context);
        }

        private void setStatus(int modifiedCount, boolean dirty) {
            this.modifiedCount = modifiedCount;
            this.dirty = dirty;
        }

        @Override
        public boolean contains(float x, float y) {
            return false;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            float x = bounds().x();
            float y = bounds().y();
            // Subtle Moonlight glass dividers
            rect(ctx, x + DIVIDER_X, y + 8f, 1f, 310f, MoonlightTheme.BORDER_SUBTLE);
            rect(ctx, x + LEFT_X, y + FOOTER_LINE_Y, WIDTH - 20f, 1f, MoonlightTheme.BORDER_SUBTLE);

            // Right-aligned live draft status next to Apply button
            String statusText;
            int statusColor;
            if (dirty) {
                statusText = GarageTexts.tr("flymetothemcoo.gui.tuning.status.unsaved",
                        "有未保存改动（共 %d 项调校）", modifiedCount);
                statusColor = 0xFFF5B041;
            } else if (modifiedCount > 0) {
                statusText = GarageTexts.tr("flymetothemcoo.gui.tuning.status.saved",
                        "已生效 %d 项自定义调校", modifiedCount);
                statusColor = 0xFF4ADE80;
            } else {
                statusText = GarageTexts.tr("flymetothemcoo.gui.tuning.status.stock",
                        "当前为出厂基准配置");
                statusColor = MUTED;
            }
            float w = textWidth(statusText, TypeRole.CAPTION);
            text(ctx, statusText, x + APPLY_BUTTON_X - 12f - w, y + ACTION_BUTTON_TOP + 5f,
                    TypeRole.CAPTION, statusColor);
        }
    }

    /** Flat category tabs: 5 for ground, 4 for fixed-wing airplanes, 2 for rotorcraft/spaceship. */
    private static final class CategoryStrip extends GarageWidget {
        enum TabMode {
            GROUND,
            FIXED_WING,
            SIMPLE_AIR
        }

        private final java.util.function.IntConsumer onSelect;
        private TabMode mode = TabMode.GROUND;
        private int selected;
        private int hovered = -1;
        private String airSubtitle = "";

        private CategoryStrip(ComponentContext context, java.util.function.IntConsumer onSelect) {
            super(context);
            this.onSelect = onSelect;
        }

        private void setState(TabMode mode, int selected, String airSubtitle) {
            this.mode = mode == null ? TabMode.GROUND : mode;
            this.selected = selected;
            this.airSubtitle = airSubtitle == null ? "" : airSubtitle;
        }

        @Override
        public boolean contains(float x, float y) {
            return x >= bounds().x() && x <= bounds().right()
                    && y >= bounds().y() && y <= bounds().bottom();
        }

        @Override
        public boolean pointerMove(float x, float y) {
            hovered = tabAt(x, y);
            return hovered >= 0;
        }

        @Override
        public boolean pointerDown(float x, float y) {
            int idx = tabAt(x, y);
            if (idx >= 0) {
                int target = switch (mode) {
                    case GROUND -> idx;
                    case FIXED_WING -> idx == 3 ? CATEGORY_PRESETS : idx;
                    case SIMPLE_AIR -> idx == 0 ? 0 : CATEGORY_PRESETS;
                };
                onSelect.accept(target);
                return true;
            }
            return false;
        }

        private int tabAt(float px, float py) {
            if (!contains(px, py)) {
                return -1;
            }
            int count = switch (mode) {
                case GROUND -> 5;
                case FIXED_WING -> 4;
                case SIMPLE_AIR -> 2;
            };
            float gap = mode == TabMode.SIMPLE_AIR ? 6f : 4f;
            if (mode == TabMode.GROUND) {
                gap = 3f;
            }
            float tabW = (bounds().width() - gap * (count - 1)) / count;
            for (int i = 0; i < count; i++) {
                float tx = bounds().x() + i * (tabW + gap);
                if (px >= tx && px <= tx + tabW) {
                    return i;
                }
            }
            return -1;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            float x = bounds().x();
            float y = bounds().y();
            float w = bounds().width();
            float h = bounds().height();
            String[] labels;
            float gap;
            int activeIdx;
            switch (mode) {
                case SIMPLE_AIR -> {
                    labels = new String[] {
                            airSubtitle.isEmpty()
                                    ? tr("flymetothemcoo.gui.tuning.cat.air_tune", "飞行调校")
                                    : airSubtitle,
                            tr("flymetothemcoo.gui.preset.tab", "预设方案")
                    };
                    gap = 6f;
                    activeIdx = selected == CATEGORY_PRESETS ? 1 : 0;
                }
                case FIXED_WING -> {
                    labels = new String[] {
                            tr("flymetothemcoo.gui.tuning.cat.air_aero_power", "气动动力"),
                            tr("flymetothemcoo.gui.tuning.cat.air_flight_ctrl", "三轴飞控"),
                            tr("flymetothemcoo.gui.tuning.cat.air_assist", "飞控辅助"),
                            tr("flymetothemcoo.gui.preset.tab", "预设方案")
                    };
                    gap = 4f;
                    activeIdx = selected == CATEGORY_PRESETS ? 3 : Math.min(2, Math.max(0, selected));
                }
                default -> {
                    labels = new String[] {
                            tr("flymetothemcoo.gui.tuning.cat.power_tires", "动力轮胎"),
                            tr("flymetothemcoo.gui.tuning.cat.align_arb", "定位防倾"),
                            tr("flymetothemcoo.gui.tuning.cat.suspension", "弹簧避震"),
                            tr("flymetothemcoo.gui.tuning.cat.aero_brake_short", "气动制动"),
                            tr("flymetothemcoo.gui.preset.tab", "预设方案")
                    };
                    gap = 3f;
                    activeIdx = selected;
                }
            }
            int count = labels.length;
            float tabW = (w - gap * (count - 1)) / count;
            for (int i = 0; i < count; i++) {
                float tx = x + i * (tabW + gap);
                boolean active = i == activeIdx;
                int bg = active ? MoonlightTheme.ACCENT_TITANIUM
                        : (i == hovered ? 0x22FFFFFF : MoonlightTheme.BG_SUNKEN);
                int border = active ? MoonlightTheme.ACCENT_TITANIUM : MoonlightTheme.BORDER_SUBTLE;
                ctx.submitSdfRect(rect(tx, y, tabW, h), bg, h * 0.5f, 0f);
                ctx.submitSdfRect(rect(tx, y, tabW, h), border, h * 0.5f, 1f);
                textCentered(ctx, labels[i], tx + tabW * 0.5f, y + 4f, TypeRole.CAPTION,
                        active ? MoonlightTheme.TEXT_ON_TITANIUM : MoonlightTheme.TEXT_SECONDARY);
            }
        }
    }

    /** Crisp group heading with left emerald accent rule and concise beginner description. */
    private static final class GroupHeaderWidget extends GarageWidget {
        private final String heading;
        private final String description;

        private GroupHeaderWidget(ComponentContext context, String heading, String description) {
            super(context);
            this.heading = heading == null ? "" : heading;
            this.description = description == null ? "" : description;
        }

        @Override
        public boolean contains(float x, float y) {
            return false;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            float x = bounds().x();
            float y = bounds().y();
            rect(ctx, x, y + 3f, 2f, 10f, 0xFF4ADE80);
            text(ctx, heading, x + 6f, y + 2f, TypeRole.LABEL, TEXT_PRIMARY);
            text(ctx, description, x + 6f, y + 16f, TypeRole.CAPTION, MUTED);
        }
    }

    private static final class AxisLabelWidget extends GarageWidget {
        private final String label;
        private final boolean locked;

        private AxisLabelWidget(ComponentContext context, String label, boolean locked) {
            super(context);
            this.label = label == null ? "" : label;
            this.locked = locked;
        }

        @Override
        public boolean contains(float x, float y) {
            return false;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            text(ctx, label, bounds().x(), bounds().y(), TypeRole.BODY,
                    locked ? TEXT_DISABLED : TEXT_SECONDARY);
        }
    }

    private static final class TuningValueLabel extends GarageWidget {
        private String text = "";
        private boolean changed;

        private TuningValueLabel(ComponentContext context) {
            super(context);
        }

        private void set(String text, boolean changed) {
            this.text = text == null ? "" : text;
            this.changed = changed;
        }

        @Override
        public boolean contains(float x, float y) {
            return false;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            float width = textWidth(text, TypeRole.CAPTION);
            float right = bounds().x() + bounds().width();
            text(ctx, text, Math.max(bounds().x(), right - width), bounds().y() + 1f,
                    TypeRole.CAPTION, changed ? 0xFFF5B041 : TEXT_SECONDARY);
        }
    }
}
