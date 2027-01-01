package dev.flymetothemcoo.adapter262.client.gui;

import dev.hiore.components.ComponentContext;
import dev.hiore.components.KeyCodes;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.theme.TypeRole;
import java.util.function.IntConsumer;

/**
 * Rounded Obsidian Acrylic keybind capture widget replacing HiOre's sharp-cornered legacy
 * {@code OreKeybind}. Supports live conflict highlighting and ESC cancellation.
 */
final class StudioKeybind extends GarageWidget {
    private int keyCode;
    private boolean conflict;
    private boolean capturing;
    private boolean hovered;
    private IntConsumer onChanged;

    StudioKeybind(ComponentContext context) {
        super(context);
    }

    int keyCode() {
        return keyCode;
    }

    void setKeyCode(int keyCode) {
        this.keyCode = keyCode;
    }

    void setOnChanged(IntConsumer onChanged) {
        this.onChanged = onChanged;
    }

    boolean isConflict() {
        return conflict;
    }

    void setConflict(boolean conflict) {
        this.conflict = conflict;
    }

    boolean isCapturing() {
        return capturing;
    }

    @Override
    public void setHovered(boolean hovered) {
        super.setHovered(hovered);
        this.hovered = hovered;
    }

    @Override
    public boolean pointerDown(float x, float y) {
        if (!contains(x, y)) {
            return false;
        }
        capturing = true;
        return true;
    }

    @Override
    public boolean pointerUp(float x, float y) {
        return contains(x, y);
    }

    @Override
    public boolean keyPressed(int key, int modifiers) {
        if (!capturing) {
            return false;
        }
        capturing = false;
        if (key == KeyCodes.ESCAPE) {
            return true;
        }
        keyCode = key;
        if (onChanged != null) {
            onChanged.accept(key);
        }
        return true;
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        float x = bounds().x();
        float y = bounds().y();
        float w = bounds().width();
        float h = bounds().height();
        float r = Math.min(8f, h * 0.5f);

        int bg;
        int fg;
        if (capturing) {
            bg = MoonlightTheme.ACCENT_TITANIUM;
            fg = MoonlightTheme.TEXT_ON_TITANIUM;
        } else if (conflict) {
            bg = hovered ? 0x66EF4444 : 0x48DC2626;
            fg = 0xFFFCA5A5;
        } else {
            bg = hovered ? 0xCC3C3C4A : 0x992C2C36;
            fg = MoonlightTheme.TEXT_PRIMARY;
        }
        ctx.submitSdfRect(rect(x, y, w, h), bg, r, 0f);
        if (!capturing && !conflict) {
            // Subtle bottom/outer specular ring without washing out the fill.
            ctx.submitSdfRect(rect(x, y, w, h), 0x26FFFFFF, r, 1f);
            ctx.submitSdfRect(rect(x + 1f, y + 1f, Math.max(0f, w - 2f), Math.max(0f, h - 2f)),
                    bg, Math.max(0f, r - 1f), 0f);
        }

        String display = capturing
                ? GarageTexts.tr("flymetothemcoo.gui.keybind.press", "按键...")
                : context.keybind().displayName(keyCode);
        if (display == null) {
            display = "";
        }
        float ty = y + (h - TypeRole.CAPTION.lineHeight()) * 0.5f;
        if (conflict && !capturing) {
            text(ctx, display, x + 8f, ty, TypeRole.CAPTION, fg);
            text(ctx, "!", bounds().right() - 10f, ty, TypeRole.CAPTION, MoonlightTheme.TELEMETRY_RED);
        } else {
            textCentered(ctx, display, x + w * 0.5f, ty, TypeRole.CAPTION, fg);
        }
    }
}
