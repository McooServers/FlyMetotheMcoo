package dev.flymetothemcoo.core.ia;

/**
 * Pure client-side state machine for the optional ground rev cue.
 *
 * <p>The automatic {@link GroundAutoRevLogic} drives this trigger with an exact planned duration;
 * a short kickdown blip (0.55 s) and a long launch/downshift pull (0.85–1.05 s) therefore sound
 * different instead of being clamped to one fixed minimum. A third-party provider may still call
 * {@code setRevving(true)} directly. A short tap keeps the default minimum pull before fading out;
 * holding the key keeps the same looping voice alive for up to 3.5 s and continuously raises
 * pitch/volume, then settles into a gentle redline breathing pulse instead of screaming forever.
 * Releasing the key fades pitch back to 0.88 and volume to zero in 0.3 s. Empty rev keys (the
 * Jurassic Jeep) stay silent, and a per-pack cooldown prevents key spam from restarting the voice
 * every tick.</p>
 *
 * <p>Pure Java: no Minecraft, Fabric, allocation or thread access. The client calls
 * {@link #tick(boolean, boolean, float)} once per client tick and copies the returned pitch/volume
 * into a {@code DynamicOggSoundInstance}.</p>
 */
public final class GroundRevTrigger {
    /** A manual tap still finishes this much of the pull before the release fade starts. */
    public static final float MIN_HOLD_SECONDS = 0.62f;
    /** Auto-rev cues may release immediately once their planned duration has elapsed. */
    public static final float AUTO_MIN_HOLD_SECONDS = 0.10f;
    /** Smooth release fade duration (pitch falls to 0.88 and volume to 0). */
    public static final float RELEASE_SECONDS = 0.30f;
    /** After this hold time the cue settles into a redline breathing pulse. */
    public static final float LIMITER_SECONDS = 3.5f;
    /** Fallback cooldown when the pack sent no explicit value. */
    public static final int DEFAULT_COOLDOWN_TICKS = 24;
    /** Pitch at the moment the cue starts and at the end of the release. */
    public static final float START_PITCH = 0.94f;
    public static final float RELEASE_PITCH = 0.88f;

    private boolean active;
    private boolean justStarted;
    private boolean releasing;
    private boolean wasRequested;
    private float holdSeconds;
    private float releaseSeconds;
    private float releaseStartPitch;
    private float releaseStartVolume;
    private float pitch;
    private float volume;
    private int cooldownTicks;
    private int configuredCooldownTicks = DEFAULT_COOLDOWN_TICKS;
    private float minHoldSeconds = MIN_HOLD_SECONDS;

    /** Sets the per-pack cooldown copied from {@code ProxySoundRevPayload}. */
    public void setCooldownTicks(int ticks) {
        configuredCooldownTicks = Math.max(0, Math.min(200, ticks));
    }

    /**
     * Overrides the release gate. Auto-rev cues pass a very small value so the exact planned
     * 0.55 s / 0.85 s / 1.05 s duration is honoured; the default keeps manual/provider taps at
     * {@link #MIN_HOLD_SECONDS}.
     *
     * @param seconds minimum completed hold before release fade, clamped to {@code [0, 2]}
     */
    public void setMinHoldSeconds(float seconds) {
        minHoldSeconds = Float.isFinite(seconds)
                ? Math.max(0f, Math.min(2f, seconds)) : MIN_HOLD_SECONDS;
    }

    /** {@return the configured minimum-release hold in seconds} */
    public float minHoldSeconds() {
        return minHoldSeconds;
    }

    /**
     * Advances one client tick.
     *
     * @param requested  true while the automatic cue or a provider rev request is active
     * @param configured true only when the pack declared a rev key and its OGG is downloaded
     * @param dt         tick duration in seconds (normally 0.05)
     */
    public void tick(boolean requested, boolean configured, float dt) {
        justStarted = false;
        float step = Float.isFinite(dt) ? Math.max(0f, Math.min(0.25f, dt)) : 0.05f;
        if (cooldownTicks > 0) {
            cooldownTicks--;
        }
        if (!configured) {
            reset();
            wasRequested = requested;
            return;
        }
        if (!active) {
            volume = 0f;
            if (requested && !wasRequested && cooldownTicks <= 0) {
                start();
            }
            wasRequested = requested;
            return;
        }
        if (releasing) {
            advanceRelease(step);
            wasRequested = requested;
            return;
        }

        if (!requested && holdSeconds >= minHoldSeconds) {
            beginRelease();
            advanceRelease(step);
            wasRequested = requested;
            return;
        }

        holdSeconds += step;
        volume = Math.min(1f, holdSeconds / 0.06f);
        if (holdSeconds >= LIMITER_SECONDS) {
            float breathing = (holdSeconds - LIMITER_SECONDS) * 1.15f;
            pitch = 1.285f + 0.025f * (float) Math.sin(breathing * Math.PI * 2.0);
            volume *= 0.90f + 0.03f * (float) Math.sin(breathing * Math.PI * 2.0);
        } else if (holdSeconds >= 2.2f) {
            float progress = (holdSeconds - 2.2f) / (LIMITER_SECONDS - 2.2f);
            pitch = 1.285f + 0.015f * progress
                    + 0.010f * (float) Math.sin((holdSeconds - 2.2f) * 2.2 * Math.PI * 2.0);
        } else if (holdSeconds >= 0.45f) {
            float progress = (holdSeconds - 0.45f) / (2.2f - 0.45f);
            pitch = 1.12f + 0.16f * progress
                    + 0.025f * (float) Math.sin((holdSeconds - 0.45f) * 1.6 * Math.PI * 2.0);
        } else {
            pitch = START_PITCH + (1.12f - START_PITCH) * (holdSeconds / 0.45f);
        }
        wasRequested = requested;
    }

    private void start() {
        active = true;
        justStarted = true;
        releasing = false;
        holdSeconds = 0f;
        releaseSeconds = 0f;
        pitch = START_PITCH;
        volume = 0f;
    }

    private void beginRelease() {
        releasing = true;
        releaseSeconds = 0f;
        releaseStartPitch = pitch;
        releaseStartVolume = volume;
    }

    private void advanceRelease(float step) {
        releaseSeconds += step;
        float progress = Math.min(1f, releaseSeconds / RELEASE_SECONDS);
        pitch = releaseStartPitch + (RELEASE_PITCH - releaseStartPitch) * progress;
        volume = releaseStartVolume * (1f - progress);
        if (progress >= 1f) {
            active = false;
            releasing = false;
            pitch = RELEASE_PITCH;
            volume = 0f;
            cooldownTicks = configuredCooldownTicks;
        }
    }

    /** Clears every runtime value; used on disconnect, reload or a confirmed cancel. */
    public void reset() {
        active = false;
        justStarted = false;
        releasing = false;
        holdSeconds = 0f;
        releaseSeconds = 0f;
        releaseStartPitch = START_PITCH;
        releaseStartVolume = 0f;
        pitch = START_PITCH;
        volume = 0f;
        cooldownTicks = 0;
    }

    public boolean active() {
        return active;
    }

    public boolean justStarted() {
        return justStarted;
    }

    public float holdSeconds() {
        return holdSeconds;
    }

    public float targetPitch() {
        return pitch;
    }

    public float targetVolume() {
        return volume;
    }

    public int cooldownTicks() {
        return cooldownTicks;
    }
}