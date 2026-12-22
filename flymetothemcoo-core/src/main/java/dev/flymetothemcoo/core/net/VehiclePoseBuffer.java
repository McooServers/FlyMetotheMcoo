package dev.flymetothemcoo.core.net;

import dev.flymetothemcoo.core.physics.AircraftAttitude;
/**
 * Pure-Java authoritative pose snapshot buffer with a jitter-tolerant playback clock.
 *
 * <p>The server broadcasts proxy telemetry at 10 Hz (every 2 ticks). On real connections those
 * packets arrive on the client with OS/TCP scheduling jitter, so the client-tick gaps look like
 * {@code 2, 2, 1, 3, 2, 1, ...}. Playing each packet over a fixed slice count therefore freezes
 * for a tick on a 3-gap and sprints on a 1-gap. Instead, snapshots are stamped with the
 * authoritative {@code serverTick} and the client samples a replay clock ({@code playbackTick})
 * that trails the newest snapshot by {@link #TARGET_DELAY_TICKS}. Inside the dead band the clock
 * advances by exactly {@code 1.0} per client tick, so the sampled pose moves at the server's real
 * velocity with no stop/sprint beating; outside it a gentle PLL nudges the rate (never reverses,
 * never jumps) until the phase is back in band.
 *
 * <p>Zero Minecraft dependencies and zero allocation on {@link #push} / {@link #sample} /
 * {@link #stepClientTick()}: all snapshot storage is preallocated primitive arrays. A capacity of
 * {@link #CAPACITY} frames at 10 Hz covers 2.4 s of history.
 */
public final class VehiclePoseBuffer {
    /** Snapshot ring size; 12 frames at 10 Hz is 2.4 s of authoritative history. */
    public static final int CAPACITY = 12;
    /** Replay delay (150 ms) absorbing the 2-tick 10 Hz stride plus +-1 tick arrival jitter. */
    public static final double TARGET_DELAY_TICKS = 3.0;
    /**
     * Dead band around the 10 Hz lead cycle: with {@link #TARGET_DELAY_TICKS} = 3.0, a 2-tick
     * packet stride plus +-1 tick arrival jitter (and initial arrival phase) keeps
     * {@code latestServerTick - playbackTick} inside {@code [1.0, 5.0]}, so {@code [0.5, 5.5]}
     * guarantees exact {@code 1.0} playback speed with zero PLL modulation on every tick.
     */
    public static final double DEADBAND_LOW = 0.5;
    public static final double DEADBAND_HIGH = 5.5;
    /**
     * Local-driver replay delay (70 ms). The vehicle is the local player's own authoritative ride,
     * so the extra 80 ms of remote-view buffering only makes the wheel feel heavy. At the 2-tick
     * 10 Hz stride the steady lead cycles through {@code [0.4, 2.4]}, inside the low-latency dead
     * band below: the replay clock still advances by exactly {@code 1.0} per tick and a +-1 tick
     * arrival jitter is either absorbed by the band or eased by the existing bounded PLL.
     */
    public static final double LOW_LATENCY_DELAY_TICKS = 1.4;
    public static final double LOW_LATENCY_DEADBAND_LOW = 0.15;
    public static final double LOW_LATENCY_DEADBAND_HIGH = 2.85;
    /** Maximum extrapolation beyond the newest snapshot when a packet is late. */
    public static final double MAX_EXTRAPOLATION_TICKS = 4.0;
    /** Instant teleport (6 blocks) resets the buffer instead of rubber-banding across the map. */
    public static final double TELEPORT_DISTANCE_SQ = 36.0;
    /** A snapshot older than this many server ticks is a stale session, not a jittered packet. */
    public static final int STALE_TICK_WINDOW = 100;
    private static final double PLL_GAIN = 0.08;
    private static final double PLL_MAX_ADJUST = 0.25;
    private static final double LEAD_RESET_HIGH = 12.0;
    private static final double LEAD_RESET_LOW = -8.0;

    private final int[] serverTicks = new int[CAPACITY];
    private final double[] xs = new double[CAPACITY];
    private final double[] ys = new double[CAPACITY];
    private final double[] zs = new double[CAPACITY];
    private final float[] vxs = new float[CAPACITY];
    private final float[] vys = new float[CAPACITY];
    private final float[] vzs = new float[CAPACITY];
    private final float[] yaws = new float[CAPACITY];
    private final float[] pitches = new float[CAPACITY];
    private final float[] rolls = new float[CAPACITY];

    /** True only for the local player's own ground vehicle; remote proxies never use this mode. */
    private boolean lowLatency;
    private double targetDelayTicks = TARGET_DELAY_TICKS;
    private double deadbandLow = DEADBAND_LOW;
    private double deadbandHigh = DEADBAND_HIGH;

    /** Index of the next write slot; the newest snapshot is {@code next - 1}. */
    private int next;
    private int count;
    private boolean initialized;
    private double playbackTick;
    private double previousPlaybackTick;

    private double currX;
    private double currY;
    private double currZ;
    private float currYaw;
    private float currPitch;
    private float currRoll;
    private double prevX;
    private double prevY;
    private double prevZ;
    private float prevYaw;
    private float prevPitch;
    private float prevRoll;
    /** True when the last replay step snapped instead of interpolating; clears next step. */
    private boolean snapped;

    /**
     * Pushes one authoritative snapshot. Jittered (but monotonic) snapshots are appended;
     * duplicates overwrite the newest frame; stale/out-of-order packets are dropped.
     */
    public void push(int serverTick, double x, double y, double z, float vx, float vy, float vz,
                     float yaw, float pitch, float roll) {
        if (!initialized) {
            reset(serverTick, x, y, z, vx, vy, vz, yaw, pitch, roll);
            return;
        }
        int latestTick = latestServerTick();
        if (serverTick == latestTick) {
            write(latestIndex(), serverTick, x, y, z, vx, vy, vz, yaw, pitch, roll);
            return;
        }
        if (serverTick < latestTick) {
            if (latestTick - serverTick > STALE_TICK_WINDOW) {
                reset(serverTick, x, y, z, vx, vy, vz, yaw, pitch, roll);
            }
            return;
        }
        int latest = latestIndex();
        double dx = x - xs[latest];
        double dy = y - ys[latest];
        double dz = z - zs[latest];
        if (dx * dx + dy * dy + dz * dz > TELEPORT_DISTANCE_SQ) {
            reset(serverTick, x, y, z, vx, vy, vz, yaw, pitch, roll);
            return;
        }
        write(next, serverTick, x, y, z, vx, vy, vz, yaw, pitch, roll);
        next = (next + 1) % CAPACITY;
        if (count < CAPACITY) {
            count++;
        }
    }

    /**
     * Advances the replay clock by one client tick and samples the resulting pose. Saves the
     * previous sample first so renderers can lerp between ticks without touching the raw entity.
     */
    public void stepClientTick() {
        if (!initialized) {
            return;
        }
        prevX = currX;
        prevY = currY;
        prevZ = currZ;
        prevYaw = currYaw;
        prevPitch = currPitch;
        prevRoll = currRoll;
        snapped = false;

        int latestTick = latestServerTick();
        double lead = latestTick - playbackTick;
        if (lead > LEAD_RESET_HIGH || lead < LEAD_RESET_LOW) {
            // Long freeze, pause/resume, or dimensional jump: re-anchor instead of crawling back.
            playbackTick = latestTick - targetDelayTicks;
            sample(playbackTick);
            copyCurrentToPrevious();
            snapped = true;
            return;
        }
        double step = 1.0;
        if (lead > deadbandHigh) {
            step += Math.min(PLL_MAX_ADJUST, (lead - targetDelayTicks) * PLL_GAIN);
        } else if (lead < deadbandLow) {
            step -= Math.min(PLL_MAX_ADJUST, (targetDelayTicks - lead) * PLL_GAIN);
        }
        previousPlaybackTick = playbackTick;
        playbackTick += step;
        sample(playbackTick);
    }

    /**
     * Samples the snapshot timeline at {@code t} into the current-pose fields.
     *
     * <p>Positions interpolate linearly; attitude angles use the shortest arc.
     * Beyond the newest snapshot the pose is extrapolated for at most
     * {@link #MAX_EXTRAPOLATION_TICKS}, using the transmitted velocity for position and the slope
     * of the newest two frames for attitude. Roll uses the shortest arc as well so a bank crossing
     * +-180 degrees never plays back as a one-frame 360-degree spin.</p>
     */
    public void sample(double t) {
        if (!initialized) {
            return;
        }
        int oldestIndex = oldestIndex();
        int latest = latestIndex();
        if (t <= serverTicks[oldestIndex]) {
            read(oldestIndex);
            return;
        }
        int previous = -1;
        for (int i = 0; i < count; i++) {
            int index = (oldestIndex + i) % CAPACITY;
            if (serverTicks[index] >= t) {
                if (previous < 0) {
                    read(index);
                    return;
                }
                int span = serverTicks[index] - serverTicks[previous];
                double alpha = span > 0 ? (t - serverTicks[previous]) / span : 1.0;
                currX = lerp(xs[previous], xs[index], alpha);
                currY = lerp(ys[previous], ys[index], alpha);
                currZ = lerp(zs[previous], zs[index], alpha);
                currYaw = wrapDegrees((float) (yaws[previous]
                        + wrapDegrees(yaws[index] - yaws[previous]) * alpha));
                currPitch = wrapDegrees((float) (pitches[previous]
                        + wrapDegrees(pitches[index] - pitches[previous]) * alpha));
                currRoll = wrapDegrees((float) (rolls[previous]
                        + wrapDegrees(rolls[index] - rolls[previous]) * alpha));
                blendNearPole(previous, index, alpha);
                return;
            }
            previous = index;
        }
        // t is newer than the newest snapshot: bounded dead-reckoning.
        double dt = Math.min(t - serverTicks[latest], MAX_EXTRAPOLATION_TICKS);
        currX = xs[latest] + vxs[latest] * dt;
        currY = ys[latest] + vys[latest] * dt;
        currZ = zs[latest] + vzs[latest] * dt;
        float yawRate = 0.0f;
        float pitchRate = 0.0f;
        float rollRate = 0.0f;
        int earlier = (latest - 1 + CAPACITY) % CAPACITY;
        int span = 0;
        if (count >= 2) {
            span = serverTicks[latest] - serverTicks[earlier];
            if (span > 0) {
                yawRate = wrapDegrees(yaws[latest] - yaws[earlier]) / span;
                pitchRate = wrapDegrees(pitches[latest] - pitches[earlier]) / span;
                rollRate = wrapDegrees(rolls[latest] - rolls[earlier]) / span;
            }
        }
        currYaw = wrapDegrees((float) (yaws[latest] + yawRate * dt));
        currPitch = wrapDegrees(pitches[latest] + pitchRate * (float) dt);
        currRoll = wrapDegrees((float) (rolls[latest] + rollRate * dt));
        if (span > 0) blendNearPole(earlier, latest, 1 + dt / span);
    }

    private void blendNearPole(int from, int to, double amount) {
        if (!AircraftAttitude.nearEulerPole(yaws[from], pitches[from], rolls[from],
                yaws[to], pitches[to], rolls[to])) return;
        var pose = AircraftAttitude.blend(yaws[from], pitches[from], rolls[from],
                yaws[to], pitches[to], rolls[to], amount);
        currYaw = pose.yaw();
        currPitch = pose.pitch();
        currRoll = pose.roll();
    }

    public boolean isInitialized() {
        return initialized;
    }

    public int latestServerTick() {
        return initialized ? serverTicks[latestIndex()] : 0;
    }

    /** Current replay-clock position in authoritative server-tick space. */
    public double playbackTick() {
        return playbackTick;
    }

    /** Server time of the rendered pose, including the real jitter-corrected replay step. */
    public double playbackTick(float partialTick) {
        return previousPlaybackTick + (playbackTick - previousPlaybackTick)
                * Math.clamp(partialTick, 0f, 1f);
    }

    /** True when the last {@link #stepClientTick()} re-anchored instead of interpolating. */
    public boolean wasSnapped() {
        return snapped;
    }

    /**
     * Switches the replay delay for the local player's own ground vehicle.
     *
     * <p>The default {@code false} mode keeps the historical 3.0-tick delay and
     * {@code [0.5, 5.5]} dead band bit-for-bit, so remote proxies, aircraft and every existing
     * regression test are untouched. {@code true} lowers the delay to 1.4 ticks with a
     * {@code [0.15, 2.85]} band; the replay clock is never snapped, so a mode change is absorbed
     * by the existing bounded PLL nudge over a few ticks instead of a visible pose jump.</p>
     */
    public void setLowLatency(boolean enabled) {
        if (lowLatency == enabled) {
            return;
        }
        lowLatency = enabled;
        targetDelayTicks = enabled ? LOW_LATENCY_DELAY_TICKS : TARGET_DELAY_TICKS;
        deadbandLow = enabled ? LOW_LATENCY_DEADBAND_LOW : DEADBAND_LOW;
        deadbandHigh = enabled ? LOW_LATENCY_DEADBAND_HIGH : DEADBAND_HIGH;
    }

    public boolean isLowLatency() {
        return lowLatency;
    }

    /** Replay delay currently in use (ticks); 3.0 unless {@link #setLowLatency(boolean)} is on. */
    public double targetDelayTicks() {
        return targetDelayTicks;
    }

    public double posX() {
        return currX;
    }

    public double posY() {
        return currY;
    }

    public double posZ() {
        return currZ;
    }

    public double prevPosX() {
        return prevX;
    }

    public double prevPosY() {
        return prevY;
    }

    public double prevPosZ() {
        return prevZ;
    }

    public float yaw() {
        return currYaw;
    }

    public float prevYaw() {
        return prevYaw;
    }

    public float pitch() {
        return currPitch;
    }

    public float prevPitch() {
        return prevPitch;
    }

    public float roll() {
        return currRoll;
    }

    public float prevRoll() {
        return prevRoll;
    }

    public void clear() {
        next = 0;
        count = 0;
        initialized = false;
        playbackTick = 0.0;
        snapPoseToZero();
    }

    private void reset(int serverTick, double x, double y, double z, float vx, float vy, float vz,
                       float yaw, float pitch, float roll) {
        next = 0;
        count = 0;
        write(next, serverTick, x, y, z, vx, vy, vz, yaw, pitch, roll);
        next = (next + 1) % CAPACITY;
        count = 1;
        initialized = true;
        playbackTick = serverTick - targetDelayTicks;
        // First packet is already at the dead-band centre: no start-up jump backwards.
        read(0);
        copyCurrentToPrevious();
        snapped = true;
    }

    private void write(int index, int serverTick, double x, double y, double z, float vx,
                       float vy, float vz, float yaw, float pitch, float roll) {
        serverTicks[index] = serverTick;
        xs[index] = x;
        ys[index] = y;
        zs[index] = z;
        vxs[index] = vx;
        vys[index] = vy;
        vzs[index] = vz;
        yaws[index] = yaw;
        pitches[index] = pitch;
        rolls[index] = roll;
    }

    private void read(int index) {
        currX = xs[index];
        currY = ys[index];
        currZ = zs[index];
        currYaw = yaws[index];
        currPitch = pitches[index];
        currRoll = rolls[index];
    }

    private void copyCurrentToPrevious() {
        previousPlaybackTick = playbackTick;
        prevX = currX;
        prevY = currY;
        prevZ = currZ;
        prevYaw = currYaw;
        prevPitch = currPitch;
        prevRoll = currRoll;
    }

    private void snapPoseToZero() {
        currX = 0.0;
        currY = 0.0;
        currZ = 0.0;
        currYaw = 0.0f;
        currPitch = 0.0f;
        currRoll = 0.0f;
        copyCurrentToPrevious();
    }

    private int latestIndex() {
        return (next - 1 + CAPACITY) % CAPACITY;
    }

    private int oldestIndex() {
        return (next - count + CAPACITY) % CAPACITY;
    }

    private static double lerp(double from, double to, double alpha) {
        return from + (to - from) * alpha;
    }

    private static float lerp(float from, float to, double alpha) {
        return (float) (from + (to - from) * alpha);
    }

    /** MC-compatible shortest-arc normalisation into {@code [-180, 180)}. */
    public static float wrapDegrees(float value) {
        float wrapped = value % 360.0f;
        if (wrapped >= 180.0f) {
            wrapped -= 360.0f;
        } else if (wrapped < -180.0f) {
            wrapped += 360.0f;
        }
        return wrapped;
    }
}
