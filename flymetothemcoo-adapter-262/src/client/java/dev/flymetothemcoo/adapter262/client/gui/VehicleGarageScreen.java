package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.config.ClientSettings;
import dev.flymetothemcoo.adapter262.client.gui.preview.FlyMeModelPreviewRenderer;
import dev.flymetothemcoo.adapter262.client.net.ClientGuiState;
import dev.flymetothemcoo.adapter262.client.net.ClientPackLangOverlay;
import dev.flymetothemcoo.adapter262.appearance.AppearanceAddonBridge;
import dev.flymetothemcoo.adapter262.appearance.AppearanceViewMapper;
import dev.flymetothemcoo.adapter262.tuning.AirTuningAddonBridge;
import dev.flymetothemcoo.adapter262.tuning.AirTuningViewMapper;
import dev.flymetothemcoo.adapter262.tuning.GroundTuningAddonBridge;
import dev.flymetothemcoo.adapter262.tuning.GroundTuningViewMapper;
import dev.flymetothemcoo.api.AirTuningAddon;
import dev.flymetothemcoo.api.AirTuningContext;
import dev.flymetothemcoo.api.AppearanceAddon;
import dev.flymetothemcoo.api.AppearanceContext;
import dev.flymetothemcoo.api.FlyMeApi;
import dev.flymetothemcoo.api.GroundTuningAddon;
import dev.flymetothemcoo.api.GroundTuningContext;
import dev.flymetothemcoo.core.gui.GarageViewLogic;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.GuiStatePayload;
import dev.flymetothemcoo.core.net.VehicleViews.DefView;
import dev.flymetothemcoo.core.net.VehicleViews.InstView;
import dev.flymetothemcoo.core.ResultCode;
import dev.flymetothemcoo.core.VehicleToggle;
import dev.flymetothemcoo.core.appearance.VehicleAppearance;
import dev.flymetothemcoo.core.physics.VehicleTuning;
import dev.flymetothemcoo.core.input.ModalInputGuard;
import dev.hiore.adapter262.Fabric26InputBridge;
import dev.hiore.adapter262.HiOreHost;
import dev.hiore.adapter262.HiOreModHubScreen;
import dev.hiore.adapter262.OreFonts;
import dev.hiore.api.FitPolicy;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.OreModal;
import dev.hiore.components.OrePageTurn;
import dev.hiore.components.OrePageTurn.Direction;
import dev.hiore.components.OreWidget;
import dev.hiore.components.OverlayManager;
import dev.hiore.components.platform.IInputEvent;
import dev.hiore.components.platform.IInputSink;
import dev.hiore.components.scene.SceneBuilder;
import dev.hiore.components.scene.SceneModel;
import dev.hiore.core.anim.Easings;
import dev.hiore.theme.LayerTransition;
import dev.hiore.theme.Motion;
import dev.hiore.theme.PageTransition;
import dev.hiore.theme.Space;
import dev.hiore.theme.ColorRole;
import java.util.List;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * Eight-screen garage shell: 880×495 CONTAIN scene, shared title/tab strip, three tab pages and
 * the modal stack (list → unlock L2, maintenance, stats) plus the HiOre cross-mod drawer.
 *
 * <p>State refreshes call {@link #updateState(GuiStatePayload)} in place; the screen and any open
 * modal are never rebuilt, so search text, selection and the overlay stack survive every response
 * from the server.</p>
 */
public final class VehicleGarageScreen extends Screen {
    private static final String MOD_SWITCHER_ID = "flymetothemcoo:garage";
    /** One mouse click is DOWN + UP in the same frame; two ticks cover the whole cycle. */
    private static final int MODAL_CLOSE_GUARD_TICKS = 2;
    /** HiOre frameless scene canvas and fit policy used to map floating islands and banners. */
    static final float SCENE_WIDTH = 880f;
    static final float SCENE_HEIGHT = 495f;
    private static final float SCENE_FIT_MARGIN = 12f;
    private static final int PREFERRED_GUI_SCALE = 2;
    private GuiStatePayload state;
    private int tab;
    private HiOreHost host;
    private Fabric26InputBridge captureBridge;
    private ComponentContext garageContext;
    private GarageMotion root;

    private GarageTopBar topBar;
    private OrePageTurn pages;
    private int departingTab = -1;
    private GarageNotice feedbackBar;
    private String selectedDefId = "";
    private String selectedInstanceId = "";
    private boolean showNextResult;
    private int feedbackTicks;
    private boolean uiBuilt;
    private int lastLangGeneration;
    private int screenTick;
    private final ModalInputGuard modalCloseGuard = new ModalInputGuard();

    private VehicleListModal listModal;
    private VehicleUnlockModal unlockModal;
    private VehicleMaintenanceModal maintenanceModal;
    private VehicleTuningModal tuningModal;
    private VehicleAppearanceModal appearanceModal;
    private VehicleStatsModal statsModal;
    private CameraSettingsModal cameraSettingsModal;

    public VehicleGarageScreen(GuiStatePayload state, int tab) {
        super(Component.literal("Fly Me to the Mcoo"));
        this.state = state;
        this.tab = Math.max(0, Math.min(2, tab));
        this.lastLangGeneration = ClientPackLangOverlay.generation();
        ensureSelection();
    }

    static SceneBuilder sceneBuilder() {
        return SceneBuilder.create(SCENE_WIDTH, SCENE_HEIGHT)
                .preferredGuiScale(PREFERRED_GUI_SCALE)
                .padding(Space.NONE)
                .gap(Space.NONE)
                .fitPolicy(FitPolicy.CONTAIN)
                .minFitScale(0.25f)
                .maxFitScale(1.0f)
                .fitMargin(SCENE_FIT_MARGIN)
                .theme(MoonlightTheme.THEME);
    }

    @Override
    protected void init() {
        ScreenEvents.beforeExtract(this).register((screen, extractor, mouseX, mouseY, tickDelta) -> {
            if (root != null) {
                // Use window coordinates even in the letterboxed area outside the CONTAIN canvas.
                root.pointer(mouseX / (float) Math.max(1, width), mouseY / (float) Math.max(1, height),
                        HiOreHost.isPointerInWindow());
            }
            submitMaterialTooltip(extractor, mouseX, mouseY);
        });
        SceneModel scene = sceneBuilder()
                .widget(ctx -> {
                    garageContext = ctx;
                    root = new GarageMotion(ctx, transform -> host.setSceneTransform(transform));
                    return root;
                })
                .build()
                .withTransparentRoot();
        // Bind before the main HiOre tree so an active keybind can take a navigation key.
        if (captureBridge != null) {
            captureBridge.stop();
        }
        captureBridge = new Fabric26InputBridge(this, (IInputSink.Routing) this::routeInput,
                PREFERRED_GUI_SCALE);
        host = HiOreHost.mount(this, scene,
                new FlyMeModelPreviewRenderer()).setFontFamily(OreFonts.Family.HARMONY);
        if (!uiBuilt) {
            GarageResources.release();
            buildUi();
            uiBuilt = true;
        }
    }

    GarageMotion motion() {
        return root;
    }

    /** Travel through the whole output while keeping the resting layout in design coordinates. */
    static OrePageTurn pageTurn(ComponentContext context) {
        var transition = new PageTransition(PageTransition.Axis.Y, 22f, 2f, Motion.PAGE_TURN);
        return new OrePageTurn(context, transition)
                .setViewportMode(OrePageTurn.ViewportMode.WINDOW)
                .setEasing(Easings.EASE_IN_OUT_CUBIC);
    }

    private void buildUi() {
        topBar = new GarageTopBar(garageContext, tab);
        topBar.setOnSelect(this::switchTab);
        topBar.setOnOpenSwitcher(this::openModSwitcher);
        topBar.setOnClose(this::onClose);
        pages = pageTurn(garageContext);
        GaragePlacement.place(pages, 0f, 0f, SCENE_WIDTH, SCENE_HEIGHT);
        pages.show(new GaragePage(tab), Direction.FORWARD);
        root.addChild(pages);
        root.addChild(root.layer(topBar, GarageMotion.TOP, SCENE_WIDTH * 0.5f, 25f));

        feedbackBar = new GarageNotice(garageContext);
    }

    /** Keep each page's bindings with its widget tree so a reversed turn restores the same controls. */
    private final class GaragePage extends OreWidget {
        private SettingsTabBuilder settings;
        private WarehouseTabBuilder warehouse;
        private OreWidget body;

        GaragePage(int index) {
            super(VehicleGarageScreen.this.garageContext);
            GaragePlacement.place(this, 0f, 0f, SCENE_WIDTH, SCENE_HEIGHT);
            rebuild(index);
        }

        void rebuild(int index) {
            if (body != null) removeChild(body);
            settings = null;
            warehouse = null;
            if (index == 0) {
                warehouse = new WarehouseTabBuilder(VehicleGarageScreen.this, context);
                body = warehouse.page();
            } else {
                settings = index == 1 ? new SettingsTabBuilder(VehicleGarageScreen.this, context) : null;
                OreWidget page = settings == null ? new AboutTabBuilder(context).page() : settings.page();
                body = root.layer(page, GarageMotion.MIDDLE, SCENE_WIDTH / 2, SCENE_HEIGHT / 2);
            }
            addChild(body);
        }
    }

    private GaragePage currentPage() {
        return (GaragePage) pages.current();
    }

    private void switchTab(int next) {
        int target = Math.max(0, Math.min(2, next));
        if (root == null) {
            tab = target;
            return;
        }
        if (tab == target) return;
        if (target != departingTab || !pages.reverse()) {
            pages.show(new GaragePage(target), target > tab ? Direction.FORWARD : Direction.BACKWARD);
        }
        departingTab = tab;
        tab = target;
        topBar.setCurrent(target);
        ClientGuiState.setTab(target);
    }

    /** Rebuilds the current tab page after a local setting change (e.g. HUD corner). */
    void refreshCurrentPage() {
        refreshPage();
    }

    /** Rebuilds only the active page; the screen, selection and modals stay untouched. */
    private void refreshPage() {
        if (root == null) {
            return;
        }
        currentPage().rebuild(tab);
    }

    public void updateState(GuiStatePayload payload) {
        if (payload == null) {
            return;
        }
        String previousDef = selectedDefId;
        String previousInstance = selectedInstanceId;
        this.state = payload;
        ensureSelection();
        boolean selectionChanged = !previousDef.equals(selectedDefId)
                || !previousInstance.equals(selectedInstanceId);
        // A detached page can refer to the previous vehicle. Do not revive it on a quick reversal.
        departingTab = -1;
        SettingsTabBuilder settingsTab = pages == null ? null : currentPage().settings;
        WarehouseTabBuilder warehouseTab = pages == null ? null : currentPage().warehouse;
        // A server refresh must not detach the focused keybind between click and key down.
        if (root != null && (settingsTab == null || settingsTab.capturingKeybind() == null)) {
            // A fuel/health delta is not a selection change: update the warehouse in place so the
            // user's auto-rotation phase and manual drag survive hold-to-refuel and every state
            // refresh. Only switching vehicles (or another tab) rebuilds the preview.
            if (!GarageViewLogic.shouldRebuildWarehousePage(selectionChanged, tab,
                    warehouseTab != null)) {
                warehouseTab.update();
            } else {
                refreshPage();
                if (topBar != null) {
                    topBar.setCurrent(tab);
                }
            }
        }
        if (listModal != null && listModal.isOpen()) {
            listModal.update(payload);
        }
        if (unlockModal != null && unlockModal.modal().isOpen()) {
            unlockModal.update(payload);
        }
        if (maintenanceModal != null && maintenanceModal.modal().isOpen()) {
            maintenanceModal.update(payload);
        }
        if (tuningModal != null && tuningModal.modal().isOpen()) {
            tuningModal.update(payload);
        }
        if (appearanceModal != null && appearanceModal.modal().isOpen()) {
            appearanceModal.update(payload);
        }
        if (statsModal != null && statsModal.modal().isOpen()) {
            statsModal.update(payload);
        }
        if (showNextResult) {
            showNextResult = false;
            showResult(payload);
        }
    }

    /** Native 26.2 ItemStack tooltip for unlock/maintenance material and fuel slots. */
    private void submitMaterialTooltip(GuiGraphicsExtractor extractor, int mouseX, int mouseY) {
        ItemStack stack = null;
        if (unlockModal != null && unlockModal.modal().isOpen()) {
            stack = unlockModal.hoveredMaterial();
        }
        if ((stack == null || stack.isEmpty())
                && maintenanceModal != null && maintenanceModal.modal().isOpen()) {
            stack = maintenanceModal.hoveredMaterial();
        }
        if (stack != null && !stack.isEmpty()) {
            Minecraft minecraft = Minecraft.getInstance();
            extractor.setTooltipForNextFrame(minecraft.font, stack, mouseX, mouseY);
        }
    }

    private void showResult(GuiStatePayload payload) {
        if (!ClientSettings.get().actionFeedbackVisible()) {
            return;
        }
        String text = GarageTexts.tr(payload.messageKey(), payload.message());
        showFeedback(text, payload.resultCode() != ResultCode.OK);
    }

    public void showFeedback(String text, boolean error) {
        if (feedbackBar == null || text == null || text.isBlank()) {
            return;
        }
        feedbackBar.show(text, error ? ColorRole.DANGER_HIGHLIGHT : ColorRole.ACCENT_HOVER, SCENE_WIDTH);
        feedbackTicks = 80;
        overlayManager().pushPassive(feedbackBar, true);
    }

    @Override
    public void tick() {
        super.tick();
        screenTick++;
        if (root != null && root.finished()) {
            super.onClose();
            return;
        }
        // Pack lang assets stream in after the initial GUI snapshot; refresh once they land so a
        // localized vehicle name replaces the display.name fallback without reopening the screen.
        int langGeneration = ClientPackLangOverlay.generation();
        if (langGeneration != lastLangGeneration) {
            lastLangGeneration = langGeneration;
            if (uiBuilt) {
                updateState(state);
            }
        }
        if (feedbackTicks > 0) {
            feedbackTicks--;
            if (feedbackTicks == 0 && feedbackBar != null) {
                overlayManager().remove(feedbackBar);
            }
        }
        if (listModal != null && listModal.isOpen()) {
            listModal.poll();
        }
        if (appearanceModal != null && appearanceModal.modal().isOpen()) {
            appearanceModal.poll();
        }
        if (maintenanceModal != null && !maintenanceModal.modal().isClosing()) {
            maintenanceModal.tick();
        }
    }

    private void ensureSelection() {
        GarageViewLogic.Selection selection = GarageViewLogic.resolveSelection(
                state.defs(), state.instances(), selectedDefId, selectedInstanceId,
                ClientGuiState.lastSelectedDefId(), ClientGuiState.lastSelectedInstanceId());
        selectedDefId = selection.defId();
        selectedInstanceId = selection.instanceId();
    }

    public GuiStatePayload state() {
        return state;
    }

    public int experienceLevel() {
        return state.experienceLevel();
    }

    public List<String> favorites() {
        return state.favorites();
    }

    public DefView selectedDef() {
        return GarageViewLogic.findDef(state.defs(), selectedDefId);
    }

    public InstView selectedInstance() {
        InstView instance = GarageViewLogic.findInstance(state.instances(), selectedInstanceId);
        if (instance != null && instance.defId().equals(selectedDefId)) {
            return instance;
        }
        return GarageViewLogic.firstInstance(state.instances(), selectedDefId);
    }

    public OverlayManager overlayManager() {
        return host.scene().tree().overlayManager();
    }

    boolean hasOpenModal() {
        return host != null && host.scene().tree().overlayManager().topModal() != null;
    }

    void openModal(OreModal modal) {
        if (modal == null) {
            return;
        }
        modal.setPanelStyle(GarageMaterials.MODAL)
                .setWindowBackdrop(true)
                .setTransition(LayerTransition.FLOATING)
                .setBlurProgress(1f);
        modal.setOpen(true);
        overlayManager().push(modal, OverlayManager.Layer.MODAL);
    }

    void closeModal(OreModal modal) {
        if (modal != null) modal.requestClose();
    }

    private boolean routeInput(IInputEvent event) {
        if (root == null) return false;
        if (root.closing()) return true;
        if (event.kind() == IInputEvent.Kind.POINTER_DOWN) root.setDragging(true);
        if (event.kind() == IInputEvent.Kind.POINTER_UP) root.setDragging(false);
        if (event.kind() != IInputEvent.Kind.KEY_DOWN) return false;
        return StudioKeybind.routeNavigationKey(capturingKeybind(), event);
    }

    @Override
    public void onClose() {
        if (hasOpenModal()) {
            closeModal(overlayManager().topModal());
        } else if (root == null || garageContext.theme().reducedMotion()) {
            super.onClose();
        } else {
            root.close();
            if (feedbackBar != null) overlayManager().remove(feedbackBar);
        }
    }

    public void sendAction(int action, String defId, String instanceId, String itemId) {
        if (action != VehicleProtocol.ACTION_OPEN) {
            showNextResult = true;
        }
        ClientGuiState.send(action, defId == null ? "" : defId,
                instanceId == null ? "" : instanceId, itemId == null ? "" : itemId);
    }

    public void sendToggle(String instanceId, VehicleToggle toggle, boolean value) {
        showNextResult = true;
        ClientGuiState.setToggle(instanceId, toggle, value);
    }

    public void toggleFavorite(String defId) {
        if (defId == null || defId.isBlank()) {
            return;
        }
        showNextResult = true;
        ClientGuiState.setFavorite(defId, !GarageViewLogic.isFavorite(state.favorites(), defId));
    }

    public void summonSelected() {
        InstView instance = selectedInstance();
        if (instance != null) {
            ClientGuiState.rememberSelection(instance.defId(), instance.instanceId());
            sendAction(VehicleProtocol.ACTION_SUMMON, instance.defId(), instance.instanceId(), "");
        }
    }

    public void storeSelected() {
        InstView instance = selectedInstance();
        if (instance != null) {
            sendAction(VehicleProtocol.ACTION_STORE, instance.defId(), instance.instanceId(), "");
        }
    }

    public void showDefinition(String defId, String instanceId) {
        selectedDefId = defId == null ? "" : defId;
        selectedInstanceId = instanceId == null ? "" : instanceId;
        ClientGuiState.rememberSelection(selectedDefId, selectedInstanceId);
        if (tab != 0) {
            tab = 0;
            ClientGuiState.setTab(0);
        }
        if (root != null) {
            refreshPage();
            topBar.setCurrent(0);
        }
    }

    public void onModalClosed() {
        // Any modal closed by its own X/backdrop consumes the rest of the current click cycle.
        // We additionally refuse to open a stacked modal for two ticks, which covers the case
        // where HiOre has already removed the top modal before its MOUSE_UP finishes.
        modalCloseGuard.onModalClosed(screenTick, MODAL_CLOSE_GUARD_TICKS);
    }

    public void onListClosed() {
        // Keep the reference so a later payload can update a re-opened list, but release the
        // strongly-held card widgets through the modal's own lifecycle.
        onModalClosed();
    }

    private boolean isModalCloseGuardActive() {
        return modalCloseGuard.blocksOpen(screenTick);
    }

    public void openAllVehicles() {
        openList(false);
    }

    public void openFavorites() {
        openList(true);
    }

    private void openList(boolean favoritesOnly) {
        if (isModalCloseGuardActive()) {
            return;
        }
        listModal = new VehicleListModal(this, garageContext, favoritesOnly);
        listModal.open();
    }

    public void openUnlock(DefView def) {
        if (def == null || isModalCloseGuardActive()) {
            return;
        }
        if (listModal != null) {
            listModal.clearFocus();
        }
        unlockModal = new VehicleUnlockModal(this, garageContext, def);
        unlockModal.open();
    }

    public void openMaintenance() {
        if (isModalCloseGuardActive()) {
            return;
        }
        maintenanceModal = new VehicleMaintenanceModal(this, garageContext,
                selectedDef(), selectedInstance());
        maintenanceModal.open();
    }

    /** Opens the standalone professional tuning workshop from the warehouse floating toolbar. */
    public void openTuningFromWarehouse() {
        if (isModalCloseGuardActive()) {
            return;
        }
        DefView def = selectedDef();
        InstView instance = selectedInstance();
        if (def == null || instance == null) {
            return;
        }
        boolean ground = "GROUND".equals(def.type());
        boolean air = "AIR".equals(def.type());
        if (!ground && !air) {
            return;
        }
        if (!def.tuningBounds().tunable()
                && !(ground && def.tuningBounds().hasDrivetrain())) {
            return;
        }
        if (tryOpenTuningAddon(def, instance)) {
            return;
        }
        openTuning(def, instance);
    }

    /** Opens the native tuning workshop modal for the current selection. */
    void openTuning(DefView def, InstView instance) {
        if (isModalCloseGuardActive() || def == null || instance == null) {
            return;
        }
        tuningModal = new VehicleTuningModal(this, garageContext, def, instance);
        tuningModal.open();
    }

    /**
     * Evaluates registered third-party tuning editors once (click time, never per tick).
     *
     * <p>Ground and airborne vehicles use independent registration lists, so an add-on that only
     * knows ground handling cannot accidentally claim an aircraft workshop (and vice versa).</p>
     *
     * @return true when the click was consumed by an add-on or its disabled reason was shown;
     *         false asks the caller to open the native editor
     */
    public boolean tryOpenTuningAddon(DefView def, InstView instance) {
        if (def == null || instance == null) {
            return false;
        }
        if ("GROUND".equals(def.type())) {
            return tryOpenGroundTuningAddon(def, instance);
        }
        if ("AIR".equals(def.type())) {
            return tryOpenAirTuningAddon(def, instance);
        }
        return false;
    }

    private boolean tryOpenGroundTuningAddon(DefView def, InstView instance) {
        List<GroundTuningAddon> addons = FlyMeApi.groundTuningAddonSnapshot();
        if (addons.isEmpty()) {
            return false;
        }
        GroundTuningContext.GroundTuningSubmitter submitter =
                GroundTuningViewMapper.preservingSubmitter(instance.tuning(),
                        tuning -> applyTuning(instance.instanceId(), tuning));
        List<dev.flymetothemcoo.api.GroundTuningPreset> presets =
                GroundTuningViewMapper.resolvePresets(def.packTuningPresets(),
                        def.flightProfile());
        GroundTuningContext context = GroundTuningViewMapper.buildContext(
                instance.instanceId(), def.id(),
                ClientPackLangOverlay.resolve(def.nameKey(), def.name()), def.tuningBounds(),
                instance.tuning(), presets,
                GroundTuningViewMapper.packAuthored(def.packTuningPresets()), submitter);
        GroundTuningAddonBridge.Evaluation evaluation =
                GroundTuningAddonBridge.evaluate(addons, context);
        if (evaluation.disabled()) {
            showFeedback(GarageTexts.tr(evaluation.disabledReasonKey(),
                    "该附属调教界面当前不可用"), true);
            return true;
        }
        return GroundTuningAddonBridge.open(evaluation);
    }

    private boolean tryOpenAirTuningAddon(DefView def, InstView instance) {
        List<AirTuningAddon> addons = FlyMeApi.airTuningAddonSnapshot();
        if (addons.isEmpty()) {
            return false;
        }
        List<dev.flymetothemcoo.api.AirTuningPreset> presets =
                AirTuningViewMapper.resolvePresets(def.packTuningPresets(), def.flightProfile());
        AirTuningContext context = AirTuningViewMapper.buildContext(
                instance.instanceId(), def.id(),
                ClientPackLangOverlay.resolve(def.nameKey(), def.name()), def.flightProfile(),
                def.tuningBounds(), instance.tuning(), presets,
                AirTuningViewMapper.packAuthored(def.packTuningPresets()),
                AirTuningViewMapper.preservingSubmitter(instance.tuning(),
                        merged -> applyTuning(instance.instanceId(), merged)));
        AirTuningAddonBridge.Evaluation evaluation =
                AirTuningAddonBridge.evaluate(addons, context);
        if (evaluation.disabled()) {
            showFeedback(GarageTexts.tr(evaluation.disabledReasonKey(),
                    "该附属调教界面当前不可用"), true);
            return true;
        }
        return AirTuningAddonBridge.open(evaluation);
    }

    /** Sends a server-authoritative tuning draft and requests the usual result feedback. */
    public boolean applyTuning(String instanceId, VehicleTuning tuning) {
        showNextResult = true;
        boolean sent = ClientGuiState.sendGroundTuning(instanceId, tuning);
        if (!sent) {
            showNextResult = false;
        }
        return sent;
    }

    /** Opens the standalone advanced appearance workshop from the warehouse floating toolbar. */
    public void openAppearanceFromWarehouse() {
        if (isModalCloseGuardActive()) {
            return;
        }
        DefView def = selectedDef();
        InstView instance = selectedInstance();
        if (def == null || instance == null) {
            return;
        }
        if (tryOpenAppearanceAddon(def, instance)) {
            return;
        }
        appearanceModal = new VehicleAppearanceModal(this, garageContext, def, instance);
        appearanceModal.open();
    }

    /**
     * Evaluates registered third-party appearance editors once (click time, never per tick).
     *
     * @return true when the click was consumed by an add-on or its disabled reason was shown;
     *         false asks the caller to open the native editor
     */
    public boolean tryOpenAppearanceAddon(DefView def, InstView instance) {
        if (def == null || instance == null) {
            return false;
        }
        List<AppearanceAddon> addons = FlyMeApi.appearanceAddonSnapshot();
        if (addons.isEmpty()) {
            return false;
        }
        boolean airborne = "AIR".equals(def.type());
        AppearanceViewMapper.PresetResolution resolved =
                AppearanceViewMapper.resolvePresets(airborne, def.packAppearancePresets());
        AppearanceContext context = AppearanceViewMapper.buildContext(
                instance.instanceId(), def.id(),
                ClientPackLangOverlay.resolve(def.nameKey(), def.name()), airborne,
                instance.appearance(), resolved.presets(), resolved.packAuthoredPresets(),
                appearance -> applyAppearance(instance.instanceId(),
                        AppearanceViewMapper.toCore(appearance)));
        AppearanceAddonBridge.Evaluation evaluation =
                AppearanceAddonBridge.evaluate(addons, context);
        if (evaluation.disabled()) {
            showFeedback(GarageTexts.tr(evaluation.disabledReasonKey(),
                    "该附属外观界面当前不可用"), true);
            return true;
        }
        return AppearanceAddonBridge.open(evaluation);
    }

    /** Sends a server-authoritative appearance draft and requests the usual result feedback. */
    public boolean applyAppearance(String instanceId, VehicleAppearance appearance) {
        showNextResult = true;
        boolean sent = ClientGuiState.sendApplyAppearance(instanceId, appearance);
        if (!sent) {
            showNextResult = false;
        }
        return sent;
    }

    public void openStats() {
        if (isModalCloseGuardActive()) {
            return;
        }
        statsModal = new VehicleStatsModal(this, garageContext, selectedDef(),
                selectedInstance());
        statsModal.open();
    }

    /** Opens the advanced camera modal without rebuilding the settings page underneath it. */
    void openCameraSettings() {
        if (isModalCloseGuardActive()) {
            return;
        }
        cameraSettingsModal = new CameraSettingsModal(this, garageContext);
        cameraSettingsModal.open();
    }

    public void openModSwitcher() {
        HiOreModHubScreen.open(this);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor extractor, int mouseX, int mouseY,
                                  float partialTick) {
        if (minecraft != null && minecraft.level == null) {
            extractPanorama(extractor, partialTick);
        }
        if (host != null && root != null) {
            host.setBlurProgress(root.blur()).extractBlur(extractor);
        }
        extractMenuBackground(extractor);
    }

    @Override
    public void removed() {
        try {
            if (captureBridge != null) {
                captureBridge.stop();
                captureBridge = null;
            }
            garageContext = null;
            pages = null;
            departingTab = -1;
        } finally {
            uiBuilt = false;
            root = null;
            feedbackTicks = 0;
            super.removed();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private StudioKeybind capturingKeybind() {
        if (hasOpenModal()) {
            return cameraSettingsModal != null && overlayManager().topModal() == cameraSettingsModal.modal()
                    ? cameraSettingsModal.capturingKeybind() : null;
        }
        var settings = pages == null ? null : currentPage().settings;
        return settings == null ? null : settings.capturingKeybind();
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return capturingKeybind() == null;
    }

}
