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
 * <p>Synthesizes Apple visionOS specular glass rims, Microsoft Fluent 2 dark translucent acrylic,
 * Linear's neutral carbon palette and Gran Turismo's monochrome titanium vehicle configurator.
 * Concentric radii ({@code SM=6, MD=10, LG=16}) keep nested surfaces optically harmonious.</p>
 */
final class MoonlightTheme {
    // Transparent backdrop: GPU Gaussian blur + edge-to-edge scrim are drawn by ModalBlurOverlay.
    static final int BG_BACKDROP = 0x00000000;
    static final int BG_GLASS = 0x94121215;
    static final int BG_CARD = 0x8A18181C;
    static final int BG_MODAL = 0xBE121216;
    static final int BG_SUNKEN = 0x880B0B0E;
    static final int BG_RAISED = 0x99202026;
    static final int BG_RAISED_HOVER = 0xB82C2C34;

    // Specular white micro-borders instead of muddy blue/grey outlines.
    static final int BORDER_GLASS = 0x24FFFFFF;
    static final int BORDER_SUBTLE = 0x14FFFFFF;
    static final int BORDER_HOVER = 0x44FFFFFF;

    // Primary accent: Titanium White (Gran Turismo / Apple Pro monochrome focus).
    static final int ACCENT_TITANIUM = 0xFFF4F4F5;
    static final int ACCENT_TITANIUM_HOVER = 0xFFFFFFFF;
    static final int ACCENT_TITANIUM_PRESSED = 0xFFD4D4D8;
    static final int TEXT_ON_TITANIUM = 0xFF0B0B0D;

    // Compatibility aliases mapped to restrained titanium/platinum tones (zero neon blue).
    static final int ACCENT_CYAN = 0xFFE4E4E7;
    static final int ACCENT_CYAN_DEEP = 0xFFF4F4F5;
    static final int ACCENT_CYAN_SOFT = 0xFFF4F4F5;
    static final int TELEMETRY_VIOLET = 0xFFD4D4D8;

    // Restrained semantic telemetry accents (used strictly for data status, never UI chrome).
    static final int TELEMETRY_GREEN = 0xFF34D399;
    static final int TELEMETRY_AMBER = 0xFFFBBF24;
    static final int TELEMETRY_ORANGE = 0xFFFB923C;
    static final int TELEMETRY_RED = 0xFFF87171;
    static final int TELEMETRY_SILVER = 0xFFD4D4D8;

    // 4-step neutral typography scale.
    static final int TEXT_PRIMARY = 0xFFF4F4F5;
    static final int TEXT_SECONDARY = 0xFFB4B4BC;
    static final int TEXT_MUTED = 0xFF8A8A94;
    static final int TEXT_DISABLED = 0xFF63636D;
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
                .override(ColorRole.SURFACE_BASE, 0x96121215)
                .override(ColorRole.SURFACE_CARD, BG_MODAL)
                .override(ColorRole.SURFACE_SUNKEN, BG_SUNKEN)
                .override(ColorRole.SURFACE_RAISED_DEFAULT, BG_RAISED)
                .override(ColorRole.SURFACE_RAISED_HOVER, BG_RAISED_HOVER)
                .override(ColorRole.SURFACE_RAISED_PRESSED, 0xCC18181D)
                .override(ColorRole.SURFACE_RAISED_DISABLED, 0x6616161A)
                .override(ColorRole.BORDER_OUTER, BORDER_GLASS)
                .override(ColorRole.DIVIDER_DARK, BORDER_SUBTLE)
                .override(ColorRole.DIVIDER_LIGHT, BORDER_GLASS)
                .override(ColorRole.ACCENT_DEFAULT, ACCENT_TITANIUM)
                .override(ColorRole.ACCENT_HOVER, ACCENT_TITANIUM_HOVER)
                .override(ColorRole.ACCENT_PRESSED, ACCENT_TITANIUM_PRESSED)
                .override(ColorRole.ACCENT_HIGHLIGHT, 0xFFFFFFFF)
                .override(ColorRole.ACCENT_DISABLED, 0x4427272A)
                .override(ColorRole.ACCENT_LIP, 0xFFA1A1AA)
                .override(ColorRole.SECONDARY_DEFAULT, BG_RAISED)
                .override(ColorRole.SECONDARY_HOVER, BG_RAISED_HOVER)
                .override(ColorRole.SECONDARY_PRESSED, 0xCC18181D)
                .override(ColorRole.SECONDARY_DISABLED, 0x5518181C)
                .override(ColorRole.SECONDARY_HIGHLIGHT, 0x33FFFFFF)
                .override(ColorRole.SECONDARY_HIGHLIGHT_PRESSED, 0x22FFFFFF)
                .override(ColorRole.SECONDARY_LIP, BORDER_GLASS)
                .override(ColorRole.DANGER_DEFAULT, 0xFFDC2626)
                .override(ColorRole.DANGER_HOVER, 0xFFEF4444)
                .override(ColorRole.DANGER_PRESSED, 0xFFB91C1C)
                .override(ColorRole.DANGER_DISABLED, 0x443B1519)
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
                .override(ColorRole.FOCUS_RING, 0x88FFFFFF)
                .override(ColorRole.TOOLTIP_BG, 0xEC0E0E12)
                .override(ColorRole.TOOLTIP_BORDER, 0x33FFFFFF)
                .override(ColorRole.TOAST_INFO_ACCENT, ACCENT_TITANIUM)
                .override(ColorRole.TOAST_SUCCESS_ACCENT, TELEMETRY_GREEN)
                .override(ColorRole.TOAST_WARNING_ACCENT, TELEMETRY_AMBER)
                .override(ColorRole.TOAST_ERROR_ACCENT, TELEMETRY_RED)
                .override(ColorRole.SCROLL_TRACK, 0x1AFFFFFF)
                .override(ColorRole.SCROLL_THUMB, 0x55FFFFFF)
                .override(ColorRole.SCROLL_THUMB_HOVER, 0x88FFFFFF)
                .override(ColorRole.SLIDER_FILL, 0xFFE4E4E7)
                .override(ColorRole.SLIDER_KNOB, 0xFFFFFFFF)
                .override(ColorRole.SLIDER_KNOB_HOVER, 0xFFFFFFFF)
                .override(ColorRole.SLIDER_TRACK, 0x553F3F46)
                .override(ColorRole.SLIDER_TRACK_HIGHLIGHT, 0x7752525B)
                .override(ColorRole.SWITCH_TRACK, 0x663F3F46)
                .override(ColorRole.SWITCH_TRACK_HIGHLIGHT, 0x8852525B)
                .override(ColorRole.SWITCH_THUMB, 0xFFFFFFFF)
                .override(ColorRole.CHECKBOX_TRACK, 0x663F3F46)
                .override(ColorRole.CHECKBOX_TRACK_HIGHLIGHT, 0x8852525B)
                .override(ColorRole.PROGRESS_FILL, ACCENT_TITANIUM)
                .override(ColorRole.PROGRESS_FILL_LIP, 0xFFA1A1AA)
                .override(ColorRole.GAUGE_TICK, 0x28FFFFFF)
                .override(ColorRole.CARET, TEXT_PRIMARY)
                .override(ColorRole.SELECTION, 0x44FFFFFF)
                .override(ColorRole.SLOT_HOVER, 0x26FFFFFF)
                .override(ColorRole.ICON_PRIMARY, TEXT_PRIMARY)
                .override(ColorRole.ICON_MUTED, TEXT_MUTED);

        // Fix blinding light-slate SECONDARY buttons: use frosted dark acrylic + light text.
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

        // Disabled PRIMARY buttons also keep readable muted text over dark frosted fill.
        b.overrideState(ButtonVariant.PRIMARY, ControlState.DISABLED,
                new StateStyle(ColorRole.ACCENT_DISABLED, ColorRole.ACCENT_DISABLED,
                        ColorRole.ACCENT_DISABLED, ColorRole.ACCENT_DISABLED,
                        ColorRole.TEXT_DISABLED, null, 2, 0));
        return b.build();
    }

    private MoonlightTheme() {
    }
}
