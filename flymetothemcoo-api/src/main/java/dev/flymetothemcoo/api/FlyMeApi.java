package dev.flymetothemcoo.api;

import dev.flymetothemcoo.api.internal.ClientQueryBackend;
import dev.flymetothemcoo.api.internal.GroundProviderEntry;
import dev.flymetothemcoo.api.internal.ProviderEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Public, Minecraft-independent facade for integrating with Fly Me to the Mcoo.
 *
 * <p>This class is the stable entry point for companion mods such as flight simulators, HUDs and
 * instrument panels. It has no Minecraft, Fabric, Gson or logging dependency and is shipped as a
 * separate lightweight {@code flymetothemcoo-api} jar. All methods are safe to call from the
 * client thread; provider registration and unregistration are thread-safe.</p>
 *
 * <h2>Control providers</h2>
 * <p>A mod implements {@link FlightSimControlProvider}, registers it once during client
 * initialization, and receives a read-only {@link FlightSimContext} on eligible client ticks.
 * Ordinary providers are enabled by default on supported AIR vehicles.
 * {@link IndependentFlightSimControlProvider} uses its own switch and has priority. Providers may only write axes through {@link VehicleInputSink}; the
 * platform clamps them and the server remains authoritative. If no provider claims a tick, the
 * platform's native keyboard/MouseFlight input is used.</p>
 *
 * <p>Ground vehicles use the parallel {@link GroundControlProvider} contract since API 1.3. It is
 * sampled only while the local player drives a managed {@code GROUND} vehicle with fresh
 * telemetry, writes through {@link GroundInputSink}, and falls back to the native ground key set
 * when no provider claims the tick. Ground and flight provider lists are independent.</p>
 *
 * <h2>Read-only queries</h2>
 * <p>{@link #currentVehicleAttitude()} and friends expose the client's interpolated attitude and
 * flight parameters. Since API 1.3, {@link #currentGroundStatus()}, {@link #groundStatus(String)},
 * {@link #currentGroundParams()} and {@link #groundParams(String)} expose the parallel ground
 * telemetry and envelope. They return {@link Optional#empty()} when no managed vehicle is active, or
 * when the platform bridge is unavailable (dedicated server, not initialized, disconnected).</p>
 *
 * <h2>Threading and lifecycle</h2>
 * <p>Registration is intended for client initialization and is idempotent per provider instance.
 * Query methods may be called from the Minecraft client thread; the platform bridge is bound on
 * client initialization and stays valid for the whole game session. After a disconnect the
 * platform clears its tracked vehicles, so queries naturally become empty.</p>
 */
public final class FlyMeApi {
    /**
     * Negotiated-channel availability flag for the absolute helicopter collective input. A
     * {@code true} value only means the current server accepted the optional
     * {@code control_rotor_collective} channel; it does not assert that the tracked vehicle is a
     * helicopter. Combine it with {@link #currentControlCapabilities()} before calling
     * {@link AdvancedVehicleInputSink#setCollectiveAxes(float, float, float, float)}.
     *
     * @return {@code true} when the local client may send absolute collective frames to the
     *         current server
     * @since 1.7
     */
    public static boolean collectiveAvailable() {
        var backend = clientQueryBackend;
        return backend != null && backend.collectiveAvailable();
    }

    /**
     * Returns whether the connected server accepts optional inertial ship control frames.
     *
     * @return whether the connected server accepts optional inertial ship control frames
     * @since 1.12
     */
    public static boolean shipCoastAvailable() {
        var backend = clientQueryBackend;
        return backend != null && backend.shipCoastAvailable();
    }

    /**
     * Read on the client thread. Returns the most recent rotor telemetry sample of the local
     * pilot's tracked instance. The snapshot follows the same 10 Hz replay clock as attitude and
     * is telemetry only; it never grants control authority.
     *
     * @return local pilot's rotor telemetry, or empty without a local pilot, on non-rotor
     *         profiles or when the optional channel is unavailable
     * @since 1.7
     */
    public static Optional<RotorStatus> currentRotorStatus() {
        return currentVehicleAttitude().filter(VehicleAttitude::localPlayerPiloting)
                .flatMap(pose -> rotorStatus(pose.instanceId()));
    }

    /**
     * Returns the tracked rotor telemetry of any nearby tracked instance that received the
     * optional {@code rotor_status} channel. The query does not require the local player to be
     * the pilot, and blank or unknown instance identifiers return empty.
     *
     * @param instanceId server-issued vehicle instance UUID string
     * @return the tracked rotor snapshot, or empty for unknown, untracked or non-rotor instances
     * @since 1.7
     */
    public static Optional<RotorStatus> rotorStatus(String instanceId) {
        var backend = clientQueryBackend;
        if (backend == null || instanceId == null || instanceId.isBlank()) return Optional.empty();
        try { return nonNull(backend.rotorStatus(instanceId)); }
        catch (RuntimeException ignored) { return Optional.empty(); }
    }

    /**
     * Negotiated-channel availability flag for the fixed-wing aero telemetry channel. A
     * {@code true} value only means the current server negotiated the optional
     * {@code v4/aero_status} channel; it does not assert that the tracked vehicle is an airplane.
     * Combine it with {@link #currentControlCapabilities()} or the attitude profile before
     * rendering fixed-wing instruments.
     *
     * @return {@code true} when the connected server supports fixed-wing aero telemetry
     * @since 1.12
     */
    public static boolean aeroAvailable() {
        var backend = clientQueryBackend;
        if (backend == null) return false;
        try { return backend.aeroAvailable(); }
        catch (RuntimeException ignored) { return false; }
    }

    /**
     * Read on the client thread. Returns the most recent fixed-wing aero telemetry sample of the
     * local pilot's tracked instance. The snapshot follows the same 10 Hz replay clock as attitude
     * and is telemetry only; it never grants control authority. Parked or taxiing samples may carry
     * {@code aeroActive == false} with true airspeed and zeroed rates/load for a smooth display
     * transition.
     *
     * @return local pilot's aero telemetry, or empty without a local pilot, on non-airplane
     *         profiles or when the optional channel is unavailable or stale
     * @since 1.12
     */
    public static Optional<AeroStatus> currentAeroStatus() {
        var backend = clientQueryBackend;
        if (backend == null) return Optional.empty();
        try { return nonNull(backend.currentAeroStatus()); }
        catch (RuntimeException ignored) { return Optional.empty(); }
    }

    /**
     * Returns the tracked fixed-wing aero telemetry of any nearby tracked instance that received
     * the optional {@code aero_status} channel. The query does not require the local player to be
     * the pilot, and blank or unknown instance identifiers return empty.
     *
     * @param instanceId server-issued vehicle instance UUID string
     * @return the tracked aero snapshot, or empty for unknown, untracked or non-airplane instances
     * @since 1.12
     */
    public static Optional<AeroStatus> aeroStatus(String instanceId) {
        var backend = clientQueryBackend;
        if (backend == null || instanceId == null || instanceId.isBlank()) return Optional.empty();
        try { return nonNull(backend.aeroStatus(instanceId)); }
        catch (RuntimeException ignored) { return Optional.empty(); }
    }

    /**
     * Read on the client thread. Returns the static fixed-wing envelope that the server currently
     * uses for the local pilot's tracked instance, including the five-axis air-tuning projection.
     * The snapshot is refreshed on tracking start, pack reload and tuning save; it is not a
     * per-tick stream and never grants control authority.
     *
     * @return local pilot's aero envelope, or empty without a local pilot, on non-airplane
     *         profiles or when the optional {@code v4/proxy_aero_params} channel is unavailable
     * @since 1.12
     */
    public static Optional<AeroParams> currentAeroParams() {
        var backend = clientQueryBackend;
        if (backend == null) return Optional.empty();
        try { return nonNull(backend.currentAeroParams()); }
        catch (RuntimeException ignored) { return Optional.empty(); }
    }

    /**
     * Returns the tracked fixed-wing envelope of any nearby tracked instance that received the
     * optional {@code v4/proxy_aero_params} channel. The query does not require the local player
     * to be the pilot, and blank or unknown instance identifiers return empty.
     *
     * @param instanceId server-issued vehicle instance UUID string
     * @return the tracked aero envelope, or empty for unknown, untracked or non-airplane instances
     * @since 1.12
     */
    public static Optional<AeroParams> aeroParams(String instanceId) {
        var backend = clientQueryBackend;
        if (backend == null || instanceId == null || instanceId.isBlank()) return Optional.empty();
        try { return nonNull(backend.aeroParams(instanceId)); }
        catch (RuntimeException ignored) { return Optional.empty(); }
    }

    /** Current API contract version. */
    public static final String API_VERSION = "1.13";

    /**
     * Query on the client thread while driving a vehicle with a declared drivetrain.
     *
     * <p>Only the local driver of the proxy entity receives frames. {@code physicsTick} in the
     * returned frame is the server world {@code gameTime}, a different epoch from
     * {@link GroundVehicleStatus#serverTick()}, so it is only meant for this channel's own
     * monotonicity and interval checks. Wheels are always in FL, FR, RL, RR order; the frame is
     * the latest complete discrete sample and is never interpolated.</p>
     *
     * @param entityId proxy entity of the local driver
     * @param partialTick finite render fraction; discrete feedback uses the last complete sample
     * @return empty if unsupported, stale, or not driving with dynamic grip
     * @since 1.11
     */
    public static Optional<GroundWheelTelemetry> getGroundWheelTelemetry(int entityId, float partialTick) {
        var backend = clientQueryBackend;
        if (backend == null || !Float.isFinite(partialTick)) return Optional.empty();
        try { return nonNull(backend.groundWheelTelemetry(entityId)); }
        catch (RuntimeException unavailable) { return Optional.empty(); }
    }

    /**
     * Read on the client thread. Returns the engine visual telemetry of the local pilot's tracked
     * aircraft, including the fixed exhaust outlets declared by its pack.
     *
     * @return local engine telemetry, or empty without a local pilot or when the optional channel
     *         is unavailable
     * @since 1.4
     */
    public static Optional<EngineStatus> currentEngineStatus() {
        return currentVehicleAttitude().filter(VehicleAttitude::localPlayerPiloting)
                .flatMap(pose -> engineStatus(pose.instanceId()));
    }

    /**
     * Read on the client thread. Returns the visual flight procedure of the local pilot's tracked
     * spaceship. The snapshot follows the same 10 Hz replay clock as attitude and does not grant
     * any control authority.
     *
     * @return local pilot's tracked ship procedure, or empty without a local pilot, on non-ship
     *         vehicles or when the optional channel is unavailable
     * @since 1.6
     */
    public static Optional<ShipProgram> currentShipProgram() {
        return currentVehicleAttitude().filter(VehicleAttitude::localPlayerPiloting)
                .flatMap(pose -> shipProgram(pose.instanceId()));
    }

    /**
     * Returns the tracked ship procedure of any nearby tracked instance that received the optional
     * ship program channel. The query does not require the local player to be the pilot.
     *
     * @param instanceId server-issued vehicle instance UUID string
     * @return the tracked ship procedure, or empty for unknown, untracked or non-spaceship instances
     * @since 1.6
     */
    public static Optional<ShipProgram> shipProgram(String instanceId) {
        ClientQueryBackend backend = clientQueryBackend;
        if (backend == null || instanceId == null || instanceId.isBlank()) return Optional.empty();
        try { return nonNull(backend.shipProgram(instanceId)); }
        catch (RuntimeException ignored) { return Optional.empty(); }
    }

    /**
     * Returns the tracked engine visual telemetry of any nearby tracked instance.
     *
     * @param instanceId server-issued vehicle instance UUID string
     * @return the tracked engine snapshot, or empty for unknown or untracked instances
     * @since 1.4
     */
    public static Optional<EngineStatus> engineStatus(String instanceId) {
        ClientQueryBackend backend = clientQueryBackend;
        if (backend == null || instanceId == null || instanceId.isBlank()) return Optional.empty();
        try { return nonNull(backend.engineStatus(instanceId)); }
        catch (RuntimeException ignored) { return Optional.empty(); }
    }

    /**
     * {@return the fixed exhaust outlets of the tracked instance, or an empty list when unknown}
     * @param instanceId server-issued vehicle instance UUID string
     * @since 1.4
     */
    public static List<EngineStatus.Nozzle> engineNozzles(String instanceId) {
        return engineStatus(instanceId).map(EngineStatus::nozzles).orElse(List.of());
    }

    private static volatile java.util.function.Predicate<EngineStatus> exhaustRenderer;

    /**
     * Replaces the platform's exhaust plume pass for the current aircraft. Return true only after
     * accepting the aircraft's entire plume pass. Close the returned handle to release.
     *
     * @param renderer plume renderer, called on the client render thread
     * @return a close handle; close is idempotent and only releases this exact registration
     * @throws IllegalStateException when another renderer is already registered
     * @since 1.4
     */
    public static synchronized AutoCloseable registerExhaustRenderer(java.util.function.Predicate<EngineStatus> renderer) {
        if (exhaustRenderer != null) throw new IllegalStateException("Exhaust renderer already registered");
        exhaustRenderer = java.util.Objects.requireNonNull(renderer);
        return () -> {
            synchronized (FlyMeApi.class) {
                if (exhaustRenderer == renderer) exhaustRenderer = null;
            }
        };
    }

    /**
     * {@return true when an exhaust renderer is registered}
     *
     * @since 1.4
     */
    public static boolean hasExhaustRenderer() { return exhaustRenderer != null; }
    /**
     * Offers one engine snapshot to the registered exhaust renderer.
     *
     * @param status engine snapshot for the current pass
     * @return true when the registered renderer accepted the pass
     * @since 1.4
     */
    public static boolean submitExhaust(EngineStatus status) {
        var renderer = exhaustRenderer;
        try { return renderer != null && renderer.test(status); }
        catch (RuntimeException | LinkageError ignored) { return false; }
    }

    private static volatile java.util.function.Predicate<UnderglowSnapshot> underglowRenderer;

    /**
     * Replaces the platform's ground-underglow pass for the current vehicle. Return true only
     * after accepting the vehicle's entire glow pass. Close the returned handle to release.
     *
     * @param renderer glow renderer, called on the client render thread
     * @return a close handle; close is idempotent and only releases this exact registration
     * @throws IllegalStateException when another underglow renderer is already registered
     * @since 1.10
     */
    public static synchronized AutoCloseable registerUnderglowRenderer(
            java.util.function.Predicate<UnderglowSnapshot> renderer) {
        if (underglowRenderer != null) {
            throw new IllegalStateException("Underglow renderer already registered");
        }
        underglowRenderer = java.util.Objects.requireNonNull(renderer);
        return () -> {
            synchronized (FlyMeApi.class) {
                if (underglowRenderer == renderer) {
                    underglowRenderer = null;
                }
            }
        };
    }

    /**
     * {@return true when an underglow renderer is registered}
     *
     * @since 1.10
     */
    public static boolean hasUnderglowRenderer() {
        return underglowRenderer != null;
    }

    /**
     * Offers one underglow snapshot to the registered renderer.
     *
     * @param snapshot underglow snapshot for the current frame
     * @return true when the registered renderer accepted the pass
     * @since 1.10
     */
    public static boolean submitUnderglow(UnderglowSnapshot snapshot) {
        var renderer = underglowRenderer;
        try {
            return renderer != null && renderer.test(snapshot);
        } catch (RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    private static volatile java.util.function.Predicate<SmokeTrailSnapshot> smokeRenderer;

    /**
     * Replaces the platform's aircraft smoke-trail pass. Return true only after accepting the
     * aircraft's entire trail pass. Close the returned handle to release.
     *
     * @param renderer smoke renderer, called on the client render thread
     * @return a close handle; close is idempotent and only releases this exact registration
     * @throws IllegalStateException when another smoke renderer is already registered
     * @since 1.10
     */
    public static synchronized AutoCloseable registerSmokeRenderer(
            java.util.function.Predicate<SmokeTrailSnapshot> renderer) {
        if (smokeRenderer != null) {
            throw new IllegalStateException("Smoke renderer already registered");
        }
        smokeRenderer = java.util.Objects.requireNonNull(renderer);
        return () -> {
            synchronized (FlyMeApi.class) {
                if (smokeRenderer == renderer) {
                    smokeRenderer = null;
                }
            }
        };
    }

    /**
     * {@return true when a custom smoke renderer is registered}
     *
     * @since 1.10
     */
    public static boolean hasSmokeRenderer() {
        return smokeRenderer != null;
    }

    /**
     * Offers one smoke-trail snapshot to the registered renderer.
     *
     * @param snapshot smoke-trail snapshot for the current frame
     * @return true when the registered renderer accepted the pass
     * @since 1.10
     */
    public static boolean submitSmoke(SmokeTrailSnapshot snapshot) {
        var renderer = smokeRenderer;
        try {
            return renderer != null && renderer.test(snapshot);
        } catch (RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    // Publish one immutable snapshot per registration change, shared by all sampling ticks.
    private static volatile List<ProviderEntry> providers = List.of();
    private static volatile List<GroundProviderEntry> groundProviders = List.of();
    private static volatile ClientQueryBackend clientQueryBackend;

    private FlyMeApi() {
    }

    /** {@return the current API contract version, {@value #API_VERSION}} */
    public static String apiVersion() {
        return API_VERSION;
    }

    /**
     * Registers a provider without diagnostics metadata.
     *
     * @param provider provider instance
     * @return true when newly registered; false for {@code null} or a duplicate instance
     */
    public static boolean registerFlightSimProvider(FlightSimControlProvider provider) {
        return registerFlightSimProvider(provider, ProviderMetadata.empty());
    }

    /**
     * Registers a provider with optional diagnostics metadata.
     *
     * <p>Registration order is preserved and decides fallback order when several providers are
     * active. Registering the same provider instance twice is a no-op.</p>
     *
     * @param provider provider instance
     * @param metadata diagnostics metadata; {@code null} is normalized to
     *                 {@link ProviderMetadata#empty()}
     * @return true when newly registered; false for {@code null} or a duplicate instance
     */
    public static synchronized boolean registerFlightSimProvider(
            FlightSimControlProvider provider, ProviderMetadata metadata) {
        if (provider == null) {
            return false;
        }
        for (ProviderEntry entry : providers) {
            if (entry.provider() == provider) {
                return false;
            }
        }
        List<ProviderEntry> updated = new ArrayList<>(providers);
        updated.add(new ProviderEntry(provider, metadata));
        providers = List.copyOf(updated);
        return true;
    }

    /**
     * Removes a previously registered provider instance.
     *
     * @param provider provider instance
     * @return true when the instance was registered and has been removed
     */
    public static synchronized boolean unregisterFlightSimProvider(
            FlightSimControlProvider provider) {
        if (provider == null) {
            return false;
        }
        for (ProviderEntry entry : providers) {
            if (entry.provider() == provider) {
                List<ProviderEntry> updated = new ArrayList<>(providers);
                updated.remove(entry);
                providers = List.copyOf(updated);
                return true;
            }
        }
        return false;
    }

    /** {@return true when at least one control provider is registered} */
    public static boolean hasRegisteredFlightSimProvider() {
        return !providers.isEmpty();
    }

    /** {@return the number of registered control providers} */
    public static int registeredFlightSimProviderCount() {
        return providers.size();
    }

    /**
     * Returns a registration-order snapshot for the platform compatibility bridge.
     *
     * <p><strong>Internal platform hook, not part of the public modder API.</strong></p>
     *
     * @return immutable snapshot in registration order
     */
    public static List<ProviderEntry> flightSimProviderSnapshot() {
        return providers;
    }

    /**
     * Binds the platform query bridge.
     *
     * <p><strong>Internal platform hook, not part of the public modder API.</strong></p>
     *
     * @param backend bridge implementation, or {@code null} to unbind
     */
    public static void bindClientQueryBackend(ClientQueryBackend backend) {
        clientQueryBackend = backend;
    }

    /**
     * Removes every control provider.
     *
     * <p><strong>Internal platform hook, not part of the public modder API.</strong> Used by the
     * compatibility bridge's test seam only; normal mods unregister their own instance.</p>
     */
    public static synchronized void clearFlightSimProviders() {
        providers = List.of();
    }

    /**
     * Registers a ground-control provider without diagnostics metadata.
     *
     * @param provider provider instance
     * @return true when newly registered; false for {@code null} or a duplicate instance
     * @since 1.3
     */
    public static boolean registerGroundControlProvider(GroundControlProvider provider) {
        return registerGroundControlProvider(provider, ProviderMetadata.empty());
    }

    /**
     * Registers a ground-control provider with optional diagnostics metadata.
     *
     * <p>Registration order is preserved and decides fallback order when several providers are
     * active. Registering the same provider instance twice is a no-op.</p>
     *
     * @param provider provider instance
     * @param metadata diagnostics metadata; {@code null} is normalized to
     *                 {@link ProviderMetadata#empty()}
     * @return true when newly registered; false for {@code null} or a duplicate instance
     * @since 1.3
     */
    public static synchronized boolean registerGroundControlProvider(
            GroundControlProvider provider, ProviderMetadata metadata) {
        if (provider == null) {
            return false;
        }
        for (GroundProviderEntry entry : groundProviders) {
            if (entry.provider() == provider) {
                return false;
            }
        }
        List<GroundProviderEntry> updated = new ArrayList<>(groundProviders);
        updated.add(new GroundProviderEntry(provider, metadata));
        groundProviders = List.copyOf(updated);
        return true;
    }

    /**
     * Removes a previously registered ground-control provider instance.
     *
     * @param provider provider instance
     * @return true when the instance was registered and has been removed
     * @since 1.3
     */
    public static synchronized boolean unregisterGroundControlProvider(
            GroundControlProvider provider) {
        if (provider == null) {
            return false;
        }
        for (GroundProviderEntry entry : groundProviders) {
            if (entry.provider() == provider) {
                List<GroundProviderEntry> updated = new ArrayList<>(groundProviders);
                updated.remove(entry);
                groundProviders = List.copyOf(updated);
                return true;
            }
        }
        return false;
    }

    /**
     * {@return true when at least one ground-control provider is registered}
     * @since 1.3
     */
    public static boolean hasRegisteredGroundControlProvider() {
        return !groundProviders.isEmpty();
    }

    /**
     * {@return the number of registered ground-control providers}
     * @since 1.3
     */
    public static int registeredGroundControlProviderCount() {
        return groundProviders.size();
    }

    /**
     * Returns a registration-order ground-provider snapshot for the platform bridge.
     *
     * <p><strong>Internal platform hook, not part of the public modder API.</strong></p>
     *
     * @return immutable snapshot in registration order
     * @since 1.3
     */
    public static List<GroundProviderEntry> groundControlProviderSnapshot() {
        return groundProviders;
    }

    /**
     * Removes every ground-control provider.
     *
     * <p><strong>Internal platform hook, not part of the public modder API.</strong> Used by the
     * compatibility bridge's test seam only; normal mods unregister their own instance.</p>
     *
     * @since 1.3
     */
    public static synchronized void clearGroundControlProviders() {
        groundProviders = List.of();
    }

    private static volatile List<GroundTuningAddon> groundTuningAddons = List.of();

    /**
     * Registers a ground-tuning editor add-on (API 1.8).
     *
     * <p>Registration order is preserved and decides which add-on the platform evaluates first.
     * Registering the same add-on instance twice is a no-op. Call during client initialization;
     * the platform evaluates the snapshot only when the maintenance modal opens or the selected
     * vehicle changes, never per GUI tick.</p>
     *
     * @param addon add-on instance
     * @return true when newly registered; false for {@code null} or a duplicate instance
     * @since 1.8
     */
    public static synchronized boolean registerGroundTuningAddon(GroundTuningAddon addon) {
        if (addon == null) {
            return false;
        }
        for (GroundTuningAddon existing : groundTuningAddons) {
            if (existing == addon) {
                return false;
            }
        }
        List<GroundTuningAddon> updated = new ArrayList<>(groundTuningAddons);
        updated.add(addon);
        groundTuningAddons = List.copyOf(updated);
        return true;
    }

    /**
     * Removes a previously registered ground-tuning add-on.
     *
     * @param addon add-on instance
     * @return true when the instance was registered and has been removed
     * @since 1.8
     */
    public static synchronized boolean unregisterGroundTuningAddon(GroundTuningAddon addon) {
        if (addon == null) {
            return false;
        }
        for (GroundTuningAddon existing : groundTuningAddons) {
            if (existing == addon) {
                List<GroundTuningAddon> updated = new ArrayList<>(groundTuningAddons);
                updated.remove(existing);
                groundTuningAddons = List.copyOf(updated);
                return true;
            }
        }
        return false;
    }

    /**
     * {@return true when at least one ground-tuning add-on is registered}
     * @since 1.8
     */
    public static boolean hasRegisteredGroundTuningAddon() {
        return !groundTuningAddons.isEmpty();
    }

    /**
     * {@return the number of registered ground-tuning add-ons}
     * @since 1.8
     */
    public static int registeredGroundTuningAddonCount() {
        return groundTuningAddons.size();
    }

    /**
     * Returns a registration-order add-on snapshot for the platform bridge.
     *
     * <p><strong>Internal platform hook, not part of the public modder API.</strong></p>
     *
     * @return immutable snapshot in registration order
     * @since 1.8
     */
    public static List<GroundTuningAddon> groundTuningAddonSnapshot() {
        return groundTuningAddons;
    }

    /**
     * Removes every ground-tuning add-on.
     *
     * <p><strong>Internal platform hook, not part of the public modder API.</strong> Used by the
     * compatibility bridge's test seam only; normal mods unregister their own instance.</p>
     *
     * @since 1.8
     */
    public static synchronized void clearGroundTuningAddons() {
        groundTuningAddons = List.of();
    }

    private static volatile List<AirTuningAddon> airTuningAddons = List.of();

    /**
     * Registers an airborne tuning editor add-on (API 1.9).
     *
     * <p>Registration order is preserved. Registering the same add-on instance twice is a no-op.
     * Call during client initialization; the platform evaluates the snapshot only when the tuning
     * entry opens or the selected vehicle changes, never per GUI tick.</p>
     *
     * @param addon add-on instance
     * @return true when newly registered; false for {@code null} or a duplicate instance
     * @since 1.9
     */
    public static synchronized boolean registerAirTuningAddon(AirTuningAddon addon) {
        if (addon == null) {
            return false;
        }
        for (AirTuningAddon existing : airTuningAddons) {
            if (existing == addon) {
                return false;
            }
        }
        List<AirTuningAddon> updated = new ArrayList<>(airTuningAddons);
        updated.add(addon);
        airTuningAddons = List.copyOf(updated);
        return true;
    }

    /**
     * Removes a previously registered airborne tuning add-on.
     *
     * @param addon add-on instance
     * @return true when the instance was registered and has been removed
     * @since 1.9
     */
    public static synchronized boolean unregisterAirTuningAddon(AirTuningAddon addon) {
        if (addon == null) {
            return false;
        }
        for (AirTuningAddon existing : airTuningAddons) {
            if (existing == addon) {
                List<AirTuningAddon> updated = new ArrayList<>(airTuningAddons);
                updated.remove(existing);
                airTuningAddons = List.copyOf(updated);
                return true;
            }
        }
        return false;
    }

    /**
     * {@return true when at least one airborne tuning add-on is registered}
     * @since 1.9
     */
    public static boolean hasRegisteredAirTuningAddon() {
        return !airTuningAddons.isEmpty();
    }

    /**
     * {@return the number of registered airborne tuning add-ons}
     * @since 1.9
     */
    public static int registeredAirTuningAddonCount() {
        return airTuningAddons.size();
    }

    /**
     * Returns a registration-order airborne add-on snapshot for the platform bridge.
     *
     * <p><strong>Internal platform hook, not part of the public modder API.</strong></p>
     *
     * @return immutable snapshot in registration order
     * @since 1.9
     */
    public static List<AirTuningAddon> airTuningAddonSnapshot() {
        return airTuningAddons;
    }

    /**
     * Removes every airborne tuning add-on.
     *
     * <p><strong>Internal platform hook, not part of the public modder API.</strong> Used by the
     * compatibility bridge's test seam only; normal mods unregister their own instance.</p>
     *
     * @since 1.9
     */
    public static synchronized void clearAirTuningAddons() {
        airTuningAddons = List.of();
    }

    private static volatile List<AppearanceAddon> appearanceAddons = List.of();

    /**
     * Registers an appearance editor add-on (API 1.10).
     *
     * <p>Registration order is preserved. Registering the same add-on instance twice is a no-op.
     * Call during client initialization; the platform evaluates the snapshot only when the
     * appearance editor opens or the selected vehicle changes, never per GUI tick.</p>
     *
     * @param addon add-on instance
     * @return true when newly registered; false for {@code null} or a duplicate instance
     * @since 1.10
     */
    public static synchronized boolean registerAppearanceAddon(AppearanceAddon addon) {
        if (addon == null) {
            return false;
        }
        for (AppearanceAddon existing : appearanceAddons) {
            if (existing == addon) {
                return false;
            }
        }
        List<AppearanceAddon> updated = new ArrayList<>(appearanceAddons);
        updated.add(addon);
        appearanceAddons = List.copyOf(updated);
        return true;
    }

    /**
     * Removes a previously registered appearance editor add-on.
     *
     * @param addon add-on instance
     * @return true when the instance was registered and has been removed
     * @since 1.10
     */
    public static synchronized boolean unregisterAppearanceAddon(AppearanceAddon addon) {
        if (addon == null) {
            return false;
        }
        for (AppearanceAddon existing : appearanceAddons) {
            if (existing == addon) {
                List<AppearanceAddon> updated = new ArrayList<>(appearanceAddons);
                updated.remove(existing);
                appearanceAddons = List.copyOf(updated);
                return true;
            }
        }
        return false;
    }

    /**
     * {@return true when at least one appearance editor add-on is registered}
     *
     * @since 1.10
     */
    public static boolean hasRegisteredAppearanceAddon() {
        return !appearanceAddons.isEmpty();
    }

    /**
     * {@return the number of registered appearance editor add-ons}
     *
     * @since 1.10
     */
    public static int registeredAppearanceAddonCount() {
        return appearanceAddons.size();
    }

    /**
     * Returns a registration-order appearance add-on snapshot for the platform bridge.
     *
     * <p><strong>Internal platform hook, not part of the public modder API.</strong></p>
     *
     * @return immutable snapshot in registration order
     * @since 1.10
     */
    public static List<AppearanceAddon> appearanceAddonSnapshot() {
        return appearanceAddons;
    }

    /**
     * Removes every appearance editor add-on.
     *
     * <p><strong>Internal platform hook, not part of the public modder API.</strong> Used by the
     * compatibility bridge's test seam only; normal mods unregister their own instance.</p>
     *
     * @since 1.10
     */
    public static synchronized void clearAppearanceAddons() {
        appearanceAddons = List.of();
    }

    /**
     * Query on the client thread, including during provider activation. An older server may
     * supply flight parameters but no independent axes. Check the flag before sampling.
     *
     * @return current capabilities, or empty without a supported local pilot and live telemetry
     * @since 1.1
     */
    public static Optional<FlightControlCapabilities> currentControlCapabilities() {
        ClientQueryBackend backend = clientQueryBackend;
        if (backend == null) {
            return Optional.empty();
        }
        try {
            return nonNull(backend.currentControlCapabilities());
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }

    /**
     * Request a temporary camera policy from inside {@link FlightSimControlProvider#sample}.
     * The winning provider owns the request across consecutive successful ticks. Its original
     * handle is returned for an identical request. Close it before changing options. A live
     * override suspends MouseFlight. Release restores the latest player preferences.
     *
     * @param ownerId nonblank add-on identifier, scoped to the sampling provider
     * @param instanceId exact instance from this tick's context
     * @param options temporary camera settings
     * @return a provisional handle, or empty outside sampling, on mismatch or conflict
     * @since 1.1
     */
    public static Optional<CameraOverrideHandle> requestCameraOverride(
            String ownerId, String instanceId, CameraFollowOptions options) {
        ClientQueryBackend backend = clientQueryBackend;
        if (backend == null || ownerId == null || ownerId.isBlank()
                || instanceId == null || instanceId.isBlank() || options == null) {
            return Optional.empty();
        }
        try {
            return nonNull(backend.requestCameraOverride(ownerId, instanceId, options));
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }

    /**
     * Read on the client thread. The snapshot follows the same 10 Hz replay clock as attitude
     * and is available independently of control providers, the HUD and flight-simulator support.
     * @return local pilot HUD data, or empty before a stamped sample, on old servers or off-vehicle
     * @since 1.2
     */
    public static Optional<VehicleStatus> currentVehicleStatus() {
        ClientQueryBackend backend = clientQueryBackend;
        if (backend == null) {
            return Optional.empty();
        }
        try {
            return nonNull(backend.currentVehicleStatus());
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }

    /**
     * The server sends fuel and durability only to the pilot. Spectated instances stay private.
     * @param instanceId server-issued vehicle instance UUID string
     * @return the current pilot sample only if its instance matches
     * @since 1.2
     */
    public static Optional<VehicleStatus> vehicleStatus(String instanceId) {
        if (instanceId == null || instanceId.isBlank()) {
            return Optional.empty();
        }
        Optional<VehicleStatus> status = currentVehicleStatus();
        return status.isPresent() && instanceId.equals(status.get().instanceId())
                ? status : Optional.empty();
    }

    /**
     * Temporarily suppress just the five numeric rows for the local pilot. Call on the client
     * thread and release with true when disabling your overlay. Banners, sounds, MouseFlight
     * and saved player preferences are unaffected. Leaving the seat resets the override.
     * @param visible true to respect normal HUD settings, false to hide the numeric panel
     * @since 1.2
     */
    public static void setVehicleHudPanelVisible(boolean visible) {
        ClientQueryBackend backend = clientQueryBackend;
        if (backend != null) {
            try {
                backend.setVehicleHudPanelVisible(visible);
            } catch (RuntimeException ignored) {
                // Client teardown can race an optional overlay's final release.
            }
        }
    }

    /** {@return the local client player's attitude, or empty when unavailable} */
    public static Optional<VehicleAttitude> currentVehicleAttitude() {
        ClientQueryBackend backend = clientQueryBackend;
        if (backend == null) {
            return Optional.empty();
        }
        try {
            return nonNull(backend.currentVehicleAttitude());
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }

    /**
     * {@return the tracked attitude, or empty when unavailable}
     * @param instanceId server-issued UUID string
     */
    public static Optional<VehicleAttitude> vehicleAttitude(String instanceId) {
        ClientQueryBackend backend = clientQueryBackend;
        if (backend == null || instanceId == null || instanceId.isBlank()) {
            return Optional.empty();
        }
        try {
            return nonNull(backend.vehicleAttitude(instanceId));
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }

    /** {@return the local client player's flight parameters, or empty when unavailable} */
    public static Optional<VehicleFlightParams> currentVehicleFlightParams() {
        ClientQueryBackend backend = clientQueryBackend;
        if (backend == null) {
            return Optional.empty();
        }
        try {
            return nonNull(backend.currentVehicleFlightParams());
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }

    /**
     * {@return the tracked flight parameters, or empty when unavailable}
     * @param instanceId server-issued UUID string
     */
    public static Optional<VehicleFlightParams> vehicleFlightParams(String instanceId) {
        ClientQueryBackend backend = clientQueryBackend;
        if (backend == null || instanceId == null || instanceId.isBlank()) {
            return Optional.empty();
        }
        try {
            return nonNull(backend.vehicleFlightParams(instanceId));
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }

    /**
     * Read on the client thread. Returns the local pilot's ground telemetry only while driving a
     * managed {@code GROUND} vehicle with fresh telemetry. The snapshot follows the same replay
     * clock as {@link #currentVehicleStatus()}.
     *
     * @return local ground telemetry, or empty before the first ground sample, on AIR vehicles,
     *         old servers or off-vehicle
     * @since 1.3
     */
    public static Optional<GroundVehicleStatus> currentGroundStatus() {
        ClientQueryBackend backend = clientQueryBackend;
        if (backend == null) {
            return Optional.empty();
        }
        try {
            return nonNull(backend.currentGroundStatus());
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }

    /**
     * Returns the tracked ground telemetry of any nearby tracked instance that received the
     * optional ground telemetry channel. The query does not require the local player to be the
     * pilot.
     *
     * @param instanceId server-issued vehicle instance UUID string
     * @return the tracked ground snapshot, or empty for unknown, AIR, stale or untracked instances
     * @since 1.3
     */
    public static Optional<GroundVehicleStatus> groundStatus(String instanceId) {
        ClientQueryBackend backend = clientQueryBackend;
        if (backend == null || instanceId == null || instanceId.isBlank()) {
            return Optional.empty();
        }
        try {
            return nonNull(backend.groundStatus(instanceId));
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }

    /**
     * Read on the client thread. Returns the ground envelope parameters synchronized by the
     * optional {@code proxy_ground_config} channel for the local pilot's managed {@code GROUND}
     * vehicle.
     *
     * @return local ground parameters, or empty on AIR vehicles, old servers or off-vehicle
     * @since 1.3
     */
    public static Optional<GroundVehicleParams> currentGroundParams() {
        ClientQueryBackend backend = clientQueryBackend;
        if (backend == null) {
            return Optional.empty();
        }
        try {
            return nonNull(backend.currentGroundParams());
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }

    /**
     * Returns the tracked ground envelope parameters of any nearby tracked instance that received
     * the optional {@code proxy_ground_config} channel.
     *
     * @param instanceId server-issued vehicle instance UUID string
     * @return the tracked ground parameters, or empty for unknown, AIR or untracked instances
     * @since 1.3
     */
    public static Optional<GroundVehicleParams> groundParams(String instanceId) {
        ClientQueryBackend backend = clientQueryBackend;
        if (backend == null || instanceId == null || instanceId.isBlank()) {
            return Optional.empty();
        }
        try {
            return nonNull(backend.groundParams(instanceId));
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }

    /**
     * Read on the client thread. Returns the persisted appearance of the local pilot's tracked
     * vehicle, sanitized for its vehicle type (a GROUND vehicle never reports smoke and an AIR
     * vehicle never reports chassis ambient light).
     *
     * @return local pilot appearance, or empty without a local pilot or live telemetry
     * @since 1.10
     */
    public static Optional<VehicleAppearance> currentVehicleAppearance() {
        ClientQueryBackend backend = clientQueryBackend;
        if (backend == null) {
            return Optional.empty();
        }
        try {
            return nonNull(backend.currentVehicleAppearance());
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }

    /**
     * Returns the tracked appearance of any nearby tracked instance that received the optional
     * appearance channel. The query does not require the local player to be the pilot.
     *
     * @param instanceId server-issued vehicle instance UUID string
     * @return the tracked appearance, or empty for unknown or untracked instances
     * @since 1.10
     */
    public static Optional<VehicleAppearance> vehicleAppearance(String instanceId) {
        ClientQueryBackend backend = clientQueryBackend;
        if (backend == null || instanceId == null || instanceId.isBlank()) {
            return Optional.empty();
        }
        try {
            return nonNull(backend.vehicleAppearance(instanceId));
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }

    /**
     * {@return the local player's preference for hiding other players' custom lights}
     *
     * @since 1.10
     */
    public static boolean otherCustomLightsHidden() {
        ClientQueryBackend backend = clientQueryBackend;
        if (backend == null) {
            return false;
        }
        try {
            return backend.otherCustomLightsHidden();
        } catch (RuntimeException exception) {
            return false;
        }
    }

    /**
     * Requests a server-authoritative toggle of the current GROUND vehicle's ambient light. Only
     * available while seated in an owned managed proxy with an operational handshake and the
     * {@code v4} actuator channel; the server still validates ownership, vehicle type, state and
     * rate limits independently.
     *
     * @return {@code true} when the request was handed to the network layer
     * @since 1.10
     */
    public static boolean toggleCurrentAmbientLight() {
        ClientQueryBackend backend = clientQueryBackend;
        if (backend == null) {
            return false;
        }
        try {
            return backend.toggleCurrentAmbientLight();
        } catch (RuntimeException exception) {
            return false;
        }
    }

    /**
     * Requests a server-authoritative toggle of the current AIR vehicle's smoke trail. Only
     * available while seated in an owned managed proxy with an operational handshake and the
     * {@code v4} actuator channel; the server still validates ownership, vehicle type, state and
     * rate limits independently.
     *
     * @return {@code true} when the request was handed to the network layer
     * @since 1.10
     */
    public static boolean toggleCurrentSmokeTrail() {
        ClientQueryBackend backend = clientQueryBackend;
        if (backend == null) {
            return false;
        }
        try {
            return backend.toggleCurrentSmokeTrail();
        } catch (RuntimeException exception) {
            return false;
        }
    }

    private static volatile List<VehicleDestroyedListener> vehicleDestroyedListeners = List.of();

    /**
     * Registers a server-side vehicle-destroyed lifecycle listener (API 1.10).
     *
     * <p>Registration order is preserved. Registering the same listener instance twice is a
     * no-op. Listeners run on the server thread; keep callbacks short and non-blocking.</p>
     *
     * @param listener listener instance
     * @return true when newly registered; false for {@code null} or a duplicate instance
     * @since 1.10
     */
    public static synchronized boolean registerVehicleDestroyedListener(
            VehicleDestroyedListener listener) {
        if (listener == null) {
            return false;
        }
        for (VehicleDestroyedListener existing : vehicleDestroyedListeners) {
            if (existing == listener) {
                return false;
            }
        }
        List<VehicleDestroyedListener> updated = new ArrayList<>(vehicleDestroyedListeners);
        updated.add(listener);
        vehicleDestroyedListeners = List.copyOf(updated);
        return true;
    }

    /**
     * Removes a previously registered vehicle-destroyed listener.
     *
     * @param listener listener instance
     * @return true when the instance was registered and has been removed
     * @since 1.10
     */
    public static synchronized boolean unregisterVehicleDestroyedListener(
            VehicleDestroyedListener listener) {
        if (listener == null) {
            return false;
        }
        for (VehicleDestroyedListener existing : vehicleDestroyedListeners) {
            if (existing == listener) {
                List<VehicleDestroyedListener> updated =
                        new ArrayList<>(vehicleDestroyedListeners);
                updated.remove(existing);
                vehicleDestroyedListeners = List.copyOf(updated);
                return true;
            }
        }
        return false;
    }

    /**
     * {@return true when at least one vehicle-destroyed listener is registered}
     *
     * @since 1.10
     */
    public static boolean hasRegisteredVehicleDestroyedListener() {
        return !vehicleDestroyedListeners.isEmpty();
    }

    /**
     * {@return the number of registered vehicle-destroyed listeners}
     *
     * @since 1.10
     */
    public static int registeredVehicleDestroyedListenerCount() {
        return vehicleDestroyedListeners.size();
    }

    /**
     * Dispatches one destruction event to every registered listener.
     *
     * <p><strong>Internal platform hook, not part of the public modder API.</strong> Each
     * listener is wrapped in {@code try-catch (Throwable)} so one broken companion mod can never
     * block the remaining listeners or the server tick.</p>
     *
     * @param event immutable destruction snapshot; {@code null} is ignored
     * @since 1.10
     */
    public static void dispatchVehicleDestroyed(VehicleDestroyedEvent event) {
        if (event == null) {
            return;
        }
        List<VehicleDestroyedListener> snapshot = vehicleDestroyedListeners;
        for (VehicleDestroyedListener listener : snapshot) {
            if (listener == null) {
                continue;
            }
            try {
                listener.onVehicleDestroyed(event);
            } catch (Throwable ignored) {
                // Iron Law 10: a broken third-party listener must never crash the server tick.
            }
        }
    }

    /**
     * Removes every vehicle-destroyed listener.
     *
     * <p><strong>Internal platform hook, not part of the public modder API.</strong> Used by the
     * compatibility bridge's test seam only; normal mods unregister their own instance.</p>
     *
     * @since 1.10
     */
    public static synchronized void clearVehicleDestroyedListeners() {
        vehicleDestroyedListeners = List.of();
    }

    private static <T> Optional<T> nonNull(Optional<T> value) {
        return value == null ? Optional.empty() : value;
    }
}