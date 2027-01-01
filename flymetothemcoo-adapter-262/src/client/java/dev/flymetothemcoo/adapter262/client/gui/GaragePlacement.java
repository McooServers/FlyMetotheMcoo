package dev.flymetothemcoo.adapter262.client.gui;

import dev.hiore.components.OreButton;
import dev.hiore.components.OreWidget;
import dev.hiore.layout.LayoutStyle;

/** Absolute placement helpers shared by the garage pages and modals. */
final class GaragePlacement {
    private GaragePlacement() {
    }

    static void place(OreWidget widget, float x, float y, float width, float height) {
        widget.style().position(LayoutStyle.Position.ABSOLUTE)
                .left(x).top(y).width(width).height(height);
    }

    /** Rounded HiOre buttons use the whole frame in every state, including DISABLED. */
    static void button(OreButton button, float x, float y, float width, float height) {
        GarageMaterials.style(button);
        place(button, x, y, width, height);
    }
}