package dev.flymetothemcoo.core.input;

/**
 * Pure ground-vehicle key reinterpretation shared by the input sender and unit tests.
 *
 * <p>Ground packs reuse the existing aircraft bindings with a dedicated ground meaning:
 * {@code W} is the forward throttle, {@code Space} is the foot brake, {@code S} is the foot
 * brake while moving forward and automatically transitions to reverse once stopped,
 * {@code A}/{@code D} steer, and {@code Left Shift} is the dedicated drift handbrake. Pressing
 * forward and reverse together is the "both pedals" emergency brake instead of two competing
 * throttle values.</p>
 *
 * <p>The server's {@code GroundPhysicsSolver} implements {@code S} as
 * {@code throttle < -0.05 && !brakePedal}: sending a negative throttle with {@code brake=true}
 * would stop in the braking branch and never enter reverse, so a plain {@code S} press must always
 * produce {@code brake=false}. {@code Space} is an independent brake bit and may be combined with
 * {@code W} for launch-control charging; it never adds forward throttle.</p>
 */
public final class GroundControlMapper {
    /** One ground control sample; {@code steer} keeps the platform's left-positive convention. */
    public record Controls(float throttle, float steer, boolean brake, boolean handbrake) {
    }

    private GroundControlMapper() {
    }

    /**
     * Maps the raw key state.
     *
     * @param forward   {@code W}
     * @param brake     {@code Space} dedicated foot brake
     * @param reverse   {@code S} brake/reverse pedal
     * @param left      {@code A}
     * @param right     {@code D}
     * @param handbrake {@code Left Shift} dedicated drift handbrake
     */
    public static Controls map(boolean forward, boolean brake, boolean reverse,
                               boolean left, boolean right, boolean handbrake) {
        float throttle;
        boolean brakePedal = brake;
        if (forward && reverse) {
            // Both pedals pressed at once: an emergency brake, never two competing throttles.
            throttle = 0f;
            brakePedal = true;
        } else if (forward) {
            // Space may stay held at a standstill for launch-control charging; it must not add
            // thrust, so the brake bit stays independent from the forward throttle.
            throttle = 1f;
        } else if (reverse) {
            throttle = -1f;
        } else {
            throttle = 0f;
        }
        float steer = 0f;
        if (left) {
            steer += 1f;
        }
        if (right) {
            steer -= 1f;
        }
        return new Controls(throttle, steer, brakePedal, handbrake);
    }

    /** Ground vehicles use {@code G} for the horn instead of the landing-gear toggle. */
    public static boolean hornInsteadOfGear(boolean groundVehicle) {
        return groundVehicle;
    }
}