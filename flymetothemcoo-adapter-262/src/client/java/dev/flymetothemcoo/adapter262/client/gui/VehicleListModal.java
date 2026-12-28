package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.gui.preview.GarageGameObjectRenderer;
import dev.flymetothemcoo.adapter262.client.net.ClientPackLangOverlay;
import dev.flymetothemcoo.core.gui.GarageViewLogic;
import dev.flymetothemcoo.core.gui.ListScrollMath;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.GuiStatePayload;
import dev.flymetothemcoo.core.net.VehicleViews.DefView;
import dev.flymetothemcoo.core.net.VehicleViews.InstView;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreModal;
import dev.hiore.components.OreSegmentedControl;
import dev.hiore.components.OreTextField;
import dev.hiore.components.Orientation;
import dev.hiore.components.InputValidation;
import dev.hiore.components.OverlayManager;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.anim.ScrollPhysics;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.TypeRole;
import java.util.ArrayList;
import java.util.List;

/**
 * 640×360 list modal shared by “all vehicles” and “favorites”.
 *
 * <p>The list is a continuous pixel scroller (P6-8 batch 14): every card's live frame is derived
 * from one smoothed {@code scrollY}, the wheel and a draggable thumb move a clamped target, and a
 * viewport clip keeps partially visible cards from bleeding over the header or the search/filter
 * row. Cards are layout-positioned rather than drawn under a transformed container, so the 26.2
 * PIP preview of each card stays pixel-aligned with its own 100×100 frame and inherits the list
 * scissor through {@code GarageGameObjectRenderer}.</p>
 */
final class VehicleListModal {
    private static final float MODAL_W = 640f;
    private static final float MODAL_H = 360f;
    private static final int COLUMNS = 5;
    private static final float[] COLUMN_X = {27f, 148f, 268f, 389f, 509f};
    /** Viewport top keeps the modal header clear; the bottom stops above the search row at 314. */
    private static final float VIEWPORT_X = 0f;
    private static final float VIEWPORT_Y = 8f;
    private static final float VIEWPORT_W = 628f;
    private static final float VIEWPORT_H = 296f;
    /** First card top and row pitch, both relative to the viewport. */
    private static final float FIRST_ROW_Y = 6f;
    private static final float ROW_STRIDE = 132f;
    private static final float ROW_BOTTOM_PAD = 6f;
    private static final float SCROLLBAR_X = 634f;
    private static final float SCROLLBAR_W = 4f;
    private static final float SCROLLBAR_HIT_PAD = 4f;
    private static final float MIN_THUMB_H = 24f;
    private static final float WHEEL_STEP = 44f;

    private final VehicleGarageScreen screen;
    private final ComponentContext context;
    private final boolean favoritesOnly;
    private final ListContent content;
    private final OreModal modal;
    private final ListChrome chrome;
    private final ListViewport viewport;
    private OreTextField searchField;
    private OreSegmentedControl typeFilter;
    private OreLabel emptyLabel;
    private int lastFilter = -1;
    private String lastSearch = "";

    VehicleListModal(VehicleGarageScreen screen, ComponentContext context, boolean favoritesOnly) {
        this.screen = screen;
        this.context = context;
        this.favoritesOnly = favoritesOnly;
        this.content = new ListContent(context);
        this.viewport = new ListViewport(context);
        this.chrome = new ListChrome(context, content);
        content.bind(viewport);
        content.addChild(chrome);
        content.addChild(viewport);
        this.modal = new OreModal(context,
                new LiteralText(favoritesOnly
                        ? GarageTexts.tr("flymetothemcoo.gui.favorites.title", "收藏载具列表")
                        : GarageTexts.tr("flymetothemcoo.gui.list.title", "全部载具列表")),
                content, MODAL_W, MODAL_H);
        modal.setShowHeader(true);
        modal.setShowCloseButton(true);
        modal.setCloseOnBackdropClick(true);
        modal.setOnClose(screen::onListClosed);
        buildFilters();
        rebuildCards();
    }

    OreModal modal() {
        return modal;
    }

    void open() {
        content.resetScroll();
        modal.setOpen(true);
        screen.overlayManager().push(modal, OverlayManager.Layer.MODAL);
    }

    void close() {
        clearFocus();
        modal.setOpen(false);
        screen.overlayManager().remove(modal);
    }

    boolean isOpen() {
        return modal.isOpen();
    }

    /** Drops the lower-layer search caret while the stacked unlock modal is shown. */
    void clearFocus() {
        if (searchField != null) {
            searchField.setFocused(false);
        }
    }

    void update(GuiStatePayload state) {
        rebuildCards();
    }

    void poll() {
        if (searchField == null || typeFilter == null) {
            return;
        }
        String search = searchField.text();
        int filter = typeFilter.selected();
        if (!search.equals(lastSearch) || filter != lastFilter) {
            lastSearch = search;
            lastFilter = filter;
            // A new result set has no meaningful old offset: jump back to the first row.
            content.resetScroll();
            rebuildCards();
        }
    }

    private void buildFilters() {
        searchField = GarageContext.newTextField(context, InputValidation.SEARCH, 64);
        searchField.setText(lastSearch);
        searchField.setPlaceholder(new LiteralText(
                GarageTexts.tr("flymetothemcoo.gui.search_placeholder", "搜索载具...")));
        place(searchField, 14f, 314f, 430f, 20f);
        content.addChild(searchField);

        typeFilter = new OreSegmentedControl(context, Orientation.HORIZONTAL,
                List.of(new LiteralText(GarageTexts.tr("flymetothemcoo.gui.filter.all", "全部")),
                        new LiteralText(GarageTexts.tr("flymetothemcoo.gui.filter.air", "飞行载具")),
                        new LiteralText(GarageTexts.tr("flymetothemcoo.gui.filter.ground", "地面载具"))));
        typeFilter.select(0);
        place(typeFilter, 458f, 314f, 168f, 20f);
        content.addChild(typeFilter);
        lastFilter = 0;
    }

    private void rebuildCards() {
        viewport.clearCards();
        if (emptyLabel != null) {
            content.removeChild(emptyLabel);
            emptyLabel = null;
        }

        GuiStatePayload state = screen.state();
        List<DefView> defs = GarageViewLogic.filterDefs(state.defs(), lastSearch, lastFilter,
                def -> ClientPackLangOverlay.resolve(def.nameKey(), def.name()));
        if (favoritesOnly) {
            List<DefView> favorites = new ArrayList<>();
            for (DefView def : defs) {
                if (GarageViewLogic.isFavorite(state.favorites(), def.id())) {
                    favorites.add(def);
                }
            }
            defs = favorites;
        }
        for (int i = 0; i < defs.size(); i++) {
            DefView def = defs.get(i);
            InstView instance = GarageViewLogic.firstInstance(state.instances(), def.id());
            boolean locked = !def.unlocked();
            String name = ClientPackLangOverlay.resolve(def.nameKey(), def.name());
            VehicleCardWidget card = new VehicleCardWidget(context, def.id(), name, locked,
                    GuiItemHelper.modelId(def.id()), () -> onCard(def, instance));
            int column = i % COLUMNS;
            int row = i / COLUMNS;
            card.place(COLUMN_X[column], FIRST_ROW_Y + row * ROW_STRIDE);
            viewport.addCard(card);
        }
        content.setRows((defs.size() + COLUMNS - 1) / COLUMNS);
        if (defs.isEmpty()) {
            String emptyText = GarageTexts.tr("flymetothemcoo.gui.list.empty", "暂无匹配载具");
            float textWidth = context.textMeasurer()
                    .measure(new LiteralText(emptyText), TypeRole.BODY, 0f).width();
            float labelWidth = Math.max(1f, (float) Math.ceil(textWidth));
            emptyLabel = new OreLabel(context,
                    new LiteralText(emptyText),
                    TypeRole.BODY, LabelOverflow.ELLIPSIS, Math.max(1, Math.round(labelWidth)));
            place(emptyLabel, (MODAL_W - labelWidth) * 0.5f,
                    VIEWPORT_Y + (VIEWPORT_H - TypeRole.BODY.lineHeight()) * 0.5f, labelWidth,
                    TypeRole.BODY.lineHeight());
            content.addChild(emptyLabel);
        }
    }

    private void onCard(DefView def, InstView instance) {
        if (instance != null) {
            close();
            screen.showDefinition(def.id(), instance.instanceId());
            return;
        }
        screen.openUnlock(def);
    }

    private static void place(dev.hiore.components.OreWidget widget, float x, float y, float w,
                              float h) {
        widget.style().position(LayoutStyle.Position.ABSOLUTE)
                .left(x).top(y).width(w).height(h);
    }

    /**
     * Content root of the modal. Owns the single scroll state and the per-frame card layout. The
     * wheel is handled here because {@code ComponentTree} walks the parent chain: a wheel over a
     * card, a preview, the scrollbar or a blank spot always reaches this widget.
     */
    private static final class ListContent extends GarageWidget {
        private final ScrollPhysics physics = new ScrollPhysics();
        private ListViewport viewport;
        private float maxScrollY;
        private float appliedScrollY = Float.NaN;
        private boolean draggingThumb;

        private ListContent(ComponentContext context) {
            super(context);
        }

        private void bind(ListViewport viewport) {
            this.viewport = viewport;
        }

        private void setDraggingThumb(boolean dragging) {
            this.draggingThumb = dragging;
        }

        private void setRows(int rows) {
            maxScrollY = ListScrollMath.maxScroll(
                    rows, FIRST_ROW_Y, ROW_STRIDE, VehicleCardWidget.CARD_HEIGHT, ROW_BOTTOM_PAD,
                    VIEWPORT_H);
            if (maxScrollY <= 0f) {
                physics.stopAt(0f);
            } else {
                physics.clampBounds(maxScrollY);
            }
            applyLayout(true);
        }

        private void resetScroll() {
            physics.stopAt(0f);
            applyLayout(true);
        }

        private float maxScrollY() {
            return maxScrollY;
        }

        private float overscrollLimit() {
            return ScrollPhysics.defaultOverscrollLimit(VIEWPORT_H);
        }

        private float baseThumbHeight() {
            return ListScrollMath.thumbHeight(VIEWPORT_H, VIEWPORT_H, maxScrollY, MIN_THUMB_H);
        }

        private float thumbHeight() {
            float base = baseThumbHeight();
            float overscroll = physics.overscroll(maxScrollY);
            if (overscroll == 0f) {
                return base;
            }
            float limit = overscrollLimit();
            float stretch = Math.abs(overscroll);
            return Math.max(Math.min(base, MIN_THUMB_H * 0.5f),
                    base / (1f + stretch / Math.max(1f, limit * 0.75f)));
        }

        private float thumbTop() {
            float trackTop = bounds().y() + VIEWPORT_Y;
            float height = thumbHeight();
            float overscroll = physics.overscroll(maxScrollY);
            if (overscroll < 0f) {
                return trackTop;
            }
            if (overscroll > 0f) {
                return trackTop + VIEWPORT_H - height;
            }
            return ListScrollMath.thumbTop(trackTop, VIEWPORT_H, height,
                    ListScrollMath.clampScroll(physics.position(), maxScrollY), maxScrollY);
        }

        /** Direct thumb-drag mapping; the rendered offset follows the pointer without lag. */
        private void dragThumbTo(float thumbTop) {
            float height = baseThumbHeight();
            float next = ListScrollMath.scrollForThumbTop(
                    thumbTop, bounds().y() + VIEWPORT_Y, VIEWPORT_H, height, maxScrollY);
            physics.stopAt(ListScrollMath.clampScroll(next, maxScrollY));
            applyLayout(true);
        }

        @Override
        public boolean wheel(int delta) {
            if (delta == 0) {
                return false;
            }
            // A modal is exclusive, so consume the wheel even when non-scrollable so it never
            // leaks to any future parent scroller.
            if (maxScrollY <= 0f) {
                return true;
            }
            float step = -delta * WHEEL_STEP;
            if (context.theme().reducedMotion()) {
                physics.stopAt(ListScrollMath.clampScroll(physics.position() + step, maxScrollY));
                applyLayout(false);
                return true;
            }
            physics.impulse(step, maxScrollY, overscrollLimit());
            return true;
        }

        @Override
        public void update(float deltaSeconds) {
            if (!draggingThumb) {
                if (maxScrollY <= 0f || context.theme().reducedMotion()) {
                    if (physics.isActive(maxScrollY)) {
                        physics.stopAt(ListScrollMath.clampScroll(physics.position(), maxScrollY));
                    }
                } else if (physics.isActive(maxScrollY)) {
                    physics.advance(deltaSeconds, maxScrollY, overscrollLimit());
                }
            }
            applyLayout(false);
            super.update(deltaSeconds);
        }

        @Override
        public void syncFrames() {
            super.syncFrames();
            // A layout pass rewrites frames from the authored grid; reapply the live offset so the
            // first frame after a resize/viewport change already matches the scroll state.
            applyLayout(true);
        }

        /**
         * Writes each card's live frame from the continuous offset. Direct frame assignment is
         * deliberate: the tree only re-runs Taffy when dirty, and a wheel gesture must not pay a
         * full layout pass per frame. {@code syncFrames()} is called on each card so hit-testing
         * and rendering see the same coordinates.
         */
        private void applyLayout(boolean force) {
            float next = maxScrollY <= 0f ? 0f : physics.position();
            if (!force && Math.abs(next - appliedScrollY) <= 1.0E-4f) {
                return;
            }
            appliedScrollY = next;
            if (viewport == null) {
                return;
            }
            float originX = viewport.bounds().x();
            float originY = viewport.bounds().y();
            List<VehicleCardWidget> cards = viewport.cards();
            for (int i = 0; i < cards.size(); i++) {
                VehicleCardWidget card = cards.get(i);
                float x = originX + COLUMN_X[i % COLUMNS];
                float y = originY + FIRST_ROW_Y + (i / COLUMNS) * ROW_STRIDE - next;
                card.layoutNode().frame().set(x, y, VehicleCardWidget.CARD_WIDTH,
                        VehicleCardWidget.CARD_HEIGHT);
                card.syncFrames();
            }
        }
    }

    /** Card host with its own viewport clip; only intersecting cards are updated and rendered. */
    private static final class ListViewport extends GarageWidget {
        private final List<VehicleCardWidget> cards = new ArrayList<>();
        /** Non-null when the screen uses the FlyMe renderer, which can balance the native stack. */
        private final GarageGameObjectRenderer nativeScissors;

        private ListViewport(ComponentContext context) {
            super(context);
            this.nativeScissors = context.gameObjectRenderer()
                    instanceof GarageGameObjectRenderer renderer ? renderer : null;
            style().position(LayoutStyle.Position.ABSOLUTE)
                    .left(VIEWPORT_X).top(VIEWPORT_Y)
                    .width(VIEWPORT_W).height(VIEWPORT_H);
        }

        private void clearCards() {
            for (VehicleCardWidget card : cards) {
                removeChild(card);
            }
            cards.clear();
        }

        private void addCard(VehicleCardWidget card) {
            cards.add(card);
            addChild(card);
        }

        private List<VehicleCardWidget> cards() {
            return cards;
        }

        private boolean intersects(VehicleCardWidget card) {
            float x = bounds().x();
            float y = bounds().y();
            float right = bounds().right();
            float bottom = bounds().bottom();
            return card.bounds().right() > x && card.bounds().x() < right
                    && card.bounds().bottom() > y && card.bounds().y() < bottom;
        }

        @Override
        public void update(float deltaSeconds) {
            for (VehicleCardWidget card : cards) {
                if (intersects(card)) {
                    card.update(deltaSeconds);
                }
            }
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            renderCards(ctx, false);
        }

        @Override
        public void renderForeground(IRenderContext ctx) {
            renderCards(ctx, true);
        }

        /**
         * Clips the card pass with a balanced native scissor layer.
         *
         * <p>{@code ctx.pushClip/popClip} cannot be used inside a modal: HiOre's
         * {@code popClip()} re-enables the parent rectangle with {@code enableScissor} instead of
         * popping the nested layer, and 26.2's {@code enableScissor} intersects with the current
         * stack top. The list viewport therefore stayed latched for the rest of the frame and
         * clipped away the search field, its hint and the type filter below it. Pushing and
         * popping the native layer keeps the vanilla scissor stack balanced, so once this pass
         * ends the modal's content rectangle is active again.</p>
         */
        private void renderCards(IRenderContext ctx, boolean foreground) {
            if (isQuarantined()) {
                return;
            }
            boolean nativeScissor = nativeScissors != null
                    && nativeScissors.pushNativeScissor(bounds());
            if (!nativeScissor) {
                // Fallback for a foreign game-object renderer; still clips, but relies on HiOre.
                ctx.pushClip(bounds());
            }
            try {
                for (VehicleCardWidget card : cards) {
                    if (!intersects(card)) {
                        continue;
                    }
                    if (foreground) {
                        card.renderForeground(ctx);
                    } else {
                        card.renderBackground(ctx);
                    }
                }
            } finally {
                if (nativeScissor) {
                    nativeScissors.popNativeScissor();
                } else {
                    ctx.popClip();
                }
            }
        }
    }

    /**
     * Draggable scrollbar. Pressing the thumb starts a Captured drag (the component tree keeps
     * routing pointer moves even outside the track); pressing the empty track snaps the thumb to
     * that position and continues as a drag, exactly like a native scrollbar.
     */
    private static final class ListChrome extends GarageWidget {
        private final ListContent content;
        private boolean dragging;
        private float dragOffset;

        private ListChrome(ComponentContext context, ListContent content) {
            super(context);
            this.content = content;
            style().position(LayoutStyle.Position.ABSOLUTE)
                    .left(0f).top(0f).width(MODAL_W).height(MODAL_H - 20f);
        }

        @Override
        public boolean contains(float x, float y) {
            if (content.maxScrollY() <= 0f) {
                return false;
            }
            return x >= bounds().x() + SCROLLBAR_X - SCROLLBAR_HIT_PAD && x < bounds().right()
                    && y >= bounds().y() + VIEWPORT_Y
                    && y < bounds().y() + VIEWPORT_Y + VIEWPORT_H;
        }

        @Override
        public boolean pointerDown(float x, float y) {
            if (!contains(x, y)) {
                return false;
            }
            float thumbTop = content.thumbTop();
            float thumbHeight = content.thumbHeight();
            dragging = true;
            content.setDraggingThumb(true);
            if (y >= thumbTop && y < thumbTop + thumbHeight) {
                dragOffset = y - thumbTop;
            } else {
                dragOffset = content.baseThumbHeight() * 0.5f;
                content.dragThumbTo(y - dragOffset);
            }
            return true;
        }

        @Override
        public boolean pointerMove(float x, float y) {
            if (!dragging) {
                return false;
            }
            content.dragThumbTo(y - dragOffset);
            return true;
        }

        @Override
        public boolean pointerUp(float x, float y) {
            if (!dragging) {
                return false;
            }
            dragging = false;
            content.setDraggingThumb(false);
            return true;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            if (content.maxScrollY() <= 0f) {
                return;
            }
            float x = bounds().x() + SCROLLBAR_X;
            float trackTop = bounds().y() + VIEWPORT_Y;
            float thumbHeight = content.thumbHeight();
            rect(ctx, x, trackTop, SCROLLBAR_W, VIEWPORT_H, 0xFF141415);
            rect(ctx, x, content.thumbTop(), SCROLLBAR_W, thumbHeight,
                    dragging ? 0xFFE8E8E8 : 0xFFCCCCCC);
        }
    }
}