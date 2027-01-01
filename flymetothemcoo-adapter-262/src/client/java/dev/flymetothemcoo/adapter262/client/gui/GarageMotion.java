package dev.flymetothemcoo.adapter262.client.gui;

import dev.hiore.components.ComponentContext;
import dev.hiore.core.geom.SceneProjection;
import dev.hiore.core.geom.SceneTransform;
import dev.hiore.components.OreWidget;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.anim.Spring;
import dev.hiore.layout.LayoutStyle;
import java.util.function.Consumer;

/** The host projects the entire scene and inverts that same projection for all pointer events. */
final class GarageMotion extends GarageWidget {
    static final int BOTTOM = 0;
    static final int MIDDLE = 1;
    static final int TOP = 2;
    static final float STEP = 0.045f;
    static final float DURATION = 0.20f;
    static final float TOTAL = DURATION + TOP * STEP;
    private final Consumer<SceneTransform> transform;
    private float projectedX;
    private float projectedY;
    private final Spring x = new Spring();
    private final Spring y = new Spring();
    private float lastX = Float.NaN;
    private float lastY;
    private static final float SHIFT_X = 7f;
    private static final float SHIFT_Y = 5.25f;
    private float elapsed;
    private boolean closing;
    private boolean dragging;

    GarageMotion(ComponentContext context, Consumer<SceneTransform> transform) {
        super(context);
        this.transform = transform;
        style().position(LayoutStyle.Position.ABSOLUTE).left(0f).top(0f)
                .width(VehicleGarageScreen.SCENE_WIDTH).height(VehicleGarageScreen.SCENE_HEIGHT);
        elapsed = context.theme().reducedMotion() ? TOTAL : 0f;
    }

    void pointer(float u, float v, boolean enabled) {
        if (!enabled || u < 0 || v < 0 || u > 1 || v > 1) {
            leave();
        } else if (!dragging && (u != lastX || v != lastY)) {
            lastX = u;
            lastY = v;
            x.setTarget(SHIFT_X * (1f - 2f * u));
            y.setTarget(SHIFT_Y * (1f - 2f * v));
        }
    }

    void setDragging(boolean value) {
        dragging = value;
    }

    void leave() {
        dragging = false;
        x.setTarget(0f);
        y.setTarget(0f);
        lastX = Float.NaN;
    }

    float blur() {
        float f = Math.clamp(elapsed / TOTAL, 0f, 1f);
        return f * f * (3f - 2f * f);
    }

    // Squared edge response: almost flat near the centre, gently lifted towards the cursor.
    static SceneTransform project(float dx, float dy) {
        if (dx == 0f && dy == 0f) return SceneTransform.IDENTITY;
        float u = Math.clamp(dx / SHIFT_X, -1f, 1f);
        float v = Math.clamp(dy / SHIFT_Y, -1f, 1f);
        return new SceneTransform(dx, dy, 1f, -3.25f * v * Math.abs(v), 4.2f * u * Math.abs(u), 1350f);
    }

    void close() {
        closing = true;
        if (context.theme().reducedMotion()) elapsed = 0f;
    }

    boolean closing() {
        return closing;
    }

    boolean finished() {
        return closing && elapsed <= 0f;
    }

    float progress(int layer) {
        return Math.clamp((elapsed - layer * STEP) / DURATION, 0f, 1f);
    }

    @Override
    public void update(float dt) {
        if (context.theme().reducedMotion()) {
            elapsed = closing ? 0f : TOTAL;
            x.snap(0f);
            y.snap(0f);
        } else {
            // A slow first extraction must not skip both staggered entrances in one step.
            float openingStep = elapsed < STEP ? Math.min(dt, 1f / 30f) : dt;
            elapsed = Math.clamp(elapsed + (closing ? -dt : openingStep), 0f, TOTAL);
            // Keep the projection fixed under the pointer while dragging a slider or the model.
            if (!dragging || closing) {
                if (closing) {
                    x.setTarget(0f);
                    y.setTarget(0f);
                }
                x.advance(dt, 300);
                y.advance(dt, 300);
            }
        }
        float dx = Math.abs(x.value()) < 0.015f ? 0f : x.value();
        float dy = Math.abs(y.value()) < 0.015f ? 0f : y.value();
        if (projectedX != dx || projectedY != dy) {
            projectedX = dx;
            projectedY = dy;
            transform.accept(project(dx, dy));
        }
        super.update(dt);
    }

    OreWidget layer(OreWidget content, int order, float cx, float cy) {
        return new Layer(context, content, order, cx, cy);
    }

    private final class Layer extends OreWidget {
        private final SceneProjection projection = new SceneProjection();
        private final OreWidget content;
        private final int order;
        private final float cx;
        private final float cy;

        Layer(ComponentContext ctx, OreWidget content, int order, float cx, float cy) {
            super(ctx);
            this.content = content;
            this.order = order;
            this.cx = cx;
            this.cy = cy;
            style().position(LayoutStyle.Position.ABSOLUTE).left(0f).top(0f)
                    .width(VehicleGarageScreen.SCENE_WIDTH).height(VehicleGarageScreen.SCENE_HEIGHT);
            addChild(content);
        }

        @Override
        public boolean contains(float px, float py) {
            return !closing && progress(order) >= 1f && content.contains(px, py);
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            float t = progress(order);
            if (t <= 0f) return;
            if (t >= 1f) {
                super.renderBackground(ctx);
                return;
            }
            float remaining = 1f - t;
            float depth = remaining * remaining * (1f - 1.42f * t);
            projection.set(bounds().x() + cx, bounds().y() + cy, 0f, 9f * depth, 1f - depth * 0.085f);
            ctx.pushLayer(projection, t * t * (3f - 2f * t));
            try {
                super.renderBackground(ctx);
                super.renderForeground(ctx);
            } finally {
                ctx.popLayer();
            }
        }

        @Override
        public void renderForeground(IRenderContext ctx) {
            if (progress(order) >= 1f) super.renderForeground(ctx);
        }
    }
}
