package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.gui.preview.GarageGameObjectRenderer;
import dev.flymetothemcoo.adapter262.client.net.ClientPackLangOverlay;
import dev.flymetothemcoo.core.VehicleToggle;
import dev.flymetothemcoo.core.input.PressGate;
import dev.flymetothemcoo.core.net.VehicleViews.DefView;
import dev.flymetothemcoo.core.net.VehicleViews.InstView;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.TypeRole;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure marquee helper + Moonlight showroom card header/spec widgets used inside
 * {@code ShowroomCard.vue} slots.
 */
final class GarageStatusPanel extends GarageWidget {
    static final float TITLE_MAX_WIDTH = 202f;
    static final float MARQUEE_SPEED_PX_PER_SEC = 18.0f;
    static final float MARQUEE_PAUSE_SECONDS = 1.6f;
    static final float MARQUEE_GAP_PX = 36.0f;
    private static final float TITLE_CLIP_TOP_OFFSET = 2f;
    private static final float TITLE_CLIP_HEIGHT = 26f;

    private final GarageGameObjectRenderer nativeScissors;
    private final Rect2f titleClip = new Rect2f();
    private final PressGate starGate = new PressGate();
    private DefView def;
    private InstView instance;
    private boolean favorite;
    private boolean starHovered;
    private Runnable onToggleFavorite;
    private String lastTitleText = "";
    private long marqueeStartNanos = System.nanoTime();

    GarageStatusPanel(ComponentContext context) {
        super(context);
        this.nativeScissors = context.gameObjectRenderer()
                instanceof GarageGameObjectRenderer renderer ? renderer : null;
        style().height(48f).flexShrink(0f);
    }

    void setOnToggleFavorite(Runnable action) {
        this.onToggleFavorite = action;
    }

    void setState(DefView def, InstView instance, boolean favorite) {
        this.def = def;
        this.instance = instance;
        this.favorite = favorite;
    }

    /** Row definitions shared by {@link WarehouseTabBuilder}. */
    static List<ToggleRow> buildRows(DefView def) {
        List<ToggleRow> rows = new ArrayList<>();
        if (def != null && def.hasAfterburner()) {
            rows.add(new ToggleRow(VehicleToggle.AFTERBURNER,
                    GarageTexts.tr("flymetothemcoo.gui.toggle.afterburner", "加力模式"), 0f));
        }
        rows.add(new ToggleRow(VehicleToggle.LOW_FUEL_ALERT,
                GarageTexts.tr("flymetothemcoo.gui.toggle.low_fuel", "低燃料警报"), 0f));
        rows.add(new ToggleRow(VehicleToggle.LOW_HEALTH_ALERT,
                GarageTexts.tr("flymetothemcoo.gui.toggle.low_health", "低耐久警报"), 0f));
        return List.copyOf(rows);
    }

    private boolean hitStar(float x, float y) {
        if (def == null) {
            return false;
        }
        float sx = bounds().right() - 22f;
        float sy = bounds().y() + 2f;
        return x >= sx && x <= sx + 22f && y >= sy && y <= sy + 22f;
    }

    @Override
    public boolean contains(float x, float y) {
        return hitStar(x, y);
    }

    @Override
    public void setHovered(boolean hovered) {
        super.setHovered(hovered);
        if (!hovered) {
            starHovered = false;
        }
    }

    @Override
    public boolean pointerMove(float x, float y) {
        starHovered = hitStar(x, y);
        return false;
    }

    @Override
    public boolean pointerDown(float x, float y) {
        return starGate.pointerDown(hitStar(x, y));
    }

    @Override
    public boolean pointerUp(float x, float y) {
        if (!starGate.pointerUp(hitStar(x, y)) || onToggleFavorite == null) {
            return false;
        }
        onToggleFavorite.run();
        return true;
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        float x = bounds().x();
        float y = bounds().y();
        float w = bounds().width();
        if (def == null) {
            title(ctx, GarageTexts.tr("flymetothemcoo.gui.warehouse.no_vehicle",
                    "暂无可管理的载具"), x, y + 6f, MoonlightTheme.TEXT_DISABLED);
            return;
        }

        // Title clipped cleanly to the left of the star icon.
        float titleMax = Math.max(80f, w - 30f);
        renderTitle(ctx, ClientPackLangOverlay.resolve(def.nameKey(), def.name()),
                x + 1f, y, titleMax);

        // Favorite star pill top-right.
        float sx = bounds().right() - 22f;
        float sy = y + 2f;
        if (starHovered) {
            ctx.submitSdfRect(rect(sx, sy, 22f, 22f), 0x26BBCFE5, 11f, 0f);
        }
        GarageIcons.draw(ctx, favorite ? GarageIcons.STAR_FILLED : GarageIcons.STAR_EMPTY,
                sx + 4f, sy + 4f, 14f,
                favorite ? MoonlightTheme.TELEMETRY_AMBER
                        : starHovered ? MoonlightTheme.TEXT_PRIMARY : MoonlightTheme.TEXT_MUTED);

        // Second row: AIR/GROUND capsule + Live State pulse badge.
        float badgeY = y + 28f;
        boolean ground = "GROUND".equals(def.type());
        String typeText = ground
                ? GarageTexts.tr("flymetothemcoo.gui.filter.ground", "地面载具")
                : GarageTexts.tr("flymetothemcoo.gui.filter.air", "飞行载具");
        int typeColor = ground ? MoonlightTheme.TELEMETRY_GREEN : MoonlightTheme.TELEMETRY_SILVER;
        float typeW = textWidth(typeText, TypeRole.CAPTION) + 12f;
        ctx.submitSdfRect(rect(x, badgeY, typeW, 15f),
                0x20000000 | (typeColor & 0xFFFFFF), 7.5f, 0f);
        ctx.submitSdfRect(rect(x, badgeY, typeW, 15f),
                0x44000000 | (typeColor & 0xFFFFFF), 7.5f, 1f);
        textCentered(ctx, typeText, x + typeW * 0.5f, badgeY + 3.5f, TypeRole.CAPTION, typeColor);

        String stateText;
        int stateColor;
        if (instance == null) {
            stateText = GarageTexts.tr("flymetothemcoo.gui.showroom.status.locked", "未拥有");
            stateColor = MoonlightTheme.TELEMETRY_AMBER;
        } else if ("ACTIVE".equals(instance.state()) || "ACTIVE_DISABLED".equals(instance.state())) {
            stateText = GarageTexts.tr("flymetothemcoo.gui.showroom.status.active", "已召唤");
            stateColor = MoonlightTheme.TELEMETRY_GREEN;
        } else {
            stateText = GarageTexts.tr("flymetothemcoo.gui.showroom.status.stored", "停放中");
            stateColor = MoonlightTheme.TEXT_SECONDARY;
        }
        float sxBadge = x + typeW + 6f;
        float stateW = textWidth(stateText, TypeRole.CAPTION) + 20f;
        ctx.submitSdfRect(rect(sxBadge, badgeY, stateW, 15f), 0x18FFFFFF, 7.5f, 0f);
        ctx.submitCircle(sxBadge + 7f, badgeY + 7.5f, 2.3f, stateColor, 0, 0f);
        text(ctx, stateText, sxBadge + 13f, badgeY + 3.5f, TypeRole.CAPTION, stateColor);
    }

    private void renderTitle(IRenderContext ctx, String name, float x, float y, float maxWidth) {
        if (name == null || name.isEmpty()) {
            return;
        }
        if (!name.equals(lastTitleText)) {
            lastTitleText = name;
            marqueeStartNanos = System.nanoTime();
        }
        float width = titleWidth(name);
        if (width <= maxWidth) {
            title(ctx, name, x, y + 3f, MoonlightTheme.TEXT_PRIMARY);
            return;
        }
        float elapsedSeconds = Math.max(0f, (System.nanoTime() - marqueeStartNanos) * 1.0E-9f);
        float offset = marqueeOffset(width, maxWidth, elapsedSeconds);
        float cycle = width + MARQUEE_GAP_PX;
        titleClip.set(x, y + TITLE_CLIP_TOP_OFFSET, maxWidth, TITLE_CLIP_HEIGHT);
        boolean nativeScissor = nativeScissors != null
                && nativeScissors.pushNativeScissor(titleClip);
        if (!nativeScissor) {
            ctx.pushClip(titleClip);
        }
        try {
            title(ctx, name, x - offset, y + 3f, MoonlightTheme.TEXT_PRIMARY);
            if (x - offset + cycle < x + maxWidth) {
                title(ctx, name, x - offset + cycle, y + 3f, MoonlightTheme.TEXT_PRIMARY);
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
