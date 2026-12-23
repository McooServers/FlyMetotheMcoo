package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.gui.preview.GarageGameObjectRenderer;
import dev.flymetothemcoo.core.appearance.AmbientLightMode;
import dev.flymetothemcoo.core.appearance.AppearanceColorMath;
import dev.flymetothemcoo.core.appearance.VehicleAppearance;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.TypeRole;
import java.util.Locale;

/**
 * Right-hand real-time 2D preview panel for the standalone appearance workshop.
 *
 * <p>Uses 4×SSAA pre-baked vector-grade blueprint silhouettes and smooth alpha-mask textures tinted
 * live at 60 FPS via HiOre's {@code submitTexture} — straight-edged headlight/landing beam cones,
 * continuous rounded chassis/belly underglow halos, smooth swept-wing aircraft geometry, and
 * billowing multi-puff smoke trails with zero stepped rectangle artifacts and zero raw OpenGL.</p>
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

    private static final int FACTORY_GROUND_HEADLIGHT = 0xFFF2D6;
    private static final int FACTORY_GROUND_TAILLIGHT = 0xD81C24;
    private static final int FACTORY_AIR_LANDING = 0xFFF6E4;
    private static final int FACTORY_AIR_STROBE = 0xFFFFFF;
    private static final int NAV_PORT_RED = 0xFF2B2B;
    private static final int NAV_STARBOARD_GREEN = 0x22E55B;

    private static final float STAGE_TOP = 24f;
    private static final float STAGE_HEIGHT = 198f;
    private static final float SUMMARY_TOP = 228f;
    private static final float CARD_W = 148f;
    private static final float CARD_H = 38f;
    private static final float CARD_GAP_X = 8f;
    private static final float CARD_GAP_Y = 8f;

    private final GarageGameObjectRenderer nativeScissors;
    private boolean air;
    private VehicleAppearance appearance = VehicleAppearance.DEFAULT;

    AppearancePreviewPanel(ComponentContext context) {
        super(context);
        this.nativeScissors = context.gameObjectRenderer()
                instanceof GarageGameObjectRenderer renderer ? renderer : null;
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
        for (float gx = x + 24f; gx < x + w - 4f; gx += 24f) {
            rect(ctx, gx, y + 1f, 1f, h - 2f, STAGE_GRID);
        }
        for (float gy = y + 22f; gy < y + h - 4f; gy += 22f) {
            rect(ctx, x + 1f, gy, w - 2f, 1f, STAGE_GRID);
        }

        // Never use HiOre's ctx.pushClip/popClip inside a modal: Fabric26RenderContext.popClip()
        // re-enables the parent rect via enableScissor instead of popping, leaving the stage clip
        // latched over the rest of the frame and clipping out buttons, text fields, and previews.
        boolean nativeClip = nativeScissors != null
                && nativeScissors.pushNativeScissor(rect(x + 1f, y + 1f, w - 2f, h - 2f));
        try {
            if (air) {
                renderAirPreview(ctx, x, y, w, h, timeSeconds);
            } else {
                renderGroundPreview(ctx, x, y, w, h, timeSeconds);
            }
        } finally {
            if (nativeClip) {
                nativeScissors.popNativeScissor();
            }
        }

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
        float carW = 68f;
        float carH = 114f;
        float carX = cx - carW * 0.5f;
        float carY = cy - carH * 0.5f;

        // 1) Continuous rounded-chassis ambient underglow halo
        if (appearance.ambientEnabled() && appearance.ambientMode() != AmbientLightMode.OFF) {
            int ambientRgb = AppearanceColorMath.resolveAmbientRgb(appearance, timeSeconds);
            float ambientAlpha = AppearanceColorMath.resolveAmbientAlpha(appearance, timeSeconds);
            int glowArgb = withAlpha(ambientRgb, Math.round(ambientAlpha * 220f));
            textured(ctx, GarageTexture.PREVIEW_GLOW_CAR,
                    cx - 58f, cy - 84f, 116f, 168f, glowArgb);
        }

        // 2) Smooth straight-edged dual headlight beam cones (-Y = forward)
        int headlightRgb = appearance.primaryLightRgb() >= 0
                ? appearance.primaryLightRgb() : FACTORY_GROUND_HEADLIGHT;
        float leftLampX = cx - 15f;
        float rightLampX = cx + 15f;
        float lampFrontY = carY + 7f;
        int beamArgb = withAlpha(headlightRgb, 195);
        textured(ctx, GarageTexture.PREVIEW_BEAM_CONE,
                leftLampX - 16f, lampFrontY - 54f, 32f, 55f, beamArgb);
        textured(ctx, GarageTexture.PREVIEW_BEAM_CONE,
                rightLampX - 16f, lampFrontY - 54f, 32f, 55f, beamArgb);

        // 3) 4xSSAA top-down sports coupe blueprint
        textured(ctx, GarageTexture.PREVIEW_CAR_TOP, carX, carY, carW, carH, WHITE);

        // 4) Crisp headlight lens emitters with soft bloom
        int hlHalo = withAlpha(headlightRgb, 125);
        int hlCore = withAlpha(headlightRgb, 255);
        textured(ctx, GarageTexture.PREVIEW_SMOKE_PUFF, leftLampX - 8f, lampFrontY - 6f,
                16f, 12f, hlHalo);
        textured(ctx, GarageTexture.PREVIEW_SMOKE_PUFF, rightLampX - 8f, lampFrontY - 6f,
                16f, 12f, hlHalo);
        rect(ctx, leftLampX - 4f, lampFrontY - 1.5f, 8f, 2.5f, hlCore);
        rect(ctx, rightLampX - 4f, lampFrontY - 1.5f, 8f, 2.5f, hlCore);

        // 5) Accent taillights at rear with soft radial bloom
        int tailRgb = appearance.accentLightRgb() >= 0
                ? appearance.accentLightRgb() : FACTORY_GROUND_TAILLIGHT;
        float tailY = carY + carH - 8f;
        int tailHalo = withAlpha(tailRgb, 155);
        int tailCore = withAlpha(tailRgb, 255);
        textured(ctx, GarageTexture.PREVIEW_SMOKE_PUFF, cx - 23f, tailY - 6f,
                20f, 14f, tailHalo);
        textured(ctx, GarageTexture.PREVIEW_SMOKE_PUFF, cx + 3f, tailY - 6f,
                20f, 14f, tailHalo);
        rect(ctx, cx - 18f, tailY, 10f, 2.5f, tailCore);
        rect(ctx, cx + 8f, tailY, 10f, 2.5f, tailCore);
    }

    private void renderAirPreview(IRenderContext ctx, float x, float y, float w, float h,
                                  double timeSeconds) {
        float cx = x + w * 0.5f;
        float cy = y + h * 0.45f;
        float airW = 186f;
        float airH = 124f;
        float airX = cx - airW * 0.5f;
        float airY = cy - airH * 0.5f;

        // 1) Smooth belly & swept wing-root ambient glow
        if (appearance.ambientEnabled() && appearance.ambientMode() != AmbientLightMode.OFF) {
            int ambientRgb = AppearanceColorMath.resolveAmbientRgb(appearance, timeSeconds);
            float ambientAlpha = AppearanceColorMath.resolveAmbientAlpha(appearance, timeSeconds);
            int glowArgb = withAlpha(ambientRgb, Math.round(ambientAlpha * 215f));
            textured(ctx, GarageTexture.PREVIEW_GLOW_AIR,
                    cx - 102f, cy - 72f, 204f, 148f, glowArgb);
        }

        // 2) Billowing volumetric smoke puffs drifting behind exhaust (+Y = aft)
        if (appearance.smokeEnabled()) {
            float tailOriginY = airY + airH - 10f;
            float availLength = (y + h - 16f) - tailOriginY;
            renderSmokePreview(ctx, cx, tailOriginY, availLength, appearance.smokeRgb(),
                    timeSeconds);
        }

        // 3) Smooth straight-edged nose landing / taxi light cone (-Y = forward)
        int landingRgb = appearance.primaryLightRgb() >= 0
                ? appearance.primaryLightRgb() : FACTORY_AIR_LANDING;
        float noseY = airY + 10f;
        textured(ctx, GarageTexture.PREVIEW_BEAM_CONE,
                cx - 18f, noseY - 46f, 36f, 47f, withAlpha(landingRgb, 200));

        // 4) 4xSSAA smooth swept-wing jet silhouette (zero staircase wings)
        textured(ctx, GarageTexture.PREVIEW_AIR_TOP, airX, airY, airW, airH, WHITE);

        // 5) Nose landing emitter bloom
        textured(ctx, GarageTexture.PREVIEW_SMOKE_PUFF, cx - 7f, noseY - 6f,
                14f, 12f, withAlpha(landingRgb, 145));
        rect(ctx, cx - 2.5f, noseY - 1.5f, 5f, 2.5f, withAlpha(landingRgb, 255));

        // 6) Factory-locked red/green wingtip navigation lights
        float wingtipY = airY + 71f;
        textured(ctx, GarageTexture.PREVIEW_SMOKE_PUFF, cx - 87f, wingtipY - 5f,
                11f, 11f, withAlpha(NAV_PORT_RED, 150));
        rect(ctx, cx - 83f, wingtipY - 1f, 3f, 3f, withAlpha(NAV_PORT_RED, 255));
        textured(ctx, GarageTexture.PREVIEW_SMOKE_PUFF, cx + 76f, wingtipY - 5f,
                11f, 11f, withAlpha(NAV_STARBOARD_GREEN, 150));
        rect(ctx, cx + 80f, wingtipY - 1f, 3f, 3f, withAlpha(NAV_STARBOARD_GREEN, 255));

        // 7) Accent strobe / beacon markers (wingtips + dorsal beacon)
        int accentRgb = appearance.accentLightRgb() >= 0
                ? appearance.accentLightRgb() : FACTORY_AIR_STROBE;
        float pulse = 0.65f + 0.35f * (float) (0.5 - 0.5 * Math.cos(timeSeconds * Math.PI * 1.2));
        int strobeHalo = withAlpha(accentRgb, Math.round(pulse * 185f));
        int strobeCore = withAlpha(accentRgb, 255);
        textured(ctx, GarageTexture.PREVIEW_SMOKE_PUFF, cx - 87f, wingtipY + 1f,
                12f, 12f, strobeHalo);
        textured(ctx, GarageTexture.PREVIEW_SMOKE_PUFF, cx + 75f, wingtipY + 1f,
                12f, 12f, strobeHalo);
        textured(ctx, GarageTexture.PREVIEW_SMOKE_PUFF, cx - 8f, airY + 54f,
                16f, 16f, strobeHalo);
        rect(ctx, cx - 1.5f, airY + 60.5f, 3f, 3f, strobeCore);
    }

    private void renderSmokePreview(IRenderContext ctx, float originX, float originY, float length,
                                    int rgb, double timeSeconds) {
        if (length <= 6f) {
            return;
        }
        int puffs = 22;
        for (int i = 0; i < puffs; i++) {
            float t = i / (float) (puffs - 1);
            // Organic billowing wave with subtle cross-wind eddy so puffs visibly expand and diffuse
            float primarySway = (float) Math.sin(t * 4.8 - timeSeconds * 3.8) * (1.8f + t * 8.5f);
            float eddy = (float) Math.cos(t * 9.3 - timeSeconds * 2.4 + i * 0.7) * (t * 2.4f);
            float size = 9f + (float) Math.pow(t, 0.78) * 26f;
            float fadeIn = Math.min(1f, 0.55f + t * 4.5f);
            float fadeOut = 1f - t * t * 0.88f;
            float alpha = fadeIn * fadeOut * 0.58f;
            int packedAlpha = Math.round(255f * Math.max(0f, Math.min(1f, alpha)));
            if (packedAlpha <= 3) {
                continue;
            }
            float px = originX + primarySway + eddy - size * 0.5f;
            float py = originY + t * length - size * 0.35f;
            textured(ctx, GarageTexture.PREVIEW_SMOKE_PUFF, px, py, size, size,
                    withAlpha(rgb, packedAlpha));
        }
    }

    private void textured(IRenderContext ctx, String textureId, float x, float y, float w, float h,
                          int argb) {
        if (w <= 0f || h <= 0f) {
            return;
        }
        ctx.submitTexture(textureId, rect(x, y, w, h), argb);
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
