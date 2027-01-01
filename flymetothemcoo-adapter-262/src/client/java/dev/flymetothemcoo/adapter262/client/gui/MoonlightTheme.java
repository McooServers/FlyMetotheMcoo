package dev.flymetothemcoo.adapter262.client.gui;

import dev.hiore.theme.Border;
import dev.hiore.theme.ButtonAppearance;
import dev.hiore.theme.ButtonVariant;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.ControlState;
import dev.hiore.theme.FormAppearance;
import dev.hiore.theme.OreTheme;
import dev.hiore.theme.OreTokens;
import dev.hiore.theme.Radius;
import dev.hiore.theme.StateStyle;
import dev.hiore.theme.ToggleAppearance;

/**
 * Obsidian Acrylic &amp; Titanium Studio design tokens.
 *
 * <p>Balances translucent dark acrylic surfaces ({@code ~41%–65%} alpha) with specular white rims,
 * emerald ON toggles (distinct from the white thumb), visible OFF rails, frosted raised secondary
 * buttons and high-contrast Titanium White primary actions.</p>
 */
final class MoonlightTheme {
    // Transparent backdrop: GPU Gaussian blur + edge-to-edge scrim are drawn by ModalBlurOverlay.
    static final int BG_BACKDROP = 0x00000000;
    static final int BG_GLASS = 0x6E1E1E26;
    static final int BG_CARD = 0x6824242E;
    static final int BG_MODAL = 0xA618181F;
    static final int BG_SUNKEN = 0x66121218;
    static final int BG_RAISED = 0xB8383844;
    static final int BG_RAISED_HOVER = 0xD8484856;

    // Specular white micro-borders instead of muddy blue/grey outlines.
    static final int BORDER_GLASS = 0x30FFFFFF;
    static final int BORDER_SUBTLE = 0x1AFFFFFF;
    static final int BORDER_HOVER = 0x52FFFFFF;

    // Primary button accent: crisp Titanium White (solid pass, never border>0 which darkens SDF!).
    static final int ACCENT_TITANIUM = 0xFFF4F4F5;
    static final int ACCENT_TITANIUM_HOVER = 0xFFFFFFFF;
    static final int ACCENT_TITANIUM_PRESSED = 0xFFD4D4D8;
    static final int TEXT_ON_TITANIUM = 0xFF0B0B0D;

    // Compatibility aliases mapped to restrained titanium/platinum tones.
    static final int ACCENT_CYAN = 0xFFE4E4E7;
    static final int ACCENT_CYAN_DEEP = 0xFFF4F4F5;
    static final int ACCENT_CYAN_SOFT = 0xFFF4F4F5;
    static final int TELEMETRY_VIOLET = 0xFFD4D4D8;

    // Restrained semantic telemetry accents (toggles, gauges, charts, status dots).
    static final int TELEMETRY_GREEN = 0xFF22C55E;
    static final int TELEMETRY_GREEN_HOVER = 0xFF34D399;
    static final int TELEMETRY_AMBER = 0xFFFBBF24;
    static final int TELEMETRY_ORANGE = 0xFFFB923C;
    static final int TELEMETRY_RED = 0xFFF87171;
    static final int TELEMETRY_SILVER = 0xFFD4D4D8;

    // 4-step neutral typography scale.
    static final int TEXT_PRIMARY = 0xFFF4F4F5;
    static final int TEXT_SECONDARY = 0xFFC2C2CA;
    static final int TEXT_MUTED = 0xFF94949E;
    static final int TEXT_DISABLED = 0xFF72727C;
    static final int TEXT_ON_LIGHT = 0xFF0B0B0D;

    // Concentric radius scale.
    static final int RADIUS_SM = 6;
    static final int RADIUS_MD = 10;
    static final int RADIUS_LG = 16;

    static final OreTheme THEME = buildTheme();

    private static OreTheme buildTheme() {
        OreTheme.Builder b = OreTokens.SOFT.derive()
                .formAppearance(FormAppearance.ROUNDED)
                .buttonAppearance(ButtonAppearance.ROUNDED)
                .toggleAppearance(ToggleAppearance.ROUNDED)
                .override(Radius.SM, RADIUS_SM)
                .override(Radius.MD, RADIUS_MD)
                .override(Radius.LG, RADIUS_LG)
                .override(ColorRole.BACKDROP, BG_BACKDROP)
                .override(ColorRole.SURFACE_BASE, BG_GLASS)
                .override(ColorRole.SURFACE_CARD, BG_MODAL)
                .override(ColorRole.SURFACE_SUNKEN, BG_SUNKEN)
                .override(ColorRole.SURFACE_RAISED_DEFAULT, BG_RAISED)
                .override(ColorRole.SURFACE_RAISED_HOVER, BG_RAISED_HOVER)
                .override(ColorRole.SURFACE_RAISED_PRESSED, 0xCC2A2A34)
                .override(ColorRole.SURFACE_RAISED_DISABLED, 0x66202028)
                .override(ColorRole.BORDER_OUTER, BORDER_GLASS)
                .override(ColorRole.DIVIDER_DARK, BORDER_SUBTLE)
                .override(ColorRole.DIVIDER_LIGHT, BORDER_GLASS)
                // Toggles & sliders use crisp emerald ON track contrasting strongly with white knob.
                .override(ColorRole.ACCENT_DEFAULT, TELEMETRY_GREEN)
                .override(ColorRole.ACCENT_HOVER, TELEMETRY_GREEN_HOVER)
                .override(ColorRole.ACCENT_PRESSED, 0xFF16A34A)
                .override(ColorRole.ACCENT_HIGHLIGHT, ACCENT_TITANIUM_HOVER)
                .override(ColorRole.ACCENT_DISABLED, 0x552E2E38)
                .override(ColorRole.ACCENT_LIP, 0xFF15803D)
                // Primary buttons reuse Titanium White tokens via overrideState below.
                .override(ColorRole.SECONDARY_DEFAULT, BG_RAISED)
                .override(ColorRole.SECONDARY_HOVER, BG_RAISED_HOVER)
                .override(ColorRole.SECONDARY_PRESSED, 0xCC2A2A34)
                .override(ColorRole.SECONDARY_DISABLED, 0x66202028)
                .override(ColorRole.SECONDARY_HIGHLIGHT, ACCENT_TITANIUM)
                .override(ColorRole.SECONDARY_HIGHLIGHT_PRESSED, ACCENT_TITANIUM_PRESSED)
                .override(ColorRole.SECONDARY_LIP, BORDER_GLASS)
                .override(ColorRole.DANGER_DEFAULT, 0xFFDC2626)
                .override(ColorRole.DANGER_HOVER, 0xFFEF4444)
                .override(ColorRole.DANGER_PRESSED, 0xFFB91C1C)
                .override(ColorRole.DANGER_DISABLED, 0x553B1519)
                .override(ColorRole.DANGER_HIGHLIGHT, TELEMETRY_RED)
                .override(ColorRole.DANGER_HIGHLIGHT_PRESSED, 0xFFE05252)
                .override(ColorRole.DANGER_LIP, 0xFF991B1B)
                .override(ColorRole.TEXT_PRIMARY, TEXT_PRIMARY)
                .override(ColorRole.TEXT_SECONDARY, TEXT_SECONDARY)
                .override(ColorRole.TEXT_MUTED, TEXT_MUTED)
                .override(ColorRole.TEXT_DISABLED, TEXT_DISABLED)
                .override(ColorRole.TEXT_ON_LIGHT, TEXT_ON_LIGHT)
                .override(ColorRole.TEXT_ON_ACCENT, TEXT_ON_TITANIUM)
                .override(ColorRole.TEXT_SHADOW, 0x55000000)
                .override(ColorRole.FOCUS_RING, 0x99FFFFFF)
                .override(ColorRole.TOOLTIP_BG, 0xEC101016)
                .override(ColorRole.TOOLTIP_BORDER, 0x38FFFFFF)
                .override(ColorRole.TOAST_INFO_ACCENT, ACCENT_TITANIUM)
                .override(ColorRole.TOAST_SUCCESS_ACCENT, TELEMETRY_GREEN)
                .override(ColorRole.TOAST_WARNING_ACCENT, TELEMETRY_AMBER)
                .override(ColorRole.TOAST_ERROR_ACCENT, TELEMETRY_RED)
                .override(ColorRole.SCROLL_TRACK, 0x22FFFFFF)
                .override(ColorRole.SCROLL_THUMB, 0x66FFFFFF)
                .override(ColorRole.SCROLL_THUMB_HOVER, 0x99FFFFFF)
                .override(ColorRole.SLIDER_FILL, 0xFFE4E4E7)
                .override(ColorRole.SLIDER_KNOB, 0xFFFFFFFF)
                .override(ColorRole.SLIDER_KNOB_HOVER, 0xFFFFFFFF)
                .override(ColorRole.SLIDER_TRACK, 0xAA4E4E5A)
                .override(ColorRole.SLIDER_TRACK_HIGHLIGHT, 0xCC646472)
                // Clearly visible OFF switch track over dark acrylic cards.
                .override(ColorRole.SWITCH_TRACK, 0xCC646472)
                .override(ColorRole.SWITCH_TRACK_HIGHLIGHT, 0xDD787888)
                .override(ColorRole.SWITCH_THUMB, 0xFFFFFFFF)
                .override(ColorRole.CHECKBOX_TRACK, 0xBB565664)
                .override(ColorRole.CHECKBOX_TRACK_HIGHLIGHT, 0xDD6C6C7C)
                .override(ColorRole.PROGRESS_FILL, TELEMETRY_GREEN)
                .override(ColorRole.PROGRESS_FILL_LIP, 0xFF15803D)
                .override(ColorRole.GAUGE_TICK, 0x2EFFFFFF)
                .override(ColorRole.CARET, TEXT_PRIMARY)
                .override(ColorRole.SELECTION, 0x44FFFFFF)
                .override(ColorRole.SLOT_HOVER, 0x28FFFFFF)
                .override(ColorRole.ICON_PRIMARY, TEXT_PRIMARY)
                .override(ColorRole.ICON_MUTED, TEXT_MUTED);

        // PRIMARY buttons stay crisp inverted Titanium White while toggles use emerald ACCENT_DEFAULT.
        b.overrideState(ButtonVariant.PRIMARY, ControlState.DEFAULT,
                new StateStyle(ColorRole.SECONDARY_HIGHLIGHT, ColorRole.ACCENT_HIGHLIGHT,
                        ColorRole.ACCENT_HIGHLIGHT, ColorRole.SECONDARY_LIP,
                        ColorRole.TEXT_ON_LIGHT, ColorRole.FOCUS_RING, 0, Border.LIP_BUTTON.value()));
        b.overrideState(ButtonVariant.PRIMARY, ControlState.FOCUSED,
                new StateStyle(ColorRole.SECONDARY_HIGHLIGHT, ColorRole.ACCENT_HIGHLIGHT,
                        ColorRole.ACCENT_HIGHLIGHT, ColorRole.SECONDARY_LIP,
                        ColorRole.TEXT_ON_LIGHT, ColorRole.FOCUS_RING, 0, Border.LIP_BUTTON.value()));
        b.overrideState(ButtonVariant.PRIMARY, ControlState.HOVER,
                new StateStyle(ColorRole.ACCENT_HIGHLIGHT, ColorRole.ACCENT_HIGHLIGHT,
                        ColorRole.ACCENT_HIGHLIGHT, ColorRole.SECONDARY_LIP,
                        ColorRole.TEXT_ON_LIGHT, ColorRole.FOCUS_RING, 0, Border.LIP_BUTTON.value()));
        b.overrideState(ButtonVariant.PRIMARY, ControlState.PRESSED,
                new StateStyle(ColorRole.SECONDARY_HIGHLIGHT_PRESSED, ColorRole.SECONDARY_HIGHLIGHT_PRESSED,
                        ColorRole.SECONDARY_HIGHLIGHT_PRESSED, ColorRole.SECONDARY_HIGHLIGHT_PRESSED,
                        ColorRole.TEXT_ON_LIGHT, ColorRole.FOCUS_RING, 2, 0));
        b.overrideState(ButtonVariant.PRIMARY, ControlState.DISABLED,
                new StateStyle(ColorRole.ACCENT_DISABLED, ColorRole.ACCENT_DISABLED,
                        ColorRole.ACCENT_DISABLED, ColorRole.ACCENT_DISABLED,
                        ColorRole.TEXT_DISABLED, null, 2, 0));

        // SECONDARY buttons use clearly visible frosted slate acrylic + crisp white text.
        b.overrideState(ButtonVariant.SECONDARY, ControlState.DEFAULT,
                new StateStyle(ColorRole.SURFACE_RAISED_DEFAULT, ColorRole.SECONDARY_HIGHLIGHT,
                        ColorRole.SECONDARY_HIGHLIGHT, ColorRole.SECONDARY_LIP,
                        ColorRole.TEXT_PRIMARY, ColorRole.FOCUS_RING, 0, Border.LIP_BUTTON.value()));
        b.overrideState(ButtonVariant.SECONDARY, ControlState.FOCUSED,
                new StateStyle(ColorRole.SURFACE_RAISED_DEFAULT, ColorRole.SECONDARY_HIGHLIGHT,
                        ColorRole.SECONDARY_HIGHLIGHT, ColorRole.SECONDARY_LIP,
                        ColorRole.TEXT_PRIMARY, ColorRole.FOCUS_RING, 0, Border.LIP_BUTTON.value()));
        b.overrideState(ButtonVariant.SECONDARY, ControlState.HOVER,
                new StateStyle(ColorRole.SURFACE_RAISED_HOVER, ColorRole.SECONDARY_HIGHLIGHT,
                        ColorRole.SECONDARY_HIGHLIGHT, ColorRole.SECONDARY_LIP,
                        ColorRole.TEXT_PRIMARY, ColorRole.FOCUS_RING, 0, Border.LIP_BUTTON.value()));
        b.overrideState(ButtonVariant.SECONDARY, ControlState.PRESSED,
                new StateStyle(ColorRole.SURFACE_RAISED_PRESSED, ColorRole.SECONDARY_HIGHLIGHT_PRESSED,
                        ColorRole.SECONDARY_HIGHLIGHT_PRESSED, ColorRole.SURFACE_RAISED_PRESSED,
                        ColorRole.TEXT_PRIMARY, ColorRole.FOCUS_RING, 2, 0));
        b.overrideState(ButtonVariant.SECONDARY, ControlState.DISABLED,
                new StateStyle(ColorRole.SURFACE_RAISED_DISABLED, ColorRole.SURFACE_RAISED_DISABLED,
                        ColorRole.SURFACE_RAISED_DISABLED, ColorRole.SURFACE_RAISED_DISABLED,
                        ColorRole.TEXT_DISABLED, null, 2, 0));
        return b.build();
    }

    private MoonlightTheme() {
    }
}
