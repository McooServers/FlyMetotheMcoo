package dev.flymetothemcoo.adapter262.client.gui;

import dev.hiore.components.ComponentContext;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.layout.LayoutStyle;

/** First, non-interactive slot of a Vue group. Use the actual flex frame, including its padding. */
final class StudioBackdrop extends GarageWidget {
    private final boolean inset;

    StudioBackdrop(ComponentContext context) {
        this(context, false);
    }

    private StudioBackdrop(ComponentContext context, boolean inset) {
        super(context);
        this.inset = inset;
        style().position(LayoutStyle.Position.ABSOLUTE);
    }

    static StudioBackdrop quickSettings(ComponentContext context) {
        return new StudioBackdrop(context, true);
    }

    @Override
    public boolean contains(float x, float y) {
        return false;
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        Rect2f b = parent().bounds();
        if (b.isEmpty()) {
            return;
        }
        if (inset) {
            roundedPanel(ctx, b.x(), b.y(), b.width(), b.height(),
                    MoonlightTheme.RADIUS_LG - parent().parent().style().padding().bottom(),
                    MoonlightTheme.BG_SUNKEN, MoonlightTheme.BORDER_SUBTLE);
        } else {
            floatingPanel(ctx, b.x(), b.y(), b.width(), b.height(), MoonlightTheme.RADIUS_LG,
                    MoonlightTheme.BG_GLASS, MoonlightTheme.BORDER_GLASS);
        }
    }
}
