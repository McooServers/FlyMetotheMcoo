package dev.flymetothemcoo.adapter262.client.gui;

import dev.hiore.components.IconKey;
import dev.hiore.components.IconRegistry;
import dev.hiore.components.render.CustomRenderContext;
import dev.hiore.components.render.OreCustomRender;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.SizeToken;

/** Local, softly feathered reflections. Only HiOre's rounded surface defines the silhouette. */
final class GlassReflection implements OreCustomRender {
    private static final IconKey TOP;
    private static final IconKey BOTTOM;
    private static final IconKey BUTTON;

    static {
        String edge = lobe(0, 63, 53, 9) + lobe(0, 52, 8, 14);
        TOP = register("top", 0, edge);
        BOTTOM = register("bottom", 180, edge);
        BUTTON = register("button", -30, lobe(19, 36, 15, 13));
    }

    private final Rect2f icon = new Rect2f();
    private Rect2f panel;
    private float radius;

    GlassReflection at(Rect2f bounds, float r) {
        panel = bounds;
        radius = r;
        return this;
    }

    @Override
    public void render(CustomRenderContext view) {
        // A circle has no straight section. Its light stays inside the disc at every scale.
        if (panel.width() <= 2f * radius) {
            view.icon(panel, BUTTON, ColorRole.BEVEL_LIGHT);
            return;
        }
        // The square SVGs start past the tangent. Their transparent ends fade before the arc.
        int size = (int) Math.min(view.size(SizeToken.LOGO_LG),
                Math.min(panel.width() - 2f * radius, panel.height()));
        if (size <= 0) {
            return;
        }
        icon.set(panel.x() + radius, panel.y(), size, size);
        view.icon(icon, TOP, ColorRole.BEVEL_LIGHT);
        icon.set(panel.right() - radius - size, panel.bottom() - size, size, size);
        view.icon(icon, BOTTOM, ColorRole.WELL_RIM);
    }

    private static IconKey register(String name, int angle, String shapes) {
        IconKey key = IconKey.of("flymetothemcoo:svg/glass_" + name);
        IconRegistry.registerSvg(key, """
                <svg viewBox="0 0 128 128" fill="currentColor">
                  <g transform="rotate(%s 64 64)">%s</g>
                </svg>
                """.formatted(angle, shapes));
        return key;
    }

    // HiOre's static SVG subset supports opacity and ellipses. At 8-bit alpha each layer
    // contributes two levels for BEVEL_LIGHT and one for the dimmer WELL_RIM.
    private static String lobe(int cy, int rx, int ry, int steps) {
        StringBuilder svg = new StringBuilder();
        for (int i = 1; i <= steps; i++) {
            float scale = (float) i / steps;
            svg.append("<ellipse cx=\"64\" cy=\"").append(cy)
                    .append("\" rx=\"").append(rx * scale).append("\" ry=\"").append(ry * scale)
                    .append("\" fill-opacity=\"0.008\"/>");
        }
        return svg.toString();
    }
}
