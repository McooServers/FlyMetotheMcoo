package dev.flymetothemcoo.api;

/**
 * Optional third-party ground-tuning editor contract (API 1.8 / Phase 7B FR-16).
 *
 * <p>Companion mods such as {@code Mcoo Like Jagger} may register an add-on through
 * {@link FlyMeApi#registerGroundTuningAddon(GroundTuningAddon)}. When the platform's L1
 * maintenance modal opens the tuning entry, it evaluates the add-on snapshot once (never per GUI
 * tick). If an add-on reports {@link #overridesNativeEditor} and no
 * {@link #disabledReasonKey} is present, the platform delegates to
 * {@link #openEditor}; otherwise the native {@code VehicleTuningModal} is shown.</p>
 *
 * <p>The platform always wraps every third-party callback in a {@code try-catch (Throwable)} and
 * falls back to the native editor on failure. A submission made through
 * {@link GroundTuningContext#submit} still travels the server-authoritative
 * {@code v4/apply_ground_tuning} channel, so no add-on can bypass ownership, timing, bounds or
 * drivetrain validation.</p>
 *
 * @since 1.8
 */
public interface GroundTuningAddon {

    /**
     * Whether this add-on takes over the tuning editor for the supplied vehicle.
     *
     * <p>Called on the client thread when the maintenance modal opens or the selected vehicle
     * changes; implementations must not assume it is called every tick.</p>
     *
     * @param context read-only per-instance tuning context
     * @return {@code true} to open this add-on's editor instead of the platform-native one
     */
    boolean overridesNativeEditor(GroundTuningContext context);

    /**
     * Optional localization key explaining why this add-on cannot open its editor for the current
     * vehicle.
     *
     * @param context read-only per-instance tuning context
     * @return a language key, or {@code null} when the editor is available
     */
    default String disabledReasonKey(GroundTuningContext context) {
        return null;
    }

    /**
     * Opens the add-on's custom tuning editor. Called only when
     * {@link #overridesNativeEditor} returned {@code true} and
     * {@link #disabledReasonKey} returned {@code null}.
     *
     * @param context read-only per-instance tuning context; submissions must go through
     *                {@link GroundTuningContext#submit}
     */
    void openEditor(GroundTuningContext context);
}
