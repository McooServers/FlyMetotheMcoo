package dev.flymetothemcoo.adapter262.client.gui.preview;

import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBModel;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBModelLoader;
import dev.hiore.components.platform.IModelPreviewHandle;
import net.minecraft.resources.Identifier;

/**
 * HiOre model preview handle backed by a parsed BlockBench graph. Only the stable resource id is
 * exposed as the cache key; the model itself stays inside the FlyMe adapter.
 */
public final class BbModelPreviewHandle implements IModelPreviewHandle {
    private final Identifier modelId;
    private final BBModel model;
    private final boolean showroom;
    private final boolean orbit;

    private BbModelPreviewHandle(Identifier modelId, BBModel model, boolean showroom, boolean orbit) {
        this.modelId = modelId;
        this.model = model;
        this.showroom = showroom;
        this.orbit = orbit;
    }

    public static BbModelPreviewHandle load(Identifier modelId) {
        return new BbModelPreviewHandle(modelId, BBModelLoader.get(modelId), false, false);
    }

    public static BbModelPreviewHandle showroom(Identifier id, boolean orbit) {
        return new BbModelPreviewHandle(id, BBModelLoader.get(id), true, orbit);
    }

    float fit(float width, float height) {
        return showroom ? model.previewExtents().scale(width, height, orbit)
                : Math.max(0.01f, Math.min(width, height) * 0.36f / Math.max(0.5f, model.boundingRadius()));
    }

    @Override
    public String key() {
        return modelId.toString();
    }

    @Override
    public boolean isReady() {
        return model != null && !model.root.isEmpty();
    }

    public BBModel model() {
        return model;
    }
}