package dev.flymetothemcoo.core.net;

/**
 * Wire-level integer constants shared by the pure-Java server logic ({@code VehicleControlBuffer},
 * {@code VehicleRequestGate}) and the adapter protocol surface.
 *
 * <p>Values are frozen: {@code VehicleProtocol} re-exports the same values with the same public
 * visibility, so compiled payloads and legacy clients keep decoding identically.</p>
 */
public final class ProtocolConstants {
    /** GUI action: refuel one vehicle instance. */
    public static final int ACTION_REFUEL = 5;

    /** Negotiated feature bit: the client may send full control-axis frames. */
    public static final int FEATURE_CONTROL_AXES = 1 << 6;
    /** Negotiated feature bit: body-axis frames are interpreted as body-relative. */
    public static final int FEATURE_BODY_AXES = 1 << 7;
    /** Negotiated feature bit: rotor-axis frames are allowed (helicopters). */
    public static final int FEATURE_ROTOR_AXES = 1 << 8;
    /** Negotiated feature bit: native spaceship axes are allowed. */
    public static final int FEATURE_SPACESHIP_AXES = 1 << 9;
    /** Negotiated feature bit: the server sends fixed-wing aero telemetry frames. */
    public static final int FEATURE_AERO_TELEMETRY = 1 << 10;

    private ProtocolConstants() {
    }
}
