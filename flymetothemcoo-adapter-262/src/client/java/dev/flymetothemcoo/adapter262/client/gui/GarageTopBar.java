package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.core.input.PressGate;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.IconKey;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.anim.Spring;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.TypeRole;
import java.util.function.IntConsumer;

/**
 * Frameless Obsidian Acrylic floating top bar for the {@code 880×495} showroom canvas.
 *
 * <p>Uses a bouncy magnetic {@link Spring} capsule indicator on the centered tabs, text-hugging
 * symmetric brand pill on the left, and circular Mod Center / Close utility buttons on the right.
 * Tooltips render in {@code renderForeground} above all page content.</p>
 */
final class GarageTopBar extends GarageWidget {
    static final float BAR_Y = 8f;
    static final float BAR_HEIGHT = 36f;
    static final float MARGIN_X = 14f;

    private static final String BRAND_NAME = "Fly Me to the Mcoo";
    private static final float PILL_H = 34f;
    private static final float PILL_RADIUS = 17f;

    private static final float TABS_X = 304f;
    private static final float TABS_W = 272f;
    private static final float TAB_PAD = 4f;
    private static final float TAB_GAP = 4f;
    private static final float TAB_W = (TABS_W - TAB_PAD * 2f - TAB_GAP * 2f) / 3f;
    private static final float TAB_H = PILL_H - TAB_PAD * 2f;

    private static final float UTIL_SIZE = 32f;
    private static final float UTIL_Y = 1f;
    private static final float HUB_X = 794f;
    private static final float CLOSE_X = VehicleGarageScreen.SCENE_WIDTH - MARGIN_X - UTIL_SIZE;

    private static final IconKey[] TAB_ICONS = {
            GarageIcons.SHOWROOM, GarageIcons.SETTINGS, GarageIcons.ABOUT
    };

    private int current;
    private int hoveredTab = -1;
    private boolean hoverHub;
    private boolean hoverClose;
    private IntConsumer onSelect;
    private Runnable onOpenSwitcher;
    private Runnable onClose;
    private final Spring pillSpring = new Spring();
    private final float[] closeX = new float[2];
    private final float[] closeY = new float[2];
    private final PressGate pressGate = new PressGate();
    private int pressedTarget = -1;

    GarageTopBar(ComponentContext context, int current) {
        super(context);
        this.current = Math.max(0, Math.min(2, current));
        this.pillSpring.snap(this.current);
        style().position(LayoutStyle.Position.ABSOLUTE)
                .left(0f).top(BAR_Y).width(VehicleGarageScreen.SCENE_WIDTH).height(BAR_HEIGHT);
    }

    void setCurrent(int index) {
        if (index >= 0 && index < 3) {
            this.current = index;
            if (context.theme().reducedMotion()) {
                pillSpring.snap(index);
            } else {
                pillSpring.setTarget(index);
            }
        }
        this.hoveredTab = -1;
    }

    void setOnSelect(IntConsumer onSelect) {
        this.onSelect = onSelect;
    }

    void setOnOpenSwitcher(Runnable onOpenSwitcher) {
        this.onOpenSwitcher = onOpenSwitcher;
    }

    void setOnClose(Runnable onClose) {
        this.onClose = onClose;
    }

    private static String tabLabel(int index) {
        return switch (index) {
            case 1 -> GarageTexts.tr("flymetothemcoo.gui.tab.settings", "设置");
            case 2 -> GarageTexts.tr("flymetothemcoo.gui.tab.about", "关于");
            default -> GarageTexts.tr("flymetothemcoo.gui.tab.showroom", "展厅");
        };
    }

    @Override
    public boolean contains(float x, float y) {
        return hitTarget(x, y) >= 0;
    }

    @Override
    public void setHovered(boolean hovered) {
        super.setHovered(hovered);
        if (!hovered) {
            hoveredTab = -1;
            hoverHub = false;
            hoverClose = false;
        }
    }

    @Override
    public void update(float deltaSeconds) {
        if (context.theme().reducedMotion()) {
            pillSpring.snap(current);
        } else {
            pillSpring.advance(deltaSeconds, 240);
        }
        super.update(deltaSeconds);
    }

    @Override
    public boolean pointerMove(float x, float y) {
        int hit = hitTarget(x, y);
        hoveredTab = (hit >= 0 && hit < 3) ? hit : -1;
        hoverHub = hit == 10;
        hoverClose = hit == 11;
        return false;
    }

    @Override
    public boolean pointerDown(float x, float y) {
        int hit = hitTarget(x, y);
        pressedTarget = hit;
        return pressGate.pointerDown(hit >= 0);
    }

    @Override
    public boolean pointerUp(float x, float y) {
        int hit = hitTarget(x, y);
        int origin = pressedTarget;
        pressedTarget = -1;
        if (!pressGate.pointerUp(hit >= 0 && hit == origin)) {
            return false;
        }
        if (hit >= 0 && hit < 3) {
            if (current != hit) {
                setCurrent(hit);
                if (onSelect != null) {
                    onSelect.accept(hit);
                }
            }
            return true;
        }
        if (hit == 10 && onOpenSwitcher != null) {
            onOpenSwitcher.run();
            return true;
        }
        if (hit == 11 && onClose != null) {
            onClose.run();
            return true;
        }
        return false;
    }

    private int hitTarget(float x, float y) {
        float lx = x - bounds().x();
        float ly = y - bounds().y();
        if (ly < 0f || ly > BAR_HEIGHT) {
            return -1;
        }
        if (ly >= TAB_PAD && ly <= TAB_PAD + TAB_H) {
            for (int i = 0; i < 3; i++) {
                float tx = TABS_X + TAB_PAD + i * (TAB_W + TAB_GAP);
                if (lx >= tx && lx <= tx + TAB_W) {
                    return i;
                }
            }
        }
        if (ly >= UTIL_Y && ly <= UTIL_Y + UTIL_SIZE) {
            if (lx >= HUB_X && lx <= HUB_X + UTIL_SIZE) {
                return 10;
            }
            if (lx >= CLOSE_X && lx <= CLOSE_X + UTIL_SIZE) {
                return 11;
            }
        }
        return -1;
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        float bx = bounds().x();
        float by = bounds().y();

        // 1) Left brand pill — tightly hugs measured text with symmetric padding.
        float nameW = textWidth(BRAND_NAME, TypeRole.BODY);
        float brandW = 10f + 18f + 7f + nameW + 14f;
        drawAcrylicPill(ctx, bx + MARGIN_X, by, brandW, PILL_H, PILL_RADIUS,
                MoonlightTheme.BG_GLASS, MoonlightTheme.BORDER_GLASS);
        GarageBrandLogo.draw(ctx, bx + MARGIN_X + 10f, by + 8f, 18f);
        text(ctx, BRAND_NAME, bx + MARGIN_X + 35f,
                by + (PILL_H - TypeRole.BODY.lineHeight()) * 0.5f,
                TypeRole.BODY, MoonlightTheme.TEXT_PRIMARY);

        // 2) Center tab pill strip — spring-animated Titanium White capsule (single border=0 pass).
        drawAcrylicPill(ctx, bx + TABS_X, by, TABS_W, PILL_H, PILL_RADIUS,
                MoonlightTheme.BG_GLASS, MoonlightTheme.BORDER_GLASS);

        float pillPos = Math.max(-0.15f, Math.min(2.15f, pillSpring.value()));
        float stretch = Math.min(10f, Math.abs(pillSpring.velocity()) * 1.4f);
        float activeW = TAB_W + stretch;
        float activeX = bx + TABS_X + TAB_PAD + pillPos * (TAB_W + TAB_GAP) - stretch * 0.5f;
        ctx.submitSdfRect(rect(activeX, by + TAB_PAD, activeW, TAB_H),
                MoonlightTheme.ACCENT_TITANIUM, TAB_H * 0.5f, 0f);

        for (int i = 0; i < 3; i++) {
            float tx = bx + TABS_X + TAB_PAD + i * (TAB_W + TAB_GAP);
            float ty = by + TAB_PAD;
            boolean active = i == current;
            boolean hovered = i == hoveredTab && !active;
            if (hovered) {
                ctx.submitSdfRect(rect(tx, ty, TAB_W, TAB_H), 0x1EFFFFFF, TAB_H * 0.5f, 0f);
            }
            float dist = Math.abs(pillPos - i);
            boolean onPill = dist < 0.45f;
            int tint = onPill ? MoonlightTheme.TEXT_ON_TITANIUM
                    : hovered ? MoonlightTheme.TEXT_PRIMARY : MoonlightTheme.TEXT_SECONDARY;
            String label = tabLabel(i);
            float iconSize = 12f;
            float gap = 5f;
            float textW = textWidth(label, TypeRole.BODY);
            float startX = tx + (TAB_W - (iconSize + gap + textW)) * 0.5f;
            GarageIcons.draw(ctx, TAB_ICONS[i], startX, ty + (TAB_H - iconSize) * 0.5f,
                    iconSize, tint);
            text(ctx, label, startX + iconSize + gap,
                    ty + (TAB_H - TypeRole.BODY.lineHeight()) * 0.5f, TypeRole.BODY, tint);
        }

        // 3) Right circular utility buttons (HiOre Mod Center + Close)
        drawCircleButton(ctx, bx + HUB_X, by + UTIL_Y, hoverHub, false);
        GarageIcons.draw(ctx, GarageIcons.CATALOG, bx + HUB_X + 9.5f, by + UTIL_Y + 9.5f, 13f,
                hoverHub ? MoonlightTheme.TEXT_PRIMARY : MoonlightTheme.TEXT_SECONDARY);

        drawCircleButton(ctx, bx + CLOSE_X, by + UTIL_Y, hoverClose, true);
        float cx = bx + CLOSE_X + 11.5f;
        float cy = by + UTIL_Y + 11.5f;
        int closeColor = hoverClose ? 0xFFFFFFFF : MoonlightTheme.TEXT_SECONDARY;
        closeX[0] = cx;
        closeY[0] = cy;
        closeX[1] = cx + 9f;
        closeY[1] = cy + 9f;
        ctx.submitPolyline(closeX, closeY, 2, closeColor, 1.5f, 0f, 0f);
        closeX[0] = cx + 9f;
        closeY[0] = cy;
        closeX[1] = cx;
        closeY[1] = cy + 9f;
        ctx.submitPolyline(closeX, closeY, 2, closeColor, 1.5f, 0f, 0f);
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        if (hoverHub) {
            drawTooltip(ctx, bounds().x() + HUB_X + UTIL_SIZE * 0.5f,
                    bounds().y() + UTIL_Y + UTIL_SIZE + 5f,
                    GarageTexts.tr("flymetothemcoo.gui.topbar.mod_hub", "模组中心"));
        }
    }

    private void drawAcrylicPill(IRenderContext ctx, float x, float y, float w, float h, float r,
                                 int bg, int rim) {
        ctx.submitSdfRect(rect(x, y, w, h), rim, r, 1f);
        ctx.submitSdfRect(rect(x + 1f, y + 1f, w - 2f, h - 2f), bg, Math.max(0f, r - 1f), 0f);
    }

    private void drawCircleButton(IRenderContext ctx, float x, float y, boolean hovered,
                                  boolean closeStyle) {
        int bg = hovered
                ? (closeStyle ? 0xE0DC2626 : 0xCC32323E)
                : MoonlightTheme.BG_GLASS;
        int border = hovered
                ? (closeStyle ? 0xFFF87171 : MoonlightTheme.BORDER_HOVER)
                : MoonlightTheme.BORDER_GLASS;
        ctx.submitSdfRect(rect(x, y, UTIL_SIZE, UTIL_SIZE), border, UTIL_SIZE * 0.5f, 1f);
        ctx.submitSdfRect(rect(x + 1f, y + 1f, UTIL_SIZE - 2f, UTIL_SIZE - 2f),
                bg, UTIL_SIZE * 0.5f - 1f, 0f);
    }

    private void drawTooltip(IRenderContext ctx, float centerX, float top, String label) {
        float w = textWidth(label, TypeRole.CAPTION) + 14f;
        float h = 18f;
        float x = centerX - w * 0.5f;
        ctx.submitSdfRect(rect(x, top, w, h), 0xF0101016, 9f, 0f);
        textCentered(ctx, label, centerX, top + (h - TypeRole.CAPTION.lineHeight()) * 0.5f,
                TypeRole.CAPTION, MoonlightTheme.TEXT_PRIMARY);
    }
}
