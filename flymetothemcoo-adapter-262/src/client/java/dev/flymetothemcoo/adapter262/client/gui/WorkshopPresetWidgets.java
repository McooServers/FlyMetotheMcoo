package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.config.ClientPresetSlotStore;
import dev.flymetothemcoo.adapter262.client.gui.preview.GarageGameObjectRenderer;
import dev.flymetothemcoo.adapter262.client.gui.vue.WorkshopPresetsAotScene;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.OreWidget;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.geom.Insets;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;
import java.util.List;
import java.util.function.IntConsumer;

/** The two workshops share one Vue layout. The preset list is the last flex item in both. */
final class WorkshopPresetWidgets {
    private static final float SECTION_HEIGHT = 14f;
    private static final float NAME_FIELD_W = 204f;
    private static final float NAME_ROW_H = 18f;
    private static final float SLOT_HEIGHT = 27f;
    private static final float SLOT_GAP = Space.XS.value();
    private static final float CUSTOM_LIST_H =
            ClientPresetSlotStore.SLOT_COUNT * (SLOT_HEIGHT + SLOT_GAP) - SLOT_GAP;

    private static final int CARD_BG = MoonlightTheme.BG_CARD;
    private static final int CARD_HOVER_BG = 0xB826262C;
    private static final int CARD_ACTIVE_BG = 0x28FFFFFF;
    private static final int CARD_BORDER = MoonlightTheme.BORDER_SUBTLE;
    private static final int ACCENT_GREEN = MoonlightTheme.TELEMETRY_GREEN;
    private static final int ACCENT_CYAN = MoonlightTheme.TELEMETRY_SILVER;
    private static final int ACCENT_RED = MoonlightTheme.TELEMETRY_RED;
    private static final int PILL_BG = MoonlightTheme.BG_SUNKEN;
    private static final int PILL_HOVER_BG = 0x33FFFFFF;

    private WorkshopPresetWidgets() {
    }

    static OreWidget layout(ComponentContext context, float height, OreWidget officialHeading,
                            OreWidget grid, OreWidget customHeading, OreWidget nameField, OreWidget slots) {
        officialHeading.style().height(SECTION_HEIGHT);
        grid.style().height(OfficialPresetGrid.CARD_H * 2f + OfficialPresetGrid.GAP_Y);
        customHeading.style().height(SECTION_HEIGHT);
        nameField.style().width(NAME_FIELD_W).height(NAME_ROW_H).flexShrink(0f);
        slots.style().height(CUSTOM_LIST_H).flexShrink(0f);
        WorkshopPresetsAotScene scene = new WorkshopPresetsAotScene(
                GarageTexts.tr("flymetothemcoo.gui.preset.name_label", "方案命名"),
                GarageTexts.tr("flymetothemcoo.gui.preset.name_hint", "存入时生效"))
                .slot("official-heading", ctx -> officialHeading)
                .slot("official-grid", ctx -> grid)
                .slot("custom-heading", ctx -> customHeading)
                .slot("name-field", ctx -> nameField)
                .slot("custom-slots", ctx -> slots);
        VuePageBridge.Mounted mounted = VuePageBridge.mount(scene.scene(), context,
                WorkshopLayout.LEFT_WIDTH, height, Insets.uniform(0f), 0f);
        GaragePlacement.place(mounted.root(), 0f, 0f, WorkshopLayout.LEFT_WIDTH, height);
        scene.sync(mounted.tree());
        return mounted.root();
    }

    /** Immutable card view for one official or pack-authored preset. */
    record PresetCardItem(
            String id,
            String title,
            String subtitle,
            boolean active,
            int[] previewSwatches) {
    }

    /** Immutable row view for one of the four local custom slots. */
    record CustomSlotItem(
            int index,
            boolean occupied,
            String displayName,
            String metaText,
            boolean active,
            int[] previewSwatches) {
    }

    interface SlotActionHandler {
        void onLoad(int slotIndex);

        void onSave(int slotIndex);

        void onClear(int slotIndex);
    }

    /** Crisp section heading with a 2px accent bar, optional badge pill, and right-aligned hint. */
    static final class SectionHeader extends GarageWidget {
        private final String title;
        private final String badge;
        private final String rightHint;
        private final int accentColor;

        SectionHeader(ComponentContext context, String title, String badge, String rightHint,
                      int accentColor) {
            super(context);
            this.title = title == null ? "" : title;
            this.badge = badge == null ? "" : badge;
            this.rightHint = rightHint == null ? "" : rightHint;
            this.accentColor = accentColor;
        }

        @Override
        public boolean contains(float x, float y) {
            return false;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            float x = bounds().x();
            float y = bounds().y();
            float w = bounds().width();
            ctx.submitSdfRect(rect(x, y + 2f, 2f, 10f), accentColor, 1f, 0f);
            text(ctx, title, x + 6f, centeredTop(y, bounds().height(), TypeRole.LABEL),
                    TypeRole.LABEL, TEXT_PRIMARY);

            if (!badge.isEmpty()) {
                float titleW = textWidth(title, TypeRole.LABEL);
                float bx = x + 12f + titleW;
                float bw = textWidth(badge, TypeRole.CAPTION) + 10f;
                roundedPanel(ctx, bx, y + 0.5f, bw, 13f, 6.5f, 0xFF18272A, accentColor);
                textCentered(ctx, badge, bx + bw * 0.5f, centeredTop(y, bounds().height(), TypeRole.CAPTION),
                        TypeRole.CAPTION, accentColor);
            }

            if (!rightHint.isEmpty()) {
                float hintW = textWidth(rightHint, TypeRole.CAPTION);
                text(ctx, rightHint, x + w - hintW, centeredTop(y, bounds().height(), TypeRole.CAPTION),
                        TypeRole.CAPTION, MUTED);
            }
        }
    }

    static final class OfficialPresetGrid extends GarageWidget {
        private static final float CARD_H = 44f;
        private static final float GAP_X = 8f;
        private static final float GAP_Y = 6f;

        private final GarageGameObjectRenderer nativeScissors;
        private final Rect2f subtitleClip = new Rect2f();
        private final long marqueeStartNanos = System.nanoTime();
        private final List<PresetCardItem> items;
        private final IntConsumer onSelect;
        private final int accentColor;
        private int hovered = -1;

        OfficialPresetGrid(ComponentContext context, List<PresetCardItem> items,
                           IntConsumer onSelect, int accentColor) {
            super(context);
            this.nativeScissors = context.gameObjectRenderer()
                    instanceof GarageGameObjectRenderer renderer ? renderer : null;
            this.items = items == null ? List.of() : List.copyOf(items);
            this.onSelect = onSelect;
            this.accentColor = accentColor;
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
            if (idx >= 0 && idx < items.size()) {
                onSelect.accept(idx);
                return true;
            }
            return false;
        }

        private int indexAt(float px, float py) {
            if (!contains(px, py)) {
                return -1;
            }
            float cardW = (bounds().width() - GAP_X) * 0.5f;
            int limit = Math.min(4, items.size());
            for (int i = 0; i < limit; i++) {
                int col = i % 2;
                int row = i / 2;
                float cx = bounds().x() + col * (cardW + GAP_X);
                float cy = bounds().y() + row * (CARD_H + GAP_Y);
                if (px >= cx && px <= cx + cardW && py >= cy && py <= cy + CARD_H) {
                    return i;
                }
            }
            return -1;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            float x = bounds().x();
            float y = bounds().y();
            float cardW = (bounds().width() - GAP_X) * 0.5f;
            int limit = Math.min(4, items.size());
            for (int i = 0; i < limit; i++) {
                PresetCardItem item = items.get(i);
                int col = i % 2;
                int row = i / 2;
                float cx = x + col * (cardW + GAP_X);
                float cy = y + row * (CARD_H + GAP_Y);
                boolean active = item.active();
                boolean hover = i == hovered;
                int bg = active ? CARD_ACTIVE_BG : hover ? CARD_HOVER_BG : CARD_BG;
                roundedPanel(ctx, cx, cy, cardW, CARD_H, 8f, bg,
                        active ? accentColor : hover ? MoonlightTheme.BORDER_HOVER : CARD_BORDER);

                // Optional right-aligned 3-color preview dots (Appearance presets)
                int[] swatches = item.previewSwatches();
                float titleRight = cx + cardW - 7f;
                if (swatches != null && swatches.length > 0) {
                    float dotSize = 8f;
                    float dotGap = 3f;
                    float totalW = swatches.length * dotSize + (swatches.length - 1) * dotGap;
                    float sx = cx + cardW - 7f - totalW;
                    titleRight = sx - 5f;
                    for (int s = 0; s < swatches.length; s++) {
                        float dx = sx + s * (dotSize + dotGap);
                        int rgb = swatches[s];
                        roundedPanel(ctx, dx, cy + 8f, dotSize, dotSize, 4f,
                                rgb >= 0 ? 0xFF000000 | (rgb & 0xFFFFFF) : 0xFF1A1C21, 0x88FFFFFF);
                    }
                } else if (active) {
                    ctx.submitCircle(cx + cardW - 10f, cy + 12f, 2.5f, accentColor, 0, 0f);
                    titleRight = cx + cardW - 16f;
                }

                // Truncate with ellipsis in pure Java — never call HiOre ctx.pushClip/popClip
                // inside a modal, because Fabric26RenderContext.popClip() latches the scissor.
                String title = fitEllipsis(item.title(),
                        Math.max(10f, titleRight - (cx + 8f)), TypeRole.BODY);
                text(ctx, title, cx + 8f, cy + 6f, TypeRole.BODY,
                        active ? TEXT_PRIMARY : TEXT_SECONDARY);

                renderSubtitle(ctx, item.subtitle(), cx + 8f, cy + 25f, cardW - 16f);
            }
        }

        /**
         * Renders the preset description cleanly; oversized descriptions scroll slowly and loop
         * using the exact same marquee timing as {@link GarageStatusPanel} via balanced native
         * scissors (never HiOre {@code pushClip/popClip}).
         */
        private void renderSubtitle(IRenderContext ctx, String subtitle, float x, float y,
                                    float maxWidth) {
            if (subtitle == null || subtitle.isEmpty() || maxWidth <= 4f) {
                return;
            }
            float fullWidth = textWidth(subtitle, TypeRole.CAPTION);
            if (fullWidth <= maxWidth) {
                text(ctx, subtitle, x, y, TypeRole.CAPTION, MUTED);
                return;
            }
            if (nativeScissors == null) {
                text(ctx, fitEllipsis(subtitle, maxWidth, TypeRole.CAPTION), x, y,
                        TypeRole.CAPTION, MUTED);
                return;
            }
            float elapsedSeconds = Math.max(0f, (System.nanoTime() - marqueeStartNanos) * 1.0E-9f);
            float offset = GarageStatusPanel.marqueeOffset(fullWidth, maxWidth, elapsedSeconds);
            float cycle = fullWidth + GarageStatusPanel.MARQUEE_GAP_PX;
            subtitleClip.set(x, y - 2f, maxWidth, 16f);
            boolean clipped = nativeScissors.pushNativeScissor(subtitleClip);
            try {
                text(ctx, subtitle, x - offset, y, TypeRole.CAPTION, MUTED);
                if (x - offset + cycle < x + maxWidth) {
                    text(ctx, subtitle, x - offset + cycle, y, TypeRole.CAPTION, MUTED);
                }
            } finally {
                if (clipped) {
                    nativeScissors.popNativeScissor();
                }
            }
        }

        private String fitEllipsis(String value, float maxWidth, TypeRole role) {
            return truncateText(this, value, maxWidth, role);
        }
    }

    /** Four compact custom preset slot rows with inline Load / Overwrite / Clear / Save pills. */
    static final class CustomSlotListWidget extends GarageWidget {
        private static final float PILL_H = 17f;
        private static final float PILL_Y_OFF = 5f;

        private static final int ACT_NONE = 0;
        private static final int ACT_LOAD = 1;
        private static final int ACT_SAVE = 2;
        private static final int ACT_CLEAR = 3;

        private final List<CustomSlotItem> slots;
        private final SlotActionHandler handler;
        private int hoveredRow = -1;
        private int hoveredAction = ACT_NONE;

        CustomSlotListWidget(ComponentContext context, List<CustomSlotItem> slots,
                             SlotActionHandler handler) {
            super(context);
            this.slots = slots == null ? List.of() : List.copyOf(slots);
            this.handler = handler;
        }

        @Override
        public boolean contains(float x, float y) {
            return x >= bounds().x() && x <= bounds().right()
                    && y >= bounds().y() && y <= bounds().bottom();
        }

        @Override
        public boolean pointerMove(float x, float y) {
            hoveredRow = rowAt(y);
            hoveredAction = hoveredRow >= 0 ? actionAt(hoveredRow, x, y) : ACT_NONE;
            return hoveredRow >= 0;
        }

        @Override
        public boolean pointerDown(float x, float y) {
            int row = rowAt(y);
            if (row < 0 || row >= slots.size()) {
                return false;
            }
            int action = actionAt(row, x, y);
            CustomSlotItem item = slots.get(row);
            if (action == ACT_LOAD && item.occupied()) {
                handler.onLoad(item.index());
                return true;
            }
            if (action == ACT_SAVE) {
                handler.onSave(item.index());
                return true;
            }
            if (action == ACT_CLEAR && item.occupied()) {
                handler.onClear(item.index());
                return true;
            }
            return false;
        }

        private int rowAt(float py) {
            float relY = py - bounds().y();
            if (relY < 0f) {
                return -1;
            }
            for (int i = 0; i < slots.size(); i++) {
                float ry = i * (SLOT_HEIGHT + SLOT_GAP);
                if (relY >= ry && relY <= ry + SLOT_HEIGHT) {
                    return i;
                }
            }
            return -1;
        }

        private int actionAt(int row, float px, float py) {
            if (row < 0 || row >= slots.size()) {
                return ACT_NONE;
            }
            float x = bounds().x();
            float w = bounds().width();
            float ry = bounds().y() + row * (SLOT_HEIGHT + SLOT_GAP);
            if (py < ry + PILL_Y_OFF || py > ry + PILL_Y_OFF + PILL_H) {
                return ACT_NONE;
            }
            CustomSlotItem item = slots.get(row);
            if (item.occupied()) {
                float loadX = x + w - 102f;
                float saveX = x + w - 62f;
                float clearX = x + w - 22f;
                if (px >= loadX && px <= loadX + 36f) {
                    return ACT_LOAD;
                }
                if (px >= saveX && px <= saveX + 36f) {
                    return ACT_SAVE;
                }
                if (px >= clearX && px <= clearX + 18f) {
                    return ACT_CLEAR;
                }
            } else {
                float saveEmptyX = x + w - 80f;
                if (px >= saveEmptyX && px <= saveEmptyX + 76f) {
                    return ACT_SAVE;
                }
            }
            return ACT_NONE;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            float x = bounds().x();
            float y = bounds().y();
            float w = bounds().width();

            String loadLabel = GarageTexts.tr("flymetothemcoo.gui.preset.load", "载入");
            String overwriteLabel = GarageTexts.tr("flymetothemcoo.gui.preset.overwrite", "覆盖");
            String saveNewLabel = GarageTexts.tr("flymetothemcoo.gui.preset.save_current", "存入当前");
            String emptyLabel = GarageTexts.tr("flymetothemcoo.gui.preset.empty_slot", "空槽位");

            for (int i = 0; i < slots.size(); i++) {
                CustomSlotItem item = slots.get(i);
                float ry = y + i * (SLOT_HEIGHT + SLOT_GAP);
                boolean rowHover = i == hoveredRow;
                boolean active = item.occupied() && item.active();
                int bg = active ? CARD_ACTIVE_BG : rowHover ? CARD_HOVER_BG : CARD_BG;
                roundedPanel(ctx, x, ry, w, SLOT_HEIGHT, 8f, bg, active ? ACCENT_GREEN : CARD_BORDER);
                float badgeX = x + 6f;
                float badgeY = ry + 5f;
                roundedPanel(ctx, badgeX, badgeY, 22f, 17f, 6f, active ? 0xFF1F382A : PILL_BG,
                        active ? ACCENT_GREEN : CARD_BORDER);
                textCentered(ctx, "#" + (item.index() + 1), badgeX + 11f,
                        centeredTop(badgeY, 17f, TypeRole.CAPTION),
                        TypeRole.CAPTION, active ? ACCENT_GREEN : TEXT_SECONDARY);

                float cursorX = badgeX + 28f;
                if (item.occupied() && item.previewSwatches() != null
                        && item.previewSwatches().length > 0) {
                    int[] swatches = item.previewSwatches();
                    for (int s = 0; s < swatches.length; s++) {
                        int rgb = swatches[s];
                        float sx = cursorX + s * 10f;
                        roundedPanel(ctx, sx, ry + 10f, 7f, 7f, 3.5f,
                                rgb >= 0 ? (0xFF000000 | (rgb & 0xFFFFFF)) : 0xFF1A1C21,
                                rgb >= 0 ? 0xFF8A93A5 : 0xFF474C56);
                    }
                    cursorX += swatches.length * 10f + 4f;
                }

                float actionsLeft = item.occupied() ? x + w - 108f : x + w - 86f;
                float metaReserve = 0f;
                if (item.occupied() && item.metaText() != null && !item.metaText().isEmpty()) {
                    float metaW = textWidth(item.metaText(), TypeRole.CAPTION);
                    text(ctx, item.metaText(), actionsLeft - metaW - 4f, ry + 8f,
                            TypeRole.CAPTION, MUTED);
                    metaReserve = metaW + 10f;
                }

                float nameW = Math.max(12f, actionsLeft - metaReserve - cursorX);
                String name = truncateText(this,
                        item.occupied() ? item.displayName() : emptyLabel,
                        nameW, TypeRole.BODY);
                text(ctx, name, cursorX, ry + 7f, TypeRole.BODY,
                        item.occupied() ? TEXT_PRIMARY : TEXT_DISABLED);

                // Inline flat action pills
                float py = ry + PILL_Y_OFF;
                if (item.occupied()) {
                    drawPill(ctx, x + w - 102f, py, 36f, PILL_H, loadLabel,
                            rowHover && hoveredAction == ACT_LOAD, ACCENT_GREEN);
                    drawPill(ctx, x + w - 62f, py, 36f, PILL_H, overwriteLabel,
                            rowHover && hoveredAction == ACT_SAVE, ACCENT_CYAN);
                    drawPill(ctx, x + w - 22f, py, 18f, PILL_H, "×",
                            rowHover && hoveredAction == ACT_CLEAR, ACCENT_RED);
                } else {
                    drawPill(ctx, x + w - 80f, py, 76f, PILL_H, saveNewLabel,
                            rowHover && hoveredAction == ACT_SAVE, ACCENT_CYAN);
                }
            }
        }

        private void drawPill(IRenderContext ctx, float x, float y, float w, float h, String label,
                              boolean hover, int hoverAccent) {
            roundedPanel(ctx, x, y, w, h, h * 0.5f, hover ? PILL_HOVER_BG : PILL_BG,
                    hover ? hoverAccent : CARD_BORDER);
            textCentered(ctx, label, x + w * 0.5f, centeredTop(y, h, TypeRole.CAPTION), TypeRole.CAPTION,
                    hover ? hoverAccent : TEXT_SECONDARY);
        }
    }

    /** Truncates {@code value} with an ellipsis so it fits inside {@code maxWidth} without scissors. */
    private static String truncateText(GarageWidget widget, String value, float maxWidth,
                                       TypeRole role) {
        if (value == null || value.isEmpty() || maxWidth <= 0f) {
            return "";
        }
        if (widget.textWidth(value, role) <= maxWidth) {
            return value;
        }
        String ellipsis = "…";
        float ellipsisW = widget.textWidth(ellipsis, role);
        if (ellipsisW >= maxWidth) {
            return "";
        }
        int lo = 0;
        int hi = value.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (widget.textWidth(value.substring(0, mid), role) + ellipsisW <= maxWidth) {
                lo = mid;
            } else {
                hi = mid - 1;
            }
        }
        return lo <= 0 ? ellipsis : value.substring(0, lo) + ellipsis;
    }
}
