package dev.flymetothemcoo.api;

/**
 * Optional server-side listener for vehicle-destroyed lifecycle events (API 1.10).
 *
 * <p>Companion mods may register a listener through
 * {@link FlyMeApi#registerVehicleDestroyedListener(VehicleDestroyedListener)}. Listeners run on
 * the server thread and must return quickly; the platform wraps every callback in
 * {@code try-catch (Throwable)} so one broken companion mod can never block other listeners or
 * the server tick.</p>
 *
 * @since 1.10
 */
@FunctionalInterface
public interface VehicleDestroyedListener {

    /**
     * Called once when a vehicle transitions into the destroyed state.
     *
     * @param event immutable destruction snapshot; never {@code null}
     * @since 1.10
     */
    void onVehicleDestroyed(VehicleDestroyedEvent event);
}
