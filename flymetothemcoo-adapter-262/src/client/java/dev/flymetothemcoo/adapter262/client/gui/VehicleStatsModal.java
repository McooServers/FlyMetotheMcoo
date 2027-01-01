package dev.flymetothemcoo.adapter262.client.gui;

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
import dev.hiore.components.OreBox;
import dev.hiore.components.OreModal;
import dev.hiore.components.OverlayManager;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.TypeRole;
import java.util.Locale;

/**
 * 480×248 per-instance telemetry & statistics modal.
 *
 * <p>Combines a 2×3 rounded KPI metric grid on the left with a 5-axis anti-aliased stock-vs-tuned
 * capability radar chart (powered by HiOre {@code 26.74.100+26.2} SDF polylines/polygons/circles)
 * on the right, with interactive hover axis readouts and zero per-frame simulation work.</p>
 */
final class VehicleStatsModal {
    static final float WIDTH = 480f;
    static final float HEIGHT = 248f;
    static final float CONTENT_HEIGHT = HEIGHT - 20f;

    private final VehicleGarageScreen screen;
    private final OreModal modal;
    private final OreBox content;
    private final StatsDashboard dashboard;
    private final String instanceId;
    private String defId;
    private DefView def;
    private InstView instance;

    VehicleStatsModal(VehicleGarageScreen screen, ComponentContext context, DefView def,
                      InstView instance) {
        this.screen = screen;
        this.def = def;
        this.instance = instance;
        this.defId = def == null ? "" : def.id();
        this.instanceId = instance == null ? "" : instance.instanceId();
        this.content = new OreBox(context);
        this.dashboard = new StatsDashboard(context);
        content.addChild(dashboard);
        this.modal = new OreModal(context,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.stats.title", "载具统计")),
                content, WIDTH, HEIGHT);
        modal.setCloseOnBackdropClick(true);
        modal.setOnClose(screen::onModalClosed);
        dashboard.setData(def, instance);
    }

    OreModal modal() {
        return modal;
    }

    void open() {
        modal.setOpen(true);
        screen.overlayManager().push(modal, OverlayManager.Layer.MODAL);
    }

    void close() {
        modal.setOpen(false);
        screen.overlayManager().remove(modal);
    }

    void update(GuiStatePayload state) {
        refreshDef(state);
        if (def == null) {
            dashboard.setData(null, null);
            return;
        }
        if (instanceId.isBlank()) {
            dashboard.setData(def, null);
            return;
        }
        InstView next = GarageViewLogic.findInstance(state.instances(), instanceId);
        if (next == null) {
            // Keep the modal open with zeroed stats instead of snapping it shut on a refresh.
            instance = null;
            dashboard.setData(def, null);
            return;
        }
        instance = next;
        def = GarageViewLogic.findDef(state.defs(), next.defId());
        if (def == null) {
            refreshDef(state);
        }
        dashboard.setData(def == null ? null : def, instance);
    }

    private void refreshDef(GuiStatePayload state) {
        if (def == null && !defId.isBlank()) {
            def = GarageViewLogic.findDef(state.defs(), defId);
        }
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

    private static final class StatsDashboard extends GarageWidget {
        private static final int CARD_BG = 0xFF26282C;
        private static final int CARD_BORDER = 0xFF3C4047;
        private static final int RADAR_BG = 0xFF1F2126;
        private static final int GRID_COLOR = 0xFF343943;
        private static final int SPOKE_COLOR = 0xFF3A404B;
        private static final int STOCK_COLOR = 0xE0CBD5E1;
        private static final int TUNED_COLOR = 0xFF4ADE80;
        private static final int TUNED_FILL = 0x364ADE80;
        private static final int TUNED_GLOW = 0x364ADE80;
        private static final int ACCENT_SKY = 0xFF38BDF8;
        private static final int ACCENT_AMBER = 0xFFF5B041;
        private static final int ACCENT_VIOLET = 0xFFA78BFA;

        private static final float RADAR_X = 264f;
        private static final float RADAR_Y = 38f;
        private static final float RADAR_W = 204f;
        private static final float RADAR_H = 180f;
        private static final int AXES = 5;

        private final float[] polyX = new float[AXES + 1];
        private final float[] polyY = new float[AXES + 1];
        private final float[] spokeX = new float[2];
        private final float[] spokeY = new float[2];

        private DefView def;
        private InstView instance;
        private RadarProfile radar;
        private int hoveredAxis = -1;

        private StatsDashboard(ComponentContext context) {
            super(context);
            style().position(LayoutStyle.Position.ABSOLUTE)
                    .left(0f).top(0f).width(WIDTH).height(CONTENT_HEIGHT);
        }

        private void setData(DefView def, InstView instance) {
            this.def = def;
            this.instance = instance;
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
            float cx = bounds().x() + RADAR_X + RADAR_W * 0.5f;
            float cy = bounds().y() + RADAR_Y + 86f;
            float dx = x - cx;
            float dy = y - cy;
            float dist = (float) Math.hypot(dx, dy);
            if (dist > 68f) {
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
            String name = def == null
                    ? GarageTexts.tr("flymetothemcoo.gui.stats.no_vehicle", "暂无载具")
                    : ClientPackLangOverlay.resolve(def.nameKey(), def.name());
            title(ctx, name, x + 12f, y + 8f, TEXT_PRIMARY);

            // Type pill badge aligned right of header
            if (def != null) {
                boolean ground = "GROUND".equals(def.type());
                String badge = ground
                        ? GarageTexts.tr("flymetothemcoo.gui.filter.ground", "地面载具")
                        : GarageTexts.tr("flymetothemcoo.gui.filter.air", "飞行载具");
                int badgeColor = ground ? TUNED_COLOR : ACCENT_SKY;
                float bw = textWidth(badge, TypeRole.CAPTION) + 12f;
                float bx = x + WIDTH - 12f - bw;
                ctx.submitSdfRect(rect(bx, y + 10f, bw, 14f), 0x26000000 | (badgeColor & 0xFFFFFF),
                        3f, 0f);
                ctx.submitSdfRect(rect(bx, y + 10f, bw, 14f), badgeColor, 3f, 1f);
                textCentered(ctx, badge, bx + bw * 0.5f, y + 13.5f, TypeRole.CAPTION, badgeColor);
            }

            rect(ctx, x + 12f, y + 30f, WIDTH - 24f, 1f, 0xFF2D3036);

            // Left 2×3 KPI metric cards
            StatsView stats = instance == null
                    ? new StatsView(0.0, 0.0, 0L, 0, 0, 0) : instance.stats();
            float leftX = x + 12f;
            float topY = y + 38f;
            float cardW = 116f;
            float cardH = 56f;
            float gapX = 8f;
            float gapY = 6f;

            String distMain = formatDistance(stats.distanceTraveled());
            String distSub = stats.distanceTraveled() >= 1000.0
                    ? String.format(Locale.ROOT, "%.2f km", stats.distanceTraveled() / 1000.0)
                    : GarageTexts.tr("flymetothemcoo.gui.stats.sub.odometer", "累计里程");
            kpiCard(ctx, leftX, topY, cardW, cardH,
                    GarageTexts.tr("flymetothemcoo.gui.stats.distance", "累计行驶里程"),
                    distMain, distSub, TUNED_COLOR);

            kpiCard(ctx, leftX + cardW + gapX, topY, cardW, cardH,
                    GarageTexts.tr("flymetothemcoo.gui.stats.fuel", "累计消耗燃料"),
                    formatNumber(stats.fuelConsumed()) + " "
                            + GarageTexts.tr("flymetothemcoo.gui.stats.points", "点"),
                    GarageTexts.tr("flymetothemcoo.gui.stats.sub.fuel", "燃料消耗"),
                    ACCENT_AMBER);

            float row2Y = topY + cardH + gapY;
            kpiCard(ctx, leftX, row2Y, cardW, cardH,
                    GarageTexts.tr("flymetothemcoo.gui.stats.repair_materials", "累计维修材料"),
                    stats.repairMaterialsUsed() + " "
                            + GarageTexts.tr("flymetothemcoo.gui.stats.items", "件"),
                    GarageTexts.tr("flymetothemcoo.gui.stats.sub.materials", "维护耗材"),
                    ACCENT_SKY);

            kpiCard(ctx, leftX + cardW + gapX, row2Y, cardW, cardH,
                    GarageTexts.tr("flymetothemcoo.gui.stats.refuels", "加注次数"),
                    stats.refuelCount() + " "
                            + GarageTexts.tr("flymetothemcoo.gui.stats.times", "次"),
                    GarageTexts.tr("flymetothemcoo.gui.stats.sub.refuel", "补给记录"),
                    ACCENT_AMBER);

            float row3Y = row2Y + cardH + gapY;
            kpiCard(ctx, leftX, row3Y, cardW, cardH,
                    GarageTexts.tr("flymetothemcoo.gui.stats.summons", "召唤次数"),
                    stats.summonCount() + " "
                            + GarageTexts.tr("flymetothemcoo.gui.stats.times", "次"),
                    GarageTexts.tr("flymetothemcoo.gui.stats.sub.summon", "出勤频次"),
                    ACCENT_VIOLET);

            kpiCard(ctx, leftX + cardW + gapX, row3Y, cardW, cardH,
                    GarageTexts.tr("flymetothemcoo.gui.stats.repairs", "维修次数"),
                    stats.repairCount() + " "
                            + GarageTexts.tr("flymetothemcoo.gui.stats.times", "次"),
                    GarageTexts.tr("flymetothemcoo.gui.stats.sub.repair", "整备记录"),
                    ACCENT_SKY);

            // Right 5-axis anti-aliased capability radar card
            renderRadarCard(ctx, x + RADAR_X, y + RADAR_Y, RADAR_W, RADAR_H);
        }

        private void kpiCard(IRenderContext ctx, float x, float y, float w, float h,
                             String label, String value, String sub, int accent) {
            ctx.submitSdfRect(rect(x, y, w, h), CARD_BG, 3f, 0f);
            ctx.submitSdfRect(rect(x, y, w, h), CARD_BORDER, 3f, 1f);
            ctx.submitSdfRect(rect(x + 1f, y + 8f, 2f, h - 16f), accent, 1f, 0f);
            text(ctx, label, x + 8f, y + 6f, TypeRole.CAPTION, MUTED);
            text(ctx, value, x + 8f, y + 22f, TypeRole.LABEL, TEXT_PRIMARY);
            text(ctx, sub, x + 8f, y + 39f, TypeRole.CAPTION, 0xFF7D8592);
        }

        private void renderRadarCard(IRenderContext ctx, float x, float y, float w, float h) {
            ctx.submitSdfRect(rect(x, y, w, h), RADAR_BG, 3f, 0f);
            ctx.submitSdfRect(rect(x, y, w, h), CARD_BORDER, 3f, 1f);
            text(ctx, GarageTexts.tr("flymetothemcoo.gui.stats.radar.title", "性能轮廓"),
                    x + 8f, y + 6f, TypeRole.CAPTION, TEXT_PRIMARY);

            // Mini legend top-right
            String tunedLegend = GarageTexts.tr("flymetothemcoo.gui.tuning.legend.tuned", "当前");
            String stockLegend = GarageTexts.tr("flymetothemcoo.gui.tuning.legend.stock", "原厂");
            float tunedW = textWidth(tunedLegend, TypeRole.CAPTION);
            float stockW = textWidth(stockLegend, TypeRole.CAPTION);
            float rx = x + w - 8f;
            text(ctx, tunedLegend, rx - tunedW, y + 6f, TypeRole.CAPTION, TUNED_COLOR);
            ctx.submitSdfRect(rect(rx - tunedW - 10f, y + 10.5f, 7f, 2f), TUNED_COLOR, 1f, 0f);
            float stockRight = rx - tunedW - 16f;
            text(ctx, stockLegend, stockRight - stockW, y + 6f, TypeRole.CAPTION, STOCK_COLOR);
            ctx.submitSdfRect(rect(stockRight - stockW - 10f, y + 11f, 3f, 1.5f), STOCK_COLOR, 0.7f, 0f);
            ctx.submitSdfRect(rect(stockRight - stockW - 5.5f, y + 11f, 3f, 1.5f), STOCK_COLOR, 0.7f, 0f);

            float cx = x + w * 0.5f;
            float cy = y + 88f;
            float radius = 50f;

            // 4 concentric anti-aliased pentagon grids
            for (int level = 1; level <= 4; level++) {
                float r = radius * level / 4f;
                fillPolygonRing(cx, cy, r, null);
                ctx.submitPolygon(polyX, polyY, AXES, 0, level == 4 ? 0xFF454C58 : GRID_COLOR, 1f);
            }

            // 5 anti-aliased radial spokes (submitPolyline avoids bounding-box rect artifacts)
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

            // 1) Tuned translucent emerald fill + glowing green outline
            RadarProfile profile = radar != null ? radar : computeRadarProfile(null, null);
            fillPolygonRing(cx, cy, radius, profile.tunedNorm());
            ctx.submitPolygon(polyX, polyY, AXES, TUNED_FILL, 0, 0f);
            polyX[AXES] = polyX[0];
            polyY[AXES] = polyY[0];
            ctx.submitPolyline(polyX, polyY, AXES + 1, TUNED_GLOW, 3.6f, 0f, 0f);
            ctx.submitPolyline(polyX, polyY, AXES + 1, TUNED_COLOR, 1.8f, 0f, 0f);

            // 2) Crisp silver-white dashed Stock baseline pentagon drawn ON TOP so it is never
            // hidden beneath the emerald fill or glow even when axes coincide.
            fillPolygonRing(cx, cy, radius, profile.stockNorm());
            polyX[AXES] = polyX[0];
            polyY[AXES] = polyY[0];
            ctx.submitPolyline(polyX, polyY, AXES + 1, STOCK_COLOR, 1.4f, 4.5f, 3.0f);

            // 3) Anti-aliased tuned vertex dots
            fillPolygonRing(cx, cy, radius, profile.tunedNorm());
            for (int i = 0; i < AXES; i++) {
                boolean hot = i == hoveredAxis;
                ctx.submitCircle(polyX[i], polyY[i], hot ? 3.2f : 2.2f,
                        TUNED_COLOR, 0xFFFFFFFF, hot ? 1.2f : 0.8f);
            }

            // Properly aligned 5-axis labels around outer pentagon
            for (int i = 0; i < AXES; i++) {
                double angle = axisAngle(i);
                float lx = cx + (float) Math.cos(angle) * (radius + 11f);
                float ly = cy + (float) Math.sin(angle) * (radius + 11f);
                String label = profile.labels()[i];
                float lw = textWidth(label, TypeRole.CAPTION);
                int col = i == hoveredAxis ? TEXT_PRIMARY : TEXT_SECONDARY;
                if (i == 0) {
                    text(ctx, label, lx - lw * 0.5f, ly - 5f, TypeRole.CAPTION, col);
                } else if (i == 1 || i == 2) {
                    text(ctx, label, lx - 2f, ly - 4f, TypeRole.CAPTION, col);
                } else {
                    text(ctx, label, lx - lw + 2f, ly - 4f, TypeRole.CAPTION, col);
                }
            }

            // Bottom interactive status / readout strip
            float footY = y + h - 22f;
            rect(ctx, x + 8f, footY, w - 16f, 1f, 0xFF2E333C);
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
                        "当前为原厂调校 · 悬停查看各项数值"), cx, footY + 5f, TypeRole.CAPTION, MUTED);
            } else {
                textCentered(ctx, GarageTexts.tr("flymetothemcoo.gui.stats.radar.hover_hint",
                        "虚线为原厂基准 · 悬停查看调校对比"), cx, footY + 5f, TypeRole.CAPTION, MUTED);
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

        private static String formatDistance(double value) {
            return String.format(Locale.ROOT, "%.1f ", value)
                    + GarageTexts.tr("flymetothemcoo.gui.stats.blocks", "格");
        }

        private static String formatNumber(double value) {
            return String.format(Locale.ROOT, "%.1f", value);
        }
    }
}
