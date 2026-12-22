package dev.flymetothemcoo.adapter262.client.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;

/**
 * Pure size/layout policy for the transient garage feedback banner.
 *
 * <p>The old banner had a fixed 240×22 box, so long export messages (vehicle name + file name +
 * share-code hint) drew outside the green border. The banner now measures its real text, clamps
 * to a sensible width, wraps up to three lines and truncates anything longer with an ellipsis.
 * Kept free of Minecraft/HiOre types so the pixel math is unit-testable without a client.</p>
 */
final class GarageFeedbackLayout {
    static final float MIN_WIDTH = 140f;
    static final float MAX_WIDTH = 620f;
    static final float SCREEN_MARGIN = 24f;
    static final float HORIZONTAL_PADDING = 24f;
    static final float VERTICAL_PADDING = 10f;
    static final float MIN_HEIGHT = 22f;
    static final int MAX_LINES = 3;
    static final String ELLIPSIS = "...";

    private GarageFeedbackLayout() {
    }

    /** Computed banner geometry; {@code lines} are the exact strings that may be drawn. */
    record Plan(float width, float height, List<String> lines) {
        Plan {
            lines = lines == null ? List.of() : List.copyOf(lines);
        }
    }

    /**
     * Plans one banner.
     *
     * @param text        full feedback text
     * @param screenWidth design-canvas width in logical pixels (800 for the garage)
     * @param lineHeight  font line height in logical pixels
     * @param measure     text width function in logical pixels
     * @return clamped width, dynamic height and wrapped/truncated display lines
     */
    static Plan plan(String text, float screenWidth, float lineHeight,
                     ToDoubleFunction<String> measure) {
        String normalized = text == null ? "" : text.strip();
        if (normalized.isEmpty()) {
            return new Plan(MIN_WIDTH, MIN_HEIGHT, List.of());
        }
        float maxWidth = clamp(Math.max(0f, screenWidth) - SCREEN_MARGIN, MIN_WIDTH, MAX_WIDTH);
        float maxTextWidth = Math.max(1f, maxWidth - HORIZONTAL_PADDING);
        List<String> lines = wrap(normalized, maxTextWidth, measure);
        float widest = 0f;
        for (String line : lines) {
            widest = Math.max(widest, measured(measure, line));
        }
        float width = clamp(widest + HORIZONTAL_PADDING, MIN_WIDTH, maxWidth);
        float height = Math.max(MIN_HEIGHT,
                VERTICAL_PADDING + Math.max(1, lines.size()) * lineHeight);
        return new Plan(width, height, lines);
    }

    private static List<String> wrap(String text, float maxTextWidth,
                                     ToDoubleFunction<String> measure) {
        List<String> lines = new ArrayList<>(MAX_LINES + 1);
        StringBuilder current = new StringBuilder();
        int index = 0;
        while (index < text.length()) {
            int codePoint = text.codePointAt(index);
            String next = new String(Character.toChars(codePoint));
            String candidate = current + next;
            if (current.length() == 0 || measured(measure, candidate) <= maxTextWidth) {
                current.append(next);
            } else {
                lines.add(current.toString());
                current.setLength(0);
                current.append(next);
            }
            index += Character.charCount(codePoint);
        }
        if (current.length() > 0) {
            lines.add(current.toString());
        }
        if (lines.size() > MAX_LINES) {
            lines = new ArrayList<>(lines.subList(0, MAX_LINES));
            int last = MAX_LINES - 1;
            lines.set(last, ellipsize(lines.get(last), maxTextWidth, measure));
        }
        return lines;
    }

    private static String ellipsize(String text, float maxTextWidth,
                                    ToDoubleFunction<String> measure) {
        if (measured(measure, text + ELLIPSIS) <= maxTextWidth) {
            return text + ELLIPSIS;
        }
        for (int length = text.length(); length > 0; length--) {
            String candidate = text.substring(0, length) + ELLIPSIS;
            if (measured(measure, candidate) <= maxTextWidth) {
                return candidate;
            }
        }
        return ELLIPSIS;
    }

    private static float measured(ToDoubleFunction<String> measure, String text) {
        double width = measure.applyAsDouble(text);
        return Double.isFinite(width) ? (float) Math.max(0.0, width) : 0f;
    }

    private static float clamp(float value, float min, float max) {
        if (!Float.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }
}
