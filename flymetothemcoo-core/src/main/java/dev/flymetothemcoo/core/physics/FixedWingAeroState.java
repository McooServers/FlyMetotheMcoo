package dev.flymetothemcoo.core.physics;

/**
 * Reusable, mutable fixed-wing aero state (Issue #14).
 *
 * <p>One instance lives on each {@link AirPhysicsSolver}; the 20 Hz step writes every field in
 * place, so the hot path never allocates. The whole object is public read-only telemetry except
 * for the package-private {@link #reset()} used on stop/restore/landing.</p>
 */
public final class FixedWingAeroState {
    private static final float TICKS_PER_SECOND = 20.0f;

    private double omegaYawDegPerTick;
    private double omegaPitchDegPerTick;
    private double omegaRollDegPerTick;

    private float airspeedMps;
    private float aoaDeg;
    private float sideslipDeg;
    private float loadFactorG;
    private float stallFactor;
    private boolean stalling;

    private double accelX;
    private double accelY;
    private double accelZ;

    /** @return current body yaw rate in degrees per tick */
    public double omegaYawDegPerTick() {
        return omegaYawDegPerTick;
    }

    /** @return current body pitch rate in degrees per tick (positive = nose down) */
    public double omegaPitchDegPerTick() {
        return omegaPitchDegPerTick;
    }

    /** @return current body roll rate in degrees per tick (positive = right wing down) */
    public double omegaRollDegPerTick() {
        return omegaRollDegPerTick;
    }

    /** @return yaw rate in degrees per second for telemetry */
    public float yawRateDegPerSec() {
        return (float) (omegaYawDegPerTick * TICKS_PER_SECOND);
    }

    /** @return pitch rate in degrees per second for telemetry */
    public float pitchRateDegPerSec() {
        return (float) (omegaPitchDegPerTick * TICKS_PER_SECOND);
    }

    /** @return roll rate in degrees per second for telemetry */
    public float rollRateDegPerSec() {
        return (float) (omegaRollDegPerTick * TICKS_PER_SECOND);
    }

    /** @return true airspeed in metres per second */
    public float airspeedMps() {
        return airspeedMps;
    }

    /** @return signed angle of attack in degrees */
    public float aoaDeg() {
        return aoaDeg;
    }

    /** @return signed sideslip angle in degrees */
    public float sideslipDeg() {
        return sideslipDeg;
    }

    /** @return signed normal load factor (1.0 in level flight, negative when inverted) */
    public float loadFactorG() {
        return loadFactorG;
    }

    /** @return progressive stall factor in {@code [0, 1]} */
    public float stallFactor() {
        return stallFactor;
    }

    /** @return true when the wing has exceeded its critical angle of attack */
    public boolean stalling() {
        return stalling;
    }

    /** @return aerodynamic acceleration X applied by the last step (blocks/tick&sup2;) */
    public double accelX() {
        return accelX;
    }

    /** @return aerodynamic acceleration Y applied by the last step, gravity included */
    public double accelY() {
        return accelY;
    }

    /** @return aerodynamic acceleration Z applied by the last step (blocks/tick&sup2;) */
    public double accelZ() {
        return accelZ;
    }

    void setAcceleration(double x, double y, double z) {
        this.accelX = x;
        this.accelY = y;
        this.accelZ = z;
    }

    void setRates(double yaw, double pitch, double roll) {
        this.omegaYawDegPerTick = yaw;
        this.omegaPitchDegPerTick = pitch;
        this.omegaRollDegPerTick = roll;
    }

    void setTelemetry(float airspeedMps, float aoaDeg, float sideslipDeg, float loadFactorG,
                      float stallFactor, boolean stalling) {
        this.airspeedMps = airspeedMps;
        this.aoaDeg = aoaDeg;
        this.sideslipDeg = sideslipDeg;
        this.loadFactorG = loadFactorG;
        this.stallFactor = stallFactor;
        this.stalling = stalling;
    }

    /** Clears rotational momentum and transient telemetry on stop, restore or calm touchdown. */
    public void reset() {
        omegaYawDegPerTick = 0.0;
        omegaPitchDegPerTick = 0.0;
        omegaRollDegPerTick = 0.0;
        airspeedMps = 0f;
        aoaDeg = 0f;
        sideslipDeg = 0f;
        loadFactorG = 0f;
        stallFactor = 0f;
        stalling = false;
        accelX = 0.0;
        accelY = 0.0;
        accelZ = 0.0;
    }
}
