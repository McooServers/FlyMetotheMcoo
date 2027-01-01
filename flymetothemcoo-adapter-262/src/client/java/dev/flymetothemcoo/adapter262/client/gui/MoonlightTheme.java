package dev.flymetothemcoo.adapter262.client.gui;

import dev.hiore.theme.ButtonAppearance;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.FormAppearance;
import dev.hiore.theme.OreTheme;
import dev.hiore.theme.OreTokens;
import dev.hiore.theme.ToggleAppearance;

/**
 * Unified "Moonlight" avionics showroom design tokens derived from {@link OreTokens#SOFT}.
 *
 * <p>Activates HiOre 2.0 rounded controls and spring transitions with frosted midnight-navy
 * glass surfaces, silver-blue hairline borders and sky-cyan telemetry accents. Shared ARGB
 * constants are exposed for custom {@code <slot>} canvas renderers.</p>
 */
final class MoonlightTheme {
    static final int BG_BACKDROP = 0x66060912;
    static final int BG_GLASS = 0xD80F111A;
    static final int BG_CARD = 0xD8161B29;
    static final int BG_SUNKEN = 0xDD0B0E17;
    static final int BG_RAISED = 0xE01F273B;
    static final int BORDER_GLASS = 0x38BBCFE5;
    static final int BORDER_SUBTLE = 0x24BBCFE5;
    static final int ACCENT_CYAN = 0xFF38BDF8;
    static final int ACCENT_CYAN_DEEP = 0xFF0EA5E9;
    static final int ACCENT_CYAN_SOFT = 0xFF7DD3FC;
    static final int TELEMETRY_GREEN = 0xFF4ADE80;
    static final int TELEMETRY_AMBER = 0xFFF5B041;
    static final int TELEMETRY_ORANGE = 0xFFFB923C;
    static final int TELEMETRY_RED = 0xFFF87171;
    static final int TELEMETRY_VIOLET = 0xFFA78BFA;
    static final int TEXT_PRIMARY = 0xFFFFFDF7;
    static final int TEXT_SECONDARY = 0xFFBBCFE5;
    static final int TEXT_MUTED = 0xFF94A3B8;
    static final int TEXT_DISABLED = 0xFF8FA0B8;
    static final int TEXT_ON_LIGHT = 0xFF0F172A;

    static final OreTheme THEME = OreTokens.SOFT.derive()
            .formAppearance(FormAppearance.ROUNDED)
            .buttonAppearance(ButtonAppearance.ROUNDED)
            .toggleAppearance(ToggleAppearance.ROUNDED)
            .override(ColorRole.BACKDROP, BG_BACKDROP)
            .override(ColorRole.SURFACE_BASE, BG_GLASS)
            .override(ColorRole.SURFACE_CARD, BG_CARD)
            .override(ColorRole.SURFACE_SUNKEN, BG_SUNKEN)
            .override(ColorRole.SURFACE_RAISED_DEFAULT, BG_RAISED)
            .override(ColorRole.SURFACE_RAISED_HOVER, 0xEA28334D)
            .override(ColorRole.SURFACE_RAISED_PRESSED, 0xE6171E2E)
            .override(ColorRole.SURFACE_RAISED_DISABLED, 0xAA161B26)
            .override(ColorRole.BORDER_OUTER, BORDER_GLASS)
            .override(ColorRole.DIVIDER_DARK, 0x2ABBCFE5)
            .override(ColorRole.DIVIDER_LIGHT, 0x40BBCFE5)
            .override(ColorRole.ACCENT_DEFAULT, ACCENT_CYAN_DEEP)
            .override(ColorRole.ACCENT_HOVER, ACCENT_CYAN)
            .override(ColorRole.ACCENT_PRESSED, 0xFF0284C7)
            .override(ColorRole.ACCENT_HIGHLIGHT, ACCENT_CYAN_SOFT)
            .override(ColorRole.ACCENT_DISABLED, 0xFF1E3A52)
            .override(ColorRole.ACCENT_LIP, 0xFF0369A1)
            .override(ColorRole.SECONDARY_DEFAULT, 0xFFD4E0EE)
            .override(ColorRole.SECONDARY_HOVER, 0xFFE6EFF8)
            .override(ColorRole.SECONDARY_PRESSED, 0xFFB8CBE0)
            .override(ColorRole.SECONDARY_DISABLED, 0xFF283142)
            .override(ColorRole.SECONDARY_HIGHLIGHT, 0xFFF1F5F9)
            .override(ColorRole.SECONDARY_HIGHLIGHT_PRESSED, 0xFFCBD5E1)
            .override(ColorRole.SECONDARY_LIP, 0xFF94A3B8)
            .override(ColorRole.DANGER_DEFAULT, 0xFFDC2626)
            .override(ColorRole.DANGER_HOVER, 0xFFEF4444)
            .override(ColorRole.DANGER_PRESSED, 0xFFB91C1C)
            .override(ColorRole.DANGER_DISABLED, 0xFF451E24)
            .override(ColorRole.DANGER_HIGHLIGHT, TELEMETRY_RED)
            .override(ColorRole.DANGER_HIGHLIGHT_PRESSED, 0xFFE05252)
            .override(ColorRole.DANGER_LIP, 0xFF991B1B)
            .override(ColorRole.TEXT_PRIMARY, TEXT_PRIMARY)
            .override(ColorRole.TEXT_SECONDARY, TEXT_SECONDARY)
            .override(ColorRole.TEXT_MUTED, TEXT_MUTED)
            .override(ColorRole.TEXT_DISABLED, TEXT_DISABLED)
            .override(ColorRole.TEXT_ON_LIGHT, TEXT_ON_LIGHT)
            .override(ColorRole.TEXT_ON_ACCENT, 0xFFFFFFFF)
            .override(ColorRole.TEXT_SHADOW, 0x66000000)
            .override(ColorRole.FOCUS_RING, ACCENT_CYAN)
            .override(ColorRole.TOOLTIP_BG, 0xF20B0F1A)
            .override(ColorRole.TOOLTIP_BORDER, 0x50BBCFE5)
            .override(ColorRole.TOAST_INFO_ACCENT, ACCENT_CYAN)
            .override(ColorRole.TOAST_SUCCESS_ACCENT, TELEMETRY_GREEN)
            .override(ColorRole.TOAST_WARNING_ACCENT, TELEMETRY_AMBER)
            .override(ColorRole.TOAST_ERROR_ACCENT, TELEMETRY_RED)
            .override(ColorRole.SCROLL_TRACK, 0x26000000)
            .override(ColorRole.SCROLL_THUMB, 0x7094A3B8)
            .override(ColorRole.SCROLL_THUMB_HOVER, 0xB0BBCFE5)
            .override(ColorRole.SLIDER_FILL, ACCENT_CYAN)
            .override(ColorRole.SLIDER_KNOB, TEXT_PRIMARY)
            .override(ColorRole.SLIDER_KNOB_HOVER, 0xFFFFFFFF)
            .override(ColorRole.SLIDER_TRACK, 0xFF334155)
            .override(ColorRole.SLIDER_TRACK_HIGHLIGHT, 0xFF475569)
            .override(ColorRole.SWITCH_TRACK, 0xFF334155)
            .override(ColorRole.SWITCH_TRACK_HIGHLIGHT, 0xFF475569)
            .override(ColorRole.SWITCH_THUMB, TEXT_PRIMARY)
            .override(ColorRole.CHECKBOX_TRACK, 0xFF475569)
            .override(ColorRole.CHECKBOX_TRACK_HIGHLIGHT, 0xFF64748B)
            .override(ColorRole.PROGRESS_FILL, ACCENT_CYAN)
            .override(ColorRole.PROGRESS_FILL_LIP, 0xFF0284C7)
            .override(ColorRole.GAUGE_TICK, 0x33BBCFE5)
            .override(ColorRole.CARET, TEXT_PRIMARY)
            .override(ColorRole.SELECTION, 0x550EA5E9)
            .override(ColorRole.SLOT_HOVER, 0x3338BDF8)
            .override(ColorRole.ICON_PRIMARY, TEXT_PRIMARY)
            .override(ColorRole.ICON_MUTED, TEXT_MUTED)
            .build();

    private MoonlightTheme() {
    }
}
