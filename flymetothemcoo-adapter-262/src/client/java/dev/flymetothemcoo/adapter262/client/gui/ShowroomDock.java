package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.core.input.PressGate;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.IconKey;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.TypeRole;

/**
 * Centered unified full-capsule bottom Action Dock matching the top navigation bar.
 *
 * <p>Uses exact concentric geometry: outer capsule height {@code 44px} ({@code R=22}), padding
 * {@code 5px}, inner circular icon buttons {@code 34×34} ({@code R=17}). Hovering an icon displays
 * a crisp floating acrylic tooltip pill above the dock.</p>
 */
final class ShowroomDock extends GarageWidget {
    static final float DOCK_W = 420f;
    static final float DOCK_H = 44f;
    static final float DOCK_X = (VehicleGarageScreen.SCENE_WIDTH - DOCK_W) * 0.5f;
    static final float DOCK_Y = 382f;

    private static final float DOCK_RADIUS = 22f;
    private static final float PAD = 5f;
    private static final float ICON_BTN = 34f;
    private static final float ICON_GAP = 6f;
    private static final float HERO_W = 140f;
    private static final float HERO_H = 34f;
    private static final float HERO_GAP = 14f;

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
        this.canStore = canStore;
        this.tuningEnabled = tuningEnabled;
        this.appearanceEnabled = appearanceEnabled;
    }

    private float slotLeft(int index) {
        float leftGroupW = 3 * ICON_BTN + 2 * ICON_GAP;
        float heroLeft = (DOCK_W - HERO_W) * 0.5f;
        return switch (index) {
            case INDEX_CATALOG -> heroLeft - HERO_GAP - leftGroupW;
            case INDEX_FAVORITES -> heroLeft - HERO_GAP - leftGroupW + (ICON_BTN + ICON_GAP);
            case INDEX_STATS -> heroLeft - HERO_GAP - ICON_BTN;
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
        switch (hit) {
            case INDEX_CATALOG -> screen.openAllVehicles();
            case INDEX_FAVORITES -> screen.openFavorites();
            case INDEX_STATS -> screen.openStats();
            case INDEX_HERO -> {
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
        ctx.submitSdfRect(rect(bx, by, DOCK_W, DOCK_H),
                MoonlightTheme.BG_GLASS, DOCK_RADIUS, 0f);
        ctx.submitSdfRect(rect(bx, by, DOCK_W, DOCK_H),
                MoonlightTheme.BORDER_GLASS, DOCK_RADIUS, 1f);

        drawIconPill(ctx, bx, by, INDEX_CATALOG, GarageIcons.CATALOG,
                GarageTexts.tr("flymetothemcoo.gui.dock.catalog", "全部载具"),
                MoonlightTheme.TEXT_PRIMARY);
        drawIconPill(ctx, bx, by, INDEX_FAVORITES, GarageIcons.STAR_FILLED,
                GarageTexts.tr("flymetothemcoo.gui.dock.favorites", "收藏"),
                MoonlightTheme.TELEMETRY_AMBER);
        drawIconPill(ctx, bx, by, INDEX_STATS, GarageIcons.STATS,
                GarageTexts.tr("flymetothemcoo.gui.dock.stats", "统计"),
                MoonlightTheme.TEXT_PRIMARY);

        drawHero(ctx, bx, by);

        drawIconPill(ctx, bx, by, INDEX_TUNING, GarageIcons.TUNING,
                GarageTexts.tr("flymetothemcoo.gui.dock.tuning", "改装"),
                MoonlightTheme.TEXT_PRIMARY);
        drawIconPill(ctx, bx, by, INDEX_APPEARANCE, GarageIcons.APPEARANCE,
                GarageTexts.tr("flymetothemcoo.gui.dock.appearance", "幻化"),
                MoonlightTheme.TEXT_PRIMARY);
        drawIconPill(ctx, bx, by, INDEX_MAINTENANCE, GarageIcons.MAINTENANCE,
                GarageTexts.tr("flymetothemcoo.gui.dock.maintenance", "维护"),
                MoonlightTheme.TEXT_PRIMARY);
    }

    private void drawIconPill(IRenderContext ctx, float bx, float by, int index, IconKey icon,
                              String tooltip, int activeTint) {
        float sx = bx + slotLeft(index);
        float sy = by + PAD;
        boolean enabled = isEnabled(index);
        boolean hot = enabled && hovered == index;
        if (hot) {
            ctx.submitSdfRect(rect(sx, sy, ICON_BTN, ICON_BTN), 0x22FFFFFF, ICON_BTN * 0.5f, 0f);
            ctx.submitSdfRect(rect(sx, sy, ICON_BTN, ICON_BTN), 0x38FFFFFF, ICON_BTN * 0.5f, 1f);
        }
        int iconColor = !enabled ? 0x5571717A
                : hot ? activeTint : MoonlightTheme.TEXT_SECONDARY;
        float iconSize = 14f;
        GarageIcons.draw(ctx, icon, sx + (ICON_BTN - iconSize) * 0.5f,
                sy + (ICON_BTN - iconSize) * 0.5f, iconSize, iconColor);

        if (hot && tooltip != null && !tooltip.isEmpty()) {
            float tw = textWidth(tooltip, TypeRole.CAPTION) + 14f;
            float th = 18f;
            float cx = sx + ICON_BTN * 0.5f;
            float ty = by - th - 6f;
            ctx.submitSdfRect(rect(cx - tw * 0.5f, ty, tw, th), 0xE60E0E12, 9f, 0f);
            ctx.submitSdfRect(rect(cx - tw * 0.5f, ty, tw, th),
                    MoonlightTheme.BORDER_GLASS, 9f, 1f);
            textCentered(ctx, tooltip, cx, ty + (th - TypeRole.CAPTION.lineHeight()) * 0.5f,
                    TypeRole.CAPTION, MoonlightTheme.TEXT_PRIMARY);
        }
    }

    private void drawHero(IRenderContext ctx, float bx, float by) {
        float sx = bx + slotLeft(INDEX_HERO);
        float sy = by + PAD;
        boolean enabled = isEnabled(INDEX_HERO);
        boolean hot = enabled && hovered == INDEX_HERO;
        boolean storing = canStore;

        int fill;
        int border;
        int fg;
        if (!enabled) {
            fill = 0x5527272A;
            border = 0x1EFFFFFF;
            fg = MoonlightTheme.TEXT_DISABLED;
        } else if (storing) {
            fill = hot ? 0xFFEF4444 : 0xFFDC2626;
            border = hot ? 0xFFFCA5A5 : 0xFFF87171;
            fg = 0xFFFFFFFF;
        } else {
            fill = hot ? MoonlightTheme.ACCENT_TITANIUM_HOVER : MoonlightTheme.ACCENT_TITANIUM;
            border = fill;
            fg = MoonlightTheme.TEXT_ON_TITANIUM;
        }
        ctx.submitSdfRect(rect(sx, sy, HERO_W, HERO_H), fill, HERO_H * 0.5f, 0f);
        ctx.submitSdfRect(rect(sx, sy, HERO_W, HERO_H), border, HERO_H * 0.5f, 1f);

        String label = storing
                ? GarageTexts.tr("flymetothemcoo.gui.store", "收纳载具")
                : GarageTexts.tr("flymetothemcoo.gui.summon", "召唤载具");
        IconKey icon = storing ? GarageIcons.STORE : GarageIcons.SUMMON;
        float iconSize = 13f;
        float gap = 6f;
        float tw = textWidth(label, TypeRole.LABEL);
        float startX = sx + (HERO_W - (iconSize + gap + tw)) * 0.5f;
        GarageIcons.draw(ctx, icon, startX, sy + (HERO_H - iconSize) * 0.5f, iconSize, fg);
        text(ctx, label, startX + iconSize + gap,
                sy + (HERO_H - TypeRole.LABEL.lineHeight()) * 0.5f, TypeRole.LABEL, fg);
    }
}
