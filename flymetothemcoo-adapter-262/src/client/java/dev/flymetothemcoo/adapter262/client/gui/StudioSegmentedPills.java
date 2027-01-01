package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.core.input.PressGate;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.anim.Spring;
import dev.hiore.theme.TypeRole;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * Concentric acrylic pill segmented control with spring-animated Titanium White active pill,
 * replacing HiOre's legacy 0px-radius {@code OreSegmentedControl}.
 */
final class StudioSegmentedPills extends GarageWidget {
    private static final float OUTER_PAD = 2f;

    private final List<String> labels;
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
        float outerR = h * 0.5f;
        ctx.submitSdfRect(rect(x, y, w, h), MoonlightTheme.BORDER_GLASS, outerR, 1f);
        ctx.submitSdfRect(rect(x + 1f, y + 1f, w - 2f, h - 2f),
                MoonlightTheme.BG_SUNKEN, Math.max(0f, outerR - 1f), 0f);
        if (labels.isEmpty()) {
            return;
        }
        float innerW = w - OUTER_PAD * 2f;
        float innerH = h - OUTER_PAD * 2f;
        float innerR = innerH * 0.5f;
        float segW = innerW / labels.size();

        float pillPos = Math.max(-0.15f, Math.min(labels.size() - 0.85f, pillSpring.value()));
        float stretch = Math.min(8f, Math.abs(pillSpring.velocity()) * 1.2f);
        ctx.submitSdfRect(rect(x + OUTER_PAD + pillPos * segW - stretch * 0.5f, y + OUTER_PAD,
                segW + stretch, innerH), MoonlightTheme.ACCENT_TITANIUM, innerR, 0f);

        for (int i = 0; i < labels.size(); i++) {
            float sx = x + OUTER_PAD + i * segW;
            float sy = y + OUTER_PAD;
            boolean hot = i != selected && i == hovered;
            if (hot) {
                ctx.submitSdfRect(rect(sx, sy, segW, innerH), 0x1EFFFFFF, innerR, 0f);
            }
            boolean onPill = Math.abs(pillPos - i) < 0.45f;
            int fg = onPill ? MoonlightTheme.TEXT_ON_TITANIUM
                    : hot ? MoonlightTheme.TEXT_PRIMARY : MoonlightTheme.TEXT_SECONDARY;
            textCentered(ctx, labels.get(i), sx + segW * 0.5f,
                    sy + (innerH - TypeRole.CAPTION.lineHeight()) * 0.5f, TypeRole.CAPTION, fg);
        }
    }
}
