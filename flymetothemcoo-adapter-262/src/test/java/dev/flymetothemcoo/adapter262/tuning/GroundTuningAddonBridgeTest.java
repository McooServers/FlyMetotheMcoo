package dev.flymetothemcoo.adapter262.tuning;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.api.Differential;
import dev.flymetothemcoo.api.GroundTuning;
import dev.flymetothemcoo.api.GroundTuningAddon;
import dev.flymetothemcoo.api.GroundTuningBounds;
import dev.flymetothemcoo.api.GroundTuningContext;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Fault-isolation contracts for the third-party tuning editor bridge. */
class GroundTuningAddonBridgeTest {
    private static final GroundTuningContext CONTEXT = new GroundTuningContext(
            "instance", "pack:car", "Car", GroundTuning.STOCK, GroundTuningBounds.FULL, "RWD",
            Differential.stock(0f, 0f, 0f), Differential.ZERO, "", null);

    @Test
    void emptyOrMissingSnapshotStaysOnTheNativeEditor() {
        assertFalse(GroundTuningAddonBridge.evaluate(List.of(), CONTEXT).externalEditor());
        assertFalse(GroundTuningAddonBridge.evaluate(null, CONTEXT).externalEditor());
        assertFalse(GroundTuningAddonBridge.evaluate(List.of(new Addon(true)), null).externalEditor());
        assertNull(GroundTuningAddonBridge.evaluate(List.of(new Addon(true)), null).addon());
    }

    @Test
    void firstClaimingAddonWinsInRegistrationOrder() {
        Addon first = new Addon(false);
        Addon second = new Addon(true);
        GroundTuningAddonBridge.Evaluation evaluation =
                GroundTuningAddonBridge.evaluate(List.of(first, second), CONTEXT);
        assertTrue(evaluation.externalEditor());
        assertSame(second, evaluation.addon());
        assertSame(CONTEXT, evaluation.context());
    }

    @Test
    void throwingAddonsFallBackToNativeWithoutEscaping() {
        GroundTuningAddon boom = new GroundTuningAddon() {
            @Override
            public boolean overridesNativeEditor(GroundTuningContext context) {
                throw new IllegalStateException("boom");
            }

            @Override
            public void openEditor(GroundTuningContext context) {
            }
        };
        GroundTuningAddon error = new GroundTuningAddon() {
            @Override
            public boolean overridesNativeEditor(GroundTuningContext context) {
                throw new AssertionError("linkage");
            }

            @Override
            public void openEditor(GroundTuningContext context) {
            }
        };
        Addon healthy = new Addon(true);
        assertFalse(GroundTuningAddonBridge.evaluate(List.of(boom), CONTEXT).externalEditor());
        assertFalse(GroundTuningAddonBridge.evaluate(List.of(error), CONTEXT).externalEditor());
        assertSame(healthy, GroundTuningAddonBridge.evaluate(List.of(boom, healthy), CONTEXT).addon());
    }

    @Test
    void disabledReasonKeepsTheNativeEditorAvailable() {
        GroundTuningAddon addon = new GroundTuningAddon() {
            @Override
            public boolean overridesNativeEditor(GroundTuningContext context) {
                return true;
            }

            @Override
            public String disabledReasonKey(GroundTuningContext context) {
                return "flymetothemcoo.gui.tuning.addon.unavailable";
            }

            @Override
            public void openEditor(GroundTuningContext context) {
            }
        };
        GroundTuningAddonBridge.Evaluation evaluation =
                GroundTuningAddonBridge.evaluate(List.of(addon), CONTEXT);
        assertTrue(evaluation.disabled());
        assertFalse(evaluation.externalEditor());
        assertFalse(GroundTuningAddonBridge.open(evaluation));
    }

    @Test
    void openFailureReturnsFalseSoTheCallerCanFallBack() {
        Addon healthy = new Addon(true);
        GroundTuningAddonBridge.Evaluation evaluation =
                GroundTuningAddonBridge.evaluate(List.of(healthy), CONTEXT);
        assertTrue(GroundTuningAddonBridge.open(evaluation));
        assertEquals(1, healthy.opened);

        GroundTuningAddon throwing = new GroundTuningAddon() {
            @Override
            public boolean overridesNativeEditor(GroundTuningContext context) {
                return true;
            }

            @Override
            public void openEditor(GroundTuningContext context) {
                throw new RuntimeException("editor crashed");
            }
        };
        GroundTuningAddonBridge.Evaluation broken =
                GroundTuningAddonBridge.evaluate(List.of(throwing), CONTEXT);
        assertFalse(GroundTuningAddonBridge.open(broken));
        assertFalse(GroundTuningAddonBridge.open(null));
    }

    private static final class Addon implements GroundTuningAddon {
        private final boolean claims;
        private int opened;

        private Addon(boolean claims) {
            this.claims = claims;
        }

        @Override
        public boolean overridesNativeEditor(GroundTuningContext context) {
            return claims;
        }

        @Override
        public void openEditor(GroundTuningContext context) {
            opened++;
        }
    }
}
