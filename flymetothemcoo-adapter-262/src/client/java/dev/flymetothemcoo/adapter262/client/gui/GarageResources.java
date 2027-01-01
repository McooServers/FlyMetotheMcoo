package dev.flymetothemcoo.adapter262.client.gui;

import dev.hiore.adapter262.HiOreHost;
import dev.hiore.adapter262.OreFonts;
import dev.hiore.adapter262.ResourcePreparation;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.TypeRole;
import java.time.Duration;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import org.slf4j.LoggerFactory;

/** Prepare the first garage visit with the same fit, scale, theme and local font as the real screen. */
public final class GarageResources {
    private static final Duration BUDGET = Duration.ofMillis(2);
    private static ResourcePreparation pending;
    private static boolean scheduled;

    private GarageResources() {
    }

    public static void register() {
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> scheduled = true);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            // CLIENT_STARTED can precede the first resource reload and shader registration.
            if (!scheduled || client.gui.overlay() != null) return;
            try {
                if (pending == null) prepare();
                if (!pending.isReady()) pending.advance(8, BUDGET);
            } catch (RuntimeException | LinkageError failure) {
                failed(failure);
            }
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> release());
    }

    private static void prepare() {
        GarageIcons.ensureRegistered();
        pending = HiOreHost.prepareResources(VehicleGarageScreen.sceneBuilder().build().withTransparentRoot());
        pending.font(OreFonts.Family.HARMONY).panels().layers()
                .glyphs(TypeRole.BODY, "Fly Me to the Mcoo 0123456789%/m.s"
                        + GarageTexts.tr("flymetothemcoo.gui.tab.showroom", "展厅")
                        + GarageTexts.tr("flymetothemcoo.gui.tab.settings", "设置")
                        + GarageTexts.tr("flymetothemcoo.gui.tab.about", "关于"))
                .glyphs(TypeRole.LABEL, GarageTexts.tr("flymetothemcoo.gui.summon", "召唤载具")
                        + GarageTexts.tr("flymetothemcoo.gui.store", "收纳载具")
                        + GarageTexts.tr("flymetothemcoo.gui.maintenance.hull_label", "耐久")
                        + GarageTexts.tr("flymetothemcoo.gui.maintenance.fuel_label", "燃料")
                        + GarageTexts.tr("flymetothemcoo.gui.toggle.afterburner", "加力模式")
                        + GarageTexts.tr("flymetothemcoo.gui.toggle.low_fuel", "低燃料警报")
                        + GarageTexts.tr("flymetothemcoo.gui.toggle.low_health", "低耐久警报"))
                .glyphs(TypeRole.CAPTION, "0123456789/"
                        + GarageTexts.tr("flymetothemcoo.gui.warehouse.max_speed", "最大速度")
                        + GarageTexts.tr("flymetothemcoo.gui.warehouse.max_altitude", "最大高度")
                        + GarageTexts.tr("flymetothemcoo.gui.warehouse.health", "载具耐久"))
                .glyphs(TypeRole.HEADING, GarageTexts.tr("flymetothemcoo.gui.showroom.toggles", "快捷设置"))
                .svg(GarageIcons.SHOWROOM, SizeToken.ICON_MD, ColorRole.TEXT_ON_LIGHT)
                .svg(GarageIcons.SETTINGS, SizeToken.ICON_MD, ColorRole.TEXT_SECONDARY)
                .svg(GarageIcons.ABOUT, SizeToken.ICON_MD, ColorRole.TEXT_SECONDARY);
    }

    private static void failed(Throwable failure) {
        release();
        LoggerFactory.getLogger(GarageResources.class)
                .warn("Garage resource preparation failed, will load on demand", failure);
    }

    static void release() {
        scheduled = false;
        if (pending != null) {
            pending.close();
            pending = null;
        }
    }
}
