package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.gui.preview.GarageGameObjectRenderer;
import dev.hiore.adapter262.Fabric26Clipboard;
import dev.hiore.adapter262.Fabric26KeybindBridge;
import dev.hiore.adapter262.Fabric26ResourceProvider;
import dev.hiore.adapter262.Fabric26SoundBridge;
import dev.hiore.adapter262.Fabric26TextFieldHost;
import dev.hiore.adapter262.Fabric26TextMeasurer;
import dev.hiore.adapter262.Fabric26TextSource;
import dev.hiore.adapter262.Fabric26TimeSource;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.InputValidation;
import dev.hiore.components.OreTextField;
import dev.hiore.components.platform.ITextInputHost;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.OreTheme;
import dev.hiore.theme.OreTokens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Component context used by the FlyMe-built widget tree.
 *
 * <p>HiOre's host context is private to {@code HiOreHost}, so the garage composes its widgets
 * against an equivalent context. Text metrics, clipboard and sound bridges are the public HiOre
 * adapter implementations; the game-object bridge is FlyMe's own so item icons and PIP previews
 * follow the live fit/scroll pose instead of a manually reconstructed transform.</p>
 */
final class GarageContext {
    private static final OreTheme THEME = OreTokens.DARK.derive()
            .override(ColorRole.TEXT_DISABLED, 0xFFC8C9CC)
            .build();

    private final Fabric26TextSource textSource = new Fabric26TextSource();
    private final Fabric26TextMeasurer measurer = new Fabric26TextMeasurer(textSource, THEME);
    private final GarageGameObjectRenderer gameObjectRenderer = new GarageGameObjectRenderer();
    private final ComponentContext context;

    GarageContext() {
        context = new ComponentContext(THEME, textSource, measurer,
                new Fabric26Clipboard(), new Fabric26SoundBridge(), new Fabric26KeybindBridge(),
                new Fabric26TimeSource(), gameObjectRenderer)
                .setResourceProvider(new Fabric26ResourceProvider(THEME));
    }

    /**
     * Creates an {@link OreTextField} backed by HiOre's native {@link Fabric26TextFieldHost}
     * (Minecraft 26.2 {@code EditBox} + IME preedit) via the 4-argument constructor present in
     * every {@code 26.53.62+26.2} and newer HiOre release, avoiding {@code setTextInputFactory}
     * which was added after the initial {@code 26.53.62+26.2} standalone build.
     */
    static OreTextField newTextField(ComponentContext context, InputValidation validation,
                                     int maxLength) {
        ITextInputHost host = Minecraft.getInstance() == null
                ? null : new Fabric26TextFieldHost(maxLength);
        return new OreTextField(context, validation, maxLength, host);
    }

    ComponentContext context() {
        return context;
    }

    OreTheme theme() {
        return THEME;
    }

    GarageGameObjectRenderer gameObjectRenderer() {
        return gameObjectRenderer;
    }

    void bindExtractor(GuiGraphicsExtractor extractor, float partialTick) {
        gameObjectRenderer.bind(extractor, partialTick);
    }

    void unbindExtractor() {
        gameObjectRenderer.unbind();
    }
}