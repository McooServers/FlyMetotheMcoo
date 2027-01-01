package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.gui.preview.GarageGameObjectRenderer;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.TypeRole;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * Shared, hand-crafted HiOre widgets for the "预设方案" (Presets) tab in both standalone
 * 680×380 workshops ({@link VehicleTuningModal} and {@link VehicleAppearanceModal}).
 *
 * <p>Geometry is tuned to fit inside a 342×286 column with zero scrolling:
 * <ul>
 *   <li>{@code y=0..14}: official / pack-exclusive section header</li>
 *   <li>{@code y=18..112}: 2×2 official / pack preset cards (each 167×44)</li>
 *   <li>{@code y=122..136}: custom 4-slot section header</li>
 *   <li>{@code y=140..158}: optional inline slot-name input row</li>
 *   <li>{@code y=164..284}: four 342×27 custom slot rows with inline load/save/clear pills</li>
 * </ul></p>
 */
final class WorkshopPresetWidgets {
    static final float COLUMN_WIDTH = 342f;
    static final float OFFICIAL_HEADER_Y = 0f;
    static final float OFFICIAL_HEADER_H = 14f;
    static final float OFFICIAL_GRID_Y = 18f;
    static final float OFFICIAL_GRID_H = 94f;
    static final float CUSTOM_HEADER_Y = 122f;
    static final float CUSTOM_HEADER_H = 14f;
    static final float NAME_ROW_Y = 140f;
    static final float NAME_ROW_H = 18f;
    static final float NAME_FIELD_X = 52f;
    static final float NAME_FIELD_W = 204f;
    static final float CUSTOM_LIST_Y = 164f;
    static final float CUSTOM_LIST_H = 120f;

    private static final int CARD_BG = MoonlightTheme.BG_CARD;
    private static final int CARD_HOVER_BG = 0xB826262C;
    private static final int CARD_ACTIVE_BG = 0x28FFFFFF;
    private static final int CARD_BORDER = MoonlightTheme.BORDER_GLASS;
    private static final int ACCENT_GREEN = MoonlightTheme.TELEMETRY_GREEN;
    private static final int ACCENT_CYAN = MoonlightTheme.TELEMETRY_SILVER;
    private static final int ACCENT_RED = MoonlightTheme.TELEMETRY_RED;
    private static final int PILL_BG = MoonlightTheme.BG_SUNKEN;
    private static final int PILL_HOVER_BG = 0x33FFFFFF;

    private WorkshopPresetWidgets() {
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
            rect(ctx, x, y + 2f, 2f, 10f, accentColor);
            text(ctx, title, x + 6f, y + 1f, TypeRole.LABEL, TEXT_PRIMARY);

            if (!badge.isEmpty()) {
                float titleW = textWidth(title, TypeRole.LABEL);
                float bx = x + 12f + titleW;
                float bw = textWidth(badge, TypeRole.CAPTION) + 10f;
                ctx.submitSdfRect(rect(bx, y + 0.5f, bw, 13f), 0xFF232830, 3f, 0f);
                ctx.submitSdfRect(rect(bx, y + 0.5f, bw, 13f), accentColor, 3f, 1f);
                textCentered(ctx, badge, bx + bw * 0.5f, y + 3.5f, TypeRole.CAPTION, accentColor);
            }

            if (!rightHint.isEmpty()) {
                float hintW = textWidth(rightHint, TypeRole.CAPTION);
                text(ctx, rightHint, x + w - hintW, y + 2f, TypeRole.CAPTION, TEXT_DISABLED);
            }
        }
    }

    /** Subtle label & suffix hint framing the optional slot-name {@code OreTextField}. */
    static final class NameRowBackdrop extends GarageWidget {
        private final String label;
        private final String suffixHint;

        NameRowBackdrop(ComponentContext context, String label, String suffixHint) {
            super(context);
            this.label = label == null ? "" : label;
            this.suffixHint = suffixHint == null ? "" : suffixHint;
        }

        @Override
        public boolean contains(float x, float y) {
            return false;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            float x = bounds().x();
            float y = bounds().y();
            text(ctx, label, x + 2f, y + 4f, TypeRole.CAPTION, TEXT_SECONDARY);
            float hintX = x + NAME_FIELD_X + NAME_FIELD_W + 8f;
            text(ctx, suffixHint, hintX, y + 4f, TypeRole.CAPTION, TEXT_DISABLED);
        }
    }

    /** 2×2 official / pack-authored preset card grid (max 4 cards). */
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
                rect(ctx, cx, cy, cardW, CARD_H, bg);
                outline(ctx, cx, cy, cardW, CARD_H, 1f,
                        active ? accentColor : hover ? 0xFF565D6D : CARD_BORDER);
                if (active) {
                    rect(ctx, cx + 1f, cy + 1f, 2f, CARD_H - 2f, accentColor);
                }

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
                        if (rgb >= 0) {
                            rect(ctx, dx, cy + 8f, dotSize, dotSize, 0xFF000000 | (rgb & 0xFFFFFF));
                            outline(ctx, dx, cy + 8f, dotSize, dotSize, 1f, 0xFF8A93A5);
                        } else {
                            rect(ctx, dx, cy + 8f, dotSize, dotSize, 0xFF1A1C21);
                            outline(ctx, dx, cy + 8f, dotSize, dotSize, 1f, 0xFF474C56);
                        }
                    }
                } else if (active) {
                    rect(ctx, cx + cardW - 12f, cy + 10f, 5f, 5f, accentColor);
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
        private static final float ROW_H = 27f;
        private static final float ROW_GAP = 4f;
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
                float ry = i * (ROW_H + ROW_GAP);
                if (relY >= ry && relY <= ry + ROW_H) {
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
            float ry = bounds().y() + row * (ROW_H + ROW_GAP);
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
                float ry = y + i * (ROW_H + ROW_GAP);
                boolean rowHover = i == hoveredRow;
                boolean active = item.occupied() && item.active();
                int bg = active ? CARD_ACTIVE_BG : rowHover ? CARD_HOVER_BG : CARD_BG;
                rect(ctx, x, ry, w, ROW_H, bg);
                outline(ctx, x, ry, w, ROW_H, 1f,
                        active ? ACCENT_GREEN : CARD_BORDER);

                // Slot index badge (#1 .. #4)
                float badgeX = x + 6f;
                float badgeY = ry + 5f;
                rect(ctx, badgeX, badgeY, 22f, 17f, active ? 0xFF1F382A : PILL_BG);
                outline(ctx, badgeX, badgeY, 22f, 17f, 1f,
                        active ? ACCENT_GREEN : 0xFF474C56);
                textCentered(ctx, "#" + (item.index() + 1), badgeX + 11f, badgeY + 3f,
                        TypeRole.CAPTION, active ? ACCENT_GREEN : TEXT_SECONDARY);

                float cursorX = badgeX + 28f;
                if (item.occupied() && item.previewSwatches() != null
                        && item.previewSwatches().length > 0) {
                    int[] swatches = item.previewSwatches();
                    for (int s = 0; s < swatches.length; s++) {
                        int rgb = swatches[s];
                        float sx = cursorX + s * 10f;
                        rect(ctx, sx, ry + 10f, 7f, 7f,
                                rgb >= 0 ? (0xFF000000 | (rgb & 0xFFFFFF)) : 0xFF1A1C21);
                        outline(ctx, sx, ry + 10f, 7f, 7f, 1f,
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
            rect(ctx, x, y, w, h, hover ? PILL_HOVER_BG : PILL_BG);
            outline(ctx, x, y, w, h, 1f, hover ? hoverAccent : 0xFF474C56);
            textCentered(ctx, label, x + w * 0.5f, y + 3f, TypeRole.CAPTION,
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
