package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.config.ClientSettings;
import dev.flymetothemcoo.adapter262.client.gui.preview.BbModelPreviewHandle;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.PreviewExtents;
import dev.flymetothemcoo.adapter262.client.gui.vue.ShowroomCardAotScene;
import dev.flymetothemcoo.adapter262.client.net.ClientPackLangOverlay;
import dev.flymetothemcoo.core.VehicleToggle;
import dev.flymetothemcoo.core.gui.GarageViewLogic;
import dev.flymetothemcoo.core.net.VehicleViews.DefView;
import dev.flymetothemcoo.core.net.VehicleViews.InstView;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreBox;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreModelPreview;
import dev.hiore.components.OreToggle;
import dev.hiore.components.OreWidget;
import dev.hiore.components.TextAlign;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.geom.Insets;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.TypeRole;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.Identifier;

/**
 * Frameless open 3D Showroom tab ({@code 880×443} directly over the GPU-blurred world).
 *
 * <p>Clean unobstructed vehicle stage with enlarged zoom (no distracting concentric halos),
 * Obsidian Acrylic right telemetry card ({@code R=16}) and unified capsule dock below.</p>
 */
final class WarehouseTabBuilder {
    static final float PAGE_WIDTH = 880f;
    static final float PAGE_HEIGHT = 443f;
    static final float STAGE_X = 14f;
    static final float STAGE_Y = 4f;
    static final float STAGE_W = 594f;
    static final float STAGE_H = 372f;
    static final float CARD_X = 618f;
    static final float CARD_Y = 4f;
    static final float CARD_W = 248f;
    static final float CARD_H = 368f;
    static final float TOGGLE_ROW_HEIGHT = 26f;
    private static final float CONTENT_WIDTH = CARD_W - 16f;

    private final VehicleGarageScreen screen;
    private final ComponentContext context;
    private final OreBox page;
    private OreModelPreview preview;
    private GarageStatusPanel headerPanel;
    private SpecStrip specStrip;
    private MoonlightArcGauge hullGauge;
    private MoonlightArcGauge fuelGauge;
    private OreBox togglesBox;
    private ShowroomDock dock;
    private ShowroomCardAotScene aotScene;
    private VuePageBridge.Mounted cardMounted;
    private final List<ToggleBinding> toggleBindings = new ArrayList<>();
    private boolean hasAfterburner;
    private String previewModelId = "";

    WarehouseTabBuilder(VehicleGarageScreen screen, ComponentContext context) {
        this.screen = screen;
        this.context = context;
        this.page = new OreBox(context);
        page.style().position(LayoutStyle.Position.ABSOLUTE)
                .left(0f).top(52f).width(PAGE_WIDTH).height(PAGE_HEIGHT);
        build();
    }

    OreBox page() {
        return page;
    }

    private void build() {
        DefView def = screen.selectedDef();
        InstView instance = screen.selectedInstance();
        boolean favorite = def != null && GarageViewLogic.isFavorite(screen.favorites(), def.id());

        // 1) Clean unobstructed 3D stage (zero halos, zero bottom-left hint pill)
        preview = new OreModelPreview(context);
        preview.setChromeVisible(false);
        preview.setInteractive(true);
        preview.setAutoRotate(ClientSettings.get().previewAutoRotate());
        preview.setZoom(1f);
        preview.setView(PreviewExtents.YAW, PreviewExtents.PITCH);
        Identifier modelId = def == null ? null : GuiItemHelper.modelId(def.id());
        if (modelId != null) {
            previewModelId = modelId.toString();
            preview.setModel(BbModelPreviewHandle.showroom(modelId, preview.isAutoRotate()));
        }
        preview.setPlaceholderText(new LiteralText(
                GarageTexts.tr("flymetothemcoo.gui.warehouse.empty",
                        "点击底部「全部载具」解锁或制造载具")));
        GaragePlacement.place(preview, STAGE_X, STAGE_Y, STAGE_W, STAGE_H);
        page.addChild(screen.motion().layer(preview, GarageMotion.MIDDLE,
                STAGE_X + STAGE_W * 0.5f, STAGE_Y + STAGE_H * 0.5f));

        // 2) Right floating Obsidian Acrylic telemetry card (Vue 3 AOT + <slot>)
        headerPanel = new GarageStatusPanel(context);
        headerPanel.setState(def, instance, favorite);
        headerPanel.setOnToggleFavorite(() -> {
            DefView current = screen.selectedDef();
            if (current != null) {
                screen.toggleFavorite(current.id());
            }
        });

        specStrip = new SpecStrip(context);
        specStrip.setDef(def);

        hullGauge = new MoonlightArcGauge(context, MoonlightArcGauge.Kind.HULL,
                GarageTexts.tr("flymetothemcoo.gui.maintenance.hull_label", "耐久"));
        hullGauge.style().width(106f).minHeight(84f).flexGrow(1f);

        fuelGauge = new MoonlightArcGauge(context, MoonlightArcGauge.Kind.FUEL,
                GarageTexts.tr("flymetothemcoo.gui.maintenance.fuel_label", "燃料"));
        fuelGauge.style().width(106f).minHeight(84f).flexGrow(1f);

        togglesBox = new OreBox(context);
        buildToggles(def, instance);

        ShowroomCardAotScene.ShowroomCardHost host = () -> GarageTexts.tr(
                "flymetothemcoo.gui.showroom.toggles", "快捷设置");
        aotScene = new ShowroomCardAotScene(host)
                .slot("card-header", ctx -> headerPanel)
                .slot("spec-strip", ctx -> specStrip)
                .slot("hull-gauge", ctx -> hullGauge)
                .slot("fuel-gauge", ctx -> fuelGauge)
                .slot("toggles-list", ctx -> togglesBox);
        cardMounted = VuePageBridge.mount(aotScene.scene(context.theme()), context, CARD_W, CARD_H,
                new Insets(0f, 0f, 0f, 0f), 0f);
        GaragePlacement.place(cardMounted.root(), CARD_X, CARD_Y, CARD_W, CARD_H);
        page.addChild(screen.motion().layer(cardMounted.root(), GarageMotion.MIDDLE,
                CARD_X + CARD_W * 0.5f, CARD_Y + CARD_H * 0.5f));
        aotScene.sync(cardMounted.tree());

        // 3) Bottom centered unified capsule dock
        dock = new ShowroomDock(screen, context);
        page.addChild(screen.motion().layer(dock, GarageMotion.BOTTOM, PAGE_WIDTH * 0.5f,
                ShowroomDock.DOCK_Y + ShowroomDock.DOCK_H * 0.5f));

        refreshGaugesAndDock(def, instance);
    }

    private void buildToggles(DefView def, InstView instance) {
        for (OreWidget child : new ArrayList<>(togglesBox.children())) {
            togglesBox.removeChild(child);
        }
        toggleBindings.clear();
        List<GarageStatusPanel.ToggleRow> rows = GarageStatusPanel.buildRows(def);
        hasAfterburner = def != null && def.hasAfterburner();
        float rowHeight = TOGGLE_ROW_HEIGHT;
        togglesBox.style().width(216f).height(rows.size() * rowHeight).flexShrink(0f);
        for (int i = 0; i < rows.size(); i++) {
            GarageStatusPanel.ToggleRow row = rows.get(i);
            float y = i * rowHeight;
            ToggleLabel label = new ToggleLabel(context, row.label());
            GaragePlacement.place(label, 0f, y, 178f, rowHeight);
            togglesBox.addChild(label);

            OreToggle toggle = GarageMaterials.toggle(context, readToggle(instance, row.toggle()), on -> {
                InstView current = screen.selectedInstance();
                if (current != null) {
                    screen.sendToggle(current.instanceId(), row.toggle(), on);
                }
            });
            GaragePlacement.place(toggle, 188f, y + (rowHeight - 15f) * 0.5f, 28f, 15f);
            toggle.setEnabled(instance != null);
            togglesBox.addChild(toggle);
            toggleBindings.add(new ToggleBinding(toggle, row.toggle()));
        }
    }

    void update() {
        DefView def = screen.selectedDef();
        InstView instance = screen.selectedInstance();
        boolean favorite = def != null && GarageViewLogic.isFavorite(screen.favorites(), def.id());
        headerPanel.setState(def, instance, favorite);
        specStrip.setDef(def);
        if ((def != null && def.hasAfterburner()) != hasAfterburner) {
            buildToggles(def, instance);
        }
        for (ToggleBinding binding : toggleBindings) {
            GarageMaterials.syncToggle(binding.widget(), readToggle(instance, binding.toggle()));
            binding.widget().setEnabled(instance != null);
        }
        refreshGaugesAndDock(def, instance);
        Identifier modelId = def == null ? null : GuiItemHelper.modelId(def.id());
        if (modelId != null && (!modelId.toString().equals(previewModelId) || !preview.model().isReady())) {
            previewModelId = modelId.toString();
            preview.setModel(BbModelPreviewHandle.showroom(modelId, preview.isAutoRotate()));
        }
        aotScene.sync(cardMounted.tree());
    }

    private void refreshGaugesAndDock(DefView def, InstView instance) {
        float health = instance == null ? 0f : instance.health();
        float maxHealth = instance == null ? (def == null ? 100f : def.maxHealth())
                : instance.maxHealth();
        float fuel = instance == null ? 0f : instance.fuel();
        float maxFuel = instance == null ? (def == null ? 100f : def.fuelCapacity())
                : instance.maxFuel();
        hullGauge.setData(health, maxHealth,
                GarageTexts.tr("flymetothemcoo.gui.maintenance.hull_label", "耐久"));
        fuelGauge.setData(fuel, maxFuel,
                GarageTexts.tr("flymetothemcoo.gui.maintenance.fuel_label", "燃料"));
        dock.setState(
                instance != null && GarageViewLogic.canSummon(instance),
                instance != null && GarageViewLogic.canStore(instance),
                isTuningAvailable(def, instance),
                def != null && instance != null);
    }

    private static boolean readToggle(InstView instance, VehicleToggle toggle) {
        if (instance == null) {
            return false;
        }
        return switch (toggle) {
            case AFTERBURNER -> instance.toggles().afterburner();
            case FLIGHT_SIMULATOR -> false;
            case LOW_FUEL_ALERT -> instance.toggles().lowFuelAlert();
            case LOW_HEALTH_ALERT -> instance.toggles().lowHealthAlert();
        };
    }

    private static boolean isTuningAvailable(DefView def, InstView instance) {
        return def != null && instance != null
                && (def.tuningBounds().tunable() || def.tuningBounds().hasDrivetrain());
    }

    private record ToggleBinding(OreToggle widget, VehicleToggle toggle) {
    }

    /** Legacy maxSpeed comes from the aircraft engine. Ground packs publish their own stock speed. */
    static float showroomSpeed(DefView def) {
        float stock = def.stockValues().maxForwardSpeedMps();
        return "GROUND".equals(def.type()) && stock > 0f ? stock : def.maxSpeed();
    }

    static final class SpecStrip extends GarageWidget {
        private final OreLabel description;
        private DefView def;
        private String speed;
        private String altitude;
        private String durability;

        SpecStrip(ComponentContext context) {
            super(context);
            style().height(80f).flexShrink(0f);
            description = new OreLabel(context, new LiteralText(""), TypeRole.LABEL,
                    LabelOverflow.WRAP, (int) CONTENT_WIDTH, 2, TextAlign.START);
            description.setColorOverride(dev.hiore.theme.ColorRole.TEXT_SECONDARY);
            GaragePlacement.place(description, 0f, 2f, CONTENT_WIDTH, 2f * TypeRole.LABEL.lineHeight());
            addChild(description);
        }

        private void setDef(DefView def) {
            this.def = def;
            String desc = def == null ? "" : ClientPackLangOverlay.resolve(def.description());
            if (def != null) {
                if (desc == null || desc.isBlank()) {
                    desc = GarageTexts.tr("flymetothemcoo.gui.no_description", "暂无简介");
                }
                speed = Math.round(showroomSpeed(def)) + " m/s";
                altitude = def.maxAltitude() + " m";
                durability = Integer.toString(Math.round(def.maxHealth()));
            }
            description.setText(new LiteralText(desc));
        }

        @Override
        public boolean contains(float x, float y) {
            return false;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            if (def == null) {
                return;
            }
            float x = bounds().x();
            float y = bounds().y();
            float w = bounds().width();
            float chipY = y + 36f;
            float chipGap = 6f;
            float chipW = (w - chipGap * 2f) / 3f;
            float chipH = 42f;
            drawChip(ctx, x, chipY, chipW, chipH,
                    GarageTexts.tr("flymetothemcoo.gui.warehouse.max_speed", "最大速度"),
                    speed);
            drawChip(ctx, x + chipW + chipGap, chipY, chipW, chipH,
                    GarageTexts.tr("flymetothemcoo.gui.warehouse.max_altitude", "最大高度"),
                    altitude);
            drawChip(ctx, x + (chipW + chipGap) * 2f, chipY, chipW, chipH,
                    GarageTexts.tr("flymetothemcoo.gui.warehouse.health", "载具耐久"),
                    durability);
        }

        private void drawChip(IRenderContext ctx, float x, float y, float w, float h,
                              String title, String value) {
            roundedPanel(ctx, x, y, w, h, MoonlightTheme.RADIUS_MD,
                    MoonlightTheme.BG_SUNKEN, MoonlightTheme.BORDER_SUBTLE);
            textCentered(ctx, title, x + w * 0.5f, y + 8f, TypeRole.CAPTION,
                    MoonlightTheme.TEXT_MUTED);
            textCentered(ctx, value, x + w * 0.5f, y + 21f, TypeRole.BODY,
                    MoonlightTheme.TEXT_PRIMARY);
        }
    }

    private static final class ToggleLabel extends GarageWidget {
        private final String label;

        private ToggleLabel(ComponentContext context, String label) {
            super(context);
            this.label = label == null ? "" : label;
        }

        @Override
        public boolean contains(float x, float y) {
            return false;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            text(ctx, label, bounds().x(),
                    centeredTop(bounds().y(), bounds().height(), TypeRole.LABEL),
                    TypeRole.LABEL, MoonlightTheme.TEXT_SECONDARY);
        }
    }
}
