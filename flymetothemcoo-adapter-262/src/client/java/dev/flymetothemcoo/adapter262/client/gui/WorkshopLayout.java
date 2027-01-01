package dev.flymetothemcoo.adapter262.client.gui;

import dev.hiore.components.ComponentContext;
import dev.hiore.components.scene.SceneModel;
import dev.hiore.core.geom.Insets;
import dev.hiore.theme.Space;

/** Shared metrics for the two workshop Vue rows and their action bars. */
final class WorkshopLayout {
    static final float WIDTH = 680f;
    static final float HEIGHT = 392f;
    static final float CONTENT_HEIGHT = HEIGHT - StudioModalFrame.HEADER_HEIGHT;
    static final float LEFT_WIDTH = 342f;
    static final float RIGHT_WIDTH = 304f;
    static final float PANEL_HEIGHT = 312f;
    static final float TOP = 8f;
    static final float INSET = (WIDTH - LEFT_WIDTH - RIGHT_WIDTH - Space.MD.value()) * 0.5f;
    static final float RIGHT_X = WIDTH - INSET - RIGHT_WIDTH;
    static final float FOOTER_LINE = TOP + PANEL_HEIGHT + 6f;
    static final float BUTTON_TOP = FOOTER_LINE + 6f;
    static final float BUTTON_HEIGHT = 20f;

    private WorkshopLayout() {
    }

    static VuePageBridge.Mounted mount(SceneModel scene, ComponentContext context) {
        return VuePageBridge.mount(scene, context, WIDTH, CONTENT_HEIGHT,
                new Insets(TOP, INSET, CONTENT_HEIGHT - TOP - PANEL_HEIGHT, INSET), 0f);
    }
}
