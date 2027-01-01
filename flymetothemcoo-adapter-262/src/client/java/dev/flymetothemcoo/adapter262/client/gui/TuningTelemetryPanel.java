package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.core.physics.TuningTelemetrySnapshot;
import dev.flymetothemcoo.core.physics.TuningTelemetrySnapshot.CurveSeries;
import dev.flymetothemcoo.core.physics.TuningTelemetrySnapshot.Metrics;
import dev.flymetothemcoo.core.physics.TuningTelemetrySnapshot.WheelBalanceSummary;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;
import java.util.Locale;

/**
 * Right-hand live telemetry & anti-aliased GPU SDF chart panel for the standalone tuning workshop.
 *
 * <p>Uses HiOre {@code 26.74.100+26.2}'s anti-aliased {@code submitPolyline}, {@code submitCircle}
 * and {@code submitSdfRect} primitives with pre-allocated coordinate buffers — zero staircase
 * pixel blocks, zero raw OpenGL, zero per-frame allocations, and interactive crosshair hover
 * readouts comparing stock vs. tuned curves at every sample point.</p>
 */
final class TuningTelemetryPanel extends GarageWidget {
    static final float WIDTH = WorkshopLayout.RIGHT_WIDTH;
    static final float HEIGHT = WorkshopLayout.PANEL_HEIGHT;

    private static final int CARD_BG = MoonlightTheme.BG_CARD;
    private static final int CARD_BORDER = MoonlightTheme.BORDER_SUBTLE;
    private static final int CHART_BG = MoonlightTheme.BG_SUNKEN;
    private static final int GRID_COLOR = 0x1AFFFFFF;
    private static final int AXIS_COLOR = 0x33FFFFFF;
    private static final int STOCK_LINE = 0xFFB7C2D4;
    private static final int TUNED_LINE = 0xFF4ADE80;
    private static final int TUNED_GLOW = 0x384ADE80;
    private static final int TUNED_AREA_TOP = 0x444ADE80;
    private static final int TUNED_AREA_BOTTOM = 0x064ADE80;
    private static final int SOFT_DRIVE_GREEN = 0xFF2E8B57;
    private static final int IDLE_WHEEL = 0xFF6B7280;
    private static final int ACCENT_AMBER = 0xFFF5B041;
    private static final int ACCENT_SKY = 0xFF38BDF8;
    private static final int DELTA_GOOD = 0xFF4ADE80;
    private static final int DELTA_BAD = 0xFFF87171;
    private static final int TAB_ACTIVE_BG = MoonlightTheme.ACCENT_TITANIUM;
    private static final int TAB_HOVER_BG = 0x22FFFFFF;
    private static final int TOOLTIP_BG = 0xEE0E0E12;
    private static final int TOOLTIP_BORDER = 0x33FFFFFF;

    private static final float CARD_W = 148f;
    private static final float CARD_H = 34f;
    private static final float CARD_GAP_X = 8f;
    private static final float CARD_GAP_Y = 6f;
    private static final float CARD_RADIUS = 8f;

    private static final float BALANCE_TOP = 80f;
    private static final float BALANCE_H = 22f;

    private static final float CHART_TAB_H = 18f;
    private static final float CHASSIS_TOP = 238f;
    private static final float CHASSIS_H = 74f;
    private static final int MAX_PLOT_POINTS = 64;

    private final float[] plotXs = new float[MAX_PLOT_POINTS];
    private final float[] plotStockYs = new float[MAX_PLOT_POINTS];
    private final float[] plotTunedYs = new float[MAX_PLOT_POINTS];
    private final float[] vecXs = new float[8];
    private final float[] vecYs = new float[8];

    private TuningTelemetrySnapshot snapshot;
    private int activeChart;
    private int hoveredTab = -1;
    private boolean hoverInside;
    private float hoverMouseX;
    private float hoverMouseY;

    TuningTelemetryPanel(ComponentContext context) {
        super(context);
        // Must stay RELATIVE so Vue flex <slot name="right-panel"/> places it beside leftColumn.
        style().position(LayoutStyle.Position.RELATIVE)
                .width(WIDTH).height(HEIGHT).flexShrink(0f);
    }

    void setSnapshot(TuningTelemetrySnapshot snapshot) {
        this.snapshot = snapshot;
    }

    int activeChart() {
        return activeChart;
    }

    void setActiveChart(int index) {
        this.activeChart = Math.max(0, Math.min(2, index));
    }

    private boolean hasRichBottomLayout() {
        return snapshot != null && (snapshot.ground() || snapshot.hasFixedWingAero());
    }

    private float chartTabTop() {
        return hasRichBottomLayout() ? 107f : 82f;
    }

    private float chartBoxTop() {
        return chartTabTop() + CHART_TAB_H + 3f;
    }

    private float chartBoxHeight() {
        return hasRichBottomLayout()
                ? CHASSIS_TOP - 6f - chartBoxTop()
                : HEIGHT - chartBoxTop();
    }

    @Override
    public boolean contains(float x, float y) {
        return x >= bounds().x() && x <= bounds().right()
                && y >= bounds().y() && y <= bounds().bottom();
    }

    @Override
    public boolean pointerMove(float x, float y) {
        if (!contains(x, y)) {
            hoveredTab = -1;
            hoverInside = false;
            return false;
        }
        hoverInside = true;
        hoverMouseX = x;
        hoverMouseY = y;
        hoveredTab = tabAt(x, y);
        return hoveredTab >= 0 || isInsidePlotHoverArea(x, y);
    }

    @Override
    public boolean pointerDown(float x, float y) {
        int tab = tabAt(x, y);
        if (tab >= 0) {
            activeChart = tab;
            return true;
        }
        return false;
    }

    private boolean isInsidePlotHoverArea(float px, float py) {
        float boxTop = bounds().y() + chartBoxTop();
        float boxH = chartBoxHeight();
        float plotX = bounds().x() + 34f;
        float plotY = boxTop + 17f;
        float plotW = WIDTH - 42f;
        float plotH = boxH - 32f;
        return px >= plotX - 4f && px <= plotX + plotW + 4f
                && py >= plotY - 4f && py <= plotY + plotH + 4f;
    }

    private int tabAt(float px, float py) {
        float x0 = bounds().x();
        float top = bounds().y() + chartTabTop();
        if (py < top || py > top + CHART_TAB_H || px < x0 || px > x0 + WIDTH) {
            return -1;
        }
        float tabW = (WIDTH - 8f) / 3f;
        for (int i = 0; i < 3; i++) {
            float tx = x0 + i * (tabW + 4f);
            if (px >= tx && px <= tx + tabW) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        float x = bounds().x();
        float y = bounds().y();
        if (snapshot == null) {
            renderCard(ctx, x, y, WIDTH, HEIGHT, CARD_BG, CARD_BORDER);
            textCentered(ctx, GarageTexts.tr("flymetothemcoo.gui.tuning.no_telemetry", "暂无遥测数据"),
                    x + WIDTH * 0.5f, y + HEIGHT * 0.5f - 6f, TypeRole.BODY, TEXT_DISABLED);
            return;
        }
        if (snapshot.ground()) {
            renderGroundMetrics(ctx, x, y);
            renderHandlingBalance(ctx, x, y + BALANCE_TOP);
            renderChartTabs(ctx, x, y + chartTabTop(), true, false);
            renderActiveChart(ctx, x, y + chartBoxTop(), WIDTH, chartBoxHeight());
            renderChassisDiagram(ctx, x, y + CHASSIS_TOP, WIDTH, CHASSIS_H);
        } else if (snapshot.hasFixedWingAero()) {
            renderFixedWingMetrics(ctx, x, y);
            renderAeroAssistMeter(ctx, x, y + BALANCE_TOP);
            renderChartTabs(ctx, x, y + chartTabTop(), false, true);
            renderActiveChart(ctx, x, y + chartBoxTop(), WIDTH, chartBoxHeight());
            renderAeroSummaryDiagram(ctx, x, y + CHASSIS_TOP, WIDTH, CHASSIS_H);
        } else {
            renderAirMetrics(ctx, x, y);
            renderChartTabs(ctx, x, y + chartTabTop(), false, false);
            renderActiveChart(ctx, x, y + chartBoxTop(), WIDTH, chartBoxHeight());
        }
    }

    private void renderGroundMetrics(IRenderContext ctx, float x, float y) {
        Metrics s = snapshot.stockMetrics();
        Metrics t = snapshot.tunedMetrics();

        // Card 1: Top speed
        String speedVal = String.format(Locale.ROOT, "%.1f m/s", t.topSpeedMps());
        float speedDelta = t.topSpeedMps() - s.topSpeedMps();
        String speedSub = Math.abs(speedDelta) >= 0.05f
                ? String.format(Locale.ROOT, "%+.1f (%d km/h)", speedDelta,
                Math.round(t.topSpeedMps() * 3.6f))
                : String.format(Locale.ROOT, "%d km/h", Math.round(t.topSpeedMps() * 3.6f));
        metricCard(ctx, x, y,
                GarageTexts.tr("flymetothemcoo.gui.tuning.metric.top_speed", "最高车速"),
                speedVal, speedSub, deltaColor(speedDelta, true, 0.05f));

        // Card 2: 0-100 km/h (lower is better)
        String accelVal = t.zeroTo100Seconds() >= 29.9f
                ? "--" : String.format(Locale.ROOT, "%.2f s", t.zeroTo100Seconds());
        float accelDelta = t.zeroTo100Seconds() - s.zeroTo100Seconds();
        String accelSub = (t.zeroTo100Seconds() < 29.9f && Math.abs(accelDelta) >= 0.02f)
                ? String.format(Locale.ROOT, "%+.2f s", accelDelta) : "0-100 km/h";
        metricCard(ctx, x + CARD_W + CARD_GAP_X, y,
                GarageTexts.tr("flymetothemcoo.gui.tuning.metric.zero_to_100", "0-100 加速"),
                accelVal, accelSub, deltaColor(accelDelta, false, 0.02f));

        // Card 3: 100-0 braking distance (lower is better)
        float row2Y = y + CARD_H + CARD_GAP_Y;
        String brakeVal = String.format(Locale.ROOT, "%.1f m", t.brakeDistance100To0());
        float brakeDelta = t.brakeDistance100To0() - s.brakeDistance100To0();
        String brakeSub = Math.abs(brakeDelta) >= 0.1f
                ? String.format(Locale.ROOT, "%+.1f m", brakeDelta)
                : GarageTexts.tr("flymetothemcoo.gui.tuning.metric.brake_sub", "刹停距离");
        metricCard(ctx, x, row2Y,
                GarageTexts.tr("flymetothemcoo.gui.tuning.metric.brake_dist", "制动距离"),
                brakeVal, brakeSub, deltaColor(brakeDelta, false, 0.1f));

        // Card 4: Max lateral G (higher is better)
        String latVal = String.format(Locale.ROOT, "%.2f G", t.maxLateralG());
        float latDelta = t.maxLateralG() - s.maxLateralG();
        String latSub = Math.abs(latDelta) >= 0.01f
                ? String.format(Locale.ROOT, "%+.2f G", latDelta)
                : GarageTexts.tr("flymetothemcoo.gui.tuning.metric.lat_sub", "弯道极限");
        metricCard(ctx, x + CARD_W + CARD_GAP_X, row2Y,
                GarageTexts.tr("flymetothemcoo.gui.tuning.metric.lat_g", "最大侧向 G"),
                latVal, latSub, deltaColor(latDelta, true, 0.01f));
    }

    private void renderFixedWingMetrics(IRenderContext ctx, float x, float y) {
        Metrics s = snapshot.stockMetrics();
        Metrics t = snapshot.tunedMetrics();

        // Card 1: Cruise speed
        float cruiseDelta = t.cruiseSpeedMps() - s.cruiseSpeedMps();
        metricCard(ctx, x, y,
                GarageTexts.tr("flymetothemcoo.gui.tuning.metric.cruise", "巡航速度"),
                String.format(Locale.ROOT, "%.1f m/s", t.cruiseSpeedMps()),
                Math.abs(cruiseDelta) >= 0.1f ? String.format(Locale.ROOT, "%+.1f m/s", cruiseDelta)
                        : String.format(Locale.ROOT, "%d km/h", Math.round(t.cruiseSpeedMps() * 3.6f)),
                deltaColor(cruiseDelta, true, 0.1f));

        // Card 2: Best turn-rate corner speed
        float cornerDelta = t.cornerSpeedMps() - s.cornerSpeedMps();
        metricCard(ctx, x + CARD_W + CARD_GAP_X, y,
                GarageTexts.tr("flymetothemcoo.gui.tuning.metric.corner_speed", "最佳盘旋"),
                String.format(Locale.ROOT, "%.1f m/s", t.cornerSpeedMps()),
                Math.abs(cornerDelta) >= 0.1f ? String.format(Locale.ROOT, "%+.1f m/s", cornerDelta)
                        : GarageTexts.tr("flymetothemcoo.gui.tuning.metric.corner_sub", "盘旋甜蜜点"),
                Math.abs(cornerDelta) >= 0.1f ? ACCENT_AMBER : MUTED);

        // Card 3: Max lift G
        float row2Y = y + CARD_H + CARD_GAP_Y;
        float gDelta = t.maxLiftG() - s.maxLiftG();
        metricCard(ctx, x, row2Y,
                GarageTexts.tr("flymetothemcoo.gui.tuning.metric.max_lift_g", "最大过载"),
                String.format(Locale.ROOT, "%.1f G", t.maxLiftG()),
                Math.abs(gDelta) >= 0.05f ? String.format(Locale.ROOT, "%+.1f G", gDelta)
                        : GarageTexts.tr("flymetothemcoo.gui.tuning.metric.stall_aoa_sub",
                        "%.0f\u00B0 失速", t.stallAoaDeg()),
                deltaColor(gDelta, true, 0.05f));

        // Card 4: Inverted lift capability
        float invPct = t.invertedLiftRatio() * 100f;
        float invDelta = (t.invertedLiftRatio() - s.invertedLiftRatio()) * 100f;
        metricCard(ctx, x + CARD_W + CARD_GAP_X, row2Y,
                GarageTexts.tr("flymetothemcoo.gui.tuning.metric.inverted_lift", "倒飞升力"),
                String.format(Locale.ROOT, "%.0f%%", invPct),
                Math.abs(invDelta) >= 0.5f ? String.format(Locale.ROOT, "%+.0f%%", invDelta)
                        : GarageTexts.tr("flymetothemcoo.gui.tuning.metric.inverted_sub", "对称翼能力"),
                deltaColor(invDelta, true, 0.5f));
    }

    /** Keep the track centred and clear both translated captions, including the guard percentage. */
    private float meterLabels(IRenderContext ctx, float x, float y, String left, String right, int rightColor) {
        float pad = context.theme().space(Space.SM);
        float leftW = textWidth(left, TypeRole.CAPTION);
        float rightW = textWidth(right, TypeRole.CAPTION);
        float top = centeredTop(y, BALANCE_H, TypeRole.CAPTION);
        text(ctx, left, x + pad, top, TypeRole.CAPTION, MUTED);
        text(ctx, right, x + WIDTH - pad - rightW, top, TypeRole.CAPTION, rightColor);
        return Math.max(leftW, rightW) + 2f * pad;
    }

    private void renderAeroAssistMeter(IRenderContext ctx, float x, float y) {
        renderCard(ctx, x, y, WIDTH, BALANCE_H, CARD_BG, CARD_BORDER);
        float assist = Math.max(0f, Math.min(1f, snapshot.tunedMetrics().aeroAssistIndex()));
        float stockAssist = Math.max(0f, Math.min(1f, snapshot.stockMetrics().aeroAssistIndex()));
        String leftLabel = GarageTexts.tr("flymetothemcoo.gui.tuning.aero.assist_manual", "手动");
        String rightLabel = String.format(Locale.ROOT, "%s %d%%",
                GarageTexts.tr("flymetothemcoo.gui.tuning.aero.assist_guard", "护栏"),
                Math.round(assist * 100f));
        int barColor = assist < 0.25f ? ACCENT_AMBER
                : (assist > 0.70f ? ACCENT_SKY : TUNED_LINE);
        float inset = meterLabels(ctx, x, y, leftLabel, rightLabel, barColor);
        float trackX = x + inset;
        float trackW = WIDTH - 2f * inset;
        if (trackW < Space.SM.value()) {
            return;
        }
        float trackY = y + 9f;
        ctx.submitSdfRect(rect(trackX, trackY, trackW, 4f), 0xFF16181D, 2f, 0f);
        float fillW = trackW * assist;
        if (fillW > 1f) {
            ctx.submitSdfRect(rect(trackX, trackY, fillW, 4f), barColor, 2f, 0f);
        }
        float stockX = trackX + trackW * stockAssist;
        rect(ctx, stockX - 0.5f, trackY - 2f, 1f, 8f, STOCK_LINE);
        float markerX = trackX + Math.max(3f, Math.min(trackW - 3f, fillW));
        ctx.submitCircle(markerX, trackY + 2f, 3.3f, TEXT_PRIMARY, barColor, 1f);
    }

    private void renderAirMetrics(IRenderContext ctx, float x, float y) {
        Metrics s = snapshot.stockMetrics();
        Metrics t = snapshot.tunedMetrics();

        float cruiseDelta = t.cruiseSpeedMps() - s.cruiseSpeedMps();
        metricCard(ctx, x, y,
                GarageTexts.tr("flymetothemcoo.gui.tuning.metric.cruise", "巡航速度"),
                String.format(Locale.ROOT, "%.1f m/s", t.cruiseSpeedMps()),
                Math.abs(cruiseDelta) >= 0.1f ? String.format(Locale.ROOT, "%+.1f m/s", cruiseDelta)
                        : String.format(Locale.ROOT, "%d km/h", Math.round(t.cruiseSpeedMps() * 3.6f)),
                deltaColor(cruiseDelta, true, 0.1f));

        float climbDelta = t.climbOrThrustIndex() - s.climbOrThrustIndex();
        metricCard(ctx, x + CARD_W + CARD_GAP_X, y,
                GarageTexts.tr("flymetothemcoo.gui.tuning.metric.climb", "升力 / 推力"),
                String.format(Locale.ROOT, "%.1f", t.climbOrThrustIndex()),
                Math.abs(climbDelta) >= 0.1f ? String.format(Locale.ROOT, "%+.1f", climbDelta) : "Index",
                deltaColor(climbDelta, true, 0.1f));

        float row2Y = y + CARD_H + CARD_GAP_Y;
        float rollDelta = t.rollRateDegPerSec() - s.rollRateDegPerSec();
        metricCard(ctx, x, row2Y,
                GarageTexts.tr("flymetothemcoo.gui.tuning.metric.roll_rate", "滚转速率"),
                String.format(Locale.ROOT, "%.0f\u00B0/s", t.rollRateDegPerSec()),
                Math.abs(rollDelta) >= 0.5f ? String.format(Locale.ROOT, "%+.0f\u00B0/s", rollDelta)
                        : String.format(Locale.ROOT, "%.1f\u00B0/s 俯仰", t.pitchRateDegPerSec()),
                deltaColor(rollDelta, true, 0.5f));

        float fuelPct = s.fuelEfficiencyIndex() > 1e-4f
                ? (t.fuelEfficiencyIndex() / s.fuelEfficiencyIndex()) * 100f : 100f;
        float fuelDelta = fuelPct - 100f;
        metricCard(ctx, x + CARD_W + CARD_GAP_X, row2Y,
                GarageTexts.tr("flymetothemcoo.gui.tuning.metric.fuel_eff", "燃油效率"),
                String.format(Locale.ROOT, "%.0f%%", fuelPct),
                Math.abs(fuelDelta) >= 0.5f ? String.format(Locale.ROOT, "%+.0f%%", fuelDelta)
                        : GarageTexts.tr("flymetothemcoo.gui.tuning.metric.fuel_sub", "续航基准"),
                deltaColor(fuelDelta, true, 0.5f));
    }

    private void metricCard(IRenderContext ctx, float x, float y, String label, String value,
                            String subText, int subColor) {
        renderCard(ctx, x, y, CARD_W, CARD_H, CARD_BG, CARD_BORDER);
        if (subColor == DELTA_GOOD || subColor == DELTA_BAD || subColor == ACCENT_AMBER) {
            ctx.submitSdfRect(rect(x + 3f, y + 8f, 2f, CARD_H - 16f), subColor, 1f, 0f);
        }
        text(ctx, label, x + 9f, y + 5f, TypeRole.CAPTION, MUTED);
        float subW = textWidth(subText, TypeRole.CAPTION);
        text(ctx, subText, x + CARD_W - 9f - subW, y + 5f, TypeRole.CAPTION, subColor);
        text(ctx, value, x + 9f, y + 17f, TypeRole.BODY, TEXT_PRIMARY);
    }

    private void renderHandlingBalance(IRenderContext ctx, float x, float y) {
        renderCard(ctx, x, y, WIDTH, BALANCE_H, CARD_BG, CARD_BORDER);
        String leftLabel = GarageTexts.tr("flymetothemcoo.gui.tuning.balance.understeer", "推头");
        String rightLabel = GarageTexts.tr("flymetothemcoo.gui.tuning.balance.oversteer", "甩尾");
        float inset = meterLabels(ctx, x, y, leftLabel, rightLabel, MUTED);
        float trackX = x + inset;
        float trackW = WIDTH - 2f * inset;
        if (trackW < Space.SM.value()) {
            return;
        }
        float trackY = y + 9f;
        ctx.submitSdfRect(rect(trackX, trackY, trackW, 4f), 0xFF16181D, 2f, 0f);
        float midX = trackX + trackW * 0.5f;
        rect(ctx, midX - 0.5f, trackY - 2f, 1f, 8f, AXIS_COLOR);

        float stockBal = Math.max(-1f, Math.min(1f, snapshot.stockMetrics().handlingBalance()));
        float stockX = midX + stockBal * (trackW * 0.5f - 3f);
        rect(ctx, stockX - 0.5f, trackY - 2f, 1f, 8f, STOCK_LINE);

        float bal = Math.max(-1f, Math.min(1f, snapshot.tunedMetrics().handlingBalance()));
        float markerX = midX + bal * (trackW * 0.5f - 3f);
        int accent = Math.abs(bal) > 0.45f ? ACCENT_AMBER : TUNED_LINE;
        if (Math.abs(bal) > 0.02f) {
            float fillLeft = Math.min(midX, markerX);
            float fillW = Math.abs(markerX - midX);
            ctx.submitSdfRect(rect(fillLeft, trackY, fillW, 4f), accent, 2f, 0f);
        }
        ctx.submitCircle(markerX, trackY + 2f, 3.3f, TEXT_PRIMARY, accent, 1f);
    }

    private void renderChartTabs(IRenderContext ctx, float x, float y,
                                 boolean ground, boolean fixedWing) {
        String[] labels;
        if (ground) {
            labels = new String[] {
                    GarageTexts.tr("flymetothemcoo.gui.tuning.chart.power", "动力曲线"),
                    GarageTexts.tr("flymetothemcoo.gui.tuning.chart.suspension", "悬架响应"),
                    GarageTexts.tr("flymetothemcoo.gui.tuning.chart.cornering", "过弯抓地")
            };
        } else if (fixedWing) {
            labels = new String[] {
                    GarageTexts.tr("flymetothemcoo.gui.tuning.chart.aero_lift", "升力曲线"),
                    GarageTexts.tr("flymetothemcoo.gui.tuning.chart.aero_attitude", "姿态响应"),
                    GarageTexts.tr("flymetothemcoo.gui.tuning.chart.aero_load", "过载包线")
            };
        } else {
            labels = new String[] {
                    GarageTexts.tr("flymetothemcoo.gui.tuning.chart.air_power", "推进曲线"),
                    GarageTexts.tr("flymetothemcoo.gui.tuning.chart.air_attitude", "姿态阻尼"),
                    GarageTexts.tr("flymetothemcoo.gui.tuning.chart.air_envelope", "升力包线")
            };
        }
        float tabW = (WIDTH - 8f) / 3f;
        for (int i = 0; i < 3; i++) {
            float tx = x + i * (tabW + 4f);
            boolean active = i == activeChart;
            int bg = active ? TAB_ACTIVE_BG : (i == hoveredTab ? TAB_HOVER_BG : CARD_BG);
            ctx.submitSdfRect(rect(tx, y, tabW, CHART_TAB_H), bg, CHART_TAB_H * 0.5f, 0f);
            textCentered(ctx, labels[i], tx + tabW * 0.5f, centeredTop(y, CHART_TAB_H, TypeRole.CAPTION),
                    TypeRole.CAPTION, active ? MoonlightTheme.TEXT_ON_TITANIUM : TEXT_SECONDARY);
        }
    }

    private void renderActiveChart(IRenderContext ctx, float x, float y, float w, float h) {
        renderCard(ctx, x, y, w, h, CHART_BG, CARD_BORDER);
        CurveSeries series = switch (activeChart) {
            case 1 -> snapshot.suspensionCurve();
            case 2 -> snapshot.corneringCurve();
            default -> snapshot.powerCurve();
        };
        if (series == null || series.pointCount() < 2) {
            return;
        }
        // Legend top-right
        String tunedLegend = GarageTexts.tr("flymetothemcoo.gui.tuning.legend.tuned", "当前");
        String stockLegend = GarageTexts.tr("flymetothemcoo.gui.tuning.legend.stock", "原厂");
        float tunedW = textWidth(tunedLegend, TypeRole.CAPTION);
        float stockW = textWidth(stockLegend, TypeRole.CAPTION);
        float rx = x + w - 8f;
        text(ctx, tunedLegend, rx - tunedW, y + 3f, TypeRole.CAPTION, TUNED_LINE);
        ctx.submitSdfRect(rect(rx - tunedW - 11f, y + 7.5f, 8f, 2f), TUNED_LINE, 1f, 0f);
        float stockRight = rx - tunedW - 18f;
        text(ctx, stockLegend, stockRight - stockW, y + 3f, TypeRole.CAPTION, STOCK_LINE);
        ctx.submitSdfRect(rect(stockRight - stockW - 11f, y + 8f, 3.5f, 1.5f), STOCK_LINE, 0.7f, 0f);
        ctx.submitSdfRect(rect(stockRight - stockW - 6f, y + 8f, 3.5f, 1.5f), STOCK_LINE, 0.7f, 0f);

        float plotX = x + 34f;
        float plotY = y + 17f;
        float plotW = w - 42f;
        float plotH = h - 32f;
        if (plotW <= 10f || plotH <= 10f) {
            return;
        }

        // Subtle 4x4 grid
        for (int i = 0; i <= 4; i++) {
            float gy = plotY + plotH * i / 4f;
            rect(ctx, plotX, gy, plotW, 1f, i == 4 ? AXIS_COLOR : GRID_COLOR);
            float gx = plotX + plotW * i / 4f;
            rect(ctx, gx, plotY, 1f, plotH, i == 0 ? AXIS_COLOR : GRID_COLOR);
        }

        // Y-axis ticks & unit
        String yTopText = formatAxisTick(series.yMax());
        String yBotText = formatAxisTick(series.yMin());
        text(ctx, yTopText, plotX - 4f - textWidth(yTopText, TypeRole.CAPTION), plotY - 3f,
                TypeRole.CAPTION, MUTED);
        text(ctx, yBotText, plotX - 4f - textWidth(yBotText, TypeRole.CAPTION),
                plotY + plotH - 7f, TypeRole.CAPTION, MUTED);
        if (!series.yUnit().isEmpty()) {
            text(ctx, series.yUnit(), x + 6f, y + 3f, TypeRole.CAPTION, MUTED);
        }

        // X-axis ticks & unit
        String xMinText = formatAxisTick(series.xMin());
        String xMaxText = formatAxisTick(series.xMax())
                + (series.xUnit().isEmpty() ? "" : " " + series.xUnit());
        text(ctx, xMinText, plotX, plotY + plotH + 3f, TypeRole.CAPTION, MUTED);
        text(ctx, xMaxText, plotX + plotW - textWidth(xMaxText, TypeRole.CAPTION),
                plotY + plotH + 3f, TypeRole.CAPTION, MUTED);

        // Zero reference line when curve crosses 0 (e.g. suspension oscillation)
        float ySpan = Math.max(1e-4f, series.yMax() - series.yMin());
        float baselineY = plotY + plotH;
        if (series.yMin() < 0f && series.yMax() > 0f) {
            baselineY = plotY + plotH * (1f - (0f - series.yMin()) / ySpan);
            rect(ctx, plotX, baselineY, plotW, 1f, 0xFF474C56);
        }

        float[] stockVals = series.stockY();
        float[] tunedVals = series.tunedY();
        int count = Math.min(MAX_PLOT_POINTS, Math.min(stockVals.length, tunedVals.length));
        if (count < 2) {
            return;
        }
        for (int i = 0; i < count; i++) {
            plotXs[i] = plotX + plotW * i / (count - 1f);
            plotStockYs[i] = mapY(stockVals[i], series.yMin(), ySpan, plotY, plotH);
            plotTunedYs[i] = mapY(tunedVals[i], series.yMin(), ySpan, plotY, plotH);
        }

        // Anti-aliased GPU area gradient + SDF curves via HiOre 26.74.104+26.2:
        // 1) Smooth trapezoid vertical area gradient under the tuned curve
        ctx.submitAreaGradient(plotXs, plotTunedYs, count, baselineY,
                TUNED_AREA_TOP, TUNED_AREA_BOTTOM);
        // 2) Stock dashed gray baseline
        ctx.submitPolyline(plotXs, plotStockYs, count, STOCK_LINE, 1.5f, 5f, 3.5f);
        // 3) Subtle soft green glow underpass for tuned curve
        ctx.submitPolyline(plotXs, plotTunedYs, count, TUNED_GLOW, 4.2f, 0f, 0f);
        // 4) Crisp bright-green tuned curve on top
        ctx.submitPolyline(plotXs, plotTunedYs, count, TUNED_LINE, 2.0f, 0f, 0f);

        // Interactive hover crosshair, anti-aliased node dots & comparison readout
        if (hoverInside && isInsidePlotHoverArea(hoverMouseX, hoverMouseY)) {
            int idx = sampleIndexForX(hoverMouseX, plotX, plotW, count);
            float hx = plotXs[idx];
            rect(ctx, hx, plotY, 1f, plotH, 0x66E2E8F0);
            ctx.submitCircle(hx, plotStockYs[idx], 2.5f, STOCK_LINE, 0xFFFFFFFF, 1f);
            ctx.submitCircle(hx, plotTunedYs[idx], 3.2f, TUNED_LINE, 0xFFFFFFFF, 1f);
            renderHoverReadout(ctx, series, idx, hx, plotTunedYs[idx],
                    plotX, plotY, plotW, plotH, stockVals[idx], tunedVals[idx]);
        }
    }

    private void renderHoverReadout(IRenderContext ctx, CurveSeries series, int idx,
                                    float hx, float hy, float plotX, float plotY,
                                    float plotW, float plotH, float stockVal, float tunedVal) {
        int count = Math.max(2, series.pointCount());
        float xVal = series.xMin() + (series.xMax() - series.xMin()) * idx / (count - 1f);
        String xUnit = series.xUnit().isEmpty() ? "" : " " + series.xUnit();
        String yUnit = series.yUnit().isEmpty() ? "" : " " + series.yUnit();
        String line0 = formatAxisTick(xVal) + xUnit;
        float delta = tunedVal - stockVal;
        String deltaPart = Math.abs(delta) >= 0.01f
                ? String.format(Locale.ROOT, " (%+.2f)", delta) : "";
        String line1 = GarageTexts.tr("flymetothemcoo.gui.tuning.legend.tuned", "当前")
                + " " + formatAxisTick(tunedVal) + yUnit + deltaPart;
        String line2 = GarageTexts.tr("flymetothemcoo.gui.tuning.legend.stock", "原厂")
                + " " + formatAxisTick(stockVal) + yUnit;

        float contentW = Math.max(textWidth(line0, TypeRole.CAPTION),
                Math.max(textWidth(line1, TypeRole.CAPTION), textWidth(line2, TypeRole.CAPTION)));
        float tipW = Math.min(plotW - 4f, Math.max(76f, contentW + 12f));
        float tipH = 31f;
        float tipX = hx + 7f + tipW <= plotX + plotW ? hx + 7f : Math.max(plotX + 2f, hx - tipW - 7f);
        float tipY = Math.max(plotY + 2f, Math.min(plotY + plotH - tipH - 2f, hy - tipH * 0.5f));

        renderCard(ctx, tipX, tipY, tipW, tipH, TOOLTIP_BG, TOOLTIP_BORDER);
        text(ctx, line0, tipX + 6f, tipY + 2f, TypeRole.CAPTION, TEXT_PRIMARY);
        text(ctx, line1, tipX + 6f, tipY + 11f, TypeRole.CAPTION, TUNED_LINE);
        text(ctx, line2, tipX + 6f, tipY + 20f, TypeRole.CAPTION, STOCK_LINE);
    }

    /** Maps a cursor X position inside the plot onto the nearest sample index in {@code [0, count - 1]}. */
    static int sampleIndexForX(float cursorX, float plotX, float plotW, int count) {
        if (count <= 1 || !(plotW > 0f) || !Float.isFinite(cursorX)) {
            return 0;
        }
        float norm = (cursorX - plotX) / plotW;
        int idx = Math.round(norm * (count - 1));
        return Math.max(0, Math.min(count - 1, idx));
    }

    private static float mapY(float value, float yMin, float ySpan, float plotY, float plotH) {
        float safe = Float.isFinite(value) ? value : yMin;
        float norm = Math.max(0f, Math.min(1f, (safe - yMin) / ySpan));
        return plotY + plotH * (1f - norm);
    }

    private void renderAeroSummaryDiagram(IRenderContext ctx, float x, float y, float w, float h) {
        renderCard(ctx, x, y, w, h, CARD_BG, CARD_BORDER);
        Metrics s = snapshot.stockMetrics();
        Metrics t = snapshot.tunedMetrics();

        // Anti-aliased swept-wing jet silhouette on the left using HiOre SDF polylines
        float cx = x + 44f;
        float cy = y + h * 0.5f;
        int wingColor = t.invertedLiftRatio() >= 0.85f ? ACCENT_SKY : TUNED_LINE;

        // Swept main wing filled & stroked polygon (6-point closed planform)
        vecXs[0] = cx;        vecYs[0] = cy - 13f;
        vecXs[1] = cx + 29f;  vecYs[1] = cy + 2f;
        vecXs[2] = cx + 27f;  vecYs[2] = cy + 7f;
        vecXs[3] = cx;        vecYs[3] = cy + 2f;
        vecXs[4] = cx - 27f;  vecYs[4] = cy + 7f;
        vecXs[5] = cx - 29f;  vecYs[5] = cy + 2f;
        ctx.submitPolygon(vecXs, vecYs, 6, 0x2A000000 | (wingColor & 0xFFFFFF), wingColor, 1.6f);

        // Swept tailplane
        vecXs[0] = cx - 13f;  vecYs[0] = cy + 20f;
        vecXs[1] = cx;        vecYs[1] = cy + 14f;
        vecXs[2] = cx + 13f;  vecYs[2] = cy + 20f;
        ctx.submitPolyline(vecXs, vecYs, 3, AXIS_COLOR, 2.0f, 0f, 0f);

        // Sleek tapered fuselage spine + lift-authority spar glow
        vecXs[0] = cx; vecYs[0] = cy - 25f;
        vecXs[1] = cx; vecYs[1] = cy + 22f;
        ctx.submitPolyline(vecXs, vecYs, 2, TEXT_SECONDARY, 3.0f, 0f, 0f);

        float spanRatio = Math.max(0.28f, Math.min(1f, t.maxLiftG() / 10f));
        float halfSpan = 25f * spanRatio;
        vecXs[0] = cx - halfSpan; vecYs[0] = cy + 2f * spanRatio;
        vecXs[1] = cx;            vecYs[1] = cy - 6f;
        vecXs[2] = cx + halfSpan; vecYs[2] = cy + 2f * spanRatio;
        ctx.submitPolyline(vecXs, vecYs, 3, wingColor, 2.2f, 0f, 0f);
        ctx.submitCircle(cx, cy - 25f, 1.8f, wingColor, 0, 0f);

        // Clean 2-column aero envelope readouts on the right
        float rx = x + 94f;
        float col2 = x + 200f;
        text(ctx, GarageTexts.tr("flymetothemcoo.gui.tuning.aero.summary_title", "固定翼气动包线"),
                rx, y + 6f, TypeRole.CAPTION, TEXT_PRIMARY);

        statPair(ctx, rx, y + 21f,
                GarageTexts.tr("flymetothemcoo.gui.tuning.aero.stall_speed", "失速"),
                String.format(Locale.ROOT, "%.1f m/s", t.stallSpeedMps()),
                TEXT_SECONDARY);
        statPair(ctx, col2, y + 21f,
                GarageTexts.tr("flymetothemcoo.gui.tuning.aero.stall_aoa", "迎角"),
                String.format(Locale.ROOT, "%.1f\u00B0", t.stallAoaDeg()),
                Math.abs(t.stallAoaDeg() - s.stallAoaDeg()) >= 0.2f ? ACCENT_AMBER : TEXT_SECONDARY);
        statPair(ctx, rx, y + 40f,
                GarageTexts.tr("flymetothemcoo.gui.tuning.aero.roll", "滚转"),
                String.format(Locale.ROOT, "%.0f\u00B0/s", t.rollRateDegPerSec()),
                TEXT_SECONDARY);
        statPair(ctx, col2, y + 40f,
                GarageTexts.tr("flymetothemcoo.gui.tuning.aero.pitch", "俯仰"),
                String.format(Locale.ROOT, "%.1f\u00B0/s", t.pitchRateDegPerSec()),
                TEXT_SECONDARY);

        float fuelPct = s.fuelEfficiencyIndex() > 1e-4f
                ? (t.fuelEfficiencyIndex() / s.fuelEfficiencyIndex()) * 100f : 100f;
        String hint = GarageTexts.tr("flymetothemcoo.gui.tuning.aero.summary_hint",
                "燃油效率 %.0f%% · 绿线为当前调校", fuelPct);
        text(ctx, hint, rx, y + 57f, TypeRole.CAPTION, MUTED);
    }

    private void renderChassisDiagram(IRenderContext ctx, float x, float y, float w, float h) {
        renderCard(ctx, x, y, w, h, CARD_BG, CARD_BORDER);
        WheelBalanceSummary wb = snapshot.wheelBalance();

        // Top-down anti-aliased 4-wheel diagram on the left
        float cx = x + 44f;
        float cy = y + h * 0.5f;
        float frontY = cy - 17f;
        float rearY = cy + 17f;
        float halfTrack = 21f;

        // Spine & axles
        vecXs[0] = cx; vecYs[0] = frontY;
        vecXs[1] = cx; vecYs[1] = rearY;
        ctx.submitPolyline(vecXs, vecYs, 2, AXIS_COLOR, 2.0f, 0f, 0f);
        vecXs[0] = cx - halfTrack; vecYs[0] = frontY;
        vecXs[1] = cx + halfTrack; vecYs[1] = frontY;
        ctx.submitPolyline(vecXs, vecYs, 2, AXIS_COLOR, 2.0f, 0f, 0f);
        vecXs[0] = cx - halfTrack; vecYs[0] = rearY;
        vecXs[1] = cx + halfTrack; vecYs[1] = rearY;
        ctx.submitPolyline(vecXs, vecYs, 2, AXIS_COLOR, 2.0f, 0f, 0f);

        // Crisp front nose chevron pointing forward
        vecXs[0] = cx - 6f; vecYs[0] = frontY - 6f;
        vecXs[1] = cx;      vecYs[1] = frontY - 11f;
        vecXs[2] = cx + 6f; vecYs[2] = frontY - 6f;
        ctx.submitPolyline(vecXs, vecYs, 3, MUTED, 1.5f, 0f, 0f);

        int frontAccent = wheelAccent(wb.frontDrivePercent(), wb.rearDrivePercent());
        int rearAccent = wheelAccent(wb.rearDrivePercent(), wb.frontDrivePercent());
        drawWheel(ctx, cx - halfTrack - 4f, frontY - 7f, frontAccent,
                wb.frontDrivePercent() / 100f);
        drawWheel(ctx, cx + halfTrack - 2f, frontY - 7f, frontAccent,
                wb.frontDrivePercent() / 100f);
        drawWheel(ctx, cx - halfTrack - 4f, rearY - 7f, rearAccent,
                wb.rearDrivePercent() / 100f);
        drawWheel(ctx, cx + halfTrack - 2f, rearY - 7f, rearAccent,
                wb.rearDrivePercent() / 100f);

        // Clean 2-column axle readouts on the right
        float rx = x + 94f;
        float col2 = x + 200f;
        text(ctx, GarageTexts.tr("flymetothemcoo.gui.tuning.chassis.front_rear", "前 / 后轴分配"),
                rx, y + 6f, TypeRole.CAPTION, TEXT_PRIMARY);

        String driveValue = wb.hasDrivetrain()
                ? String.format(Locale.ROOT, "%.0f%% / %.0f%%",
                        wb.frontDrivePercent(), wb.rearDrivePercent())
                : GarageTexts.tr("flymetothemcoo.gui.tuning.chassis.drive_default", "默认均衡");
        statPair(ctx, rx, y + 21f,
                GarageTexts.tr("flymetothemcoo.gui.tuning.chassis.drive", "驱动"),
                driveValue,
                wb.hasDrivetrain() ? TUNED_LINE : MUTED);
        statPair(ctx, col2, y + 21f,
                GarageTexts.tr("flymetothemcoo.gui.tuning.chassis.brake", "刹车"),
                String.format(Locale.ROOT, "%.0f%% / %.0f%%", wb.frontBrakePercent(), wb.rearBrakePercent()),
                TEXT_SECONDARY);
        statPair(ctx, rx, y + 40f,
                GarageTexts.tr("flymetothemcoo.gui.tuning.chassis.camber", "外倾"),
                String.format(Locale.ROOT, "%.1f\u00B0 / %.1f\u00B0", wb.frontCamberDeg(), wb.rearCamberDeg()),
                TEXT_SECONDARY);
        statPair(ctx, col2, y + 40f,
                GarageTexts.tr("flymetothemcoo.gui.tuning.chassis.arb", "防倾"),
                String.format(Locale.ROOT, "%.0f / %.0f", wb.frontArbStiffness(), wb.rearArbStiffness()),
                TEXT_SECONDARY);
        String hint = wb.hasDrivetrain()
                ? GarageTexts.tr("flymetothemcoo.gui.tuning.chassis.hint", "绿色高亮为驱动轮")
                : GarageTexts.tr("flymetothemcoo.gui.tuning.chassis.hint_default", "默认均衡驱动");
        text(ctx, hint, rx, y + 57f, TypeRole.CAPTION, MUTED);
    }

    /** Primary drive axle is bright green, the secondary AWD axle is a softer green. */
    private static int wheelAccent(float ownPercent, float otherPercent) {
        if (ownPercent <= 1f) {
            return IDLE_WHEEL;
        }
        return ownPercent < otherPercent ? SOFT_DRIVE_GREEN : TUNED_LINE;
    }

    private void drawWheel(IRenderContext ctx, float x, float y, int accent, float fillRatio) {
        ctx.submitSdfRect(rect(x, y, 6f, 14f), 0xFF15171A, 2f, 0f);
        ctx.submitSdfRect(rect(x, y, 6f, 14f), accent, 2f, 1f);
        float ratio = Math.max(0f, Math.min(1f, fillRatio));
        if (ratio > 0.01f && accent != IDLE_WHEEL) {
            float fillHeight = Math.max(2f, 10f * ratio);
            ctx.submitSdfRect(rect(x + 1.5f, y + 2f + (10f - fillHeight), 3f, fillHeight),
                    accent, 1f, 0f);
        }
    }

    private void statPair(IRenderContext ctx, float x, float y, String label, String value, int valueColor) {
        text(ctx, label, x, y, TypeRole.CAPTION, MUTED);
        text(ctx, value, x + 28f, y, TypeRole.CAPTION, valueColor);
    }

    private void renderCard(IRenderContext ctx, float x, float y, float w, float h,
                            int bg, int border) {
        roundedPanel(ctx, x, y, w, h, CARD_RADIUS, bg, border);
    }

    private static int deltaColor(float delta, boolean higherIsBetter, float epsilon) {
        if (!Float.isFinite(delta) || Math.abs(delta) < epsilon) {
            return MUTED;
        }
        boolean improved = higherIsBetter ? delta > 0f : delta < 0f;
        return improved ? DELTA_GOOD : DELTA_BAD;
    }

    private static String formatAxisTick(float v) {
        if (!Float.isFinite(v)) {
            return "0";
        }
        float abs = Math.abs(v);
        if (abs >= 100f || Math.abs(v - Math.round(v)) < 0.05f) {
            return String.format(Locale.ROOT, "%.0f", v);
        }
        if (abs >= 10f) {
            return String.format(Locale.ROOT, "%.1f", v);
        }
        return String.format(Locale.ROOT, "%.2f", v);
    }
}
