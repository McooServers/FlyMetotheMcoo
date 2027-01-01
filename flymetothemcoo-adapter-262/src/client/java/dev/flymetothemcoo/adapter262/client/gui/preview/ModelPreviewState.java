package dev.flymetothemcoo.adapter262.client.gui.preview;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;

/**
 * Immutable PIP state carrying one BlockBench preview. Coordinates are vanilla GUI-space pixels;
 * the handle supplies the initial framing, independently of user zoom and rotation.
 */
final class ModelPreviewState implements PictureInPictureRenderState {
    private final BbModelPreviewHandle handle;
    private final int x0;
    private final int y0;
    private final int x1;
    private final int y1;
    private final float scale;
    private final ScreenRectangle scissorArea;
    private final ScreenRectangle bounds;
    private final float yaw;
    private final float pitch;
    private final float zoom;
    private final float partialTick;

    ModelPreviewState(BbModelPreviewHandle handle, int x0, int y0, int x1, int y1,
                      ScreenRectangle scissorArea, float yaw, float pitch, float zoom,
                      float partialTick) {
        this.handle = handle;
        this.x0 = x0;
        this.y0 = y0;
        this.x1 = x1;
        this.y1 = y1;
        this.scale = handle.fit(x1 - x0, y1 - y0);
        this.scissorArea = scissorArea;
        this.bounds = PictureInPictureRenderState.getBounds(x0, y0, x1, y1, scissorArea);
        this.yaw = yaw;
        this.pitch = pitch;
        this.zoom = zoom;
        this.partialTick = partialTick;
    }

    BbModelPreviewHandle handle() {
        return handle;
    }

    float yaw() {
        return yaw;
    }

    float pitch() {
        return pitch;
    }

    float zoom() {
        return zoom;
    }

    float partialTick() {
        return partialTick;
    }

    @Override
    public int x0() {
        return x0;
    }

    @Override
    public int x1() {
        return x1;
    }

    @Override
    public int y0() {
        return y0;
    }

    @Override
    public int y1() {
        return y1;
    }

    @Override
    public float scale() {
        return scale;
    }

    @Override
    public ScreenRectangle scissorArea() {
        return scissorArea;
    }

    @Override
    public ScreenRectangle bounds() {
        return bounds;
    }
}