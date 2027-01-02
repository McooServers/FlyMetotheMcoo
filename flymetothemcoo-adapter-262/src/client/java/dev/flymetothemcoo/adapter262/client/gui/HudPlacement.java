package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.config.ClientSettings.HudOffset;
import dev.flymetothemcoo.adapter262.client.hud.VehicleHudState.Corner;
import dev.hiore.adapter262.HudReservation;
import dev.hiore.components.layout.HudSnapshot;
import dev.hiore.core.geom.Rect2f;

/** All geometry is in the host's logical window. Never add the last frame's displacement. */
final class HudPlacement {
    static final float WIDTH = 168;
    static final float NARROW_SCALE = .8f;
    static final float SHORT_SCALE = .94f;
    static final float COMPACT_SCALE = .72f;
    private final Rect2f bounds = new Rect2f();

    Rect2f bounds() {
        return bounds;
    }

    /** Try the requested scale, then a compact panel. Safety messages take precedence. */
    boolean place(HudSnapshot snapshot, Corner corner, float height, Rect2f banners,
                  HudOffset offset, HudReservation own) {
        float w = snapshot.viewport().width();
        float h = snapshot.viewport().height();
        boolean tiny = w < 530 || h < 300;
        float pad = tiny ? 10 : 18;
        float gap = tiny ? 7 : 12;
        float scale = w < 530 ? NARROW_SCALE : h <= 370 && w < 850 ? SHORT_SCALE : 1f;
        if (corner == Corner.OFF || !snapshot.visible() || w <= pad * 2 || h <= pad * 2) return false;
        scale = Math.min(scale, Math.min((w - 2 * pad) / WIDTH, (h - 2 * pad) / height));
        boolean right = corner == Corner.TOP_RIGHT || corner == Corner.BOTTOM_RIGHT;
        boolean bottom = corner == Corner.BOTTOM_RIGHT || corner == Corner.BOTTOM_LEFT;
        for (;;) {
            float width = WIDTH * scale;
            float size = height * scale;
            float insetX = Math.min(pad + offset.x(), (w - width) * .5f);
            float insetY = Math.min(pad + offset.y(), (h - size) * .5f);
            float x = right ? w - insetX - width : insetX;
            float y = bottom ? h - insetY - size : insetY;
            var areas = snapshot.areas();
            // Each step clears at least one entire obstacle. No sorting or per-frame list copies.
            for (int pass = 0; pass <= areas.size(); pass++) {
                float next = y;
                if (!banners.isEmpty()) {
                    next = avoid(x, y, width, size, bottom, gap, next,
                            banners.x(), banners.y(), banners.right(), banners.bottom());
                }
                for (int i = 0; i < areas.size(); i++) {
                    var area = areas.get(i);
                    if (own != null && !own.yieldsTo(area)) continue;
                    var b = area.bounds();
                    next = avoid(x, y, width, size, bottom, gap, next,
                            b.x(), b.y(), b.right(), b.bottom());
                }
                if (next == y) break;
                y = next;
                if (y < 0 || y + size > h) break;
            }
            if (y >= 0 && y + size <= h) {
                bounds.set(x, y, width, size);
                return true;
            }
            if (scale <= COMPACT_SCALE) return false;
            scale = COMPACT_SCALE;
        }
    }

    private static float avoid(float x, float y, float width, float height, boolean bottom,
                               float gap, float next, float left, float top, float right, float base) {
        if (x >= right + gap || x + width + gap <= left || y >= base + gap || y + height + gap <= top) {
            return next;
        }
        return bottom ? Math.min(next, top - gap - height) : Math.max(next, base + gap);
    }
}
