package dev.flymetothemcoo.adapter262.client.gui;

import dev.hiore.components.ComponentContext;
import dev.hiore.components.IconKey;
import dev.hiore.components.IconRegistry;
import dev.hiore.components.LiteralText;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.TextMetrics;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.TypeRole;
import java.util.List;

/** Passive HiOre notification shared by screen feedback and the two vehicle warnings. */
final class GarageNotice extends GarageWidget {
    private static final IconKey DONE = symbol("done", "M5 12l5 5L19 7");
    private static final IconKey ALERT = symbol("alert", "M12 5v9m0 4v.1");
    private static final IconKey FUEL = symbol("fuel", "M5 20V4h9v16M3 20h13M5 10h9m0 2h2a2 2 0 0 1 2 2v2a1.5 1.5 0 0 0 3 0V9l-3-3");
    private static final TypeRole ROLE = TypeRole.BODY;
    private List<LiteralText> lines = List.of();
    private ColorRole accent;
    private IconKey symbol;
    private static final int ICON_SIZE = 12;
    private GarageFeedbackLayout.Plan plan;
    private String pendingMessage;
    private float availableWidth;
    private float age;

    GarageNotice(ComponentContext context) {
        super(context);
    }

    private static IconKey symbol(String name, String path) {
        IconKey key = IconKey.of("flymetothemcoo:svg/notice_" + name);
        IconRegistry.registerSvg(key, """
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.3"
                     stroke-linecap="round" stroke-linejoin="round"><path d="%s"/></svg>
                """.formatted(path));
        return key;
    }

    void show(String message, ColorRole color, float maxWidth) {
        accent = color;
        symbol = color == ColorRole.ACCENT_HOVER ? DONE : color == ColorRole.TOAST_WARNING_ACCENT ? FUEL : ALERT;
        pendingMessage = message;
        availableWidth = maxWidth;
        age = 0f;
    }

    // Feedback can arrive between frames. Measure it under the host's local font on first draw.
    private void layoutNotice() {
        if (pendingMessage == null) return;
        plan = GarageFeedbackLayout.plan(pendingMessage, availableWidth, ROLE.lineHeight(), s -> textWidth(s, ROLE));
        lines = plan.lines().stream().map(LiteralText::new).toList();
        pendingMessage = null;
    }

    @Override
    public void update(float dt) {
        age += dt;
    }

    @Override
    public boolean contains(float x, float y) {
        return false;
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        layoutNotice();
        if (plan == null) return;
        float opacity = context.theme().reducedMotion() ? 1f
                : Math.clamp(Math.min(age / 0.14f, (4f - age) / 0.2f), 0f, 1f);
        draw(ctx, VehicleGarageScreen.SCENE_WIDTH / 2f, 416f - plan.height() + 5f * (1f - opacity), opacity);
    }

    GarageFeedbackLayout.Plan measureNotice() {
        layoutNotice();
        return plan;
    }

    float draw(IRenderContext ctx, float cx, float y, float opacity) {
        layoutNotice();
        if (lines.isEmpty()) return 0;
        float w = plan.width(), h = plan.height();
        float x = cx - w * 0.5f;
        float badgeX = x + plan.radius(), badgeY = y + plan.radius();
        ctx.pushOpacity(opacity);
        try {
            surface(ctx, x, y, w, h, GarageMaterials.NOTICE);
            ctx.submitCircle(badgeX, badgeY, GarageFeedbackLayout.BADGE_RADIUS, color(accent), 0, 0f);
            icon(ctx, symbol, badgeX - ICON_SIZE * 0.5f, badgeY - ICON_SIZE * 0.5f, ICON_SIZE,
                    ColorRole.TEXT_ON_LIGHT);
            float top = y + (h - lines.size() * ROLE.lineHeight()) * 0.5f;
            for (int i = 0; i < lines.size(); i++) {
                LiteralText text = lines.get(i);
                TextMetrics metrics = context.textMeasurer().measure(text, ROLE, 0f);
                text(ctx, text, x + plan.textCenter() - metrics.width() * 0.5f,
                        textCenterY(top + i * ROLE.lineHeight(), ROLE.lineHeight(), metrics), ROLE,
                        ColorRole.TEXT_PRIMARY);
            }
        } finally {
            ctx.popOpacity();
        }
        return h;
    }
}
