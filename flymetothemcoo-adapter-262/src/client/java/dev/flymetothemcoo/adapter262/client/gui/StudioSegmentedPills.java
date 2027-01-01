package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.core.input.PressGate;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.anim.Spring;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.TypeRole;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * HiOre spring and panel materials shared by dynamic workshop, chart and catalog filters.
 */
class StudioSegmentedPills extends GarageWidget {
    private static final float OUTER_PAD = 2f;

    private List<String> labels;
    private int dimmed = -1;
    private int selected;
    private int hovered = -1;
    private int pressed = -1;
    private IntConsumer onSelect;
    private final PressGate pressGate = new PressGate();
    private final Spring pillSpring = new Spring();

    StudioSegmentedPills(ComponentContext context, List<String> labels, int initialSelected) {
        super(context);
        this.labels = List.copyOf(labels);
        this.selected = Math.max(0, Math.min(this.labels.size() - 1, initialSelected));
        this.pillSpring.snap(this.selected);
    }

    void setOptions(List<String> next, int index) {
        boolean changed = !labels.equals(next);
        if (changed) {
            labels = List.copyOf(next);
            hovered = pressed = -1;
        }
        if (labels.isEmpty()) {
            selected = 0;
        } else {
            select(Math.clamp(index, 0, labels.size() - 1));
        }
        if (changed) {
            pillSpring.snap(selected);
        }
    }

    void dim(int index) {
        dimmed = index;
    }

    int selected() {
        return selected;
    }

    void select(int index) {
        if (index >= 0 && index < labels.size()) {
            this.selected = index;
            if (context.theme().reducedMotion()) {
                pillSpring.snap(index);
            } else {
                pillSpring.setTarget(index);
            }
        }
    }

    void setOnSelect(IntConsumer onSelect) {
        this.onSelect = onSelect;
    }

    private int indexAt(float x, float y) {
        if (!contains(x, y) || labels.isEmpty()) {
            return -1;
        }
        float innerW = Math.max(1f, bounds().width() - OUTER_PAD * 2f);
        int idx = (int) ((x - bounds().x() - OUTER_PAD) / (innerW / labels.size()));
        return Math.max(0, Math.min(labels.size() - 1, idx));
    }

    @Override
    public void setHovered(boolean hovered) {
        super.setHovered(hovered);
        if (!hovered) {
            this.hovered = -1;
        }
    }

    @Override
    public void update(float deltaSeconds) {
        if (context.theme().reducedMotion()) {
            pillSpring.snap(selected);
        } else {
            pillSpring.advance(deltaSeconds, 240);
        }
        super.update(deltaSeconds);
    }

    @Override
    public boolean pointerMove(float x, float y) {
        hovered = indexAt(x, y);
        return false;
    }

    @Override
    public boolean pointerDown(float x, float y) {
        int idx = indexAt(x, y);
        pressed = idx;
        return pressGate.pointerDown(idx >= 0);
    }

    @Override
    public boolean pointerUp(float x, float y) {
        int idx = indexAt(x, y);
        int origin = pressed;
        pressed = -1;
        if (pressGate.pointerUp(idx >= 0 && idx == origin)) {
            if (selected != idx) {
                select(idx);
                if (onSelect != null) {
                    onSelect.accept(idx);
                }
            }
            return true;
        }
        return false;
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        float x = bounds().x();
        float y = bounds().y();
        float w = bounds().width();
        float h = bounds().height();
        surface(ctx, x, y, w, h, GarageMaterials.TRACK);
        if (labels.isEmpty()) {
            return;
        }
        float innerW = w - OUTER_PAD * 2f;
        float innerH = h - OUTER_PAD * 2f;
        float segW = innerW / labels.size();
        float pillPos = Math.clamp(pillSpring.value(), 0f, labels.size() - 1f);
        float stretch = Math.min(8f, Math.abs(pillSpring.velocity()) * 1.2f);
        float left = Math.max(0f, pillPos * segW - stretch * 0.5f);
        float right = Math.min(innerW, (pillPos + 1f) * segW + stretch * 0.5f);
        surface(ctx, x + OUTER_PAD + left, y + OUTER_PAD, right - left, innerH, GarageMaterials.SELECTED);

        for (int i = 0; i < labels.size(); i++) {
            float sx = x + OUTER_PAD + i * segW;
            float sy = y + OUTER_PAD;
            boolean hot = i != selected && i == hovered;
            if (hot) {
                fillRounded(ctx, ColorRole.SLOT_HOVER, sx, sy, segW, innerH, innerH * 0.5f);
            }
            boolean onPill = Math.abs(pillPos - i) < 0.45f;
            int fg = onPill ? MoonlightTheme.TEXT_ON_TITANIUM
                    : hot ? TEXT_PRIMARY : i == dimmed ? TEXT_DISABLED : TEXT_SECONDARY;
            textCentered(ctx, labels.get(i), sx + segW * 0.5f,
                    sy + (innerH - TypeRole.CAPTION.lineHeight()) * 0.5f, TypeRole.CAPTION, fg);
        }
    }
}
