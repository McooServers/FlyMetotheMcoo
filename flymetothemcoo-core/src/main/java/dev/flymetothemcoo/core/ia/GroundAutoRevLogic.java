package dev.flymetothemcoo.core.ia;

/**
 * Pure client-side "real sports car" auto-rev state machine for ground vehicles.
 *
 * <p>The engine audio controller feeds one observation per client tick and receives a cue that is
 * active for an exact planned duration. Four natural situations are recognised without any pack or
 * vehicle-id branch:</p>
 *
 * <ul>
 *   <li><b>Launch</b> — a standing/low-speed throttle stab after at least 0.35 s of idle, a launch
 *       charge, or the moment the charge is released. The cue is a long, deep 1.05 s pull and stays
 *       alive for the whole launch-charge hold.</li>
 *   <li><b>Kickdown</b> — re-applying the throttle after coasting at least 0.50 s (or braking at
 *       least 0.25 s) while still moving. A short 0.55 s blip is used for a brief lift; a 0.85 s
 *       downshift roar when the lift/brake lasted 1.20 s or the car lost at least 3.5 m/s.</li>
 *   <li><b>Drift exit</b> — releasing a 0.35 s+ high-speed handbrake drift while keeping the
 *       throttle pinned. The cue is a crisp 0.65 s bark.</li>
 *   <li><b>Mid-range pull</b> — one high-RPM surge per acceleration run while crossing the 48 %
 *       top-speed window, latched until speed falls below 25 % again.</li>
 * </ul>
 *
 * <p>Quick throttle taps below 0.08 s, reverse, neutral/idle, a stopped engine, no fuel, airborne
 * vehicles and unmanned vehicles never trigger. Short cues cool down for 2.0 s and long cues for
 * 3.2 s. A third-party {@code GroundControlProvider} that requests revving directly keeps priority;
 * the engine-audio controller bypasses this state machine for that provider-owned tick.</p>
 *
 * <p>Pure Java: no Minecraft/Fabric dependency, no allocation in the per-tick path. The caller is
 * responsible for the per-pack OGG availability check and for shaping the voice through
 * {@link GroundRevTrigger}.</p>
 */
public final class GroundAutoRevLogic {
    /** Short kickdown / drift-exit cooldown. */
    public static final float SHORT_COOLDOWN_SECONDS = 2.0f;
    /** Long launch / downshift / mid-range cooldown. */
    public static final float LONG_COOLDOWN_SECONDS = 3.2f;

    /** Standing-start pull duration (inside the 0.95–1.15 s range). */
    public static final float LAUNCH_SECONDS = 1.05f;
    /** Light kickdown blip. */
    public static final float KICKDOWN_SHORT_SECONDS = 0.55f;
    /** Heavy kickdown / downshift roar. */
    public static final float KICKDOWN_LONG_SECONDS = 0.85f;
    /** Drift-exit bark. */
    public static final float DRIFT_EXIT_SECONDS = 0.65f;
    /** Mid-range acceleration surge. */
    public static final float MIDRANGE_SECONDS = 0.75f;

    /** Minimum sustained throttle for a standing-start / kickdown trigger. */
    public static final float THROTTLE_CONFIRM_SECONDS = 0.08f;
    /** Minimum sustained throttle for a kickdown after coasting. */
    public static final float KICKDOWN_CONFIRM_SECONDS = 0.10f;
    /** Idle time required before a standing-start pull is considered deliberate. */
    public static final float IDLE_BEFORE_LAUNCH_SECONDS = 0.35f;
    /** Coast time that arms a kickdown. */
    public static final float COAST_ARM_SECONDS = 0.50f;
    /** Brake time that arms a kickdown directly. */
    public static final float BRAKE_ARM_SECONDS = 0.25f;
    /** Coast/brake time that upgrades a kickdown to the long roar. */
    public static final float LONG_KICKDOWN_SECONDS = 1.20f;
    /** Speed loss that upgrades a kickdown to the long roar. */
    public static final float LONG_KICKDOWN_SPEED_LOSS = 3.5f;
    /** Minimum high-speed handbrake hold for the drift-exit bark. */
    public static final float DRIFT_EXIT_ARM_SECONDS = 0.35f;
    /** Speed floor for the drift-exit bark. */
    public static final float DRIFT_EXIT_MIN_SPEED = 4.0f;
    /** Mid-range window as a fraction of the pack top speed. */
    public static final float MIDRANGE_ARM_RATIO = 0.28f;
    public static final float MIDRANGE_TRIGGER_RATIO = 0.48f;
    public static final float MIDRANGE_RESET_RATIO = 0.25f;
    /** Highest speed ratio in which a mid-range surge may still fire. */
    public static final float MIDRANGE_CEILING_RATIO = 0.75f;

    /** Cue categories; also exposes whether the cooldown is the short or long one. */
    public enum Kind {
        NONE,
        LAUNCH,
        KICKDOWN_SHORT,
        KICKDOWN_LONG,
        DRIFT_EXIT,
        MIDRANGE
    }

    /**
     * One per-tick observation.
     *
     * @param forwardSpeedMps absolute ground speed in m/s (negative values are treated as stopped)
     * @param topSpeedMps      pack top speed in m/s; non-finite/too small falls back to 28
     * @param throttleActive   the local player's current forward throttle request
     * @param braking          authoritative foot-brake flag
     * @param handbrake        authoritative handbrake flag
     * @param drifting         authoritative drift flag
     * @param reversing        authoritative reverse flag
     * @param engineRunning    client engine latch / audible running state
     * @param hasFuel          authoritative powered flag
     * @param onGround         authoritative ground contact
     * @param drivenVehicle    true only for the vehicle the local player is actually riding
     * @param launchCharge     current launch-control charge in {@code [0, 1]}
     */
    public record Inputs(float forwardSpeedMps, float topSpeedMps, boolean throttleActive,
                         boolean braking, boolean handbrake, boolean drifting, boolean reversing,
                         boolean engineRunning, boolean hasFuel, boolean onGround,
                         boolean drivenVehicle, float launchCharge) {
        public Inputs {
            forwardSpeedMps = Float.isFinite(forwardSpeedMps) ? Math.max(0f, forwardSpeedMps) : 0f;
            topSpeedMps = Float.isFinite(topSpeedMps) && topSpeedMps >= 1f ? topSpeedMps : 28f;
            launchCharge = Float.isFinite(launchCharge)
                    ? Math.max(0f, Math.min(1f, launchCharge)) : 0f;
        }

        /** {@return true when the car may produce a deliberate rev at all} */
        public boolean healthy() {
            return drivenVehicle && engineRunning && hasFuel && onGround && !reversing;
        }
    }

    /**
     * The cue for this tick.
     *
     * @param active          whether the rev voice should be requested
     * @param kind            trigger category
     * @param durationSeconds planned cue duration
     */
    public record Cue(boolean active, Kind kind, float durationSeconds) {
        public static final Cue NONE = new Cue(false, Kind.NONE, 0f);

        public boolean isLong() {
            return kind == Kind.LAUNCH || kind == Kind.KICKDOWN_LONG || kind == Kind.MIDRANGE;
        }
    }

    private float throttleOnSeconds;
    private float throttleOffSeconds;
    private float brakeSeconds;
    private float brakeEpisodeSeconds;
    private float handbrakeSeconds;
    private float idleBeforePress;
    private float brakeBeforePress;
    private float coastStartSpeed;
    private float cooldownSeconds;
    private float previousLaunchCharge;
    private float previousSpeed;
    private boolean throttleWasActive;
    private boolean brakingWasActive;
    private boolean handbrakeWasActive;
    private boolean driftingWasActive;
    private float handbrakeBeforeRelease;
    private boolean waitingForThrottleRelease;
    private boolean midrangeArmed;
    private boolean midrangeSpent;
    private boolean chargingRev;
    private Kind activeKind = Kind.NONE;
    private float activeRemaining;
    private float activeDuration;

    /**
     * Advances one client tick.
     *
     * @param inputs current observation
     * @param dt     tick duration in seconds (clamped to {@code [0.001, 0.25]})
     * @return the cue the audio layer should honour this tick
     */
    public Cue tick(Inputs inputs, float dt) {
        float step = Float.isFinite(dt) ? Math.max(0.001f, Math.min(0.25f, dt)) : 0.05f;
        if (inputs == null || !inputs.healthy()) {
            cancel();
            resetTransient();
            previousLaunchCharge = 0f;
            previousSpeed = 0f;
            return Cue.NONE;
        }

        boolean throttle = inputs.throttleActive();
        boolean throttlePressed = throttle && !throttleWasActive;
        boolean throttleReleased = !throttle && throttleWasActive;
        boolean brakeEpisodeEnded = brakingWasActive && !inputs.braking();
        boolean handbrakeReleased = handbrakeWasActive && !inputs.handbrake();
        boolean launchJustFired = previousLaunchCharge > 0.05f
                && inputs.launchCharge() <= 0.001f && throttle;

        if (throttlePressed) {
            idleBeforePress = throttleOffSeconds;
            brakeBeforePress = brakeEpisodeSeconds;
            coastStartSpeed = previousSpeed;
            brakeEpisodeSeconds = 0f;
        }
        if (throttle) {
            throttleOnSeconds += step;
            throttleOffSeconds = 0f;
        } else {
            throttleOnSeconds = 0f;
            throttleOffSeconds += step;
            waitingForThrottleRelease = false;
        }
        if (inputs.braking()) {
            brakeSeconds += step;
        } else if (brakeEpisodeEnded) {
            brakeEpisodeSeconds = brakeSeconds;
            brakeSeconds = 0f;
        } else {
            brakeSeconds = 0f;
        }
        if (inputs.handbrake()) {
            handbrakeSeconds += step;
        } else {
            if (handbrakeReleased) {
                handbrakeBeforeRelease = handbrakeSeconds;
            }
            handbrakeSeconds = 0f;
        }
        if (cooldownSeconds > 0f) {
            cooldownSeconds = Math.max(0f, cooldownSeconds - step);
        }

        float speedRatio = inputs.forwardSpeedMps() / inputs.topSpeedMps();
        if (speedRatio < MIDRANGE_RESET_RATIO) {
            midrangeArmed = false;
            midrangeSpent = false;
        }
        if (throttle && speedRatio < MIDRANGE_ARM_RATIO) {
            midrangeArmed = true;
        }

        // A launch charge is a sustained pull: keep the cue alive for the whole charge.
        if (inputs.launchCharge() > 0.05f && throttle) {
            chargingRev = true;
            if (activeKind != Kind.LAUNCH) {
                start(Kind.LAUNCH);
            }
            activeRemaining = Math.max(activeRemaining, 0.10f);
        } else if (chargingRev) {
            chargingRev = false;
            if (activeKind == Kind.LAUNCH) {
                activeRemaining = Math.max(activeRemaining, 0.30f);
            }
        }

        if (activeRemaining > 0f) {
            activeRemaining -= step;
            if (activeRemaining > 0f) {
                previousLaunchCharge = inputs.launchCharge();
                previousSpeed = inputs.forwardSpeedMps();
                rememberEdges(inputs);
                return new Cue(true, activeKind, activeDuration);
            }
            finishActive();
        }

        Cue started = null;
        if (cooldownSeconds <= 0f) {
            if (launchJustFired) {
                started = start(Kind.LAUNCH);
            } else if (!waitingForThrottleRelease && handbrakeReleased
                    && driftingWasActive && inputs.forwardSpeedMps() >= DRIFT_EXIT_MIN_SPEED
                    && throttle && handbrakeBeforeRelease >= DRIFT_EXIT_ARM_SECONDS) {
                started = start(Kind.DRIFT_EXIT);
            } else if (!waitingForThrottleRelease && throttle
                    && throttleOnSeconds >= KICKDOWN_CONFIRM_SECONDS
                    && !inputs.braking()
                    && inputs.forwardSpeedMps() >= 3.0f
                    && (idleBeforePress >= COAST_ARM_SECONDS
                    || brakeBeforePress >= BRAKE_ARM_SECONDS)) {
                boolean longCue = idleBeforePress >= LONG_KICKDOWN_SECONDS
                        || brakeBeforePress >= LONG_KICKDOWN_SECONDS
                        || coastStartSpeed - inputs.forwardSpeedMps()
                        >= LONG_KICKDOWN_SPEED_LOSS;
                started = start(longCue ? Kind.KICKDOWN_LONG : Kind.KICKDOWN_SHORT);
            } else if (!waitingForThrottleRelease && throttle
                    && inputs.forwardSpeedMps() <= 2.5f
                    && throttleOnSeconds >= THROTTLE_CONFIRM_SECONDS
                    && !inputs.braking()
                    && (idleBeforePress >= IDLE_BEFORE_LAUNCH_SECONDS || launchJustFired)) {
                started = start(Kind.LAUNCH);
            }

            if (started == null && throttle && !midrangeSpent && midrangeArmed
                    && speedRatio >= MIDRANGE_TRIGGER_RATIO
                    && speedRatio <= MIDRANGE_CEILING_RATIO) {
                started = start(Kind.MIDRANGE);
                midrangeSpent = true;
            }
        }

        previousLaunchCharge = inputs.launchCharge();
        previousSpeed = inputs.forwardSpeedMps();
        rememberEdges(inputs);
        if (started != null) {
            activeRemaining -= step;
            if (activeRemaining <= 0f) {
                finishActive();
                return Cue.NONE;
            }
            return new Cue(true, activeKind, activeDuration);
        }
        return Cue.NONE;
    }

    private void rememberEdges(Inputs inputs) {
        throttleWasActive = inputs.throttleActive();
        brakingWasActive = inputs.braking();
        handbrakeWasActive = inputs.handbrake();
        driftingWasActive = inputs.drifting();
    }

    private Cue start(Kind kind) {
        activeKind = kind;
        activeDuration = durationOf(kind);
        activeRemaining = activeDuration;
        chargingRev = kind == Kind.LAUNCH && activeRemaining > 0f;
        if (kind != Kind.MIDRANGE) {
            waitingForThrottleRelease = true;
        }
        if (kind != Kind.LAUNCH) {
            midrangeArmed = false;
        }
        return new Cue(true, kind, activeDuration);
    }

    private void finishActive() {
        Kind finished = activeKind;
        activeKind = Kind.NONE;
        activeRemaining = 0f;
        activeDuration = 0f;
        chargingRev = false;
        cooldownSeconds = cooldownFor(finished);
    }

    private void cancel() {
        activeKind = Kind.NONE;
        activeRemaining = 0f;
        activeDuration = 0f;
        chargingRev = false;
    }

    private void resetTransient() {
        throttleOnSeconds = 0f;
        throttleOffSeconds = 0f;
        brakeSeconds = 0f;
        brakeEpisodeSeconds = 0f;
        handbrakeSeconds = 0f;
        idleBeforePress = 0f;
        brakeBeforePress = 0f;
        coastStartSpeed = 0f;
        cooldownSeconds = 0f;
        waitingForThrottleRelease = false;
        midrangeArmed = false;
        midrangeSpent = false;
        throttleWasActive = false;
        brakingWasActive = false;
        handbrakeWasActive = false;
    }

    /** Clears the state on disconnect, reload or vehicle switch. */
    public void reset() {
        cancel();
        resetTransient();
        previousLaunchCharge = 0f;
        previousSpeed = 0f;
    }

    /** {@return remaining trigger cooldown in seconds, zero when ready} */
    public float cooldownSeconds() {
        return cooldownSeconds;
    }

    /** {@return the current cue category} */
    public Kind activeKind() {
        return activeKind;
    }

    /** {@return the active cue's planned duration, zero when idle} */
    public float activeDurationSeconds() {
        return activeDuration;
    }

    /** {@return true until the throttle is released after a standing-start/kickdown cue} */
    public boolean waitingForThrottleRelease() {
        return waitingForThrottleRelease;
    }

    /** {@return duration for one cue category, zero for {@link Kind#NONE}} */
    public static float durationOf(Kind kind) {
        if (kind == null) {
            return 0f;
        }
        return switch (kind) {
            case LAUNCH -> LAUNCH_SECONDS;
            case KICKDOWN_SHORT -> KICKDOWN_SHORT_SECONDS;
            case KICKDOWN_LONG -> KICKDOWN_LONG_SECONDS;
            case DRIFT_EXIT -> DRIFT_EXIT_SECONDS;
            case MIDRANGE -> MIDRANGE_SECONDS;
            case NONE -> 0f;
        };
    }

    /** {@return the cooldown attached to a finished cue category} */
    public static float cooldownFor(Kind kind) {
        if (kind == null || kind == Kind.NONE) {
            return 0f;
        }
        return switch (kind) {
            case LAUNCH, KICKDOWN_LONG, MIDRANGE -> LONG_COOLDOWN_SECONDS;
            case KICKDOWN_SHORT, DRIFT_EXIT -> SHORT_COOLDOWN_SECONDS;
            case NONE -> 0f;
        };
    }
}