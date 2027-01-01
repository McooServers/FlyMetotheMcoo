package dev.flymetothemcoo.adapter262.client.hiore;

import dev.flymetothemcoo.adapter262.client.gui.GarageAlertHud;
import dev.flymetothemcoo.adapter262.client.gui.GarageBrandLogo;
import dev.flymetothemcoo.adapter262.client.gui.GarageResources;
import dev.flymetothemcoo.adapter262.client.gui.VehicleGarageScreen;
import dev.flymetothemcoo.adapter262.client.hud.VehicleHud;
import dev.flymetothemcoo.adapter262.client.net.ClientGuiState;
import dev.flymetothemcoo.adapter262.client.net.ClientHandshake;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.GuiStatePayload;
import dev.hiore.adapter262.HiOreScreenRegistry;
import dev.hiore.components.LiteralText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * The only client class allowed to construct HiOre-backed screens.
 *
 * <p>It must only be loaded after {@link HiOreSupport#isAvailable()} returns true. Keeping the
 * HiOre-touching construction graph here prevents a client without HiOre from ever resolving
 * {@code dev.hiore.*} classes.</p>
 */
final class HiOreScreens {
    private HiOreScreens() {
    }

    static void openGarage(Minecraft client, GuiStatePayload state, int tab) {
        client.gui.setScreen(new VehicleGarageScreen(state, tab));
    }

    static void updateGarage(Minecraft client, GuiStatePayload state) {
        if (client.gui.screen() instanceof VehicleGarageScreen garage) {
            garage.updateState(state);
        }
    }

    static boolean isGarageScreen(Screen screen) {
        return screen instanceof VehicleGarageScreen;
    }

    static void registerModSwitcher() {
        GarageAlertHud alerts = new GarageAlertHud();
        VehicleHud.installAlerts(alerts::show);
        alerts.registerConfirmations();
        GarageResources.register();
        HiOreScreenRegistry.register(new HiOreScreenRegistry.Entry(
                "flymetothemcoo:garage",
                new LiteralText("Fly Me to the Mcoo"),
                GarageBrandLogo.ensureRegistered(),
                "flymetothemcoo:icon.png",
                100,
                () -> HiOreSupport.isAvailable()
                        && Minecraft.getInstance().player != null
                        && (ClientHandshake.isOperational()
                        || HiOreSupport.isGarageScreen(Minecraft.getInstance().gui.screen())),
                () -> ClientGuiState.requestOpen(Minecraft.getInstance())));
    }
}