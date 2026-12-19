package dev.flymetothemcoo.api;

/**
 * Control sink for a {@link GroundControlProvider}.
 *
 * <p>The sink is valid only during {@link GroundControlProvider#sample}. Do not retain it across
 * ticks. The platform clamps every axis to {@code [-1, 1]}, converts non-finite values to zero and
 * sends the result as a server-authoritative ground control frame; the server's ground physics
 * solver still decides the actual motion.</p>
 *
 * @since 1.3
 */
public interface GroundInputSink {
    /** Stage normalized offsets for AWD split, power lock and coast lock. @since 1.10 */
    default boolean setDifferential(Differential offsets) { return false; }
    /**
     * Stages independent foot brake pressure alongside positive drift throttle. False on older
     * hosts or when the connection did not negotiate the optional pedal frame.
     *
     * <p>The value is applied only when the same sample also calls {@link #requestDrift()}; call
     * order inside one sample does not matter.</p>
     *
     * @param pressure brake pressure in {@code [0, 1]}; clamped, non-finite is rejected
     * @return true if the host can transmit pedal pressure and the value was staged
     * @since 1.5
     */
    default boolean setBrakePressure(float pressure) { return false; }
    /**
     * Stages zero-sum handling tuning for the active ground vehicle. The server validates every
     * axis in {@code [-1, 1]} and applies balanced trade-offs relative to the pack defaults without
     * mutating the vehicle definition. Returns {@code false} when the connected server does not
     * support the optional tuning channel.
     *
     * @param tuning requested tuning snapshot; {@code null} resets to {@link GroundTuning#STOCK}
     * @return true if the host can transmit ground tuning and the snapshot was staged
     * @since 1.8
     */
    default boolean setTuning(GroundTuning tuning) { return false; }

    /**
     * Request dynamic grip for this sample. Returns false on a legacy connection.
     *
     * @return true if drift driving is available and requested for this sample
     * @since 1.5
     */
    default boolean requestDrift() { return false; }
    /**
     * Stages one normalized ground input for this tick.
     *
     * @param throttle signed throttle in {@code [-1, 1]}: positive drives forward, negative
     *                 brakes or reverses; clamped, non-finite becomes zero
     * @param steer    signed steering in {@code [-1, 1]}: positive turns left ({@code A}),
     *                 negative turns right ({@code D}); clamped, non-finite becomes zero
     * @param brake    foot brake pedal
     * @param handbrake handbrake/drift/original-launch-charge input ({@code Left Shift})
     */
    void set(float throttle, float steer, boolean brake, boolean handbrake);

    /**
     * Requests one horn cue for this tick. The server still validates the pilot and applies its
     * eight-tick cooldown.
     */
    default void triggerHorn() {
    }

    /**
     * Requests the rev-throttle state for this tick. The platform still requires a pack
     * {@code sound.loop_profile.rev} binding and applies {@code GroundRevTrigger} shaping.
     *
     * @param revving whether the provider wants the rev voice active
     */
    default void setRevving(boolean revving) {
    }
}
