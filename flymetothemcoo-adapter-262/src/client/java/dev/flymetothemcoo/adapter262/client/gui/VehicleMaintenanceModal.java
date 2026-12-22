package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.net.ClientPackLangOverlay;
import dev.flymetothemcoo.core.gui.GarageViewLogic;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.GuiStatePayload;
import dev.flymetothemcoo.core.net.VehicleViews.DefView;
import dev.flymetothemcoo.core.net.VehicleViews.FuelView;
import dev.flymetothemcoo.core.net.VehicleViews.InstView;
import dev.flymetothemcoo.core.net.VehicleViews.MatView;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.ControlSize;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreBox;
import dev.hiore.components.OreButton;
import dev.hiore.components.OreIconButton;
import dev.hiore.components.OreItemSlot;
import dev.hiore.components.OreModal;
import dev.hiore.components.OreWidget;
import dev.hiore.components.OverlayManager;
import dev.hiore.components.SlotStyle;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.ButtonVariant;
import dev.hiore.theme.ControlState;
import dev.hiore.theme.TypeRole;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/** 320×224 maintenance modal: repair and refuel, plus the wrench shortcut to the L2 tuning editor. */
final class VehicleMaintenanceModal {
    static final float WIDTH = 320f;
    static final float HEIGHT = 224f;
    static final float SLOT_LEFT = 8f;
    static final float SLOT_PITCH = 29f;
    static final float SLOT_SIZE = 22f;
    static final int MAX_SINGLE_ROW_MATERIALS = 10;
    static final float REPAIR_SLOT_TOP = 67f;
    static final float REPAIR_BUTTON_TOP = 95f;
    static final float FUEL_SLOT_TOP = 154f;
    static final float REFUEL_BUTTON_TOP = 182f;

    static float contentBottom() {
        return HEIGHT - 20f;
    }
    /** 0.4 s hold before repeating; a quick click keeps the original single-refuel behavior. */
    private static final int HOLD_THRESHOLD_TICKS = 8;
    private static final int HOLD_REPEAT_INTERVAL_TICKS = 2;

    private final VehicleGarageScreen screen;
    private final ComponentContext context;
    private final OreModal modal;
    private final OreBox content;
    private final MaintenanceChrome chrome;
    private final List<OreItemSlot> slots = new ArrayList<>();
    private final List<ItemStack> slotStacks = new ArrayList<>();
    private final OreButton repairButton;
    private final OreButton refuelButton;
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
        this.content = new OreBox(context);
        this.chrome = new MaintenanceChrome(context, this::onTuningClick);
        content.addChild(chrome);
        this.modal = new OreModal(context,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.maintenance.title", "载具维护")),
                content, WIDTH, HEIGHT);
        modal.setCloseOnBackdropClick(true);
        modal.setOnClose(screen::onModalClosed);
        // Persistent widgets: every server refresh only updates their enabled state and slots.
        // Recreating them would destroy the PRESSED state and break hold-to-refuel mid-hold.
        repairButton = new OreButton(context, ButtonVariant.PRIMARY, ControlSize.MD,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.maintenance.repair", "修复载具")),
                this::onRepairClick);
        GaragePlacement.button(repairButton, 8f, REPAIR_BUTTON_TOP, 305f, 20f);
        content.addChild(repairButton);
        refuelButton = new OreButton(context, ButtonVariant.PRIMARY, ControlSize.MD,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.maintenance.refuel", "加注燃料")),
                this::onRefuelClick);
        GaragePlacement.button(refuelButton, 8f, REFUEL_BUTTON_TOP, 305f, 20f);
        content.addChild(refuelButton);
        rebuild();
    }

    OreModal modal() {
        return modal;
    }

    void open() {
        modal.setOpen(true);
        screen.overlayManager().push(modal, OverlayManager.Layer.MODAL);
    }

    void close() {
        stopRefuelHold();
        modal.setOpen(false);
        screen.overlayManager().remove(modal);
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

    /**
     * Opens the L2 tuning stack. An external add-on that declared an override is evaluated once
     * (never per tick) with full {@code Throwable} isolation; any failure falls back natively.
     */
    private void onTuningClick() {
        if (def == null || instance == null) {
            return;
        }
        if (!def.tuningBounds().tunable() && !def.tuningBounds().hasDrivetrain()) {
            return;
        }
        if (screen.tryOpenTuningAddon(def, instance)) {
            return;
        }
        screen.openTuning(def, instance);
    }

    private void onRefuelClick() {
        boolean repeated = repeatedDuringHold;
        repeatedDuringHold = false;
        stopRefuelHold();
        // A held button already sent its repeats; releasing must not add a redundant request.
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
            // Keep the modal open; a transient store refresh must not snap maintenance shut.
            instance = null;
            rebuild();
            return;
        }
        instance = next;
        def = GarageViewLogic.findDef(state.defs(), next.defId());
        if (def == null) {
            defId = next.defId();
        } else {
            defId = def.id();
        }
        rebuild();
    }

    private void rebuild() {
        for (OreWidget slot : slots) {
            content.removeChild(slot);
        }
        slots.clear();
        slotStacks.clear();
        if (def == null) {
            chrome.setData(null, null);
            chrome.setTuningAvailable(false);
            repairButton.setEnabled(false);
            refuelButton.setEnabled(false);
            GaragePlacement.button(repairButton, 8f, REPAIR_BUTTON_TOP, 305f, 20f);
            GaragePlacement.button(refuelButton, 8f, REFUEL_BUTTON_TOP, 305f, 20f);
            return;
        }
        chrome.setData(def, instance);

        int repairCount = Math.min(def.repairMaterials().size(), MAX_SINGLE_ROW_MATERIALS);
        for (int index = 0; index < repairCount; index++) {
            addSlot(def.repairMaterials().get(index), SLOT_LEFT + index * SLOT_PITCH,
                    REPAIR_SLOT_TOP);
        }
        repairButton.setEnabled(GarageViewLogic.canRepair(instance, def));
        GaragePlacement.button(repairButton, 8f, REPAIR_BUTTON_TOP, 305f, 20f);

        int fuelCount = Math.min(def.fuels().size(), MAX_SINGLE_ROW_MATERIALS);
        for (int index = 0; index < fuelCount; index++) {
            addFuelSlot(def.fuels().get(index), SLOT_LEFT + index * SLOT_PITCH, FUEL_SLOT_TOP);
        }
        refuelButton.setEnabled(GarageViewLogic.canRefuel(instance, def));
        GaragePlacement.button(refuelButton, 8f, REFUEL_BUTTON_TOP, 305f, 20f);

        boolean tuningAvailable = instance != null
                && (def.tuningBounds().tunable() || def.tuningBounds().hasDrivetrain());
        chrome.setTuningAvailable(tuningAvailable);
    }

    private void addSlot(MatView material, float x, float y) {
        OreItemSlot slot = new OreItemSlot(context, SlotStyle.STANDARD_18);
        slot.setItem(GuiItemHelper.handleFor(material.itemOrTag(), material.required()));
        slot.setShowSingleCount(true);
        slot.setCountArgb(GarageViewLogic.slotCountColor(material));
        place(slot, x, y, 22f, 22f);
        content.addChild(slot);
        slots.add(slot);
        slotStacks.add(GuiItemHelper.stackFor(material.itemOrTag()));
    }

    private void addFuelSlot(FuelView fuel, float x, float y) {
        OreItemSlot slot = new OreItemSlot(context, SlotStyle.STANDARD_18);
        slot.setItem(GuiItemHelper.handleFor(fuel.itemOrTag(), fuel.required()));
        slot.setShowSingleCount(true);
        slot.setCountArgb(GarageViewLogic.slotCountColor(fuel));
        place(slot, x, y, 22f, 22f);
        content.addChild(slot);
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

    private static void place(OreWidget widget, float x, float y, float w, float h) {
        widget.style().position(LayoutStyle.Position.ABSOLUTE)
                .left(x).top(y).width(w).height(h);
    }

    private static final class MaintenanceChrome extends GarageWidget {
        private DefView def;
        private InstView instance;
        private final GarageBarWidget healthBar;
        private final GarageBarWidget fuelBar;
        private final OreIconButton tuningIcon;

        private MaintenanceChrome(ComponentContext context, Runnable onTuning) {
            super(context);
            style().position(LayoutStyle.Position.ABSOLUTE)
                    .left(0f).top(0f).width(WIDTH).height(HEIGHT - 20f);
            healthBar = new GarageBarWidget(context, 0xFF3C8527);
            place(healthBar, 59f, 36f, 200f, 5f);
            addChild(healthBar);
            fuelBar = new GarageBarWidget(context, 0xFFE0A020);
            place(fuelBar, 59f, 123f, 200f, 5f);
            addChild(fuelBar);
            tuningIcon = new OreIconButton(context, GarageTexture.ACTION_MAINTENANCE, 12, onTuning);
            tuningIcon.setHitPadding(2f);
            tuningIcon.setHoverBackgroundVisible(false);
            addChild(tuningIcon);
        }

        private void setData(DefView def, InstView instance) {
            this.def = def;
            this.instance = instance;
            healthBar.setRatio(instance == null ? 0f
                    : GarageViewLogic.ratio(instance.health(), instance.maxHealth()));
            fuelBar.setRatio(instance == null ? 0f
                    : GarageViewLogic.ratio(instance.fuel(), instance.maxFuel()));
            positionTuningIcon();
        }

        private void setTuningAvailable(boolean available) {
            tuningIcon.setEnabled(available);
            if (!available) {
                tuningIcon.update(1f);
            }
        }

        /**
         * Places the 12×12 wrench right after the real rendered title width. Long names clamp to
         * the modal's inner right edge instead of pushing the icon outside the card.
         */
        private void positionTuningIcon() {
            String name = def == null
                    ? GarageTexts.tr("flymetothemcoo.gui.stats.no_vehicle", "暂无载具")
                    : ClientPackLangOverlay.resolve(def.nameKey(), def.name());
            float x = 8f + titleWidth(name) + 6f;
            float maxX = WIDTH - 8f - 12f;
            place(tuningIcon, Math.min(x, maxX), 12f, 12f, 12f);
        }

        @Override
        public boolean contains(float x, float y) {
            return false;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            float x = bounds().x();
            float y = bounds().y();
            if (def == null) {
                title(ctx, GarageTexts.tr("flymetothemcoo.gui.stats.no_vehicle", "暂无载具"),
                        x + 8f, y + 8f, TEXT_PRIMARY);
                return;
            }
            super.renderBackground(ctx);
            title(ctx, ClientPackLangOverlay.resolve(def.nameKey(), def.name()), x + 8f, y + 8f,
                    TEXT_PRIMARY);
            float health = instance == null ? 0f : instance.health();
            float maxHealth = instance == null ? def.maxHealth() : instance.maxHealth();
            String healthText = Math.round(health) + " / " + Math.round(maxHealth);
            text(ctx, GarageTexts.tr("flymetothemcoo.gui.maintenance.remaining_health",
                    "剩余耐久："), x + 8f, y + 34f, TypeRole.LABEL, TEXT_SECONDARY);
            text(ctx, healthText, x + 313f - textWidth(healthText, TypeRole.CAPTION), y + 34f,
                    TypeRole.CAPTION, TEXT_SECONDARY);
            text(ctx, GarageTexts.tr("flymetothemcoo.gui.maintenance.required_materials",
                    "所需材料："), x + 8f, y + 49f, TypeRole.LABEL, TEXT_SECONDARY);
            float fuel = instance == null ? 0f : instance.fuel();
            float maxFuel = instance == null ? def.fuelCapacity() : instance.maxFuel();
            String fuelText = Math.round(fuel) + " / " + Math.round(maxFuel);
            text(ctx, GarageTexts.tr("flymetothemcoo.gui.maintenance.remaining_fuel",
                    "剩余燃料："), x + 8f, y + 121f, TypeRole.LABEL, TEXT_SECONDARY);
            text(ctx, fuelText, x + 313f - textWidth(fuelText, TypeRole.CAPTION), y + 121f,
                    TypeRole.CAPTION, TEXT_SECONDARY);
            text(ctx, GarageTexts.tr("flymetothemcoo.gui.maintenance.required_fuel",
                    "所需燃料："), x + 8f, y + 136f, TypeRole.LABEL, TEXT_SECONDARY);
        }

        @Override
        public void renderForeground(IRenderContext ctx) {
            if (tuningIcon.isEnabled() && tuningIcon.state() == ControlState.HOVER) {
                String label = GarageTexts.tr("flymetothemcoo.gui.tuning.title", "高级调校");
                float width = textWidth(label, TypeRole.CAPTION) + 8f;
                float x = Math.min(tuningIcon.bounds().x(),
                        bounds().x() + WIDTH - width - 4f);
                float y = tuningIcon.bounds().bottom() + 2f;
                rect(ctx, x, y, width, 14f, 0xF0101010);
                text(ctx, label, x + 4f, y + 2f, TypeRole.CAPTION, TEXT_PRIMARY);
            }
            super.renderForeground(ctx);
        }
    }
}