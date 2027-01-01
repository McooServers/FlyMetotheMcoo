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
import dev.hiore.adapter262.OreGuiScale;
import dev.hiore.api.FitPolicy;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.OreModal;
import dev.hiore.components.OreWidget;
import dev.hiore.components.OverlayManager;
import dev.hiore.components.platform.IInputEvent;
import dev.hiore.components.platform.IInputSink;
import dev.hiore.components.scene.SceneBuilder;
import dev.hiore.components.scene.SceneModel;
import dev.hiore.theme.Space;
import java.util.List;
import java.util.function.ToDoubleFunction;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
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
    /** Banner bottom edge stays just above the bottom dock safe zone; top grows when text wraps. */
    private static final float FEEDBACK_BOTTOM = 420f;

    private GuiStatePayload state;
    private int tab;
    private HiOreHost host;
    private Fabric26InputBridge captureBridge;
    private SettingsTabBuilder settingsTab;
    private OreFonts.Snapshot previousFont;
    private GarageContext garageContext;
    private OreWidget root;
    private GarageTopBar topBar;
    private OreWidget activePage;
    private WarehouseTabBuilder warehouseTab;
    private GarageFeedbackBar feedbackBar;
    private String selectedDefId = "";
    private String selectedInstanceId = "";
    private boolean showNextResult;
    private int feedbackTicks;
    private boolean uiBuilt;
    private int lastLangGeneration;
    private int screenTick;
    private final ModalInputGuard modalCloseGuard = new ModalInputGuard();
    private ModalBlurOverlay modalBlurOverlay;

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

    @Override
    protected void init() {
        if (previousFont == null) {
            previousFont = OreFonts.snapshot();
        }
        OreFonts.setBodyFamily(OreFonts.Family.HARMONY);
        garageContext = garageContext == null ? new GarageContext() : garageContext;
        ScreenEvents.beforeExtract(this).register((screen, extractor, mouseX, mouseY, tickDelta) -> {
            garageContext.bindExtractor(extractor, tickDelta);
            submitMaterialTooltip(extractor, mouseX, mouseY);
        });
        SceneModel scene = SceneBuilder.create(SCENE_WIDTH, SCENE_HEIGHT)
                .preferredGuiScale(PREFERRED_GUI_SCALE)
                .padding(Space.NONE)
                .gap(Space.NONE)
                .fitPolicy(FitPolicy.CONTAIN)
                .minFitScale(0.25f)
                .maxFitScale(1.0f)
                .fitMargin(SCENE_FIT_MARGIN)
                .build()
                .withTransparentRoot();
        // Bind before the main HiOre tree so an active keybind can take a navigation key.
        if (captureBridge != null) {
            captureBridge.stop();
        }
        captureBridge = new Fabric26InputBridge(this, (IInputSink.Routing) event ->
                event.kind() == IInputEvent.Kind.KEY_DOWN
                        && StudioKeybind.routeNavigationKey(capturingKeybind(), event),
                PREFERRED_GUI_SCALE);
        host = HiOreHost.mount(this, scene, garageContext.theme(),
                new FlyMeModelPreviewRenderer());
        // Runs after HiOre's own afterForeground listener (mounted above), so the transient banner
        // is the final GUI stratum: every OreModal and its child dialogs stay underneath it.
        ScreenEvents.afterForeground(this).register((screen, extractor, mouseX, mouseY, tickDelta) ->
                renderFeedbackOverlay(extractor));
        if (!uiBuilt) {
            root = host.scene().root();
            root.style().padding(new dev.hiore.core.geom.Insets(0f, 0f, 0f, 0f)).gap(0f);
            buildUi();
            uiBuilt = true;
        }
    }

    private void buildUi() {
        topBar = new GarageTopBar(garageContext.context(), tab);
        topBar.setOnSelect(this::switchTab);
        topBar.setOnOpenSwitcher(this::openModSwitcher);
        topBar.setOnClose(this::onClose);
        root.addChild(topBar);

        activePage = buildPage(tab);
        root.addChild(activePage);

        feedbackBar = new GarageFeedbackBar();
    }

    private OreWidget buildPage(int index) {
        ComponentContext context = garageContext.context();
        settingsTab = null;
        return switch (index) {
            case 1 -> {
                settingsTab = new SettingsTabBuilder(this, context);
                yield settingsTab.page();
            }
            case 2 -> new AboutTabBuilder(context).page();
            default -> {
                warehouseTab = new WarehouseTabBuilder(this, context);
                yield warehouseTab.page();
            }
        };
    }

    private void switchTab(int next) {
        int target = Math.max(0, Math.min(2, next));
        if (root == null) {
            tab = target;
            return;
        }
        if (activePage != null) {
            root.removeChild(activePage);
        }
        warehouseTab = null;
        activePage = buildPage(target);
        root.addChild(activePage);
        keepTopBarOnTop();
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
        if (activePage != null) {
            root.removeChild(activePage);
        }
        warehouseTab = null;
        activePage = buildPage(tab);
        root.addChild(activePage);
        keepTopBarOnTop();
    }

    /** Keeps {@code GarageTopBar} and its hover tooltips above page cards after tab rebuilds. */
    private void keepTopBarOnTop() {
        if (root != null && topBar != null) {
            root.removeChild(topBar);
            root.addChild(topBar);
        }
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
        Font measuringFont = font != null ? font : Minecraft.getInstance().font;
        ToDoubleFunction<String> measurer = measuringFont == null
                ? value -> value.codePointCount(0, value.length()) * 6.0
                : measuringFont::width;
        feedbackBar.show(text, error, measurer);
        feedbackTicks = 80;
    }

    /**
     * Draws the transient banner after the whole HiOre GUI pass, including every modal layer.
     * The banner is never part of the widget tree, so it cannot intercept a click.
     */
    private void renderFeedbackOverlay(GuiGraphicsExtractor extractor) {
        if (feedbackBar == null || !feedbackBar.visible()) {
            return;
        }
        Font renderFont = font != null ? font : Minecraft.getInstance().font;
        if (renderFont == null) {
            return;
        }
        int previousScale = OreGuiScale.pushScope(PREFERRED_GUI_SCALE);
        try {
            float viewportWidth = OreGuiScale.width();
            float viewportHeight = OreGuiScale.height();
            float fitScale = Math.max(0.25f, Math.min(1f, Math.min(
                    (viewportWidth - 2f * SCENE_FIT_MARGIN) / SCENE_WIDTH,
                    (viewportHeight - 2f * SCENE_FIT_MARGIN) / SCENE_HEIGHT)));
            float offsetX = (viewportWidth - SCENE_WIDTH * fitScale) * 0.5f;
            float offsetY = (viewportHeight - SCENE_HEIGHT * fitScale) * 0.5f;
            extractor.pose().pushMatrix();
            try {
                float renderScale = OreGuiScale.renderScale();
                extractor.pose().scale(renderScale, renderScale);
                feedbackBar.render(extractor, renderFont, offsetX, offsetY, fitScale);
            } finally {
                extractor.pose().popMatrix();
            }
        } finally {
            OreGuiScale.popScope(previousScale);
        }
    }

    @Override
    public void tick() {
        super.tick();
        screenTick++;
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
                feedbackBar.hide();
            }
        }
        if (listModal != null && listModal.isOpen()) {
            listModal.poll();
        }
        if (appearanceModal != null && appearanceModal.modal().isOpen()) {
            appearanceModal.poll();
        }
        if (maintenanceModal != null) {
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
        modal.setOpen(true);
        overlayManager().push(modal, OverlayManager.Layer.MODAL);
        syncModalBlurOverlay();
    }

    void closeModal(OreModal modal) {
        if (modal == null) {
            return;
        }
        modal.setOpen(false);
        overlayManager().remove(modal);
        syncModalBlurOverlay();
    }

    private void syncModalBlurOverlay() {
        if (host == null) {
            return;
        }
        OverlayManager overlays = overlayManager();
        if (modalBlurOverlay == null) {
            modalBlurOverlay = new ModalBlurOverlay(garageContext.context());
        }
        overlays.remove(modalBlurOverlay);
        modalBlurOverlay.setTopModal(overlays.topModal());
        List<OreWidget> modals = new java.util.ArrayList<>();
        for (OreWidget w : overlays.overlays()) {
            if (w instanceof OreModal m && m.isOpen()) {
                modals.add(m);
            }
        }
        if (modals.isEmpty()) {
            return;
        }
        // Re-push the topmost modal after the blur stratum so GPU blur covers world + garage +
        // any lower L1 modal while leaving the active top modal crisp and sharp.
        OreWidget top = modals.get(modals.size() - 1);
        overlays.remove(top);
        overlays.push(modalBlurOverlay, OverlayManager.Layer.MODAL);
        overlays.push(top, OverlayManager.Layer.MODAL);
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
        syncModalBlurOverlay();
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
        listModal = new VehicleListModal(this, garageContext.context(), favoritesOnly);
        listModal.open();
    }

    public void openUnlock(DefView def) {
        if (def == null || isModalCloseGuardActive()) {
            return;
        }
        if (listModal != null) {
            listModal.clearFocus();
        }
        unlockModal = new VehicleUnlockModal(this, garageContext.context(), def);
        unlockModal.open();
    }

    public void openMaintenance() {
        if (isModalCloseGuardActive()) {
            return;
        }
        maintenanceModal = new VehicleMaintenanceModal(this, garageContext.context(),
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
        tuningModal = new VehicleTuningModal(this, garageContext.context(), def, instance);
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
        appearanceModal = new VehicleAppearanceModal(this, garageContext.context(), def, instance);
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
        statsModal = new VehicleStatsModal(this, garageContext.context(), selectedDef(),
                selectedInstance());
        statsModal.open();
    }

    /** Opens the advanced camera modal without rebuilding the settings page underneath it. */
    void openCameraSettings() {
        if (isModalCloseGuardActive()) {
            return;
        }
        cameraSettingsModal = new CameraSettingsModal(this, garageContext.context());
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
        if (!hasOpenModal()) {
            extractor.blurBeforeThisStratum();
            if (garageContext != null) {
                garageContext.gameObjectRenderer().markFrameBlurred();
            }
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
            if (previousFont != null) {
                OreFonts.restore(previousFont);
                previousFont = null;
            }
            if (garageContext != null) {
                garageContext.unbindExtractor();
            }
        } finally {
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
        return settingsTab == null ? null : settingsTab.capturingKeybind();
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return capturingKeybind() == null;
    }

    /** Bottom-centre transient result banner; rendered in the final screen stratum, never input. */
    private static final class GarageFeedbackBar {
        private static final float LINE_HEIGHT = 9f;

        private String text = "";
        private boolean error;
        private float width = GarageFeedbackLayout.MIN_WIDTH;
        private float height = GarageFeedbackLayout.MIN_HEIGHT;
        private float x;
        private float y = FEEDBACK_BOTTOM - GarageFeedbackLayout.MIN_HEIGHT;
        private List<String> lines = List.of();

        private void show(String text, boolean error, ToDoubleFunction<String> measure) {
            this.text = text == null ? "" : text;
            this.error = error;
            GarageFeedbackLayout.Plan plan = GarageFeedbackLayout.plan(
                    this.text, SCENE_WIDTH, LINE_HEIGHT, measure);
            width = plan.width();
            height = plan.height();
            lines = plan.lines();
            x = (SCENE_WIDTH - width) * 0.5f;
            y = FEEDBACK_BOTTOM - height;
        }

        private void hide() {
            text = "";
            lines = List.of();
        }

        private boolean visible() {
            return text != null && !text.isBlank() && !lines.isEmpty();
        }

        private void render(GuiGraphicsExtractor extractor, Font font,
                            float offsetX, float offsetY, float scale) {
            if (!visible()) {
                return;
            }
            extractor.pose().pushMatrix();
            try {
                extractor.pose().translate(offsetX, offsetY);
                extractor.pose().scale(scale, scale);
                int left = Math.round(x);
                int top = Math.round(y);
                int boxWidth = Math.round(width);
                int boxHeight = Math.round(height);
                extractor.fill(left, top, left + boxWidth, top + boxHeight, 0xCC121216);
                int border = error ? 0xFFF87171 : 0x44FFFFFF;
                extractor.fill(left, top, left + boxWidth, top + 1, border);
                extractor.fill(left, top + boxHeight - 1, left + boxWidth, top + boxHeight, border);
                extractor.fill(left, top, left + 1, top + boxHeight, border);
                extractor.fill(left + boxWidth - 1, top, left + boxWidth, top + boxHeight, border);
                int textColor = error ? 0xFFFCA5A5 : 0xFFF4F4F5;
                for (int index = 0; index < lines.size(); index++) {
                    extractor.centeredText(font, lines.get(index), left + boxWidth / 2,
                            Math.round(y + 5f + index * LINE_HEIGHT), textColor);
                }
            } finally {
                extractor.pose().popMatrix();
            }
        }
    }
}