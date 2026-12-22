package dev.flymetothemcoo.adapter262.server;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

/**
 * Builds the multi-line, colour-coded chat feedback for {@code /flymetothemcoo reload}.
 *
 * <p>Each status owns its own line so the result is readable on a 1600x900 HUD. A zero count is
 * rendered entirely grey (label and number) so it never competes with real findings; a positive
 * count uses the indicator colour for that category. The Chinese fallback is used by vanilla
 * clients and the server console, while modded English clients resolve the {@code en_us} keys.</p>
 */
public final class ReloadFeedbackFormatter {
    static final String TITLE_KEY = "flymetothemcoo.command.reload.title";
    static final String LOADED_KEY = "flymetothemcoo.command.reload.loaded";
    static final String ERRORS_KEY = "flymetothemcoo.command.reload.errors";
    static final String REMOVED_KEY = "flymetothemcoo.command.reload.removed";
    static final String PROXIES_REMOVED_KEY = "flymetothemcoo.command.reload.proxies_removed";
    static final String INSTANCES_REMOVED_KEY = "flymetothemcoo.command.reload.instances_removed";
    static final String TUNINGS_SANITIZED_KEY = "flymetothemcoo.command.reload.tunings_sanitized";
    static final String ERROR_ENTRY_KEY = "flymetothemcoo.command.reload.error_entry";
    static final String ERROR_MORE_KEY = "flymetothemcoo.command.reload.error_more";

    static final int MAX_ERROR_LINES = 5;

    private ReloadFeedbackFormatter() {
    }

    /**
     * Builds one component per line: a title line, six status lines, and (only when packs failed)
     * a compact error summary capped at {@link #MAX_ERROR_LINES} entries plus a remainder hint.
     */
    public static List<Component> format(int loaded, int errors, List<String> errorMessages,
                                         int removed, int proxiesRemoved, int instancesRemoved,
                                         int tuningsSanitized) {
        List<Component> lines = new ArrayList<>(MAX_ERROR_LINES + 7);
        lines.add(Component.translatableWithFallback(TITLE_KEY,
                "[FlyMe] 载具包与服务端配置重载完成").withStyle(ChatFormatting.AQUA));
        lines.add(status(LOADED_KEY, "  已加载载具包：%d", loaded, ChatFormatting.GREEN));
        lines.add(status(ERRORS_KEY, "  加载错误：%d", errors, ChatFormatting.RED));
        lines.add(status(REMOVED_KEY, "  已移除载具包：%d", removed, ChatFormatting.YELLOW));
        lines.add(status(PROXIES_REMOVED_KEY, "  已清理代理实体：%d", proxiesRemoved,
                ChatFormatting.GOLD));
        lines.add(status(INSTANCES_REMOVED_KEY, "  已清理载具实例：%d", instancesRemoved,
                ChatFormatting.GOLD));
        lines.add(status(TUNINGS_SANITIZED_KEY, "  已修正调校实例：%d", tuningsSanitized,
                ChatFormatting.AQUA));
        appendErrorSummary(lines, errorMessages);
        return List.copyOf(lines);
    }

    private static Component status(String key, String fallback, int value,
                                    ChatFormatting positive) {
        return Component.translatableWithFallback(key, fallback, value)
                .withStyle(statusColor(value, positive));
    }

    /** Grey wins for zero counts; a positive count takes the category colour. */
    static ChatFormatting statusColor(int value, ChatFormatting positive) {
        return value > 0 ? positive : ChatFormatting.GRAY;
    }

    private static void appendErrorSummary(List<Component> lines, List<String> errorMessages) {
        if (errorMessages == null || errorMessages.isEmpty()) {
            return;
        }
        int shown = Math.min(errorMessages.size(), MAX_ERROR_LINES);
        for (int index = 0; index < shown; index++) {
            lines.add(Component.translatableWithFallback(ERROR_ENTRY_KEY, "  - %s",
                    String.valueOf(errorMessages.get(index))).withStyle(ChatFormatting.RED));
        }
        int remaining = errorMessages.size() - shown;
        if (remaining > 0) {
            lines.add(Component.translatableWithFallback(ERROR_MORE_KEY,
                    "  还有 %d 条错误，详见服务端日志", remaining).withStyle(ChatFormatting.RED));
        }
    }
}