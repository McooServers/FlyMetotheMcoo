package dev.flymetothemcoo.api;

/**
 * Optional third-party airborne-tuning editor contract (API 1.9 / Phase 7C FR-16).
 *
 * <p>Companion mods may register an add-on through
 * {@link FlyMeApi#registerAirTuningAddon(AirTuningAddon)}. When the platform opens the tuning
 * entry for an airborne vehicle, it evaluates the add-on snapshot once (never per GUI tick). If an
 * add-on reports {@link #overridesNativeEditor} and no {@link #disabledReasonKey} is present, the
 * platform delegates to {@link #openEditor}; otherwise the native tuning workshop is shown.</p>
 *
 * <p>The platform wraps every third-party callback in a {@code try-catch (Throwable)} and falls
 * back to the native editor on failure. A submission made through
 * {@link AirTuningContext#submit} still travels the server-authoritative
 * {@code v4/apply_ground_tuning} channel, so no add-on can bypass ownership, timing, bounds or
 * profile validation.</p>
 *
 * @since 1.9
 */
public interface AirTuningAddon {

    /**
     * Whether this add-on takes over the airborne tuning editor for the supplied vehicle.
     *
     * @param context read-only per-instance airborne tuning context
     * @return {@code true} to open this add-on's editor instead of the native workshop
     */
    boolean overridesNativeEditor(AirTuningContext context);

    /**
     * Optional localization key explaining why this add-on cannot open its editor for the current
     * vehicle.
     *
     * @param context read-only per-instance airborne tuning context
     * @return a language key, or {@code null} when the editor is available
     */
    default String disabledReasonKey(AirTuningContext context) {
        return null;
    }

    /**
     * Opens the add-on's custom tuning editor. Called only when
     * {@link #overridesNativeEditor} returned {@code true} and {@link #disabledReasonKey}
     * returned {@code null}.
     *
     * @param context read-only per-instance airborne tuning context; submissions must go through
     *                {@link AirTuningContext#submit}
     */
    void openEditor(AirTuningContext context);
}