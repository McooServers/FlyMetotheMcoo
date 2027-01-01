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
 * <p>Factory-built widgets in the 880×495 scene use a separate HiOre ComponentContext.
 * Map its local preview rectangles through the live fit/scroll pose. The host composites
 * perspective and group opacity later, so neither belongs in this calculation.</p>
 */
public final class GarageGameObjectRenderer implements IGameObjectRenderer {
    private static final Style MINECRAFT_TEN_STYLE = Style.EMPTY.withFont(
            new FontDescription.Resource(Identifier.fromNamespaceAndPath("hiore", "minecraft_ten")));

    private final Vector2f topLeft = new Vector2f();
    private final Vector2f bottomRight = new Vector2f();
    private GuiGraphicsExtractor extractor;
    private float partialTick;
    private String cachedTitleText;
    private Component cachedTitleComponent;

    public void bind(GuiGraphicsExtractor extractor, float partialTick) {
        this.extractor = extractor;
        this.partialTick = partialTick;
    }

    public void unbind() {
        this.extractor = null;
        this.partialTick = 0f;
    }

    @Override
    public void submitItem(IItemHandle handle, Rect2f rect, float scale) {
        if (!(handle instanceof Fabric26ItemHandle item) || extractor == null) {
            return;
        }
        Matrix3x2fStack pose = extractor.pose();
        pose.pushMatrix();
        try {
            pose.translate(rect.x(), rect.y());
            if (scale != 1f) pose.scale(scale, scale);
            extractor.item(item.stack(), 0, 0);
        } finally {
            pose.popMatrix();
        }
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
        pose.transformPosition(rect.x(), rect.y(), topLeft);
        pose.transformPosition(rect.right(), rect.bottom(), bottomRight);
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