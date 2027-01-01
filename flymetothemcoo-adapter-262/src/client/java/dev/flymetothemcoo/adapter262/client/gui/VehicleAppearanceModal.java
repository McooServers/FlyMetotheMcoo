package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.config.ClientPresetSlotStore;
import dev.flymetothemcoo.adapter262.client.gui.vue.AppearanceWorkshopShellAotScene;
import dev.flymetothemcoo.adapter262.client.config.ClientPresetSlotStore.AppearanceSlot;
import dev.flymetothemcoo.adapter262.client.input.VehicleKeyBindings;
import dev.flymetothemcoo.adapter262.client.net.ClientPackLangOverlay;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.GuiStatePayload;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.appearance.AmbientLightMode;
import dev.flymetothemcoo.core.appearance.AppearanceColorMath;
import dev.flymetothemcoo.core.appearance.OfficialAppearancePresets;
import dev.flymetothemcoo.core.appearance.OfficialAppearancePresets.AppearancePreset;
import dev.flymetothemcoo.core.appearance.VanillaDyePalette;
import dev.flymetothemcoo.core.appearance.VehicleAppearance;
import java.io.IOException;
import dev.flymetothemcoo.core.gui.GarageViewLogic;
import dev.flymetothemcoo.core.net.VehicleViews.DefView;
import dev.flymetothemcoo.core.net.VehicleViews.InstView;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.ControlSize;
import dev.hiore.components.InputValidation;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreBox;
import dev.hiore.components.OreButton;
import dev.hiore.components.OreModal;
import dev.hiore.components.OreSlider;
import dev.hiore.components.OreTextField;
import dev.hiore.components.OreToggle;
import dev.hiore.components.OreWidget;
import dev.hiore.components.SliderMode;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.ButtonVariant;
import dev.hiore.theme.TypeRole;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Standalone 680×392 Advanced Appearance Workshop modal (Phase 7A, sister window to
 * {@link VehicleTuningModal}).
 *
 * <p>Left column provides three focused tabs — Lights, Ambient Underglow, and AIR Performance Smoke
 * — sharing one refined color editor (16 vanilla dye swatches, RGB channel sliders, and a live
 * {@code #RRGGBB} hex input). Right column renders {@link AppearancePreviewPanel}, a live 2D vector
 * preview synced with {@link AppearanceColorMath}. All recoloring is free and server-validated.</p>
 */
final class VehicleAppearanceModal {
    static final float WIDTH = WorkshopLayout.WIDTH;
    static final float HEIGHT = WorkshopLayout.HEIGHT;
    static final float CONTENT_HEIGHT = WorkshopLayout.CONTENT_HEIGHT;

    static final float LEFT_X = WorkshopLayout.INSET;
    static final float LEFT_WIDTH = WorkshopLayout.LEFT_WIDTH;
    static final float TAB_TOP = WorkshopLayout.TOP;
    static final float TAB_HEIGHT = 20f;
    static final float BODY_TOP = TAB_TOP + TAB_HEIGHT + 6f;
    static final float BODY_HEIGHT = 286f;

    static final float RIGHT_X = WorkshopLayout.RIGHT_X;

    static final float FOOTER_LINE_Y = WorkshopLayout.FOOTER_LINE;
    static final float ACTION_BUTTON_TOP = WorkshopLayout.BUTTON_TOP;
    static final float ACTION_BUTTON_HEIGHT = WorkshopLayout.BUTTON_HEIGHT;

    private static final int TAB_LIGHTS = 0;
    private static final int TAB_AMBIENT = 1;
    private static final int TAB_SMOKE = 2;
    private static final int TAB_PRESETS = 3;

    private static final int CARD_BG = MoonlightTheme.BG_CARD;
    private static final int CARD_BORDER = MoonlightTheme.BORDER_SUBTLE;
    private static final int TAB_BG = MoonlightTheme.BG_SUNKEN;
    private static final int TAB_ACTIVE_BG = MoonlightTheme.ACCENT_TITANIUM;
    private static final int TAB_HOVER_BG = 0x22FFFFFF;
    private static final int ACCENT_GREEN = MoonlightTheme.TELEMETRY_GREEN;
    private static final int ACCENT_AMBER = MoonlightTheme.TELEMETRY_AMBER;
    private static final int ACCENT_CYAN = MoonlightTheme.ACCENT_CYAN;

    private final VehicleGarageScreen screen;
    private final ComponentContext context;
    private final String instanceId;
    private DefView def;
    private InstView instance;
    private VehicleAppearance serverAppearance;
    private VehicleAppearance draft;

    private int activeTab = TAB_LIGHTS;
    private boolean editingAccentSlot;
    private boolean editingSecondaryAmbient;

    private final OreBox content;
    private final OreModal modal;
    private final TabStrip tabStrip;
    private final OreBox tabBody;
    private final List<OreWidget> tabChildren = new ArrayList<>();
    private final AppearancePreviewPanel previewPanel;
    private final String ambientKey;
    private final String smokeKey;
    private final WorkshopChrome chrome;
    private final OreButton resetAllButton;
    private final OreButton cancelButton;
    private final OreButton applyButton;

    // Live color editor widgets bound to the currently active target color
    private OreSlider redSlider;
    private OreSlider greenSlider;
    private OreSlider blueSlider;
    private OreTextField hexField;
    private ColorReadoutStrip colorReadout;
    private String lastSyncedHex = "";
    private boolean syncingControls;

    // Ambient controls
    private OreToggle ambientToggle;
    private OreSlider cycleSlider;
    private CycleValueLabel cycleLabel;

    // Smoke controls
    private OreToggle smokeToggle;

    // Presets tab name input
    private OreTextField presetNameField;

    VehicleAppearanceModal(VehicleGarageScreen screen, ComponentContext context, DefView def,
                           InstView instance) {
        this.screen = screen;
        this.context = context;
        this.def = def;
        this.instance = instance;
        this.instanceId = instance == null ? "" : instance.instanceId();
        this.serverAppearance = initialAppearance(instance, def);
        this.draft = serverAppearance;

        this.content = new OreBox(context);
        content.style().width(WIDTH).height(CONTENT_HEIGHT);

        this.chrome = new WorkshopChrome(context);
        GaragePlacement.place(chrome, 0f, 0f, WIDTH, CONTENT_HEIGHT);
        content.addChild(chrome);

        OreBox leftColumn = new OreBox(context);
        leftColumn.style().width(LEFT_WIDTH).height(AppearancePreviewPanel.HEIGHT).flexShrink(0f);

        this.tabStrip = new TabStrip(context);
        GaragePlacement.place(tabStrip, 0f, 0f, LEFT_WIDTH, TAB_HEIGHT);
        leftColumn.addChild(tabStrip);

        this.tabBody = new OreBox(context);
        GaragePlacement.place(tabBody, 0f, BODY_TOP - TAB_TOP, LEFT_WIDTH, BODY_HEIGHT);
        leftColumn.addChild(tabBody);

        this.ambientKey = VehicleKeyBindings.TOGGLE_AMBIENT_LIGHT_KEY.getTranslatedKeyMessage().getString();
        this.smokeKey = VehicleKeyBindings.TOGGLE_SMOKE_KEY.getTranslatedKeyMessage().getString();
        this.previewPanel = new AppearancePreviewPanel(context, ambientKey, smokeKey);
        this.previewPanel.style().width(AppearancePreviewPanel.WIDTH)
                .height(AppearancePreviewPanel.HEIGHT).flexShrink(0f);

        AppearanceWorkshopShellAotScene shell = new AppearanceWorkshopShellAotScene(
                () -> buildModalTitle(def))
                .slot("left-column", ctx -> leftColumn)
                .slot("right-panel", ctx -> previewPanel);
        VuePageBridge.Mounted shellMounted = WorkshopLayout.mount(shell.scene(), context);
        GaragePlacement.place(shellMounted.root(), 0f, 0f, WIDTH, CONTENT_HEIGHT);
        content.addChild(shellMounted.root());
        shell.sync(shellMounted.tree());

        String title = buildModalTitle(def);
        StudioModalFrame frame = new StudioModalFrame(context, title, content,
                WIDTH, HEIGHT, this::close);
        this.modal = new OreModal(context, new LiteralText(title), frame, WIDTH, HEIGHT);
        modal.setShowHeader(false);
        modal.setCloseOnBackdropClick(true);
        modal.setOnClose(screen::onModalClosed);

        this.resetAllButton = new OreButton(context, ButtonVariant.SECONDARY, ControlSize.MD,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.appearance.reset_all", "恢复原厂")),
                this::restoreAllFactory);
        this.cancelButton = new OreButton(context, ButtonVariant.SECONDARY, ControlSize.MD,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.appearance.cancel", "关闭")),
                this::close);
        this.applyButton = new OreButton(context, ButtonVariant.PRIMARY, ControlSize.MD,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.appearance.apply", "应用保存")),
                this::applyAppearance);
        GaragePlacement.button(resetAllButton, RIGHT_X, ACTION_BUTTON_TOP, 96f, ACTION_BUTTON_HEIGHT);
        GaragePlacement.button(cancelButton, RIGHT_X + 104f, ACTION_BUTTON_TOP, 96f,
                ACTION_BUTTON_HEIGHT);
        GaragePlacement.button(applyButton, RIGHT_X + 208f, ACTION_BUTTON_TOP, 96f,
                ACTION_BUTTON_HEIGHT);
        content.addChild(resetAllButton);
        content.addChild(cancelButton);
        content.addChild(applyButton);

        rebuildTabBody();
        refreshPreviewAndStatus();
    }

    private static VehicleAppearance initialAppearance(InstView instance, DefView def) {
        VehicleAppearance raw = instance == null || instance.appearance() == null
                ? VehicleAppearance.DEFAULT : instance.appearance();
        return raw.sanitize(vehicleType(def));
    }

    private static VehicleType vehicleType(DefView def) {
        return def != null && "GROUND".equals(def.type()) ? VehicleType.GROUND : VehicleType.AIR;
    }

    private boolean isAir() {
        return def != null && "AIR".equals(def.type());
    }

    private static String buildModalTitle(DefView def) {
        String base = GarageTexts.tr("flymetothemcoo.gui.appearance.workshop_title", "高级幻化工坊");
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
        releaseTextFocus();
        screen.closeModal(modal);
    }

    private void releaseTextFocus() {
        if (hexField != null) {
            hexField.setFocused(false);
        }
        if (presetNameField != null) {
            presetNameField.setFocused(false);
        }
    }

    /** Polls the live {@code #RRGGBB} field once per tick so typed/pasted hex updates immediately. */
    void poll() {
        if (hexField == null || syncingControls) {
            return;
        }
        String current = hexField.text();
        if (current == null || current.equals(lastSyncedHex)) {
            return;
        }
        lastSyncedHex = current;
        Integer parsed = parseHexColor(current);
        if (parsed != null) {
            applyTargetRgb(parsed, false);
        }
    }

    /** Server snapshot refresh; updates draft only when the authoritative server state changed. */
    void update(GuiStatePayload state) {
        if (state == null) {
            return;
        }
        InstView nextInstance = instanceId.isBlank() ? null
                : GarageViewLogic.findInstance(state.instances(), instanceId);
        DefView nextDef = nextInstance == null ? def
                : GarageViewLogic.findDef(state.defs(), nextInstance.defId());
        this.def = nextDef;
        this.instance = nextInstance;
        VehicleAppearance nextServer = initialAppearance(nextInstance, nextDef);
        if (nextInstance != null && !Objects.equals(serverAppearance, nextServer)) {
            serverAppearance = nextServer;
            draft = nextServer;
            rebuildTabBody();
        }
        refreshPreviewAndStatus();
    }

    private void selectTab(int tab) {
        int clamped = Math.max(TAB_LIGHTS, Math.min(TAB_PRESETS, tab));
        if (clamped == activeTab) {
            return;
        }
        activeTab = clamped;
        rebuildTabBody();
        refreshPreviewAndStatus();
    }

    private void addTabChild(OreWidget widget) {
        tabChildren.add(widget);
        tabBody.addChild(widget);
    }

    private void rebuildTabBody() {
        releaseTextFocus();
        for (OreWidget child : tabChildren) {
            tabBody.removeChild(child);
        }
        tabChildren.clear();
        redSlider = null;
        greenSlider = null;
        blueSlider = null;
        hexField = null;
        colorReadout = null;
        ambientToggle = null;
        cycleSlider = null;
        cycleLabel = null;
        smokeToggle = null;
        presetNameField = null;

        switch (activeTab) {
            case TAB_LIGHTS -> buildLightsTab();
            case TAB_AMBIENT -> buildAmbientTab();
            case TAB_SMOKE -> buildSmokeTab();
            case TAB_PRESETS -> buildPresetsTab();
            default -> buildLightsTab();
        }
        syncColorEditor();
    }

    // ---- Tab 0: Semantic Light Recoloring ----------------------------------------------------

    private void buildLightsTab() {
        LightSlotStrip slotStrip = new LightSlotStrip(context);
        GaragePlacement.place(slotStrip, 0f, 0f, LEFT_WIDTH, 48f);
        addTabChild(slotStrip);

        OreButton resetSlot = new OreButton(context, ButtonVariant.SECONDARY, ControlSize.SM,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.appearance.slot_reset",
                        "当前灯组恢复原厂")),
                this::resetCurrentLightSlot);
        GaragePlacement.button(resetSlot, LEFT_WIDTH - 108f, 54f, 108f, 18f);
        addTabChild(resetSlot);

        NoteBanner note = new NoteBanner(context,
                GarageTexts.tr("flymetothemcoo.gui.appearance.safety_lock_note",
                        "安全灯与航行灯锁定原厂色，不开放闪烁"));
        GaragePlacement.place(note, 0f, 57f, LEFT_WIDTH - 114f, 14f);
        addTabChild(note);

        buildColorEditor(80f, true);
    }

    private void resetCurrentLightSlot() {
        if (editingAccentSlot) {
            draft = new VehicleAppearance(draft.primaryLightRgb(), VehicleAppearance.DEFAULT_RGB,
                    draft.ambientEnabled(), draft.ambientMode(), draft.ambientPrimaryRgb(),
                    draft.ambientSecondaryRgb(), draft.ambientCycleSeconds(), draft.smokeEnabled(),
                    draft.smokeRgb());
        } else {
            draft = new VehicleAppearance(VehicleAppearance.DEFAULT_RGB, draft.accentLightRgb(),
                    draft.ambientEnabled(), draft.ambientMode(), draft.ambientPrimaryRgb(),
                    draft.ambientSecondaryRgb(), draft.ambientCycleSeconds(), draft.smokeEnabled(),
                    draft.smokeRgb());
        }
        syncColorEditor();
        refreshPreviewAndStatus();
    }

    // ---- Tab 1: Ground Chassis Ambient Underglow ---------------------------------------------

    private void buildAmbientTab() {
        if (isAir()) {
            GroundOnlyNotice notice = new GroundOnlyNotice(context);
            GaragePlacement.place(notice, 0f, 0f, LEFT_WIDTH, BODY_HEIGHT);
            addTabChild(notice);
            return;
        }

        ToggleCardHeader header = new ToggleCardHeader(context,
                GarageTexts.tr("flymetothemcoo.gui.appearance.ambient_toggle_title",
                        "底盘氛围灯"),
                GarageTexts.tr("flymetothemcoo.gui.appearance.ambient_toggle_sub",
                        "纯视觉柔光效果，驾驶中按 %s 一键开关", ambientKey));
        GaragePlacement.place(header, 0f, 0f, LEFT_WIDTH, 32f);
        addTabChild(header);

        ambientToggle = new OreToggle(context);
        ambientToggle.setOn(draft.ambientEnabled());
        ambientToggle.setOnChanged(on -> {
            if (syncingControls) {
                return;
            }
            draft = draft.withAmbientEnabled(on);
            rebuildTabBody();
            refreshPreviewAndStatus();
        });
        GaragePlacement.place(ambientToggle, LEFT_WIDTH - 36f, 8f, 28f, 15f);
        addTabChild(ambientToggle);

        AmbientModeStrip modeStrip = new AmbientModeStrip(context);
        GaragePlacement.place(modeStrip, 0f, 38f, LEFT_WIDTH, 24f);
        addTabChild(modeStrip);

        boolean animatedMode = draft.ambientMode() == AmbientLightMode.BREATHE
                || draft.ambientMode() == AmbientLightMode.RAINBOW
                || draft.ambientMode() == AmbientLightMode.DUAL_CYCLE;

        CycleRowBackdrop cycleBackdrop = new CycleRowBackdrop(context, animatedMode);
        GaragePlacement.place(cycleBackdrop, 0f, 68f, LEFT_WIDTH, 34f);
        addTabChild(cycleBackdrop);

        cycleSlider = new OreSlider(context, SliderMode.CONTINUOUS);
        cycleSlider.setValue(cycleToNorm(draft.ambientCycleSeconds()));
        cycleSlider.setEnabled(animatedMode);
        cycleSlider.setOnChanged(norm -> {
            if (syncingControls) {
                return;
            }
            float seconds = normToCycle(norm);
            draft = new VehicleAppearance(draft.primaryLightRgb(), draft.accentLightRgb(),
                    draft.ambientEnabled(), draft.ambientMode(), draft.ambientPrimaryRgb(),
                    draft.ambientSecondaryRgb(), seconds, draft.smokeEnabled(), draft.smokeRgb());
            if (cycleLabel != null) {
                cycleLabel.setSeconds(draft.ambientCycleSeconds(), animatedMode);
            }
            refreshPreviewAndStatus();
        });
        GaragePlacement.place(cycleSlider, 74f, 72f, 206f, 14f);
        addTabChild(cycleSlider);

        cycleLabel = new CycleValueLabel(context, draft.ambientCycleSeconds(), animatedMode);
        GaragePlacement.place(cycleLabel, 286f, 72f, 52f, 14f);
        addTabChild(cycleLabel);

        if (draft.ambientMode() == AmbientLightMode.RAINBOW) {
            RainbowInfoCard rainbowCard = new RainbowInfoCard(context);
            GaragePlacement.place(rainbowCard, 0f, 110f, LEFT_WIDTH, 168f);
            addTabChild(rainbowCard);
            return;
        }

        float pickerTop = 108f;
        if (draft.ambientMode() == AmbientLightMode.DUAL_CYCLE) {
            DualColorTargetStrip dualStrip = new DualColorTargetStrip(context);
            GaragePlacement.place(dualStrip, 0f, 108f, LEFT_WIDTH, 22f);
            addTabChild(dualStrip);
            pickerTop = 134f;
        }
        buildColorEditor(pickerTop, false);
    }

    // ---- Tab 2: AIR Performance Smoke --------------------------------------------------------

    private void buildSmokeTab() {
        if (!isAir()) {
            AirOnlyNotice notice = new AirOnlyNotice(context);
            GaragePlacement.place(notice, 0f, 0f, LEFT_WIDTH, BODY_HEIGHT);
            addTabChild(notice);
            return;
        }

        ToggleCardHeader header = new ToggleCardHeader(context,
                GarageTexts.tr("flymetothemcoo.gui.appearance.smoke_toggle_title", "航空表演拉烟"),
                GarageTexts.tr("flymetothemcoo.gui.appearance.smoke_toggle_sub",
                        "飞行中按 %s 一键开关，仅装端玩家可见", smokeKey));
        GaragePlacement.place(header, 0f, 0f, LEFT_WIDTH, 32f);
        addTabChild(header);

        smokeToggle = new OreToggle(context);
        smokeToggle.setOn(draft.smokeEnabled());
        smokeToggle.setOnChanged(on -> {
            if (syncingControls) {
                return;
            }
            draft = draft.withSmokeEnabled(on);
            refreshPreviewAndStatus();
        });
        GaragePlacement.place(smokeToggle, LEFT_WIDTH - 36f, 8f, 28f, 15f);
        addTabChild(smokeToggle);

        NoteBanner note = new NoteBanner(context,
                GarageTexts.tr("flymetothemcoo.gui.appearance.smoke_note",
                        "客户端体积扩散烟雾团，不向原版玩家发送粒子"));
        GaragePlacement.place(note, 0f, 40f, LEFT_WIDTH, 14f);
        addTabChild(note);

        buildColorEditor(62f, false);
    }

    // ---- Tab 3: Official / Pack Presets + 4 Local Custom Slots -------------------------------

    private void buildPresetsTab() {
        VehicleType type = vehicleType(def);
        boolean packPresets = def != null && !def.packAppearancePresets().isEmpty();
        List<AppearancePreset> official = packPresets
                ? def.packAppearancePresets()
                : OfficialAppearancePresets.forType(type);

        WorkshopPresetWidgets.SectionHeader officialHeader = new WorkshopPresetWidgets.SectionHeader(
                context,
                packPresets
                        ? GarageTexts.tr("flymetothemcoo.gui.preset.pack_title", "载具包专属预设")
                        : GarageTexts.tr("flymetothemcoo.gui.preset.official_title", "官方推荐预设"),
                packPresets
                        ? GarageTexts.tr("flymetothemcoo.gui.preset.badge_pack", "载具包")
                        : GarageTexts.tr("flymetothemcoo.gui.preset.badge_official", "预设"),
                "",
                packPresets ? ACCENT_CYAN : ACCENT_GREEN);
        GaragePlacement.place(officialHeader, 0f, WorkshopPresetWidgets.OFFICIAL_HEADER_Y,
                LEFT_WIDTH, WorkshopPresetWidgets.OFFICIAL_HEADER_H);
        addTabChild(officialHeader);

        List<WorkshopPresetWidgets.PresetCardItem> cardItems = new ArrayList<>(official.size());
        for (AppearancePreset preset : official) {
            VehicleAppearance sanitized = preset.appearance().sanitize(type);
            String title = resolvePresetText(preset.nameKey(), preset.fallbackName());
            String desc = resolvePresetText(preset.descKey(), preset.fallbackDesc());
            cardItems.add(new WorkshopPresetWidgets.PresetCardItem(
                    preset.id(), title, desc, sanitized.equals(draft),
                    appearanceSwatches(sanitized, isAir())));
        }
        WorkshopPresetWidgets.OfficialPresetGrid grid = new WorkshopPresetWidgets.OfficialPresetGrid(
                context, cardItems, idx -> {
                    if (idx >= 0 && idx < official.size()) {
                        draft = official.get(idx).appearance().sanitize(type);
                        rebuildTabBody();
                        refreshPreviewAndStatus();
                    }
                }, packPresets ? ACCENT_CYAN : ACCENT_GREEN);
        GaragePlacement.place(grid, 0f, WorkshopPresetWidgets.OFFICIAL_GRID_Y,
                LEFT_WIDTH, WorkshopPresetWidgets.OFFICIAL_GRID_H);
        addTabChild(grid);

        WorkshopPresetWidgets.SectionHeader customHeader = new WorkshopPresetWidgets.SectionHeader(
                context,
                GarageTexts.tr("flymetothemcoo.gui.preset.custom_title", "我的自定义槽位"),
                "",
                GarageTexts.tr("flymetothemcoo.gui.preset.custom_hint", "本地保存，可跨存档生效"),
                ACCENT_CYAN);
        GaragePlacement.place(customHeader, 0f, WorkshopPresetWidgets.CUSTOM_HEADER_Y,
                LEFT_WIDTH, WorkshopPresetWidgets.CUSTOM_HEADER_H);
        addTabChild(customHeader);

        WorkshopPresetWidgets.NameRowBackdrop nameRow = new WorkshopPresetWidgets.NameRowBackdrop(
                context,
                GarageTexts.tr("flymetothemcoo.gui.preset.name_label", "方案命名"),
                GarageTexts.tr("flymetothemcoo.gui.preset.name_hint", "存入时生效"));
        GaragePlacement.place(nameRow, 0f, WorkshopPresetWidgets.NAME_ROW_Y,
                LEFT_WIDTH, WorkshopPresetWidgets.NAME_ROW_H);
        addTabChild(nameRow);

        presetNameField = GarageContext.newTextField(context, InputValidation.TEXT,
                ClientPresetSlotStore.MAX_NAME_CHARS);
        GaragePlacement.place(presetNameField, WorkshopPresetWidgets.NAME_FIELD_X,
                WorkshopPresetWidgets.NAME_ROW_Y, WorkshopPresetWidgets.NAME_FIELD_W,
                WorkshopPresetWidgets.NAME_ROW_H);
        addTabChild(presetNameField);

        AppearanceSlot[] loaded = ClientPresetSlotStore.loadAppearanceSlots(type);
        List<WorkshopPresetWidgets.CustomSlotItem> slotItems = new ArrayList<>(
                ClientPresetSlotStore.SLOT_COUNT);
        for (int i = 0; i < ClientPresetSlotStore.SLOT_COUNT; i++) {
            AppearanceSlot slot = loaded[i];
            if (slot == null) {
                slotItems.add(new WorkshopPresetWidgets.CustomSlotItem(i, false, "", "", false,
                        null));
            } else {
                String label = slot.name().isBlank()
                        ? GarageTexts.tr("flymetothemcoo.gui.preset.default_slot_name",
                        "方案 %d", i + 1)
                        : slot.name();
                VehicleAppearance sanitized = slot.appearance().sanitize(type);
                slotItems.add(new WorkshopPresetWidgets.CustomSlotItem(i, true, label, "",
                        sanitized.equals(draft), appearanceSwatches(sanitized, isAir())));
            }
        }
        WorkshopPresetWidgets.CustomSlotListWidget slotList =
                new WorkshopPresetWidgets.CustomSlotListWidget(context, slotItems,
                        new WorkshopPresetWidgets.SlotActionHandler() {
                            @Override
                            public void onLoad(int slotIndex) {
                                loadAppearanceCustomSlot(slotIndex);
                            }

                            @Override
                            public void onSave(int slotIndex) {
                                saveAppearanceCustomSlot(slotIndex);
                            }

                            @Override
                            public void onClear(int slotIndex) {
                                clearAppearanceCustomSlot(slotIndex);
                            }
                        });
        GaragePlacement.place(slotList, 0f, WorkshopPresetWidgets.CUSTOM_LIST_Y,
                LEFT_WIDTH, WorkshopPresetWidgets.CUSTOM_LIST_H);
        addTabChild(slotList);
    }

    private void loadAppearanceCustomSlot(int slotIndex) {
        VehicleType type = vehicleType(def);
        AppearanceSlot[] slots = ClientPresetSlotStore.loadAppearanceSlots(type);
        if (slotIndex < 0 || slotIndex >= slots.length || slots[slotIndex] == null) {
            return;
        }
        draft = slots[slotIndex].appearance().sanitize(type);
        rebuildTabBody();
        refreshPreviewAndStatus();
    }

    private void saveAppearanceCustomSlot(int slotIndex) {
        VehicleType type = vehicleType(def);
        String rawName = presetNameField == null ? "" : presetNameField.text();
        String name = rawName == null || rawName.isBlank()
                ? GarageTexts.tr("flymetothemcoo.gui.preset.default_slot_name",
                "方案 %d", slotIndex + 1)
                : rawName.trim();
        try {
            ClientPresetSlotStore.saveAppearanceSlot(type, slotIndex, name, draft.sanitize(type));
            screen.showFeedback(GarageTexts.tr("flymetothemcoo.gui.preset.saved_slot",
                    "已存入自定义槽位 #%d：%s", slotIndex + 1, name), false);
            rebuildTabBody();
        } catch (IOException | IllegalArgumentException exception) {
            screen.showFeedback(GarageTexts.tr("flymetothemcoo.gui.preset.save_failed",
                    "保存槽位失败：%s", exception.getMessage()), true);
        }
    }

    private void clearAppearanceCustomSlot(int slotIndex) {
        VehicleType type = vehicleType(def);
        try {
            ClientPresetSlotStore.clearAppearanceSlot(type, slotIndex);
            screen.showFeedback(GarageTexts.tr("flymetothemcoo.gui.preset.cleared_slot",
                    "已清空自定义槽位 #%d", slotIndex + 1), false);
            rebuildTabBody();
        } catch (IOException | IllegalArgumentException exception) {
            screen.showFeedback(GarageTexts.tr("flymetothemcoo.gui.preset.clear_failed",
                    "清空槽位失败：%s", exception.getMessage()), true);
        }
    }

    private static int[] appearanceSwatches(VehicleAppearance appearance, boolean air) {
        int primary = appearance.primaryLightRgb();
        if (air) {
            int accent = appearance.accentLightRgb();
            int smoke = appearance.smokeEnabled() ? appearance.smokeRgb() : -1;
            return new int[] {primary, accent, smoke};
        }
        int ambient = appearance.ambientEnabled()
                && appearance.ambientMode() != AmbientLightMode.OFF
                ? appearance.ambientPrimaryRgb() : -1;
        return new int[] {primary, ambient, appearance.accentLightRgb()};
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

    // ---- Shared Palette + RGB + #RRGGBB Color Editor -----------------------------------------

    private void buildColorEditor(float topY, boolean showFactoryHint) {
        PaletteGrid palette = new PaletteGrid(context);
        // Preserve the same bottom baseline when a dual-colour selector reduces available space.
        float paletteHeight = topY <= 108f ? 72f : 60f;
        GaragePlacement.place(palette, 0f, topY, LEFT_WIDTH, paletteHeight);
        addTabChild(palette);

        float slidersTop = topY + paletteHeight + 6f;
        float readoutTop = BODY_HEIGHT - 20f;
        float step = (readoutTop - slidersTop) / 3f;
        RgbChannelBackdrop backdrop = new RgbChannelBackdrop(context, showFactoryHint, step);
        GaragePlacement.place(backdrop, 0f, slidersTop, LEFT_WIDTH, BODY_HEIGHT - slidersTop);
        addTabChild(backdrop);

        float first = slidersTop + (step - 14f) * 0.5f;
        redSlider = buildChannelSlider(first, 0);
        greenSlider = buildChannelSlider(first + step, 1);
        blueSlider = buildChannelSlider(first + 2f * step, 2);
        addTabChild(redSlider);
        addTabChild(greenSlider);
        addTabChild(blueSlider);

        colorReadout = new ColorReadoutStrip(context);
        GaragePlacement.place(colorReadout, 0f, readoutTop, LEFT_WIDTH - 104f, 20f);
        addTabChild(colorReadout);

        hexField = GarageContext.newTextField(context, InputValidation.SEARCH, 7);
        GaragePlacement.place(hexField, LEFT_WIDTH - 96f, readoutTop + 1f, 96f, 18f);
        addTabChild(hexField);
    }

    private OreSlider buildChannelSlider(float y, int channel) {
        OreSlider slider = new OreSlider(context, SliderMode.CONTINUOUS);
        slider.setOnChanged(norm -> {
            if (syncingControls) {
                return;
            }
            int current = currentEditingRgbOrFallback();
            int r = AppearanceColorMath.red(current);
            int g = AppearanceColorMath.green(current);
            int b = AppearanceColorMath.blue(current);
            int value = Math.max(0, Math.min(255, Math.round(norm * 255f)));
            if (channel == 0) {
                r = value;
            } else if (channel == 1) {
                g = value;
            } else {
                b = value;
            }
            applyTargetRgb((r << 16) | (g << 8) | b, true);
        });
        GaragePlacement.place(slider, 34f, y, 260f, 14f);
        return slider;
    }

    private int currentEditingRgbOrFallback() {
        return switch (activeTab) {
            case TAB_LIGHTS -> {
                int raw = editingAccentSlot ? draft.accentLightRgb() : draft.primaryLightRgb();
                if (raw >= 0) {
                    yield raw;
                }
                if (isAir()) {
                    yield editingAccentSlot ? 0xFFFFFF : 0xFFF6E4;
                }
                yield editingAccentSlot ? 0xD81C24 : 0xFFF2D6;
            }
            case TAB_AMBIENT -> editingSecondaryAmbient
                    && draft.ambientMode() == AmbientLightMode.DUAL_CYCLE
                    ? draft.ambientSecondaryRgb() : draft.ambientPrimaryRgb();
            case TAB_SMOKE -> draft.smokeRgb();
            default -> 0xFFFFFF;
        };
    }

    private boolean isCurrentSlotFactory() {
        if (activeTab != TAB_LIGHTS) {
            return false;
        }
        return editingAccentSlot
                ? draft.accentLightRgb() < 0
                : draft.primaryLightRgb() < 0;
    }

    private void applyTargetRgb(int rgb, boolean syncHexField) {
        int clean = rgb & 0xFFFFFF;
        switch (activeTab) {
            case TAB_LIGHTS -> {
                if (editingAccentSlot) {
                    draft = new VehicleAppearance(draft.primaryLightRgb(), clean,
                            draft.ambientEnabled(), draft.ambientMode(), draft.ambientPrimaryRgb(),
                            draft.ambientSecondaryRgb(), draft.ambientCycleSeconds(),
                            draft.smokeEnabled(), draft.smokeRgb());
                } else {
                    draft = new VehicleAppearance(clean, draft.accentLightRgb(),
                            draft.ambientEnabled(), draft.ambientMode(), draft.ambientPrimaryRgb(),
                            draft.ambientSecondaryRgb(), draft.ambientCycleSeconds(),
                            draft.smokeEnabled(), draft.smokeRgb());
                }
            }
            case TAB_AMBIENT -> {
                AmbientLightMode mode = draft.ambientMode() == AmbientLightMode.OFF
                        ? AmbientLightMode.STATIC : draft.ambientMode();
                boolean enabled = draft.ambientEnabled() || draft.ambientMode() == AmbientLightMode.OFF;
                if (editingSecondaryAmbient && mode == AmbientLightMode.DUAL_CYCLE) {
                    draft = new VehicleAppearance(draft.primaryLightRgb(), draft.accentLightRgb(),
                            enabled, mode, draft.ambientPrimaryRgb(), clean,
                            draft.ambientCycleSeconds(), draft.smokeEnabled(), draft.smokeRgb());
                } else {
                    draft = new VehicleAppearance(draft.primaryLightRgb(), draft.accentLightRgb(),
                            enabled, mode, clean, draft.ambientSecondaryRgb(),
                            draft.ambientCycleSeconds(), draft.smokeEnabled(), draft.smokeRgb());
                }
                if (ambientToggle != null) {
                    syncingControls = true;
                    ambientToggle.setOn(draft.ambientEnabled());
                    syncingControls = false;
                }
            }
            case TAB_SMOKE -> {
                if (isAir()) {
                    draft = new VehicleAppearance(draft.primaryLightRgb(), draft.accentLightRgb(),
                            draft.ambientEnabled(), draft.ambientMode(), draft.ambientPrimaryRgb(),
                            draft.ambientSecondaryRgb(), draft.ambientCycleSeconds(),
                            draft.smokeEnabled(), clean);
                }
            }
            default -> {
            }
        }
        syncColorEditor(syncHexField);
        refreshPreviewAndStatus();
    }

    private void syncColorEditor() {
        syncColorEditor(true);
    }

    private void syncColorEditor(boolean updateHexText) {
        syncingControls = true;
        try {
            int rgb = currentEditingRgbOrFallback();
            if (redSlider != null) {
                redSlider.setValue(AppearanceColorMath.red(rgb) / 255f);
            }
            if (greenSlider != null) {
                greenSlider.setValue(AppearanceColorMath.green(rgb) / 255f);
            }
            if (blueSlider != null) {
                blueSlider.setValue(AppearanceColorMath.blue(rgb) / 255f);
            }
            if (colorReadout != null) {
                colorReadout.setColor(rgb, isCurrentSlotFactory());
            }
            if (hexField != null && updateHexText) {
                String formatted = AppearancePreviewPanel.formatHex(rgb);
                lastSyncedHex = formatted;
                hexField.setText(formatted);
            }
        } finally {
            syncingControls = false;
        }
    }

    private void restoreAllFactory() {
        draft = VehicleAppearance.DEFAULT;
        editingSecondaryAmbient = false;
        rebuildTabBody();
        refreshPreviewAndStatus();
    }

    private void applyAppearance() {
        if (instance == null || instanceId.isBlank()) {
            return;
        }
        VehicleAppearance sanitized = draft.sanitize(vehicleType(def));
        if (screen.applyAppearance(instanceId, sanitized)) {
            serverAppearance = sanitized;
            draft = sanitized;
            refreshPreviewAndStatus();
        }
    }

    private void refreshPreviewAndStatus() {
        previewPanel.setState(isAir(), draft);
        boolean dirty = !Objects.equals(draft, serverAppearance);
        boolean hasInstance = instance != null && !instanceId.isBlank();
        applyButton.setEnabled(hasInstance && dirty);
        resetAllButton.setEnabled(hasInstance && !draft.isDefault());
        chrome.setStatus(dirty);
    }

    static float cycleToNorm(float seconds) {
        float min = VehicleAppearance.MIN_AMBIENT_CYCLE_SECONDS;
        float max = VehicleAppearance.MAX_AMBIENT_CYCLE_SECONDS;
        return Math.max(0f, Math.min(1f, (seconds - min) / (max - min)));
    }

    static float normToCycle(float norm) {
        float min = VehicleAppearance.MIN_AMBIENT_CYCLE_SECONDS;
        float max = VehicleAppearance.MAX_AMBIENT_CYCLE_SECONDS;
        float raw = min + Math.max(0f, Math.min(1f, norm)) * (max - min);
        return Math.round(raw * 10f) / 10f;
    }

    /** Parses {@code #RRGGBB} or {@code RRGGBB}; returns {@code null} on incomplete/invalid input. */
    static Integer parseHexColor(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("#")) {
            trimmed = trimmed.substring(1);
        }
        if (trimmed.length() != 6) {
            return null;
        }
        try {
            return Integer.parseInt(trimmed, 16) & 0xFFFFFF;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    // ---- Custom hand-crafted HiOre widgets ---------------------------------------------------

    private final class WorkshopChrome extends GarageWidget {
        private boolean dirty;

        WorkshopChrome(ComponentContext context) {
            super(context);
        }

        void setStatus(boolean dirty) {
            this.dirty = dirty;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            float x = bounds().x();
            float y = bounds().y();
            rect(ctx, x + LEFT_X, y + FOOTER_LINE_Y, WIDTH - 2f * LEFT_X, 1f,
                    MoonlightTheme.BORDER_SUBTLE);
            // Left footer status: anti-aliased HiOre circle indicator avoids missing Unicode glyphs
            // such as U+2713 (CHECK MARK) in HarmonyOS Sans.
            int dotColor = dirty ? ACCENT_AMBER : ACCENT_GREEN;
            ctx.submitCircle(x + LEFT_X + 4f, y + ACTION_BUTTON_TOP + ACTION_BUTTON_HEIGHT * 0.5f,
                    2.8f, dotColor, 0, 0f);
            String statusText = dirty
                    ? GarageTexts.tr("flymetothemcoo.gui.appearance.status_dirty",
                            "有未保存的外观更改")
                    : GarageTexts.tr("flymetothemcoo.gui.appearance.status_synced",
                            "当前外观已与服务端同步");
            text(ctx, statusText, x + 22f,
                    centeredTop(y + ACTION_BUTTON_TOP, ACTION_BUTTON_HEIGHT, TypeRole.CAPTION),
                    TypeRole.CAPTION, dirty ? ACCENT_AMBER : MUTED);
        }
    }

    private final class TabStrip extends GarageWidget {
        private int hovered = -1;

        TabStrip(ComponentContext context) {
            super(context);
        }

        @Override
        public boolean contains(float x, float y) {
            return x >= bounds().x() && x <= bounds().right()
                    && y >= bounds().y() && y <= bounds().bottom();
        }

        @Override
        public boolean pointerMove(float x, float y) {
            hovered = indexAt(x, y);
            return hovered >= 0;
        }

        @Override
        public boolean pointerDown(float x, float y) {
            int idx = indexAt(x, y);
            if (idx >= 0) {
                selectTab(idx);
                return true;
            }
            return false;
        }

        private int indexAt(float px, float py) {
            if (!contains(px, py)) {
                return -1;
            }
            float w = (bounds().width() - 12f) / 4f;
            for (int i = 0; i < 4; i++) {
                float tx = bounds().x() + i * (w + 4f);
                if (px >= tx && px <= tx + w) {
                    return i;
                }
            }
            return -1;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            String[] labels = {
                    GarageTexts.tr("flymetothemcoo.gui.appearance.tab.lights", "灯光改色"),
                    GarageTexts.tr("flymetothemcoo.gui.appearance.tab.ambient", "底盘氛围灯"),
                    GarageTexts.tr("flymetothemcoo.gui.appearance.tab.smoke", "表演拉烟"),
                    GarageTexts.tr("flymetothemcoo.gui.preset.tab", "预设方案")
            };
            float x = bounds().x();
            float y = bounds().y();
            float w = (bounds().width() - 12f) / 4f;
            float h = bounds().height();
            for (int i = 0; i < 4; i++) {
                float tx = x + i * (w + 4f);
                boolean active = i == activeTab;
                boolean hover = i == hovered;
                boolean dim = (i == TAB_SMOKE && !isAir()) || (i == TAB_AMBIENT && isAir());
                int bg = active ? TAB_ACTIVE_BG : hover ? 0x26FFFFFF : TAB_BG;
                ctx.submitSdfRect(rect(tx, y, w, h), bg, h * 0.5f, 0f);
                int textColor = active ? MoonlightTheme.TEXT_ON_TITANIUM
                        : dim ? TEXT_DISABLED : TEXT_SECONDARY;
                textCentered(ctx, labels[i], tx + w * 0.5f, centeredTop(y, h, TypeRole.CAPTION),
                        TypeRole.CAPTION, textColor);
            }
        }
    }

    private final class LightSlotStrip extends GarageWidget {
        private int hovered = -1;

        LightSlotStrip(ComponentContext context) {
            super(context);
        }

        @Override
        public boolean contains(float x, float y) {
            return x >= bounds().x() && x <= bounds().right()
                    && y >= bounds().y() && y <= bounds().bottom();
        }

        @Override
        public boolean pointerMove(float x, float y) {
            hovered = slotAt(x, y);
            return hovered >= 0;
        }

        @Override
        public boolean pointerDown(float x, float y) {
            int idx = slotAt(x, y);
            if (idx >= 0) {
                editingAccentSlot = idx == 1;
                syncColorEditor();
                return true;
            }
            return false;
        }

        private int slotAt(float px, float py) {
            if (!contains(px, py)) {
                return -1;
            }
            float half = (bounds().width() - 8f) * 0.5f;
            if (px <= bounds().x() + half) {
                return 0;
            }
            if (px >= bounds().x() + half + 8f) {
                return 1;
            }
            return -1;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            float x = bounds().x();
            float y = bounds().y();
            float w = (bounds().width() - 8f) * 0.5f;
            float h = bounds().height();

            String primaryName = isAir()
                    ? GarageTexts.tr("flymetothemcoo.gui.appearance.slot_landing", "着陆与主灯")
                    : GarageTexts.tr("flymetothemcoo.gui.appearance.slot_headlight", "前大灯");
            String accentName = isAir()
                    ? GarageTexts.tr("flymetothemcoo.gui.appearance.slot_strobe", "频闪防撞灯")
                    : GarageTexts.tr("flymetothemcoo.gui.appearance.slot_taillight", "尾灯示宽");

            renderSlotCard(ctx, x, y, w, h, 0, !editingAccentSlot, primaryName,
                    draft.primaryLightRgb(), isAir() ? 0xFFF6E4 : 0xFFF2D6);
            renderSlotCard(ctx, x + w + 8f, y, w, h, 1, editingAccentSlot, accentName,
                    draft.accentLightRgb(), isAir() ? 0xFFFFFF : 0xD81C24);
        }

        private void renderSlotCard(IRenderContext ctx, float x, float y, float w, float h,
                                    int idx, boolean selected, String title, int rgb,
                                    int factoryRgb) {
            int bg = selected ? TAB_ACTIVE_BG : hovered == idx ? TAB_HOVER_BG : CARD_BG;
            roundedPanel(ctx, x, y, w, h, MoonlightTheme.RADIUS_MD, bg,
                    selected ? MoonlightTheme.BORDER_HOVER : CARD_BORDER);
            boolean custom = rgb >= 0;
            int displayRgb = custom ? rgb : factoryRgb;
            roundedPanel(ctx, x + 10f, y + (h - 24f) * 0.5f, 24f, 24f, 6f,
                    0xFF000000 | (displayRgb & 0xFFFFFF), selected ? 0x66101218 : 0x80FFFFFF);
            text(ctx, title, x + 42f, y + 11f, TypeRole.BODY,
                    selected ? MoonlightTheme.TEXT_ON_TITANIUM : TEXT_PRIMARY);
            String sub = custom
                    ? AppearancePreviewPanel.formatHex(rgb)
                    : GarageTexts.tr("flymetothemcoo.gui.appearance.factory", "原厂色");
            text(ctx, sub, x + 42f, y + 27f, TypeRole.CAPTION,
                    selected ? 0xFF384152 : custom ? 0xFF79E6AC : MUTED);
        }
    }

    private final class AmbientModeStrip extends GarageWidget {
        private final AmbientLightMode[] modes = {
                AmbientLightMode.STATIC, AmbientLightMode.BREATHE,
                AmbientLightMode.RAINBOW, AmbientLightMode.DUAL_CYCLE
        };
        private int hovered = -1;

        AmbientModeStrip(ComponentContext context) {
            super(context);
        }

        @Override
        public boolean contains(float x, float y) {
            return x >= bounds().x() && x <= bounds().right()
                    && y >= bounds().y() && y <= bounds().bottom();
        }

        @Override
        public boolean pointerMove(float x, float y) {
            hovered = indexAt(x, y);
            return hovered >= 0;
        }

        @Override
        public boolean pointerDown(float x, float y) {
            int idx = indexAt(x, y);
            if (idx >= 0) {
                AmbientLightMode chosen = modes[idx];
                draft = new VehicleAppearance(draft.primaryLightRgb(), draft.accentLightRgb(),
                        true, chosen, draft.ambientPrimaryRgb(), draft.ambientSecondaryRgb(),
                        draft.ambientCycleSeconds(), draft.smokeEnabled(), draft.smokeRgb());
                if (chosen != AmbientLightMode.DUAL_CYCLE) {
                    editingSecondaryAmbient = false;
                }
                rebuildTabBody();
                refreshPreviewAndStatus();
                return true;
            }
            return false;
        }

        private int indexAt(float px, float py) {
            if (!contains(px, py)) {
                return -1;
            }
            float w = (bounds().width() - 12f) / 4f;
            for (int i = 0; i < 4; i++) {
                float mx = bounds().x() + i * (w + 4f);
                if (px >= mx && px <= mx + w) {
                    return i;
                }
            }
            return -1;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            float x = bounds().x();
            float y = bounds().y();
            float w = (bounds().width() - 12f) / 4f;
            float h = bounds().height();
            for (int i = 0; i < 4; i++) {
                float mx = x + i * (w + 4f);
                boolean active = draft.ambientMode() == modes[i];
                int bg = active ? TAB_ACTIVE_BG : hovered == i ? TAB_HOVER_BG : CARD_BG;
                ctx.submitSdfRect(rect(mx, y, w, h), bg, h * 0.5f, 0f);
                textCentered(ctx, AppearancePreviewPanel.modeShortLabel(modes[i]),
                        mx + w * 0.5f, centeredTop(y, h, TypeRole.LABEL), TypeRole.LABEL,
                        active ? MoonlightTheme.TEXT_ON_TITANIUM : TEXT_SECONDARY);
            }
        }
    }

    private final class DualColorTargetStrip extends GarageWidget {
        private int hovered = -1;

        DualColorTargetStrip(ComponentContext context) {
            super(context);
        }

        @Override
        public boolean contains(float x, float y) {
            return x >= bounds().x() && x <= bounds().right()
                    && y >= bounds().y() && y <= bounds().bottom();
        }

        @Override
        public boolean pointerMove(float x, float y) {
            hovered = indexAt(x, y);
            return hovered >= 0;
        }

        @Override
        public boolean pointerDown(float x, float y) {
            int idx = indexAt(x, y);
            if (idx >= 0) {
                editingSecondaryAmbient = idx == 1;
                syncColorEditor();
                return true;
            }
            return false;
        }

        private int indexAt(float px, float py) {
            if (!contains(px, py)) {
                return -1;
            }
            float half = (bounds().width() - 6f) * 0.5f;
            if (px <= bounds().x() + half) {
                return 0;
            }
            if (px >= bounds().x() + half + 6f) {
                return 1;
            }
            return -1;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            float x = bounds().x();
            float y = bounds().y();
            float w = (bounds().width() - 6f) * 0.5f;
            float h = bounds().height();
            renderDualButton(ctx, x, y, w, h, 0, !editingSecondaryAmbient,
                    GarageTexts.tr("flymetothemcoo.gui.appearance.dual_primary", "主色 A"),
                    draft.ambientPrimaryRgb());
            renderDualButton(ctx, x + w + 6f, y, w, h, 1, editingSecondaryAmbient,
                    GarageTexts.tr("flymetothemcoo.gui.appearance.dual_secondary", "副色 B"),
                    draft.ambientSecondaryRgb());
        }

        private void renderDualButton(IRenderContext ctx, float x, float y, float w, float h,
                                      int idx, boolean selected, String label, int rgb) {
            roundedPanel(ctx, x, y, w, h, 8f,
                    selected ? TAB_ACTIVE_BG : hovered == idx ? TAB_HOVER_BG : CARD_BG, CARD_BORDER);
            roundedPanel(ctx, x + 6f, y + 5f, 12f, 12f, 4f, 0xFF000000 | (rgb & 0xFFFFFF),
                    selected ? 0x66101218 : 0x80FFFFFF);
            text(ctx, label + "  " + AppearancePreviewPanel.formatHex(rgb), x + 24f,
                    centeredTop(y, h, TypeRole.CAPTION), TypeRole.CAPTION,
                    selected ? MoonlightTheme.TEXT_ON_TITANIUM : TEXT_SECONDARY);
        }
    }

    private final class PaletteGrid extends GarageWidget {
        private static final int COLS = 8;
        private static final int ROWS = 2;
        private int hovered = -1;

        PaletteGrid(ComponentContext context) {
            super(context);
        }

        @Override
        public boolean contains(float x, float y) {
            return x >= bounds().x() && x <= bounds().right()
                    && y >= bounds().y() && y <= bounds().bottom();
        }

        @Override
        public boolean pointerMove(float x, float y) {
            hovered = indexAt(x, y);
            return hovered >= 0;
        }

        @Override
        public boolean pointerDown(float x, float y) {
            int idx = indexAt(x, y);
            if (idx >= 0 && idx < VanillaDyePalette.ALL.size()) {
                applyTargetRgb(VanillaDyePalette.ALL.get(idx).rgb(), true);
                return true;
            }
            return false;
        }

        private int indexAt(float px, float py) {
            float x0 = bounds().x() + 6f;
            float y0 = bounds().y() + 18f;
            float gap = 4f;
            float cellW = (bounds().width() - 12f - gap * (COLS - 1)) / COLS;
            float cellH = (bounds().height() - 24f - gap) * 0.5f;
            for (int r = 0; r < ROWS; r++) {
                float cy = y0 + r * (cellH + gap);
                if (py < cy || py > cy + cellH) {
                    continue;
                }
                for (int c = 0; c < COLS; c++) {
                    float cx = x0 + c * (cellW + gap);
                    if (px >= cx && px <= cx + cellW) {
                        return r * COLS + c;
                    }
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
            roundedPanel(ctx, x, y, w, h, MoonlightTheme.RADIUS_MD, CARD_BG, CARD_BORDER);
            text(ctx, GarageTexts.tr("flymetothemcoo.gui.appearance.palette_title",
                    "原版 16 色快捷预设"), x + 6f, y + 4f, TypeRole.CAPTION, MUTED);

            List<VanillaDyePalette.DyeColor> colors = VanillaDyePalette.ALL;
            int activeRgb = isCurrentSlotFactory() ? -1 : currentEditingRgbOrFallback();
            float x0 = x + 6f;
            float y0 = y + 18f;
            float gap = 4f;
            float cellW = (w - 12f - gap * (COLS - 1)) / COLS;
            float cellH = (bounds().height() - 24f - gap) * 0.5f;
            for (int i = 0; i < colors.size(); i++) {
                int r = i / COLS;
                int c = i % COLS;
                float cx = x0 + c * (cellW + gap);
                float cy = y0 + r * (cellH + gap);
                int rgb = colors.get(i).rgb();
                boolean selected = activeRgb == rgb;
                if (selected) {
                    ctx.submitSdfRect(rect(cx - 1f, cy - 1f, cellW + 2f, cellH + 2f), WHITE, 5f, 0f);
                }
                roundedPanel(ctx, cx, cy, cellW, cellH, 4f, 0xFF000000 | rgb,
                        hovered == i && !selected ? WHITE : 0xB0131620);
            }
        }
    }

    private final class RgbChannelBackdrop extends GarageWidget {
        private final boolean showFactoryHint;
        private final float step;

        RgbChannelBackdrop(ComponentContext context, boolean showFactoryHint, float step) {
            super(context);
            this.step = step;
            this.showFactoryHint = showFactoryHint;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            float x = bounds().x();
            float y = bounds().y();
            int rgb = currentEditingRgbOrFallback();
            int r = AppearanceColorMath.red(rgb);
            int g = AppearanceColorMath.green(rgb);
            int b = AppearanceColorMath.blue(rgb);

            float first = y + (step - 14f) * 0.5f;
            renderChannelLabel(ctx, x, first, "R", 0xFFFF6569, r);
            renderChannelLabel(ctx, x, first + step, "G", 0xFF46DC91, g);
            renderChannelLabel(ctx, x, first + 2f * step, "B", 0xFF64A5FF, b);
            if (showFactoryHint && isCurrentSlotFactory()) {
                text(ctx, GarageTexts.tr("flymetothemcoo.gui.appearance.factory_tag", "原厂"),
                        x + LEFT_WIDTH - 130f, centeredTop(bounds().bottom() - 20f, 20f, TypeRole.CAPTION),
                        TypeRole.CAPTION, MUTED);
            }
        }

        private void renderChannelLabel(IRenderContext ctx, float x, float y, String tag,
                                        int badgeColor, int value) {
            ctx.submitCircle(x + 7f, y + 7f, 4f, badgeColor, 0, 0f);
            float top = centeredTop(y, 14f, TypeRole.CAPTION);
            text(ctx, tag, x + 16f, top, TypeRole.CAPTION, TEXT_SECONDARY);
            textCentered(ctx, Integer.toString(value), x + 318f, top, TypeRole.CAPTION, TEXT_PRIMARY);
        }
    }

    private static final class ColorReadoutStrip extends GarageWidget {
        private int rgb = 0xFFFFFF;
        private boolean factory;

        ColorReadoutStrip(ComponentContext context) {
            super(context);
        }

        void setColor(int rgb, boolean factory) {
            this.rgb = rgb & 0xFFFFFF;
            this.factory = factory;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            float x = bounds().x();
            float y = bounds().y();
            roundedPanel(ctx, x + 2f, y + 2f, 34f, 16f, 5f, 0xFF000000 | rgb,
                    factory ? 0xFF6B7280 : WHITE);
            String caption = factory
                    ? GarageTexts.tr("flymetothemcoo.gui.appearance.hex_factory",
                            "当前使用原厂色（调色即覆盖）")
                    : GarageTexts.tr("flymetothemcoo.gui.appearance.hex_label",
                            "RGB 自由调色 / Hex");
            text(ctx, caption, x + 42f, centeredTop(y, bounds().height(), TypeRole.CAPTION),
                    TypeRole.CAPTION, MUTED);
        }
    }

    private static final class ToggleCardHeader extends GarageWidget {
        private final String title;
        private final String subtitle;

        ToggleCardHeader(ComponentContext context, String title, String subtitle) {
            super(context);
            this.title = title;
            this.subtitle = subtitle;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            float x = bounds().x();
            float y = bounds().y();
            roundedPanel(ctx, x, y, bounds().width(), bounds().height(), 8f, CARD_BG, CARD_BORDER);
            text(ctx, title, x + 8f, y + 4f, TypeRole.BODY, TEXT_PRIMARY);
            text(ctx, subtitle, x + 8f, y + 18f, TypeRole.CAPTION, MUTED);
        }
    }

    private static final class CycleRowBackdrop extends GarageWidget {
        private final boolean active;

        CycleRowBackdrop(ComponentContext context, boolean active) {
            super(context);
            this.active = active;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            float x = bounds().x();
            float y = bounds().y();
            roundedPanel(ctx, x, y, bounds().width(), bounds().height(), 8f, CARD_BG, CARD_BORDER);
            text(ctx, GarageTexts.tr("flymetothemcoo.gui.appearance.cycle_label", "渐变周期"),
                    x + 8f, y + 5f, TypeRole.CAPTION, active ? TEXT_PRIMARY : TEXT_DISABLED);
            text(ctx, GarageTexts.tr("flymetothemcoo.gui.appearance.cycle_guard",
                    "平滑周期限制 2.0s–8.0s（防闪烁上限）"),
                    x + 8f, y + 20f, TypeRole.CAPTION, TEXT_DISABLED);
        }
    }

    private static final class CycleValueLabel extends GarageWidget {
        private float seconds;
        private boolean active;

        CycleValueLabel(ComponentContext context, float seconds, boolean active) {
            super(context);
            this.seconds = seconds;
            this.active = active;
        }

        void setSeconds(float seconds, boolean active) {
            this.seconds = seconds;
            this.active = active;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            String value = active
                    ? String.format(Locale.ROOT, "%.1f s", seconds)
                    : GarageTexts.tr("flymetothemcoo.gui.appearance.cycle_na", "常亮");
            textCentered(ctx, value, bounds().x() + bounds().width() * 0.5f,
                    centeredTop(bounds().y(), bounds().height(), TypeRole.CAPTION),
                    TypeRole.CAPTION, active ? ACCENT_CYAN : TEXT_DISABLED);
        }
    }

    private static final class RainbowInfoCard extends GarageWidget {
        RainbowInfoCard(ComponentContext context) {
            super(context);
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            float x = bounds().x();
            float y = bounds().y();
            float w = bounds().width();
            float h = bounds().height();
            roundedPanel(ctx, x, y, w, h, MoonlightTheme.RADIUS_MD, CARD_BG, CARD_BORDER);
            // Smooth rainbow gradient preview bar
            int steps = 48;
            float barX = x + 16f;
            float barW = w - 32f;
            float segW = barW / steps;
            for (int i = 0; i < steps; i++) {
                int rgb = AppearanceColorMath.hsvToRgb(i / (float) steps, 0.85f, 1.0f);
                rect(ctx, barX + i * segW, y + 36f, segW + 0.5f, 14f, 0xFF000000 | rgb);
            }
            outline(ctx, barX, y + 36f, barW, 14f, 1f, 0xFF4A505E);
            textCentered(ctx, GarageTexts.tr("flymetothemcoo.gui.appearance.rainbow_title",
                    "彩虹平滑流光"), x + w * 0.5f, y + 66f, TypeRole.BODY, TEXT_PRIMARY);
            textCentered(ctx, GarageTexts.tr("flymetothemcoo.gui.appearance.rainbow_desc",
                    "自动按上方周期连续循环全色相，无需手动选色"),
                    x + w * 0.5f, y + 86f, TypeRole.CAPTION, MUTED);
            textCentered(ctx, GarageTexts.tr("flymetothemcoo.gui.appearance.rainbow_sub",
                    "如需指定主副双色平滑过渡，可切换「双色」模式"),
                    x + w * 0.5f, y + 104f, TypeRole.CAPTION, TEXT_DISABLED);
        }
    }

    private static final class AirOnlyNotice extends GarageWidget {
        AirOnlyNotice(ComponentContext context) {
            super(context);
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            float x = bounds().x();
            float y = bounds().y();
            float w = bounds().width();
            float h = bounds().height();
            roundedPanel(ctx, x, y, w, h, MoonlightTheme.RADIUS_MD, CARD_BG, CARD_BORDER);
            textCentered(ctx, GarageTexts.tr("flymetothemcoo.gui.appearance.air_only_title",
                    "仅飞行载具支持表演拉烟"), x + w * 0.5f, y + 108f, TypeRole.BODY, TEXT_PRIMARY);
            textCentered(ctx, GarageTexts.tr("flymetothemcoo.gui.appearance.air_only_desc",
                    "地面载具仅可设置「灯光改色」与「底盘氛围灯」"),
                    x + w * 0.5f, y + 128f, TypeRole.CAPTION, MUTED);
        }
    }

    private static final class GroundOnlyNotice extends GarageWidget {
        GroundOnlyNotice(ComponentContext context) {
            super(context);
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            float x = bounds().x();
            float y = bounds().y();
            float w = bounds().width();
            float h = bounds().height();
            roundedPanel(ctx, x, y, w, h, MoonlightTheme.RADIUS_MD, CARD_BG, CARD_BORDER);
            textCentered(ctx, GarageTexts.tr("flymetothemcoo.gui.appearance.ground_only_title",
                    "仅地面载具支持底盘氛围灯"), x + w * 0.5f, y + 108f, TypeRole.BODY, TEXT_PRIMARY);
            textCentered(ctx, GarageTexts.tr("flymetothemcoo.gui.appearance.ground_only_desc",
                    "飞行载具仅可设置「灯光改色」与「表演拉烟」"),
                    x + w * 0.5f, y + 128f, TypeRole.CAPTION, MUTED);
        }
    }

    private static final class NoteBanner extends GarageWidget {
        private final String message;

        NoteBanner(ComponentContext context, String message) {
            super(context);
            this.message = message;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            text(ctx, message, bounds().x() + 2f, centeredTop(bounds().y(), bounds().height(), TypeRole.CAPTION),
                    TypeRole.CAPTION, MUTED);
        }
    }
}
