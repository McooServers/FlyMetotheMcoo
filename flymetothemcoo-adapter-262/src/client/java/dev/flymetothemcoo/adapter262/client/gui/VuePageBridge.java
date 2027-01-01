package dev.flymetothemcoo.adapter262.client.gui;

import dev.hiore.components.ComponentContext;
import dev.hiore.components.ComponentTree;
import dev.hiore.components.OreButton;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreWidget;
import dev.hiore.components.scene.SceneInstance;
import dev.hiore.components.scene.SceneModel;
import dev.hiore.core.geom.Insets;
import dev.hiore.layout.LayoutStyle;

/**
 * Lightweight sizing bridge that mounts any HiOre Vue 3 AOT {@link SceneModel} inside an
 * arbitrary-sized transparent container while retaining full reactive {@code sync(tree)} support.
 */
final class VuePageBridge {
    record Mounted(OreWidget root, ComponentTree tree) {
    }

    private VuePageBridge() {
    }

    static Mounted mount(SceneModel sceneModel, ComponentContext context, float width, float height,
                         Insets padding, float gap) {
        SceneInstance instance = sceneModel.withTransparentRoot().instantiate(context);
        OreWidget root = instance.root();
        root.style()
                .direction(LayoutStyle.Direction.COLUMN)
                .width(width)
                .height(height)
                .padding(padding == null ? new Insets(0f, 0f, 0f, 0f) : padding)
                .gap(Math.max(0f, gap));
        for (OreWidget child : root.children()) {
            child.style().flexGrow(1f);
        }
        normalizeFlexLabels(root);
        return new Mounted(root, instance.tree());
    }

    /**
     * HiOre's Vue AOT compiler emits a fixed {@code 336px} width on generated flex {@link OreLabel}
     * widgets. Clearing that width to {@code NaN} lets flex containers size and clip labels
     * naturally — while preserving explicit widths on {@code ABSOLUTE}-positioned labels inside
     * custom slots (otherwise settings/keybind/slider labels collapse to 0px!).
     */
    static void normalizeFlexLabels(OreWidget widget) {
        if (widget instanceof OreButton button) GarageMaterials.style(button);
        if (widget instanceof OreLabel
                && widget.style().position() != LayoutStyle.Position.ABSOLUTE) {
            widget.style().width(Float.NaN).flexShrink(1f);
        }
        for (OreWidget child : widget.children()) {
            normalizeFlexLabels(child);
        }
    }
}
