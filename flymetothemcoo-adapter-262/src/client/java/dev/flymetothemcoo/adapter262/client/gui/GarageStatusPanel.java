package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.gui.preview.GarageGameObjectRenderer;
import dev.flymetothemcoo.adapter262.client.net.ClientPackLangOverlay;
import dev.flymetothemcoo.core.gui.GarageViewLogic;
import dev.flymetothemcoo.core.net.VehicleViews.DefView;
import dev.flymetothemcoo.core.net.VehicleViews.InstView;
import dev.flymetothemcoo.core.VehicleToggle;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.TypeRole;
import java.util.ArrayList;
import java.util.List;

/**
 * Right-hand 205-wide status column of the warehouse page: title, description, performance
 * summary, health/fuel gauges and toggle labels. Interactive widgets are layered on top by
 * {@link WarehouseTabBuilder}.
 *
 * <p>All drawing coordinates are local to this widget's bounds so the panel can sit anywhere in
 * the page without being clipped or drifting into the title bar.</p>
 */
final class GarageStatusPanel extends GarageWidget {
    static final float X = 574f;
    static final float Y = 6f;
    static final float WIDTH = 205f;
    static final float HEIGHT = 373f;
    static final float TITLE_MAX_WIDTH = 202f;
    static final float MARQUEE_SPEED_PX_PER_SEC = 18.0f;
    static final float MARQUEE_PAUSE_SECONDS = 1.6f;
    static final float MARQUEE_GAP_PX = 36.0f;
    private static final float TRACK_WIDTH = 202f;
    private static final float TRACK_HEIGHT = 5f;
    private static final float TITLE_CLIP_TOP_OFFSET = 2f;
    private static final float TITLE_CLIP_HEIGHT = 30f;

    private final GarageGameObjectRenderer nativeScissors;
    private final Rect2f titleClip = new Rect2f();
    private DefView def;
    private InstView instance;
    private List<ToggleRow> rows = List.of();
    private String lastTitleText = "";
    private long marqueeStartNanos = System.nanoTime();

    GarageStatusPanel(ComponentContext context) {
        super(context);
        this.nativeScissors = context.gameObjectRenderer()
                instanceof GarageGameObjectRenderer renderer ? renderer : null;
        style().position(LayoutStyle.Position.ABSOLUTE)
                .left(X).top(Y).width(WIDTH).height(HEIGHT);
    }

    void setState(DefView def, InstView instance) {
        this.def = def;
        this.instance = instance;
        this.rows = buildRows(def);
    }

    List<ToggleRow> rows() {
        return rows;
    }

    /** Row offsets are local to this panel (page offset 6 must be added by the caller). */
    static List<ToggleRow> buildRows(DefView def) {
        List<ToggleRow> rows = new ArrayList<>();
        float y = 231f;
        if (def != null && def.hasAfterburner()) {
            rows.add(new ToggleRow(VehicleToggle.AFTERBURNER,
                    GarageTexts.tr("flymetothemcoo.gui.toggle.afterburner", "加力模式"), y));
            y += 26f;
        }
        rows.add(new ToggleRow(VehicleToggle.LOW_FUEL_ALERT,
                GarageTexts.tr("flymetothemcoo.gui.toggle.low_fuel", "低燃料警报"), y));
        y += 28f;
        rows.add(new ToggleRow(VehicleToggle.LOW_HEALTH_ALERT,
                GarageTexts.tr("flymetothemcoo.gui.toggle.low_health", "低耐久警报"), y));
        return List.copyOf(rows);
    }

    @Override
    public boolean contains(float x, float y) {
        return false;
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        float x = bounds().x();
        float y = bounds().y();
        if (def == null) {
            title(ctx, GarageTexts.tr("flymetothemcoo.gui.warehouse.no_vehicle",
                    "暂无可管理的载具"), x, y, TEXT_DISABLED);
            return;
        }
        renderTitle(ctx, ClientPackLangOverlay.resolve(def.nameKey(), def.name()), x, y);

        String description = ClientPackLangOverlay.resolve(def.description());
        if (description == null || description.isBlank()) {
            description = GarageTexts.tr("flymetothemcoo.gui.no_description", "暂无简介");
        }
        drawWrapped(ctx, description, x, y + 39f, WIDTH, 2, TEXT_SECONDARY);

        text(ctx, GarageTexts.tr("flymetothemcoo.gui.warehouse.max_speed", "最大速度") + "  "
                + Math.round(def.maxSpeed()) + " "
                + GarageTexts.tr("flymetothemcoo.gui.warehouse.per_second", "格/秒"),
                x, y + 70f, TypeRole.BODY, TEXT_SECONDARY);
        text(ctx, GarageTexts.tr("flymetothemcoo.gui.warehouse.max_altitude", "最大高度")
                + "  " + def.maxAltitude(), x, y + 83f, TypeRole.BODY, TEXT_SECONDARY);
        text(ctx, GarageTexts.tr("flymetothemcoo.gui.warehouse.health", "载具耐久")
                + "  " + Math.round(def.maxHealth()), x, y + 96f,
                TypeRole.BODY, TEXT_SECONDARY);

        float health = instance == null ? 0f : instance.health();
        float maxHealth = instance == null ? def.maxHealth() : instance.maxHealth();
        float fuel = instance == null ? 0f : instance.fuel();
        float maxFuel = instance == null ? 100f : instance.maxFuel();
        text(ctx, GarageTexts.tr("flymetothemcoo.gui.warehouse.health_remaining", "剩余耐久"),
                x, y + 138f, TypeRole.LABEL, TEXT_SECONDARY);
        String healthValue = Math.round(health) + " / " + Math.round(maxHealth);
        text(ctx, healthValue, x + TRACK_WIDTH - textWidth(healthValue, TypeRole.LABEL),
                y + 138f, TypeRole.LABEL, TEXT_SECONDARY);
        gauge(ctx, x, y + 160f, GarageViewLogic.ratio(health, maxHealth), 0xFF3C8527);
        text(ctx, GarageTexts.tr("flymetothemcoo.gui.warehouse.fuel_remaining", "剩余燃料"),
                x, y + 175f, TypeRole.LABEL, TEXT_SECONDARY);
        String fuelValue = Math.round(fuel) + " / " + Math.round(maxFuel);
        text(ctx, fuelValue, x + TRACK_WIDTH - textWidth(fuelValue, TypeRole.LABEL),
                y + 175f, TypeRole.LABEL, TEXT_SECONDARY);
        gauge(ctx, x, y + 197f, GarageViewLogic.ratio(fuel, maxFuel), 0xFFE0A020);

        for (ToggleRow row : rows) {
            text(ctx, row.label(), x, y + row.y() + 1f, TypeRole.LABEL, TEXT_SECONDARY);
        }
    }

    private void gauge(IRenderContext ctx, float x, float y, float ratio, int fill) {
        rect(ctx, x, y, TRACK_WIDTH, TRACK_HEIGHT, 0xFF141415);
        rect(ctx, x + 1f, y + 1f, TRACK_WIDTH - 2f, TRACK_HEIGHT - 2f, 0xFF4F4F4F);
        float width = (TRACK_WIDTH - 2f) * Math.max(0f, Math.min(1f, ratio));
        if (width > 0f) {
            rect(ctx, x + 1f, y + 1f, width, TRACK_HEIGHT - 2f, fill);
        }
    }

    private void drawWrapped(IRenderContext ctx, String text, float x, float y, float maxWidth,
                             int maxLines, int color) {
        if (text == null || text.isEmpty()) {
            return;
        }
        String remaining = text;
        for (int line = 0; line < maxLines && !remaining.isEmpty(); line++) {
            int fit = fittingPrefix(remaining, maxWidth);
            if (fit <= 0) {
                break;
            }
            String part = remaining.substring(0, fit).strip();
            text(ctx, part, x, y + line * TypeRole.BODY.lineHeight(), TypeRole.BODY, color);
            remaining = remaining.substring(fit).strip();
        }
    }

    private int fittingPrefix(String value, float maxWidth) {
        int fit = 0;
        while (fit < value.length()
                && textWidth(value.substring(0, fit + 1), TypeRole.BODY) <= maxWidth) {
            fit++;
        }
        return fit;
    }

    private void renderTitle(IRenderContext ctx, String name, float x, float y) {
        if (name == null || name.isEmpty()) {
            return;
        }
        if (!name.equals(lastTitleText)) {
            lastTitleText = name;
            marqueeStartNanos = System.nanoTime();
        }
        float width = titleWidth(name);
        if (width <= TITLE_MAX_WIDTH) {
            title(ctx, name, x, y + 5f, TEXT_PRIMARY);
            return;
        }
        float elapsedSeconds = Math.max(0f, (System.nanoTime() - marqueeStartNanos) * 1.0E-9f);
        float offset = marqueeOffset(width, TITLE_MAX_WIDTH, elapsedSeconds);
        float cycle = width + MARQUEE_GAP_PX;
        titleClip.set(x, y + TITLE_CLIP_TOP_OFFSET, TITLE_MAX_WIDTH, TITLE_CLIP_HEIGHT);
        boolean nativeScissor = nativeScissors != null
                && nativeScissors.pushNativeScissor(titleClip);
        if (!nativeScissor) {
            ctx.pushClip(titleClip);
        }
        try {
            title(ctx, name, x - offset, y + 5f, TEXT_PRIMARY);
            if (x - offset + cycle < x + TITLE_MAX_WIDTH) {
                title(ctx, name, x - offset + cycle, y + 5f, TEXT_PRIMARY);
            }
        } finally {
            if (nativeScissor) {
                nativeScissors.popNativeScissor();
            } else {
                ctx.popClip();
            }
        }
    }

    /**
     * Pure marquee offset for oversized vehicle titles: pauses briefly at the start so the head of
     * the name is easy to read, then scrolls smoothly at a slow constant speed and loops cleanly.
     */
    static float marqueeOffset(float textWidth, float viewportWidth, float elapsedSeconds) {
        if (!Float.isFinite(textWidth) || !Float.isFinite(viewportWidth)
                || !Float.isFinite(elapsedSeconds) || textWidth <= viewportWidth
                || elapsedSeconds <= 0f) {
            return 0f;
        }
        float cycle = textWidth + MARQUEE_GAP_PX;
        float moveSeconds = cycle / MARQUEE_SPEED_PX_PER_SEC;
        float totalSeconds = MARQUEE_PAUSE_SECONDS + moveSeconds;
        float phase = elapsedSeconds % totalSeconds;
        if (phase <= MARQUEE_PAUSE_SECONDS) {
            return 0f;
        }
        return (phase - MARQUEE_PAUSE_SECONDS) * MARQUEE_SPEED_PX_PER_SEC;
    }

    record ToggleRow(VehicleToggle toggle, String label, float y) {
    }
}