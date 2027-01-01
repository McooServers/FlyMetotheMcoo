package dev.flymetothemcoo.adapter262.client.gui.preview;

import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBModel;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBModelLoader;
import dev.hiore.adapter262.Fabric26ItemHandle;
import dev.hiore.components.platform.IGameObjectRenderer;
import dev.hiore.components.platform.IModelPreviewHandle;
import dev.hiore.core.geom.Rect2f;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2fStack;
import org.joml.Vector2f;

/**
 * Game-object renderer for the FlyMe-built HiOre component tree.
 *
 * <p>The HiOre adapter's own {@code Fabric26GameObjectRenderer} maps fit transforms manually and
 * cannot see the scroll translation applied by {@code OreScrollPane}. This renderer derives the
 * screen-space rectangle from the live {@link GuiGraphicsExtractor} pose, so items and PIP model
 * previews stay inside scrolled containers and are clipped by the active scissor rectangle.</p>
 */
public final class GarageGameObjectRenderer implements IGameObjectRenderer {
    private static final Style MINECRAFT_TEN_STYLE = Style.EMPTY.withFont(
            new FontDescription.Resource(Identifier.fromNamespaceAndPath("hiore", "minecraft_ten")));

    private GuiGraphicsExtractor extractor;
    private float partialTick;
    private boolean blurredThisFrame;
    private String cachedTitleText;
    private Component cachedTitleComponent;

    public void bind(GuiGraphicsExtractor extractor, float partialTick) {
        this.extractor = extractor;
        this.partialTick = partialTick;
        this.blurredThisFrame = false;
    }

    public void unbind() {
        this.extractor = null;
        this.partialTick = 0f;
        this.blurredThisFrame = false;
    }

    /** Records that the screen background already executed this frame's single GPU blur pass. */
    public void markFrameBlurred() {
        this.blurredThisFrame = true;
    }

    /**
     * Blurs everything rendered so far (live world + primary garage + lower modals) once per frame
     * and paints a seamless edge-to-edge full-screen scrim in identity GUI coordinates.
     */
    public void blurBeforeModal(int fullScreenScrimArgb) {
        if (extractor == null) {
            return;
        }
        if (!blurredThisFrame) {
            extractor.nextStratum();
            extractor.blurBeforeThisStratum();
            blurredThisFrame = true;
        }
        Matrix3x2fStack pose = extractor.pose();
        pose.pushMatrix();
        try {
            pose.identity();
            extractor.fill(0, 0, extractor.guiWidth(), extractor.guiHeight(), fullScreenScrimArgb);
        } finally {
            pose.popMatrix();
        }
    }

    @Override
    public void submitItem(IItemHandle handle, Rect2f rect, float scale) {
        if (!(handle instanceof Fabric26ItemHandle item) || extractor == null) {
            return;
        }
        Matrix3x2fStack pose = extractor.pose();
        pose.pushMatrix();
        pose.translate(rect.x(), rect.y());
        if (scale != 1f) {
            pose.scale(scale, scale);
        }
        extractor.item(item.stack(), 0, 0);
        pose.popMatrix();
    }

    @Override
    public void submitFluid(IFluidHandle handle, Rect2f rect) {
        // No fluid slots are used by the garage UI.
    }

    @Override
    public void submitEntity(IEntityHandle handle, Rect2f rect, float yaw, float pitch) {
        // No entity previews are used by the garage UI.
    }

    @Override
    public void submitModel(IModelPreviewHandle handle, Rect2f rect, float yaw, float pitch,
                            float zoom, boolean orthographic) {
        if (!(handle instanceof BbModelPreviewHandle modelHandle) || extractor == null
                || !modelHandle.isReady()) {
            return;
        }
        GuiRenderState state = GuiRenderStateAccess.renderState(extractor);
        if (state == null) {
            return;
        }
        Matrix3x2fStack pose = extractor.pose();
        // The live pose already contains the scroll translation and HiOre scale. Map the logical
        // preview rect into vanilla GUI-scaled pixels and let ModelPreviewState auto-fit the model.
        Vector2f topLeft = pose.transformPosition(rect.x(), rect.y(), new Vector2f());
        Vector2f bottomRight = pose.transformPosition(rect.right(), rect.bottom(), new Vector2f());
        int x0 = Math.round(Math.min(topLeft.x, bottomRight.x));
        int y0 = Math.round(Math.min(topLeft.y, bottomRight.y));
        int x1 = Math.round(Math.max(topLeft.x, bottomRight.x));
        int y1 = Math.round(Math.max(topLeft.y, bottomRight.y));
        if (x1 <= x0 || y1 <= y0) {
            return;
        }
        ScreenRectangle scissor = GuiRenderStateAccess.scissorArea(extractor);
        state.addPicturesInPictureState(new ModelPreviewState(modelHandle, x0, y0, x1, y1,
                scissor, yaw, pitch, zoom, partialTick));
    }

    /**
     * Draws a centred ASCII display heading in HiOre's bundled {@code hiore:minecraft_ten} font
     * even while HarmonyOS Sans HD font is active for body text, without mutating global
     * {@code OreFonts} state.
     *
     * @return {@code true} when submitted to the live extractor; {@code false} in headless tests
     */
    public boolean submitDisplayTitleCentered(String text, float centerX, float top,
                                              float scale, int argb) {
        if (extractor == null || text == null || text.isEmpty()) {
            return false;
        }
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.font == null) {
            return false;
        }
        if (!text.equals(cachedTitleText) || cachedTitleComponent == null) {
            cachedTitleText = text;
            cachedTitleComponent = Component.literal(text).withStyle(MINECRAFT_TEN_STYLE);
        }
        Font font = client.font;
        float safeScale = Float.isFinite(scale) && scale > 0f ? scale : 1f;
        float width = font.width(cachedTitleComponent) * safeScale;
        Matrix3x2fStack pose = extractor.pose();
        pose.pushMatrix();
        try {
            pose.translate(centerX - width * 0.5f, top);
            if (safeScale != 1f) {
                pose.scale(safeScale, safeScale);
            }
            extractor.text(font, cachedTitleComponent, 0, 0, argb, false);
        } finally {
            pose.popMatrix();
        }
        return true;
    }

    /**
     * Pushes exactly one vanilla scissor layer for a HiOre logical rectangle.
     *
     * <p>HiOre's {@code Fabric26RenderContext.popClip()} re-enables the parent clip through
     * {@code enableScissor} instead of popping the nested layer. Because 26.2's
     * {@code GuiGraphicsExtractor.enableScissor} intersects the new rectangle with the current
     * stack top, that leaves the nested scissor latched for the rest of the frame (the list
     * viewport clipped out the search row below it). Callers that need a nested clip push and pop
     * the native layer themselves so the stack stays balanced.</p>
     *
     * <p>{@code enableScissor(x0, y0, x1, y1)} takes the same logical (pre-pose) coordinates as
     * HiOre's {@code pushClip} and applies the live pose transform itself, so no manual pose
     * multiplication is performed here (doing both would double-scale the rectangle).</p>
     *
     * @return {@code true} when a layer was pushed; pass the result to {@link #popNativeScissor()}
     */
    public boolean pushNativeScissor(Rect2f logicalRect) {
        if (extractor == null || logicalRect == null || logicalRect.isEmpty()) {
            return false;
        }
        int x0 = Math.round(logicalRect.x());
        int y0 = Math.round(logicalRect.y());
        int x1 = Math.round(logicalRect.right());
        int y1 = Math.round(logicalRect.bottom());
        if (x1 <= x0 || y1 <= y0) {
            return false;
        }
        extractor.enableScissor(x0, y0, x1, y1);
        return true;
    }

    /** Pops exactly one layer pushed by {@link #pushNativeScissor(Rect2f)}. */
    public void popNativeScissor() {
        if (extractor != null) {
            extractor.disableScissor();
        }
    }

    /** Preview handle for a distributed or classpath model id; ready only when it parsed. */
    public static IModelPreviewHandle handleFor(Identifier modelId) {
        BBModel model = modelId == null ? null : BBModelLoader.get(modelId);
        return model == null ? new MissingHandle(modelId) : BbModelPreviewHandle.load(modelId);
    }

    private static final class MissingHandle implements IModelPreviewHandle {
        private final Identifier id;

        private MissingHandle(Identifier id) {
            this.id = id;
        }

        @Override
        public String key() {
            return id == null ? "missing" : id.toString();
        }

        @Override
        public boolean isReady() {
            return false;
        }
    }
}