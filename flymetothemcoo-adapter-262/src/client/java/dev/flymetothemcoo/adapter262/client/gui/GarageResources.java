package dev.flymetothemcoo.adapter262.client.gui;

import dev.hiore.adapter262.HiOreHost;
import dev.hiore.adapter262.OreFonts;
import dev.hiore.adapter262.ResourcePreparation;
import dev.hiore.api.FitPolicy;
import dev.hiore.components.scene.SceneBuilder;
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
    private static final float[] PANEL_SCALES = {1, HudPlacement.NARROW_SCALE,
            HudPlacement.SHORT_SCALE, HudPlacement.COMPACT_SCALE};
    private static final float[] NUMBER_SCALES = {
            DrivingInstruments.ROAD_SPEED, DrivingInstruments.ROAD_SPEED * DrivingInstruments.FRACTION,
            DrivingInstruments.ROAD_MPS, DrivingInstruments.AIR_SPEED,
            DrivingInstruments.AIR_SPEED * DrivingInstruments.FRACTION, DrivingInstruments.HEIGHT};
    private static ResourcePreparation digits;
    private static int nextSize;

    private GarageResources() {
    }

    public static void register() {
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> scheduled = true);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            // Resolve translations only after language assets are ready. HiOre tracks further reloads.
            if (!scheduled || !client.isGameLoadFinished()) return;
            try {
                if (pending == null) prepare();
                if (!pending.isReady()) {
                    pending.advance(8, BUDGET);
                    nextSize = 0;
                } else {
                    prepareDigits();
                }
            } catch (RuntimeException | LinkageError failure) {
                failed(failure);
            }
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> release());
    }

    private static void prepare() {
        GarageIcons.ensureRegistered();
        pending = HiOreHost.prepareResources(VehicleGarageScreen.sceneBuilder().build().withTransparentRoot());
        pending.font(OreFonts.Family.HARMONY).layout().panels().layers()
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
                .svg(GarageIcons.ABOUT, SizeToken.ICON_MD, ColorRole.TEXT_SECONDARY)
                .svg(GarageIcons.CATALOG, GarageTopBar.HUB_ICON, ColorRole.TEXT_SECONDARY)
                .svg(GarageIcons.SUMMON, ShowroomDock.HERO_ICON, ColorRole.TEXT_ON_LIGHT)
                .svg(GarageIcons.STORE, ShowroomDock.HERO_ICON, ColorRole.ACCENT_HIGHLIGHT)
                .svg(GarageIcons.CATALOG, ShowroomDock.TOOL_ICON, ColorRole.TEXT_SECONDARY)
                .svg(GarageIcons.STAR_FILLED, ShowroomDock.TOOL_ICON, ColorRole.TEXT_SECONDARY)
                .svg(GarageIcons.STATS, ShowroomDock.TOOL_ICON, ColorRole.TEXT_SECONDARY)
                .svg(GarageIcons.TUNING, ShowroomDock.TOOL_ICON, ColorRole.TEXT_SECONDARY)
                .svg(GarageIcons.APPEARANCE, ShowroomDock.TOOL_ICON, ColorRole.TEXT_SECONDARY)
                .svg(GarageIcons.MAINTENANCE, ShowroomDock.TOOL_ICON, ColorRole.TEXT_SECONDARY);
    }

    // Glyphs are cached by physical size. Loading just the unscaled TITLE leaves new digits
    // on the vanilla baseline for a frame when a live speed changes. Warm one size per tick.
    private static void prepareDigits() {
        if (nextSize >= PANEL_SCALES.length * NUMBER_SCALES.length) return;
        if (digits == null) {
            float factor = PANEL_SCALES[nextSize / NUMBER_SCALES.length]
                    * NUMBER_SCALES[nextSize % NUMBER_SCALES.length];
            var scene = SceneBuilder.create(HudPlacement.WIDTH, 94).theme(MoonlightTheme.THEME)
                    .preferredGuiScale(2).fitPolicy(FitPolicy.CONTAIN)
                    .minFitScale(factor).maxFitScale(factor).build();
            digits = HiOreHost.prepareResources(scene).font(OreFonts.Family.HARMONY)
                    .glyphs(TypeRole.TITLE, "0123456789.-");
        }
        if (digits.advance(16, BUDGET)) {
            digits.close();
            digits = null;
            nextSize++;
        }
    }

    private static void failed(Throwable failure) {
        release();
        LoggerFactory.getLogger(GarageResources.class)
                .warn("Garage resource preparation failed, will load on demand", failure);
    }

    static void release() {
        scheduled = false;
        if (digits != null) {
            digits.close();
            digits = null;
        }
        if (pending != null) {
            pending.close();
            pending = null;
        }
    }
}
