package dev.flymetothemcoo.adapter262.client.gui;

import dev.hiore.components.ComponentContext;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.theme.TypeRole;

/**
 * Smooth 240-degree anti-aliased horseshoe telemetry gauge used by Maintenance and Showroom views.
 *
 * <p>Uses HiOre's SDF {@code submitArc} with zero clipping calls and zero per-frame allocations.
 * Color thresholds communicate low-value danger directly for hull integrity and remaining fuel.</p>
 */
final class MoonlightArcGauge extends GarageWidget {
    enum Kind {
        HULL,
        FUEL
    }

    private static final float START_DEG = 150f;
    private static final float SWEEP_DEG = 240f;
    private static final float LERP_SPEED = 10f;

    private final Kind kind;
    private String label;
    private float targetRatio;
    private float displayRatio;
    private boolean initialized;
    private String percentage = "0%";
    private String readout = "0 / 0";

    MoonlightArcGauge(ComponentContext context, Kind kind, String label) {
        super(context);
        this.kind = kind;
        this.label = label == null ? "" : label;
    }

    void setData(float current, float max, String label) {
        this.label = label == null ? "" : label;
        float clampedMax = Math.max(0f, max);
        float clampedCur = Math.max(0f, current);
        float next = clampedMax <= 1e-4f ? 0f : Math.max(0f, Math.min(1f, clampedCur / clampedMax));
        this.targetRatio = next;
        this.percentage = Math.round(next * 100f) + "%";
        if (!initialized || context.theme().reducedMotion()) {
            this.displayRatio = next;
            this.initialized = true;
        }
        this.readout = Math.round(clampedCur) + " / " + Math.round(clampedMax);
    }

    float ratio() {
        return targetRatio;
    }

    @Override
    public boolean contains(float x, float y) {
        return false;
    }

    @Override
    public void update(float deltaSeconds) {
        if (!initialized || context.theme().reducedMotion() || deltaSeconds <= 0f) {
            displayRatio = targetRatio;
            initialized = true;
        } else {
            float alpha = 1f - (float) Math.exp(-LERP_SPEED * Math.min(deltaSeconds, 0.25f));
            displayRatio += (targetRatio - displayRatio) * alpha;
            if (Math.abs(targetRatio - displayRatio) < 0.002f) {
                displayRatio = targetRatio;
            }
        }
        super.update(deltaSeconds);
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        float w = bounds().width();
        float h = bounds().height();
        if (w <= 4f || h <= 4f) {
            return;
        }
        float cx = bounds().x() + w * 0.5f;
        float cy = bounds().y() + Math.min(h * 0.44f, w * 0.48f);
        float radius = Math.max(10f, Math.min(w, h) * 0.34f);
        float stroke = Math.max(4f, Math.min(6f, radius * 0.21f));
        int accent = accentColor(targetRatio);

        ctx.submitArc(cx, cy, radius, START_DEG, SWEEP_DEG, 0x2ABBCFE5, stroke, true);
        if (displayRatio > 0.005f) {
            ctx.submitArc(cx, cy, radius, START_DEG, SWEEP_DEG * displayRatio,
                    (accent & 0x00FFFFFF) | 0x2A000000, stroke + 3.2f, true);
            ctx.submitArc(cx, cy, radius, START_DEG, SWEEP_DEG * displayRatio,
                    accent, stroke, true);
        }

        textCentered(ctx, percentage, cx, cy - 6f, TypeRole.BODY, MoonlightTheme.TEXT_PRIMARY);
        textCentered(ctx, readout, cx, cy + radius * 0.62f, TypeRole.CAPTION,
                MoonlightTheme.TEXT_SECONDARY);
        if (!label.isEmpty()) {
            textCentered(ctx, label, cx, bounds().bottom() - 13f, TypeRole.LABEL,
                    MoonlightTheme.TEXT_SECONDARY);
        }
    }

    private int accentColor(float ratio) {
        if (kind == Kind.HULL) {
            if (ratio >= 0.60f) {
                return MoonlightTheme.TELEMETRY_GREEN;
            }
            if (ratio >= 0.25f) {
                return MoonlightTheme.TELEMETRY_AMBER;
            }
            return MoonlightTheme.TELEMETRY_RED;
        }
        if (ratio >= 0.35f) {
            return MoonlightTheme.TELEMETRY_AMBER;
        }
        if (ratio >= 0.15f) {
            return MoonlightTheme.TELEMETRY_ORANGE;
        }
        return MoonlightTheme.TELEMETRY_RED;
    }
}
