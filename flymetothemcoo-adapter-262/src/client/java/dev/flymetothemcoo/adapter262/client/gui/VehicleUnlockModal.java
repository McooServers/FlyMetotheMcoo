package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.gui.vue.UnlockModalAotScene;
import dev.flymetothemcoo.adapter262.client.net.ClientPackLangOverlay;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.GuiStatePayload;
import dev.flymetothemcoo.core.gui.GarageViewLogic;
import dev.flymetothemcoo.core.net.VehicleViews.DefView;
import dev.flymetothemcoo.core.net.VehicleViews.MatView;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreBox;
import dev.hiore.components.OreItemSlot;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreModal;
import dev.hiore.components.OreWidget;
import dev.hiore.components.SlotStyle;
import dev.hiore.components.TextAlign;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.geom.Insets;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.ControlState;
import dev.hiore.theme.TypeRole;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.ItemStack;

/**
 * 360×228 Moonlight unlock modal (L2) powered by HiOre 2.0 Vue 3 AOT ({@code UnlockModal.vue}).
 *
 * <p>Presents vehicle summary, XP unlock status indicator dot, single-row 10-slot crafting
 * material tray with native item tooltips and research/submit/craft actions.</p>
 */
final class VehicleUnlockModal {
    static final float WIDTH = 360f;
    static final float HEIGHT = 240f;
    static final float CONTENT_HEIGHT = HEIGHT - StudioModalFrame.HEADER_HEIGHT;
    static final float MATERIAL_PITCH = 29f;
    static final float MATERIAL_SIZE = 22f;
    static final float MATERIAL_TRAY_WIDTH = 296f;
    static final int MAX_SINGLE_ROW_MATERIALS = 10;

    private final VehicleGarageScreen screen;
    private final ComponentContext context;
    private final OreModal modal;
    private final UnlockModalAotScene aotScene;
    private final VuePageBridge.Mounted mounted;
    private final OreBox descriptionBox;
    private final XpBadge xpBadge;
    private final OreBox materialTray;
    private final List<OreItemSlot> materialSlots = new ArrayList<>();
    private final List<ItemStack> materialStacks = new ArrayList<>();
    private DefView def;

    VehicleUnlockModal(VehicleGarageScreen screen, ComponentContext context, DefView def) {
        this.screen = screen;
        this.context = context;
        this.def = def;
        this.descriptionBox = new OreBox(context);
        this.descriptionBox.style().width(336f).height(24f).flexShrink(0f);
        this.xpBadge = new XpBadge(context);
        this.xpBadge.style().width(316f).height(14f).flexShrink(0f);
        this.materialTray = new OreBox(context);
        this.materialTray.style().width(MATERIAL_TRAY_WIDTH).height(MATERIAL_SIZE).flexShrink(0f);

        UnlockModalAotScene.UnlockHost host = new UnlockModalAotScene.UnlockHost() {
            @Override
            public String vehicleName() {
                return VehicleUnlockModal.this.def == null
                        ? ""
                        : ClientPackLangOverlay.resolve(
                                VehicleUnlockModal.this.def.nameKey(),
                                VehicleUnlockModal.this.def.name());
            }

            @Override
            public String vehicleTypeLabel() {
                if (VehicleUnlockModal.this.def == null) {
                    return "";
                }
                return "GROUND".equals(VehicleUnlockModal.this.def.type())
                        ? GarageTexts.tr("flymetothemcoo.gui.filter.ground", "地面载具")
                        : GarageTexts.tr("flymetothemcoo.gui.filter.air", "飞行载具");
            }

            @Override
            public String materialHeader() {
                return GarageTexts.tr("flymetothemcoo.gui.unlock.required_materials", "所需材料：");
            }

            @Override
            public String unlockLabel() {
                if (VehicleUnlockModal.this.def == null) {
                    return "";
                }
                return VehicleUnlockModal.this.def.unlocked()
                        ? GarageTexts.tr("flymetothemcoo.gui.unlock.unlocked", "已解锁")
                        : GarageTexts.tr("flymetothemcoo.gui.unlock.unlock", "扣除 %s 等级解锁载具")
                                .replace("%s", Integer.toString(
                                        VehicleUnlockModal.this.def.researchLevels()));
            }

            @Override
            public boolean unlockDisabled() {
                return VehicleUnlockModal.this.def == null
                        || !GarageViewLogic.canUnlock(VehicleUnlockModal.this.def,
                                screen.experienceLevel());
            }

            @Override
            public String submitLabel() {
                if (VehicleUnlockModal.this.def == null) {
                    return "";
                }
                return VehicleUnlockModal.this.def.submitted()
                        ? GarageTexts.tr("flymetothemcoo.gui.unlock.submitted", "材料已提交")
                        : GarageTexts.tr("flymetothemcoo.gui.unlock.submit", "提交材料");
            }

            @Override
            public boolean submitDisabled() {
                return VehicleUnlockModal.this.def == null
                        || !GarageViewLogic.canSubmit(VehicleUnlockModal.this.def);
            }

            @Override
            public String craftLabel() {
                return GarageTexts.tr("flymetothemcoo.gui.unlock.craft", "制造载具");
            }

            @Override
            public boolean craftDisabled() {
                return VehicleUnlockModal.this.def == null
                        || !GarageViewLogic.canCraft(VehicleUnlockModal.this.def);
            }

            @Override
            public void onUnlock() {
                if (VehicleUnlockModal.this.def != null) {
                    screen.sendAction(VehicleProtocol.ACTION_RESEARCH,
                            VehicleUnlockModal.this.def.id(), "", "");
                }
            }

            @Override
            public void onSubmit() {
                if (VehicleUnlockModal.this.def != null) {
                    screen.sendAction(VehicleProtocol.ACTION_SUBMIT_MATERIALS,
                            VehicleUnlockModal.this.def.id(), "", "");
                }
            }

            @Override
            public void onCraft() {
                if (VehicleUnlockModal.this.def != null) {
                    screen.sendAction(VehicleProtocol.ACTION_CRAFT,
                            VehicleUnlockModal.this.def.id(), "", "");
                }
            }
        };

        this.aotScene = new UnlockModalAotScene(host)
                .slot("description-box", ctx -> descriptionBox)
                .slot("xp-badge", ctx -> xpBadge)
                .slot("material-slots", ctx -> materialTray);
        this.mounted = VuePageBridge.mount(aotScene.scene(context.theme()), context, WIDTH, CONTENT_HEIGHT,
                new Insets(0f, 0f, 0f, 0f), 0f);
        String title = GarageTexts.tr("flymetothemcoo.gui.unlock.title", "载具解锁");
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
        modal.setViewport(new Rect2f(0f, 0f, VehicleGarageScreen.SCENE_WIDTH,
                VehicleGarageScreen.SCENE_HEIGHT));
        screen.openModal(modal);
        modal.layoutContent();
    }

    void close() {
        screen.closeModal(modal);
    }

    void update(GuiStatePayload state) {
        DefView next = GarageViewLogic.findDef(state.defs(), def == null ? "" : def.id());
        if (next == null) {
            close();
            return;
        }
        def = next;
        rebuild();
    }

    private void rebuild() {
        for (OreWidget child : new ArrayList<>(descriptionBox.children())) {
            descriptionBox.removeChild(child);
        }
        for (OreWidget child : new ArrayList<>(materialTray.children())) {
            materialTray.removeChild(child);
        }
        materialSlots.clear();
        materialStacks.clear();

        if (def == null) {
            xpBadge.setState(false, false, "");
            aotScene.sync(mounted.tree());
            return;
        }

        String description = ClientPackLangOverlay.resolve(def.description());
        if (description == null || description.isBlank()) {
            description = GarageTexts.tr("flymetothemcoo.gui.no_description", "暂无简介");
        }
        OreLabel descLabel = new OreLabel(context, new LiteralText(description), TypeRole.BODY,
                LabelOverflow.WRAP, 336, 2, TextAlign.START);
        descLabel.style().position(LayoutStyle.Position.ABSOLUTE)
                .left(0f).top(0f).width(336f).height(TypeRole.BODY.lineHeight() * 2f);
        descriptionBox.addChild(descLabel);

        int experience = screen.experienceLevel();
        boolean unlocked = def.unlocked();
        boolean xpReady = unlocked || experience >= def.researchLevels();
        String xpText = unlocked
                ? GarageTexts.tr("flymetothemcoo.gui.unlock.xp_unlocked", "研发已解锁 · 可提交材料制造")
                : GarageTexts.tr("flymetothemcoo.gui.unlock.xp_status", "经验需求：%s 级（当前 %c 级）")
                        .replace("%s", Integer.toString(def.researchLevels()))
                        .replace("%c", Integer.toString(experience));
        xpBadge.setState(unlocked, xpReady, xpText);

        int materialCount = Math.min(def.craftMaterials().size(), MAX_SINGLE_ROW_MATERIALS);
        for (int index = 0; index < materialCount; index++) {
            MatView material = def.craftMaterials().get(index);
            OreItemSlot slot = new OreItemSlot(context, SlotStyle.STANDARD_18).setChromeVisible(false);
            slot.setItem(GuiItemHelper.handleFor(material.itemOrTag(), material.required()));
            slot.setShowSingleCount(true);
            slot.setCountArgb(GarageViewLogic.slotCountColor(material));
            slot.style().position(LayoutStyle.Position.ABSOLUTE)
                    .left(index * MATERIAL_PITCH).top(0f)
                    .width(MATERIAL_SIZE).height(MATERIAL_SIZE);
            materialTray.addChild(slot);
            materialSlots.add(slot);
            materialStacks.add(GuiItemHelper.stackFor(material.itemOrTag()));
        }

        aotScene.sync(mounted.tree());
    }

    /** Native item tooltip source for the material row; null when the pointer is elsewhere. */
    ItemStack hoveredMaterial() {
        for (int i = 0; i < materialSlots.size(); i++) {
            if (materialSlots.get(i).state() == ControlState.HOVER) {
                return materialStacks.get(i);
            }
        }
        return null;
    }

    /** Right edge of the last slot inside the single material row tray. */
    static float materialSlotRightEdge(int count) {
        return Math.max(0, count - 1) * MATERIAL_PITCH + MATERIAL_SIZE;
    }

    private static final class XpBadge extends GarageWidget {
        private boolean unlocked;
        private boolean ready;
        private String status = "";

        private XpBadge(ComponentContext context) {
            super(context);
        }

        private void setState(boolean unlocked, boolean ready, String status) {
            this.unlocked = unlocked;
            this.ready = ready;
            this.status = status == null ? "" : status;
        }

        @Override
        public boolean contains(float x, float y) {
            return false;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            if (status.isEmpty()) {
                return;
            }
            int dot = (unlocked || ready)
                    ? MoonlightTheme.TELEMETRY_GREEN : MoonlightTheme.TELEMETRY_AMBER;
            float cy = bounds().y() + bounds().height() * 0.5f;
            ctx.submitCircle(bounds().x() + 4f, cy, 3f, dot, 0, 0f);
            text(ctx, status, bounds().x() + 12f, bounds().y() + 2f, TypeRole.CAPTION, dot);
        }
    }
}
