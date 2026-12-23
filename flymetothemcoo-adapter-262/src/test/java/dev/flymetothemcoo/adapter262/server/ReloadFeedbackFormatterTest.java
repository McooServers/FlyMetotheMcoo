package dev.flymetothemcoo.adapter262.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import org.junit.jupiter.api.Test;

/** Contract for the colour-coded multi-line {@code /flymetothemcoo reload} feedback. */
class ReloadFeedbackFormatterTest {
    private static final int BASE_LINES = 8;

    @Test
    void everyStatusOwnsItsOwnLineWithATitle() {
        List<Component> lines = ReloadFeedbackFormatter.format(
                0, 0, List.of(), 0, 0, 0, 0);

        assertEquals(BASE_LINES, lines.size(),
                "title plus six status lines, each sent as an independent chat line");
        assertColor(lines.get(0), ChatFormatting.AQUA);
    }

    @Test
    void zeroCountsRenderGreyAcrossTheWholeLine() {
        List<Component> lines = ReloadFeedbackFormatter.format(
                0, 0, List.of(), 0, 0, 0, 0);

        for (int index = 1; index < BASE_LINES; index++) {
            assertColor(lines.get(index), ChatFormatting.GRAY);
        }
    }

    @Test
    void positiveCountsUseTheirCategoryColours() {
        List<Component> lines = ReloadFeedbackFormatter.format(
                4, 1, List.of("bad-pack.zip"), 2, 3, 4, 5, List.of("pack warning"));

        assertEquals(BASE_LINES + 2, lines.size());
        assertColor(lines.get(1), ChatFormatting.GREEN);  // loaded
        assertColor(lines.get(2), ChatFormatting.RED);    // errors
        assertColor(lines.get(3), ChatFormatting.YELLOW); // removed
        assertColor(lines.get(4), ChatFormatting.GOLD);   // proxies removed
        assertColor(lines.get(5), ChatFormatting.GOLD);   // instances removed
        assertColor(lines.get(6), ChatFormatting.AQUA);   // tunings sanitized
        assertColor(lines.get(7), ChatFormatting.YELLOW); // warnings status
        assertColor(lines.get(8), ChatFormatting.RED);    // error entry
        assertColor(lines.get(9), ChatFormatting.YELLOW); // warning entry
    }

    @Test
    void mixedZeroAndPositiveCountsKeepZeroRowsGrey() {
        List<Component> lines = ReloadFeedbackFormatter.format(
                0, 0, List.of(), 0, 3, 0, 1);

        assertColor(lines.get(1), ChatFormatting.GRAY);
        assertColor(lines.get(2), ChatFormatting.GRAY);
        assertColor(lines.get(3), ChatFormatting.GRAY);
        assertColor(lines.get(4), ChatFormatting.GOLD);
        assertColor(lines.get(5), ChatFormatting.GRAY);
        assertColor(lines.get(6), ChatFormatting.AQUA);
    }

    @Test
    void errorSummaryShowsAtMostFiveEntriesAndOneRemainderLine() {
        List<String> errors = new ArrayList<>();
        for (int index = 0; index < 7; index++) {
            errors.add("pack-" + index + ".zip: broken");
        }

        List<Component> lines = ReloadFeedbackFormatter.format(
                0, errors.size(), errors, 0, 0, 0, 0);

        assertEquals(BASE_LINES + ReloadFeedbackFormatter.MAX_ERROR_LINES + 1, lines.size());
        for (int index = BASE_LINES; index < lines.size(); index++) {
            assertColor(lines.get(index), ChatFormatting.RED);
        }
    }

    @Test
    void zeroWarningsUseAGreyStatusLine() {
        List<Component> lines = ReloadFeedbackFormatter.format(
                0, 0, List.of(), 0, 0, 0, 0, List.of());
        assertEquals(BASE_LINES, lines.size());
        assertColor(lines.get(BASE_LINES - 1), ChatFormatting.GRAY);
    }

    @Test
    void warningSummaryIsYellowCappedAtFiveEntriesPlusRemainder() {
        List<String> warnings = new ArrayList<>();
        for (int index = 0; index < 7; index++) {
            warnings.add("pack-" + index + ".zip: capped");
        }
        List<Component> lines = ReloadFeedbackFormatter.format(
                0, 0, List.of(), 0, 0, 0, 0, warnings);
        assertEquals(BASE_LINES + ReloadFeedbackFormatter.MAX_WARNING_LINES + 1,
                lines.size());
        assertColor(lines.get(BASE_LINES - 1), ChatFormatting.YELLOW);
        for (int index = BASE_LINES; index < lines.size(); index++) {
            assertColor(lines.get(index), ChatFormatting.YELLOW);
        }
    }

    @Test
    void noErrorsMeansNoExtraSummaryLine() {
        assertEquals(BASE_LINES, ReloadFeedbackFormatter.format(
                0, 0, List.of(), 0, 0, 0, 0).size());
        assertEquals(BASE_LINES, ReloadFeedbackFormatter.format(
                0, 3, List.of(), 0, 0, 0, 0).size(),
                "an empty error list cannot invent detail lines");
    }

    private static void assertColor(Component component, ChatFormatting expected) {
        TextColor color = component.getStyle().getColor();
        assertNotNull(color, "every feedback line must carry an explicit colour");
        assertEquals(TextColor.fromLegacyFormat(expected), color);
    }
}