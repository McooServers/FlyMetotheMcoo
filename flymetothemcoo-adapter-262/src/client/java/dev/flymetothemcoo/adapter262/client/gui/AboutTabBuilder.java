package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.gui.vue.AboutPageAotScene;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreWidget;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.geom.Insets;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.TypeRole;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Moonlight About tab powered by HiOre 2.0 Vue 3 AOT ({@code AboutPage.vue}).
 *
 * <p>Centers the Moonlight SVG emblem, Minecraft Ten display title and version pill above dual
 * frosted-glass cards containing platform highlights, GPL-3.0 licence terms and credits.</p>
 */
final class AboutTabBuilder {
    static final float PAGE_WIDTH = 880f;
    static final float PAGE_HEIGHT = 435f;
    private static final float LOGO_SIZE = 52f;
    private static final float LOGO_GAP = 8f;
    private static final float HERO_WIDTH = 420f;
    private static final float HERO_HEIGHT = 108f;
    private static final float CARD_TEXT_WIDTH = 316f;
    static final float TITLE_SCALE = 1.9f;
    static final float TITLE_BLOCK_HEIGHT = 25f;

    private final OreWidget page;
    private final AboutPageAotScene aotScene;
    private final VuePageBridge.Mounted mounted;

    AboutTabBuilder(ComponentContext context) {
        String intro = GarageTexts.tr("flymetothemcoo.gui.about.intro",
                "Fly Me to the Mcoo 是一个服务端权威、载具包驱动的通用载具平台。\n"
                        + "驾驶、HUD 与世界渲染在未安装 HiOre 时依然可用。\n"
                        + "所有界面交互均由服务端裁决。");
        String license = GarageTexts.tr("flymetothemcoo.gui.about.license",
                "本项目以 GPL-3.0-only 许可发布。\n发布的二进制必须附带对应源码与声明。");
        String credits = GarageTexts.tr("flymetothemcoo.gui.about.credits",
                "感谢 ImmersiveAircraft 提供成熟的飞行物理、动画与相机实现。\n"
                        + "感谢 HiOre 提供跨 Mod 的 GUI 框架与 3D 预览接口。\n"
                        + "感谢 Mcoo 社区的测试与反馈。");
        String authors = GarageTexts.tr("flymetothemcoo.gui.about.authors",
                "作者：DoubleSpirit121 & McooServers · Copyright © McooServers").replace('\n', ' ');

        AboutPageAotScene.AboutHost host = new AboutPageAotScene.AboutHost() {
            @Override
            public String introHeading() {
                return GarageTexts.tr("flymetothemcoo.gui.about.heading.platform", "平台特性");
            }

            @Override
            public String licenseHeading() {
                return GarageTexts.tr("flymetothemcoo.gui.about.heading.license", "开源许可");
            }

            @Override
            public String creditsHeading() {
                return GarageTexts.tr("flymetothemcoo.gui.about.heading.credits", "致谢");
            }

            @Override
            public String authorsLine() {
                return authors;
            }
        };

        this.aotScene = new AboutPageAotScene(host)
                .slot("brand-hero", BrandHero::new)
                .slot("intro-body", ctx -> new WrappedParagraph(ctx, intro, CARD_TEXT_WIDTH))
                .slot("license-body", ctx -> new WrappedParagraph(ctx, license, CARD_TEXT_WIDTH))
                .slot("credits-body", ctx -> new WrappedParagraph(ctx, credits, CARD_TEXT_WIDTH));
        this.mounted = VuePageBridge.mount(aotScene.scene(context.theme()), context, PAGE_WIDTH, PAGE_HEIGHT,
                new Insets(12f, GarageTopBar.MARGIN_X, 12f, GarageTopBar.MARGIN_X), 12f);
        this.mounted.root().style().position(LayoutStyle.Position.ABSOLUTE)
                .left(0f).top(52f).width(PAGE_WIDTH).height(PAGE_HEIGHT);
        this.aotScene.sync(mounted.tree());
        this.page = mounted.root();
    }

    OreWidget page() {
        return page;
    }

    private static final class BrandHero extends GarageWidget {
        private static final LiteralText TITLE = new LiteralText("FLY ME TO THE MCOO!");
        private final String version;

        private BrandHero(ComponentContext context) {
            super(context);
            style().width(HERO_WIDTH).height(HERO_HEIGHT);
            version = FabricLoader.getInstance() != null
                    ? FabricLoader.getInstance().getModContainer(FlyMeToTheMcoo.MOD_ID)
                            .map(c -> "v" + c.getMetadata().getVersion().getFriendlyString())
                            .orElse("")
                    : "";
        }

        @Override
        public boolean contains(float x, float y) {
            return false;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            float centerX = bounds().x() + bounds().width() * 0.5f;
            float y = bounds().y() + 2f;

            // Clean emblem without noisy radial aura.
            GarageBrandLogo.draw(ctx, centerX - LOGO_SIZE * 0.5f, y, LOGO_SIZE);
            y += LOGO_SIZE + LOGO_GAP;

            ctx.pushTransform(centerX, y, TITLE_SCALE);
            try {
                var metrics = context.textMeasurer().measure(TITLE, TypeRole.DISPLAY, 0);
                float top = (TITLE_BLOCK_HEIGHT / TITLE_SCALE - metrics.inkHeight()) * 0.5f - metrics.inkTop();
                ctx.submitTextArgb(TITLE, -metrics.width() * 0.5f, top, TypeRole.DISPLAY,
                        MoonlightTheme.TEXT_PRIMARY);
            } finally {
                ctx.popTransform();
            }
            y += TITLE_BLOCK_HEIGHT;

            if (!version.isEmpty()) {
                float pw = textWidth(version, TypeRole.CAPTION) + 16f;
                float px = centerX - pw * 0.5f;
                float ph = 15f;
                ctx.submitSdfRect(rect(px, y, pw, ph), 0x1EFFFFFF, 7.5f, 0f);
                ctx.submitSdfRect(rect(px, y, pw, ph), MoonlightTheme.BORDER_GLASS, 7.5f, 1f);
                textCentered(ctx, version, centerX, y + 3f, TypeRole.CAPTION,
                        MoonlightTheme.TEXT_SECONDARY);
            }
        }
    }

    private static final class WrappedParagraph extends GarageWidget {
        private final String raw;
        private final float targetWidth;
        private List<String> cachedLines = List.of();
        private float measuredWidth = -1f;
        private int measuredGen = -1;

        private WrappedParagraph(ComponentContext context, String raw, float targetWidth) {
            super(context);
            this.raw = raw == null ? "" : raw;
            this.targetWidth = targetWidth;
            List<String> lines = wrap(this.raw, targetWidth);
            this.cachedLines = lines;
            this.measuredWidth = targetWidth;
            this.measuredGen = context.textSource().generation();
            float height = Math.max(TypeRole.BODY.lineHeight(),
                    lines.size() * (TypeRole.BODY.lineHeight() + 2f));
            style().width(targetWidth).height(height).flexShrink(1f);
        }

        @Override
        public boolean contains(float x, float y) {
            return false;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            float w = Math.max(60f, bounds().width() > 1f ? bounds().width() : targetWidth);
            int gen = context.textSource().generation();
            if (Math.abs(w - measuredWidth) > 1f || gen != measuredGen) {
                cachedLines = wrap(raw, w);
                measuredWidth = w;
                measuredGen = gen;
            }
            float y = bounds().y();
            float step = TypeRole.BODY.lineHeight() + 2f;
            for (String line : cachedLines) {
                if (y + TypeRole.BODY.lineHeight() > bounds().bottom() + 2f) {
                    break;
                }
                text(ctx, line, bounds().x(), y, TypeRole.BODY, MoonlightTheme.TEXT_SECONDARY);
                y += step;
            }
        }

        private List<String> wrap(String value, float maxWidth) {
            List<String> result = new ArrayList<>();
            if (value == null || value.isEmpty()) {
                return result;
            }
            for (String paragraph : value.split("\\n", -1)) {
                if (paragraph.isEmpty()) {
                    result.add("");
                    continue;
                }
                if (paragraph.indexOf(' ') < 0) {
                    wrapCharacters(paragraph, maxWidth, result);
                } else {
                    wrapWords(paragraph, maxWidth, result);
                }
            }
            return result;
        }

        private void wrapCharacters(String paragraph, float maxWidth, List<String> result) {
            StringBuilder line = new StringBuilder();
            for (int i = 0; i < paragraph.length(); ) {
                int cp = paragraph.codePointAt(i);
                String glyph = new String(Character.toChars(cp));
                String candidate = line + glyph;
                if (!line.isEmpty() && textWidth(candidate, TypeRole.BODY) > maxWidth) {
                    result.add(line.toString());
                    line.setLength(0);
                }
                line.append(glyph);
                i += Character.charCount(cp);
            }
            if (!line.isEmpty()) {
                result.add(line.toString());
            }
        }

        private void wrapWords(String paragraph, float maxWidth, List<String> result) {
            StringBuilder line = new StringBuilder();
            for (String word : paragraph.split(" ")) {
                String candidate = line.isEmpty() ? word : line + " " + word;
                if (!line.isEmpty() && textWidth(candidate, TypeRole.BODY) > maxWidth) {
                    result.add(line.toString());
                    line.setLength(0);
                    line.append(word);
                } else {
                    line.setLength(0);
                    line.append(candidate);
                }
            }
            if (!line.isEmpty()) {
                result.add(line.toString());
            }
        }
    }
}
