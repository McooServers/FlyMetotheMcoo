package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.config.ClientSettings;
import dev.flymetothemcoo.adapter262.client.gui.preview.GarageGameObjectRenderer;
import dev.flymetothemcoo.core.input.PressGate;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.platform.IModelPreviewHandle;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.TypeRole;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

/**
 * Spotlight {@code 172×148} Moonlight frosted-glass vehicle card for the unified catalog.
 *
 * <p>Top-left renders an AIR/GROUND capsule; top-right provides an independent clickable favorite
 * star; center displays the rotating 3D preview with subtle moonlight glow; bottom displays the
 * vehicle name and live ownership status indicator.</p>
 */
final class VehicleCardWidget extends GarageWidget {
    static final float CARD_WIDTH = 172f;
    static final float CARD_HEIGHT = 148f;
    private static final float STAR_SIZE = 20f;

    private final String defId;
    private final String name;
    private final String type;
    private final boolean locked;
    private final boolean active;
    private final boolean owned;
    private final boolean favorite;
    private final Identifier modelId;
    private final Rect2f previewRect = new Rect2f();
    private final Runnable onClick;
    private final Runnable onToggleFavorite;

    private IModelPreviewHandle model;
    private float yaw = -18f;
    private boolean hovered;
    private boolean starHovered;
    private final PressGate pressGate = new PressGate();
    private int pressedPart = -1;
    private int retryTicks;

    VehicleCardWidget(ComponentContext context, String defId, String name, String type,
                      boolean locked, boolean owned, boolean active, boolean favorite,
                      @Nullable Identifier modelId, Runnable onClick, Runnable onToggleFavorite) {
        super(context);
        this.defId = defId;
        this.name = name == null ? defId : name;
        this.type = type == null ? "AIR" : type;
        this.locked = locked;
        this.owned = owned;
        this.active = active;
        this.favorite = favorite;
        this.modelId = modelId;
        this.onClick = onClick;
        this.onToggleFavorite = onToggleFavorite;
        this.model = modelId == null ? null : GarageGameObjectRenderer.handleFor(modelId);
        style().position(LayoutStyle.Position.ABSOLUTE)
                .width(CARD_WIDTH).height(CARD_HEIGHT);
    }

    void place(float x, float y) {
        style().left(x).top(y);
    }

    String defId() {
        return defId;
    }

    private boolean hitStar(float x, float y) {
        float sx = bounds().right() - STAR_SIZE - 6f;
        float sy = bounds().y() + 6f;
        return x >= sx && x <= sx + STAR_SIZE && y >= sy && y <= sy + STAR_SIZE;
    }

    @Override
    public void setHovered(boolean hovered) {
        this.hovered = hovered;
        if (!hovered) {
            this.starHovered = false;
        }
    }

    @Override
    public boolean pointerMove(float x, float y) {
        starHovered = hitStar(x, y);
        return false;
    }

    @Override
    public boolean pointerDown(float x, float y) {
        if (!contains(x, y)) {
            pressedPart = -1;
            return pressGate.pointerDown(false);
        }
        pressedPart = hitStar(x, y) && onToggleFavorite != null ? 1 : 0;
        return pressGate.pointerDown(pressedPart == 1 || onClick != null);
    }

    @Override
    public boolean pointerUp(float x, float y) {
        int origin = pressedPart;
        pressedPart = -1;
        boolean inside = contains(x, y);
        int currentPart = hitStar(x, y) && onToggleFavorite != null ? 1 : 0;
        if (!pressGate.pointerUp(inside && origin >= 0 && currentPart == origin)) {
            return false;
        }
        if (origin == 1 && onToggleFavorite != null) {
            onToggleFavorite.run();
            return true;
        }
        if (onClick != null) {
            onClick.run();
            return true;
        }
        return false;
    }

    @Override
    public void update(float deltaSeconds) {
        if (ClientSettings.get().previewAutoRotate()) {
            yaw = (yaw + deltaSeconds * 24f) % 360f;
        }
        retryTicks++;
        if ((model == null || !model.isReady()) && modelId != null && retryTicks % 40 == 0) {
            model = GarageGameObjectRenderer.handleFor(modelId);
        }
        super.update(deltaSeconds);
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        float x = bounds().x();
        float y = bounds().y();
        float w = CARD_WIDTH;
        float h = CARD_HEIGHT;

        int bg = hovered ? 0xE61C2438 : MoonlightTheme.BG_CARD;
        int border = hovered ? 0xAA38BDF8 : MoonlightTheme.BORDER_GLASS;
        if (hovered) {
            ctx.submitSdfRect(rect(x - 1f, y - 1f, w + 2f, h + 2f), 0x1E38BDF8, 11f, 0f);
        }
        ctx.submitSdfRect(rect(x, y, w, h), bg, 10f, 0f);
        ctx.submitSdfRect(rect(x, y, w, h), border, 10f, 1f);

        // Subtle spotlight halo behind rotating model.
        float cx = x + w * 0.5f;
        float cy = y + 66f;
        ctx.submitCircle(cx, cy, hovered ? 44f : 38f, hovered ? 0x1C38BDF8 : 0x10BBCFE5, 0, 0f);

        previewRect.set(x + 10f, y + 20f, w - 20f, 92f);
        if (model != null && model.isReady()) {
            context.gameObjectRenderer().submitModel(model, previewRect, yaw, 18f, 1.0f, false);
        } else {
            textCentered(ctx, "?", cx, y + 54f, TypeRole.TITLE, 0xFF64748B);
        }

        // Bottom frosted info bar divider
        ctx.submitSdfRect(rect(x + 8f, y + 114f, w - 16f, 1f), MoonlightTheme.BORDER_SUBTLE, 0f, 0f);
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        float x = bounds().x();
        float y = bounds().y();

        // Top-left AIR / GROUND badge
        boolean ground = "GROUND".equalsIgnoreCase(type);
        String typeText = ground
                ? GarageTexts.tr("flymetothemcoo.gui.catalog.ground_short", "地面")
                : GarageTexts.tr("flymetothemcoo.gui.catalog.air_short", "飞行");
        int typeColor = ground ? MoonlightTheme.TELEMETRY_GREEN : MoonlightTheme.ACCENT_CYAN;
        float bw = textWidth(typeText, TypeRole.CAPTION) + 10f;
        ctx.submitSdfRect(rect(x + 7f, y + 7f, bw, 14f),
                0x24000000 | (typeColor & 0xFFFFFF), 7f, 0f);
        ctx.submitSdfRect(rect(x + 7f, y + 7f, bw, 14f),
                0x66000000 | (typeColor & 0xFFFFFF), 7f, 1f);
        textCentered(ctx, typeText, x + 7f + bw * 0.5f, y + 10f, TypeRole.CAPTION, typeColor);

        // Top-right independent favorite star
        float sx = x + CARD_WIDTH - STAR_SIZE - 6f;
        float sy = y + 6f;
        if (starHovered) {
            ctx.submitSdfRect(rect(sx, sy, STAR_SIZE, STAR_SIZE), 0x33BBCFE5, 10f, 0f);
        }
        GarageIcons.draw(ctx, favorite ? GarageIcons.STAR_FILLED : GarageIcons.STAR_EMPTY,
                sx + 3.5f, sy + 3.5f, 13f,
                favorite ? MoonlightTheme.TELEMETRY_AMBER
                        : starHovered ? MoonlightTheme.TEXT_PRIMARY : MoonlightTheme.TEXT_MUTED);

        // Bottom vehicle name
        String display = ellipsize(name, locked ? 136f : 154f);
        int nameColor = locked ? MoonlightTheme.TEXT_SECONDARY : MoonlightTheme.TEXT_PRIMARY;
        if (locked) {
            GarageIcons.draw(ctx, GarageIcons.LOCK, x + 9f, y + 119f, 11f,
                    MoonlightTheme.TELEMETRY_AMBER);
            text(ctx, display, x + 23f, y + 119f, TypeRole.BODY, nameColor);
        } else {
            text(ctx, display, x + 9f, y + 119f, TypeRole.BODY, nameColor);
        }

        // Bottom-most live status indicator dot + short caption
        String stateText;
        int stateColor;
        if (active) {
            stateText = GarageTexts.tr("flymetothemcoo.gui.showroom.status.active", "已召唤");
            stateColor = MoonlightTheme.TELEMETRY_GREEN;
        } else if (owned) {
            stateText = GarageTexts.tr("flymetothemcoo.gui.showroom.status.stored", "停放中");
            stateColor = MoonlightTheme.ACCENT_CYAN_SOFT;
        } else {
            stateText = GarageTexts.tr("flymetothemcoo.gui.showroom.status.locked", "未拥有");
            stateColor = MoonlightTheme.TELEMETRY_AMBER;
        }
        ctx.submitCircle(x + 12f, y + 137f, 2.2f, stateColor, 0, 0f);
        text(ctx, stateText, x + 18f, y + 133f, TypeRole.CAPTION, stateColor);
    }

    private String ellipsize(String value, float maxWidth) {
        if (value == null || value.isEmpty() || maxWidth <= 0f) {
            return "";
        }
        String display = value;
        while (display.length() > 1 && textWidth(display, TypeRole.BODY) > maxWidth) {
            display = display.substring(0, display.length() - 1);
        }
        return display;
    }
}
