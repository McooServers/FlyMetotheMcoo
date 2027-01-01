package dev.flymetothemcoo.adapter262.client.gui;

import dev.hiore.adapter262.OreFonts;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreWidget;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.components.platform.TextMetrics;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.Border;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;

/**
 * Small drawing helpers shared by the garage's HiOre widgets.
 *
 * <p>All coordinates are HiOre logical pixels (the 880×495 reference canvas).</p>
 */
abstract class GarageWidget extends OreWidget {
    protected static final int WHITE = 0xFFFFFFFF;
    protected static final int MUTED = MoonlightTheme.TEXT_MUTED;
    protected static final int TEXT_PRIMARY = MoonlightTheme.TEXT_PRIMARY;
    protected static final int TEXT_SECONDARY = MoonlightTheme.TEXT_SECONDARY;
    protected static final int TEXT_DISABLED = MoonlightTheme.TEXT_DISABLED;

    private final Rect2f scratch = new Rect2f();
    private final GlassReflection reflection = new GlassReflection();

    protected GarageWidget(ComponentContext context) {
        super(context);
    }

    protected Rect2f rect(float x, float y, float width, float height) {
        scratch.set(x, y, width, height);
        return scratch;
    }

    /** Two HiOre passes keep the rim from dimming the face, including fully opaque swatches. */
    protected void roundedPanel(IRenderContext ctx, float x, float y, float w, float h,
                                float radius, int fill, int rim) {
        float r = Math.min(radius, Math.min(w, h) * 0.5f);
        ctx.submitSdfRect(rect(x, y, w, h), rim, r, 1f);
        ctx.submitSdfRect(rect(x + 1f, y + 1f, w - 2f, h - 2f), fill, Math.max(0f, r - 1f), 0f);
    }

    /** HiOre uses the same two concentric, borderless fills for rounded modals. */
    protected void glassPanel(IRenderContext ctx, float x, float y, float w, float h,
                              float radius, ColorRole fill, ColorRole rim) {
        float r = Math.min(radius, Math.min(w, h) * 0.5f);
        float edge = context.theme().border(Border.HAIRLINE);
        fillRounded(ctx, rim, x, y, w, h, r);
        fillRounded(ctx, fill, x + edge, y + edge, w - 2f * edge, h - 2f * edge, Math.max(0f, r - edge));
    }

    protected void floatingPanel(IRenderContext ctx, float x, float y, float w, float h,
                                 float radius, ColorRole fill, ColorRole rim) {
        shadow(ctx, x, y, w, h, radius);
        glassPanel(ctx, x, y, w, h, radius, fill, rim);
        reflect(ctx, x, y, w, h, radius);
    }

    protected void reflect(IRenderContext ctx, float x, float y, float w, float h, float radius) {
        customRender(ctx, reflection.at(rect(x, y, w, h), radius));
    }

    /** Low-opacity ambient and contact shadows keep the scenery visible through the face. */
    protected void shadow(IRenderContext ctx, float x, float y, float w, float h, float r) {
        float outer = context.theme().space(Space.XS);
        float inner = context.theme().space(Space.XXS);
        float edge = context.theme().border(Border.HAIRLINE);
        fillRounded(ctx, ColorRole.BEVEL_DARK, x - outer, y - outer * 0.5f,
                w + 2f * outer, h + 2f * outer, r + outer);
        fillRounded(ctx, ColorRole.BEVEL_DARK, x - inner, y - inner * 0.5f,
                w + 2f * inner, h + 2f * inner, r + inner);
        fillRounded(ctx, ColorRole.WELL_SHADOW, x - edge, y, w + 2f * edge, h + 2f * edge, r + edge);
    }

    protected static float centeredTop(float y, float height, TypeRole role) {
        return y + (height - role.lineHeight()) * 0.5f;
    }

    protected void rect(IRenderContext ctx, float x, float y, float width, float height, int argb) {
        if (width <= 0f || height <= 0f) {
            return;
        }
        ctx.submitPixelRect(rect(x, y, width, height), argb);
    }

    protected void outline(IRenderContext ctx, float x, float y, float width, float height,
                           float thickness, int argb) {
        rect(ctx, x, y, width, thickness, argb);
        rect(ctx, x, y + height - thickness, width, thickness, argb);
        rect(ctx, x, y + thickness, thickness, height - thickness * 2f, argb);
        rect(ctx, x + width - thickness, y + thickness, thickness, height - thickness * 2f, argb);
    }

    protected void text(IRenderContext ctx, String value, float x, float top, TypeRole role,
                        int argb) {
        if (value == null || value.isEmpty()) {
            return;
        }
        TextMetrics metrics = context.textMeasurer()
                .measure(new LiteralText(value), role, 0f);
        ctx.submitTextArgb(new LiteralText(value), x, inkTop(role, metrics, top), role, argb);
    }

    protected void textCentered(IRenderContext ctx, String value, float centerX, float top,
                                TypeRole role, int argb) {
        if (value == null || value.isEmpty()) {
            return;
        }
        TextMetrics metrics = context.textMeasurer()
                .measure(new LiteralText(value), role, 0f);
        text(ctx, value, centerX - metrics.width() * 0.5f, top, role, argb);
    }

    /**
     * Chinese titles fall back to the body font in HiOre (the display font is ASCII-only), so a
     * CJK title is scaled to the design 14–16px instead of silently rendering at body size.
     * Under HiOre 2.0's HD font, {@link TypeRole#TITLE} already renders at 13 logical px (vs 9px in
     * vanilla {@code Font}), so ASCII titles scale by {@code 1.35f} instead of double-scaling at
     * {@code 2.0f}.
     */
    protected void title(IRenderContext ctx, String value, float x, float top, int argb) {
        if (value == null || value.isEmpty()) {
            return;
        }
        boolean ascii = isAscii(value);
        float scale = titleScale(ascii, OreFonts.isHdFontActive());
        TypeRole role = ascii ? TypeRole.TITLE : TypeRole.BODY;
        ctx.pushTransform(x, top, scale);
        try {
            ctx.submitTextArgb(new LiteralText(value), 0f, 0f, role, argb);
        } finally {
            ctx.popTransform();
        }
    }

    protected void titleCentered(IRenderContext ctx, String value, float centerX, float top,
                                 int argb) {
        title(ctx, value, centerX - titleWidth(value) * 0.5f, top, argb);
    }

    protected float titleWidth(String value) {
        boolean ascii = isAscii(value);
        return textWidth(value, ascii ? TypeRole.TITLE : TypeRole.BODY)
                * titleScale(ascii, OreFonts.isHdFontActive());
    }

    static float titleScale(boolean ascii, boolean hdFontActive) {
        if (!ascii) {
            return 1.85f;
        }
        return hdFontActive ? 1.35f : 2.0f;
    }

    protected float titleHeight(String value) {
        return 20f;
    }

    private static boolean isAscii(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) > 0x7F) {
                return false;
            }
        }
        return true;
    }

    protected void textRole(IRenderContext ctx, String value, float x, float top, TypeRole role) {
        if (value == null || value.isEmpty()) {
            return;
        }
        TextMetrics metrics = context.textMeasurer()
                .measure(new LiteralText(value), role, 0f);
        ctx.submitText(new LiteralText(value), x, inkTop(role, metrics, top), role,
                ColorRole.TEXT_PRIMARY);
    }

    protected void label(IRenderContext ctx, IText value, float x, float top, TypeRole role,
                         ColorRole color) {
        TextMetrics metrics = context.textMeasurer().measure(value, role, 0f);
        ctx.submitText(value, x, inkTop(role, metrics, top), role, color);
    }

    protected float textWidth(String value, TypeRole role) {
        return context.textMeasurer().measure(new LiteralText(value), role, 0f).width();
    }

    private static float inkTop(TypeRole role, TextMetrics metrics, float top) {
        if (metrics.inkHeight() <= 0) {
            return Math.round(top + (role.lineHeight() - metrics.glyphHeight()) * 0.5f);
        }
        float inkTop = top + (role.lineHeight() - metrics.inkHeight()) * 0.5f;
        return Math.round(inkTop) - metrics.inkTop();
    }

    protected void iconTexture(IRenderContext ctx, String textureId, float x, float y, float size,
                               int argb) {
        if (textureId == null) {
            return;
        }
        ctx.submitTexture(textureId, rect(x, y, size, size), argb);
    }
}