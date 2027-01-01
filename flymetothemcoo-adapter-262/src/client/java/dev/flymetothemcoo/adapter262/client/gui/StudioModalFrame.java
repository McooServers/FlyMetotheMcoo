package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.core.input.PressGate;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.OreWidget;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.anim.Spring;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.TypeRole;

/**
 * Shared Obsidian Acrylic modal chrome replacing {@code OreModal}'s legacy header bar and pixel
 * close icon.
 *
 * <p>Places the circular {@code 20×20} SDF close button at {@code inset=6px} so its center
 * {@code (w - 16, 16)} matches the exact center of curvature of the modal's {@code R=16}
 * top-right outer corner. Delegates {@code super.renderBackground(ctx)} and
 * {@code super.renderForeground(ctx)} so every child control, chart, gauge and preview renders
 * completely, with a subtle spring entrance animation.</p>
 */
final class StudioModalFrame extends GarageWidget {
    static final float HEADER_HEIGHT = 32f;
    static final float CLOSE_SIZE = 20f;
    static final float CLOSE_INSET = MoonlightTheme.RADIUS_LG - CLOSE_SIZE * 0.5f;

    private String title;
    private final Runnable onClose;
    private final PressGate pressGate = new PressGate();
    private final Spring scaleSpring = new Spring();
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
        if (context.theme().reducedMotion()) {
            scaleSpring.snap(1f);
        } else {
            scaleSpring.snap(0.94f);
            scaleSpring.setTarget(1f);
        }
    }

    void setTitle(String title) {
        this.title = title == null ? "" : title;
    }

    private boolean hitClose(float x, float y) {
        float cx = bounds().right() - CLOSE_INSET - CLOSE_SIZE;
        float cy = bounds().y() + CLOSE_INSET;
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
    public void update(float deltaSeconds) {
        if (context.theme().reducedMotion()) {
            scaleSpring.snap(1f);
        } else {
            scaleSpring.advance(deltaSeconds, 200);
        }
        super.update(deltaSeconds);
    }

    private boolean animating() {
        return !context.theme().reducedMotion() && Math.abs(scaleSpring.value() - 1f) > 0.002f;
    }

    private void pushEntranceTransform(IRenderContext ctx) {
        float s = Math.max(0.85f, Math.min(1.04f, scaleSpring.value()));
        float cx = bounds().x() + bounds().width() * 0.5f;
        float cy = bounds().y() + bounds().height() * 0.5f;
        ctx.pushTransform(cx * (1f - s), cy * (1f - s), s);
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        boolean anim = animating();
        if (anim) {
            pushEntranceTransform(ctx);
        }
        try {
            float x = bounds().x();
            float y = bounds().y();
            float w = bounds().width();

            topLight(ctx, x, y, w, bounds().height(), MoonlightTheme.RADIUS_LG);

            // Subtle header bottom divider.
            ctx.submitSdfRect(rect(x + 14f, y + HEADER_HEIGHT - 1f, Math.max(0f, w - 28f), 1f),
                    MoonlightTheme.BORDER_SUBTLE, 0f, 0f);

            if (!title.isEmpty()) {
                text(ctx, title, x + 16f, y + (HEADER_HEIGHT - TypeRole.HEADING.lineHeight()) * 0.5f,
                        TypeRole.HEADING, MoonlightTheme.TEXT_PRIMARY);
            }

            // Concentric close circle: inset=6px, size=20px => center=(w - 16, 16) matching R_LG=16.
            float cx = x + w - CLOSE_INSET - CLOSE_SIZE;
            float cy = y + CLOSE_INSET;
            int btnBg = closeHovered ? 0xE0DC2626 : 0x26FFFFFF;
            ctx.submitSdfRect(rect(cx, cy, CLOSE_SIZE, CLOSE_SIZE), btnBg, CLOSE_SIZE * 0.5f, 0f);

            int iconCol = closeHovered ? 0xFFFFFFFF : MoonlightTheme.TEXT_SECONDARY;
            float ix = cx + 6.5f;
            float iy = cy + 6.5f;
            float s = 7f;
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

            // CRITICAL: always paint modal body children's backgrounds!
            super.renderBackground(ctx);
        } finally {
            if (anim) {
                ctx.popTransform();
            }
        }
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        boolean anim = animating();
        if (anim) {
            pushEntranceTransform(ctx);
        }
        try {
            super.renderForeground(ctx);
        } finally {
            if (anim) {
                ctx.popTransform();
            }
        }
    }
}
