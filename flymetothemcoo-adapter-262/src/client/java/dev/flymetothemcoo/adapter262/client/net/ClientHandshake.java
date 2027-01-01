package dev.flymetothemcoo.adapter262.client.net;

import dev.flymetothemcoo.adapter262.client.compat.McooFlightSimCompat;
import dev.flymetothemcoo.adapter262.client.hiore.HiOreSupport;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.HelloReason;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.ServerHelloAckPayload;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Client-side v4 handshake state machine ({@code VEHICLE_PACK_SPEC.md} §6.3).
 *
 * <p>On join the client sends {@code ClientHelloPayload} and retries at 1 Hz up to 10 times while
 * no {@code ServerHelloAckPayload} arrives. A rejection (protocol mismatch / server disabled) or a
 * timeout against a vanilla or legacy server disables vehicle C2S and GUI gracefully; normal
 * vanilla play is never interrupted.</p>
 */
public final class ClientHandshake {
    public enum State {
        IDLE,
        PENDING,
        OPERATIONAL,
        REJECTED,
        LEGACY,
        TIMED_OUT,
        UNAVAILABLE
    }

    public static final int MAX_HELLO_ATTEMPTS = 10;
    private static final int RETRY_INTERVAL_TICKS = 20;
    private static final Logger LOGGER = LoggerFactory.getLogger(FlyMeToTheMcoo.MOD_ID + "/handshake");

    private static volatile State state = State.IDLE;
    private static volatile String serverCacheKey = "";
    private static volatile int features;
    private static volatile int capabilities;
    private static int attempts;
    private static int retryCooldownTicks;
    private static boolean terminalLogged;

    private ClientHandshake() {
    }

    public static void begin() {
        state = State.PENDING;
        serverCacheKey = "";
        features = 0;
        attempts = 0;
        retryCooldownTicks = 0;
        terminalLogged = false;
        capabilities = computeCapabilities();
        LOGGER.info("[handshake] begin protocol={} capabilities={}", FlyMeToTheMcoo.PROTOCOL_VERSION,
                capabilities);
    }

    public static void reset() {
        state = State.IDLE;
        serverCacheKey = "";
        features = 0;
        capabilities = 0;
        attempts = 0;
        retryCooldownTicks = 0;
        terminalLogged = false;
    }

    private static int computeCapabilities() {
        int caps = VehicleProtocol.CAPABILITY_HAS_HUD | VehicleProtocol.CAPABILITY_CONTROL_AXES
                | VehicleProtocol.CAPABILITY_BODY_AXES | VehicleProtocol.CAPABILITY_ROTOR_AXES
                | VehicleProtocol.CAPABILITY_SPACESHIP_AXES
                | VehicleProtocol.CAPABILITY_AERO_TELEMETRY
                | VehicleProtocol.CAPABILITY_AFTERBURNER_KEY;
        if (HiOreSupport.isAvailable()) {
            caps |= VehicleProtocol.CAPABILITY_HAS_HIORE | VehicleProtocol.CAPABILITY_HAS_GUI;
        }
        // Any registered flight-sim provider now activates the capability, not only one mod id.
        if (McooFlightSimCompat.isAvailable()) {
            caps |= VehicleProtocol.CAPABILITY_HAS_FLIGHT_SIM;
        }
        return caps;
    }

    /** @return true when this tick should send another hello attempt. */
    public static boolean dueForHello() {
        if (state != State.PENDING) {
            return false;
        }
        if (retryCooldownTicks > 0) {
            retryCooldownTicks--;
            return false;
        }
        if (attempts >= MAX_HELLO_ATTEMPTS) {
            state = State.TIMED_OUT;
            logTerminal("timed out waiting for ServerHelloAck after " + attempts + " attempts");
            return false;
        }
        return true;
    }

    public static void markAttemptSent() {
        attempts++;
        retryCooldownTicks = RETRY_INTERVAL_TICKS;
    }

    /** Server does not know the v4 hello identifier (vanilla or legacy); stop spamming quickly. */
    public static void markUnavailableAttempt() {
        attempts++;
        retryCooldownTicks = RETRY_INTERVAL_TICKS;
        if (attempts >= 3) {
            state = State.UNAVAILABLE;
            logTerminal("server does not expose the v4 handshake (vanilla or legacy server)");
        }
    }

    public static void accept(ServerHelloAckPayload ack) {
        if (ack == null || state == State.IDLE) {
            return;
        }
        if (ack.accepted() && FlyMeToTheMcoo.PROTOCOL_VERSION.equals(ack.serverProtocolVersion())) {
            state = State.OPERATIONAL;
            serverCacheKey = ack.serverCacheKey() == null ? "" : ack.serverCacheKey();
            features = ack.features();
            LOGGER.info("[handshake] accepted serverProtocol={} cacheKey={} features={}",
                    ack.serverProtocolVersion(), serverCacheKey, features);
        } else {
            state = State.REJECTED;
            features = 0;
            HelloReason reason = ack.accepted() ? HelloReason.PROTOCOL_MISMATCH
                    : ack.reason() == null ? HelloReason.SERVER_DISABLED : ack.reason();
            logTerminal("rejected by server reason=" + reason + " serverProtocol="
                    + ack.serverProtocolVersion());
        }
    }

    public static void markLegacyServer(String payloadName) {
        if (state == State.PENDING) {
            state = State.LEGACY;
        }
        logTerminal("legacy v2 payload received (" + payloadName + "); v2 servers are read-only");
    }

    private static void logTerminal(String detail) {
        if (!terminalLogged) {
            terminalLogged = true;
            LOGGER.warn("event=protocol.disabled detail={} (vehicle C2S/GUI disabled; vanilla play "
                    + "continues)", detail);
        }
    }

    public static boolean isOperational() {
        return state == State.OPERATIONAL;
    }

    /** The caller also checks Fabric channel availability and the current vehicle's limits. */
    public static boolean controlAxesNegotiated() {
        return isOperational() && (capabilities & VehicleProtocol.CAPABILITY_CONTROL_AXES) != 0
                && (features & VehicleProtocol.FEATURE_CONTROL_AXES) != 0;
    }

    public static boolean bodyAxesNegotiated() {
        return controlAxesNegotiated() && (capabilities & VehicleProtocol.CAPABILITY_BODY_AXES) != 0
                && (features & VehicleProtocol.FEATURE_BODY_AXES) != 0;
    }

    public static boolean rotorAxesNegotiated() {
        return controlAxesNegotiated() && (capabilities & VehicleProtocol.CAPABILITY_ROTOR_AXES) != 0
                && (features & VehicleProtocol.FEATURE_ROTOR_AXES) != 0;
    }

    public static boolean spaceshipAxesNegotiated() {
        return controlAxesNegotiated() && (capabilities & VehicleProtocol.CAPABILITY_SPACESHIP_AXES) != 0
                && (features & VehicleProtocol.FEATURE_SPACESHIP_AXES) != 0;
    }

    /**
     * The server acknowledged the optional fixed-wing aero telemetry channel.
     *
     * <p>Aero telemetry is server-to-client only; there is no meaningful
     * {@code ClientPlayNetworking.canSend} probe for an S2C payload. The Hello/Ack feature bit is
     * the authoritative negotiation result, so a stale or vanilla server can never make the client
     * believe instruments are live.</p>
     *
     * @return true when the connection is operational and the server advertised the channel
     * @since 1.12
     */
    public static boolean aeroTelemetryNegotiated() {
        return isOperational() && (features & VehicleProtocol.FEATURE_AERO_TELEMETRY) != 0;
    }

    public static State state() {
        return state;
    }

    public static String serverCacheKey() {
        return serverCacheKey;
    }

    public static int features() {
        return features;
    }

    public static int capabilities() {
        return capabilities;
    }

    public static int attempts() {
        return attempts;
    }
}
