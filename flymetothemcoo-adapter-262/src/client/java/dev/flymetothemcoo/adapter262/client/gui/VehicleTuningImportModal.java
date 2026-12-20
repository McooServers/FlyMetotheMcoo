package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.config.ClientTuningFileStore;
import dev.flymetothemcoo.core.net.VehicleViews.DefView;
import dev.flymetothemcoo.core.physics.TuningCodec;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.ControlSize;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreBox;
import dev.hiore.components.OreButton;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreModal;
import dev.hiore.components.OreScrollPane;
import dev.hiore.components.OreWidget;
import dev.hiore.components.OverlayManager;
import dev.hiore.components.ScrollBarPolicy;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.ButtonVariant;
import dev.hiore.theme.TypeRole;
import java.util.List;

/**
 * Compact import sheet opened from the L2 tuning editor.
 *
 * <p>Two sources are supported: the system clipboard (an {@code FMTM1:} share code or raw
 * {@code key=value}/JSON text) and one of the local {@code .txt}/{@code .json}/{@code .jsonc}
 * presets under {@code config/flymetothemcoo/tunings/<vehicle-id>/}. Parsing stays inside
 * {@link TuningCodec}; this class only presents results and never writes vehicle state.</p>
 */
final class VehicleTuningImportModal {
    static final float WIDTH = 320f;
    static final float HEIGHT = 240f;
    static final float LIST_TOP = 46f;
    static final float LIST_HEIGHT = 126f;
    static final float STATUS_TOP = 176f;
    static final float BACK_TOP = 196f;

    @FunctionalInterface
    interface ImportConsumer {
        void accept(TuningCodec.TuningDocument document, String sourceLabel);
    }

    private final VehicleGarageScreen screen;
    private final ComponentContext context;
    private final DefView def;
    private final ImportConsumer consumer;
    private final OreModal modal;
    private final OreBox content;
    private final ImportStatusLabel status;
    private final List<String> files;

    VehicleTuningImportModal(VehicleGarageScreen screen, ComponentContext context, DefView def,
                             ImportConsumer consumer) {
        this.screen = screen;
        this.context = context;
        this.def = def;
        this.consumer = consumer;
        this.files = ClientTuningFileStore.listFiles(ClientTuningFileStore.defaultBaseDir(),
                def == null ? "" : def.id());
        this.content = new OreBox(context);
        this.modal = new OreModal(context,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.tuning.import.title", "导入调教")),
                content, WIDTH, HEIGHT);
        modal.setCloseOnBackdropClick(true);
        modal.setOnClose(screen::onModalClosed);

        OreButton clipboardButton = new OreButton(context, ButtonVariant.SECONDARY,
                ControlSize.MD, new LiteralText(GarageTexts.tr(
                        "flymetothemcoo.gui.tuning.import.clipboard", "从剪贴板导入")),
                this::importFromClipboard);
        GaragePlacement.button(clipboardButton, 8f, 8f, 304f, 20f);
        content.addChild(clipboardButton);

        OreLabel heading = new OreLabel(context, new LiteralText(GarageTexts.tr(
                "flymetothemcoo.gui.tuning.import.files", "本地调教文件：")), TypeRole.LABEL,
                LabelOverflow.ELLIPSIS, 304);
        GaragePlacement.place(heading, 8f, 32f, 304f, 12f);
        content.addChild(heading);

        OreBox listContent = new OreBox(context);
        listContent.style().position(LayoutStyle.Position.ABSOLUTE)
                .left(0f).top(0f).width(292f)
                .height(Math.max(LIST_HEIGHT - 6f, files.size() * 22f));
        if (files.isEmpty()) {
            OreLabel empty = new OreLabel(context, new LiteralText(GarageTexts.tr(
                    "flymetothemcoo.gui.tuning.import.empty", "未找到本地调教文件")),
                    TypeRole.CAPTION, LabelOverflow.ELLIPSIS, 292);
            GaragePlacement.place(empty, 0f, 2f, 292f, 12f);
            listContent.addChild(empty);
        } else {
            for (int index = 0; index < files.size(); index++) {
                String fileName = files.get(index);
                OreButton fileButton = new OreButton(context, ButtonVariant.GHOST,
                        ControlSize.MD, new LiteralText(fileName),
                        () -> importFile(fileName));
                GaragePlacement.button(fileButton, 0f, index * 22f, 292f, 18f);
                listContent.addChild(fileButton);
            }
        }
        OreScrollPane listScroll = new OreScrollPane(context, listContent,
                ScrollBarPolicy.AUTO);
        GaragePlacement.place(listScroll, 8f, LIST_TOP, 304f, LIST_HEIGHT);
        content.addChild(listScroll);

        status = new ImportStatusLabel(context);
        GaragePlacement.place(status, 8f, STATUS_TOP, 304f, 14f);
        content.addChild(status);

        OreButton back = new OreButton(context, ButtonVariant.PRIMARY, ControlSize.MD,
                new LiteralText(GarageTexts.tr("flymetothemcoo.gui.tuning.import.back", "返回")),
                this::close);
        GaragePlacement.button(back, 8f, BACK_TOP, 304f, 20f);
        content.addChild(back);
    }

    void open() {
        modal.setOpen(true);
        screen.overlayManager().push(modal, OverlayManager.Layer.MODAL);
    }

    private void close() {
        modal.setOpen(false);
        screen.overlayManager().remove(modal);
    }

    private void importFromClipboard() {
        String raw = context.clipboard().get();
        if (raw == null || raw.isBlank()) {
            status.show(GarageTexts.tr("flymetothemcoo.gui.tuning.import.clipboard_empty",
                    "剪贴板为空"), true);
            return;
        }
        accept(TuningCodec.parseAuto(raw), GarageTexts.tr(
                "flymetothemcoo.gui.tuning.import.source_clipboard", "剪贴板"));
    }

    private void importFile(String fileName) {
        TuningCodec.TuningParseResult result = ClientTuningFileStore.importFile(
                ClientTuningFileStore.defaultBaseDir(), def == null ? "" : def.id(), fileName);
        accept(result, fileName);
    }

    private void accept(TuningCodec.TuningParseResult result, String sourceLabel) {
        if (result == null || !result.ok() || result.document() == null) {
            String error = result == null ? "INVALID_INPUT" : result.errorCode();
            status.show(GarageTexts.tr("flymetothemcoo.gui.tuning.import.failed",
                    "导入失败：%s", error), true);
            return;
        }
        consumer.accept(result.document(), sourceLabel);
        close();
    }

    /** One-line status text; red on rejection, muted otherwise. */
    private static final class ImportStatusLabel extends GarageWidget {
        private String text = "";
        private boolean error;

        private ImportStatusLabel(ComponentContext context) {
            super(context);
        }

        private void show(String text, boolean error) {
            this.text = text == null ? "" : text;
            this.error = error;
        }

        @Override
        public boolean contains(float x, float y) {
            return false;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            if (!text.isEmpty()) {
                text(ctx, text, bounds().x(), bounds().y(), TypeRole.CAPTION,
                        error ? 0xFFFF8A8A : TEXT_SECONDARY);
            }
        }
    }
}
