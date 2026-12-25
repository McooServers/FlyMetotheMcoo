package dev.flymetothemcoo.adapter262.client.compat;

import dev.flymetothemcoo.api.AdvancedVehicleInputSink;
import dev.flymetothemcoo.api.CameraFollowOptions;
import dev.flymetothemcoo.api.CameraOverrideHandle;
import dev.flymetothemcoo.api.FlightSimContext;
import dev.flymetothemcoo.api.FlightSimControlProvider;
import dev.flymetothemcoo.api.FlyMeApi;
import dev.flymetothemcoo.api.IndependentFlightSimControlProvider;
import dev.flymetothemcoo.api.ProviderMetadata;
import dev.flymetothemcoo.api.VehicleInputSink;
import dev.flymetothemcoo.api.internal.ProviderEntry;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import java.util.List;
import java.util.Optional;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Compatibility bridge between the platform and flight-simulation providers.
 *
 * <p>Historically this class only recognized the external Mcoo Flight Simulator Fabric mod id.
 * Registration now delegates to the open {@link FlyMeApi} facade, so any companion mod that
 * registers a {@link FlightSimControlProvider} participates regardless of its mod id. The legacy
 * {@code MOD_ID} constant and {@code registerProvider}/{@code unregisterProvider} signatures stay
 * source and binary compatible.</p>
 *
 * <p>This class lives in the common source set on purpose: it only touches the Fabric loader and
 * platform API types, never {@code net.minecraft.client}. The client input sender is the only
 * caller, so a dedicated server never activates provider sampling. No provider class is ever
 * loaded when the external mod is absent.</p>
 */
public final class McooFlightSimCompat {
    /** Published mod id verified in the spec; kept for legacy capability checks. */
    public static final String MOD_ID = "elytra_flight_simulator";

    private static final Logger LOGGER = LoggerFactory.getLogger(FlyMeToTheMcoo.MOD_ID + "/flightsim");
    private static final long ERROR_LOG_INTERVAL_NANOS = 5_000_000_000L;
    // Client-thread state. A candidate lease is not visible to the camera until input commits.
    private static ProviderEntry winner;
    private static String instance;
    private static CameraLease camera;
    private static CameraLease candidate;
    private static Thread samplingThread;
    private static boolean sampling;
    // Ground-provider camera lease, isolated from the flight winner above.
    private static CameraLease groundCamera;
    private static CameraLease groundCandidate;
    private static Thread groundSamplingThread;
    private static String groundInstance;
    private static volatile long lastErrorNanos;
    private static int providerErrorLogs;

    private McooFlightSimCompat() {
    }

    /** Safe even in the plain JUnit environment (returns false when Fabric is not initialised). */
    public static boolean isInstalled() {
        try {
            return FabricLoader.getInstance().isModLoaded(MOD_ID);
        } catch (RuntimeException | LinkageError exception) {
            return false;
        }
    }

    /**
     * Generic availability predicate: the legacy simulator is installed, or any mod has registered
     * a provider through {@link FlyMeApi}. Used for the hello capability flag.
     */
    public static boolean isAvailable() {
        return isInstalled() || FlyMeApi.hasRegisteredFlightSimProvider();
    }

    /** Legacy adapter entry point. API 1.2 never shows the per-instance toggle. */
    public static boolean usesInstanceToggle() {
        return false;
    }

    /** The old argument is retained for binary callers. Pack permission still applies. */
    public static boolean isActive(boolean available, boolean air, boolean supported,
                                   boolean ignoredToggle) {
        return available && air && supported;
    }

    /** @return true when the provider was newly registered. */
    public static boolean registerProvider(FlightSimControlProvider provider) {
        return FlyMeApi.registerFlightSimProvider(provider);
    }

    /** @return true when the provider was registered and removed. */
    public static boolean unregisterProvider(FlightSimControlProvider provider) {
        return FlyMeApi.unregisterFlightSimProvider(provider);
    }

    /** Compatibility overload for basic providers. */
    public static boolean sampleIfActive(FlightSimContext context, VehicleInputSink sink) {
        return sampleIfActive(context, sink, false);
    }

    /** Compatibility overload for 1.1 adapter callers. Instance toggles no longer gate input. */
    public static boolean sampleIfActive(FlightSimContext context, VehicleInputSink sink,
                                         boolean ignoredToggle, boolean liveProfile) {
        return sampleIfActive(context, sink, liveProfile);
    }

    /** The caller has checked handshake, pilot, AIR, telemetry and pack support. */
    public static boolean sampleIfActive(FlightSimContext context, VehicleInputSink sink,
                                         boolean liveProfile) {
        return sampleForControlChannel(context, sink, liveProfile, false);
    }

    /** Commit a provider only when its frame can use the active control channel. */
    public static boolean sampleForControlChannel(FlightSimContext context, VehicleInputSink sink,
                                                  boolean liveProfile, boolean spaceshipAxes) {
        if (sampling) {
            return false;
        }
        if (context == null || sink == null) {
            reset();
            return false;
        }
        sampling = true;
        try {
            if (!context.instanceId().equals(instance)) {
                reset();
                instance = context.instanceId();
            }
            List<ProviderEntry> providers = FlyMeApi.flightSimProviderSnapshot();
            if (winner != null && !providers.contains(winner)) {
                // A provider may have re-registered the same object since the previous tick.
                releaseWinner();
            }
            if ((liveProfile && tryGroup(providers, context, sink, true, true, spaceshipAxes))
                    || tryGroup(providers, context, sink, false, liveProfile, spaceshipAxes)) {
                return true;
            }
            reset();
            return false;
        } finally {
            sampling = false;
        }
    }

    private static boolean tryGroup(List<ProviderEntry> providers, FlightSimContext context,
                                    VehicleInputSink sink, boolean independent, boolean liveProfile,
                                    boolean spaceshipAxes) {
        for (int i = 0; i < providers.size(); i++) {
            ProviderEntry entry = providers.get(i);
            FlightSimControlProvider provider = entry.provider();
            if (independent != (provider instanceof IndependentFlightSimControlProvider)) {
                continue;
            }
            StagedInput input;
            try {
                if (provider instanceof IndependentFlightSimControlProvider own && !own.isActive(context)) {
                    continue;
                }
                // A retained reference cannot write into a later provider's sample.
                input = liveProfile && sink instanceof AdvancedVehicleInputSink
                        ? new AxesInput() : new StagedInput();
                candidate = winner == entry && liveProfile ? camera : null;
                if (candidate != null) {
                    candidate.prevShipYaw = candidate.shipYaw;
                    candidate.previousDistance = candidate.offset.distance();
                    candidate.prevShipPitch = candidate.shipPitch;
                    candidate.shipYaw = candidate.shipPitch = 0;
                }
                samplingThread = liveProfile ? Thread.currentThread() : null;
                samplingShip = spaceshipAxes;
                if (!provider.sample(context, input) || !input.valid
                        || (input.advanced && input.spaceship != spaceshipAxes)
                        || !FlyMeApi.flightSimProviderSnapshot().contains(entry)) {
                    continue;
                }
            } catch (RuntimeException | LinkageError exception) {
                logProviderError(entry, exception);
                continue;
            } finally {
                samplingThread = null;
                samplingShip = false;
            }
            input.commit(sink);
            if (winner != entry) {
                releaseWinner();
            }
            winner = entry;
            camera = candidate;
            candidate = null;
            return true;
        }
        return false;
    }

    /** Only a provider's sample callback on this thread may reserve a lease. */
    public static Optional<CameraOverrideHandle> requestCameraOverride(
            String ownerId, String instanceId, CameraFollowOptions options) {
        if (Thread.currentThread() != samplingThread || !instanceId.equals(instance)) {
            return Optional.empty();
        }
        if (candidate == null) {
            candidate = new CameraLease(ownerId, options);
        } else if (!candidate.ownerId.equals(ownerId) || !candidate.options.equals(options)) {
            return Optional.empty();
        }
        return Optional.of(candidate);
    }

    /**
     * Ground-provider counterpart of {@link #requestCameraOverride}; the two channels never sample
     * in the same tick because a player drives exactly one vehicle.
     */
    public static Optional<CameraOverrideHandle> requestGroundCameraOverride(
            String ownerId, String instanceId, CameraFollowOptions options) {
        if (Thread.currentThread() != groundSamplingThread || groundInstance == null
                || !groundInstance.equals(instanceId)) {
            return Optional.empty();
        }
        if (groundCandidate == null) {
            groundCandidate = new CameraLease(ownerId, options);
        } else if (!groundCandidate.ownerId.equals(ownerId)
                || !groundCandidate.options.equals(options)) {
            return Optional.empty();
        }
        return Optional.of(groundCandidate);
    }

    /**
     * Opens the camera staging window for one ground-provider sample. A continuing winner keeps
     * its previous lease so a provider that does not rerequest every tick stays stable.
     *
     * @param instanceId current ground instance
     * @param continuingWinner whether the provider being sampled won the previous tick
     */
    public static void beginGroundSample(String instanceId, boolean continuingWinner) {
        groundInstance = instanceId;
        groundSamplingThread = Thread.currentThread();
        groundCandidate = continuingWinner ? groundCamera : null;
        if (groundCandidate != null) {
            groundCandidate.previousYaw = groundCandidate.viewYaw;
            groundCandidate.previousPitch = groundCandidate.viewPitch;
        }
    }

    /**
     * Closes the camera staging window. Commit keeps this sample's candidate for the winning
     * provider; rejection releases it and any abandoned lease.
     *
     * @param commit whether this sample won the tick
     */
    public static void endGroundSample(boolean commit) {
        if (commit) {
            groundCamera = groundCandidate;
        } else if (groundCandidate != null) {
            groundCandidate.close();
        }
        groundCandidate = null;
        groundSamplingThread = null;
    }

    /** Releases every ground-provider camera lease without touching flight sampling state. */
    public static void resetGroundCamera() {
        groundCandidate = null;
        groundCamera = null;
        groundInstance = null;
        groundSamplingThread = null;
    }

    private static CameraLease activeCameraLease() {
        return camera != null ? camera : groundCamera;
    }

    public static CameraFollowOptions cameraOverride() {
        CameraLease lease = activeCameraLease();
        return lease == null ? null : lease.options;
    }

    public record ThirdPersonOffset(float right, float up, float distance) {
        private static final ThirdPersonOffset ZERO = new ThirdPersonOffset(0, 0, 0);

        public boolean isZero() {
            return right == 0 && up == 0 && distance == 0;
        }
    }

    private static boolean samplingShip;

    public static float cameraDistance(float partialTick) {
        CameraLease lease = activeCameraLease();
        if (lease == null) return 0;
        float distance = lease.offset.distance();
        if (!lease.shipOffset || !Float.isFinite(lease.previousDistance)) return distance;
        return lease.previousDistance + (distance - lease.previousDistance) * Math.clamp(partialTick,0f,1f);
    }

    public static ThirdPersonOffset thirdPersonOffset() {
        CameraLease lease = activeCameraLease();
        return lease == null ? ThirdPersonOffset.ZERO : lease.offset;
    }

    public static float viewPitchOffset() {
        CameraLease lease = activeCameraLease();
        return lease == null || lease.groundLook || viewPitchLocked() ? 0f : lease.viewPitch;
    }

    public static float shipYaw(float tick) {
        return camera == null ? 0 : camera.prevShipYaw + (camera.shipYaw - camera.prevShipYaw) * Math.clamp(tick, 0f, 1f);
    }

    public static float shipPitch(float tick) {
        return camera == null ? 0 : camera.prevShipPitch + (camera.shipPitch - camera.prevShipPitch) * Math.clamp(tick, 0f, 1f);
    }

    public static float groundYawOffset(float partialTick) {
        var lease = groundCamera;
        return lease == null ? 0 : lease.previousYaw + (lease.viewYaw - lease.previousYaw) * Math.clamp(partialTick, 0f, 1f);
    }

    public static boolean groundLook() { return groundCamera != null && groundCamera.groundLook; }
    public static float groundLookPitch(float partialTick) {
        var lease = groundCamera;
        return !groundLook() ? 0 : lease.previousPitch + (lease.viewPitch - lease.previousPitch) * Math.clamp(partialTick, 0f, 1f);
    }

    public static boolean viewPitchLocked() {
        CameraLease lease = activeCameraLease();
        return lease != null && lease.options.followPitch() && lease.lockViewPitch;
    }

    public static void reset() {
        instance = null;
        candidate = null;
        releaseWinner();
    }

    public static void cutShipThrottle(String id, boolean forward) {
        ProviderEntry current = winner;
        if (id.equals(instance) && current != null && current.provider() instanceof IndependentFlightSimControlProvider own) {
            try { own.onShipThrottleCut(forward); }
            catch (RuntimeException | LinkageError exception) { logProviderError(current, exception); }
        }
    }

    private static void releaseWinner() {
        ProviderEntry previous = winner;
        winner = null;
        camera = null;
        if (previous != null && previous.provider() instanceof IndependentFlightSimControlProvider own) {
            try {
                own.onControlLost();
            } catch (RuntimeException | LinkageError exception) {
                logProviderError(previous, exception);
            }
        }
    }

    private static final class CameraLease implements CameraOverrideHandle {
        private final String ownerId;
        private final CameraFollowOptions options;
        private ThirdPersonOffset offset = ThirdPersonOffset.ZERO;
        private float previousDistance = Float.NaN;
        private boolean shipOffset;
        private float viewPitch;
        private float viewYaw;
        private float previousYaw, previousPitch;
        private float shipYaw, shipPitch, prevShipYaw, prevShipPitch;

        @Override public boolean setRotorLook(float yaw, float pitch) {
            if (candidate != this || Thread.currentThread() != samplingThread || !Float.isFinite(yaw)
                    || !Float.isFinite(pitch) || !FlyMeApi.currentControlCapabilities()
                    .filter(c -> "HELICOPTER".equals(c.flightProfile()) && c.instanceId().equals(instance)).isPresent()) return false;
            shipYaw = Math.clamp(yaw,-160f,160f);
            shipPitch = Math.clamp(pitch,-75f,75f);
            return true;
        }

        @Override public boolean setShipLook(float yaw, float pitch) {
            // Only the active spaceship provider sample may steer the ship free look. The same
            // samplingShip gate as setThirdPersonOffset keeps ground/aircraft providers from
            // rotating another vehicle's camera lease.
            if (!samplingShip || candidate != this || Thread.currentThread() != samplingThread
                    || !Float.isFinite(yaw) || !Float.isFinite(pitch)) return false;
            shipYaw = Math.clamp(yaw, -160f, 160f);
            shipPitch = Math.clamp(pitch, -75f, 75f);
            return true;
        }
        private boolean groundLook;

        @Override public boolean setGroundLook(float yaw, float pitch) {
            if (groundCandidate != this || Thread.currentThread() != groundSamplingThread
                    || !Float.isFinite(yaw) || !Float.isFinite(pitch)) return false;
            groundLook = true;
            viewYaw = Math.clamp(yaw, -180f, 180f);
            viewPitch = Math.clamp(pitch, -80f, 80f);
            return true;
        }

        @Override public boolean setThirdPersonYawOffset(float degrees) {
            if (groundCandidate != this || Thread.currentThread() != groundSamplingThread || !Float.isFinite(degrees)) return false;
            viewYaw = Math.clamp(degrees, -70f, 70f);
            groundLook = false;
            viewPitch = 0;
            return true;
        }
        private boolean lockViewPitch;

        private CameraLease(String ownerId, CameraFollowOptions options) {
            this.ownerId = ownerId;
            this.options = options;
        }

        @Override
        public boolean setViewPitchOffset(float down) {
            if (Thread.currentThread() != samplingThread || candidate != this || !Float.isFinite(down)) return false;
            viewPitch = Math.clamp(down, -80f, 80f);
            return true;
        }

        @Override
        public boolean setViewPitchLocked(boolean locked) {
            if (Thread.currentThread() != samplingThread || candidate != this) return false;
            lockViewPitch = locked;
            return true;
        }

        @Override
        public boolean setThirdPersonOffset(float right, float up, float distance) {
            boolean active = Thread.currentThread() == samplingThread && candidate == this
                    || Thread.currentThread() == groundSamplingThread && groundCandidate == this;
            if (!active
                    || !Float.isFinite(right) || !Float.isFinite(up) || !Float.isFinite(distance)) {
                return false;
            }
            right = Math.clamp(right, -8f, 8f);
            up = Math.clamp(up, -8f, 8f);
            shipOffset = samplingShip && candidate == this;
            distance = Math.clamp(distance, -16f, shipOffset ? 21f : 16f);
            if (offset.right() != right || offset.up() != up || offset.distance() != distance) {
                offset = new ThirdPersonOffset(right, up, distance);
            }
            return true;
        }

        @Override
        public void close() {
            if (camera == this) {
                camera = null;
            }
            if (candidate == this) {
                candidate = null;
            }
            if (groundCamera == this) {
                groundCamera = null;
            }
            if (groundCandidate == this) {
                groundCandidate = null;
            }
        }
    }

    static void clearProviders() {
        reset();
        FlyMeApi.clearFlightSimProviders();
    }

    /** Test seam: re-arms the shared 5 s error-log throttle. */
    static synchronized void resetErrorThrottleForTest() {
        lastErrorNanos = 0L;
        providerErrorLogs = 0;
    }

    /** Test seam: number of structured provider-error records emitted since the last reset. */
    static synchronized int providerErrorLogCountForTest() {
        return providerErrorLogs;
    }

    private static synchronized void logProviderError(ProviderEntry entry,
                                                      Throwable exception) {
        long now = System.nanoTime();
        if (lastErrorNanos == 0L || now - lastErrorNanos >= ERROR_LOG_INTERVAL_NANOS) {
            lastErrorNanos = now;
            providerErrorLogs++;
            ProviderMetadata metadata = entry.metadata();
            LOGGER.warn("event=flight_sim.provider_error provider={} modId={} name={} version={} "
                            + "error={} (fallback to platform input)",
                    entry.provider().getClass().getName(), metadata.modId(), metadata.name(),
                    metadata.version(), exception.toString());
        }
    }

    public static List<String> priorityKeyMappings() {
        ProviderEntry active = winner;
        if (active != null) {
            try {
                return List.copyOf(active.provider().priorityKeyMappings());
            } catch (RuntimeException | LinkageError exception) {
                logProviderError(active, exception);
            }
        }
        return List.of();
    }

    public record SpaceshipTravelInput(float vertical, float yaw, float longitudinal) {
    }

    public static SpaceshipTravelInput spaceshipTravelInput() {
        for (ProviderEntry entry : FlyMeApi.flightSimProviderSnapshot()) {
            try {
                float[] axes = entry.provider().spaceshipTravelInput();
                if (axes != null && axes.length == 3 && Float.isFinite(axes[0])
                        && Float.isFinite(axes[1]) && Float.isFinite(axes[2])) {
                    return new SpaceshipTravelInput(StagedInput.clamp(axes[0]),
                            StagedInput.clamp(axes[1]), StagedInput.clamp(axes[2]));
                }
            } catch (RuntimeException | LinkageError exception) {
                logProviderError(entry, exception);
            }
        }
        return null;
    }

    private static class StagedInput implements VehicleInputSink {
        private final Thread owner = Thread.currentThread();
        private boolean valid;
        private boolean advanced;
        private float throttle;
        private float horizontal;
        private float pitch;
        private float roll;
        private float lateral;
        private float longitudinal;
        private boolean rotor;
        boolean absolute;
        private boolean spaceship;
        boolean boost, coast;
        dev.flymetothemcoo.api.ShipProgram program;
        boolean brake;

        @Override
        public void set(float throttle, float steer, float pitch, boolean brake) {
            stage(throttle, steer, pitch, 0f, brake, false, false, false, 0f, 0f);
        }

        final void stage(float power, float turn, float tilt, float bank, boolean braking, boolean axes,
                         boolean rotorAxes, boolean spaceshipAxes, float sideways, float forward) {
            if (owner != Thread.currentThread()) {
                return;
            }
            valid = !axes || (Float.isFinite(power) && Float.isFinite(turn)
                    && Float.isFinite(tilt) && Float.isFinite(bank)
                    && Float.isFinite(sideways) && Float.isFinite(forward));
            advanced = axes;
            rotor = rotorAxes;
            absolute = false;
            spaceship = spaceshipAxes;
            coast = false;
            boost = false;
            program = null;
            lateral = clamp(sideways);
            longitudinal = clamp(forward);
            throttle = clamp(power);
            horizontal = clamp(turn);
            pitch = clamp(tilt);
            roll = clamp(bank);
            brake = braking;
        }

        void commit(VehicleInputSink target) {
            if (spaceship) {
                ((AdvancedVehicleInputSink) target).setSpaceshipAxes(throttle, horizontal, pitch, roll,
                        longitudinal, lateral);
                if (boost) ((AdvancedVehicleInputSink) target).boostSpaceship();
                if (coast) ((AdvancedVehicleInputSink) target).coastSpaceship();
                if (brake) ((AdvancedVehicleInputSink) target).retainShipFlight();
                if (program != null) ((AdvancedVehicleInputSink) target).setShipProgram(program);
            } else if (absolute) {
                ((AdvancedVehicleInputSink) target).setCollectiveAxes(throttle,horizontal,pitch,roll);
            } else if (rotor) {
                ((AdvancedVehicleInputSink) target).setRotorAxes(throttle, horizontal, pitch, roll, lateral);
            } else if (advanced) {
                ((AdvancedVehicleInputSink) target).setAxes(throttle, horizontal, pitch, roll, brake);
            } else {
                target.set(throttle, horizontal, pitch, brake);
            }
        }

        private static float clamp(float value) {
            if (!Float.isFinite(value)) {
                return 0f;
            }
            return Math.max(-1f, Math.min(1f, value));
        }
    }

    private static final class AxesInput extends StagedInput implements AdvancedVehicleInputSink {
        @Override public void setCollectiveAxes(float collective,float yaw,float pitch,float roll) {
            setRotorAxes(collective,yaw,pitch,roll,0);
            absolute = true;
        }
        @Override public void coastSpaceship() { coast = true; }
        @Override public void boostSpaceship() { boost = true; }
        @Override public void retainShipFlight() { brake = true; }
        @Override public void setShipProgram(dev.flymetothemcoo.api.ShipProgram value) { program = value; }
        @Override
        public void setAxes(float throttle, float yaw, float pitch, float roll, boolean brake) {
            stage(throttle, yaw, pitch, roll, brake, true, false, false, 0f, 0f);
        }

        @Override
        public void setRotorAxes(float throttle, float yaw, float pitch, float roll, float lateral) {
            stage(throttle, yaw, pitch, roll, false, true, true, false, lateral, 0f);
        }

        @Override
        public void setSpaceshipAxes(float vertical, float yaw, float pitch, float roll, float longitudinal,
                                     float strafe) {
            stage(vertical, yaw, pitch, roll, false, true, false, true, strafe, longitudinal);
        }
    }
}
