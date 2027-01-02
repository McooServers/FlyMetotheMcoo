package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.VehicleNetworking.HudPayload;
import dev.flymetothemcoo.adapter262.client.camera.MouseFlight;
import dev.flymetothemcoo.adapter262.client.config.ClientSettings;
import dev.flymetothemcoo.adapter262.client.hud.VehicleHud;
import dev.flymetothemcoo.adapter262.client.hud.VehicleHudState;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry;
import dev.hiore.adapter262.HiOreHost;
import dev.hiore.adapter262.OreFonts;
import dev.hiore.adapter262.HudReservation;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.layout.HudRoot;
import dev.hiore.components.layout.HudSnapshot;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.scene.SceneBuilder;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.Space;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.slf4j.LoggerFactory;

/** Optional presentation only. Read telemetry at extraction time, before the vanilla chat layer. */
public final class DrivingHud {
    private HiOreHost host;
    private HudSnapshot snapshot;
    private HudReservation reservation;
    private String confirmation;
    private int confirmationTicks;
    private boolean failed;

    public void register() {
        ClientReceiveMessageEvents.ALLOW_GAME.register(this::receive);
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            discard();
            failed = false;
        });
    }

    private boolean receive(Component message, boolean overlay) {
        if (failed || !overlay || !(message.getContents() instanceof TranslatableContents translated)) return true;
        String key = translated.getKey();
        if (!key.equals("flymetothemcoo.actuator.afterburner.on")
                && !key.equals("flymetothemcoo.actuator.afterburner.off")) return true;
        if (ClientSettings.get().actionFeedbackVisible()) {
            confirmation = message.getString();
            confirmationTicks = 40;
        }
        return false;
    }

    private void tick(Minecraft client) {
        if (confirmationTicks > 0 && (--confirmationTicks == 0 || !ClientSettings.get().actionFeedbackVisible())) {
            confirmation = null;
            confirmationTicks = 0;
        }
        if (failed || client.player == null || ClientProxyStateRegistry.currentPilot() == null) {
            if (host != null || confirmation != null) discard();
            return;
        }
        if (host != null && host.isMounted()) return;
        try {
            host = HiOreHost.mountHud(HudRoot.VIEWPORT,
                    SceneBuilder.create(320, 180).theme(MoonlightTheme.THEME)
                            .preferredGuiScale(2).padding(Space.NONE).gap(Space.NONE)
                            .widget(Display::new).build().withTransparentRoot(),
                    OreFonts.Family.HARMONY, frame -> {
                        snapshot = frame;
                        if (!frame.visible()) releasePanel();
                    });
            VehicleHud.setDashboardMounted(true);
        } catch (RuntimeException | LinkageError failure) {
            fail(failure);
        }
    }

    private void fail(Throwable failure) {
        if (failed) return;
        failed = true;
        VehicleHud.setDashboardMounted(false);
        LoggerFactory.getLogger(DrivingHud.class).warn("event=hud.fallback mode=basic", failure);
    }

    private void releasePanel() {
        if (reservation != null) {
            reservation.close();
            reservation = null;
        }
    }

    private void discard() {
        releasePanel();
        VehicleHud.setDashboardMounted(false);
        confirmation = null;
        confirmationTicks = 0;
        snapshot = null;
        HiOreHost previous = host;
        host = null;
        if (previous != null) previous.unmount();
    }

    private final class Display extends GarageWidget implements MouseFlight.HudPixels {
        private final HudPlacement placement = new HudPlacement();
        private final Rect2f reserved = new Rect2f();
        private final DrivingInstruments instruments;
        private final GarageNotice fuel, health, action;
        private final Rect2f marker = new Rect2f();
        private IRenderContext graphics;
        private int lastFuel = -1;
        private int lastHealth = -1;
        private String lastAction;
        private int lastWidth;

        Display(ComponentContext context) {
            super(context);
            instruments = new DrivingInstruments(context);
            fuel = new GarageNotice(context);
            health = new GarageNotice(context);
            action = new GarageNotice(context);
        }

        @Override
        public void fill(int x, int y, int right, int bottom, int color) {
            graphics.submitPixelRect(marker.set(x, y, right - x, bottom - y), color);
        }

        @Override
        public void renderForeground(IRenderContext ctx) {
            if (failed || snapshot == null || !snapshot.visible()) return;
            Minecraft client = Minecraft.getInstance();
            if (client.gui.screen() instanceof VehicleGarageScreen || client.gui.hud.isHidden()) {
                releasePanel();
                return;
            }
            var pilot = ClientProxyStateRegistry.currentPilot();
            if (pilot == null) {
                releasePanel();
                return;
            }
            try {
                int width = Math.round(snapshot.viewport().width());
                int height = Math.round(snapshot.viewport().height());
                graphics = ctx;
                MouseFlight.renderHud(width, height, this);
                HudPayload hud = VehicleHudState.payload();
                notices(ctx, hud, width);
                if (hud == null || !VehicleHud.panelEnabled()) {
                    releasePanel();
                    return;
                }
                var corner = VehicleHudState.corner();
                float rows = instruments.update(hud, pilot);
                if (reservation == null || reservation.isClosed()) {
                    reservation = host.reserveHud("flymetothemcoo:instruments", -100);
                }
                if (placement.place(snapshot, corner, rows, reserved,
                        ClientSettings.get().hudOffset(corner), reservation)) {
                    var b = placement.bounds();
                    reservation.update(b);
                    ctx.pushTransform(b.x(), b.y(), b.width() / HudPlacement.WIDTH);
                    try {
                        instruments.draw(ctx, corner);
                    } finally {
                        ctx.popTransform();
                    }
                } else {
                    releasePanel();
                }
            } catch (RuntimeException | LinkageError failure) {
                fail(failure);
            } finally {
                graphics = null;
            }
        }

        private void notices(IRenderContext ctx, HudPayload hud, int width) {
            int f = hud != null && hud.lowFuelAlert() ? VehicleHud.alertPercent(hud.fuel(), hud.maxFuel()) : -1;
            int h = hud != null && hud.lowHealthAlert() ? VehicleHud.alertPercent(hud.health(), hud.maxHealth()) : -1;
            boolean resize = width != lastWidth;
            float top = 12, y = top, widest = 0;
            float alpha = context.theme().reducedMotion() ? 1f
                    : .65f + .35f * VehicleHud.pulseAlpha(System.currentTimeMillis());
            if (f >= 0) {
                if (resize || lastFuel != f) fuel.show(VehicleHud.warning(true, f), ColorRole.TOAST_WARNING_ACCENT, width);
                widest = fuel.measureNotice().width();
                y += fuel.draw(ctx, width / 2f, y, alpha) + 4;
            }
            if (h >= 0) {
                if (resize || lastHealth != h) health.show(VehicleHud.warning(false, h), ColorRole.DANGER_HIGHLIGHT, width);
                widest = Math.max(widest, health.measureNotice().width());
                y += health.draw(ctx, width / 2f, y, alpha) + 4;
            }
            if (confirmation != null) {
                if (resize || !confirmation.equals(lastAction)) action.show(confirmation, ColorRole.ACCENT_HOVER, width);
                widest = Math.max(widest, action.measureNotice().width());
                y += action.draw(ctx, width / 2f, y, 1) + 4;
            }
            lastWidth = width;
            lastFuel = f;
            lastHealth = h;
            lastAction = confirmation;
            reserved.set((width - widest) / 2, top, widest, Math.max(0, y - top - 4));
        }
    }
}
