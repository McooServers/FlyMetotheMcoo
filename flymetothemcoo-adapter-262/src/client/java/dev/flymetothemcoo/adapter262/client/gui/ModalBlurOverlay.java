package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.gui.preview.GarageGameObjectRenderer;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.platform.IRenderContext;

/**
 * Non-interactive backdrop stratum placed immediately beneath the topmost open {@code OreModal}.
 *
 * <p>Triggers MC 26.2's single-per-frame GPU Gaussian blur over the world, primary garage and any
 * lower stacked modal, then paints a seamless edge-to-edge obsidian acrylic scrim.</p>
 */
final class ModalBlurOverlay extends GarageWidget {
    private static final int SCRIM_ARGB = 0x4808080A;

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
    }
}
