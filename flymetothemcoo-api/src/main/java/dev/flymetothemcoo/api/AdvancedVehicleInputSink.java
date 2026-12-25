package dev.flymetothemcoo.api;

/**
 * Optional three-axis channel. Only offered to {@link FlightSimControlProvider#sample} when
 * {@link FlightControlCapabilities#independentAxes()} is true. Never retain the sink.
 *
 * @since 1.1
 */
public interface AdvancedVehicleInputSink extends VehicleInputSink {
    /**
     * Stages one input for this tick. All axes are finite, normalized to [-1, 1]. A non-finite
     * value invalidates the sample. Angular inputs command independent rates in the air, zero
     * commands no rotation. Wind, ground protection and server limits still apply.
     *
     * @param throttle airplane power change (zero holds, negative brakes), or signed rotor
     *                 collective (positive climbs, zero adds no vertical thrust)
     * @param yaw positive turns right, increasing Minecraft yaw
     * @param pitch positive lowers the nose
     * @param roll positive banks right, independent of yaw
     * @param brake full airplane brake, ignored by rotor profiles
     */
    void setAxes(float throttle, float yaw, float pitch, float roll, boolean brake);

    /**
     * Stages helicopter body rates and independent heading-relative translation.
     * Lateral input ranges from full left (-1) to full right (+1). The platform
     * can apply this optional path when helicopter capabilities advertise continuous pitch.
     *
     * @param throttle normalized collective input
     * @param yaw normalized body yaw input, positive to the right
     * @param pitch normalized body pitch input, positive nose down
     * @param roll normalized body roll input, positive right-wing down
     * @param lateral normalized heading-relative strafe input
     */
    default void setRotorAxes(float throttle, float yaw, float pitch, float roll, float lateral) {
        setAxes(throttle, yaw, pitch, roll, false);
    }

    /**
     * Stages the absolute-collective helicopter frame. Unlike {@link #setRotorAxes} whose throttle
     * is a signed command (positive climbs, negative descends, zero adds no vertical thrust),
     * {@code collective} is an absolute {@code [0, 1]} blade-pitch request: {@code 0} adds no
     * vertical thrust and {@code 1} requests full collective. The platform only uses the absolute
     * channel when the server negotiated {@code FlyMeApi.collectiveAvailable()}; otherwise the
     * provider should fall back to {@link #setRotorAxes}.
     *
     * <p>All values are finite and clamped to their documented range. A non-finite value
     * invalidates the sample. The server remains authoritative and still applies governor,
     * fuel, speed and attitude limits.</p>
     *
     * @param collective absolute collective, {@code 0} to {@code 1}
     * @param yaw        normalized body yaw input, positive to the right
     * @param pitch      normalized body pitch input, positive nose down
     * @param roll       normalized body roll input, positive right-wing down
     * @since 1.7
     */
    default void setCollectiveAxes(float collective, float yaw, float pitch, float roll) {
        setRotorAxes(collective,yaw,pitch,roll,0);
    }

    /**
     * Stages independent spaceship rotation and body-relative thrust on all three axes.
     *
     * @param vertical normalized lift towards the ship roof when airborne, world up for takeoff
     * @param yaw normalized body yaw input, positive to the right
     * @param pitch normalized body pitch input, positive nose down
     * @param roll normalized body roll input, positive right-wing down
     * @param longitudinal signed fore-aft thrust
     * @param strafe signed rightward thrust
     */
    default void setSpaceshipAxes(float vertical, float yaw, float pitch, float roll, float longitudinal, float strafe) {
        setAxes(vertical, yaw, pitch, roll, false);
    }

    /**
     * Requests temporary spaceship boost after staging spaceship axes for this tick. The server
     * still applies pack limits and fuel checks.
     *
     * @since 1.6
     */
    default void boostSpaceship() {}

    /**
     * Request inertial coast after staging zero translation and body rates on a ship.
     * Repeat each tick while held. Check {@link FlyMeApi#shipCoastAvailable()} first.
     * Rotation remains active. Server collision, fuel and altitude rules still apply.
     */
    default void coastSpaceship() {}

    /**
     * After {@link #setSpaceshipAxes}, requests continued flight when the hull contacts a surface
     * for this frame. The request only brakes the penetrating velocity component; normal landing
     * behaviour resumes when it is omitted.
     *
     * @since 1.6
     */
    default void retainShipFlight() {}

    /**
     * Reports the visual procedure state after setting ship axes for this tick. The snapshot is
     * telemetry only and never grants control.
     *
     * @param program current procedure snapshot, or {@code null} to report no procedure
     * @since 1.6
     */
    default void setShipProgram(ShipProgram program) {}
}
