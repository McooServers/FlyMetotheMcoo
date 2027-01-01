package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.config.ClientSettings;
import dev.flymetothemcoo.adapter262.client.gui.preview.GarageGameObjectRenderer;
import dev.flymetothemcoo.adapter262.client.gui.vue.ShowroomCardAotScene;
import dev.flymetothemcoo.adapter262.client.net.ClientPackLangOverlay;
import dev.flymetothemcoo.core.VehicleToggle;
import dev.flymetothemcoo.core.gui.GarageViewLogic;
import dev.flymetothemcoo.core.net.VehicleViews.DefView;
import dev.flymetothemcoo.core.net.VehicleViews.InstView;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreBox;
import dev.hiore.components.OreModelPreview;
import dev.hiore.components.OreToggle;
import dev.hiore.components.OreWidget;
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
 * <p>Left/center hosts a borderless 3D preview stage with soft moonlight radial lighting. Right
 * floats a frosted-glass telemetry card powered by Vue 3 AOT ({@code ShowroomCard.vue}) with dual
 * {@link MoonlightArcGauge} dials and quick toggles. Bottom floats the centered
 * {@link ShowroomDock}.</p>
 */
final class WarehouseTabBuilder {
    static final float PAGE_WIDTH = 880f;
    static final float PAGE_HEIGHT = 443f;
    static final float STAGE_X = 12f;
    static final float STAGE_Y = 6f;
    static final float STAGE_W = 582f;
    static final float STAGE_H = 362f;
    static final float CARD_X = 604f;
    static final float CARD_Y = 4f;
    static final float CARD_W = 262f;
    static final float CARD_H = 364f;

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

        // 1) Open frameless 3D stage with subtle moonlight radial glow
        StageBackdrop stageBackdrop = new StageBackdrop(context);
        GaragePlacement.place(stageBackdrop, STAGE_X, STAGE_Y, STAGE_W, STAGE_H);
        page.addChild(stageBackdrop);

        preview = new OreModelPreview(context);
        preview.setChromeVisible(false);
        preview.setInteractive(true);
        preview.setAutoRotate(ClientSettings.get().previewAutoRotate());
        preview.setZoom(1.0f);
        preview.setView(-35f, 20f);
        Identifier modelId = def == null ? null : GuiItemHelper.modelId(def.id());
        if (modelId != null) {
            previewModelId = modelId.toString();
            preview.setModel(GarageGameObjectRenderer.handleFor(modelId));
        }
        preview.setPlaceholderText(new LiteralText(
                GarageTexts.tr("flymetothemcoo.gui.warehouse.empty",
                        "点击底部「全部载具」解锁或制造载具")));
        GaragePlacement.place(preview, STAGE_X, STAGE_Y, STAGE_W, STAGE_H - 18f);
        page.addChild(preview);

        // 2) Right floating frosted-glass telemetry card (Vue 3 AOT + <slot>)
        GlassCardBackdrop cardBg = new GlassCardBackdrop(context);
        GaragePlacement.place(cardBg, CARD_X, CARD_Y, CARD_W, CARD_H);
        page.addChild(cardBg);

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
        hullGauge.style().width(114f).height(84f).flexGrow(1f);

        fuelGauge = new MoonlightArcGauge(context, MoonlightArcGauge.Kind.FUEL,
                GarageTexts.tr("flymetothemcoo.gui.maintenance.fuel_label", "燃料"));
        fuelGauge.style().width(114f).height(84f).flexGrow(1f);

        togglesBox = new OreBox(context);
        buildToggles(def, instance);

        ShowroomCardAotScene.ShowroomCardHost host = () -> GarageTexts.tr(
                "flymetothemcoo.gui.showroom.toggles", "飞行与告警");
        aotScene = new ShowroomCardAotScene(host)
                .slot("card-header", ctx -> headerPanel)
                .slot("spec-strip", ctx -> specStrip)
                .slot("hull-gauge", ctx -> hullGauge)
                .slot("fuel-gauge", ctx -> fuelGauge)
                .slot("toggles-list", ctx -> togglesBox);
        cardMounted = VuePageBridge.mount(aotScene.scene(), context, CARD_W, CARD_H,
                new Insets(0f, 0f, 0f, 0f), 0f);
        GaragePlacement.place(cardMounted.root(), CARD_X, CARD_Y, CARD_W, CARD_H);
        page.addChild(cardMounted.root());
        aotScene.sync(cardMounted.tree());

        // 3) Bottom centered floating Action Dock
        dock = new ShowroomDock(screen, context);
        page.addChild(dock);

        refreshGaugesAndDock(def, instance);
    }

    private void buildToggles(DefView def, InstView instance) {
        for (OreWidget child : new ArrayList<>(togglesBox.children())) {
            togglesBox.removeChild(child);
        }
        toggleBindings.clear();
        List<GarageStatusPanel.ToggleRow> rows = GarageStatusPanel.buildRows(def);
        float rowHeight = 22f;
        togglesBox.style().width(220f).height(rows.size() * rowHeight).flexShrink(0f);
        for (int i = 0; i < rows.size(); i++) {
            GarageStatusPanel.ToggleRow row = rows.get(i);
            float y = i * rowHeight;
            ToggleLabel label = new ToggleLabel(context, row.label());
            GaragePlacement.place(label, 0f, y, 180f, rowHeight);
            togglesBox.addChild(label);

            OreToggle toggle = new OreToggle(context);
            GaragePlacement.place(toggle, 190f, y + 3.5f, 28f, 15f);
            toggle.setOn(readToggle(instance, row.toggle()));
            toggle.setEnabled(instance != null);
            toggle.setOnChanged(on -> {
                InstView current = screen.selectedInstance();
                if (current != null) {
                    screen.sendToggle(current.instanceId(), row.toggle(), on);
                }
            });
            togglesBox.addChild(toggle);
            toggleBindings.add(new ToggleBinding(toggle, row.toggle()));
        }
    }

    /** Incremental state refresh: keeps 3D preview rotation/drag and gauges smooth in place. */
    void update() {
        DefView def = screen.selectedDef();
        InstView instance = screen.selectedInstance();
        boolean favorite = def != null && GarageViewLogic.isFavorite(screen.favorites(), def.id());
        headerPanel.setState(def, instance, favorite);
        specStrip.setDef(def);
        for (ToggleBinding binding : toggleBindings) {
            binding.widget().setOn(readToggle(instance, binding.toggle()));
            binding.widget().setEnabled(instance != null);
        }
        refreshGaugesAndDock(def, instance);
        Identifier modelId = def == null ? null : GuiItemHelper.modelId(def.id());
        if (modelId != null && !modelId.toString().equals(previewModelId)) {
            previewModelId = modelId.toString();
            preview.setModel(GarageGameObjectRenderer.handleFor(modelId));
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

    private static final class StageBackdrop extends GarageWidget {
        private StageBackdrop(ComponentContext context) {
            super(context);
        }

        @Override
        public boolean contains(float x, float y) {
            return false;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            float cx = bounds().x() + bounds().width() * 0.5f;
            float cy = bounds().y() + bounds().height() * 0.46f;
            // Subtle layered moonlight radial spotlight directly on the blurred world.
            ctx.submitCircle(cx, cy, 185f, 0x0C38BDF8, 0, 0f);
            ctx.submitCircle(cx, cy, 128f, 0x117DD3FC, 0, 0f);
            ctx.submitCircle(cx, cy, 74f, 0x14FFFDF7, 0, 0f);
            // Soft ground shadow ring under the vehicle.
            ctx.submitSdfRect(rect(cx - 120f, bounds().bottom() - 78f, 240f, 18f),
                    0x22000000, 9f, 0f);
            // Subtle orbit hint pill bottom-left.
            String hint = GarageTexts.tr("flymetothemcoo.gui.showroom.orbit_hint",
                    "拖拽旋转 · 滚轮缩放");
            float hw = textWidth(hint, TypeRole.CAPTION) + 16f;
            float hx = bounds().x() + 6f;
            float hy = bounds().bottom() - 20f;
            ctx.submitSdfRect(rect(hx, hy, hw, 16f), 0x880F111A, 8f, 0f);
            ctx.submitSdfRect(rect(hx, hy, hw, 16f), 0x2ABBCFE5, 8f, 1f);
            textCentered(ctx, hint, hx + hw * 0.5f, hy + 4f, TypeRole.CAPTION,
                    MoonlightTheme.TEXT_MUTED);
        }
    }

    private static final class GlassCardBackdrop extends GarageWidget {
        private GlassCardBackdrop(ComponentContext context) {
            super(context);
        }

        @Override
        public boolean contains(float x, float y) {
            return false;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            ctx.submitSdfRect(rect(bounds().x(), bounds().y(), bounds().width(), bounds().height()),
                    MoonlightTheme.BG_GLASS, 14f, 0f);
            ctx.submitSdfRect(rect(bounds().x(), bounds().y(), bounds().width(), bounds().height()),
                    MoonlightTheme.BORDER_GLASS, 14f, 1f);
        }
    }

    private static final class SpecStrip extends GarageWidget {
        private DefView def;

        private SpecStrip(ComponentContext context) {
            super(context);
            style().height(68f).flexShrink(0f);
        }

        private void setDef(DefView def) {
            this.def = def;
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
            String desc = ClientPackLangOverlay.resolve(def.description());
            if (desc == null || desc.isBlank()) {
                desc = GarageTexts.tr("flymetothemcoo.gui.no_description", "暂无简介");
            }
            drawWrapped(ctx, desc, x, y, w, 2, MoonlightTheme.TEXT_SECONDARY);

            // 3 compact frosted spec chips
            float chipY = y + 32f;
            float chipGap = 6f;
            float chipW = (w - chipGap * 2f) / 3f;
            float chipH = 34f;
            drawChip(ctx, x, chipY, chipW, chipH,
                    GarageTexts.tr("flymetothemcoo.gui.warehouse.max_speed", "最大速度"),
                    Math.round(def.maxSpeed()) + " m/s", MoonlightTheme.ACCENT_CYAN_SOFT);
            drawChip(ctx, x + chipW + chipGap, chipY, chipW, chipH,
                    GarageTexts.tr("flymetothemcoo.gui.warehouse.max_altitude", "最大高度"),
                    def.maxAltitude() + " m", MoonlightTheme.TELEMETRY_VIOLET);
            drawChip(ctx, x + (chipW + chipGap) * 2f, chipY, chipW, chipH,
                    GarageTexts.tr("flymetothemcoo.gui.warehouse.health", "载具耐久"),
                    Integer.toString(Math.round(def.maxHealth())), MoonlightTheme.TELEMETRY_GREEN);
        }

        private void drawChip(IRenderContext ctx, float x, float y, float w, float h,
                              String title, String value, int valueColor) {
            ctx.submitSdfRect(rect(x, y, w, h), MoonlightTheme.BG_SUNKEN, 7f, 0f);
            ctx.submitSdfRect(rect(x, y, w, h), MoonlightTheme.BORDER_SUBTLE, 7f, 1f);
            textCentered(ctx, title, x + w * 0.5f, y + 5f, TypeRole.CAPTION,
                    MoonlightTheme.TEXT_MUTED);
            textCentered(ctx, value, x + w * 0.5f, y + 18f, TypeRole.LABEL, valueColor);
        }

        private void drawWrapped(IRenderContext ctx, String value, float x, float y,
                                 float maxWidth, int maxLines, int color) {
            String remaining = value == null ? "" : value.replace('\n', ' ');
            for (int line = 0; line < maxLines && !remaining.isEmpty(); line++) {
                int fit = 0;
                while (fit < remaining.length()
                        && textWidth(remaining.substring(0, fit + 1), TypeRole.CAPTION) <= maxWidth) {
                    fit++;
                }
                if (fit <= 0) {
                    break;
                }
                String part = remaining.substring(0, fit).strip();
                text(ctx, part, x, y + line * (TypeRole.CAPTION.lineHeight() + 2f),
                        TypeRole.CAPTION, color);
                remaining = remaining.substring(fit).strip();
            }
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
                    bounds().y() + (bounds().height() - TypeRole.CAPTION.lineHeight()) * 0.5f,
                    TypeRole.CAPTION, MoonlightTheme.TEXT_SECONDARY);
        }
    }
}
