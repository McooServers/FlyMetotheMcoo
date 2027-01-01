package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.gui.preview.GarageGameObjectRenderer;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.OreModal;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.geom.Rect2f;

/**
 * Non-interactive backdrop stratum placed immediately beneath the topmost open {@code OreModal}.
 *
 * <p>Triggers MC 26.2's single-per-frame GPU Gaussian blur over the world, primary garage and any
 * lower stacked modal, then paints a seamless edge-to-edge obsidian acrylic scrim.</p>
 */
final class ModalBlurOverlay extends GarageWidget {
    private static final int SCRIM_ARGB = 0x4808080A;

    private OreModal topModal;

    void setTopModal(OreModal modal) {
        this.topModal = modal;
    }

    ModalBlurOverlay(ComponentContext context) {
        super(context);
    }

    @Override
    public boolean contains(float x, float y) {
        return false;
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        if (context.gameObjectRenderer() instanceof GarageGameObjectRenderer renderer) {
            renderer.blurBeforeModal(SCRIM_ARGB);
        }
        // The content tree clips to its own frame. Paint the shadow underneath the top dialog.
        if (topModal != null && topModal.isOpen() && topModal.content() != null) {
            Rect2f b = topModal.content().bounds();
            if (!b.isEmpty()) {
                shadow(ctx, b.x(), b.y(), b.width(), b.height(), MoonlightTheme.RADIUS_LG);
            }
        }
    }
}
