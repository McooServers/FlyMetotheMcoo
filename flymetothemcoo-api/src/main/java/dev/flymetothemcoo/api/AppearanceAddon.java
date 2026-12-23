package dev.flymetothemcoo.api;

/**
 * Optional third-party appearance editor contract (API 1.10).
 *
 * <p>Companion mods may register an add-on through
 * {@link FlyMeApi#registerAppearanceAddon(AppearanceAddon)}. When the platform opens the
 * appearance workshop entry for a vehicle, it evaluates the add-on snapshot once (never per GUI
 * tick). If an add-on reports {@link #overridesNativeEditor} and no {@link #disabledReasonKey} is
 * present, the platform delegates to {@link #openEditor}; otherwise the native appearance editor
 * is shown.</p>
 *
 * <p>The platform wraps every third-party callback in a {@code try-catch (Throwable)} and falls
 * back to the native editor on failure. A submission made through
 * {@link AppearanceContext#submit(VehicleAppearance)} still travels the server-authoritative
 * {@code v4/apply_appearance} channel, so no add-on can bypass ownership or capability
 * validation.</p>
 *
 * @since 1.10
 */
public interface AppearanceAddon {

    /**
     * Whether this add-on takes over the appearance editor for the supplied vehicle.
     *
     * @param context read-only per-instance appearance context
     * @return {@code true} to open this add-on's editor instead of the platform-native one
     * @since 1.10
     */
    boolean overridesNativeEditor(AppearanceContext context);

    /**
     * Optional localization key explaining why this add-on cannot open its editor for the current
     * vehicle.
     *
     * @param context read-only per-instance appearance context
     * @return a language key, or {@code null} when the editor is available
     * @since 1.10
     */
    default String disabledReasonKey(AppearanceContext context) {
        return null;
    }

    /**
     * Opens the add-on's custom appearance editor. Called only when
     * {@link #overridesNativeEditor} returned {@code true} and {@link #disabledReasonKey}
     * returned {@code null}.
     *
     * @param context read-only per-instance appearance context; submissions must go through
     *                {@link AppearanceContext#submit(VehicleAppearance)}
     * @since 1.10
     */
    void openEditor(AppearanceContext context);
}
