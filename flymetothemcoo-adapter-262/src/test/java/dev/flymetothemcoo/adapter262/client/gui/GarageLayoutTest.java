package dev.flymetothemcoo.adapter262.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.adapter262.client.gui.vue.AboutPageAotScene;
import dev.flymetothemcoo.adapter262.client.gui.vue.AppearanceWorkshopShellAotScene;
import dev.flymetothemcoo.adapter262.client.gui.vue.CameraSettingsModalAotScene;
import dev.flymetothemcoo.adapter262.client.gui.vue.CatalogModalAotScene;
import dev.flymetothemcoo.adapter262.client.gui.vue.MaintenanceModalAotScene;
import dev.flymetothemcoo.adapter262.client.gui.vue.SettingsTabAotScene;
import dev.flymetothemcoo.adapter262.client.gui.vue.ShowroomCardAotScene;
import dev.flymetothemcoo.adapter262.client.gui.vue.StatsModalAotScene;
import dev.flymetothemcoo.adapter262.client.gui.vue.TuningWorkshopShellAotScene;
import dev.flymetothemcoo.adapter262.client.gui.vue.UnlockModalAotScene;
import dev.flymetothemcoo.core.net.VehicleViews.DefView;
import dev.flymetothemcoo.core.net.VehicleViews.TuningBoundsView;
import dev.flymetothemcoo.core.net.VehicleViews.TuningStockView;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.ComponentTree;
import dev.hiore.components.IconKey;
import dev.hiore.components.InputValidation;
import dev.hiore.components.KeyCodes;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreBox;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreModal;
import dev.hiore.components.OrePageTurn;
import dev.hiore.components.OreTextField;
import dev.hiore.components.OreWidget;
import dev.hiore.components.OverlayManager;
import dev.hiore.components.SvgDocument;
import dev.hiore.components.platform.IClipboard;
import dev.hiore.components.platform.IInputEvent;
import dev.hiore.components.platform.IKeybindBridge;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.ISoundPlayer;
import dev.hiore.components.platform.ITextMeasurer;
import dev.hiore.components.platform.ITextSource;
import dev.hiore.components.platform.ITimeSource;
import dev.hiore.components.platform.InputEvent;
import dev.hiore.components.platform.TextMetrics;
import dev.hiore.core.geom.Insets;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.core.geom.SceneProjection;
import dev.hiore.core.geom.SceneTransform;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.ButtonAppearance;
import dev.hiore.theme.ButtonVariant;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.ControlState;
import dev.hiore.theme.FormAppearance;
import dev.hiore.theme.LayerTransition;
import dev.hiore.theme.MaterialKey;
import dev.hiore.theme.OreTheme;
import dev.hiore.theme.OreTokens;
import dev.hiore.theme.Radius;
import dev.hiore.theme.SoundRole;
import dev.hiore.theme.ToggleAppearance;
import dev.hiore.theme.TypeRole;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Geometry contracts for the three layouts changed in Playtest Round 7. These use the same
 * constants the widgets place with, so a regression in the coordinates fails a unit test instead
 * of only showing up as overlapping pixels in a screenshot.
 */
class GarageLayoutTest {
    private static final float MODAL_INNER_RIGHT = 320f - 8f;

    @Test
    void eighteenKeybindsFitInTheRightColumnAboveTheResetButton() {
        assertEquals(18, SettingsTabBuilder.keybindCount());
        assertTrue(SettingsTabBuilder.controlsLastBottom() < SettingsTabBuilder.modelHeadingTop(),
                "controls and model blocks must not overlap in the left column");
        for (int index = 0; index < SettingsTabBuilder.keybindCount(); index++) {
            assertTrue(SettingsTabBuilder.keybindControlTop(index)
                            >= SettingsTabBuilder.keybindCellTop(index) + TypeRole.BODY.lineHeight() + 4f,
                    "allow a full line of text and four logical pixels above each key");
            assertTrue(SettingsTabBuilder.keybindCellBottom(index) < SettingsTabBuilder.resetButtonTop(),
                    "keybind cell " + index + " overlaps the reset button");
        }
        for (int index = 0; index + 2 < SettingsTabBuilder.keybindCount(); index++) {
            assertTrue(SettingsTabBuilder.keybindCellBottom(index)
                            <= SettingsTabBuilder.keybindCellTop(index + 2) - 4f,
                    "keybind rows " + (index / 2) + " and " + ((index + 2) / 2)
                            + " must not overlap");
        }
        assertTrue(SettingsTabBuilder.resetButtonBottom() < SettingsTabBuilder.columnBodyHeight(),
                "the reset button must fit inside the card");
        assertTrue(SettingsTabBuilder.columnBodyHeight() < SettingsTabBuilder.pageBottom(),
                "the card content must fit on the settings page");
    }

    private static ComponentContext garageContext() {
        return garageContext(stub(ISoundPlayer.class));
    }

    private static ComponentContext garageContext(ISoundPlayer sound) {
        return new ComponentContext(MoonlightTheme.THEME, stub(ITextSource.class),
                stub(ITextMeasurer.class), stub(IClipboard.class), sound,
                stub(IKeybindBridge.class), stub(ITimeSource.class), null);
    }

    private static void clickKey(ComponentTree tree, StudioKeybind key) {
        Rect2f b = key.bounds();
        float x = b.x() + b.width() * 0.5f;
        float y = b.y() + b.height() * 0.5f;
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_DOWN, x, y, 0, 0, 0)));
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_UP, x, y, 0, 0, 0)));
        assertTrue(key.isCapturing());
    }

    private static InputEvent keyDown(int code) {
        return new InputEvent(IInputEvent.Kind.KEY_DOWN, 0f, 0f, code, 0, 0);
    }

    @Test
    void keybindClicksFocusTheHiOreControlAndOnlyOneMappingCanChange() {
        ComponentContext ctx = garageContext();
        OreBox root = new OreBox(ctx);
        StudioKeybind first = new StudioKeybind(ctx);
        StudioKeybind second = new StudioKeybind(ctx);
        GaragePlacement.place(first, 2f, 2f, 122f, 18f);
        GaragePlacement.place(second, 132f, 2f, 122f, 18f);
        root.addChild(first).addChild(second);
        List<Integer> changes = new ArrayList<>();
        first.control().setOnChanged(changes::add);
        second.control().setOnChanged(changes::add);
        ComponentTree tree = new ComponentTree(root);
        tree.layout(new Rect2f(0f, 0f, 256f, 24f));
        clickKey(tree, first);
        assertEquals(first.control(), tree.focused());
        assertFalse(StudioKeybind.routeNavigationKey(first, keyDown(KeyCodes.A)));
        assertTrue(tree.dispatch(keyDown(KeyCodes.A)));
        assertEquals(KeyCodes.A, first.control().keyCode());
        assertFalse(first.isCapturing());
        clickKey(tree, first);
        clickKey(tree, second);
        tree.update(0.02f);
        assertFalse(first.control().isCapturing());
        assertTrue(tree.dispatch(keyDown(KeyCodes.SPACE)));
        assertEquals(List.of(KeyCodes.A, KeyCodes.SPACE), changes);
        assertEquals(KeyCodes.A, first.control().keyCode());
        assertFalse(second.isCapturing());
        assertFalse(StudioKeybind.routeNavigationKey(second, keyDown(KeyCodes.TAB)));
        assertTrue(tree.failures().isEmpty());
    }

    @Test
    void modalKeyCapturePrecedesNavigationAndOnlyTheSecondEscapeDismisses() {
        ComponentContext ctx = garageContext();
        ComponentTree tree = new ComponentTree(new OreBox(ctx));
        StudioKeybind key = new StudioKeybind(ctx);
        OreModal modal = new OreModal(ctx, new LiteralText(""), key, 120f, 20f).setShowHeader(false);
        modal.setOpen(true);
        tree.overlayManager().push(modal, OverlayManager.Layer.MODAL);
        tree.layout(new Rect2f(0f, 0f, 320f, 190f));
        List<Integer> changes = new ArrayList<>();
        key.control().setOnChanged(changes::add);
        List<Integer> codes = List.of(KeyCodes.LEFT, KeyCodes.RIGHT, KeyCodes.UP, KeyCodes.DOWN, KeyCodes.TAB);
        for (int code : codes) {
            clickKey(tree, key);
            assertTrue(StudioKeybind.routeNavigationKey(key, keyDown(code)));
        }
        clickKey(tree, key);
        assertTrue(StudioKeybind.routeNavigationKey(key, keyDown(KeyCodes.ESCAPE)));
        assertEquals(codes, changes);
        assertEquals(KeyCodes.TAB, key.control().keyCode());
        assertTrue(modal.isOpen());
        assertFalse(StudioKeybind.routeNavigationKey(key, keyDown(KeyCodes.ESCAPE)));
        assertTrue(tree.dispatch(keyDown(KeyCodes.ESCAPE)));
        assertFalse(modal.isOpen());
        assertTrue(tree.failures().isEmpty());
    }

    @Test
    void showroomUsesGroundStockSpeedWithoutReplacingAircraftSpeedOrLegacyValues() {
        TuningStockView stock = new TuningStockView(36f, 7.5f, 0.9f, 14f, 0.55f, 90f, 3.2f, 0f);
        assertEquals(36f, WarehouseTabBuilder.showroomSpeed(defView("GROUND", "GROUND_BASIC", stock)));
        assertEquals(30f, WarehouseTabBuilder.showroomSpeed(defView("AIR", "HELICOPTER", stock)));
        assertEquals(30f, WarehouseTabBuilder.showroomSpeed(
                defView("GROUND", "GROUND_BASIC", TuningStockView.EMPTY)));
    }

    @Test
    void showroomUsesTheRemainingHeightForTheGaugesWithTwoOrThreeToggles() {
        ComponentContext ctx = garageContext();
        OreBox rows = new OreBox(ctx);
        MoonlightArcGauge hull = new MoonlightArcGauge(ctx, MoonlightArcGauge.Kind.HULL, "");
        MoonlightArcGauge fuel = new MoonlightArcGauge(ctx, MoonlightArcGauge.Kind.FUEL, "");
        for (OreWidget gauge : List.of(hull, fuel)) {
            gauge.style().width(106f).minHeight(84f).flexGrow(1f);
        }
        ShowroomCardAotScene card = new ShowroomCardAotScene(() -> "Quick Settings")
                .slot("card-header", GarageStatusPanel::new)
                .slot("spec-strip", WarehouseTabBuilder.SpecStrip::new)
                .slot("hull-gauge", c -> hull)
                .slot("fuel-gauge", c -> fuel)
                .slot("toggles-list", c -> rows);
        float w = WarehouseTabBuilder.CARD_W;
        float h = WarehouseTabBuilder.CARD_H;
        var mounted = VuePageBridge.mount(card.scene(), ctx, w, h, Insets.uniform(0f), 0f);
        card.sync(mounted.tree());
        float previous = 0f;
        for (int count : List.of(2, 3)) {
            rows.style().width(216f).height(count * WarehouseTabBuilder.TOGGLE_ROW_HEIGHT).flexShrink(0f);
            rows.markDirty();
            mounted.tree().layout(new Rect2f(0f, 0f, w, h));
            Rect2f quick = rows.parent().bounds();
            assertEquals(8f, quick.x());
            assertEquals(8f, w - quick.right());
            assertEquals(8f, h - quick.bottom());
            assertEquals(8f, quick.y() - hull.bounds().bottom());
            assertEquals(hull.bounds().height(), fuel.bounds().height());
            assertTrue(hull.bounds().height() >= 84f);
            if (count == 3) {
                assertEquals(WarehouseTabBuilder.TOGGLE_ROW_HEIGHT, previous - hull.bounds().height());
            }
            previous = hull.bounds().height();
            assertTrue(mounted.tree().failures().isEmpty());
        }
    }

    @Test
    void nativePanelsShareThemeAndClampRadiusToShortSide() {
        GarageWidget widget = new GarageWidget(garageContext()) { };
        List<Float> radii = new ArrayList<>();
        IRenderContext render = (IRenderContext) Proxy.newProxyInstance(IRenderContext.class.getClassLoader(),
                new Class<?>[] {IRenderContext.class}, (proxy, method, args) -> {
                    assertEquals("submitPanel", method.getName());
                    radii.add((float) args[1]);
                    assertEquals(dev.hiore.theme.MaterialKey.GLASS, args[2]);
                    assertEquals(dev.hiore.theme.BorderKey.GLASS, args[3]);
                    assertEquals(dev.hiore.theme.ShadowKey.FLOATING, args[4]);
                    return null;
                });
        widget.surface(render, 0f, 0f, 128f, 20f, GarageMaterials.FLOATING);
        widget.surface(render, 0f, 0f, 32f, 32f, GarageMaterials.FLOATING);
        assertEquals(List.of(10f, 16f), radii);
        var theme = MoonlightTheme.THEME;
        assertEquals(2, theme.shadows(dev.hiore.theme.ShadowKey.FLOATING).size());
        assertEquals(2, theme.material(dev.hiore.theme.MaterialKey.GLASS).layers().stream()
                .filter(dev.hiore.theme.PanelMaterial.Radial.class::isInstance).count());
    }

    @Test
    void presetListIsFlushWithTheSummaryForBothActualWorkshopHeights() {
        for (boolean tuning : List.of(true, false)) {
            ComponentContext ctx = garageContext();
            OreBox official = new OreBox(ctx);
            OreBox grid = new OreBox(ctx);
            OreBox custom = new OreBox(ctx);
            OreTextField name = new OreTextField(ctx, InputValidation.TEXT, 24);
            List<Integer> saved = new ArrayList<>();
            List<WorkshopPresetWidgets.CustomSlotItem> items = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                items.add(new WorkshopPresetWidgets.CustomSlotItem(i, false, "", "", false, null));
            }
            OreWidget slots = new WorkshopPresetWidgets.CustomSlotListWidget(ctx, items,
                    new WorkshopPresetWidgets.SlotActionHandler() {
                        @Override
                        public void onLoad(int i) {
                            throw new AssertionError("empty slot loaded");
                        }

                        @Override
                        public void onSave(int i) {
                            saved.add(i);
                        }

                        @Override
                        public void onClear(int i) {
                            throw new AssertionError("empty slot cleared");
                        }
                    });
            float h = tuning ? VehicleTuningModal.SCROLL_HEIGHT : VehicleAppearanceModal.BODY_HEIGHT;
            float y = tuning ? VehicleTuningModal.SCROLL_TOP : VehicleAppearanceModal.BODY_TOP;
            OreWidget pane = WorkshopPresetWidgets.layout(ctx, h, official, grid, custom, name, slots);
            ComponentTree tree = new ComponentTree(pane);
            tree.layout(new Rect2f(0f, 0f, WorkshopLayout.LEFT_WIDTH, h));
            assertTrue(tree.failures().isEmpty(), () -> tree.failures().toString());
            assertEquals(0f, official.bounds().y());
            assertEquals(4f, grid.bounds().y() - official.bounds().bottom());
            assertTrue(grid.bounds().bottom() < custom.bounds().y());
            assertEquals(4f, name.bounds().y() - custom.bounds().bottom());
            assertTrue(name.bounds().bottom() < slots.bounds().y());
            assertEquals(WorkshopLayout.LEFT_WIDTH, slots.bounds().width());
            assertEquals(120f, slots.bounds().height());
            assertEquals(WorkshopLayout.TOP + WorkshopLayout.PANEL_HEIGHT, y + slots.bounds().bottom());
            assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_DOWN,
                    name.bounds().x() + 8f, name.bounds().y() + 9f, 0, 0, 0)));
            assertTrue(name.isFocused());
            tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_UP,
                    name.bounds().x() + 8f, name.bounds().y() + 9f, 0, 0, 0));
            float buttonX = slots.bounds().right() - 40f;
            assertFalse(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_DOWN,
                    buttonX, slots.bounds().bottom() - 29f, 0, 0, 0)), "gap above slot four");
            assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_DOWN,
                    buttonX, slots.bounds().bottom() - 13f, 0, 0, 0)));
            assertEquals(List.of(3), saved);
            assertTrue(tree.failures().isEmpty(), () -> tree.failures().toString());
        }
    }

    @Test
    void workshopVueSlotsAlignWithTheFooterAndLeaveAnOpenGutter() {
        ComponentContext ctx = garageContext();
        for (boolean tuning : List.of(true, false)) {
            OreBox left = new OreBox(ctx);
            left.style().width(WorkshopLayout.LEFT_WIDTH).height(WorkshopLayout.PANEL_HEIGHT).flexShrink(0f);
            OreWidget right = tuning ? new TuningTelemetryPanel(ctx) : new AppearancePreviewPanel(ctx, "U", "J");
            var scene = tuning
                    ? new TuningWorkshopShellAotScene(() -> "").slot("left-column", c -> left)
                            .slot("right-panel", c -> right).scene()
                    : new AppearanceWorkshopShellAotScene(() -> "").slot("left-column", c -> left)
                            .slot("right-panel", c -> right).scene();
            var mounted = WorkshopLayout.mount(scene, ctx);
            mounted.tree().layout(new Rect2f(0f, 0f, WorkshopLayout.WIDTH, WorkshopLayout.CONTENT_HEIGHT));
            assertEquals(WorkshopLayout.INSET, left.bounds().x());
            assertEquals(WorkshopLayout.INSET, WorkshopLayout.WIDTH - right.bounds().right());
            assertEquals(12f, right.bounds().x() - left.bounds().right());
            assertEquals(WorkshopLayout.TOP, left.bounds().y());
            assertEquals(left.bounds().y(), right.bounds().y());
            assertEquals(left.bounds().bottom(), right.bounds().bottom());
            assertEquals(6f, WorkshopLayout.FOOTER_LINE - right.bounds().bottom());
            assertTrue(mounted.tree().failures().isEmpty());
        }
    }

    /**
     * Source-level contract guard: {@code SETTINGS_GRID_KEYS} must list every registered FlyMe
     * binding exactly once, and {@code ALL} must alias it. Reading the source keeps the test free
     * of Minecraft client bootstrap while still failing if a future binding is left out.
     */
    @Test
    void settingsKeybindGridCoversEveryRegisteredBinding() throws IOException {
        Path source = Path.of("src/client/java/dev/flymetothemcoo/adapter262/client/input/"
                + "VehicleKeyBindings.java");
        String text = Files.readString(source);
        List<String> declared = new ArrayList<>();
        Matcher declaration = Pattern.compile(
                "public static final KeyMapping ([A-Z0-9_]+_KEY)\\s*=").matcher(text);
        while (declaration.find()) {
            declared.add(declaration.group(1));
        }
        assertEquals(18, declared.size(), "every FlyMe key binding must be declared exactly once");

        List<String> gridKeys = keyIdentifiers(blockAfter(text,
                "public static final List<KeyMapping> SETTINGS_GRID_KEYS = List.of("));
        assertEquals(18, gridKeys.size(), "the settings grid must list all eighteen bindings");
        assertEquals(new HashSet<>(declared), new HashSet<>(gridKeys),
                "SETTINGS_GRID_KEYS must cover every registered KeyMapping without omissions");
        assertEquals(List.of(
                "PITCH_DOWN_KEY", "PITCH_UP_KEY", "STEER_LEFT_KEY", "STEER_RIGHT_KEY",
                "THROTTLE_UP_KEY", "THROTTLE_DOWN_KEY", "STRAFE_LEFT_KEY", "STRAFE_RIGHT_KEY",
                "TOGGLE_LIGHTS_KEY", "TOGGLE_LANDING_GEAR_KEY",
                "TOGGLE_AMBIENT_LIGHT_KEY", "TOGGLE_SMOKE_KEY",
                "DISMOUNT_KEY", "FREE_LOOK_KEY", "MOUSE_CONTROL_KEY", "TOGGLE_FREE_CAMERA_KEY",
                "OPEN_GARAGE_KEY", "TOGGLE_AFTERBURNER_KEY"), gridKeys,
                "the grid must keep opposite controls side by side");
        assertTrue(text.contains("public static final List<KeyMapping> ALL = SETTINGS_GRID_KEYS;"),
                "ALL must alias SETTINGS_GRID_KEYS so new bindings cannot be omitted");
    }

    private static String blockAfter(String text, String header) {
        int start = text.indexOf(header);
        assertTrue(start >= 0, "missing source declaration: " + header);
        int end = text.indexOf(");", start);
        assertTrue(end > start, "unterminated source declaration: " + header);
        return text.substring(start + header.length(), end);
    }

    private static List<String> keyIdentifiers(String block) {
        List<String> names = new ArrayList<>();
        Matcher matcher = Pattern.compile("\\b([A-Z0-9_]+_KEY)\\b").matcher(block);
        while (matcher.find()) {
            names.add(matcher.group(1));
        }
        return names;
    }

    @Test
    void tenUnlockMaterialSlotsStayOnOneRowAboveTheUnlockButton() {
        assertEquals(10, VehicleUnlockModal.MAX_SINGLE_ROW_MATERIALS);
        assertTrue(VehicleUnlockModal.WIDTH < 800f && VehicleUnlockModal.HEIGHT < 450f,
                "unlock modal must fit inside the 800x450 design canvas");
        assertTrue(VehicleUnlockModal.materialSlotRightEdge(10) <= VehicleUnlockModal.MATERIAL_TRAY_WIDTH,
                "the 10th slot must stay inside the unlock material tray");
        assertTrue(VehicleUnlockModal.MATERIAL_TRAY_WIDTH <= VehicleUnlockModal.WIDTH - 24f,
                "material tray must fit cleanly inside the unlock modal");
    }

    @Test
    void maintenanceModalRestoresOriginalSizeAndUsesAnIconEntry() {
        assertEquals(400f, VehicleMaintenanceModal.WIDTH);
        assertEquals(280f, VehicleMaintenanceModal.HEIGHT);
        assertEquals(248f, VehicleMaintenanceModal.contentBottom());
        assertEquals(10, VehicleMaintenanceModal.MAX_SINGLE_ROW_MATERIALS);
        assertTrue(VehicleMaintenanceModal.WIDTH < 800f && VehicleMaintenanceModal.HEIGHT < 450f,
                "maintenance modal must fit inside the 800x450 design canvas");
        assertTrue(VehicleMaintenanceModal.slotRightEdge(10) <= VehicleMaintenanceModal.SLOT_TRAY_WIDTH,
                "the 10th maintenance slot must stay inside the right-hand slot tray");
        for (Field field : VehicleMaintenanceModal.class.getDeclaredFields()) {
            assertFalse(field.getName().equals("tuningButton"),
                    "the temporary third tuning button must be removed");
        }
    }

    @Test
    void tuningModalUsesStandaloneWorkshopLayoutWithoutOreScrollPane() {
        assertEquals(680f, VehicleTuningModal.WIDTH);
        assertEquals(392f, VehicleTuningModal.HEIGHT);
        assertEquals(360f, VehicleTuningModal.CONTENT_HEIGHT);
        assertEquals(12f, VehicleTuningModal.RIGHT_X - VehicleTuningModal.LEFT_X
                - VehicleTuningModal.LEFT_WIDTH, "the column gap must be clear");
        assertEquals(VehicleTuningModal.LEFT_X, VehicleTuningModal.WIDTH
                - VehicleTuningModal.RIGHT_X - VehicleTuningModal.RIGHT_WIDTH);
        assertTrue(VehicleTuningModal.RIGHT_X + VehicleTuningModal.RIGHT_WIDTH
                        <= VehicleTuningModal.WIDTH - 10f,
                "telemetry panel must fit inside the 680px modal");
        assertTrue(VehicleTuningModal.SCROLL_TOP + VehicleTuningModal.SCROLL_HEIGHT
                        < VehicleTuningModal.FOOTER_LINE_Y,
                "the scrolling area must end above the footer divider");
        assertTrue(VehicleTuningModal.ACTION_BUTTON_TOP + VehicleTuningModal.ACTION_BUTTON_HEIGHT
                        <= VehicleTuningModal.CONTENT_HEIGHT,
                "all four action buttons must stay inside the 360px content area");
        assertTrue(VehicleTuningModal.actionButtonRight(3) <= VehicleTuningModal.WIDTH - 10f,
                "the apply button must stay inside the modal");
        assertTrue(VehicleTuningModal.SLIDER_LEFT + VehicleTuningModal.SLIDER_WIDTH
                        <= VehicleTuningModal.VALUE_LEFT,
                "the long slider must not overlap the value column");
        assertTrue(VehicleTuningModal.VALUE_LEFT + VehicleTuningModal.VALUE_WIDTH
                        <= VehicleTuningModal.CONTENT_WIDTH,
                "the live value column must stay inside the scroll content");
        assertNoOreScrollPane(VehicleTuningModal.class);
        assertNoOreScrollPane(VehicleTuningImportModal.class);

        // Frameless showroom geometry: dock sits cleanly below stage and card inside 880x495.
        assertTrue(ShowroomDock.DOCK_X >= 0f
                        && ShowroomDock.DOCK_X + ShowroomDock.DOCK_W <= WarehouseTabBuilder.PAGE_WIDTH,
                "floating action dock must stay horizontally inside the showroom canvas");
        assertTrue(ShowroomDock.DOCK_Y + ShowroomDock.DOCK_H <= WarehouseTabBuilder.PAGE_HEIGHT,
                "floating action dock must stay inside the showroom page height");
        assertTrue(WarehouseTabBuilder.STAGE_X + WarehouseTabBuilder.STAGE_W
                        < WarehouseTabBuilder.CARD_X,
                "open 3D stage must not overlap the right floating telemetry card");
        assertTrue(WarehouseTabBuilder.CARD_Y + WarehouseTabBuilder.CARD_H <= ShowroomDock.DOCK_Y,
                "right telemetry card must clear the bottom floating action dock");

        // Sister 680x392 appearance workshop invariants.
        assertEquals(680f, VehicleAppearanceModal.WIDTH);
        assertEquals(392f, VehicleAppearanceModal.HEIGHT);
        assertNoOreScrollPane(VehicleAppearanceModal.class);
        assertEquals(0x38BDF8, VehicleAppearanceModal.parseHexColor("#38bdf8"));
        assertEquals(0xFF00AA, VehicleAppearanceModal.parseHexColor("FF00AA"));
        assertEquals(null, VehicleAppearanceModal.parseHexColor("#12345"));
        assertEquals(2.0f, VehicleAppearanceModal.normToCycle(-1f));
        assertEquals(8.0f, VehicleAppearanceModal.normToCycle(2f));
        assertEquals(0f, VehicleAppearanceModal.cycleToNorm(2.0f));
        assertEquals(1f, VehicleAppearanceModal.cycleToNorm(8.0f));

        TuningStockView groundStock = new TuningStockView(
                28f, 7.5f, 0.9f, 14f, 0.55f, 90f, 3.2f, 0f);
        DefView ground = defView("GROUND", "GROUND_BASIC", groundStock);
        assertEquals("28.0 m/s", VehicleTuningModal.axisValueText(ground, 0, 0f, false));
        assertEquals("0.90 G", VehicleTuningModal.axisValueText(ground, 1, 0f, false));
        assertEquals("14.0 m/s\u00B2", VehicleTuningModal.axisValueText(ground, 2, 0f, false));
        assertEquals("55%", VehicleTuningModal.axisValueText(ground, 3, 0f, false));
        assertEquals("90\u00B0/s", VehicleTuningModal.axisValueText(ground, 4, 0f, false));
        assertEquals("32.0 PSI", VehicleTuningModal.axisValueText(ground, 8, 0f, false));
        assertEquals("-1.0\u00B0", VehicleTuningModal.axisValueText(ground, 11, 0f, false));
        assertFalse(VehicleTuningModal.axisValueText(ground, 0, 0f, false).contains("原厂"),
                "the stock readout must be a real physical value");

        TuningStockView airStock = new TuningStockView(
                120f, 1f, 6.0f, 3.5f, 0.97f, 30f, 0.02f, 20f);
        DefView air = defView("AIR", "AIRPLANE", airStock);
        assertEquals("30\u00B0/s", VehicleTuningModal.axisValueText(air, 1, 0f, false));
        assertEquals("0.97", VehicleTuningModal.axisValueText(air, 3, 0f, false));
        // Fixed-wing 12 advanced axes render real aero units (never ground PSI/camber or "--").
        String invReadout = VehicleTuningModal.axisValueText(air, 8, -1f, false);
        assertTrue(invReadout.endsWith("%"), "wingCamber readout should be inverted lift %: " + invReadout);
        String gReadout = VehicleTuningModal.axisValueText(air, 9, 0f, false);
        assertTrue(gReadout.endsWith("G"), "wingAspect readout should be max lift G: " + gReadout);
        String cornerReadout = VehicleTuningModal.axisValueText(air, 11, 0f, false);
        assertTrue(cornerReadout.endsWith("m/s"),
                "cornerSpeedBias readout should be m/s: " + cornerReadout);
        assertEquals("0%", VehicleTuningModal.axisValueText(air, 16, -1f, false));
        assertEquals("100%", VehicleTuningModal.axisValueText(air, 16, 1f, false));
        assertEquals("0%", VehicleTuningModal.axisValueText(air, 19, -1f, false));
        assertEquals("100%", VehicleTuningModal.axisValueText(air, 19, 1f, false));
    }

    private static DefView defView(String type, String flightProfile, TuningStockView stock) {
        return new DefView("p:car", "Car", "vehicle.car.name", type, 0, true, false,
                List.of(), List.of(), List.of(), false, "", 30f, 0, 100f, 1, false, 100f,
                TuningBoundsView.LOCKED, flightProfile, stock);
    }

    private static void assertNoOreScrollPane(Class<?> type) {
        for (Field field : type.getDeclaredFields()) {
            assertFalse(field.getType().getName().contains("OreScrollPane"),
                    type.getSimpleName() + " must not use OreScrollPane");
        }
    }

    @Test
    void advancedCameraEntryAndFeedbackStayInsideTheLeftColumn() {
        assertTrue(SettingsTabBuilder.cameraButtonBottom() < SettingsTabBuilder.feedbackHeadingTop(),
                "the advanced camera button must not overlap the feedback group");
        assertTrue(SettingsTabBuilder.leftColumnLastBottom() < SettingsTabBuilder.columnBodyHeight(),
                "the last toggle must stay inside the display card");
        assertTrue(SettingsTabBuilder.columnBodyHeight() < SettingsTabBuilder.pageBottom(),
                "the card content must fit on the settings page");
    }

    @Test
    void cameraModalControlsFitInsideItsContent() {
        assertTrue(CameraSettingsModal.toggleBottom(8) < CameraSettingsModal.separatorTop(),
                "the eighth toggle must stay above the separator");
        assertTrue(CameraSettingsModal.separatorTop() < CameraSettingsModal.keybindBottom(),
                "the separator must stay above the shortcut row");
        assertTrue(CameraSettingsModal.keybindBottom() < CameraSettingsModal.hintBottom(),
                "the shortcut box must not overlap the dynamic hints");
        assertTrue(CameraSettingsModal.hintBottom() < CameraSettingsModal.CONTENT_HEIGHT,
                "hints must stay inside the modal content");
        assertTrue(CameraSettingsModal.HEIGHT < 495f,
                "the modal must fit inside the 880x495 design canvas");
    }

    @Test
    void ordinaryStateRefreshesDoNotRebuildThePreviewPage() {
        assertTrue(!dev.flymetothemcoo.core.gui.GarageViewLogic
                        .shouldRebuildWarehousePage(false, 0, true),
                "a fuel/health delta must update the warehouse in place");
        assertTrue(dev.flymetothemcoo.core.gui.GarageViewLogic
                        .shouldRebuildWarehousePage(true, 0, true),
                "selecting a different vehicle may reset the preview");
        assertTrue(dev.flymetothemcoo.core.gui.GarageViewLogic
                        .shouldRebuildWarehousePage(false, 1, true),
                "switching away from the warehouse tab rebuilds that tab on return");
        assertTrue(dev.flymetothemcoo.core.gui.GarageViewLogic
                        .shouldRebuildWarehousePage(false, 0, false),
                "the first warehouse build must always create the page");
    }

    @Test
    void oversizedGarageTitleScrollsSlowlyAndLoopsCleanly() {
        assertEquals(0f, GarageStatusPanel.marqueeOffset(180f, GarageStatusPanel.TITLE_MAX_WIDTH, 5f),
                "titles that fit inside the right column must never scroll");
        assertEquals(0f, GarageStatusPanel.marqueeOffset(260f, GarageStatusPanel.TITLE_MAX_WIDTH, 1.0f),
                "long titles pause briefly at the beginning for readability");
        float afterTwoSeconds = GarageStatusPanel.marqueeOffset(
                260f, GarageStatusPanel.TITLE_MAX_WIDTH, GarageStatusPanel.MARQUEE_PAUSE_SECONDS + 2.0f);
        assertEquals(2.0f * GarageStatusPanel.MARQUEE_SPEED_PX_PER_SEC, afterTwoSeconds, 1.0E-3f,
                "after the pause the title advances at the configured slow reading speed");
        float cycle = 260f + GarageStatusPanel.MARQUEE_GAP_PX;
        float fullLoop = GarageStatusPanel.MARQUEE_PAUSE_SECONDS
                + cycle / GarageStatusPanel.MARQUEE_SPEED_PX_PER_SEC;
        assertEquals(0f, GarageStatusPanel.marqueeOffset(
                260f, GarageStatusPanel.TITLE_MAX_WIDTH, fullLoop + 0.5f), 1.0E-3f,
                "after completing a cycle the marquee loops cleanly back into the initial pause");
    }

    @Test
    void nestedViewportBalancesHiOreClipEvenWhenAChildFails() {
        var context = garageContext();
        GarageScrollViewport viewport = new GarageScrollViewport(context);
        viewport.layoutNode().frame().set(0, 0, 100, 48);
        viewport.syncFrames();
        viewport.addEntry(new GarageWidget(context) {
            @Override public void renderBackground(IRenderContext ctx) {
                throw new IllegalStateException("child");
            }
        }, 0, 0, 100, 30);
        viewport.setContentHeight(80);
        List<String> calls = new ArrayList<>();
        IRenderContext render = (IRenderContext) Proxy.newProxyInstance(IRenderContext.class.getClassLoader(),
                new Class<?>[]{IRenderContext.class}, (proxy, method, args) -> {
                    calls.add(method.getName());
                    return null;
                });
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, () -> viewport.renderBackground(render));
        assertEquals(List.of("pushClip", "popClip"), calls);
    }

    @Test
    void catalogScrollKeepsContentFramesAndHitsTheVisibleStarAtFractionalFit() {
        var context = garageContext();
        var grid = new VehicleListModal.CardGrid(context);
        List<Integer> clicks = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            int index = i;
            var card = new VehicleCardWidget(context, "card-" + i, "Card", "AIR",
                    false, false, false, false, null, () -> clicks.add(-1), () -> clicks.add(index));
            card.place(12f + i % 4 * 184f, 4f + i / 4 * 158f);
            grid.addCard(card);
        }
        grid.setRows(6);
        var root = new OreBox(context);
        root.addChild(grid.pane);
        var tree = new ComponentTree(root);
        var window = new Rect2f(0, 0, 756, 352);
        tree.layout(window);
        var second = grid.children().get(5);
        float originalY = second.bounds().y();
        assertEquals(162f, originalY);
        grid.pane.scrollTo(150.75f);
        tree.layout(window);
        assertEquals(150.75f, grid.pane.scrollY());
        assertEquals(originalY, second.bounds().y());
        float x = second.bounds().right() - 16f;
        float y = originalY + 16f - grid.pane.scrollY();
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_DOWN, x, y, 0, 0, 0)));
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_UP, x, y, 0, 0, 0)));
        assertEquals(List.of(5), clicks);
        grid.clearCards();
        grid.setRows(0);
        tree.layout(window);
        assertEquals(0f, grid.pane.scrollY(), "shrinking favorites must reset the offset");
    }

    @Test
    void garageClicksSoundOnceOnlyWhenAnActionIsCommitted() {
        List<SoundRole> sounds = new ArrayList<>();
        var ctx = garageContext((role, volume, pitch) -> sounds.add(role));
        var bar = new GarageTopBar(ctx, 0);
        List<String> actions = new ArrayList<>();
        bar.setOnSelect(i -> actions.add("tab" + i));
        bar.layoutNode().frame().set(0, 8, 880, 36);
        bar.syncFrames();
        bar.pointerDown(350, 20);
        bar.pointerUp(350, 20);
        bar.pointerDown(440, 20);
        bar.pointerUp(530, 20);
        bar.setCurrent(0);
        assertTrue(sounds.isEmpty());
        bar.pointerDown(440, 20);
        bar.pointerUp(440, 20);

        var card = new VehicleCardWidget(ctx, "test", "Card", "AIR", false, true, false,
                false, null, () -> actions.add("card"), () -> actions.add("favorite"));
        card.layoutNode().frame().set(0, 0, 172, 148);
        card.syncFrames();
        card.pointerDown(80, 70);
        card.pointerUp(156, 16);
        assertEquals(List.of("tab1"), actions);
        assertEquals(List.of(SoundRole.CLICK), sounds);
        card.pointerDown(156, 16);
        card.pointerUp(156, 16);
        card.pointerDown(80, 70);
        card.pointerUp(80, 70);
        assertEquals(List.of("tab1", "favorite", "card"), actions);
        assertEquals(List.of(SoundRole.CLICK, SoundRole.CLICK, SoundRole.CLICK), sounds);
    }

    @Test
    void garageTurnReversesWithoutDuplicatingControlsAndHonorsReducedMotion() {
        var ctx = garageContext();
        var motion = new GarageMotion(ctx, transform -> {});
        var pages = VehicleGarageScreen.pageTurn(ctx);
        GaragePlacement.place(pages, 0, 0, 880, 495);
        motion.addChild(pages);
        var first = motion.layer(new OreBox(ctx), GarageMotion.MIDDLE, 440, 247.5f);
        var second = motion.layer(new OreBox(ctx), GarageMotion.MIDDLE, 440, 247.5f);
        pages.show(first, OrePageTurn.Direction.FORWARD);
        var tree = new ComponentTree(motion);
        tree.layout(new Rect2f(0, 0, 880, 495));
        assertFalse(pages.turning());
        pages.show(second, OrePageTurn.Direction.FORWARD);
        motion.update(0.075f);
        assertEquals(0.0625f, pages.progress(), 0.001f, "quarter time uses cubic easing");
        assertTrue(pages.turning());
        assertEquals(List.of(second), pages.children());
        assertEquals(pages, pages.hitTest(400, 160), "turning pages do not accept content clicks");
        float forward = pages.progress();
        List<String> passes = new ArrayList<>();
        IRenderContext render = (IRenderContext) Proxy.newProxyInstance(IRenderContext.class.getClassLoader(),
                new Class<?>[]{IRenderContext.class}, (proxy, method, args) -> {
                    if (method.getName().equals("supportsLayerComposition")) return true;
                    passes.add(method.getName());
                    return null;
                });
        pages.renderBackground(render);
        assertEquals(List.of("pushWindowPage", "popWindowPage", "pushWindowPage", "popWindowPage"), passes,
                "the fitted design bounds must not clip the outgoing and incoming faces");
        assertTrue(pages.reverse());
        assertEquals(1f - forward, pages.progress(), 0.001f);
        assertEquals(first, pages.current());
        for (int i = 0; i < 20; i++) motion.update(1f / 60f);
        assertFalse(pages.turning());
        assertEquals(List.of(first), pages.children());
        ctx.setTheme(ctx.theme().derive().reducedMotion(true).build());
        pages.show(second, OrePageTurn.Direction.BACKWARD);
        assertFalse(pages.turning());
        assertEquals(second, pages.current());
    }

    @Test
    void feedbackCircleAndSvgShareTheLeftCapCenter() {
        GarageNotice notice = new GarageNotice(garageContext());
        List<Float> centers = new ArrayList<>();
        IRenderContext render = (IRenderContext) Proxy.newProxyInstance(IRenderContext.class.getClassLoader(),
                new Class<?>[]{IRenderContext.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "submitPanel" -> {
                            Rect2f box = (Rect2f) args[0];
                            float radius = (float) args[1];
                            assertEquals(box.height() * 0.5f, radius);
                            centers.add(box.x() + radius);
                            centers.add(box.y() + radius);
                        }
                        case "submitCircle" -> {
                            centers.add((float) args[0]);
                            centers.add((float) args[1]);
                        }
                        case "submitSvg" -> {
                            Rect2f box = (Rect2f) args[1];
                            centers.add(box.x() + box.width() * 0.5f);
                            centers.add(box.y() + box.height() * 0.5f);
                        }
                    }
                    return null;
                });
        for (var accent : List.of(ColorRole.TOAST_WARNING_ACCENT, ColorRole.ACCENT_HOVER,
                ColorRole.DANGER_HIGHLIGHT)) {
            centers.clear();
            notice.show("Test", accent, 880);
            notice.draw(render, 440, 17.5f, 0.8f);
            assertEquals(6, centers.size());
            assertEquals(centers.subList(0, 2), centers.subList(2, 4));
            assertEquals(centers.subList(0, 2), centers.subList(4, 6));
        }
    }

    @Test
    void reversibleGarageMotionKeepsTheDockFirstInAndLastOut() {
        var motion = new GarageMotion(garageContext(), t -> { });
        assertEquals(0f, motion.blur());
        motion.update(GarageMotion.STEP / 2);
        assertTrue(motion.progress(GarageMotion.BOTTOM) > 0);
        assertEquals(0f, motion.progress(GarageMotion.MIDDLE));
        motion.update(GarageMotion.STEP);
        assertTrue(motion.progress(GarageMotion.MIDDLE) > 0);
        assertEquals(0f, motion.progress(GarageMotion.TOP));
        motion.update(GarageMotion.TOTAL);
        assertEquals(1f, motion.blur());
        motion.close();
        motion.update(GarageMotion.STEP / 2);
        assertTrue(motion.progress(GarageMotion.TOP) < 1);
        assertEquals(1f, motion.progress(GarageMotion.BOTTOM));
        motion.update(GarageMotion.DURATION);
        assertEquals(0f, motion.progress(GarageMotion.TOP));
        assertTrue(motion.progress(GarageMotion.BOTTOM) > 0);
        motion.update(GarageMotion.TOTAL);
        assertTrue(motion.finished());
        assertEquals(0f, motion.blur());
    }

    @Test
    void slowFirstFrameCannotSkipTheStaggeredEntranceOrDelayClosing() {
        var motion = new GarageMotion(garageContext(), transform -> {});
        motion.update(0.1f);
        assertTrue(motion.progress(GarageMotion.BOTTOM) > 0);
        assertEquals(0, motion.progress(GarageMotion.MIDDLE));
        motion.update(0.1f);
        assertTrue(motion.progress(GarageMotion.MIDDLE) > 0);
        assertEquals(0, motion.progress(GarageMotion.TOP));
        motion.close();
        motion.update(0.1f);
        assertTrue(motion.finished());
    }

    @Test
    void tiltedEdgesLiftTowardsThePointerAndReturnToIdentity() {
        List<SceneTransform> frames = new ArrayList<>();
        var motion = new GarageMotion(garageContext(), frames::add);
        motion.pointer(0f, 1f, true);
        for (int i = 0; i < 6; i++) motion.update(1f / 60);
        var transform = frames.getLast();
        motion.setDragging(true);
        for (int i = 0; i < 30; i++) {
            motion.pointer(1f, 0f, true);
            motion.update(1f / 60);
        }
        assertEquals(transform, frames.getLast());
        motion.setDragging(false);
        assertTrue(transform.x() > 0 && transform.y() < 0);
        var projection = new SceneProjection();
        projection.set(new Rect2f(0, 0, 880, 495), transform, 1, 0);
        assertTrue(projection.targetX() - projection.x(0, 495)
                > projection.x(880, 0) - projection.targetX());
        for (float x : new float[] {0, 440, 880}) {
            for (float y : new float[] {0, 247.5f, 495}) {
                float u = projection.x(x, y), v = projection.y(x, y);
                assertEquals(x, projection.inverseX(u, v), 0.001);
                assertEquals(y, projection.inverseY(u, v), 0.001);
            }
        }
        for (int i = 0; i < 90; i++) {
            motion.pointer(0f, 1f, true);
            motion.update(1f / 60);
        }
        assertEquals(new SceneTransform(7f, -5.25f, 1f, 3.25f, 4.2f, 1350f), frames.getLast());
        motion.pointer(1f, 0f, true);
        for (int i = 0; i < 90; i++) motion.update(1f / 60);
        assertEquals(new SceneTransform(-7f, 5.25f, 1f, -3.25f, -4.2f, 1350f), frames.getLast());
        motion.leave();
        for (int i = 0; i < 90; i++) motion.update(1f / 60);
        assertEquals(SceneTransform.IDENTITY, frames.getLast());
        var reduced = garageContext();
        reduced.setTheme(reduced.theme().derive().reducedMotion(true).build());
        var instant = new GarageMotion(reduced, t -> { throw new AssertionError("unexpected tilt"); });
        instant.pointer(0, 1, true);
        instant.update(0.1f);
        assertEquals(1, instant.blur());
        instant.close();
        assertTrue(instant.finished());
    }

    @Test
    void modalRetainsFocusLockUntilItsSingleCloseCallback() {
        var ctx = garageContext();
        var overlays = new ComponentTree(new OreBox(ctx)).overlayManager();
        List<Boolean> close = new ArrayList<>();
        OreModal modal = new OreModal(ctx, new LiteralText("Test"), new OreBox(ctx), 300f, 190f)
                .setTransition(LayerTransition.FLOATING)
                .setOnClose(() -> close.add(overlays.topModal() == null));
        modal.setOpen(true);
        overlays.push(modal, OverlayManager.Layer.MODAL);
        overlays.update(0.065f);
        float t = modal.transitionProgress();
        assertTrue(t > 0 && t < 1);
        assertTrue(overlays.closeTop());
        assertTrue(modal.isClosing() && modal.isFocusLocked());
        assertEquals(t, modal.transitionProgress());
        modal.setOpen(true);
        assertEquals(t, modal.transitionProgress());
        overlays.update(1f);
        assertFalse(modal.isClosing());
        assertTrue(modal.requestClose());
        assertFalse(modal.requestClose());
        assertEquals(modal, overlays.topModal());
        overlays.update(1f);
        assertEquals(List.of(true), close);
        assertFalse(modal.isOpen());
    }

    @Test
    void styledTogglePreservesItsSpringAcrossAnAcknowledgement() {
        List<Boolean> values = new ArrayList<>();
        var toggle = GarageMaterials.toggle(garageContext(), false, values::add);
        List<MaterialKey> keys = new ArrayList<>();
        IRenderContext render = (IRenderContext) Proxy.newProxyInstance(IRenderContext.class.getClassLoader(),
                new Class<?>[] {IRenderContext.class}, (proxy, method, args) -> {
                    if (method.getName().equals("submitPanel")) keys.add((MaterialKey) args[2]);
                    return null;
                });
        toggle.renderBackground(render);
        assertTrue(toggle.keyPressed(KeyCodes.SPACE, 0));
        toggle.update(0.02f);
        float p = toggle.thumbProgress();
        assertTrue(p > 0 && p < 1);
        toggle.setOn(true);
        assertEquals(p, toggle.thumbProgress());
        toggle.renderBackground(render);
        // The native switch blends both rails in the intermediate frame, followed by the thumb.
        assertEquals(5, keys.size());
        assertEquals(keys.get(0), keys.get(2));
        assertFalse(keys.get(0).equals(keys.get(3)));
        assertEquals(keys.get(1), keys.get(4));
        toggle.setEnabled(false);
        assertFalse(toggle.keyPressed(KeyCodes.SPACE, 0));
        assertEquals(List.of(true), values);
    }

    @Test
    void workshopPillsHandleReversalAndShrinkingCategoriesWithoutGhostClicks() {
        List<Integer> changes = new ArrayList<>();
        List<SoundRole> sounds = new ArrayList<>();
        var ctx = garageContext((role, volume, pitch) -> sounds.add(role));
        var pills = GarageMaterials.segments(ctx, List.of("A", "B", "C", "D"), 0);
        pills.setOnSelect(changes::add);
        pills.layoutNode().frame().set(0, 0, 244, 22);
        pills.syncFrames();
        pills.pointerDown(22, 11);
        pills.pointerUp(22, 11);
        assertTrue(sounds.isEmpty());
        assertTrue(pills.pointerDown(212, 11));
        pills.pointerUp(212, 11);
        pills.update(0.025f);
        pills.pointerDown(82, 11);
        pills.pointerUp(82, 11);
        pills.update(0.025f);
        float velocity = pills.selectionVelocity();
        pills.setItems(List.of("A", "B", "C", "D")).select(1);
        assertEquals(velocity, pills.selectionVelocity());
        assertTrue(pills.keyPressed(KeyCodes.RIGHT, 0));
        pills.setItems(List.of("A", "B"));
        assertEquals(List.of(3, 1, 2), changes);
        assertEquals(1, pills.selected());
        pills.select(0);
        assertEquals(0, pills.selected());
        assertEquals(3, changes.size());
        assertEquals(List.of(SoundRole.CLICK, SoundRole.CLICK, SoundRole.CLICK), sounds);
    }

    @Test
    void importBackButtonAndPanelUseConcentricCorners() {
        assertEquals(MoonlightTheme.RADIUS_LG, VehicleTuningImportModal.BACK_INSET + 10f);
        assertEquals(VehicleTuningImportModal.BACK_INSET, VehicleTuningImportModal.HEIGHT
                - StudioModalFrame.HEADER_HEIGHT - VehicleTuningImportModal.BACK_TOP - 20f);
    }

    @Test
    void garageScreenEnablesHarmonyHdFontAndGpuBlurWithCleanRestore() throws IOException {
        Path source = Path.of("src/client/java/dev/flymetothemcoo/adapter262/client/gui/"
                + "VehicleGarageScreen.java");
        String text = Files.readString(source);
        assertTrue(text.contains(".setFontFamily(OreFonts.Family.HARMONY)"));
        assertFalse(text.contains("OreFonts.setBodyFamily("), "the garage must leave other hosts' fonts alone");
        assertTrue(text.contains("host.setBlurProgress(root.blur()).extractBlur(extractor)"),
                "garage screen must enable MC 26.2 native GPU Gaussian blur background");
        assertTrue(text.contains(".withTransparentRoot()"),
                "garage screen must use a frameless transparent scene root");
        assertTrue(text.contains("HiOreModHubScreen.open(this)"),
                "top-right utility button must open HiOre Mod Center directly (Issue 22 #9)");
        assertTrue(text.contains(".setBlurProgress(1f)") && text.contains(".setTransition(LayerTransition.FLOATING)"),
                "secondary modals must render behind a full-screen GPU blur overlay (Issue 22 #3)");
    }

    @Test
    void issue22RegressionsAreLockedIn() {
        // 1) Obsidian Acrylic dark secondary buttons & concentric radii.
        assertEquals(ColorRole.TEXT_PRIMARY,
                MoonlightTheme.THEME.state(ButtonVariant.SECONDARY, ControlState.DEFAULT).text(),
                "secondary buttons must use light text on dark acrylic surfaces");
        assertTrue(MoonlightTheme.THEME.radius(Radius.LG) >= 14,
                "concentric modal/card outer radius must be >= 14");

        ComponentContext ctx = new ComponentContext(MoonlightTheme.THEME,
                stub(ITextSource.class), stub(ITextMeasurer.class), stub(IClipboard.class),
                stub(ISoundPlayer.class), stub(IKeybindBridge.class), stub(ITimeSource.class), null);

        // 2) VuePageBridge must preserve explicit widths on ABSOLUTE OreLabels (Issue 22 #1).
        OreLabel absLabel = new OreLabel(ctx, new LiteralText("HUD"), TypeRole.BODY,
                LabelOverflow.ELLIPSIS, 140);
        absLabel.style().position(LayoutStyle.Position.ABSOLUTE).width(140f);
        VuePageBridge.normalizeFlexLabels(absLabel);
        assertEquals(140f, absLabel.style().width(), 1.0E-4f,
                "absolute-positioned labels inside Vue slots must keep their explicit width");

        OreLabel flexLabel = new OreLabel(ctx, new LiteralText("Title"), TypeRole.BODY,
                LabelOverflow.ELLIPSIS, 336);
        VuePageBridge.normalizeFlexLabels(flexLabel);
        assertTrue(Float.isNaN(flexLabel.style().width()),
                "flex labels generated by Vue AOT must clear fixed 336px width");

        // 3) Workshop right-hand panels must stay RELATIVE inside flex rows (Issue 22 #2).
        TuningTelemetryPanel telemetry = new TuningTelemetryPanel(ctx);
        assertEquals(LayoutStyle.Position.RELATIVE, telemetry.style().position(),
                "TuningTelemetryPanel must stay RELATIVE so it never overlaps left sliders");
        AppearancePreviewPanel preview = new AppearancePreviewPanel(ctx, "U", "J");
        assertEquals(LayoutStyle.Position.RELATIVE, preview.style().position(),
                "AppearancePreviewPanel must stay RELATIVE so it never overlaps left tabs");
    }

    @Test
    void issue23RegressionsAreLockedIn() throws IOException {
        // 1) Distinct emerald ON toggle track vs white thumb, Titanium White PRIMARY buttons (#1, #5).
        assertTrue(MoonlightTheme.THEME.color(ColorRole.ACCENT_DEFAULT)
                        != MoonlightTheme.THEME.color(ColorRole.SWITCH_THUMB),
                "ON toggle track must contrast clearly against the white thumb");
        assertEquals(ColorRole.TEXT_ON_LIGHT,
                MoonlightTheme.THEME.state(ButtonVariant.PRIMARY, ControlState.DEFAULT).text(),
                "Titanium White primary buttons must use dark text for legibility");

        // 2) Exact concentric ShowroomDock ends (#4).
        assertEquals(398f, ShowroomDock.DOCK_W, 1.0E-4f);
        assertEquals(44f, ShowroomDock.DOCK_H, 1.0E-4f);
        assertEquals(5f, ShowroomDock.PAD, 1.0E-4f);
        assertEquals(5f, ShowroomDock.slotLeft(0), 1.0E-4f, "left icon must be concentric");
        assertEquals(ShowroomDock.DOCK_W - 5f,
                ShowroomDock.slotLeft(6) + ShowroomDock.ICON_BTN, 1.0E-4f,
                "right icon must be concentric");

        // 3) Uniform 14px outer horizontal alignment across TopBar, Showroom & Settings (#14).
        assertEquals(GarageTopBar.MARGIN_X, WarehouseTabBuilder.STAGE_X, 1.0E-4f);
        assertEquals(GarageTopBar.MARGIN_X, SettingsTabBuilder.OUTER_MARGIN_X, 1.0E-4f);
        assertEquals(VehicleGarageScreen.SCENE_WIDTH - GarageTopBar.MARGIN_X,
                WarehouseTabBuilder.CARD_X + WarehouseTabBuilder.CARD_W, 1.0E-4f);

        // 4) StudioModalFrame must call super.renderBackground and center close btn at R=16 (#6-#10, #12).
        assertEquals(6f, StudioModalFrame.CLOSE_INSET, 1.0E-4f);
        assertEquals(MoonlightTheme.RADIUS_LG,
                StudioModalFrame.CLOSE_INSET + StudioModalFrame.CLOSE_SIZE * 0.5f, 1.0E-4f,
                "close button center must match modal outer corner radius center");
        String frameSource = Files.readString(Path.of(
                "src/client/java/dev/flymetothemcoo/adapter262/client/gui/StudioModalFrame.java"));
        assertTrue(frameSource.contains("super.renderBackground(ctx);"),
                "StudioModalFrame must paint child widget backgrounds");
        assertTrue(frameSource.contains("super.renderForeground(ctx);"),
                "StudioModalFrame must paint child widget foregrounds");
    }

    @Test
    void aboutTitleAndHdAsciiTitleScalesAvoidVerticalOverlap() {
        // Under HiOre 2.0 HD font, TypeRole.TITLE is already 13 logical px tall; scaling by 1.35x
        // stays within the 20px title slot (~17.55px) instead of double-scaling to 26px.
        assertEquals(1.35f, GarageWidget.titleScale(true, true), 1.0E-4f);
        assertEquals(2.0f, GarageWidget.titleScale(true, false), 1.0E-4f);
        assertEquals(1.85f, GarageWidget.titleScale(false, true), 1.0E-4f);
        assertTrue(AboutTabBuilder.TITLE_BLOCK_HEIGHT >= 9f * AboutTabBuilder.TITLE_SCALE + 6f,
                "Minecraft Ten title row must leave clear breathing room above the version line");
        var logoDoc = GarageBrandLogo.document();
        assertTrue(logoDoc != null && !logoDoc.usesCurrentColor(),
                "Moonlight vector logo must parse cleanly and preserve its original multi-colour fills");
        Path iconPath = Path.of("../flymetothemcoo-mod/src/main/resources/assets/flymetothemcoo/icon.png");
        assertTrue(Files.isRegularFile(iconPath),
                "Fabric mod icon.png must be present in flymetothemcoo-mod resources");
    }

    @Test
    void tuningHoverIndexAndStatsRadarProfileStayNormalizedAndBounded() {
        assertEquals(0, TuningTelemetryPanel.sampleIndexForX(10f, 34f, 260f, 28));
        assertEquals(0, TuningTelemetryPanel.sampleIndexForX(34f, 34f, 260f, 28));
        assertEquals(27, TuningTelemetryPanel.sampleIndexForX(294f, 34f, 260f, 28));
        assertEquals(27, TuningTelemetryPanel.sampleIndexForX(500f, 34f, 260f, 28));
        assertEquals(14, TuningTelemetryPanel.sampleIndexForX(164f, 34f, 260f, 28));

        assertTrue(VehicleStatsModal.WIDTH < 800f && VehicleStatsModal.HEIGHT < 450f,
                "stats modal must fit inside the 800x450 design canvas");
        TuningStockView groundStock = new TuningStockView(
                28f, 7.5f, 0.9f, 14f, 0.55f, 90f, 3.2f, 0f);
        DefView ground = defView("GROUND", "GROUND_BASIC", groundStock);
        var groundSnap = dev.flymetothemcoo.core.physics.TuningTelemetrySimulator.simulateFromView(
                ground, dev.flymetothemcoo.core.physics.VehicleTuning.STOCK);
        VehicleStatsModal.RadarProfile groundProfile =
                VehicleStatsModal.computeRadarProfile(ground, groundSnap);
        assertEquals(5, groundProfile.labels().length);
        assertFalse(groundProfile.modified(), "stock tuning should report unmodified");
        for (int i = 0; i < 5; i++) {
            assertEquals(VehicleStatsModal.STOCK_RING, groundProfile.stockNorm()[i], 1.0E-4f);
            assertEquals(VehicleStatsModal.STOCK_RING, groundProfile.tunedNorm()[i], 1.0E-4f);
        }
        // A +20% improvement must bulge visibly outside the stock reference ring, while a -20%
        // trade-off must contract inside it.
        assertTrue(VehicleStatsModal.relativeNorm(28f, 33.6f, true) > VehicleStatsModal.STOCK_RING + 0.18f);
        assertTrue(VehicleStatsModal.relativeNorm(28f, 22.4f, true) < VehicleStatsModal.STOCK_RING - 0.18f);
        assertTrue(VehicleStatsModal.relativeNorm(40f, 32f, false) > VehicleStatsModal.STOCK_RING + 0.18f);

        TuningStockView airStock = new TuningStockView(
                120f, 1f, 6.0f, 3.5f, 0.97f, 30f, 0.02f, 20f);
        DefView air = defView("AIR", "AIRPLANE", airStock);
        var airSnap = dev.flymetothemcoo.core.physics.TuningTelemetrySimulator.simulateFromView(
                air, dev.flymetothemcoo.core.physics.VehicleTuning.STOCK);
        VehicleStatsModal.RadarProfile airProfile =
                VehicleStatsModal.computeRadarProfile(air, airSnap);
        assertEquals(5, airProfile.labels().length);
        for (int i = 0; i < 5; i++) {
            assertEquals(VehicleStatsModal.STOCK_RING, airProfile.stockNorm()[i], 1.0E-4f);
            assertTrue(airProfile.tunedNorm()[i] >= 0.18f && airProfile.tunedNorm()[i] <= 1f);
        }
    }

    @Test
    void appearanceModalAvoidsMissingUnicodeCheckmarkInHarmonyFont() throws IOException {
        Path source = Path.of("src/client/java/dev/flymetothemcoo/adapter262/client/gui/"
                + "VehicleAppearanceModal.java");
        String text = Files.readString(source);
        assertFalse(text.contains("\u2713"), "U+2713 checkmark renders as tofu in HarmonyOS Sans");
        assertTrue(text.contains("submitCircle("),
                "appearance footer status should use anti-aliased HiOre circle dot");
    }

    @Test
    void scrollViewportCoastsWithMomentumAndReboundsElastically() {
        GarageScrollViewport viewport = newViewport(OreTokens.DARK);
        float baseThumb = viewport.thumbHeight();

        assertTrue(viewport.wheel(-1), "downward wheel notch must be accepted");
        viewport.update(0.016f);
        float firstStep = viewport.scrollY();
        assertTrue(firstStep > 0f, "wheel impulse must start scrolling immediately");
        viewport.update(0.05f);
        assertTrue(viewport.scrollY() > firstStep, "momentum must continue coasting between frames");

        // Push outward at the top boundary: rubber-band stretches negative, compresses thumb, and
        // critically-damped spring rebounds smoothly back to 0.
        viewport.resetScroll();
        assertTrue(viewport.wheel(2), "upward wheel at top boundary must trigger elastic stretch");
        viewport.update(0.03f);
        assertTrue(viewport.scrollY() < 0f, "overscroll should stretch past top bound");
        assertTrue(viewport.thumbHeight() < baseThumb,
                "scrollbar thumb must compress during elastic overscroll");
        for (int i = 0; i < 60; i++) {
            viewport.update(0.016f);
        }
        assertEquals(0f, viewport.scrollY(), 0.25f,
                "elastic overscroll must rebound smoothly back to the top boundary");

        // Reduced motion skips momentum/overscroll and snaps directly within bounds.
        GarageScrollViewport reduced = newViewport(OreTokens.DARK.derive().reducedMotion(true).build());
        reduced.wheel(1);
        assertEquals(0f, reduced.scrollY(), 1.0E-4f,
                "reduced motion must not overscroll above the top boundary");
        reduced.wheel(-1);
        assertEquals(44f, reduced.scrollY(), 1.0E-4f,
                "reduced motion must step directly without coasting");
    }

    private static GarageScrollViewport newViewport(OreTheme theme) {
        ComponentContext ctx = new ComponentContext(theme, stub(ITextSource.class),
                stub(ITextMeasurer.class), stub(IClipboard.class), stub(ISoundPlayer.class),
                stub(IKeybindBridge.class), stub(ITimeSource.class), null);
        GarageScrollViewport viewport = new GarageScrollViewport(ctx);
        viewport.layoutNode().frame().set(0f, 0f, 320f, 200f);
        viewport.syncFrames();
        viewport.setContentHeight(600f);
        return viewport;
    }

    @Test
    void moonlightThemeGarageIconsAndVueAotScenesInitializeCleanly() {
        assertEquals(FormAppearance.ROUNDED, MoonlightTheme.THEME.formAppearance());
        assertEquals(ButtonAppearance.ROUNDED, MoonlightTheme.THEME.buttonAppearance());
        assertEquals(ToggleAppearance.ROUNDED, MoonlightTheme.THEME.toggleAppearance());

        assertEquals(15, GarageIcons.allKeys().size());
        for (IconKey key : GarageIcons.allKeys()) {
            SvgDocument doc = GarageIcons.document(key);
            assertTrue(doc != null, "SVG icon must register and parse cleanly: " + key);
            assertTrue(doc.usesCurrentColor(), "icon must support dynamic tinting: " + key);
        }

        ComponentContext ctx = new ComponentContext(MoonlightTheme.THEME,
                stub(ITextSource.class), stub(ITextMeasurer.class), stub(IClipboard.class),
                stub(ISoundPlayer.class), stub(IKeybindBridge.class), stub(ITimeSource.class), null);

        AboutPageAotScene about = new AboutPageAotScene(stub(AboutPageAotScene.AboutHost.class));
        VuePageBridge.Mounted aboutM = VuePageBridge.mount(about.scene(), ctx,
                AboutTabBuilder.PAGE_WIDTH, AboutTabBuilder.PAGE_HEIGHT,
                new Insets(18f, 36f, 18f, 36f), 12f);
        about.sync(aboutM.tree());

        StatsModalAotScene stats = new StatsModalAotScene(stub(StatsModalAotScene.StatsHost.class));
        VuePageBridge.Mounted statsM = VuePageBridge.mount(stats.scene(), ctx,
                VehicleStatsModal.WIDTH, VehicleStatsModal.CONTENT_HEIGHT,
                new Insets(0f, 0f, 0f, 0f), 0f);
        stats.sync(statsM.tree());

        MaintenanceModalAotScene maint = new MaintenanceModalAotScene(
                stub(MaintenanceModalAotScene.MaintenanceHost.class));
        VuePageBridge.Mounted maintM = VuePageBridge.mount(maint.scene(), ctx,
                VehicleMaintenanceModal.WIDTH, VehicleMaintenanceModal.contentBottom(),
                new Insets(0f, 0f, 0f, 0f), 0f);
        maint.sync(maintM.tree());

        UnlockModalAotScene unlock = new UnlockModalAotScene(
                stub(UnlockModalAotScene.UnlockHost.class));
        VuePageBridge.Mounted unlockM = VuePageBridge.mount(unlock.scene(), ctx,
                VehicleUnlockModal.WIDTH, VehicleUnlockModal.CONTENT_HEIGHT,
                new Insets(0f, 0f, 0f, 0f), 0f);
        unlock.sync(unlockM.tree());

        ShowroomCardAotScene showroomCard = new ShowroomCardAotScene(
                stub(ShowroomCardAotScene.ShowroomCardHost.class));
        VuePageBridge.Mounted showroomM = VuePageBridge.mount(showroomCard.scene(), ctx,
                WarehouseTabBuilder.CARD_W, WarehouseTabBuilder.CARD_H,
                new Insets(0f, 0f, 0f, 0f), 0f);
        showroomCard.sync(showroomM.tree());

        CatalogModalAotScene catalog = new CatalogModalAotScene(
                stub(CatalogModalAotScene.CatalogHost.class));
        VuePageBridge.Mounted catalogM = VuePageBridge.mount(catalog.scene(), ctx,
                VehicleListModal.MODAL_W, VehicleListModal.CONTENT_H,
                new Insets(0f, 0f, 0f, 0f), 0f);
        catalog.sync(catalogM.tree());

        SettingsTabAotScene settings = new SettingsTabAotScene(
                stub(SettingsTabAotScene.SettingsHost.class));
        VuePageBridge.Mounted settingsM = VuePageBridge.mount(settings.scene(), ctx,
                SettingsTabBuilder.PAGE_WIDTH, SettingsTabBuilder.PAGE_HEIGHT,
                new Insets(4f, 16f, 10f, 16f), 0f);
        settings.sync(settingsM.tree());

        CameraSettingsModalAotScene camera = new CameraSettingsModalAotScene(
                stub(CameraSettingsModalAotScene.CameraHost.class));
        VuePageBridge.Mounted cameraM = VuePageBridge.mount(camera.scene(), ctx,
                CameraSettingsModal.WIDTH, CameraSettingsModal.CONTENT_HEIGHT,
                new Insets(0f, 0f, 0f, 0f), 0f);
        camera.sync(cameraM.tree());

        TuningWorkshopShellAotScene tuningShell = new TuningWorkshopShellAotScene(
                stub(TuningWorkshopShellAotScene.TuningShellHost.class));
        VuePageBridge.Mounted tuningM = VuePageBridge.mount(tuningShell.scene(), ctx,
                VehicleTuningModal.WIDTH, VehicleTuningModal.CONTENT_HEIGHT,
                new Insets(0f, 0f, 0f, 0f), 0f);
        tuningShell.sync(tuningM.tree());

        AppearanceWorkshopShellAotScene appearanceShell = new AppearanceWorkshopShellAotScene(
                stub(AppearanceWorkshopShellAotScene.AppearanceShellHost.class));
        VuePageBridge.Mounted appearanceM = VuePageBridge.mount(appearanceShell.scene(), ctx,
                VehicleAppearanceModal.WIDTH, VehicleAppearanceModal.CONTENT_HEIGHT,
                new Insets(0f, 0f, 0f, 0f), 0f);
        appearanceShell.sync(appearanceM.tree());
    }

    @SuppressWarnings("unchecked")
    private static <T> T stub(Class<T> type) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> {
                    Class<?> ret = method.getReturnType();
                    if (ret == String.class) {
                        return "";
                    }
                    if (ret == boolean.class) {
                        return false;
                    }
                    if (ret == int.class) {
                        return 0;
                    }
                    if (ret == float.class) {
                        return 0f;
                    }
                    if (ret == TextMetrics.class) {
                        return new TextMetrics(0, 10, 10, 0, 10, List.of());
                    }
                    return null;
                });
    }
}