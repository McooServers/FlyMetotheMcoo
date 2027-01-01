package dev.flymetothemcoo.adapter262.client.gui;

import dev.hiore.adapter262.HiOreHost;
import dev.hiore.adapter262.OreFonts;
import dev.hiore.adapter262.OreGuiScale;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.scene.SceneBuilder;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.Space;

/** Loaded only through the optional HiOre entry point. No HUD scene is kept while idle. */
public final class GarageAlertHud {
    private HiOreHost host;
    private Banners banners;

    public void show(String fuel, String health, float top, float pulse) {
        if (fuel == null && health == null) {
            if (host != null) {
                host.unmount();
                host = null;
                banners = null;
            }
            return;
        }
        if (host == null) {
            GarageContext owner = new GarageContext();
            banners = new Banners(owner.context());
            host = HiOreHost.mountHud(SceneBuilder.create(320f, 80f).theme(owner.theme())
                    .preferredGuiScale(2).padding(Space.NONE).gap(Space.NONE).build().withTransparentRoot(),
                    OreFonts.Family.HARMONY);
            host.scene().root().addChild(banners);
        }
        banners.fuel = fuel;
        banners.health = health;
        banners.top = top;
        banners.pulse = pulse;
    }

    private static final class Banners extends GarageWidget {
        private final GarageNotice fuelNotice;
        private final GarageNotice healthNotice;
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
                healthNotice.draw(ctx, width / 2f, y, alpha);
            }
            lastWidth = width;
            shownFuel = fuel;
            shownHealth = health;
        }
    }
}
