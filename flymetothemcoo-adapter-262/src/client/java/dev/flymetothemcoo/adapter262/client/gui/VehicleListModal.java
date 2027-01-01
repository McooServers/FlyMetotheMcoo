package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.gui.preview.GarageGameObjectRenderer;
import dev.flymetothemcoo.adapter262.client.gui.vue.CatalogModalAotScene;
import dev.flymetothemcoo.adapter262.client.net.ClientPackLangOverlay;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.GuiStatePayload;
import dev.flymetothemcoo.core.gui.GarageViewLogic;
import dev.flymetothemcoo.core.gui.ListScrollMath;
import dev.flymetothemcoo.core.net.VehicleViews.DefView;
import dev.flymetothemcoo.core.net.VehicleViews.InstView;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.InputValidation;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreModal;
import dev.hiore.components.OreSegmentedControl;
import dev.hiore.components.OreTextField;
import dev.hiore.components.Orientation;
import dev.hiore.components.OverlayManager;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.anim.ScrollPhysics;
import dev.hiore.core.geom.Insets;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.TypeRole;
import java.util.ArrayList;
import java.util.List;

/**
 * Unified {@code 780×430} Moonlight Spotlight Vehicle Catalog powered by Vue 3 AOT
 * ({@code CatalogModal.vue}).
 *
 * <p>Combines All Vehicles and Favorites into one fluid 4-column card catalog with inline star
 * toggling, live Chinese-IME search, {@link ScrollPhysics} momentum/rubber-band scrolling and
 * balanced native scissor clipping for pixel-aligned 3D PIP previews.</p>
 */
final class VehicleListModal {
    static final float MODAL_W = 780f;
    static final float MODAL_H = 430f;
    static final float CONTENT_H = MODAL_H - 20f;
    private static final int COLUMNS = 4;
    private static final float[] COLUMN_X = {12f, 196f, 380f, 564f};
    private static final float VIEWPORT_W = 756f;
    private static final float VIEWPORT_H = 352f;
    private static final float FIRST_ROW_Y = 4f;
    private static final float ROW_STRIDE = 158f;
    private static final float ROW_BOTTOM_PAD = 8f;
    private static final float SCROLLBAR_X = 748f;
    private static final float SCROLLBAR_W = 4f;
    private static final float SCROLLBAR_HIT_PAD = 4f;
    private static final float MIN_THUMB_H = 26f;
    private static final float WHEEL_STEP = 48f;
    private static final int FILTER_FAVORITES = 3;

    private final VehicleGarageScreen screen;
    private final ComponentContext context;
    private final OreModal modal;
    private final CatalogModalAotScene aotScene;
    private final VuePageBridge.Mounted mounted;
    private final ListContent listContent;
    private final ListViewport viewport;
    private final ScrollbarChrome scrollbar;
    private final OreTextField searchField;
    private final OreSegmentedControl typeFilter;
    private OreLabel emptyLabel;
    private int lastFilter;
    private String lastSearch = "";
    private int matchedCount;

    VehicleListModal(VehicleGarageScreen screen, ComponentContext context, boolean favoritesOnly) {
        this.screen = screen;
        this.context = context;
        this.lastFilter = favoritesOnly ? FILTER_FAVORITES : 0;

        this.searchField = GarageContext.newTextField(context, InputValidation.SEARCH, 64);
        this.searchField.setText(lastSearch);
        this.searchField.setPlaceholder(new LiteralText(
                GarageTexts.tr("flymetothemcoo.gui.search_placeholder", "搜索载具...")));
        this.searchField.style().width(336f).height(20f).flexShrink(0f);

        this.typeFilter = new OreSegmentedControl(context, Orientation.HORIZONTAL,
                List.of(new LiteralText(GarageTexts.tr("flymetothemcoo.gui.filter.all", "全部")),
                        new LiteralText(GarageTexts.tr("flymetothemcoo.gui.filter.air", "飞行")),
                        new LiteralText(GarageTexts.tr("flymetothemcoo.gui.filter.ground", "地面")),
                        new LiteralText(GarageTexts.tr("flymetothemcoo.gui.catalog.only_favorites", "收藏"))));
        this.typeFilter.select(lastFilter);
        this.typeFilter.style().width(292f).height(20f).flexShrink(0f);

        this.listContent = new ListContent(context);
        this.viewport = new ListViewport(context);
        this.scrollbar = new ScrollbarChrome(context, listContent);
        this.listContent.style().width(VIEWPORT_W).height(VIEWPORT_H).flexGrow(1f);
        this.listContent.bind(viewport);
        this.listContent.addChild(viewport);
        this.listContent.addChild(scrollbar);

        CatalogModalAotScene.CatalogHost host = () -> GarageTexts.tr(
                "flymetothemcoo.gui.catalog.count", "共 %s 辆")
                .replace("%s", Integer.toString(matchedCount));
        this.aotScene = new CatalogModalAotScene(host)
                .slot("search-slot", ctx -> searchField)
                .slot("filter-slot", ctx -> typeFilter)
                .slot("cards-viewport", ctx -> listContent);
        this.mounted = VuePageBridge.mount(aotScene.scene(), context, MODAL_W, CONTENT_H,
                new Insets(0f, 0f, 0f, 0f), 0f);
        this.modal = new OreModal(context,
                new LiteralText(favoritesOnly
                        ? GarageTexts.tr("flymetothemcoo.gui.favorites.title", "收藏载具列表")
                        : GarageTexts.tr("flymetothemcoo.gui.list.title", "全部载具列表")),
                mounted.root(), MODAL_W, MODAL_H);
        modal.setShowHeader(true);
        modal.setShowCloseButton(true);
        modal.setCloseOnBackdropClick(true);
        modal.setOnClose(screen::onListClosed);
        rebuildCards();
    }

    OreModal modal() {
        return modal;
    }

    void open() {
        listContent.resetScroll();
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

    void clearFocus() {
        searchField.setFocused(false);
    }

    void update(GuiStatePayload state) {
        rebuildCards();
    }

    void poll() {
        String search = searchField.text();
        int filter = typeFilter.selected();
        if (!search.equals(lastSearch) || filter != lastFilter) {
            lastSearch = search;
            lastFilter = filter;
            listContent.resetScroll();
            rebuildCards();
        }
    }

    private void rebuildCards() {
        viewport.clearCards();
        if (emptyLabel != null) {
            listContent.removeChild(emptyLabel);
            emptyLabel = null;
        }

        GuiStatePayload state = screen.state();
        int typeMode = lastFilter == FILTER_FAVORITES ? GarageViewLogic.FILTER_ALL : lastFilter;
        List<DefView> defs = GarageViewLogic.filterDefs(state.defs(), lastSearch, typeMode,
                def -> ClientPackLangOverlay.resolve(def.nameKey(), def.name()));
        if (lastFilter == FILTER_FAVORITES) {
            List<DefView> favorites = new ArrayList<>();
            for (DefView def : defs) {
                if (GarageViewLogic.isFavorite(state.favorites(), def.id())) {
                    favorites.add(def);
                }
            }
            defs = favorites;
        }
        matchedCount = defs.size();
        for (int i = 0; i < defs.size(); i++) {
            DefView def = defs.get(i);
            InstView instance = GarageViewLogic.firstInstance(state.instances(), def.id());
            boolean locked = !def.unlocked();
            boolean owned = instance != null;
            boolean active = instance != null && ("ACTIVE".equals(instance.state())
                    || "ACTIVE_DISABLED".equals(instance.state()));
            boolean favorite = GarageViewLogic.isFavorite(state.favorites(), def.id());
            String name = ClientPackLangOverlay.resolve(def.nameKey(), def.name());
            VehicleCardWidget card = new VehicleCardWidget(context, def.id(), name, def.type(),
                    locked, owned, active, favorite, GuiItemHelper.modelId(def.id()),
                    () -> onCard(def, instance),
                    () -> screen.toggleFavorite(def.id()));
            card.place(COLUMN_X[i % COLUMNS], FIRST_ROW_Y + (i / COLUMNS) * ROW_STRIDE);
            viewport.addCard(card);
        }
        listContent.setRows((defs.size() + COLUMNS - 1) / COLUMNS);
        if (defs.isEmpty()) {
            String emptyText = GarageTexts.tr("flymetothemcoo.gui.list.empty", "暂无匹配载具");
            float tw = context.textMeasurer()
                    .measure(new LiteralText(emptyText), TypeRole.BODY, 0f).width();
            float lw = Math.max(1f, (float) Math.ceil(tw));
            emptyLabel = new OreLabel(context, new LiteralText(emptyText), TypeRole.BODY,
                    LabelOverflow.ELLIPSIS, Math.max(1, Math.round(lw)));
            emptyLabel.style().position(LayoutStyle.Position.ABSOLUTE)
                    .left((VIEWPORT_W - lw) * 0.5f)
                    .top((VIEWPORT_H - TypeRole.BODY.lineHeight()) * 0.5f)
                    .width(lw).height(TypeRole.BODY.lineHeight());
            listContent.addChild(emptyLabel);
        }
        aotScene.sync(mounted.tree());
    }

    private void onCard(DefView def, InstView instance) {
        if (instance != null) {
            close();
            screen.showDefinition(def.id(), instance.instanceId());
            return;
        }
        screen.openUnlock(def);
    }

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

        private float viewportHeight() {
            return bounds().height() > 1f ? bounds().height() : VIEWPORT_H;
        }

        private void setRows(int rows) {
            maxScrollY = ListScrollMath.maxScroll(
                    rows, FIRST_ROW_Y, ROW_STRIDE, VehicleCardWidget.CARD_HEIGHT, ROW_BOTTOM_PAD,
                    viewportHeight());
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
            return ScrollPhysics.defaultOverscrollLimit(viewportHeight());
        }

        private float baseThumbHeight() {
            float vh = viewportHeight();
            return ListScrollMath.thumbHeight(vh, vh, maxScrollY, MIN_THUMB_H);
        }

        private float thumbHeight() {
            float base = baseThumbHeight();
            float overscroll = physics.overscroll(maxScrollY);
            if (overscroll == 0f) {
                return base;
            }
            float limit = overscrollLimit();
            return Math.max(Math.min(base, MIN_THUMB_H * 0.5f),
                    base / (1f + Math.abs(overscroll) / Math.max(1f, limit * 0.75f)));
        }

        private float thumbTop() {
            float trackTop = bounds().y();
            float vh = viewportHeight();
            float height = thumbHeight();
            float overscroll = physics.overscroll(maxScrollY);
            if (overscroll < 0f) {
                return trackTop;
            }
            if (overscroll > 0f) {
                return trackTop + vh - height;
            }
            return ListScrollMath.thumbTop(trackTop, vh, height,
                    ListScrollMath.clampScroll(physics.position(), maxScrollY), maxScrollY);
        }

        private void dragThumbTo(float thumbTop) {
            float next = ListScrollMath.scrollForThumbTop(
                    thumbTop, bounds().y(), viewportHeight(), baseThumbHeight(), maxScrollY);
            physics.stopAt(ListScrollMath.clampScroll(next, maxScrollY));
            applyLayout(true);
        }

        @Override
        public boolean wheel(int delta) {
            if (delta == 0) {
                return false;
            }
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
            applyLayout(true);
        }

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

    private static final class ListViewport extends GarageWidget {
        private final List<VehicleCardWidget> cards = new ArrayList<>();
        private final GarageGameObjectRenderer nativeScissors;

        private ListViewport(ComponentContext context) {
            super(context);
            this.nativeScissors = context.gameObjectRenderer()
                    instanceof GarageGameObjectRenderer renderer ? renderer : null;
            style().position(LayoutStyle.Position.ABSOLUTE)
                    .left(0f).top(0f).width(VIEWPORT_W).height(VIEWPORT_H);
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
            return card.bounds().right() > bounds().x()
                    && card.bounds().x() < bounds().right()
                    && card.bounds().bottom() > bounds().y()
                    && card.bounds().y() < bounds().bottom();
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

        private void renderCards(IRenderContext ctx, boolean foreground) {
            if (isQuarantined()) {
                return;
            }
            boolean nativeScissor = nativeScissors != null
                    && nativeScissors.pushNativeScissor(bounds());
            if (!nativeScissor) {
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

    private static final class ScrollbarChrome extends GarageWidget {
        private final ListContent content;
        private boolean dragging;
        private float dragOffset;

        private ScrollbarChrome(ComponentContext context, ListContent content) {
            super(context);
            this.content = content;
            style().position(LayoutStyle.Position.ABSOLUTE)
                    .left(0f).top(0f).width(VIEWPORT_W).height(VIEWPORT_H);
        }

        @Override
        public boolean contains(float x, float y) {
            if (content.maxScrollY() <= 0f) {
                return false;
            }
            return x >= bounds().x() + SCROLLBAR_X - SCROLLBAR_HIT_PAD && x < bounds().right()
                    && y >= bounds().y() && y < bounds().bottom();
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
            ctx.submitSdfRect(rect(x, bounds().y(), SCROLLBAR_W, content.viewportHeight()),
                    0x28000000, 2f, 0f);
            ctx.submitSdfRect(rect(x, content.thumbTop(), SCROLLBAR_W, content.thumbHeight()),
                    dragging ? MoonlightTheme.ACCENT_CYAN : 0x8094A3B8, 2f, 0f);
        }
    }
}
