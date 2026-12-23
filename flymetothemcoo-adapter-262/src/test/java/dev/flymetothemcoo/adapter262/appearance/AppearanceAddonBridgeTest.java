package dev.flymetothemcoo.adapter262.appearance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.api.AppearanceAddon;
import dev.flymetothemcoo.api.AppearanceContext;
import dev.flymetothemcoo.api.VehicleAppearance;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Fault-isolation contracts for the API 1.10 appearance add-on bridge. */
class AppearanceAddonBridgeTest {
    private static final AppearanceContext CONTEXT = new AppearanceContext("i", "p:car", "Car",
            false, VehicleAppearance.DEFAULT, List.of(), false, null);

    @Test
    void emptySnapshotOrNullContextStaysNative() {
        assertFalse(AppearanceAddonBridge.evaluate(List.of(), CONTEXT).externalEditor());
        assertFalse(AppearanceAddonBridge.evaluate(null, CONTEXT).externalEditor());
        assertFalse(AppearanceAddonBridge.evaluate(List.of(addon(true, null)), null)
                .externalEditor());
    }

    @Test
    void firstClaimingAddonWinsInRegistrationOrder() {
        List<String> opened = new ArrayList<>();
        AppearanceAddon first = addon(false, null);
        AppearanceAddon second = addon(true, null, opened);
        AppearanceAddon third = addon(true, null, opened);
        AppearanceAddonBridge.Evaluation evaluation =
                AppearanceAddonBridge.evaluate(List.of(first, second, third), CONTEXT);
        assertSame(second, evaluation.addon());
        assertTrue(evaluation.externalEditor());
        assertTrue(AppearanceAddonBridge.open(evaluation));
        assertEquals(List.of("second"), opened);
    }

    @Test
    void disabledReasonConsumesTheClickWithoutOpening() {
        AppearanceAddon addon = addon(true, " flymetothemcoo.reason ");
        AppearanceAddonBridge.Evaluation evaluation =
                AppearanceAddonBridge.evaluate(List.of(addon), CONTEXT);
        assertTrue(evaluation.disabled());
        assertFalse(evaluation.externalEditor());
        assertEquals(" flymetothemcoo.reason ", evaluation.disabledReasonKey());
        assertFalse(AppearanceAddonBridge.open(evaluation));
    }

    @Test
    void brokenCallbacksFallBackToNativeWithoutPropagating() {
        AppearanceAddon throwingEvaluate = new AppearanceAddon() {
            @Override
            public boolean overridesNativeEditor(AppearanceContext context) {
                throw new AssertionError("broken evaluate");
            }

            @Override
            public void openEditor(AppearanceContext context) {
            }
        };
        AppearanceAddon recorder = addon(true, null);
        AppearanceAddonBridge.Evaluation evaluation =
                AppearanceAddonBridge.evaluate(List.of(throwingEvaluate, recorder), CONTEXT);
        assertSame(recorder, evaluation.addon());

        AppearanceAddon throwingOpen = new AppearanceAddon() {
            @Override
            public boolean overridesNativeEditor(AppearanceContext context) {
                return true;
            }

            @Override
            public void openEditor(AppearanceContext context) {
                throw new LinkageError("broken open");
            }
        };
        AppearanceAddonBridge.Evaluation failed =
                AppearanceAddonBridge.evaluate(List.of(throwingOpen), CONTEXT);
        assertTrue(failed.externalEditor());
        assertFalse(AppearanceAddonBridge.open(failed));
        assertFalse(AppearanceAddonBridge.open(null));
    }

    private static AppearanceAddon addon(boolean claims, String reason) {
        return addon(claims, reason, new ArrayList<>());
    }

    private static AppearanceAddon addon(boolean claims, String reason, List<String> opened) {
        return new AppearanceAddon() {
            @Override
            public boolean overridesNativeEditor(AppearanceContext context) {
                return claims;
            }

            @Override
            public String disabledReasonKey(AppearanceContext context) {
                return reason;
            }

            @Override
            public void openEditor(AppearanceContext context) {
                opened.add(opened.isEmpty() ? "second" : "third");
            }
        };
    }
}
