package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.gui.vue.MaintenanceModalAotScene;
import dev.flymetothemcoo.adapter262.client.net.ClientPackLangOverlay;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.GuiStatePayload;
import dev.flymetothemcoo.core.gui.GarageViewLogic;
import dev.flymetothemcoo.core.net.VehicleViews.DefView;
import dev.flymetothemcoo.core.net.VehicleViews.FuelView;
import dev.flymetothemcoo.core.net.VehicleViews.InstView;
import dev.flymetothemcoo.core.net.VehicleViews.MatView;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.ControlSize;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreBox;
import dev.hiore.components.OreButton;
import dev.hiore.components.OreItemSlot;
import dev.hiore.components.OreModal;
import dev.hiore.components.OreWidget;
import dev.hiore.components.SlotStyle;
import dev.hiore.core.geom.Insets;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.ButtonVariant;
import dev.hiore.theme.ControlState;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/**
 * 400×268 Moonlight maintenance modal powered by HiOre 2.0 Vue 3 AOT
 * ({@code MaintenanceModal.vue}).
 *
 * <p>Pairs dual 240° anti-aliased {@link MoonlightArcGauge} dials for hull integrity and remaining
 * fuel with single-row repair/fuel item trays preserving native tooltips and hold-to-refuel.</p>
 */
final class VehicleMaintenanceModal {
    static final float WIDTH = 400f;
    static final float HEIGHT = 280f;
    static final float SLOT_SIZE = 22f;
    static final float SLOT_PITCH = 26f;
    static final float SLOT_TRAY_WIDTH = 268f;
    static final int MAX_SINGLE_ROW_MATERIALS = 10;
    private static final float GAUGE_W = 76f;
    private static final float GAUGE_H = 76f;

    static float contentBottom() {
        return HEIGHT - StudioModalFrame.HEADER_HEIGHT;
    }

    /** 0.4 s hold before repeating; a quick click keeps the original single-refuel behavior. */
    private static final int HOLD_THRESHOLD_TICKS = 8;
    private static final int HOLD_REPEAT_INTERVAL_TICKS = 2;

    private final VehicleGarageScreen screen;
    private final ComponentContext context;
    private final OreModal modal;
    private final MaintenanceModalAotScene aotScene;
    private final VuePageBridge.Mounted mounted;
    private final MoonlightArcGauge hullGauge;
    private final MoonlightArcGauge fuelGauge;
    private final OreBox repairTray;
    private final OreBox fuelTray;
    private final OreButton refuelButton;
    private final List<OreItemSlot> slots = new ArrayList<>();
    private final List<ItemStack> slotStacks = new ArrayList<>();
    private final String instanceId;
    private String defId;
    private DefView def;
    private InstView instance;
    private boolean holdingRefuel;
    private int refuelHoldTicks;
    private boolean repeatedDuringHold;

    VehicleMaintenanceModal(VehicleGarageScreen screen, ComponentContext context,
                            DefView def, InstView instance) {
        this.screen = screen;
        this.context = context;
        this.def = def;
        this.instance = instance;
        this.defId = def == null ? "" : def.id();
        this.instanceId = instance == null ? "" : instance.instanceId();

        this.hullGauge = new MoonlightArcGauge(context, MoonlightArcGauge.Kind.HULL,
                GarageTexts.tr("flymetothemcoo.gui.maintenance.hull_label", "耐久"));
        this.hullGauge.style().width(GAUGE_W).height(GAUGE_H).flexShrink(0f);

        this.fuelGauge = new MoonlightArcGauge(context, MoonlightArcGauge.Kind.FUEL,
                GarageTexts.tr("flymetothemcoo.gui.maintenance.fuel_label", "燃料"));
        this.fuelGauge.style().width(GAUGE_W).height(GAUGE_H).flexShrink(0f);

        this.repairTray = new OreBox(context);
        this.repairTray.style().width(SLOT_TRAY_WIDTH).height(SLOT_SIZE).flexShrink(0f);
        this.fuelTray = new OreBox(context);
        this.fuelTray.style().width(SLOT_TRAY_WIDTH).height(SLOT_SIZE).flexShrink(0f);

        // Persistent widget: server refreshes only update enabled state so hold-to-refuel survives.
        this.refuelButton = new OreButton(context, ButtonVariant.PRIMARY, ControlSize.MD,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.maintenance.refuel", "加注燃料")),
                this::onRefuelClick);
        this.refuelButton.style().height(20f);

        MaintenanceModalAotScene.MaintenanceHost host =
                new MaintenanceModalAotScene.MaintenanceHost() {
                    @Override
                    public String vehicleName() {
                        return VehicleMaintenanceModal.this.def == null
                                ? GarageTexts.tr("flymetothemcoo.gui.stats.no_vehicle", "暂无载具")
                                : ClientPackLangOverlay.resolve(
                                        VehicleMaintenanceModal.this.def.nameKey(),
                                        VehicleMaintenanceModal.this.def.name());
                    }

                    @Override
                    public String statusSummary() {
                        if (VehicleMaintenanceModal.this.def == null) {
                            return "";
                        }
                        if (VehicleMaintenanceModal.this.instance == null) {
                            return GarageTexts.tr("flymetothemcoo.gui.maintenance.standby", "整备待命");
                        }
                        return VehicleMaintenanceModal.this.instance.health()
                                < VehicleMaintenanceModal.this.instance.maxHealth()
                                ? GarageTexts.tr("flymetothemcoo.gui.maintenance.needs_repair", "建议维修")
                                : GarageTexts.tr("flymetothemcoo.gui.maintenance.ready", "状态良好");
                    }

                    @Override
                    public String repairMatLabel() {
                        return GarageTexts.tr("flymetothemcoo.gui.maintenance.required_materials",
                                "所需材料：");
                    }

                    @Override
                    public String repairButtonLabel() {
                        return GarageTexts.tr("flymetothemcoo.gui.maintenance.repair", "修复载具");
                    }

                    @Override
                    public boolean repairDisabled() {
                        return VehicleMaintenanceModal.this.def == null
                                || !GarageViewLogic.canRepair(
                                        VehicleMaintenanceModal.this.instance,
                                        VehicleMaintenanceModal.this.def);
                    }

                    @Override
                    public void onRepair() {
                        onRepairClick();
                    }

                    @Override
                    public String fuelMatLabel() {
                        return GarageTexts.tr("flymetothemcoo.gui.maintenance.required_fuel",
                                "所需燃料：");
                    }
                };

        this.aotScene = new MaintenanceModalAotScene(host)
                .slot("hull-gauge", ctx -> hullGauge)
                .slot("repair-slots", ctx -> repairTray)
                .slot("fuel-gauge", ctx -> fuelGauge)
                .slot("fuel-slots", ctx -> fuelTray)
                .slot("refuel-action", ctx -> refuelButton);
        this.mounted = VuePageBridge.mount(aotScene.scene(context.theme()), context, WIDTH, contentBottom(),
                new Insets(0f, 0f, 0f, 0f), 0f);
        String title = GarageTexts.tr("flymetothemcoo.gui.maintenance.title", "载具维护");
        StudioModalFrame frame = new StudioModalFrame(context, title, mounted.root(),
                WIDTH, HEIGHT, this::close);
        this.modal = new OreModal(context, new LiteralText(title), frame, WIDTH, HEIGHT);
        modal.setShowHeader(false);
        modal.setCloseOnBackdropClick(true);
        modal.setOnClose(screen::onModalClosed);
        rebuild();
    }

    OreModal modal() {
        return modal;
    }

    void open() {
        screen.openModal(modal);
    }

    void close() {
        stopRefuelHold();
        screen.closeModal(modal);
    }

    /**
     * Polled once per client tick by the garage screen. Holding the refuel button repeats
     * {@code ACTION_REFUEL} every 2 ticks after a 0.4 s threshold; the dedicated server-side
     * refuel bucket accepts the resulting 10 requests/second without false rate limiting.
     */
    void tick() {
        if (!modal.isOpen()) {
            stopRefuelHold();
            return;
        }
        boolean canRefuel = def != null && GarageViewLogic.canRefuel(instance, def);
        boolean pressed = refuelButton.state() == ControlState.PRESSED;
        if (!holdingRefuel) {
            if (pressed && canRefuel && isLeftMouseDown()) {
                holdingRefuel = true;
                refuelHoldTicks = 0;
                repeatedDuringHold = false;
            }
            return;
        }
        if (!pressed || !canRefuel || !isLeftMouseDown()) {
            stopRefuelHold();
            return;
        }
        refuelHoldTicks++;
        if (refuelHoldTicks >= HOLD_THRESHOLD_TICKS
                && (refuelHoldTicks - HOLD_THRESHOLD_TICKS) % HOLD_REPEAT_INTERVAL_TICKS == 0) {
            sendRefuel();
            repeatedDuringHold = true;
        }
    }

    private void onRepairClick() {
        if (def != null && GarageViewLogic.canRepair(instance, def)) {
            screen.sendAction(dev.flymetothemcoo.adapter262.net.VehicleProtocol.ACTION_REPAIR,
                    def.id(), instance == null ? "" : instance.instanceId(), "");
        }
    }

    private void onRefuelClick() {
        boolean repeated = repeatedDuringHold;
        repeatedDuringHold = false;
        stopRefuelHold();
        if (repeated) {
            return;
        }
        if (def != null && GarageViewLogic.canRefuel(instance, def)) {
            sendRefuel();
        }
    }

    private void sendRefuel() {
        if (def == null || instance == null) {
            return;
        }
        screen.sendAction(dev.flymetothemcoo.adapter262.net.VehicleProtocol.ACTION_REFUEL,
                def.id(), instance.instanceId(), "");
    }

    private void stopRefuelHold() {
        holdingRefuel = false;
        refuelHoldTicks = 0;
    }

    private static boolean isLeftMouseDown() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft != null && minecraft.getWindow() != null
                && GLFW.glfwGetMouseButton(minecraft.getWindow().handle(),
                GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
    }

    void update(GuiStatePayload state) {
        if (def == null && !defId.isBlank()) {
            def = GarageViewLogic.findDef(state.defs(), defId);
        }
        if (instanceId.isBlank()) {
            instance = null;
            rebuild();
            return;
        }
        InstView next = GarageViewLogic.findInstance(state.instances(), instanceId);
        if (next == null) {
            instance = null;
            rebuild();
            return;
        }
        instance = next;
        def = GarageViewLogic.findDef(state.defs(), next.defId());
        defId = def == null ? next.defId() : def.id();
        rebuild();
    }

    private void rebuild() {
        for (OreWidget child : new ArrayList<>(repairTray.children())) {
            repairTray.removeChild(child);
        }
        for (OreWidget child : new ArrayList<>(fuelTray.children())) {
            fuelTray.removeChild(child);
        }
        slots.clear();
        slotStacks.clear();

        if (def == null) {
            hullGauge.setData(0f, 100f,
                    GarageTexts.tr("flymetothemcoo.gui.maintenance.hull_label", "耐久"));
            fuelGauge.setData(0f, 100f,
                    GarageTexts.tr("flymetothemcoo.gui.maintenance.fuel_label", "燃料"));
            refuelButton.setEnabled(false);
            aotScene.sync(mounted.tree());
            return;
        }

        float health = instance == null ? 0f : instance.health();
        float maxHealth = instance == null ? def.maxHealth() : instance.maxHealth();
        float fuel = instance == null ? 0f : instance.fuel();
        float maxFuel = instance == null ? def.fuelCapacity() : instance.maxFuel();
        hullGauge.setData(health, maxHealth,
                GarageTexts.tr("flymetothemcoo.gui.maintenance.hull_label", "耐久"));
        fuelGauge.setData(fuel, maxFuel,
                GarageTexts.tr("flymetothemcoo.gui.maintenance.fuel_label", "燃料"));

        int repairCount = Math.min(def.repairMaterials().size(), MAX_SINGLE_ROW_MATERIALS);
        for (int index = 0; index < repairCount; index++) {
            addSlot(repairTray, def.repairMaterials().get(index), index * SLOT_PITCH);
        }

        int fuelCount = Math.min(def.fuels().size(), MAX_SINGLE_ROW_MATERIALS);
        for (int index = 0; index < fuelCount; index++) {
            addFuelSlot(fuelTray, def.fuels().get(index), index * SLOT_PITCH);
        }

        refuelButton.setEnabled(GarageViewLogic.canRefuel(instance, def));
        aotScene.sync(mounted.tree());
    }

    private void addSlot(OreBox tray, MatView material, float x) {
        OreItemSlot slot = new OreItemSlot(context, SlotStyle.STANDARD_18).setChromeVisible(false);
        slot.setItem(GuiItemHelper.handleFor(material.itemOrTag(), material.required()));
        slot.setShowSingleCount(true);
        slot.setCountArgb(GarageViewLogic.slotCountColor(material));
        slot.style().position(LayoutStyle.Position.ABSOLUTE)
                .left(x).top(0f).width(SLOT_SIZE).height(SLOT_SIZE);
        tray.addChild(slot);
        slots.add(slot);
        slotStacks.add(GuiItemHelper.stackFor(material.itemOrTag()));
    }

    private void addFuelSlot(OreBox tray, FuelView fuel, float x) {
        OreItemSlot slot = new OreItemSlot(context, SlotStyle.STANDARD_18).setChromeVisible(false);
        slot.setItem(GuiItemHelper.handleFor(fuel.itemOrTag(), fuel.required()));
        slot.setShowSingleCount(true);
        slot.setCountArgb(GarageViewLogic.slotCountColor(fuel));
        slot.style().position(LayoutStyle.Position.ABSOLUTE)
                .left(x).top(0f).width(SLOT_SIZE).height(SLOT_SIZE);
        tray.addChild(slot);
        slots.add(slot);
        slotStacks.add(GuiItemHelper.stackFor(fuel.itemOrTag()));
    }

    /** Native item tooltip source for repair and fuel rows; null when the pointer is elsewhere. */
    ItemStack hoveredMaterial() {
        for (int i = 0; i < slots.size(); i++) {
            if (slots.get(i).state() == ControlState.HOVER) {
                return slotStacks.get(i);
            }
        }
        return null;
    }

    static float slotRightEdge(int count) {
        return Math.max(0, count - 1) * SLOT_PITCH + SLOT_SIZE;
    }
}
