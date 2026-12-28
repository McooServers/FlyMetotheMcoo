package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.gui.preview.GarageGameObjectRenderer;
import dev.flymetothemcoo.core.gui.ListScrollMath;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.OreWidget;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.anim.ScrollPhysics;
import dev.hiore.layout.LayoutStyle;
import java.util.ArrayList;
import java.util.List;

/**
 * Transparent clipped viewport with HiOre 2.0 momentum scrolling, elastic overscroll rebound and
 * a slim draggable scrollbar.
 *
 * <p>This is the {@code VehicleListModal} pattern extracted for the small L2 modals: it never
 * paints a surface (so no {@code SURFACE_SUNKEN} black block), and it clips through
 * {@link GarageGameObjectRenderer#pushNativeScissor} so HiOre's nested {@code popClip} bug cannot
 * latch the scissor over the fixed action bar below. Off-viewport rows are excluded from hit
 * testing, which keeps a scrolled-away slider from stealing clicks outside the visible area.</p>
 */
final class GarageScrollViewport extends GarageWidget {
    private static final float WHEEL_STEP = 44f;
    private static final float MIN_THUMB_HEIGHT = 18f;
    private static final float SCROLLBAR_WIDTH = 4f;

    private final List<Entry> entries = new ArrayList<>();
    /** Non-null when the screen uses the FlyMe renderer, which balances the native stack. */
    private final GarageGameObjectRenderer nativeScissors;
    private final ScrollPhysics physics = new ScrollPhysics();
    private float contentHeight;
    private float maxScrollY;
    private float appliedScrollY = Float.NaN;
    private boolean dragging;
    private float dragOffset;

    GarageScrollViewport(ComponentContext context) {
        super(context);
        this.nativeScissors = context.gameObjectRenderer()
                instanceof GarageGameObjectRenderer renderer ? renderer : null;
        style().position(LayoutStyle.Position.ABSOLUTE)
                .left(0f).top(0f).width(0f).height(0f);
    }

    void clearEntries() {
        for (Entry entry : entries) {
            removeChild(entry.widget());
        }
        entries.clear();
        contentHeight = 0f;
        maxScrollY = 0f;
        physics.stopAt(0f);
        appliedScrollY = Float.NaN;
    }

    void addEntry(OreWidget widget, float x, float y, float width, float height) {
        entries.add(new Entry(widget, x, y, width, height));
        addChild(widget);
    }

    /** Sets the authored content height; clamps the current offset to the new range. */
    void setContentHeight(float height) {
        contentHeight = Math.max(0f, Float.isFinite(height) ? height : 0f);
        maxScrollY = Math.max(0f, contentHeight - bounds().height());
        if (maxScrollY <= 0f) {
            physics.stopAt(0f);
        } else {
            physics.clampBounds(maxScrollY);
        }
        applyLayout(true);
    }

    void resetScroll() {
        physics.stopAt(0f);
        applyLayout(true);
    }

    boolean scrollable() {
        return maxScrollY > 0f;
    }

    float scrollY() {
        return physics.position();
    }

    /**
     * Only widgets inside the viewport participate in hit testing. Without this a row scrolled
     * above the clip would still intercept clicks and slider drags over the modal header.
     */
    @Override
    public OreWidget hitTest(float x, float y) {
        if (isQuarantined() || !contains(x, y)) {
            return null;
        }
        OreWidget hit = super.hitTest(x, y);
        return hit == null ? this : hit;
    }

    @Override
    public boolean wheel(int delta) {
        if (delta == 0 || !scrollable()) {
            return false;
        }
        float step = -delta * WHEEL_STEP;
        if (context.theme().reducedMotion()) {
            physics.stopAt(ListScrollMath.clampScroll(physics.position() + step, maxScrollY));
            applyLayout(false);
            return true;
        }
        physics.impulse(step, maxScrollY, overscrollLimit());
        return true;
    }

    @Override
    public void update(float deltaSeconds) {
        if (!dragging) {
            if (maxScrollY <= 0f || context.theme().reducedMotion()) {
                if (physics.isActive(maxScrollY)) {
                    physics.stopAt(ListScrollMath.clampScroll(physics.position(), maxScrollY));
                }
            } else if (physics.isActive(maxScrollY)) {
                physics.advance(deltaSeconds, maxScrollY, overscrollLimit());
            }
        }
        applyLayout(false);
        for (Entry entry : entries) {
            if (intersects(entry)) {
                entry.widget().update(deltaSeconds);
            }
        }
    }

    @Override
    public void syncFrames() {
        super.syncFrames();
        // The first layout pass happens after the modal constructor, so the authored content
        // height must be re-measured against the real viewport height here.
        float actualMax = Math.max(0f, contentHeight - bounds().height());
        if (actualMax != maxScrollY) {
            maxScrollY = actualMax;
            if (maxScrollY <= 0f) {
                physics.stopAt(0f);
            } else {
                physics.clampBounds(maxScrollY);
            }
        }
        applyLayout(true);
    }

    @Override
    public boolean pointerDown(float x, float y) {
        if (!scrollable()) {
            return false;
        }
        float barX = bounds().right() - SCROLLBAR_WIDTH;
        if (x < barX) {
            return false;
        }
        float thumbTop = thumbTop();
        float thumbHeight = thumbHeight();
        dragging = true;
        if (y >= thumbTop && y < thumbTop + thumbHeight) {
            dragOffset = y - thumbTop;
        } else {
            dragOffset = baseThumbHeight() * 0.5f;
            dragThumbTo(y - dragOffset);
        }
        return true;
    }

    @Override
    public boolean pointerMove(float x, float y) {
        if (!dragging) {
            return false;
        }
        dragThumbTo(y - dragOffset);
        return true;
    }

    @Override
    public boolean pointerUp(float x, float y) {
        if (!dragging) {
            return false;
        }
        dragging = false;
        return true;
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        renderEntries(ctx, false);
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        renderEntries(ctx, true);
        renderScrollbar(ctx);
    }

    private void renderEntries(IRenderContext ctx, boolean foreground) {
        if (isQuarantined()) {
            return;
        }
        boolean nativeScissor = nativeScissors != null
                && nativeScissors.pushNativeScissor(bounds());
        if (!nativeScissor) {
            ctx.pushClip(bounds());
        }
        try {
            for (Entry entry : entries) {
                if (!intersects(entry)) {
                    continue;
                }
                if (foreground) {
                    entry.widget().renderForeground(ctx);
                } else {
                    entry.widget().renderBackground(ctx);
                }
            }
        } finally {
            if (nativeScissor) {
                nativeScissors.popNativeScissor();
            } else {
                ctx.popClip();
            }
        }
    }

    private void renderScrollbar(IRenderContext ctx) {
        if (!scrollable()) {
            return;
        }
        float x = bounds().right() - SCROLLBAR_WIDTH;
        rect(ctx, x, bounds().y(), SCROLLBAR_WIDTH, bounds().height(), 0xFF141415);
        rect(ctx, x, thumbTop(), SCROLLBAR_WIDTH, thumbHeight(),
                dragging ? 0xFFE8E8E8 : 0xFFCCCCCC);
    }

    private boolean intersects(Entry entry) {
        float x = bounds().x();
        float y = bounds().y();
        return entry.widget().bounds().right() > x && entry.widget().bounds().x() < bounds().right()
                && entry.widget().bounds().bottom() > y
                && entry.widget().bounds().y() < bounds().bottom();
    }

    private float overscrollLimit() {
        return ScrollPhysics.defaultOverscrollLimit(bounds().height());
    }

    private float baseThumbHeight() {
        float track = bounds().height();
        return ListScrollMath.thumbHeight(track, track, maxScrollY, MIN_THUMB_HEIGHT);
    }

    float thumbHeight() {
        float base = baseThumbHeight();
        float overscroll = physics.overscroll(maxScrollY);
        if (overscroll == 0f) {
            return base;
        }
        float limit = overscrollLimit();
        float stretch = Math.abs(overscroll);
        return Math.max(Math.min(base, MIN_THUMB_HEIGHT * 0.5f),
                base / (1f + stretch / Math.max(1f, limit * 0.75f)));
    }

    float thumbTop() {
        float trackTop = bounds().y();
        float trackHeight = bounds().height();
        float height = thumbHeight();
        float overscroll = physics.overscroll(maxScrollY);
        if (overscroll < 0f) {
            return trackTop;
        }
        if (overscroll > 0f) {
            return trackTop + trackHeight - height;
        }
        return ListScrollMath.thumbTop(trackTop, trackHeight, height,
                ListScrollMath.clampScroll(physics.position(), maxScrollY), maxScrollY);
    }

    private void dragThumbTo(float top) {
        float next = ListScrollMath.scrollForThumbTop(top, bounds().y(), bounds().height(),
                baseThumbHeight(), maxScrollY);
        physics.stopAt(ListScrollMath.clampScroll(next, maxScrollY));
        applyLayout(true);
    }

    private void applyLayout(boolean force) {
        float next = maxScrollY <= 0f ? 0f : physics.position();
        if (!force && Math.abs(next - appliedScrollY) <= 1.0E-4f) {
            return;
        }
        appliedScrollY = next;
        float originX = bounds().x();
        float originY = bounds().y();
        for (Entry entry : entries) {
            entry.widget().layoutNode().frame().set(originX + entry.x(),
                    originY + entry.y() - next, entry.width(), entry.height());
            entry.widget().syncFrames();
        }
    }

    /** One authored row or control, positioned relative to the viewport's top-left. */
    private record Entry(OreWidget widget, float x, float y, float width, float height) {
    }
}
