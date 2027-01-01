package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.gui.vue.StatsModalAotScene;
import dev.flymetothemcoo.adapter262.client.net.ClientPackLangOverlay;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.GuiStatePayload;
import dev.flymetothemcoo.core.gui.GarageViewLogic;
import dev.flymetothemcoo.core.net.VehicleViews.DefView;
import dev.flymetothemcoo.core.net.VehicleViews.InstView;
import dev.flymetothemcoo.core.net.VehicleViews.StatsView;
import dev.flymetothemcoo.core.physics.TuningTelemetrySimulator;
import dev.flymetothemcoo.core.physics.TuningTelemetrySnapshot;
import dev.flymetothemcoo.core.physics.TuningTelemetrySnapshot.Metrics;
import dev.flymetothemcoo.core.physics.VehicleTuning;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreModal;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.geom.Insets;
import dev.hiore.theme.TypeRole;
import java.util.Locale;

/**
 * 480×248 per-instance telemetry &amp; statistics modal powered by HiOre 2.0 Vue 3 AOT
 * ({@code StatsModal.vue}).
 *
 * <p>Combines a Vue-laid-out 2×3 rounded KPI metric grid on the left with a 5-axis anti-aliased
 * stock-vs-tuned capability radar chart slot on the right.</p>
 */
final class VehicleStatsModal {
    static final float WIDTH = 480f;
    static final float HEIGHT = 260f;
    static final float CONTENT_HEIGHT = HEIGHT - StudioModalFrame.HEADER_HEIGHT;
    private static final float RADAR_W = 204f;
    private static final float RADAR_H = 180f;

    private final VehicleGarageScreen screen;
    private final OreModal modal;
    private final StatsModalAotScene aotScene;
    private final VuePageBridge.Mounted mounted;
    private final TypeBadge typeBadge;
    private final RadarPanel radarPanel;
    private final String instanceId;
    private String defId;
    private DefView def;
    private InstView instance;
    private String vehicleName = "";
    private final String[] kpiTitles = new String[6];
    private final String[] kpiValues = new String[6];

    VehicleStatsModal(VehicleGarageScreen screen, ComponentContext context, DefView def,
                      InstView instance) {
        this.screen = screen;
        this.def = def;
        this.instance = instance;
        this.defId = def == null ? "" : def.id();
        this.instanceId = instance == null ? "" : instance.instanceId();
        this.typeBadge = new TypeBadge(context);
        this.radarPanel = new RadarPanel(context);
        refreshSnapshot();

        StatsModalAotScene.StatsHost host = new StatsModalAotScene.StatsHost() {
            @Override
            public String vehicleName() {
                return vehicleName;
            }

            @Override
            public String kpi1Title() {
                return kpiTitles[0];
            }

            @Override
            public String kpi1Value() {
                return kpiValues[0];
            }

            @Override
            public String kpi2Title() {
                return kpiTitles[1];
            }

            @Override
            public String kpi2Value() {
                return kpiValues[1];
            }

            @Override
            public String kpi3Title() {
                return kpiTitles[2];
            }

            @Override
            public String kpi3Value() {
                return kpiValues[2];
            }

            @Override
            public String kpi4Title() {
                return kpiTitles[3];
            }

            @Override
            public String kpi4Value() {
                return kpiValues[3];
            }

            @Override
            public String kpi5Title() {
                return kpiTitles[4];
            }

            @Override
            public String kpi5Value() {
                return kpiValues[4];
            }

            @Override
            public String kpi6Title() {
                return kpiTitles[5];
            }

            @Override
            public String kpi6Value() {
                return kpiValues[5];
            }
        };

        this.aotScene = new StatsModalAotScene(host)
                .slot("type-badge", ctx -> typeBadge)
                .slot("radar-panel", ctx -> radarPanel);
        this.mounted = VuePageBridge.mount(aotScene.scene(), context, WIDTH, CONTENT_HEIGHT,
                new Insets(0f, 0f, 0f, 0f), 0f);
        this.aotScene.sync(mounted.tree());
        String title = GarageTexts.tr("flymetothemcoo.gui.stats.title", "载具统计");
        StudioModalFrame frame = new StudioModalFrame(context, title, mounted.root(),
                WIDTH, HEIGHT, this::close);
        this.modal = new OreModal(context, new LiteralText(title), frame, WIDTH, HEIGHT);
        modal.setShowHeader(false);
        modal.setCloseOnBackdropClick(true);
        modal.setOnClose(screen::onModalClosed);
    }

    OreModal modal() {
        return modal;
    }

    void open() {
        screen.openModal(modal);
    }

    void close() {
        screen.closeModal(modal);
    }

    void update(GuiStatePayload state) {
        refreshDef(state);
        if (def == null) {
            instance = null;
        } else if (instanceId.isBlank()) {
            instance = null;
        } else {
            InstView next = GarageViewLogic.findInstance(state.instances(), instanceId);
            if (next == null) {
                // Keep the modal open with zeroed stats instead of snapping it shut on a refresh.
                instance = null;
            } else {
                instance = next;
                def = GarageViewLogic.findDef(state.defs(), next.defId());
                if (def == null) {
                    refreshDef(state);
                }
            }
        }
        refreshSnapshot();
        aotScene.sync(mounted.tree());
    }

    private void refreshDef(GuiStatePayload state) {
        if (def == null && !defId.isBlank()) {
            def = GarageViewLogic.findDef(state.defs(), defId);
        }
    }

    private void refreshSnapshot() {
        vehicleName = def == null
                ? GarageTexts.tr("flymetothemcoo.gui.stats.no_vehicle", "暂无载具")
                : ClientPackLangOverlay.resolve(def.nameKey(), def.name());
        StatsView stats = instance == null
                ? new StatsView(0.0, 0.0, 0L, 0, 0, 0) : instance.stats();
        kpiTitles[0] = GarageTexts.tr("flymetothemcoo.gui.stats.distance", "累计行驶里程");
        kpiValues[0] = String.format(Locale.ROOT, "%.1f ", stats.distanceTraveled())
                + GarageTexts.tr("flymetothemcoo.gui.stats.blocks", "格");
        kpiTitles[1] = GarageTexts.tr("flymetothemcoo.gui.stats.fuel", "累计消耗燃料");
        kpiValues[1] = String.format(Locale.ROOT, "%.1f ", stats.fuelConsumed())
                + GarageTexts.tr("flymetothemcoo.gui.stats.points", "点");
        kpiTitles[2] = GarageTexts.tr("flymetothemcoo.gui.stats.repair_materials", "累计维修材料");
        kpiValues[2] = stats.repairMaterialsUsed() + " "
                + GarageTexts.tr("flymetothemcoo.gui.stats.items", "件");
        kpiTitles[3] = GarageTexts.tr("flymetothemcoo.gui.stats.refuels", "加注次数");
        kpiValues[3] = stats.refuelCount() + " "
                + GarageTexts.tr("flymetothemcoo.gui.stats.times", "次");
        kpiTitles[4] = GarageTexts.tr("flymetothemcoo.gui.stats.summons", "召唤次数");
        kpiValues[4] = stats.summonCount() + " "
                + GarageTexts.tr("flymetothemcoo.gui.stats.times", "次");
        kpiTitles[5] = GarageTexts.tr("flymetothemcoo.gui.stats.repairs", "维修次数");
        kpiValues[5] = stats.repairCount() + " "
                + GarageTexts.tr("flymetothemcoo.gui.stats.times", "次");
        typeBadge.setDef(def);
        radarPanel.setData(def, instance);
    }

    /**
     * Normalized 5-axis stock vs. tuned comparative profile for the stats radar chart.
     *
     * <p>Stock baseline sits on {@link #STOCK_RING} ({@code 0.62}) across all five axes so any
     * tuning increase visibly bulges outside the dashed silver pentagon and any trade-off indents
     * inside it.</p>
     */
    static final float STOCK_RING = 0.62f;

    record RadarProfile(String[] labels, float[] stockNorm, float[] tunedNorm,
                        String[] stockReadouts, String[] tunedReadouts, boolean modified) {
    }

    /** Pure capability projection shared by the radar view and headless unit tests. */
    static RadarProfile computeRadarProfile(DefView def, TuningTelemetrySnapshot telemetry) {
        float[] stockRing = {STOCK_RING, STOCK_RING, STOCK_RING, STOCK_RING, STOCK_RING};
        if (def == null || telemetry == null) {
            return new RadarProfile(
                    new String[]{"极速", "机动", "效能", "响应", "操控"},
                    stockRing,
                    stockRing.clone(),
                    new String[]{"--", "--", "--", "--", "--"},
                    new String[]{"--", "--", "--", "--", "--"},
                    false);
        }
        Metrics s = telemetry.stockMetrics();
        Metrics t = telemetry.tunedMetrics();

        if (telemetry.ground()) {
            String[] labels = {
                    GarageTexts.tr("flymetothemcoo.gui.stats.radar.speed", "极速"),
                    GarageTexts.tr("flymetothemcoo.gui.stats.radar.accel", "加速"),
                    GarageTexts.tr("flymetothemcoo.gui.stats.radar.corner", "过弯"),
                    GarageTexts.tr("flymetothemcoo.gui.stats.radar.brake", "制动"),
                    GarageTexts.tr("flymetothemcoo.gui.stats.radar.handling", "操控")
            };
            float[] tuned = {
                    relativeNorm(s.topSpeedMps(), t.topSpeedMps(), true),
                    (s.zeroTo100Seconds() >= 29.9f || t.zeroTo100Seconds() >= 29.9f)
                            ? STOCK_RING : relativeNorm(s.zeroTo100Seconds(), t.zeroTo100Seconds(), false),
                    relativeNorm(s.maxLateralG(), t.maxLateralG(), true),
                    relativeNorm(s.brakeDistance100To0(), t.brakeDistance100To0(), false),
                    clampRadar(STOCK_RING + (t.handlingBalance() - s.handlingBalance()) * 0.45f)
            };
            String[] stockTxt = {
                    String.format(Locale.ROOT, "%.1f m/s", s.topSpeedMps()),
                    s.zeroTo100Seconds() >= 29.9f ? "--"
                            : String.format(Locale.ROOT, "%.2f s", s.zeroTo100Seconds()),
                    String.format(Locale.ROOT, "%.2f G", s.maxLateralG()),
                    String.format(Locale.ROOT, "%.1f m", s.brakeDistance100To0()),
                    formatBalance(s.handlingBalance())
            };
            String[] tunedTxt = {
                    String.format(Locale.ROOT, "%.1f m/s", t.topSpeedMps()),
                    t.zeroTo100Seconds() >= 29.9f ? "--"
                            : String.format(Locale.ROOT, "%.2f s", t.zeroTo100Seconds()),
                    String.format(Locale.ROOT, "%.2f G", t.maxLateralG()),
                    String.format(Locale.ROOT, "%.1f m", t.brakeDistance100To0()),
                    formatBalance(t.handlingBalance())
            };
            return new RadarProfile(labels, stockRing, tuned, stockTxt, tunedTxt,
                    isModified(stockRing, tuned));
        }

        String[] labels = {
                GarageTexts.tr("flymetothemcoo.gui.stats.radar.cruise", "极速"),
                GarageTexts.tr("flymetothemcoo.gui.stats.radar.agility", "滚转"),
                GarageTexts.tr("flymetothemcoo.gui.stats.radar.pitch", "俯仰"),
                GarageTexts.tr("flymetothemcoo.gui.stats.radar.lift", "升力"),
                GarageTexts.tr("flymetothemcoo.gui.stats.radar.range", "续航")
        };
        float stockLift = telemetry.hasFixedWingAero() ? s.maxLiftG() : s.climbOrThrustIndex();
        float tunedLift = telemetry.hasFixedWingAero() ? t.maxLiftG() : t.climbOrThrustIndex();
        float tunedEff = s.fuelEfficiencyIndex() > 1e-4f
                ? (t.fuelEfficiencyIndex() / s.fuelEfficiencyIndex()) : 1f;
        float[] tuned = {
                relativeNorm(s.cruiseSpeedMps(), t.cruiseSpeedMps(), true),
                relativeNorm(s.rollRateDegPerSec(), t.rollRateDegPerSec(), true),
                relativeNorm(s.pitchRateDegPerSec(), t.pitchRateDegPerSec(), true),
                relativeNorm(stockLift, tunedLift, true),
                relativeNorm(1f, tunedEff, true)
        };
        String[] stockTxt = {
                String.format(Locale.ROOT, "%.1f m/s", s.cruiseSpeedMps()),
                String.format(Locale.ROOT, "%.0f\u00B0/s", s.rollRateDegPerSec()),
                String.format(Locale.ROOT, "%.1f\u00B0/s", s.pitchRateDegPerSec()),
                telemetry.hasFixedWingAero()
                        ? String.format(Locale.ROOT, "%.1f G", s.maxLiftG())
                        : String.format(Locale.ROOT, "%.1f", s.climbOrThrustIndex()),
                "100%"
        };
        String[] tunedTxt = {
                String.format(Locale.ROOT, "%.1f m/s", t.cruiseSpeedMps()),
                String.format(Locale.ROOT, "%.0f\u00B0/s", t.rollRateDegPerSec()),
                String.format(Locale.ROOT, "%.1f\u00B0/s", t.pitchRateDegPerSec()),
                telemetry.hasFixedWingAero()
                        ? String.format(Locale.ROOT, "%.1f G", t.maxLiftG())
                        : String.format(Locale.ROOT, "%.1f", t.climbOrThrustIndex()),
                String.format(Locale.ROOT, "%.0f%%", tunedEff * 100f)
        };
        return new RadarProfile(labels, stockRing, tuned, stockTxt, tunedTxt,
                isModified(stockRing, tuned));
    }

    static float relativeNorm(float stockValue, float tunedValue, boolean higherIsBetter) {
        if (!Float.isFinite(stockValue) || !Float.isFinite(tunedValue)
                || stockValue <= 1e-4f || tunedValue <= 1e-4f) {
            return STOCK_RING;
        }
        float ratio = higherIsBetter ? (tunedValue / stockValue) : (stockValue / tunedValue);
        return clampRadar(STOCK_RING + (ratio - 1f) * 1.15f);
    }

    private static boolean isModified(float[] stock, float[] tuned) {
        for (int i = 0; i < Math.min(stock.length, tuned.length); i++) {
            if (Math.abs(tuned[i] - stock[i]) > 0.005f) {
                return true;
            }
        }
        return false;
    }

    private static String formatBalance(float balance) {
        if (!Float.isFinite(balance) || Math.abs(balance) < 0.05f) {
            return "中性";
        }
        return balance > 0f
                ? String.format(Locale.ROOT, "甩尾 %+.2f", balance)
                : String.format(Locale.ROOT, "推头 %+.2f", balance);
    }

    private static float clampRadar(float value) {
        if (!Float.isFinite(value)) {
            return STOCK_RING;
        }
        return Math.max(0.18f, Math.min(1.0f, value));
    }

    private static final class TypeBadge extends GarageWidget {
        private DefView def;

        private TypeBadge(ComponentContext context) {
            super(context);
            style().width(64f).height(16f).flexShrink(0f);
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
            boolean ground = "GROUND".equals(def.type());
            String badge = ground
                    ? GarageTexts.tr("flymetothemcoo.gui.filter.ground", "地面载具")
                    : GarageTexts.tr("flymetothemcoo.gui.filter.air", "飞行载具");
            int color = ground ? MoonlightTheme.TELEMETRY_GREEN : MoonlightTheme.TELEMETRY_SILVER;
            float bw = Math.min(bounds().width(), textWidth(badge, TypeRole.CAPTION) + 12f);
            float bx = bounds().right() - bw;
            float by = bounds().y() + (bounds().height() - 14f) * 0.5f;
            ctx.submitSdfRect(rect(bx, by, bw, 14f), 0x26000000 | (color & 0xFFFFFF), 7f, 0f);
            ctx.submitSdfRect(rect(bx, by, bw, 14f), color, 7f, 1f);
            textCentered(ctx, badge, bx + bw * 0.5f, by + 3f, TypeRole.CAPTION, color);
        }
    }

    private static final class RadarPanel extends GarageWidget {
        private static final int GRID_COLOR = 0x1AFFFFFF;
        private static final int SPOKE_COLOR = 0x22FFFFFF;
        private static final int STOCK_COLOR = 0xE0CBD5E1;
        private static final int TUNED_COLOR = MoonlightTheme.TELEMETRY_GREEN;
        private static final int TUNED_FILL = 0x364ADE80;
        private static final int TUNED_GLOW = 0x364ADE80;
        private static final int AXES = 5;

        private final float[] polyX = new float[AXES + 1];
        private final float[] polyY = new float[AXES + 1];
        private final float[] spokeX = new float[2];
        private final float[] spokeY = new float[2];

        private RadarProfile radar = computeRadarProfile(null, null);
        private int hoveredAxis = -1;

        private RadarPanel(ComponentContext context) {
            super(context);
            style().width(RADAR_W).height(RADAR_H).flexShrink(0f);
        }

        private void setData(DefView def, InstView instance) {
            if (def == null) {
                this.radar = computeRadarProfile(null, null);
            } else {
                VehicleTuning tuning = instance != null && instance.tuning() != null
                        ? instance.tuning() : VehicleTuning.STOCK;
                TuningTelemetrySnapshot telemetry = TuningTelemetrySimulator.simulateFromView(
                        def, tuning);
                this.radar = computeRadarProfile(def, telemetry);
            }
        }

        @Override
        public boolean contains(float x, float y) {
            return x >= bounds().x() && x <= bounds().right()
                    && y >= bounds().y() && y <= bounds().bottom();
        }

        @Override
        public boolean pointerMove(float x, float y) {
            if (!contains(x, y)) {
                hoveredAxis = -1;
                return false;
            }
            float cx = bounds().x() + bounds().width() * 0.5f;
            float cy = bounds().y() + 86f;
            float dx = x - cx;
            float dy = y - cy;
            if (Math.hypot(dx, dy) > 68f) {
                hoveredAxis = -1;
                return false;
            }
            float angle = (float) Math.atan2(dy, dx) + (float) (Math.PI * 0.5);
            if (angle < 0f) {
                angle += (float) (Math.PI * 2.0);
            }
            hoveredAxis = Math.max(0, Math.min(AXES - 1,
                    Math.round(angle / ((float) (Math.PI * 2.0) / AXES)) % AXES));
            return true;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            float x = bounds().x();
            float y = bounds().y();
            float w = bounds().width();
            float h = bounds().height();
            ctx.submitSdfRect(rect(x, y, w, h), MoonlightTheme.BORDER_GLASS, 8f, 1f);
            ctx.submitSdfRect(rect(x + 1f, y + 1f, w - 2f, h - 2f), MoonlightTheme.BG_SUNKEN, 7f, 0f);
            text(ctx, GarageTexts.tr("flymetothemcoo.gui.stats.radar.title", "性能轮廓"),
                    x + 10f, y + 6f, TypeRole.CAPTION, MoonlightTheme.TEXT_PRIMARY);

            String tunedLegend = GarageTexts.tr("flymetothemcoo.gui.tuning.legend.tuned", "当前");
            String stockLegend = GarageTexts.tr("flymetothemcoo.gui.tuning.legend.stock", "原厂");
            float tunedW = textWidth(tunedLegend, TypeRole.CAPTION);
            float stockW = textWidth(stockLegend, TypeRole.CAPTION);
            float rx = x + w - 10f;
            text(ctx, tunedLegend, rx - tunedW, y + 6f, TypeRole.CAPTION, TUNED_COLOR);
            ctx.submitSdfRect(rect(rx - tunedW - 10f, y + 10.5f, 7f, 2f), TUNED_COLOR, 1f, 0f);
            float stockRight = rx - tunedW - 16f;
            text(ctx, stockLegend, stockRight - stockW, y + 6f, TypeRole.CAPTION, STOCK_COLOR);
            ctx.submitSdfRect(rect(stockRight - stockW - 10f, y + 11f, 3f, 1.5f), STOCK_COLOR, 0.7f, 0f);
            ctx.submitSdfRect(rect(stockRight - stockW - 5.5f, y + 11f, 3f, 1.5f), STOCK_COLOR, 0.7f, 0f);

            float cx = x + w * 0.5f;
            float cy = y + 88f;
            float radius = Math.min(50f, Math.min(w, h) * 0.28f);

            for (int level = 1; level <= 4; level++) {
                float r = radius * level / 4f;
                fillPolygonRing(cx, cy, r, null);
                ctx.submitPolygon(polyX, polyY, AXES, 0,
                        level == 4 ? 0x44BBCFE5 : GRID_COLOR, 1f);
            }

            for (int i = 0; i < AXES; i++) {
                double angle = axisAngle(i);
                spokeX[0] = cx;
                spokeY[0] = cy;
                spokeX[1] = cx + (float) Math.cos(angle) * radius;
                spokeY[1] = cy + (float) Math.sin(angle) * radius;
                boolean hot = i == hoveredAxis;
                ctx.submitPolyline(spokeX, spokeY, 2, hot ? 0xFF94A3B8 : SPOKE_COLOR,
                        hot ? 1.5f : 1f, 0f, 0f);
            }

            RadarProfile profile = radar != null ? radar : computeRadarProfile(null, null);
            fillPolygonRing(cx, cy, radius, profile.tunedNorm());
            ctx.submitPolygon(polyX, polyY, AXES, TUNED_FILL, 0, 0f);
            polyX[AXES] = polyX[0];
            polyY[AXES] = polyY[0];
            ctx.submitPolyline(polyX, polyY, AXES + 1, TUNED_GLOW, 3.6f, 0f, 0f);
            ctx.submitPolyline(polyX, polyY, AXES + 1, TUNED_COLOR, 1.8f, 0f, 0f);

            fillPolygonRing(cx, cy, radius, profile.stockNorm());
            polyX[AXES] = polyX[0];
            polyY[AXES] = polyY[0];
            ctx.submitPolyline(polyX, polyY, AXES + 1, STOCK_COLOR, 1.4f, 4.5f, 3.0f);

            fillPolygonRing(cx, cy, radius, profile.tunedNorm());
            for (int i = 0; i < AXES; i++) {
                boolean hot = i == hoveredAxis;
                ctx.submitCircle(polyX[i], polyY[i], hot ? 3.2f : 2.2f,
                        TUNED_COLOR, 0xFFFFFFFF, hot ? 1.2f : 0.8f);
            }

            for (int i = 0; i < AXES; i++) {
                double angle = axisAngle(i);
                float lx = cx + (float) Math.cos(angle) * (radius + 11f);
                float ly = cy + (float) Math.sin(angle) * (radius + 11f);
                String label = profile.labels()[i];
                float lw = textWidth(label, TypeRole.CAPTION);
                int col = i == hoveredAxis
                        ? MoonlightTheme.TEXT_PRIMARY : MoonlightTheme.TEXT_SECONDARY;
                if (i == 0) {
                    text(ctx, label, lx - lw * 0.5f, ly - 5f, TypeRole.CAPTION, col);
                } else if (i == 1 || i == 2) {
                    text(ctx, label, lx - 2f, ly - 4f, TypeRole.CAPTION, col);
                } else {
                    text(ctx, label, lx - lw + 2f, ly - 4f, TypeRole.CAPTION, col);
                }
            }

            float footY = y + h - 22f;
            rect(ctx, x + 8f, footY, w - 16f, 1f, MoonlightTheme.BORDER_SUBTLE);
            if (hoveredAxis >= 0 && hoveredAxis < AXES) {
                String label = profile.labels()[hoveredAxis];
                String sVal = profile.stockReadouts()[hoveredAxis];
                String tVal = profile.tunedReadouts()[hoveredAxis];
                String readout = sVal.equals(tVal)
                        ? label + "：" + tVal
                        : label + "：" + sVal + " → " + tVal;
                textCentered(ctx, readout, cx, footY + 5f, TypeRole.CAPTION, TUNED_COLOR);
            } else if (!profile.modified()) {
                textCentered(ctx, GarageTexts.tr("flymetothemcoo.gui.stats.radar.stock_hint",
                        "当前为原厂调校 · 悬停查看各项数值"), cx, footY + 5f, TypeRole.CAPTION,
                        MoonlightTheme.TEXT_MUTED);
            } else {
                textCentered(ctx, GarageTexts.tr("flymetothemcoo.gui.stats.radar.hover_hint",
                        "虚线为原厂基准 · 悬停查看调校对比"), cx, footY + 5f, TypeRole.CAPTION,
                        MoonlightTheme.TEXT_MUTED);
            }
        }

        private void fillPolygonRing(float cx, float cy, float radius, float[] norms) {
            for (int i = 0; i < AXES; i++) {
                double angle = axisAngle(i);
                float scale = norms == null ? 1f : norms[i];
                polyX[i] = cx + (float) Math.cos(angle) * radius * scale;
                polyY[i] = cy + (float) Math.sin(angle) * radius * scale;
            }
        }

        private static double axisAngle(int index) {
            return -Math.PI * 0.5 + (Math.PI * 2.0) * index / AXES;
        }
    }
}
