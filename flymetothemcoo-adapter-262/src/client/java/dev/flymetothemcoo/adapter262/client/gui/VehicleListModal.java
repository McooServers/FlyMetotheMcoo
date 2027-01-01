package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.gui.vue.CatalogModalAotScene;
import dev.flymetothemcoo.adapter262.client.net.ClientPackLangOverlay;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.GuiStatePayload;
import dev.flymetothemcoo.core.gui.GarageViewLogic;
import dev.flymetothemcoo.core.gui.ListScrollMath;
import dev.flymetothemcoo.core.net.VehicleViews.DefView;
import dev.flymetothemcoo.core.net.VehicleViews.InstView;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.OreSegmentedControl;
import dev.hiore.components.InputValidation;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreModal;
import dev.hiore.components.OreTextField;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.OreScrollPane;
import dev.hiore.components.ScrollBarPolicy;
import dev.hiore.core.geom.Insets;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.TypeRole;
import java.util.ArrayList;
import java.util.List;

/**
 * Unified {@code 780×444} Moonlight Spotlight Vehicle Catalog powered by Vue 3 AOT
 * ({@code CatalogModal.vue}).
 *
 * <p>Combines All Vehicles and Favorites into one fluid 4-column card catalog with inline star
 * toggling, live Chinese-IME search, {@link OreScrollPane} momentum/rubber-band scrolling and
 * HiOre viewport clipping for pixel-aligned 3D PIP previews.</p>
 */
final class VehicleListModal {
    static final float MODAL_W = 780f;
    static final float MODAL_H = 444f;
    static final float CONTENT_H = MODAL_H - StudioModalFrame.HEADER_HEIGHT;
    private static final int COLUMNS = 4;
    private static final float[] COLUMN_X = {12f, 196f, 380f, 564f};
    private static final float VIEWPORT_W = 756f;
    private static final float VIEWPORT_H = 352f;
    private static final float FIRST_ROW_Y = 4f;
    private static final float ROW_STRIDE = 158f;
    private static final float ROW_BOTTOM_PAD = 8f;
    private static final int FILTER_FAVORITES = 3;

    private final VehicleGarageScreen screen;
    private final ComponentContext context;
    private final OreModal modal;
    private final CatalogModalAotScene aotScene;
    private final VuePageBridge.Mounted mounted;
    private final CardGrid grid;
    private final OreScrollPane scroll;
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

        this.searchField = new OreTextField(context, InputValidation.SEARCH, 64);
        this.searchField.setText(lastSearch);
        this.searchField.setLeadingIcon(GarageIcons.SEARCH);
        this.searchField.setPlaceholder(new LiteralText(
                GarageTexts.tr("flymetothemcoo.gui.search_placeholder", "搜索载具...")));
        this.searchField.style().width(328f).height(26f).flexShrink(0f);

        this.typeFilter = GarageMaterials.segments(context,
                List.of(GarageTexts.tr("flymetothemcoo.gui.filter.all", "全部"),
                        GarageTexts.tr("flymetothemcoo.gui.filter.air", "飞行"),
                        GarageTexts.tr("flymetothemcoo.gui.filter.ground", "地面"),
                        GarageTexts.tr("flymetothemcoo.gui.catalog.only_favorites", "收藏")),
                lastFilter);
        this.typeFilter.style().width(300f).height(26f).flexShrink(0f);

        grid = new CardGrid(context);
        scroll = grid.pane;

        CatalogModalAotScene.CatalogHost host = () -> GarageTexts.tr(
                "flymetothemcoo.gui.catalog.count", "共 %s 辆")
                .replace("%s", Integer.toString(matchedCount));
        this.aotScene = new CatalogModalAotScene(host)
                .slot("search-slot", ctx -> searchField)
                .slot("filter-slot", ctx -> typeFilter)
                .slot("cards-viewport", ctx -> scroll);
        this.mounted = VuePageBridge.mount(aotScene.scene(), context, MODAL_W, CONTENT_H,
                new Insets(0f, 0f, 0f, 0f), 0f);
        String title = favoritesOnly
                ? GarageTexts.tr("flymetothemcoo.gui.favorites.title", "收藏载具列表")
                : GarageTexts.tr("flymetothemcoo.gui.list.title", "全部载具列表");
        StudioModalFrame frame = new StudioModalFrame(context, title, mounted.root(),
                MODAL_W, MODAL_H, this::close);
        this.modal = new OreModal(context, new LiteralText(title), frame, MODAL_W, MODAL_H);
        modal.setShowHeader(false);
        modal.setCloseOnBackdropClick(true);
        modal.setOnClose(screen::onListClosed);
        rebuildCards();
    }

    OreModal modal() {
        return modal;
    }

    void open() {
        scroll.scrollTo(0f);
        screen.openModal(modal);
    }

    void close() {
        clearFocus();
        screen.closeModal(modal);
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
            scroll.scrollTo(0f);
            rebuildCards();
        }
    }

    private void rebuildCards() {
        grid.clearCards();
        if (emptyLabel != null) {
            grid.removeChild(emptyLabel);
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
            grid.addCard(card);
        }
        grid.setRows((defs.size() + COLUMNS - 1) / COLUMNS);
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
            grid.addChild(emptyLabel);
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

    /** Cards have fixed content-space frames. HiOre translates hit tests, text, panels and PIP together. */
    static final class CardGrid extends GarageWidget {
        private final List<VehicleCardWidget> cards = new ArrayList<>();
        final OreScrollPane pane;
        private int rows;

        CardGrid(ComponentContext context) {
            super(context);
            style().width(VIEWPORT_W).flexShrink(0f);
            pane = new OreScrollPane(context, this, ScrollBarPolicy.AUTO)
                    .setBackgroundVisible(false).setSmoothCompositing(true);
            pane.style().width(VIEWPORT_W).height(VIEWPORT_H).flexGrow(1f);
        }

        void clearCards() {
            for (VehicleCardWidget card : cards) removeChild(card);
            cards.clear();
        }

        void addCard(VehicleCardWidget card) {
            cards.add(card);
            addChild(card);
        }

        void setRows(int rows) {
            this.rows = rows;
            float height = Math.max(VIEWPORT_H, ListScrollMath.contentHeight(rows, FIRST_ROW_Y,
                    ROW_STRIDE, VehicleCardWidget.CARD_HEIGHT, ROW_BOTTOM_PAD));
            style().height(height).minHeight(height);
            markDirty();
        }

        private int first() {
            return COLUMNS * ListScrollMath.firstVisibleRow(pane.scrollY(), FIRST_ROW_Y, ROW_STRIDE,
                    VehicleCardWidget.CARD_HEIGHT, rows);
        }

        private int end() {
            int last = ListScrollMath.lastVisibleRow(pane.scrollY(), FIRST_ROW_Y, ROW_STRIDE,
                    pane.bounds().height(), rows);
            return Math.min(cards.size(), (last + 1) * COLUMNS);
        }

        @Override
        public void update(float seconds) {
            for (int i = first(), n = end(); i < n; i++) cards.get(i).update(seconds);
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            if (cards.isEmpty()) super.renderBackground(ctx);
            for (int i = first(), n = end(); i < n; i++) cards.get(i).renderBackground(ctx);
        }

        @Override
        public void renderForeground(IRenderContext ctx) {
            if (cards.isEmpty()) super.renderForeground(ctx);
            for (int i = first(), n = end(); i < n; i++) cards.get(i).renderForeground(ctx);
        }
    }
}
