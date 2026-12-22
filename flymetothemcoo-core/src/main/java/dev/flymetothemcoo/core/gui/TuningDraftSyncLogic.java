package dev.flymetothemcoo.core.gui;

import dev.flymetothemcoo.core.net.VehicleViews.InstView;
import dev.flymetothemcoo.core.physics.VehicleTuning;

/**
 * Pure sync rules for the L2 tuning draft.
 *
 * <p>Kept in {@code core} so the reopen/echo behaviour can be unit-tested without a HiOre
 * component tree: a freshly reopened editor must always seed its sliders from the authoritative
 * server snapshot, never from the transient in-memory draft of the previous screen.</p>
 */
public final class TuningDraftSyncLogic {
    private TuningDraftSyncLogic() {
    }

    /** Authoritative draft for a freshly opened or reopened editor. */
    public static VehicleTuning initialDraft(InstView instance) {
        return instance == null ? VehicleTuning.STOCK : instance.tuning();
    }
}
