package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.core.input.PressGate;
import dev.hiore.components.ComponentContext;
import dev.hiore.core.anim.Spring;
import dev.hiore.components.IconKey;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.TypeRole;

/**
 * Centered unified full-capsule bottom Action Dock matching the top navigation bar.
 *
 * <p>Exact mathematical concentricity: outer capsule {@code 398×44} ({@code R=22}), uniform
 * {@code 5px} padding on all four edges, inner circular buttons {@code 34×34} ({@code R=17}).
 * The hero button transitions between titanium and coral on server confirmation.</p>
 */
final class ShowroomDock extends GarageWidget {
    static final float TOOL_ICON = 14f;
    static final float HERO_ICON = 13f;
    static final float PAD = 5f;
    static final float ICON_BTN = 34f;
    static final float ICON_GAP = 6f;
    static final float HERO_W = 136f;
    static final float HERO_H = 34f;
    static final float HERO_GAP = 12f;
    static final float DOCK_W = PAD + (3 * ICON_BTN + 2 * ICON_GAP) + HERO_GAP
            + HERO_W + HERO_GAP + (3 * ICON_BTN + 2 * ICON_GAP) + PAD;
    static final float DOCK_H = PAD + ICON_BTN + PAD;
    static final float DOCK_X = (VehicleGarageScreen.SCENE_WIDTH - DOCK_W) * 0.5f;
    static final float DOCK_Y = 382f;

    private static final int INDEX_CATALOG = 0;
    private static final int INDEX_FAVORITES = 1;
    private static final int INDEX_STATS = 2;
    private static final int INDEX_HERO = 3;
    private static final int INDEX_TUNING = 4;
    private static final int INDEX_APPEARANCE = 5;
    private static final int INDEX_MAINTENANCE = 6;
    private static final int SLOT_COUNT = 7;

    private final VehicleGarageScreen screen;
    private final PressGate pressGate = new PressGate();
    private int hovered = -1;
    private int pressed = -1;
    private boolean canSummon;
    private boolean canStore;
    private final Spring hero = new Spring();
    private final Spring hover = new Spring();
    private boolean ready;
    private float glint;
    private boolean tuningEnabled;
    private boolean appearanceEnabled;

    ShowroomDock(VehicleGarageScreen screen, ComponentContext context) {
        super(context);
        this.screen = screen;
        style().position(LayoutStyle.Position.ABSOLUTE)
                .left(DOCK_X).top(DOCK_Y).width(DOCK_W).height(DOCK_H);
    }

    void setState(boolean canSummon, boolean canStore, boolean tuningEnabled,
                  boolean appearanceEnabled) {
        this.canSummon = canSummon;
        if (!ready || context.theme().reducedMotion()) {
            hero.snap(canStore ? 1f : 0f);
        } else if (this.canStore != canStore) {
            hero.setTarget(canStore ? 1f : 0f);
            glint = 1f;
        }
        ready = true;
        this.canStore = canStore;
        this.tuningEnabled = tuningEnabled;
        this.appearanceEnabled = appearanceEnabled;
    }

    static float slotLeft(int index) {
        float leftGroupW = 3 * ICON_BTN + 2 * ICON_GAP;
        float heroLeft = PAD + leftGroupW + HERO_GAP;
        return switch (index) {
            case INDEX_CATALOG -> PAD;
            case INDEX_FAVORITES -> PAD + ICON_BTN + ICON_GAP;
            case INDEX_STATS -> PAD + 2 * (ICON_BTN + ICON_GAP);
            case INDEX_HERO -> heroLeft;
            case INDEX_TUNING -> heroLeft + HERO_W + HERO_GAP;
            case INDEX_APPEARANCE -> heroLeft + HERO_W + HERO_GAP + (ICON_BTN + ICON_GAP);
            case INDEX_MAINTENANCE -> heroLeft + HERO_W + HERO_GAP + 2 * (ICON_BTN + ICON_GAP);
            default -> 0f;
        };
    }

    private float slotWidth(int index) {
        return index == INDEX_HERO ? HERO_W : ICON_BTN;
    }

    private boolean isEnabled(int index) {
        return switch (index) {
            case INDEX_HERO -> canStore || canSummon;
            case INDEX_TUNING -> tuningEnabled;
            case INDEX_APPEARANCE -> appearanceEnabled;
            default -> true;
        };
    }

    private int hitIndex(float x, float y) {
        float lx = x - bounds().x();
        float ly = y - bounds().y();
        if (ly < 0f || ly > DOCK_H) {
            return -1;
        }
        for (int i = 0; i < SLOT_COUNT; i++) {
            float sx = slotLeft(i);
            float sw = slotWidth(i);
            if (lx >= sx && lx <= sx + sw && ly >= PAD && ly <= PAD + ICON_BTN) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public boolean contains(float x, float y) {
        return x >= bounds().x() && x <= bounds().right()
                && y >= bounds().y() && y <= bounds().bottom();
    }

    @Override
    public void setHovered(boolean hovered) {
        super.setHovered(hovered);
        if (!hovered) {
            this.hovered = -1;
        }
    }

    @Override
    public boolean pointerMove(float x, float y) {
        hovered = hitIndex(x, y);
        return false;
    }

    @Override
    public boolean pointerDown(float x, float y) {
        int hit = hitIndex(x, y);
        pressed = hit;
        return pressGate.pointerDown(hit >= 0 && isEnabled(hit));
    }

    @Override
    public boolean pointerUp(float x, float y) {
        int hit = hitIndex(x, y);
        int origin = pressed;
        pressed = -1;
        if (!pressGate.pointerUp(hit >= 0 && hit == origin && isEnabled(hit))) {
            return false;
        }
        playClick();
        switch (hit) {
            case INDEX_CATALOG -> screen.openAllVehicles();
            case INDEX_FAVORITES -> screen.openFavorites();
            case INDEX_STATS -> screen.openStats();
            case INDEX_HERO -> {
                if (!context.theme().reducedMotion()) glint = 1f;
                if (canStore) {
                    screen.storeSelected();
                } else if (canSummon) {
                    screen.summonSelected();
                }
            }
            case INDEX_TUNING -> screen.openTuningFromWarehouse();
            case INDEX_APPEARANCE -> screen.openAppearanceFromWarehouse();
            case INDEX_MAINTENANCE -> screen.openMaintenance();
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        float bx = bounds().x();
        float by = bounds().y();
        surface(ctx, bx, by, DOCK_W, DOCK_H, GarageMaterials.FLOATING);

        drawIconPill(ctx, bx, by, INDEX_CATALOG, GarageIcons.CATALOG, MoonlightTheme.TEXT_PRIMARY);
        drawIconPill(ctx, bx, by, INDEX_FAVORITES, GarageIcons.STAR_FILLED,
                MoonlightTheme.TELEMETRY_AMBER);
        drawIconPill(ctx, bx, by, INDEX_STATS, GarageIcons.STATS, MoonlightTheme.TEXT_PRIMARY);

        drawHero(ctx, bx, by);

        drawIconPill(ctx, bx, by, INDEX_TUNING, GarageIcons.TUNING, MoonlightTheme.TEXT_PRIMARY);
        drawIconPill(ctx, bx, by, INDEX_APPEARANCE, GarageIcons.APPEARANCE,
                MoonlightTheme.TEXT_PRIMARY);
        drawIconPill(ctx, bx, by, INDEX_MAINTENANCE, GarageIcons.MAINTENANCE,
                MoonlightTheme.TEXT_PRIMARY);
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        if (hovered < 0 || hovered == INDEX_HERO || !isEnabled(hovered)) {
            return;
        }
        String tooltip = switch (hovered) {
            case INDEX_CATALOG -> GarageTexts.tr("flymetothemcoo.gui.dock.catalog", "全部载具");
            case INDEX_FAVORITES -> GarageTexts.tr("flymetothemcoo.gui.dock.favorites", "收藏");
            case INDEX_STATS -> GarageTexts.tr("flymetothemcoo.gui.dock.stats", "统计");
            case INDEX_TUNING -> GarageTexts.tr("flymetothemcoo.gui.dock.tuning", "改装");
            case INDEX_APPEARANCE -> GarageTexts.tr("flymetothemcoo.gui.dock.appearance", "幻化");
            case INDEX_MAINTENANCE -> GarageTexts.tr("flymetothemcoo.gui.dock.maintenance", "维护");
            default -> "";
        };
        if (tooltip.isEmpty()) {
            return;
        }
        float tw = textWidth(tooltip, TypeRole.CAPTION) + 14f;
        float th = 18f;
        float cx = bounds().x() + slotLeft(hovered) + ICON_BTN * 0.5f;
        float ty = bounds().y() - th - 6f;
        ctx.submitSdfRect(rect(cx - tw * 0.5f, ty, tw, th), 0xF0101016, 9f, 0f);
        textCentered(ctx, tooltip, cx, ty + (th - TypeRole.CAPTION.lineHeight()) * 0.5f,
                TypeRole.CAPTION, MoonlightTheme.TEXT_PRIMARY);
    }

    private void drawIconPill(IRenderContext ctx, float bx, float by, int index, IconKey icon,
                              int activeTint) {
        float sx = bx + slotLeft(index);
        float sy = by + PAD;
        boolean enabled = isEnabled(index);
        boolean hot = enabled && hovered == index;
        if (hot) {
            ctx.submitSdfRect(rect(sx, sy, ICON_BTN, ICON_BTN), 0x26FFFFFF, ICON_BTN * 0.5f, 0f);
        }
        int iconColor = !enabled ? 0x5571717A
                : hot ? activeTint : MoonlightTheme.TEXT_SECONDARY;
        float iconSize = TOOL_ICON;
        GarageIcons.draw(ctx, icon, sx + (ICON_BTN - iconSize) * 0.5f,
                sy + (ICON_BTN - iconSize) * 0.5f, iconSize, iconColor);
    }

    @Override
    public void update(float dt) {
        boolean reduce = context.theme().reducedMotion();
        hover.setTarget(hovered == INDEX_HERO && isEnabled(INDEX_HERO) ? 1f : 0f);
        hover.advance(dt, reduce ? 0 : 190);
        hero.advance(dt, reduce ? 0 : 350);
        glint = reduce ? 0f : Math.max(0f, glint - dt / 0.3f);
        super.update(dt);
    }

    private void drawHero(IRenderContext ctx, float bx, float by) {
        float sx = bx + slotLeft(INDEX_HERO);
        float sy = by + PAD;
        boolean enabled = isEnabled(INDEX_HERO);
        float t = Math.clamp(hero.value(), 0f, 1f);
        float shimmer = Math.max(0f, glint * 0.74f + hover.value() * 0.18f);
        if (enabled) {
            surface(ctx, sx, sy, HERO_W, HERO_H, GarageMaterials.SELECTED);
            if (t > 0f) {
                ctx.pushOpacity(t);
                try {
                    surface(ctx, sx, sy, HERO_W, HERO_H, GarageMaterials.STORE);
                } finally {
                    ctx.popOpacity();
                }
            }
            if (shimmer > 0f) {
                ctx.pushOpacity(shimmer);
                try {
                    surface(ctx, sx, sy, HERO_W, HERO_H, GarageMaterials.PEARL);
                } finally {
                    ctx.popOpacity();
                }
            }
        } else {
            surface(ctx, sx, sy, HERO_W, HERO_H, GarageMaterials.TRACK);
        }
        // Only the server-confirmed state moves the label and changes the action.
        boolean storing = t >= 0.5f;
        int fg = !enabled ? TEXT_DISABLED : storing ? WHITE : MoonlightTheme.TEXT_ON_TITANIUM;
        float amount = Math.abs(t * 2f - 1f);
        float offset = (storing ? 1f : -1f) * (1f - amount) * 5f;
        String label = storing
                ? GarageTexts.tr("flymetothemcoo.gui.store", "收纳载具")
                : GarageTexts.tr("flymetothemcoo.gui.summon", "召唤载具");
        float start = sx + (HERO_W - 19f - textWidth(label, TypeRole.LABEL)) * 0.5f;
        ctx.pushOpacity(amount);
        try {
            GarageIcons.draw(ctx, storing ? GarageIcons.STORE : GarageIcons.SUMMON,
                    start, sy + (HERO_H - HERO_ICON) * 0.5f + offset, HERO_ICON, fg);
            text(ctx, label, start + 19f, centeredTop(sy, HERO_H, TypeRole.LABEL) + offset, TypeRole.LABEL, fg);
        } finally {
            ctx.popOpacity();
        }
    }
}
