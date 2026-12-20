package dev.flymetothemcoo.core.security;

import dev.flymetothemcoo.core.ResultCode;
import dev.flymetothemcoo.core.net.ProtocolConstants;
import java.util.Objects;
import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * Server-side protocol security gate for GUI requests and control packets.
 *
 * <p>GUI requests use a capacity 8 / refill 5 per second token bucket plus a 256-entry / 30 second
 * {@code requestId} replay window. Ground-tuning applies use their own 6 / 2 per second bucket so
 * they never compete with GUI or 20 Hz driving traffic. Control packets use a 25 packets per second
 * sliding window with a 5 second log throttle. All state is per player and removed on disconnect.</p>
 */
public final class VehicleRequestGate {
    public static final int GUI_BURST = TokenBucketRateLimiter.GUI_REQUEST_CAPACITY;
    public static final double GUI_REFILL_PER_SECOND =
            TokenBucketRateLimiter.GUI_REQUEST_REFILL_PER_SECOND;
    public static final int REQUEST_WINDOW_SIZE = RequestDeduplicator.DEFAULT_MAX_RECENT;
    public static final long REQUEST_WINDOW_NANOS = RequestDeduplicator.DEFAULT_TTL_NANOS;
    public static final int CONTROL_PACKETS_PER_SECOND = ControlRateLimiter.MAX_PACKETS_PER_SECOND;
    /** Dedicated refuel budget so a held button (10 requests/s) never false-trips RATE_LIMITED. */
    public static final int REFUEL_BURST = 15;
    public static final double REFUEL_REFILL_PER_SECOND = 12.0;
    /** Ground-tuning applies are rare, deliberate actions with their own small budget. */
    public static final int GROUND_TUNING_BURST = 6;
    public static final double GROUND_TUNING_REFILL_PER_SECOND = 2.0;

    private final TokenBucketRateLimiter guiLimiter;
    private final TokenBucketRateLimiter refuelLimiter;
    private final TokenBucketRateLimiter groundTuningLimiter;
    private final RequestDeduplicator deduplicator;
    private final ControlRateLimiter controlLimiter;

    public VehicleRequestGate(LongSupplier clock) {
        Objects.requireNonNull(clock, "clock");
        this.guiLimiter = TokenBucketRateLimiter.guiRequests(clock);
        this.refuelLimiter = new TokenBucketRateLimiter(REFUEL_BURST, REFUEL_REFILL_PER_SECOND,
                clock);
        this.groundTuningLimiter = new TokenBucketRateLimiter(GROUND_TUNING_BURST,
                GROUND_TUNING_REFILL_PER_SECOND, clock);
        this.deduplicator = RequestDeduplicator.defaults(clock);
        this.controlLimiter = new ControlRateLimiter(clock);
    }

    public static VehicleRequestGate production() {
        return new VehicleRequestGate(System::nanoTime);
    }

    /**
     * Applies the token bucket then the replay window.
     *
     * @return {@link ResultCode#OK} when the request may run, otherwise the structured rejection
     */
    public ResultCode checkGuiRequest(UUID playerId, String requestId) {
        return checkGuiRequest(playerId, requestId, -1);
    }

    /**
     * Applies the action-appropriate token bucket then the replay window.
     *
     * <p>{@code ACTION_REFUEL} uses a larger 15 burst / 12 per second bucket so a continuously held
     * refuel button (one request every 2 ticks) stays accepted, while every other action keeps the
     * strict 8 / 5 per second budget. The {@code requestId} replay window is shared by both.</p>
     */
    public ResultCode checkGuiRequest(UUID playerId, String requestId, int action) {
        if (playerId == null || requestId == null || requestId.isBlank()) {
            return ResultCode.INVALID_REQUEST;
        }
        TokenBucketRateLimiter limiter = action == ProtocolConstants.ACTION_REFUEL
                ? refuelLimiter : guiLimiter;
        if (!limiter.tryAcquire(playerId)) {
            return ResultCode.RATE_LIMITED;
        }
        return switch (deduplicator.check(playerId, requestId)) {
            case ACCEPTED -> ResultCode.OK;
            case DUPLICATE -> ResultCode.REPLAY_REJECTED;
            case INVALID -> ResultCode.INVALID_REQUEST;
        };
    }

    /**
     * Applies the dedicated ground-tuning token bucket then the shared replay window.
     *
     * <p>The bucket is independent of both the generic GUI bucket and the 20 Hz driving-control
     * budget: tuning bursts can never delay a driving frame, and a driving spike can never lock out
     * a tuning apply.</p>
     */
    public ResultCode checkGroundTuningRequest(UUID playerId, String requestId) {
        if (playerId == null || requestId == null || requestId.isBlank()) {
            return ResultCode.INVALID_REQUEST;
        }
        if (!groundTuningLimiter.tryAcquire(playerId)) {
            return ResultCode.RATE_LIMITED;
        }
        return switch (deduplicator.check(playerId, requestId)) {
            case ACCEPTED -> ResultCode.OK;
            case DUPLICATE -> ResultCode.REPLAY_REJECTED;
            case INVALID -> ResultCode.INVALID_REQUEST;
        };
    }

    /** Numeric convenience overload; non-positive ids are invalid. */
    public ResultCode checkGroundTuningRequest(UUID playerId, int requestId) {
        if (requestId <= 0) {
            return ResultCode.INVALID_REQUEST;
        }
        return checkGroundTuningRequest(playerId, Integer.toString(requestId));
    }

    /** @return true when the control packet is within the 25/s budget */
    public boolean allowControlPacket(UUID playerId) {
        return playerId != null && controlLimiter.tryAcquire(playerId);
    }

    /** @return true when a throttled {@code event=net.rate_control} line may be logged */
    public boolean shouldLogControlRateLimit(UUID playerId) {
        return playerId != null && controlLimiter.consumeLogSlot(playerId);
    }

    public double guiTokens(UUID playerId) {
        return guiLimiter.availableTokens(playerId);
    }

    public int recentRequestIds(UUID playerId) {
        return deduplicator.recentIds(playerId);
    }

    /** Clears every per-player bucket/window on disconnect. */
    public void onDisconnect(UUID playerId) {
        if (playerId == null) {
            return;
        }
        guiLimiter.remove(playerId);
        refuelLimiter.remove(playerId);
        groundTuningLimiter.remove(playerId);
        deduplicator.remove(playerId);
        controlLimiter.remove(playerId);
    }

    public int trackedPlayers() {
        return guiLimiter.trackedPlayers();
    }
}
