package dev.flymetothemcoo.adapter262.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Feedback banner must measure its text and never overflow its own border. */
class GarageFeedbackLayoutTest {

    private static final float LINE_HEIGHT = 9f;

    @Test
    void shortMessagesUseTheMinimumComfortableWidth() {
        GarageFeedbackLayout.Plan plan = GarageFeedbackLayout.plan(
                "已保存", 800f, LINE_HEIGHT, GarageFeedbackLayoutTest::fakeWidth);
        assertEquals(GarageFeedbackLayout.MIN_WIDTH, plan.width(), 1.0E-4f);
        assertEquals(GarageFeedbackLayout.MIN_HEIGHT, plan.height(), 1.0E-4f);
        assertEquals(List.of("已保存"), plan.lines());
    }

    @Test
    void longExportMessageWrapsInsideTheClampedWidth() {
        String text = "已导出 Ford Mustang 65 福特野马 65_2.txt 并复制分享码 ".repeat(4);
        GarageFeedbackLayout.Plan plan = GarageFeedbackLayout.plan(
                text, 800f, LINE_HEIGHT, GarageFeedbackLayoutTest::fakeWidth);
        assertTrue(plan.width() <= GarageFeedbackLayout.MAX_WIDTH + 1.0E-4f);
        assertTrue(plan.lines().size() > 1, "a long message must wrap instead of overflowing");
        for (String line : plan.lines()) {
            assertTrue(fakeWidth(line) <= plan.textWidth()
                            + 1.0E-4f,
                    "every displayed line must fit inside the border: " + line);
        }
    }

    @Test
    void extremelyLongMessageTruncatesAtThreeLinesWithEllipsis() {
        String text = "超长提示 ".repeat(200);
        GarageFeedbackLayout.Plan plan = GarageFeedbackLayout.plan(
                text, 800f, LINE_HEIGHT, GarageFeedbackLayoutTest::fakeWidth);
        assertEquals(GarageFeedbackLayout.MAX_LINES, plan.lines().size());
        String last = plan.lines().get(plan.lines().size() - 1);
        assertTrue(last.endsWith(GarageFeedbackLayout.ELLIPSIS),
                "truncated feedback must end with an ellipsis");
        assertTrue(fakeWidth(last) <= plan.textWidth()
                + 1.0E-4f);
    }

    @Test
    void narrowCanvasReducesTheMaximumWidth() {
        GarageFeedbackLayout.Plan plan = GarageFeedbackLayout.plan(
                "很长的提示文本".repeat(20), 400f, LINE_HEIGHT,
                GarageFeedbackLayoutTest::fakeWidth);
        assertTrue(plan.width() <= 400f - GarageFeedbackLayout.SCREEN_MARGIN + 1.0E-4f);
        assertTrue(plan.width() >= GarageFeedbackLayout.MIN_WIDTH);
    }

    @Test
    void theBadgeAndTextStayInsideBothRoundEndsAtAllLineCounts() {
        for (int rows = 1; rows <= 3; rows++) {
            var plan = GarageFeedbackLayout.plan("字".repeat(12 + 22 * (rows - 1)), 224f,
                    12f, GarageFeedbackLayoutTest::fakeWidth);
            assertEquals(rows, plan.lines().size());
            assertEquals(13f + (rows - 1) * 6, plan.radius());
            float start = plan.textCenter() - plan.textWidth() / 2;
            assertEquals(plan.radius() + GarageFeedbackLayout.BADGE_RADIUS
                    + GarageFeedbackLayout.TEXT_GAP, start, 0.001f);
            assertEquals(plan.width() - plan.radius(), start + plan.textWidth(), 0.001f);
            for (String line : plan.lines()) assertTrue(fakeWidth(line) <= plan.textWidth());
        }
    }

    private static double fakeWidth(String text) {
        return text.codePointCount(0, text.length()) * 6.0;
    }
}
