package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.config.ClientSettings;
import dev.hiore.adapter262.HiOreHost;
import dev.hiore.adapter262.OreFonts;
import dev.hiore.adapter262.OreGuiScale;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.scene.SceneBuilder;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.Space;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

/** Loaded only through the optional HiOre entry point. No HUD scene is kept while idle. */
public final class GarageAlertHud {
    private HiOreHost host;
    private Banners banners;
    private int confirmationTicks;

    /** Only intercept this mod's translated server confirmations, never ordinary chat. */
    public void registerConfirmations() {
        ClientReceiveMessageEvents.ALLOW_GAME.register(this::receive);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (confirmationTicks > 0 && (--confirmationTicks == 0
                    || !ClientSettings.get().actionFeedbackVisible())) {
                confirmationTicks = 0;
                banners.confirmation = null;
                discardIfIdle();
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            confirmationTicks = 0;
            show(null, null, 0, 0);
        });
    }

    private boolean receive(Component message, boolean overlay) {
        if (!overlay || !(message.getContents() instanceof TranslatableContents translated)) return true;
        String key = translated.getKey();
        if (!key.equals("flymetothemcoo.actuator.afterburner.on")
                && !key.equals("flymetothemcoo.actuator.afterburner.off")) return true;
        if (ClientSettings.get().actionFeedbackVisible()) {
            mount();
            banners.confirmation = message.getString();
            confirmationTicks = 40;
        }
        return false;
    }

    public void show(String fuel, String health, float top, float pulse) {
        if (fuel == null && health == null) {
            if (banners != null) {
                banners.fuel = null;
                banners.health = null;
                discardIfIdle();
            }
            return;
        }
        mount();
        banners.fuel = fuel;
        banners.health = health;
        banners.top = top;
        banners.pulse = pulse;
    }

    private void discardIfIdle() {
        if (confirmationTicks == 0 && banners.fuel == null && banners.health == null) {
            host.unmount();
            host = null;
            banners = null;
        }
    }

    private void mount() {
        if (host == null) {
            host = HiOreHost.mountHud(SceneBuilder.create(320f, 80f).theme(MoonlightTheme.THEME)
                    .preferredGuiScale(2).padding(Space.NONE).gap(Space.NONE)
                    .widget(ctx -> banners = new Banners(ctx)).build().withTransparentRoot(),
                    OreFonts.Family.HARMONY);
        }
    }

    private static final class Banners extends GarageWidget {
        private final GarageNotice fuelNotice;
        private final GarageNotice healthNotice;
        private final GarageNotice actionNotice;
        private String confirmation;
        private String shownConfirmation;
        private String fuel;
        private String health;
        private String shownFuel;
        private String shownHealth;
        private int lastWidth;
        private float top;
        private float pulse;

        Banners(ComponentContext context) {
            super(context);
            fuelNotice = new GarageNotice(context);
            healthNotice = new GarageNotice(context);
            actionNotice = new GarageNotice(context);
        }

        @Override
        public void renderForeground(IRenderContext ctx) {
            int width = OreGuiScale.width();
            float y = Math.max(12f, OreGuiScale.toOreY(top));
            float alpha = context.theme().reducedMotion() ? 1f : 0.65f + 0.35f * pulse;
            if (fuel != null) {
                if (!fuel.equals(shownFuel) || lastWidth != width) {
                    fuelNotice.show(fuel, ColorRole.TOAST_WARNING_ACCENT, width);
                }
                y += fuelNotice.draw(ctx, width / 2f, y, alpha) + 4f;
            }
            if (health != null) {
                if (!health.equals(shownHealth) || lastWidth != width) {
                    healthNotice.show(health, ColorRole.DANGER_HIGHLIGHT, width);
                }
                y += healthNotice.draw(ctx, width / 2f, y, alpha) + 4f;
            }
            if (confirmation != null) {
                if (!confirmation.equals(shownConfirmation) || lastWidth != width) {
                    actionNotice.show(confirmation, ColorRole.ACCENT_HOVER, width);
                }
                actionNotice.draw(ctx, width / 2f, y, 1f);
            }
            shownConfirmation = confirmation;
            lastWidth = width;
            shownFuel = fuel;
            shownHealth = health;
        }
    }
}
