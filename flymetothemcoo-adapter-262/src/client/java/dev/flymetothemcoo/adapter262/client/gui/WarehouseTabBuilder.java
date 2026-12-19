package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.config.ClientSettings;
import dev.flymetothemcoo.adapter262.client.net.ClientGuiState;
import dev.flymetothemcoo.adapter262.client.net.ClientPackLangOverlay;
import dev.flymetothemcoo.api.GarageTuning;
import dev.flymetothemcoo.adapter262.client.gui.preview.GarageGameObjectRenderer;
import dev.flymetothemcoo.core.gui.GarageViewLogic;
import dev.flymetothemcoo.core.net.VehicleViews.DefView;
import dev.flymetothemcoo.core.net.VehicleViews.InstView;
import dev.flymetothemcoo.core.VehicleToggle;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.ControlSize;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreBox;
import dev.hiore.components.OreButton;
import dev.hiore.components.OreIconButton;
import dev.hiore.components.OreModelPreview;
import dev.hiore.components.OreToggle;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.ButtonVariant;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.Identifier;

/**
 * Warehouse tab: 550×398 borderless 3D preview, five floating actions on the right edge, the
 * 205-wide management column with instance toggles, and the summon/store action row.
 */
final class WarehouseTabBuilder {
    private final VehicleGarageScreen screen;
    private final ComponentContext context;
    private final OreBox page;
    private OreModelPreview preview;
    private GarageStatusPanel status;
    private final List<ToggleBinding> toggleBindings = new ArrayList<>();
    private OreButton summonButton;
    private OreButton storeButton;
    private OreButton tuningButton;
    private boolean tuningHovered;
    private OreIconButton favoriteButton;
    private String previewModelId = "";

    WarehouseTabBuilder(VehicleGarageScreen screen, ComponentContext context) {
        this.screen = screen;
        this.context = context;
        this.page = new OreBox(context);
        page.style().position(LayoutStyle.Position.ABSOLUTE)
                .left(0f).top(41f).width(800f).height(409f);
        build();
    }

    OreBox page() {
        return page;
    }

    private void build() {
        DefView def = screen.selectedDef();
        InstView instance = screen.selectedInstance();
        boolean favorite = def != null && GarageViewLogic.isFavorite(screen.favorites(), def.id());

        preview = new OreModelPreview(context);
        preview.setChromeVisible(false);
        preview.setInteractive(true);
        preview.setAutoRotate(ClientSettings.get().previewAutoRotate());
        preview.setZoom(1.0f);
        preview.setView(-35f, 20f);
        Identifier modelId = def == null ? null : GuiItemHelper.modelId(def.id());
        if (modelId != null) {
            previewModelId = modelId.toString();
            preview.setModel(GarageGameObjectRenderer.handleFor(modelId));
        }
        preview.setPlaceholderText(new LiteralText(
                GarageTexts.tr("flymetothemcoo.gui.warehouse.empty", "前往右上角「全部载具」解锁或制造载具")));
        place(preview, 10f, 10f, 520f, 388f);
        page.addChild(preview);

        addFloating(11f, GarageTexture.ACTION_ALL_VEHICLES, true, screen::openAllVehicles);
        addFloating(34f, GarageTexture.ACTION_STATS, true, screen::openStats);
        addFloating(57f, GarageTexture.ACTION_FAVORITES, true, screen::openFavorites);
        addFloating(103f, GarageTexture.ACTION_MAINTENANCE, true, screen::openMaintenance);
        if (def != null) {
            favoriteButton = addFloating(383f,
                    favorite ? GarageTexture.STAR_ON : GarageTexture.STAR_OFF, true,
                    () -> {
                        DefView current = screen.selectedDef();
                        if (current != null) {
                            screen.toggleFavorite(current.id());
                        }
                    });
        }

        status = new GarageStatusPanel(context);
        status.setState(def, instance);
        page.addChild(status);

        for (GarageStatusPanel.ToggleRow row : status.rows()) {
            OreToggle toggle = new OreToggle(context);
            toggle.style().position(LayoutStyle.Position.ABSOLUTE)
                    .left(638f).top(row.y() + 6f).width(28f).height(15f);
            toggle.setOn(instance != null && switch (row.toggle()) {
                case AFTERBURNER -> instance.toggles().afterburner();
                case FLIGHT_SIMULATOR -> false; // Legacy wire slot, no row.
                case LOW_FUEL_ALERT -> instance.toggles().lowFuelAlert();
                case LOW_HEALTH_ALERT -> instance.toggles().lowHealthAlert();
            });
            toggle.setEnabled(instance != null);
            toggle.setOnChanged(on -> {
                InstView current = screen.selectedInstance();
                if (current != null) {
                    screen.sendToggle(current.instanceId(), row.toggle(), on);
                }
            });
            toggleBindings.add(new ToggleBinding(toggle, row.toggle()));
            page.addChild(toggle);
        }

        boolean canSummon = instance != null && GarageViewLogic.canSummon(instance);
        boolean canStore = instance != null && GarageViewLogic.canStore(instance);
        summonButton = new OreButton(context, ButtonVariant.PRIMARY, ControlSize.MD,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.summon", "召唤载具")),
                screen::summonSelected);
        summonButton.setEnabled(canSummon);
        GaragePlacement.button(summonButton, 574f, 379f, 95f, 20f);
        page.addChild(summonButton);

        storeButton = new OreButton(context, ButtonVariant.DANGER, ControlSize.MD,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.store", "收纳载具")),
                screen::storeSelected);
        storeButton.setEnabled(canStore);
        GaragePlacement.button(storeButton, 681f, 379f, 95f, 20f);
        page.addChild(storeButton);
        if (GarageTuning.labelKey()!=null && def!=null && "GROUND".equals(def.type())) {
            var label=net.minecraft.network.chat.Component.translatable(GarageTuning.labelKey()).getString();
            tuningButton=new OreButton(context,ButtonVariant.SECONDARY,ControlSize.MD,new LiteralText(label),this::openTuning);
            GaragePlacement.button(tuningButton,574f,344f,202f,22f);
            refreshTuningButton();
            page.addChild(tuningButton);
            // Disabled OreButtons have no HOVER state. Let HiOre handle hit testing and scaling.
            var hover = new dev.hiore.components.OreWidget(context) {
                @Override public boolean contains(float x, float y) {
                    return !tuningButton.isEnabled() && super.contains(x,y);
                }
                @Override public void setHovered(boolean hovered) { tuningHovered=hovered; }
            };
            place(hover,574f,344f,202f,22f);
            page.addChild(hover);
        }
    }

    void refreshTuningButton() {
        if (tuningButton==null) return;
        var car=screen.selectedInstance();
        boolean enabled=car!=null && ClientGuiState.tuning(car.defId())!=null && GarageTuning.disabledReasonKey()==null;
        if (tuningButton.isEnabled()!=enabled) tuningButton.setEnabled(enabled);
    }

    String tuningTooltip() {
        return tuningHovered && tuningButton!=null && !tuningButton.isEnabled() ? GarageTuning.disabledReasonKey() : null;
    }

    private void openTuning() {
        var def=screen.selectedDef();
        var car=screen.selectedInstance();
        if (def==null || car==null || !def.id().equals(car.defId())) return;
        var specs=ClientGuiState.tuning(def.id());
        if (specs==null) return;
        ClientGuiState.rememberSelection(def.id(),car.instanceId());
        new GarageTuning(car.instanceId(),def.id(),ClientPackLangOverlay.resolve(def.nameKey(),def.name()),specs).open();
    }

    /**
     * Incremental state refresh for the same selected vehicle. The preview widget, its automatic
     * rotation phase and any manual drag stay untouched; rebuilding the page on every fuel tick is
     * what made the model twitch during hold-to-refuel.
     */
    void update() {
        DefView def = screen.selectedDef();
        InstView instance = screen.selectedInstance();
        status.setState(def, instance);
        for (ToggleBinding binding : toggleBindings) {
            binding.widget().setOn(instance != null && switch (binding.toggle()) {
                case AFTERBURNER -> instance.toggles().afterburner();
                case FLIGHT_SIMULATOR -> false; // Legacy wire slot, no row.
                case LOW_FUEL_ALERT -> instance.toggles().lowFuelAlert();
                case LOW_HEALTH_ALERT -> instance.toggles().lowHealthAlert();
            });
            binding.widget().setEnabled(instance != null);
        }
        if (summonButton != null) {
            summonButton.setEnabled(instance != null && GarageViewLogic.canSummon(instance));
        }
        refreshTuningButton();
        if (storeButton != null) {
            storeButton.setEnabled(instance != null && GarageViewLogic.canStore(instance));
        }
        if (favoriteButton != null && def != null) {
            favoriteButton.setTextureId(GarageViewLogic.isFavorite(screen.favorites(), def.id())
                    ? GarageTexture.STAR_ON : GarageTexture.STAR_OFF);
        }
        Identifier modelId = def == null ? null : GuiItemHelper.modelId(def.id());
        if (modelId != null && !modelId.toString().equals(previewModelId)) {
            previewModelId = modelId.toString();
            preview.setModel(GarageGameObjectRenderer.handleFor(modelId));
        }
    }

    private OreIconButton addFloating(float y, String texture, boolean enabled, Runnable action) {
        OreIconButton button = new OreIconButton(context, texture, 12, action);
        button.setHitPadding(2f);
        button.setEnabled(enabled);
        if (!enabled) {
            button.update(1.0f);
        }
        button.style().position(LayoutStyle.Position.ABSOLUTE)
                .left(540f).top(y).width(12f).height(12f);
        page.addChild(button);
        return button;
    }

    private record ToggleBinding(OreToggle widget, VehicleToggle toggle) {
    }

    private static void place(dev.hiore.components.OreWidget widget, float x, float y, float w,
                              float h) {
        GaragePlacement.place(widget, x, y, w, h);
    }
}
