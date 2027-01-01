package dev.flymetothemcoo.adapter262.client.gui;

import dev.hiore.components.ComponentContext;
import dev.hiore.components.OreButton;
import dev.hiore.components.OreSegmentedControl;
import dev.hiore.components.Orientation;
import dev.hiore.components.OreSlider;
import dev.hiore.components.OreToggle;
import dev.hiore.components.SliderMode;
import dev.hiore.theme.Border;
import dev.hiore.theme.BorderKey;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.MaterialKey;
import dev.hiore.theme.OreTheme;
import dev.hiore.theme.PanelBorder;
import dev.hiore.theme.PanelMaterial;
import dev.hiore.theme.PanelMaterial.Linear;
import dev.hiore.theme.PanelMaterial.Radial;
import dev.hiore.theme.PanelMaterial.Solid;
import dev.hiore.theme.PanelMaterial.Stop;
import dev.hiore.theme.PanelShadow;
import dev.hiore.theme.PanelShadow.Offset;
import dev.hiore.theme.PanelStates;
import dev.hiore.theme.PanelStyle;
import dev.hiore.theme.Radius;
import dev.hiore.theme.ShadowKey;
import dev.hiore.theme.Space;
import java.util.List;
import java.util.function.Consumer;

/** Theme keys shared by Vue surfaces, workshop controls and the floating navigation. */
final class GarageMaterials {
    private static final BorderKey INSET = new BorderKey("inset");
    private static final MaterialKey EMPHASIS = new MaterialKey("emphasis");
    static final PanelStyle SECTION_MARK = new PanelStyle(Radius.PILL, EMPHASIS, null, null);
    private static final MaterialKey PAPER = new MaterialKey("titanium");
    private static final MaterialKey HOT = new MaterialKey("glass-hover");
    private static final MaterialKey DANGER = new MaterialKey("coral");
    private static final MaterialKey FLASH = new MaterialKey("pearl");
    private static final MaterialKey DIALOG = new MaterialKey("dialog");
    private static final ShadowKey CONTACT = new ShadowKey("contact");
    private static final ShadowKey GLOW = new ShadowKey("glow");

    static final PanelStyle FLOATING = new PanelStyle(Radius.PILL, MaterialKey.GLASS, BorderKey.GLASS, ShadowKey.FLOATING);
    static final PanelStyle HOVER = new PanelStyle(Radius.PILL, HOT, BorderKey.GLASS, ShadowKey.FLOATING);
    static final PanelStyle CLOSE = new PanelStyle(Radius.PILL, DANGER, BorderKey.GLASS, ShadowKey.FLOATING);
    private static final MaterialKey INK = new MaterialKey("notice");
    static final PanelStyle NOTICE = new PanelStyle(Radius.PILL, INK, BorderKey.GLASS, ShadowKey.FLOATING);
    static final PanelStyle MODAL = new PanelStyle(Radius.LG, DIALOG, BorderKey.GLASS, ShadowKey.FLOATING);
    static final PanelStyle CARD = new PanelStyle(Radius.LG, MaterialKey.GLASS, BorderKey.GLASS, null);
    static final PanelStyle CARD_HOVER = new PanelStyle(Radius.LG, HOT, BorderKey.GLASS, null);
    static final PanelStyle TRACK = new PanelStyle(Radius.PILL, MaterialKey.WELL, INSET, null);
    static final PanelStyle WELL = new PanelStyle(Radius.MD, MaterialKey.WELL, INSET, null);
    static final PanelStyle SELECTED = new PanelStyle(Radius.PILL, PAPER, BorderKey.GLASS, CONTACT);
    static final PanelStyle STORE = new PanelStyle(Radius.PILL, DANGER, BorderKey.GLASS, CONTACT);
    static final PanelStyle PEARL = new PanelStyle(Radius.PILL, FLASH, null, GLOW);

    private static final MaterialKey BRIGHT = new MaterialKey("titanium-hover");
    private static final MaterialKey PRESSED = new MaterialKey("titanium-pressed");
    private static final MaterialKey SLATE = new MaterialKey("slate");
    private static final MaterialKey SLATE_HOVER = new MaterialKey("slate-hover");
    private static final MaterialKey SLATE_PRESSED = new MaterialKey("slate-pressed");
    private static final MaterialKey DISABLED = new MaterialKey("muted");
    private static final MaterialKey RAIL = new MaterialKey("rail");
    private static final MaterialKey KNOB = new MaterialKey("knob");
    private static final MaterialKey KNOB_HOVER = new MaterialKey("knob-hover");
    private static final MaterialKey ON = new MaterialKey("switch-on");
    private static final MaterialKey OFF = new MaterialKey("switch-off");
    private static final PanelStyle MUTED = part(DISABLED, INSET, null);
    private static final PanelStates TITANIUM = new PanelStates(SELECTED, part(BRIGHT, BorderKey.GLASS, CONTACT),
            part(PRESSED, INSET, null), MUTED, null);
    private static final PanelStates SECONDARY = new PanelStates(part(SLATE, INSET, null),
            part(SLATE_HOVER, BorderKey.GLASS, CONTACT), part(SLATE_PRESSED, INSET, null), MUTED, null);
    private static final PanelStates SLIDER_TRACK = track(RAIL);
    private static final PanelStates SLIDER_FILL = new PanelStates(part(ON, null, null),
            null, null, MUTED, null);
    private static final PanelStates SLIDER_KNOB = new PanelStates(part(KNOB, null, CONTACT),
            part(KNOB_HOVER, null, CONTACT), part(KNOB_HOVER, INSET, null), MUTED, null);
    private static final PanelStates SWITCH_ON = track(ON);
    private static final PanelStates SWITCH_OFF = track(OFF);

    private GarageMaterials() {
    }

    private static PanelStyle part(MaterialKey key, BorderKey border, ShadowKey shadow) {
        return new PanelStyle(Radius.PILL, key, border, shadow);
    }

    private static PanelStates track(MaterialKey key) {
        return new PanelStates(part(key, INSET, null), part(key, BorderKey.GLASS, null),
                null, MUTED, null);
    }

    static void style(OreButton button) {
        switch (button.variant()) {
            case PRIMARY -> button.setPanelStates(TITANIUM);
            case SECONDARY -> button.setPanelStates(SECONDARY);
            default -> { } // Ghost buttons keep the native transparent skin.
        }
    }

    static OreSlider slider(ComponentContext context) {
        return new OreSlider(context, SliderMode.CONTINUOUS).setTrackStates(SLIDER_TRACK)
                .setFillStates(SLIDER_FILL).setKnobStates(SLIDER_KNOB);
    }

    static OreToggle toggle(ComponentContext context, boolean on, Consumer<Boolean> change) {
        OreToggle toggle = new OreToggle(context).setTrackStates(SWITCH_OFF, SWITCH_ON)
                .setThumbStates(TITANIUM);
        toggle.setOn(on);
        toggle.setOnChanged(change);
        return toggle;
    }

    static OreSegmentedControl segments(ComponentContext context, List<String> items, int initial) {
        var control = new OreSegmentedControl(context, Orientation.HORIZONTAL, List.of())
                .setBaseStyle(TRACK).setSelectionStyle(SELECTED)
                .setLabelColors(ColorRole.TEXT_SECONDARY, ColorRole.TEXT_ON_LIGHT,
                        ColorRole.TEXT_DISABLED, ColorRole.TEXT_DISABLED)
                .setAnimated(true).setItems(items);
        control.select(initial);
        return control;
    }

    private static PanelMaterial knob(ColorRole center) {
        return PanelMaterial.of(new Solid(ColorRole.GLASS_LIGHT, 1f),
                new Radial(0.5f, 0.5f, 0.19f, 0.19f, 1f, 1f, List.of(
                        new Stop(0f, center, 1f), new Stop(0.72f, center, 1f),
                        new Stop(1f, center, 0f))));
    }

    private static PanelMaterial slate(ColorRole base) {
        return PanelMaterial.of(new Solid(base, 1f), new Linear(180f, List.of(
                new Stop(0, ColorRole.GLASS_LIGHT, 0.032f),
                new Stop(1, ColorRole.GLASS_SHADOW, 0.04f))));
    }

    private static PanelMaterial satin(ColorRole tone) {
        return PanelMaterial.of(new Solid(tone, 1f), new Linear(180f, List.of(
                new Stop(0, ColorRole.GLASS_LIGHT, 0.115f),
                new Stop(0.48f, ColorRole.GLASS_LIGHT, 0.015f),
                new Stop(1, ColorRole.GLASS_SHADOW, 0.095f))));
    }

    static void register(OreTheme.Builder theme) {
        theme.override(ColorRole.GLASS_LIGHT, 0xFFF3F9FF)
                .override(ColorRole.GLASS_SHADOW, 0xFF050915)
                .override(ColorRole.GLASS_TINT, 0xFFABD9FE)
                .override(ColorRole.GLASS_BASE, 0xFF181E2A)
                .material(BRIGHT, satin(ColorRole.ACCENT_HIGHLIGHT))
                .material(PRESSED, satin(ColorRole.SECONDARY_HIGHLIGHT_PRESSED))
                .material(SLATE, slate(ColorRole.SURFACE_RAISED_DEFAULT))
                .material(SLATE_HOVER, slate(ColorRole.SURFACE_RAISED_HOVER))
                .material(SLATE_PRESSED, slate(ColorRole.SURFACE_RAISED_PRESSED))
                .material(DISABLED, PanelMaterial.of(new Solid(ColorRole.SURFACE_RAISED_DISABLED, 1f)))
                .material(RAIL, satin(ColorRole.SLIDER_TRACK))
                .override(ColorRole.SLIDER_THUMB_SHADOW, 0xFF557FA7)
                .override(ColorRole.SLIDER_THUMB_HIGHLIGHT, 0xFF386289)
                .material(KNOB, knob(ColorRole.SLIDER_THUMB_SHADOW))
                .material(KNOB_HOVER, knob(ColorRole.SLIDER_THUMB_HIGHLIGHT))
                .material(ON, slate(ColorRole.SLIDER_FILL))
                .material(OFF, satin(ColorRole.SWITCH_TRACK))
                .material(EMPHASIS, PanelMaterial.of(new Solid(ColorRole.ACCENT_HOVER, 1f)))
                .material(MaterialKey.GLASS, glass(ColorRole.SURFACE_BASE))
                .material(INK, glass(ColorRole.TOOLTIP_BG))
                .material(DIALOG, glass(ColorRole.SURFACE_CARD))
                .material(HOT, glass(ColorRole.SURFACE_RAISED_DEFAULT))
                .material(MaterialKey.WELL, PanelMaterial.of(
                        new Solid(ColorRole.SURFACE_SUNKEN, 0.90f),
                        new Linear(180f, List.of(new Stop(0, ColorRole.GLASS_SHADOW, 0.12f),
                                new Stop(1, ColorRole.GLASS_LIGHT, 0.025f)))))
                .material(PAPER, PanelMaterial.of(
                        new Solid(ColorRole.SECONDARY_HIGHLIGHT, 1f),
                        new Linear(170f, List.of(new Stop(0, ColorRole.ACCENT_HIGHLIGHT, 0.95f),
                                new Stop(0.52f, ColorRole.GLASS_LIGHT, 0.28f),
                                new Stop(1, ColorRole.TEXT_MUTED, 0.32f)))))
                .material(DANGER, PanelMaterial.of(new Solid(ColorRole.DANGER_DEFAULT, 1f),
                        new Linear(180f, List.of(new Stop(0, ColorRole.DANGER_HIGHLIGHT, 0.62f),
                                new Stop(1, ColorRole.DANGER_PRESSED, 0.45f)))))
                .material(FLASH, PanelMaterial.of(new Linear(105f, List.of(
                        new Stop(0, ColorRole.GLASS_LIGHT, 0f),
                        new Stop(0.24f, ColorRole.GLASS_TINT, 0.62f),
                        new Stop(0.47f, ColorRole.ACCENT_HIGHLIGHT, 0.96f),
                        new Stop(0.71f, ColorRole.DANGER_HIGHLIGHT, 0.36f),
                        new Stop(1, ColorRole.GLASS_LIGHT, 0f)))))
                .panelBorder(BorderKey.GLASS, new PanelBorder(Border.HAIRLINE, ColorRole.GLASS_LIGHT, 0.23f))
                .panelBorder(INSET, new PanelBorder(Border.HAIRLINE, ColorRole.GLASS_LIGHT, 0.09f))
                .shadows(ShadowKey.FLOATING,
                        new PanelShadow(false, Offset.ZERO, Offset.of(Space.XXS), Space.XS, Offset.ZERO,
                                ColorRole.GLASS_SHADOW, 0.22f),
                        new PanelShadow(false, Offset.ZERO, Offset.of(Space.XS), Space.MD, Offset.minus(Space.XXS),
                                ColorRole.GLASS_SHADOW, 0.19f))
                .shadows(CONTACT, new PanelShadow(false, Offset.ZERO, Offset.of(Space.XXS), Space.XS,
                        Offset.minus(Space.XXS), ColorRole.GLASS_SHADOW, 0.34f))
                .shadows(GLOW, new PanelShadow(false, Offset.ZERO, Offset.ZERO, Space.SM,
                        Offset.ZERO, ColorRole.GLASS_LIGHT, 0.56f));
    }

    private static PanelMaterial glass(ColorRole base) {
        List<Stop> sheen = List.of(new Stop(0, ColorRole.GLASS_LIGHT, 1f),
                new Stop(1f, ColorRole.GLASS_TINT, 0f));
        return PanelMaterial.of(new Solid(base, 1f),
                new Linear(154f, List.of(new Stop(0, ColorRole.GLASS_LIGHT, 0.075f),
                        new Stop(0.58f, ColorRole.GLASS_TINT, 0.018f),
                        new Stop(1f, ColorRole.GLASS_SHADOW, 0.06f))),
                new Radial(0.17f, -0.01f, 0.39f, 0.37f, 0.18f, 1.6f, sheen),
                new Radial(0.88f, 1.04f, 0.43f, 0.53f, 0.09f, 1.8f, sheen));
    }
}
