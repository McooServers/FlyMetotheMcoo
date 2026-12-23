package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.core.appearance.AmbientLightMode;
import dev.flymetothemcoo.core.appearance.AppearanceColorMath;
import dev.flymetothemcoo.core.appearance.VehicleAppearance;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.TypeRole;
import java.util.Locale;

/**
 * Right-hand real-time 2D vector preview panel for the standalone appearance workshop.
 *
 * <p>Renders an animated top-down silhouette (ground vehicle or aircraft) over a subtle workshop
 * grid, driven at 60 FPS by {@link AppearanceColorMath}: custom primary headlight / landing cones,
 * accent tail / strobe lamps, chassis / belly ambient glow (static, breathing, rainbow or smooth
 * dual-cycle), and colored AIR performance smoke ribbons — plus four compact color readout cards
 * underneath. Pure HiOre 2D drawing: zero raw OpenGL, zero PIP FBO alpha artifacts.</p>
 */
final class AppearancePreviewPanel extends GarageWidget {
    static final float WIDTH = 304f;
    static final float HEIGHT = 312f;

    private static final long START_NANOS = System.nanoTime();

    private static final int STAGE_BG = 0xFF1A1C21;
    private static final int STAGE_BORDER = 0xFF3A3E47;
    private static final int STAGE_GRID = 0xFF22252C;
    private static final int CARD_BG = 0xFF26282C;
    private static final int CARD_BORDER = 0xFF3C4047;
    private static final int BADGE_BG = 0xFF2B2F37;
    private static final int BADGE_BORDER = 0xFF454A56;

    private static final int BODY_FILL = 0xFF303540;
    private static final int BODY_STROKE = 0xFF565D6D;
    private static final int GLASS_FILL = 0xFF1D2430;
    private static final int WHEEL_FILL = 0xFF17191E;
    private static final int FACTORY_GROUND_HEADLIGHT = 0xFFF2D6;
    private static final int FACTORY_GROUND_TAILLIGHT = 0xD81C24;
    private static final int FACTORY_AIR_LANDING = 0xFFF6E4;
    private static final int FACTORY_AIR_STROBE = 0xFFFFFF;
    private static final int NAV_PORT_RED = 0xFFFF2B2B;
    private static final int NAV_STARBOARD_GREEN = 0xFF22E55B;

    private static final float STAGE_TOP = 24f;
    private static final float STAGE_HEIGHT = 198f;
    private static final float SUMMARY_TOP = 228f;
    private static final float CARD_W = 148f;
    private static final float CARD_H = 38f;
    private static final float CARD_GAP_X = 8f;
    private static final float CARD_GAP_Y = 8f;

    private boolean air;
    private VehicleAppearance appearance = VehicleAppearance.DEFAULT;

    AppearancePreviewPanel(ComponentContext context) {
        super(context);
        style().position(LayoutStyle.Position.ABSOLUTE)
                .left(0f).top(0f).width(WIDTH).height(HEIGHT);
    }

    void setState(boolean air, VehicleAppearance appearance) {
        this.air = air;
        this.appearance = appearance == null ? VehicleAppearance.DEFAULT : appearance;
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        float x = bounds().x();
        float y = bounds().y();
        double timeSeconds = (System.nanoTime() - START_NANOS) / 1_000_000_000.0;

        renderHeader(ctx, x, y);
        renderStage(ctx, x, y + STAGE_TOP, WIDTH, STAGE_HEIGHT, timeSeconds);
        renderSummaryCards(ctx, x, y + SUMMARY_TOP, timeSeconds);
    }

    private void renderHeader(IRenderContext ctx, float x, float y) {
        text(ctx, GarageTexts.tr("flymetothemcoo.gui.appearance.preview_title", "实时预览"),
                x + 2f, y + 4f, TypeRole.BODY, TEXT_PRIMARY);

        String badge = buildStatusBadge();
        float badgeW = Math.min(188f, textWidth(badge, TypeRole.CAPTION) + 14f);
        float badgeX = x + WIDTH - badgeW;
        rect(ctx, badgeX, y + 2f, badgeW, 17f, BADGE_BG);
        outline(ctx, badgeX, y + 2f, badgeW, 17f, 1f, BADGE_BORDER);
        textCentered(ctx, badge, badgeX + badgeW * 0.5f, y + 5f, TypeRole.CAPTION, TEXT_SECONDARY);
    }

    private String buildStatusBadge() {
        String typeTag = air
                ? GarageTexts.tr("flymetothemcoo.gui.appearance.badge_air", "航空")
                : GarageTexts.tr("flymetothemcoo.gui.appearance.badge_ground", "地面");
        if (appearance.ambientEnabled() && appearance.ambientMode() != AmbientLightMode.OFF) {
            String mode = modeShortLabel(appearance.ambientMode());
            if (appearance.ambientMode() == AmbientLightMode.STATIC) {
                return typeTag + " · " + mode;
            }
            return String.format(Locale.ROOT, "%s · %s %.1fs",
                    typeTag, mode, appearance.ambientCycleSeconds());
        }
        if (air && appearance.smokeEnabled()) {
            return typeTag + " · " + GarageTexts.tr("flymetothemcoo.gui.appearance.smoke_on", "拉烟开");
        }
        return typeTag + " · " + GarageTexts.tr("flymetothemcoo.gui.appearance.preview_ready", "原厂基准");
    }

    private void renderStage(IRenderContext ctx, float x, float y, float w, float h,
                             double timeSeconds) {
        rect(ctx, x, y, w, h, STAGE_BG);
        // Subtle engineering grid
        for (float gx = x + 24f; gx < x + w - 4f; gx += 24f) {
            rect(ctx, gx, y + 1f, 1f, h - 2f, STAGE_GRID);
        }
        for (float gy = y + 22f; gy < y + h - 4f; gy += 22f) {
            rect(ctx, x + 1f, gy, w - 2f, 1f, STAGE_GRID);
        }

        if (air) {
            renderAirPreview(ctx, x, y, w, h, timeSeconds);
        } else {
            renderGroundPreview(ctx, x, y, w, h, timeSeconds);
        }

        // Crisp border & subtle orientation hint
        outline(ctx, x, y, w, h, 1f, STAGE_BORDER);
        String hint = air
                ? GarageTexts.tr("flymetothemcoo.gui.appearance.stage_hint_air",
                        "俯视示意 · 航行灯锁定原厂红绿")
                : GarageTexts.tr("flymetothemcoo.gui.appearance.stage_hint_ground",
                        "俯视示意 · 刹车/转向灯锁定原厂色");
        text(ctx, hint, x + 8f, y + h - 14f, TypeRole.CAPTION, TEXT_DISABLED);
    }

    private void renderGroundPreview(IRenderContext ctx, float x, float y, float w, float h,
                                     double timeSeconds) {
        float cx = x + w * 0.5f;
        float cy = y + h * 0.56f;
        float carW = 54f;
        float carL = 104f;
        float left = cx - carW * 0.5f;
        float top = cy - carL * 0.5f;

        // 1) Chassis ambient underglow halo
        if (appearance.ambientEnabled() && appearance.ambientMode() != AmbientLightMode.OFF) {
            int ambientRgb = AppearanceColorMath.resolveAmbientRgb(appearance, timeSeconds);
            float ambientAlpha = AppearanceColorMath.resolveAmbientAlpha(appearance, timeSeconds);
            renderSoftGlow(ctx, left - 2f, top - 2f, carW + 4f, carL + 4f,
                    ambientRgb, ambientAlpha, 5, 4.5f);
        }

        // 2) Dual headlight beam cones pointing upward (-Y = forward)
        int headlightRgb = appearance.primaryLightRgb() >= 0
                ? appearance.primaryLightRgb() : FACTORY_GROUND_HEADLIGHT;
        renderBeamCone(ctx, left + 10f, top + 2f, 52f, 6f, 24f, headlightRgb, 0.55f);
        renderBeamCone(ctx, left + carW - 10f, top + 2f, 52f, 6f, 24f, headlightRgb, 0.55f);

        // 3) Four wheels
        float wheelW = 7f;
        float wheelH = 19f;
        rect(ctx, left - 4f, top + 14f, wheelW, wheelH, WHEEL_FILL);
        rect(ctx, left + carW - 3f, top + 14f, wheelW, wheelH, WHEEL_FILL);
        rect(ctx, left - 4f, top + carL - 33f, wheelW, wheelH, WHEEL_FILL);
        rect(ctx, left + carW - 3f, top + carL - 33f, wheelW, wheelH, WHEEL_FILL);

        // 4) Car body silhouette
        rect(ctx, left + 3f, top, carW - 6f, carL, BODY_FILL);
        rect(ctx, left, top + 6f, carW, carL - 12f, BODY_FILL);
        outline(ctx, left, top + 6f, carW, carL - 12f, 1f, BODY_STROKE);
        rect(ctx, left + 3f, top, carW - 6f, 1f, BODY_STROKE);
        rect(ctx, left + 3f, top + carL - 1f, carW - 6f, 1f, BODY_STROKE);

        // Side mirrors
        rect(ctx, left - 5f, top + 30f, 5f, 4f, BODY_STROKE);
        rect(ctx, left + carW, top + 30f, 5f, 4f, BODY_STROKE);

        // Hood crease, windshield, cabin roof & rear window
        rect(ctx, left + 10f, top + 10f, 1f, 18f, 0xFF3E4553);
        rect(ctx, left + carW - 11f, top + 10f, 1f, 18f, 0xFF3E4553);
        rect(ctx, left + 8f, top + 29f, carW - 16f, 16f, GLASS_FILL);
        rect(ctx, left + 10f, top + 46f, carW - 20f, 25f, 0xFF2A2F3A);
        rect(ctx, left + 10f, top + 73f, carW - 20f, 12f, GLASS_FILL);

        // 5) Headlight emitters
        int hlCore = withAlpha(headlightRgb, 255);
        int hlGlow = withAlpha(headlightRgb, 120);
        rect(ctx, left + 5f, top - 1f, 11f, 5f, hlGlow);
        rect(ctx, left + 7f, top, 7f, 3f, hlCore);
        rect(ctx, left + carW - 16f, top - 1f, 11f, 5f, hlGlow);
        rect(ctx, left + carW - 14f, top, 7f, 3f, hlCore);

        // 6) Accent taillights at rear
        int tailRgb = appearance.accentLightRgb() >= 0
                ? appearance.accentLightRgb() : FACTORY_GROUND_TAILLIGHT;
        renderSoftGlow(ctx, left + 5f, top + carL - 3f, 12f, 3f, tailRgb, 0.75f, 2, 2.5f);
        renderSoftGlow(ctx, left + carW - 17f, top + carL - 3f, 12f, 3f, tailRgb, 0.75f, 2, 2.5f);
        rect(ctx, left + 6f, top + carL - 3f, 10f, 3f, withAlpha(tailRgb, 255));
        rect(ctx, left + carW - 16f, top + carL - 3f, 10f, 3f, withAlpha(tailRgb, 255));
    }

    private void renderAirPreview(IRenderContext ctx, float x, float y, float w, float h,
                                  double timeSeconds) {
        float cx = x + w * 0.5f;
        float cy = y + h * 0.45f;

        // 1) Belly ambient glow
        if (appearance.ambientEnabled() && appearance.ambientMode() != AmbientLightMode.OFF) {
            int ambientRgb = AppearanceColorMath.resolveAmbientRgb(appearance, timeSeconds);
            float ambientAlpha = AppearanceColorMath.resolveAmbientAlpha(appearance, timeSeconds);
            renderSoftGlow(ctx, cx - 22f, cy - 18f, 44f, 42f,
                    ambientRgb, ambientAlpha, 5, 5.5f);
        }

        // 2) Animated performance smoke ribbon behind tail (+Y = aft)
        if (appearance.smokeEnabled()) {
            renderSmokePreview(ctx, cx, cy + 40f, (y + h - 18f) - (cy + 40f),
                    appearance.smokeRgb(), timeSeconds);
        }

        // 3) Landing / taxi light cone forward (-Y = nose)
        int landingRgb = appearance.primaryLightRgb() >= 0
                ? appearance.primaryLightRgb() : FACTORY_AIR_LANDING;
        renderBeamCone(ctx, cx, cy - 44f, 36f, 5f, 26f, landingRgb, 0.55f);

        // 4) Swept-wing aircraft silhouette
        // Main wings
        for (int i = 0; i < 6; i++) {
            float wingW = 36f + i * 24f;
            float wingY = cy - 12f + i * 4f;
            rect(ctx, cx - wingW * 0.5f, wingY, wingW, 5f, BODY_FILL);
        }
        rect(ctx, cx - 78f, cy + 8f, 156f, 6f, BODY_FILL);
        rect(ctx, cx - 78f, cy + 8f, 156f, 1f, BODY_STROKE);
        rect(ctx, cx - 78f, cy + 13f, 156f, 1f, BODY_STROKE);

        // Horizontal tailplane
        rect(ctx, cx - 28f, cy + 31f, 56f, 6f, BODY_FILL);
        outline(ctx, cx - 28f, cy + 31f, 56f, 6f, 1f, BODY_STROKE);

        // Fuselage
        rect(ctx, cx - 8f, cy - 38f, 16f, 76f, BODY_FILL);
        rect(ctx, cx - 5f, cy - 44f, 10f, 8f, BODY_FILL);
        outline(ctx, cx - 8f, cy - 38f, 16f, 76f, 1f, BODY_STROKE);
        // Cockpit canopy
        rect(ctx, cx - 5f, cy - 28f, 10f, 18f, GLASS_FILL);
        outline(ctx, cx - 5f, cy - 28f, 10f, 18f, 1f, 0xFF475063);
        // Vertical fin spine
        rect(ctx, cx - 1f, cy + 20f, 2f, 20f, BODY_STROKE);

        // 5) Landing light emitter on nose
        rect(ctx, cx - 3f, cy - 45f, 6f, 3f, withAlpha(landingRgb, 255));

        // 6) Factory-locked red/green navigation wingtip lights
        rect(ctx, cx - 80f, cy + 9f, 3f, 3f, NAV_PORT_RED);
        rect(ctx, cx + 77f, cy + 9f, 3f, 3f, NAV_STARBOARD_GREEN);

        // 7) Accent strobe / beacon markers (wingtips + dorsal)
        int accentRgb = appearance.accentLightRgb() >= 0
                ? appearance.accentLightRgb() : FACTORY_AIR_STROBE;
        float pulse = 0.65f + 0.35f * (float) (0.5 - 0.5 * Math.cos(timeSeconds * Math.PI * 1.2));
        renderSoftGlow(ctx, cx - 77f, cy + 11f, 3f, 3f, accentRgb, pulse * 0.85f, 2, 2.5f);
        renderSoftGlow(ctx, cx + 74f, cy + 11f, 3f, 3f, accentRgb, pulse * 0.85f, 2, 2.5f);
        renderSoftGlow(ctx, cx - 2f, cy + 4f, 4f, 4f, accentRgb, pulse * 0.85f, 2, 2.5f);
        rect(ctx, cx - 2f, cy + 4f, 4f, 4f, withAlpha(accentRgb, 255));
    }

    private void renderSmokePreview(IRenderContext ctx, float originX, float originY, float length,
                                    int rgb, double timeSeconds) {
        if (length <= 4f) {
            return;
        }
        int steps = 16;
        float stepH = length / steps;
        for (int i = 0; i < steps; i++) {
            float t = i / (float) (steps - 1);
            float sway = (float) Math.sin(t * 5.2 - timeSeconds * 4.5) * (2.5f + t * 5.5f);
            float width = 8f + t * 24f;
            float alpha = (1f - t * 0.82f) * 0.72f;
            float sy = originY + i * stepH;
            // Soft outer wisp + denser core
            rect(ctx, originX + sway - width * 0.5f, sy, width, stepH + 1f,
                    withAlpha(rgb, Math.round(alpha * 110f)));
            rect(ctx, originX + sway - width * 0.28f, sy, width * 0.56f, stepH + 1f,
                    withAlpha(rgb, Math.round(alpha * 220f)));
        }
    }

    private void renderBeamCone(IRenderContext ctx, float originX, float originY, float length,
                                float startWidth, float endWidth, int rgb, float maxAlpha) {
        int slices = 14;
        float sliceH = length / slices;
        for (int i = 0; i < slices; i++) {
            float t = i / (float) slices;
            float width = startWidth + (endWidth - startWidth) * t;
            float fade = (1f - t) * (1f - t) * maxAlpha;
            int alpha = Math.round(255f * Math.max(0f, Math.min(1f, fade)));
            if (alpha <= 2) {
                continue;
            }
            float sy = originY - (i + 1) * sliceH;
            rect(ctx, originX - width * 0.5f, sy, width, sliceH + 0.5f, withAlpha(rgb, alpha));
        }
    }

    private void renderSoftGlow(IRenderContext ctx, float x, float y, float w, float h, int rgb,
                                float alpha, int layers, float step) {
        if (alpha <= 0.01f) {
            return;
        }
        for (int i = layers; i >= 1; i--) {
            float pad = i * step;
            float layerFade = alpha * (1f - (i - 1f) / layers) * 0.34f;
            int packedAlpha = Math.round(255f * Math.max(0f, Math.min(1f, layerFade)));
            if (packedAlpha > 2) {
                rect(ctx, x - pad, y - pad, w + pad * 2f, h + pad * 2f,
                        withAlpha(rgb, packedAlpha));
            }
        }
    }

    private void renderSummaryCards(IRenderContext ctx, float x, float y, double timeSeconds) {
        // Card 1: Primary light
        String primaryTitle = air
                ? GarageTexts.tr("flymetothemcoo.gui.appearance.slot_landing", "着陆与主灯")
                : GarageTexts.tr("flymetothemcoo.gui.appearance.slot_headlight", "前大灯");
        boolean primaryCustom = appearance.primaryLightRgb() >= 0;
        int primarySwatch = primaryCustom ? appearance.primaryLightRgb()
                : (air ? FACTORY_AIR_LANDING : FACTORY_GROUND_HEADLIGHT);
        summaryCard(ctx, x, y, primaryTitle,
                primaryCustom ? formatHex(appearance.primaryLightRgb())
                        : GarageTexts.tr("flymetothemcoo.gui.appearance.factory", "原厂色"),
                primarySwatch, primaryCustom);

        // Card 2: Accent light
        String accentTitle = air
                ? GarageTexts.tr("flymetothemcoo.gui.appearance.slot_strobe", "频闪防撞灯")
                : GarageTexts.tr("flymetothemcoo.gui.appearance.slot_taillight", "尾灯示宽");
        boolean accentCustom = appearance.accentLightRgb() >= 0;
        int accentSwatch = accentCustom ? appearance.accentLightRgb()
                : (air ? FACTORY_AIR_STROBE : FACTORY_GROUND_TAILLIGHT);
        summaryCard(ctx, x + CARD_W + CARD_GAP_X, y, accentTitle,
                accentCustom ? formatHex(appearance.accentLightRgb())
                        : GarageTexts.tr("flymetothemcoo.gui.appearance.factory", "原厂色"),
                accentSwatch, accentCustom);

        // Card 3: Ambient underglow
        float row2Y = y + CARD_H + CARD_GAP_Y;
        boolean ambientOn = appearance.ambientEnabled()
                && appearance.ambientMode() != AmbientLightMode.OFF;
        int ambientSwatch = ambientOn
                ? AppearanceColorMath.resolveAmbientRgb(appearance, timeSeconds)
                : 0x353942;
        String ambientValue = !ambientOn
                ? GarageTexts.tr("flymetothemcoo.gui.appearance.off", "已关闭")
                : appearance.ambientMode() == AmbientLightMode.STATIC
                ? modeShortLabel(appearance.ambientMode()) + " " + formatHex(ambientSwatch)
                : String.format(Locale.ROOT, "%s · %.1fs",
                modeShortLabel(appearance.ambientMode()), appearance.ambientCycleSeconds());
        summaryCard(ctx, x, row2Y,
                GarageTexts.tr("flymetothemcoo.gui.appearance.card_ambient", "氛围底灯 [U]"),
                ambientValue, ambientSwatch, ambientOn);

        // Card 4: Performance smoke
        boolean smokeOn = air && appearance.smokeEnabled();
        String smokeValue = !air
                ? GarageTexts.tr("flymetothemcoo.gui.appearance.air_only_short", "仅航空载具")
                : smokeOn
                ? GarageTexts.tr("flymetothemcoo.gui.appearance.on", "开启") + " "
                + formatHex(appearance.smokeRgb())
                : GarageTexts.tr("flymetothemcoo.gui.appearance.off", "已关闭");
        summaryCard(ctx, x + CARD_W + CARD_GAP_X, row2Y,
                GarageTexts.tr("flymetothemcoo.gui.appearance.card_smoke", "表演拉烟 [J]"),
                smokeValue, air ? appearance.smokeRgb() : 0x353942, smokeOn);
    }

    private void summaryCard(IRenderContext ctx, float x, float y, String title, String value,
                             int rgb, boolean active) {
        rect(ctx, x, y, CARD_W, CARD_H, CARD_BG);
        outline(ctx, x, y, CARD_W, CARD_H, 1f, CARD_BORDER);
        // Color swatch pill
        rect(ctx, x + 7f, y + 9f, 20f, 20f, withAlpha(rgb, 255));
        outline(ctx, x + 7f, y + 9f, 20f, 20f, 1f, active ? 0xFFB5BDCB : 0xFF474C56);
        text(ctx, title, x + 33f, y + 6f, TypeRole.CAPTION, MUTED);
        text(ctx, value, x + 33f, y + 20f, TypeRole.BODY, active ? TEXT_PRIMARY : TEXT_DISABLED);
    }

    static String modeShortLabel(AmbientLightMode mode) {
        if (mode == null) {
            return GarageTexts.tr("flymetothemcoo.gui.appearance.mode.off", "关闭");
        }
        return switch (mode) {
            case OFF -> GarageTexts.tr("flymetothemcoo.gui.appearance.mode.off", "关闭");
            case STATIC -> GarageTexts.tr("flymetothemcoo.gui.appearance.mode.static", "常亮");
            case BREATHE -> GarageTexts.tr("flymetothemcoo.gui.appearance.mode.breathe", "呼吸");
            case RAINBOW -> GarageTexts.tr("flymetothemcoo.gui.appearance.mode.rainbow", "彩虹");
            case DUAL_CYCLE -> GarageTexts.tr("flymetothemcoo.gui.appearance.mode.dual", "双色");
        };
    }

    static String formatHex(int rgb) {
        return String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF);
    }

    private static int withAlpha(int rgb, int alpha) {
        int a = Math.max(0, Math.min(255, alpha));
        return (a << 24) | (rgb & 0xFFFFFF);
    }
}
