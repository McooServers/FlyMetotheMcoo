package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.core.input.PressGate;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.OreWidget;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.TypeRole;

/**
 * Shared Obsidian Acrylic modal chrome replacing {@code OreModal}'s legacy header bar and pixel
 * close icon.
 *
 * <p>Draws a clean {@code 30px} header strip with a subtle specular hairline divider and a circular
 * frosted close button containing a crisp anti-aliased SDF {@code ×}.</p>
 */
final class StudioModalFrame extends GarageWidget {
    static final float HEADER_HEIGHT = 30f;
    private static final float CLOSE_SIZE = 22f;
    private static final float CLOSE_INSET_RIGHT = 8f;
    private static final float CLOSE_INSET_TOP = 4f;

    private String title;
    private final Runnable onClose;
    private final PressGate pressGate = new PressGate();
    private final float[] lineX = new float[2];
    private final float[] lineY = new float[2];
    private boolean closeHovered;

    StudioModalFrame(ComponentContext context, String title, OreWidget body,
                     float width, float height, Runnable onClose) {
        super(context);
        this.title = title == null ? "" : title;
        this.onClose = onClose;
        style().position(LayoutStyle.Position.ABSOLUTE)
                .left(0f).top(0f).width(width).height(height);
        body.style().position(LayoutStyle.Position.ABSOLUTE)
                .left(0f).top(HEADER_HEIGHT).width(width).height(Math.max(1f, height - HEADER_HEIGHT));
        addChild(body);
    }

    void setTitle(String title) {
        this.title = title == null ? "" : title;
    }

    private boolean hitClose(float x, float y) {
        float cx = bounds().right() - CLOSE_INSET_RIGHT - CLOSE_SIZE;
        float cy = bounds().y() + CLOSE_INSET_TOP;
        return x >= cx && x <= cx + CLOSE_SIZE && y >= cy && y <= cy + CLOSE_SIZE;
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
            closeHovered = false;
        }
    }

    @Override
    public boolean pointerMove(float x, float y) {
        closeHovered = hitClose(x, y);
        return false;
    }

    @Override
    public boolean pointerDown(float x, float y) {
        return pressGate.pointerDown(hitClose(x, y));
    }

    @Override
    public boolean pointerUp(float x, float y) {
        if (pressGate.pointerUp(hitClose(x, y)) && onClose != null) {
            onClose.run();
            return true;
        }
        return false;
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        float x = bounds().x();
        float y = bounds().y();
        float w = bounds().width();

        // Top specular glass highlight inside the rounded 16px modal shell.
        ctx.submitSdfRect(rect(x + 16f, y + 1f, Math.max(0f, w - 32f), 1f), 0x1EFFFFFF, 0.5f, 0f);
        // Subtle header bottom divider.
        ctx.submitSdfRect(rect(x + 14f, y + HEADER_HEIGHT - 1f, Math.max(0f, w - 28f), 1f),
                MoonlightTheme.BORDER_SUBTLE, 0f, 0f);

        if (!title.isEmpty()) {
            text(ctx, title, x + 14f, y + (HEADER_HEIGHT - TypeRole.HEADING.lineHeight()) * 0.5f,
                    TypeRole.HEADING, MoonlightTheme.TEXT_PRIMARY);
        }

        float cx = x + w - CLOSE_INSET_RIGHT - CLOSE_SIZE;
        float cy = y + CLOSE_INSET_TOP;
        int btnBg = closeHovered ? 0xCCDC2626 : 0x26FFFFFF;
        int btnBorder = closeHovered ? 0xFFF87171 : 0x26FFFFFF;
        ctx.submitSdfRect(rect(cx, cy, CLOSE_SIZE, CLOSE_SIZE), btnBg, CLOSE_SIZE * 0.5f, 0f);
        ctx.submitSdfRect(rect(cx, cy, CLOSE_SIZE, CLOSE_SIZE), btnBorder, CLOSE_SIZE * 0.5f, 1f);

        int iconCol = closeHovered ? 0xFFFFFFFF : MoonlightTheme.TEXT_SECONDARY;
        float ix = cx + 7f;
        float iy = cy + 7f;
        float s = 8f;
        lineX[0] = ix;
        lineY[0] = iy;
        lineX[1] = ix + s;
        lineY[1] = iy + s;
        ctx.submitPolyline(lineX, lineY, 2, iconCol, 1.5f, 0f, 0f);
        lineX[0] = ix + s;
        lineY[0] = iy;
        lineX[1] = ix;
        lineY[1] = iy + s;
        ctx.submitPolyline(lineX, lineY, 2, iconCol, 1.5f, 0f, 0f);
    }
}
