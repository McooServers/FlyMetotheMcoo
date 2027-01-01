package dev.flymetothemcoo.adapter262.client.gui;

import dev.hiore.components.ComponentContext;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.theme.TypeRole;

/**
 * Non-interactive window chrome: title bar, tab strip background and outer border.
 *
 * <p>{@link #contains(float, float)} is always false so the chrome never steals pointer input
 * from the widgets layered above it.</p>
 */
final class GarageChrome extends GarageWidget {
    private static final int TITLE_BAR = 0xFF454647;
    private static final int TAB_STRIP = 0xFF232425;
    private static final int BORDER = 0xFF141415;

    private final String title;
    private final boolean tabStrip;

    GarageChrome(ComponentContext context, String title, boolean tabStrip) {
        super(context);
        this.title = title;
        this.tabStrip = tabStrip;
        style().position(dev.hiore.layout.LayoutStyle.Position.ABSOLUTE)
                .left(0f).top(0f).width(800f).height(450f);
    }

    @Override
    public boolean contains(float x, float y) {
        return false;
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        rect(ctx, 0f, 0f, 800f, 20f, TITLE_BAR);
        // Continuous 1px separator at y=20; no grey gap between the title bar and tab strip.
        rect(ctx, 0f, 20f, 800f, 1f, BORDER);
        if (tabStrip) {
            rect(ctx, 0f, 21f, 800f, 20f, TAB_STRIP);
        }
        outline(ctx, 0f, 0f, 800f, 450f, 1f, BORDER);
        GarageBrandLogo.draw(ctx, 22f, 3f, 14f);
        text(ctx, title, 39f, (20f - TypeRole.BODY.lineHeight()) * 0.5f, TypeRole.BODY, WHITE);
    }
}