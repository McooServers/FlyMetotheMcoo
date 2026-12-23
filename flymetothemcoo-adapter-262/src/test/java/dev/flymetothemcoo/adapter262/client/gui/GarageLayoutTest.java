package dev.flymetothemcoo.adapter262.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.net.VehicleViews.DefView;
import dev.flymetothemcoo.core.net.VehicleViews.TuningBoundsView;
import dev.flymetothemcoo.core.net.VehicleViews.TuningStockView;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Geometry contracts for the three layouts changed in Playtest Round 7. These use the same
 * constants the widgets place with, so a regression in the coordinates fails a unit test instead
 * of only showing up as overlapping pixels in a screenshot.
 */
class GarageLayoutTest {
    private static final float MODAL_INNER_RIGHT = 320f - 8f;

    @Test
    void twelveKeybindsFitInTheRightColumnAboveTheResetButton() {
        assertEquals(12, SettingsTabBuilder.keybindCount());
        assertTrue(SettingsTabBuilder.controlsLastBottom() < SettingsTabBuilder.modelHeadingTop(),
                "controls and model blocks must not overlap in the left column");
        for (int index = 0; index < SettingsTabBuilder.keybindCount(); index++) {
            assertTrue(SettingsTabBuilder.keybindCellBottom(index) < SettingsTabBuilder.resetButtonTop(),
                    "keybind cell " + index + " overlaps the reset button");
        }
        assertTrue(SettingsTabBuilder.resetButtonBottom() < SettingsTabBuilder.pageBottom(),
                "reset button must stay inside the 800x450 page");
    }

    @Test
    void tenUnlockMaterialSlotsStayOnOneRowAboveTheUnlockButton() {
        assertEquals(10, VehicleUnlockModal.MAX_SINGLE_ROW_MATERIALS);
        assertTrue(VehicleUnlockModal.materialSlotRightEdge(10) <= MODAL_INNER_RIGHT,
                "the 10th slot must stay inside the unlock modal");
        assertTrue(VehicleUnlockModal.materialSlotBottomEdge() < VehicleUnlockModal.UNLOCK_BUTTON_TOP,
                "material slots must not be covered by the unlock button");
    }

    @Test
    void maintenanceModalRestoresOriginalSizeAndUsesAnIconEntry() {
        assertEquals(320f, VehicleMaintenanceModal.WIDTH);
        assertEquals(224f, VehicleMaintenanceModal.HEIGHT);
        assertEquals(204f, VehicleMaintenanceModal.contentBottom());
        assertEquals(10, VehicleMaintenanceModal.MAX_SINGLE_ROW_MATERIALS);
        float tenthSlotRight = VehicleMaintenanceModal.SLOT_LEFT
                + 9 * VehicleMaintenanceModal.SLOT_PITCH + VehicleMaintenanceModal.SLOT_SIZE;
        assertTrue(tenthSlotRight <= MODAL_INNER_RIGHT,
                "the 10th maintenance slot must stay inside the modal");
        assertTrue(VehicleMaintenanceModal.REPAIR_SLOT_TOP
                        + VehicleMaintenanceModal.SLOT_SIZE
                        < VehicleMaintenanceModal.REPAIR_BUTTON_TOP,
                "repair materials must not be covered by the repair button");
        assertTrue(VehicleMaintenanceModal.FUEL_SLOT_TOP
                        + VehicleMaintenanceModal.SLOT_SIZE
                        < VehicleMaintenanceModal.REFUEL_BUTTON_TOP,
                "fuel slots must not be covered by the refuel button");
        assertTrue(VehicleMaintenanceModal.REFUEL_BUTTON_TOP + 20f
                        <= VehicleMaintenanceModal.contentBottom(),
                "refuel button must stay inside the restored 320x224 modal");
        for (Field field : VehicleMaintenanceModal.class.getDeclaredFields()) {
            assertFalse(field.getName().equals("tuningButton"),
                    "the temporary third tuning button must be removed");
        }
    }

    @Test
    void tuningModalUsesStandaloneWorkshopLayoutWithoutOreScrollPane() {
        assertEquals(680f, VehicleTuningModal.WIDTH);
        assertEquals(380f, VehicleTuningModal.HEIGHT);
        assertEquals(360f, VehicleTuningModal.CONTENT_HEIGHT);
        assertTrue(VehicleTuningModal.LEFT_X + VehicleTuningModal.LEFT_WIDTH
                        < VehicleTuningModal.DIVIDER_X,
                "left parameter column must stay left of the vertical divider");
        assertTrue(VehicleTuningModal.DIVIDER_X < VehicleTuningModal.RIGHT_X,
                "telemetry panel must sit to the right of the vertical divider");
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

        // Floating toolbar spacing rule: maintenance wrench stays at the bottom with one 23px gap above.
        assertEquals(80f, WarehouseTabBuilder.FLOATING_TUNING_Y);
        assertEquals(103f, WarehouseTabBuilder.FLOATING_APPEARANCE_Y);
        assertEquals(149f, WarehouseTabBuilder.FLOATING_MAINTENANCE_Y);
        assertEquals(46f, WarehouseTabBuilder.FLOATING_MAINTENANCE_Y
                - WarehouseTabBuilder.FLOATING_APPEARANCE_Y,
                "maintenance wrench must keep one empty 23px slot above it");

        // Sister 680x380 appearance workshop invariants.
        assertEquals(680f, VehicleAppearanceModal.WIDTH);
        assertEquals(380f, VehicleAppearanceModal.HEIGHT);
        assertNoOreScrollPane(VehicleAppearanceModal.class);
        assertEquals(0x38BDF8, VehicleAppearanceModal.parseHexColor("#38bdf8"));
        assertEquals(0xFF00AA, VehicleAppearanceModal.parseHexColor("FF00AA"));
        assertEquals(null, VehicleAppearanceModal.parseHexColor("#12345"));
        assertEquals(2.0f, VehicleAppearanceModal.normToCycle(-1f));
        assertEquals(8.0f, VehicleAppearanceModal.normToCycle(2f));
        assertEquals(0f, VehicleAppearanceModal.cycleToNorm(2.0f));
        assertEquals(1f, VehicleAppearanceModal.cycleToNorm(8.0f));

        // Shared workshop preset tab layout fits inside both 342x286 / 342x288 columns without scroll.
        assertTrue(WorkshopPresetWidgets.OFFICIAL_GRID_Y + WorkshopPresetWidgets.OFFICIAL_GRID_H
                        < WorkshopPresetWidgets.CUSTOM_HEADER_Y,
                "official preset 2x2 grid must clear the custom slot section header");
        assertTrue(WorkshopPresetWidgets.NAME_ROW_Y + WorkshopPresetWidgets.NAME_ROW_H
                        < WorkshopPresetWidgets.CUSTOM_LIST_Y,
                "slot name input row must clear the custom slot list");
        assertTrue(WorkshopPresetWidgets.CUSTOM_LIST_Y + WorkshopPresetWidgets.CUSTOM_LIST_H
                        <= VehicleAppearanceModal.BODY_HEIGHT,
                "four custom slot rows must fit inside Appearance modal body");
        assertTrue(WorkshopPresetWidgets.CUSTOM_LIST_Y + WorkshopPresetWidgets.CUSTOM_LIST_H
                        <= VehicleTuningModal.SCROLL_HEIGHT,
                "four custom slot rows must fit inside Tuning modal left column");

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
                120f, 1f, 0f, 3.5f, 0.97f, 30f, 0.02f, 0f);
        DefView air = defView("AIR", "AIRPLANE", airStock);
        assertEquals("30\u00B0/s", VehicleTuningModal.axisValueText(air, 1, 0f, false));
        assertEquals("0.97", VehicleTuningModal.axisValueText(air, 3, 0f, false));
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
        assertTrue(SettingsTabBuilder.leftColumnLastBottom() < SettingsTabBuilder.dividerBottom(),
                "the left column must stay above the vertical divider bottom");
        assertTrue(SettingsTabBuilder.dividerBottom() < SettingsTabBuilder.pageBottom(),
                "the divider must stay inside the 800x450 page");
    }

    @Test
    void cameraModalControlsFitInsideItsContent() {
        assertTrue(CameraSettingsModal.toggleBottom(7) < CameraSettingsModal.separatorTop(),
                "the eighth toggle must stay above the separator");
        assertTrue(CameraSettingsModal.separatorTop() < CameraSettingsModal.keybindBottom(),
                "the separator must stay above the shortcut row");
        assertTrue(CameraSettingsModal.keybindBottom() < CameraSettingsModal.hintBottom(),
                "the shortcut box must not overlap the dynamic hints");
        assertTrue(CameraSettingsModal.hintBottom() < CameraSettingsModal.CONTENT_HEIGHT,
                "hints must stay inside the modal content");
        assertTrue(CameraSettingsModal.HEIGHT < 450f,
                "the modal must fit inside the 800x450 design canvas");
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

    /**
     * HiOre's {@code Fabric26RenderContext.popClip()} latches nested scissors inside modals,
     * wiping out subsequent widgets and foreground button/text labels (Issue 19). Keep these
     * modal widgets permanently free of {@code pushClip}/{@code popClip}.
     */
    @Test
    void workshopModalsNeverCallUnsafeHiOrePushClip() throws IOException {
        Path guiDir = Path.of("src/client/java/dev/flymetothemcoo/adapter262/client/gui");
        for (String file : List.of("AppearancePreviewPanel.java", "WorkshopPresetWidgets.java",
                "VehicleAppearanceModal.java", "VehicleTuningModal.java")) {
            for (String line : Files.readAllLines(guiDir.resolve(file))) {
                String trimmed = line.trim();
                if (trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")) {
                    continue;
                }
                assertFalse(trimmed.contains(".pushClip(") || trimmed.contains(".popClip("),
                        file + " must not call HiOre pushClip/popClip inside a modal: " + trimmed);
            }
        }
    }

    @Test
    void garageContextRemainsBinaryCompatibleWithInitialHiOre265362Release() throws IOException {
        Path garageContext = Path.of("src/client/java/dev/flymetothemcoo/adapter262/client/gui/GarageContext.java");
        for (String line : Files.readAllLines(garageContext)) {
            String trimmed = line.trim();
            if (trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")) {
                continue;
            }
            assertFalse(trimmed.contains("setTextInputFactory("),
                    "GarageContext must not call ComponentContext.setTextInputFactory (absent in initial 26.53.62+26.2 standalone JAR); use the 4-arg OreTextField constructor");
        }
    }
}