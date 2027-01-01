package dev.flymetothemcoo.adapter262.client.gui;

import dev.hiore.components.ComponentContext;
import dev.hiore.components.KeyCodes;
import dev.hiore.components.KeyConflictPolicy;
import dev.hiore.components.OreKeybind;
import dev.hiore.components.platform.IInputEvent;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.theme.ControlState;
import dev.hiore.theme.TypeRole;

/** Rounded presentation of a real HiOre keybind. Its child owns hit testing, focus and capture. */
final class StudioKeybind extends GarageWidget {
    private final OreKeybind control;
    private boolean wasCapturing;

    StudioKeybind(ComponentContext context) {
        super(context);
        control = new OreKeybind(context, KeyConflictPolicy.WARN);
        control.style().height(Float.NaN).flexGrow(1f);
        addChild(control);
    }

    OreKeybind control() {
        return control;
    }

    boolean isCapturing() {
        return control.isFocused() && control.isCapturing();
    }

    @Override
    public void update(float deltaSeconds) {
        if (control.isCapturing() && !control.isFocused()) {
            control.keyPressed(KeyCodes.ESCAPE, 0);
        }
        boolean capturing = isCapturing();
        if (capturing && !wasCapturing) playClick();
        wasCapturing = capturing;
        super.update(deltaSeconds);
    }

    /** HiOre 26.74.106 normally routes these keys to focus navigation or modal dismissal first. */
    static boolean routeNavigationKey(StudioKeybind target, IInputEvent event) {
        if (target == null || !target.isCapturing() || event.kind() != IInputEvent.Kind.KEY_DOWN) {
            return false;
        }
        return switch (event.code()) {
            case KeyCodes.TAB, KeyCodes.LEFT, KeyCodes.RIGHT, KeyCodes.UP, KeyCodes.DOWN,
                    KeyCodes.ESCAPE -> target.control.keyPressed(event.code(), event.modifiers());
            default -> false;
        };
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        float x = bounds().x();
        float y = bounds().y();
        float w = bounds().width();
        float h = bounds().height();
        boolean capturing = isCapturing();
        boolean conflict = control.isConflict() && !capturing;
        boolean hover = control.state() == ControlState.HOVER;
        int fg = capturing ? MoonlightTheme.TEXT_ON_TITANIUM
                : conflict ? 0xFFFFC4C4 : MoonlightTheme.TEXT_PRIMARY;
        int bg = capturing ? MoonlightTheme.ACCENT_TITANIUM : conflict ? 0xE15D252F
                : hover ? MoonlightTheme.BG_RAISED_HOVER : MoonlightTheme.BG_SUNKEN;
        int rim = conflict ? MoonlightTheme.TELEMETRY_RED : hover || control.isFocusRingVisible()
                ? MoonlightTheme.BORDER_HOVER : MoonlightTheme.BORDER_SUBTLE;
        roundedPanel(ctx, x, y, w, h, MoonlightTheme.RADIUS_SM, bg, rim);

        String display = capturing
                ? GarageTexts.tr("flymetothemcoo.gui.keybind.press", "按键…")
                : context.keybind().displayName(control.keyCode());
        float ty = y + (h - TypeRole.LABEL.lineHeight()) * 0.5f;
        textCentered(ctx, display, x + w * 0.5f, ty, TypeRole.LABEL, fg);
        if (conflict) {
            text(ctx, "!", bounds().right() - 10f, ty, TypeRole.LABEL, fg);
        }
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        // The value is already centred above. Suppress OreKeybind's default left-aligned legend.
    }
}
