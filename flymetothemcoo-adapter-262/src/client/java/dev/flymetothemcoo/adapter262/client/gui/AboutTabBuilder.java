package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.client.gui.preview.GarageGameObjectRenderer;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.OreBox;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.TypeRole;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

/** About tab: centred 343-wide notice with licence, acknowledgements and author credits. */
final class AboutTabBuilder {
    private static final float PANEL_WIDTH = 343f;
    private static final float PANEL_HEIGHT = 296f;
    private static final float LOGO_SIZE = 52f;
    private static final float LOGO_GAP = 8f;
    static final float TITLE_SCALE = 1.9f;
    static final float TITLE_BLOCK_HEIGHT = 25f;

    private final OreBox page;

    AboutTabBuilder(ComponentContext context) {
        page = new OreBox(context);
        page.style().position(LayoutStyle.Position.ABSOLUTE)
                .left(0f).top(41f).width(800f).height(409f);
        AboutPanel panel = new AboutPanel(context);
        panel.style().position(LayoutStyle.Position.ABSOLUTE)
                .left(229f).top(46f).width(PANEL_WIDTH).height(PANEL_HEIGHT);
        page.addChild(panel);
    }

    OreBox page() {
        return page;
    }

    private static final class AboutPanel extends GarageWidget {
        private AboutPanel(ComponentContext context) {
            super(context);
        }

        @Override
        public boolean contains(float x, float y) {
            return false;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            List<String> intro = wrap(paragraph("flymetothemcoo.gui.about.intro",
                    "Fly Me to the Mcoo 是一个服务端权威、载具包驱动的通用载具平台。\n"
                            + "驾驶、HUD 与世界渲染在未安装 HiOre 时依然可用。\n"
                            + "所有界面交互均由服务端裁决。"));
            List<String> license = wrap(paragraph("flymetothemcoo.gui.about.license",
                    "本项目以 GPL-3.0-only 许可发布。\n发布的二进制必须附带对应源码与声明。"));
            List<String> credits = wrap(paragraph("flymetothemcoo.gui.about.credits",
                    "感谢 ImmersiveAircraft 提供成熟的飞行物理、动画与相机实现。\n"
                            + "感谢 HiOre 提供跨 Mod 的 GUI 框架与 3D 预览接口。\n"
                            + "感谢 Mcoo 社区的测试与反馈。"));
            List<String> authors = wrap(paragraph("flymetothemcoo.gui.about.authors",
                    "作者：DoubleSpirit121 & McooServers\nCopyright © McooServers"));

            float lineHeight = TypeRole.BODY.lineHeight();
            float total = LOGO_SIZE + LOGO_GAP + TITLE_BLOCK_HEIGHT + 11f + 8f
                    + intro.size() * lineHeight + 8f
                    + license.size() * lineHeight + 8f + credits.size() * lineHeight + 8f
                    + authors.size() * lineHeight;
            float centerX = bounds().x() + PANEL_WIDTH * 0.5f;
            float y = bounds().y() + Math.max(0f, (PANEL_HEIGHT - total) * 0.5f);

            GarageBrandLogo.draw(ctx, centerX - LOGO_SIZE * 0.5f, y, LOGO_SIZE);
            y += LOGO_SIZE + LOGO_GAP;

            boolean drewMinecraftTen = context.gameObjectRenderer()
                    instanceof GarageGameObjectRenderer renderer
                    && renderer.submitDisplayTitleCentered("FLY ME TO THE MCOO!", centerX, y,
                            TITLE_SCALE, TEXT_PRIMARY);
            if (!drewMinecraftTen) {
                titleCentered(ctx, "FLY ME TO THE MCOO!", centerX, y, TEXT_PRIMARY);
            }
            y += TITLE_BLOCK_HEIGHT;
            String version = FabricLoader.getInstance().getModContainer(FlyMeToTheMcoo.MOD_ID)
                    .map(container -> "v" + container.getMetadata().getVersion().getFriendlyString())
                    .orElse("");
            if (!version.isEmpty()) {
                textCentered(ctx, version, centerX, y, TypeRole.CAPTION, 0xFFA8ACB2);
            }
            y += 11f + 8f;
            y = drawLines(ctx, intro, centerX, y, lineHeight);
            y += 8f;
            y = drawLines(ctx, license, centerX, y, lineHeight);
            y += 8f;
            y = drawLines(ctx, credits, centerX, y, lineHeight);
            y += 8f;
            drawLines(ctx, authors, centerX, y, lineHeight);
        }

        private float drawLines(IRenderContext ctx, List<String> lines, float centerX, float top,
                                float lineHeight) {
            float y = top;
            for (String line : lines) {
                textCentered(ctx, line, centerX, y, TypeRole.BODY, TEXT_SECONDARY);
                y += lineHeight;
            }
            return y;
        }

        private String paragraph(String key, String fallback) {
            return GarageTexts.tr(key, fallback);
        }

        /** Word-wrap for Latin text and character-wrap for CJK, measured at the 343px panel width. */
        private List<String> wrap(String text) {
            List<String> result = new ArrayList<>();
            if (text == null || text.isEmpty()) {
                return result;
            }
            for (String paragraph : text.split("\\n", -1)) {
                if (paragraph.isEmpty()) {
                    result.add("");
                    continue;
                }
                if (paragraph.indexOf(' ') < 0) {
                    wrapCharacters(paragraph, result);
                } else {
                    wrapWords(paragraph, result);
                }
            }
            return result;
        }

        private void wrapCharacters(String paragraph, List<String> result) {
            StringBuilder line = new StringBuilder();
            for (int i = 0; i < paragraph.length(); ) {
                int codePoint = paragraph.codePointAt(i);
                String glyph = new String(Character.toChars(codePoint));
                String candidate = line + glyph;
                if (!line.isEmpty() && textWidth(candidate, TypeRole.BODY) > PANEL_WIDTH) {
                    result.add(line.toString());
                    line.setLength(0);
                }
                line.append(glyph);
                i += Character.charCount(codePoint);
            }
            if (!line.isEmpty()) {
                result.add(line.toString());
            }
        }

        private void wrapWords(String paragraph, List<String> result) {
            StringBuilder line = new StringBuilder();
            for (String word : paragraph.split(" ")) {
                String candidate = line.isEmpty() ? word : line + " " + word;
                if (!line.isEmpty() && textWidth(candidate, TypeRole.BODY) > PANEL_WIDTH) {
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