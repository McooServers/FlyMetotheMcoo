package dev.flymetothemcoo.core.physics;

import java.util.List;

/**
 * Spring-damper suspension travel and terrain-attitude filter for {@code GROUND} vehicles
 * (P6-14 soft-suspension batch).
 *
 * <p>The pre-P6-14 solver exposed the four wheel-height differences and the four-wheel terrain
 * attitude directly: every block edge produced a one-tick attitude step capped only by the hard
 * {@code 7°} limit, and the telemetry suspension channels stepped with the 10 Hz packet. A long
 * travel off-road chassis therefore looked stiff and jittery even though the authoritative feet
 * were already snapped smoothly onto the step.</p>
 *
 * <p>This helper keeps a per-wheel critically damped spring (offset + velocity) and a second
 * spring for terrain pitch/roll. Three chassis personalities fall out of configuration instead of
 * a vehicle-id branch:</p>
 *
 * <ul>
 *   <li>{@code OFFROAD}: long travel, low stiffness/damping → the wheel springs visibly compress
 *       before the body follows, and terrain pitch/roll approach their target slowly;</li>
 *   <li>{@code STREET}: medium travel and stiffness, critically damped → balanced;</li>
 *   <li>{@code RACE}: short travel, high stiffness → the attitude tracks the ground almost
 *       immediately and the wheel springs barely move.</li>
 * </ul>
 *
 * <p>Every state update is allocation-free. The springs are integrated with four substeps so a
 * 20 Hz tick stays stable even at the stiffest profile; offsets are strictly clamped to the
 * configured travel and the attitude change is capped at {@link #MAX_ATTITUDE_STEP_DEG} per tick
 * (the historical hard limit). Pure Java, unit-testable without Minecraft.</p>
 */
public final class GroundSuspensionDynamics {

    /** Four independent wheel springs in the pack's FL, FR, RL, RR order. */
    public static final int WHEEL_COUNT = 4;

    /** Semi-implicit Euler substeps per 20 Hz tick; four is stable for every tuned stiffness. */
    private static final int SUBSTEPS = 4;

    /** Historical per-tick attitude change cap; kept as a hard safety limit. */
    public static final float MAX_ATTITUDE_STEP_DEG = 7.0f;

    /** Vertical snaps below this are ordinary terrain following and do not hit the springs. */
    private static final double IMPULSE_DEADBAND = 0.08;

    /** Largest vertical snap injected into the springs, in blocks. */
    private static final double IMPULSE_LIMIT = 1.2;

    private float travel;
    private float stiffness;
    /** Per-wheel natural frequency: FL/FR use the front spring, RL/RR the rear spring. */
    private final float[] wheelOmega = new float[WHEEL_COUNT];
    /** Per-wheel compression damping (offset velocity positive). */
    private final float[] wheelZetaBump = new float[WHEEL_COUNT];
    /** Per-wheel rebound damping (offset velocity negative). */
    private final float[] wheelZetaRebound = new float[WHEEL_COUNT];
    private float attitudeOmega;
    private float attitudeZeta;
    private final double[] offsets = new double[WHEEL_COUNT];
    private final double[] velocities = new double[WHEEL_COUNT];
    private double pitchDeg;
    private double pitchVelocity;
    private double rollDeg;
    private double rollVelocity;
    private boolean seeded;
    /** Static ride-height offset from the advanced tuning (positive raises the body). */
    private double rideHeightOffset;

    public GroundSuspensionDynamics(GroundPhysicsConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("GROUND_INVALID: config must not be null");
        }
        reconfigure(config);
    }

    /**
     * Updates spring stiffness, damping frequencies and the authored travel limit in place without
     * resetting the current spring travel, velocities or filtered attitude.
     *
     * <p>Phase 7B applies a new tuned {@link GroundPhysicsConfig} while the vehicle is driving, so
     * re-seeding the suspension would visibly snap the chassis; this method keeps the running
     * state and only retunes the frequency/damping coefficients and the travel clamp. A
     * {@code null} config is ignored (the constructor already rejects it).</p>
     */
    public void reconfigure(GroundPhysicsConfig config) {
        if (config == null) {
            return;
        }
        this.travel = Math.max(0.001f, config.suspensionTravel());
        this.stiffness = (float) clamp(config.suspensionStiffness(), 0f, 1f);
        float damping = (float) clamp(config.suspensionDamping(), 0f, 1f);
        // Stiffness raises the natural frequency; damping sets the damping ratio. The wheel
        // springs are a little faster than the attitude springs so the wheels absorb a step before
        // the chassis pitches over it. Advanced tuning supplies independent front/rear spring and
        // bump/rebound damping scales; a null effective record is exactly the historical global
        // behaviour because every scale is 1.
        GroundEffectiveTuning effective = config.derived() == null
                ? GroundEffectiveTuning.STOCK : config.derived();
        this.rideHeightOffset = clamp(effective.rideHeightOffset(), -0.08, 0.08);
        float frontStiffness = (float) clamp(stiffness * effective.springFrontScale(), 0f, 1f);
        float rearStiffness = (float) clamp(stiffness * effective.springRearScale(), 0f, 1f);
        float frontBump = (float) clamp(damping * effective.bumpFrontScale(), 0f, 1f);
        float rearBump = (float) clamp(damping * effective.bumpRearScale(), 0f, 1f);
        float frontRebound = (float) clamp(damping * effective.reboundFrontScale(), 0f, 1f);
        float rearRebound = (float) clamp(damping * effective.reboundRearScale(), 0f, 1f);
        for (int wheel = 0; wheel < WHEEL_COUNT; wheel++) {
            float wheelStiffness = wheel < 2 ? frontStiffness : rearStiffness;
            wheelOmega[wheel] = 0.50f + 0.60f * wheelStiffness;
            wheelZetaBump[wheel] = 0.62f + 0.38f * (wheel < 2 ? frontBump : rearBump);
            wheelZetaRebound[wheel] = 0.62f + 0.38f * (wheel < 2 ? frontRebound : rearRebound);
        }
        this.attitudeOmega = 0.25f + 0.85f * stiffness;
        this.attitudeZeta = 0.58f + 0.42f * damping;
    }

    /** Clears every spring to its rest state (used when an instance is restored/reloaded). */
    public void reset() {
        for (int index = 0; index < WHEEL_COUNT; index++) {
            offsets[index] = 0.0;
            velocities[index] = 0.0;
        }
        pitchDeg = 0.0;
        pitchVelocity = 0.0;
        rollDeg = 0.0;
        rollVelocity = 0.0;
        seeded = false;
    }

    public boolean isSeeded() {
        return seeded;
    }

    /**
     * Seeds the attitude springs at the restored pose so a rejoin/teleport does not snap the
     * chassis upright and then lean it back over several ticks.
     */
    public void seedAttitude(double pitchDegrees, double rollDegrees) {
        pitchDeg = Double.isFinite(pitchDegrees) ? pitchDegrees : 0.0;
        rollDeg = Double.isFinite(rollDegrees) ? rollDegrees : 0.0;
        pitchVelocity = 0.0;
        rollVelocity = 0.0;
    }

    /**
     * Seeds the wheel springs at the current measured travel instead of playing a bogus
     * compression on the first tick after a join, reload or teleport.
     */
    public void seed(double[] wheelHeights, double feetY,
                     List<GroundPhysicsConfig.WheelPosition> wheels) {
        for (int index = 0; index < WHEEL_COUNT; index++) {
            offsets[index] = wheelTarget(wheelHeights, feetY, wheels, index);
            velocities[index] = 0.0;
        }
        seeded = true;
    }

    /** Advances the four wheel springs toward the measured wheel heights. */
    public void updateWheels(double[] wheelHeights, double feetY,
                             List<GroundPhysicsConfig.WheelPosition> wheels) {
        for (int index = 0; index < WHEEL_COUNT; index++) {
            integrateWheel(index, wheelTarget(wheelHeights, feetY, wheels, index));
        }
    }

    /** Relaxes every wheel spring toward zero travel while the wheels are off the ground. */
    public void relaxWheels() {
        for (int index = 0; index < WHEEL_COUNT; index++) {
            integrateWheel(index, 0.0);
        }
    }

    /**
     * Injects the vertical snap of an authoritative step/landing into the wheel springs.
     *
     * <p>A positive rise (the feet were snapped up onto a step) compresses the springs first; the
     * spring then rebounds toward the newly sampled wheel height. Values below
     * {@link #IMPULSE_DEADBAND} are ordinary terrain-following/settling motion and are ignored so
     * flat driving never buzzes.</p>
     *
     * <p>Only the visual suspension channels are affected: the authoritative feet and collision
     * bodies are never moved by this impulse.</p>
     */
    public void applyVerticalImpulse(double deltaY) {
        if (!Double.isFinite(deltaY) || Math.abs(deltaY) <= IMPULSE_DEADBAND) {
            return;
        }
        double gain = 0.12 + 0.38 * (1.0 - stiffness);
        double impulse = clamp(deltaY, -IMPULSE_LIMIT, IMPULSE_LIMIT) * gain;
        for (int index = 0; index < WHEEL_COUNT; index++) {
            velocities[index] -= impulse;
        }
    }

    /** Advances terrain pitch and roll by one 20 Hz tick. */
    public void updateAttitude(double targetPitchDeg, double targetRollDeg,
                               float maxPitchDeg, float maxRollDeg) {
        pitchDeg = integrateAttitude(pitchDeg, true, targetPitchDeg, maxPitchDeg);
        rollDeg = integrateAttitude(rollDeg, false, targetRollDeg, maxRollDeg);
    }

    /** Natural frequency of wheel {@code index} after the latest reconfigure (tests/telemetry). */
    public float wheelOmega(int index) {
        return index >= 0 && index < WHEEL_COUNT ? wheelOmega[index] : 0f;
    }

    /** Compression damping ratio of wheel {@code index} (tests/telemetry). */
    public float wheelBumpDamping(int index) {
        return index >= 0 && index < WHEEL_COUNT ? wheelZetaBump[index] : 0f;
    }

    /** Rebound damping ratio of wheel {@code index} (tests/telemetry). */
    public float wheelReboundDamping(int index) {
        return index >= 0 && index < WHEEL_COUNT ? wheelZetaRebound[index] : 0f;
    }

    /**
     * Current spring travel of wheel {@code index} (positive = wheel above its body mount).
     *
     * <p>The static advanced ride-height offset is folded in here: raising the body increases the
     * distance between the body mount and the contact patch, which reads as a more negative wheel
     * offset. The dynamic spring state itself is untouched, so bumps still travel normally.</p>
     */
    public double offset(int index) {
        if (index < 0 || index >= WHEEL_COUNT) {
            return 0.0;
        }
        return offsets[index] - rideHeightOffset;
    }

    /** {@return the static advanced ride-height offset in blocks (positive raises the body)} */
    public float rideHeightOffset() {
        return (float) rideHeightOffset;
    }

    /** Current filtered terrain pitch in degrees. */
    public float pitchDeg() {
        return (float) pitchDeg;
    }

    /** Current filtered terrain roll in degrees. */
    public float rollDeg() {
        return (float) rollDeg;
    }

    /** Configured suspension travel in blocks. */
    public float travel() {
        return travel;
    }

    private double wheelTarget(double[] wheelHeights, double feetY,
                               List<GroundPhysicsConfig.WheelPosition> wheels, int index) {
        double wheelHeight = wheelHeights[index];
        if (!Double.isFinite(wheelHeight)) {
            return 0.0;
        }
        double mountY = feetY + wheels.get(index).y();
        return clamp(wheelHeight - mountY, -travel, travel);
    }

    private void integrateWheel(int index, double target) {
        double dt = 1.0 / SUBSTEPS;
        float omega = wheelOmega[index];
        for (int step = 0; step < SUBSTEPS; step++) {
            // Compression and rebound are separate damper circuits: an increasing offset is the
            // bump stroke, a decreasing one the rebound stroke.
            float zeta = velocities[index] >= 0.0 ? wheelZetaBump[index] : wheelZetaRebound[index];
            double acceleration = omega * omega * (target - offsets[index])
                    - 2.0 * zeta * omega * velocities[index];
            velocities[index] += acceleration * dt;
            offsets[index] += velocities[index] * dt;
        }
        // The spring must never exceed the authored travel; killing the inward velocity at the
        // stop keeps the rebound from storing energy at the hard limit.
        if (offsets[index] > travel) {
            offsets[index] = travel;
            velocities[index] = Math.min(0.0, velocities[index]);
        } else if (offsets[index] < -travel) {
            offsets[index] = -travel;
            velocities[index] = Math.max(0.0, velocities[index]);
        }
    }

    private double integrateAttitude(double start, boolean pitch, double target, float maxAbs) {
        double value = start;
        double velocity = pitch ? pitchVelocity : rollVelocity;
        double dt = 1.0 / SUBSTEPS;
        for (int step = 0; step < SUBSTEPS; step++) {
            double acceleration = attitudeOmega * attitudeOmega * (target - value)
                    - 2.0 * attitudeZeta * attitudeOmega * velocity;
            velocity += acceleration * dt;
            value += velocity * dt;
        }
        // The hard per-tick cap keeps a sudden sample jump from snapping the rendered chassis,
        // even when a deliberately stiff profile would otherwise reach the target in one tick.
        double delta = value - start;
        if (Math.abs(delta) > MAX_ATTITUDE_STEP_DEG) {
            value = start + Math.signum(delta) * MAX_ATTITUDE_STEP_DEG;
            velocity = Math.signum(velocity) * Math.min(Math.abs(velocity),
                    MAX_ATTITUDE_STEP_DEG);
        }
        double limit = Math.max(0.0, maxAbs);
        if (Math.abs(value) > limit) {
            value = Math.copySign(limit, value);
            velocity = 0.0;
        }
        if (pitch) {
            pitchDeg = value;
            pitchVelocity = velocity;
        } else {
            rollDeg = value;
            rollVelocity = velocity;
        }
        return value;
    }

    private static double clamp(double value, double min, double max) {
        if (!Double.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }
}