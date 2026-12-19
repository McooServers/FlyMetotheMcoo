package dev.flymetothemcoo.adapter262.client.compat;

import dev.flymetothemcoo.api.FlyMeApi;
import dev.flymetothemcoo.api.GroundControlContext;
import dev.flymetothemcoo.api.GroundControlProvider;
import dev.flymetothemcoo.api.GroundInputSink;
import dev.flymetothemcoo.api.GroundTuning;
import dev.flymetothemcoo.api.Differential;
import dev.flymetothemcoo.api.ProviderMetadata;
import dev.flymetothemcoo.api.internal.GroundProviderEntry;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Compatibility bridge between the platform's ground input sender and
 * {@link GroundControlProvider} instances registered through {@link FlyMeApi}.
 *
 * <p>This class is deliberately Minecraft-free so the winning, clamping, exception-isolation and
 * control-loss rules can be unit tested without bootstrapping a client. The client input sender
 * builds one {@link GroundControlContext} per tick and commits the returned sample through the
 * same {@code control_ground} channel the native keyboard path uses. When no provider claims the
 * tick the caller falls back to {@code GroundControlMapper} unchanged.</p>
 */
public final class GroundControlProviderBridge {
    private static final Logger LOGGER = LoggerFactory.getLogger(
            FlyMeToTheMcoo.MOD_ID + "/ground_control");
    private static final long ERROR_LOG_INTERVAL_NANOS = 5_000_000_000L;
    private static final int MAX_PRIORITY_KEYS = 32;
    private static final int MAX_PRIORITY_KEY_CHARS = 64;

    private static GroundProviderEntry winner;
    private static String instance;
    private static boolean sampling;
    private static boolean drift;
    private static float pressure;
    private static GroundTuning tuning = GroundTuning.STOCK;
    private static Differential offsets=Differential.STOCK;
    public static Differential offsets() { return offsets; }
    public static float brakePressure() { return pressure; }
    public static boolean driftRequested() { return drift; }
    public static GroundTuning tuning() { return tuning; }
    private static volatile long lastErrorNanos;
    private static int providerErrorLogs;

    private GroundControlProviderBridge() {
    }

    /**
     * One committed ground control sample. {@code claimed == false} means the native keyboard path
     * must run for this tick.
     *
     * @param claimed             whether a provider won this tick
     * @param throttle            clamped throttle in {@code [-1, 1]}
     * @param steer               clamped steering in {@code [-1, 1]} (left positive)
     * @param brake               foot brake pedal
     * @param handbrake           handbrake input
     * @param horn                whether a horn request was staged
     * @param revving             whether the rev voice was requested
     * @param priorityKeyMappings key mapping ids preferred by the winning provider
     */
    public record GroundControlSample(boolean claimed, float throttle, float steer, boolean brake,
                                      boolean handbrake, boolean horn, boolean revving,
                                      List<String> priorityKeyMappings) {
        private static final GroundControlSample NONE = new GroundControlSample(false, 0f, 0f,
                false, false, false, false, List.of());

        public GroundControlSample {
            priorityKeyMappings = priorityKeyMappings == null
                    ? List.of() : List.copyOf(priorityKeyMappings);
        }

        /** {@return the shared no-winner sample} */
        public static GroundControlSample none() {
            return NONE;
        }
    }

    /**
     * Samples every registered provider in registration order for one client tick.
     *
     * @param context read-only ground context, or {@code null} when no managed ground vehicle is
     *                being driven
     * @return the first successfully committed sample, or {@link GroundControlSample#none()}
     */
    public static GroundControlSample sample(GroundControlContext context) {
        return sample(context, false);
    }

    public static GroundControlSample sample(GroundControlContext context, boolean canDrift) {
        return sample(context, canDrift, false);
    }

    public static GroundControlSample sample(GroundControlContext context, boolean canDrift, boolean pedals) {
        return sample(context, canDrift, pedals, false);
    }

    public static GroundControlSample sample(GroundControlContext context, boolean canDrift,
                                             boolean pedals, boolean canTune) {
        pressure = 0;
        drift = false;
        tuning = GroundTuning.STOCK;
        offsets=Differential.STOCK;
        if (context == null) {
            reset();
            return GroundControlSample.none();
        }
        if (sampling) {
            return GroundControlSample.none();
        }
        sampling = true;
        try {
            if (!context.instanceId().equals(instance)) {
                reset();
                instance = context.instanceId();
            }
            List<GroundProviderEntry> providers = FlyMeApi.groundControlProviderSnapshot();
            if (winner != null && !providers.contains(winner)) {
                releaseWinnerAndCamera();
            }
            for (GroundProviderEntry entry : providers) {
                GroundControlProvider provider = entry.provider();
                Sink sink = new Sink();
                sink.canDrift = canDrift;
                sink.pedals = pedals;
                sink.canTune = canTune;
                boolean accepted = false;
                McooFlightSimCompat.beginGroundSample(context.instanceId(), winner == entry);
                try {
                    accepted = provider.isActive(context) && provider.sample(context, sink)
                            && sink.setCalled;
                } catch (RuntimeException | LinkageError exception) {
                    accepted = false;
                    logProviderError(entry, exception);
                } finally {
                    McooFlightSimCompat.endGroundSample(accepted);
                }
                if (!accepted) {
                    continue;
                }
                if (winner != entry) {
                    releaseWinner();
                }
                winner = entry;
                drift = sink.drift;
                // Pressure is only meaningful for a drift sample; call order inside the sample
                // (brake before or after requestDrift) must not change the committed result.
                pressure = sink.drift ? sink.pressure : 0;
                tuning = sink.tuning;
                offsets=sink.drift ? sink.offsets : Differential.STOCK;
                return new GroundControlSample(true, sink.throttle, sink.steer, sink.brake,
                        sink.handbrake, sink.horn, sink.revving, priorityKeyMappings(entry));
            }
            releaseWinnerAndCamera();
            return GroundControlSample.none();
        } finally {
            sampling = false;
        }
    }

    /**
     * Clears every winner, control-loss latch and camera lease. Called when the local player
     * dismounts, disconnects or switches vehicles.
     */
    public static void reset() {
        pressure = 0;
        drift = false;
        tuning = GroundTuning.STOCK;
        offsets=Differential.STOCK;
        instance = null;
        releaseWinnerAndCamera();
    }

    /** {@return key mapping ids requested by the current winning provider, in order} */
    public static List<String> priorityKeyMappings() {
        GroundProviderEntry active = winner;
        if (active == null) {
            return List.of();
        }
        return priorityKeyMappings(active);
    }

    private static List<String> priorityKeyMappings(GroundProviderEntry entry) {
        try {
            List<String> mappings = entry.provider().priorityKeyMappings();
            if (mappings == null || mappings.isEmpty()) {
                return List.of();
            }
            java.util.ArrayList<String> bounded = new java.util.ArrayList<>(
                    Math.min(mappings.size(), MAX_PRIORITY_KEYS));
            for (String mapping : mappings) {
                if (bounded.size() >= MAX_PRIORITY_KEYS) {
                    break;
                }
                if (mapping == null || mapping.isBlank()) {
                    continue;
                }
                String trimmed = mapping.trim();
                bounded.add(trimmed.length() <= MAX_PRIORITY_KEY_CHARS
                        ? trimmed : trimmed.substring(0, MAX_PRIORITY_KEY_CHARS));
            }
            return List.copyOf(bounded);
        } catch (RuntimeException | LinkageError exception) {
            logProviderError(entry, exception);
            return List.of();
        }
    }

    /** Calls {@code onControlLost()} exactly once for the previous winner. */
    private static void releaseWinner() {
        GroundProviderEntry previous = winner;
        winner = null;
        if (previous == null) {
            return;
        }
        try {
            previous.provider().onControlLost();
        } catch (RuntimeException | LinkageError exception) {
            logProviderError(previous, exception);
        }
    }

    /** Releases the winner's camera lease first, then notifies it exactly once. */
    private static void releaseWinnerAndCamera() {
        McooFlightSimCompat.resetGroundCamera();
        releaseWinner();
    }

    static void clearProviders() {
        reset();
        FlyMeApi.clearGroundControlProviders();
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

    private static synchronized void logProviderError(GroundProviderEntry entry,
                                                      Throwable exception) {
        long now = System.nanoTime();
        if (lastErrorNanos == 0L || now - lastErrorNanos >= ERROR_LOG_INTERVAL_NANOS) {
            lastErrorNanos = now;
            providerErrorLogs++;
            ProviderMetadata metadata = entry.metadata();
            LOGGER.warn("event=ground_control.provider_error provider={} modId={} name={} "
                            + "version={} error={} (fallback to platform input)",
                    entry.provider().getClass().getName(), metadata.modId(), metadata.name(),
                    metadata.version(), exception.toString());
        }
    }

    /** Reused per attempt; a retained sink cannot write into a later provider's sample. */
    private static final class Sink implements GroundInputSink {
        private final Thread owner = Thread.currentThread();
        private boolean setCalled;
        private boolean canDrift, drift;
        private boolean pedals;
        private float pressure;
        private boolean canTune;
        private GroundTuning tuning = GroundTuning.STOCK;
        private Differential offsets=Differential.STOCK;
        @Override public boolean setDifferential(Differential d) {
            if (!canTune || owner!=Thread.currentThread() || d==null || !d.valid()) return false;
            offsets=d;
            return true;
        }

        @Override public boolean setTuning(GroundTuning value) {
            if (!canTune || owner != Thread.currentThread()) return false;
            tuning = value == null ? GroundTuning.STOCK : value;
            return true;
        }

        @Override public boolean setBrakePressure(float value) {
            // Order-independent within one sample: record the pressure whenever pedal support is
            // negotiated. It is committed only if the same sample also requests drift, so a
            // provider may call this before requestDrift() without losing the pedal value.
            if (!pedals || owner != Thread.currentThread() || !Float.isFinite(value)) return false;
            pressure = Math.clamp(value, 0f, 1f);
            return true;
        }

        @Override public boolean requestDrift() {
            drift = canDrift && owner == Thread.currentThread();
            return drift;
        }
        private float throttle;
        private float steer;
        private boolean brake;
        private boolean handbrake;
        private boolean horn;
        private boolean revving;

        @Override
        public void set(float throttle, float steer, boolean brake, boolean handbrake) {
            if (owner != Thread.currentThread()) {
                return;
            }
            this.throttle = clamp(throttle);
            this.steer = clamp(steer);
            this.brake = brake;
            this.handbrake = handbrake;
            setCalled = true;
        }

        @Override
        public void triggerHorn() {
            if (owner == Thread.currentThread()) {
                horn = true;
            }
        }

        @Override
        public void setRevving(boolean revving) {
            if (owner == Thread.currentThread()) {
                this.revving = revving;
            }
        }

        private static float clamp(float value) {
            if (!Float.isFinite(value)) {
                return 0f;
            }
            return Math.max(-1f, Math.min(1f, value));
        }
    }
}
