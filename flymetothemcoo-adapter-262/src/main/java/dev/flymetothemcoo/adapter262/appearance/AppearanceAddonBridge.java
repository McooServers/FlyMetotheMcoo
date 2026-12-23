package dev.flymetothemcoo.adapter262.appearance;

import dev.flymetothemcoo.api.AppearanceAddon;
import dev.flymetothemcoo.api.AppearanceContext;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Fault-isolated evaluation gateway for third-party {@link AppearanceAddon}s (API 1.10 / 铁律十).
 *
 * <p>The garage evaluates this bridge exactly once when the appearance workshop opens or the
 * selected vehicle changes; the per-tick GUI path never touches third-party code. Every callback
 * is wrapped in {@code try-catch (Throwable)} so a broken add-on can only lose its own override
 * and the platform safely falls back to the native appearance editor.</p>
 */
public final class AppearanceAddonBridge {
    private static final Logger LOGGER = LoggerFactory.getLogger(
            FlyMeToTheMcoo.MOD_ID + "/appearance/addon");

    private AppearanceAddonBridge() {
    }

    /**
     * One evaluation outcome.
     *
     * @param addon             the add-on that claimed the editor, or {@code null} for native
     * @param context           the context passed to the add-on
     * @param disabledReasonKey optional localization key explaining why the add-on is unavailable
     */
    public record Evaluation(AppearanceAddon addon, AppearanceContext context,
                             String disabledReasonKey) {
        public Evaluation {
            disabledReasonKey = disabledReasonKey == null || disabledReasonKey.isBlank()
                    ? null : disabledReasonKey;
        }

        /** A missing context always means the native editor. */
        public static Evaluation nativeEditor() {
            return new Evaluation(null, null, null);
        }

        /** {@return true when the caller should open the add-on editor} */
        public boolean externalEditor() {
            return addon != null && context != null && disabledReasonKey == null;
        }

        /** {@return true when an add-on claimed the editor but declared itself unavailable} */
        public boolean disabled() {
            return addon != null && disabledReasonKey != null;
        }
    }

    /**
     * Evaluates the add-on snapshot in registration order using only cached inputs.
     *
     * @param addons  registration-order snapshot; {@code null} behaves like an empty list
     * @param context immutable context for the current vehicle, or {@code null} to stay native
     * @return the first add-on that claims the editor, otherwise {@link Evaluation#nativeEditor()}
     */
    public static Evaluation evaluate(List<AppearanceAddon> addons, AppearanceContext context) {
        if (context == null || addons == null || addons.isEmpty()) {
            return Evaluation.nativeEditor();
        }
        for (AppearanceAddon addon : addons) {
            if (addon == null) {
                continue;
            }
            try {
                if (!addon.overridesNativeEditor(context)) {
                    continue;
                }
                String reason = addon.disabledReasonKey(context);
                return new Evaluation(addon, context, reason);
            } catch (Throwable failure) {
                LOGGER.warn("event=appearance.addon_evaluate_failed addon={} "
                                + "action=fallback_native error={}",
                        addon.getClass().getName(), failure.toString());
            }
        }
        return Evaluation.nativeEditor();
    }

    /**
     * Opens an add-on editor with full fault isolation.
     *
     * @param evaluation a previous {@link #evaluate} outcome
     * @return {@code true} when the add-on opened; {@code false} means the caller must fall back
     *         to the native editor
     */
    public static boolean open(Evaluation evaluation) {
        if (evaluation == null || !evaluation.externalEditor()) {
            return false;
        }
        try {
            evaluation.addon().openEditor(evaluation.context());
            return true;
        } catch (Throwable failure) {
            LOGGER.warn("event=appearance.addon_open_failed addon={} action=fallback_native "
                            + "error={}", evaluation.addon().getClass().getName(),
                    failure.toString());
            return false;
        }
    }
}
