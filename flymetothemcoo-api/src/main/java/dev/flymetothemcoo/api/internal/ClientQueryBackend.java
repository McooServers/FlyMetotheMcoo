package dev.flymetothemcoo.api.internal;

import dev.flymetothemcoo.api.AeroParams;
import dev.flymetothemcoo.api.AeroStatus;
import dev.flymetothemcoo.api.CameraFollowOptions;
import dev.flymetothemcoo.api.CameraOverrideHandle;
import dev.flymetothemcoo.api.EngineStatus;
import dev.flymetothemcoo.api.FlightControlCapabilities;
import dev.flymetothemcoo.api.GroundVehicleParams;
import dev.flymetothemcoo.api.GroundVehicleStatus;
import dev.flymetothemcoo.api.GroundWheelTelemetry;
import dev.flymetothemcoo.api.RotorStatus;
import dev.flymetothemcoo.api.ShipProgram;
import dev.flymetothemcoo.api.VehicleAppearance;
import dev.flymetothemcoo.api.VehicleAttitude;
import dev.flymetothemcoo.api.VehicleFlightParams;
import dev.flymetothemcoo.api.VehicleStatus;
import java.util.Optional;

/**
 * Client bridge implemented by the platform adapter.
 *
 * <p><strong>Internal platform hook, not part of the public modder API.</strong> The API facade
 * must remain usable (returning empty optionals) when no bridge is bound, for example in a
 * dedicated server JVM, before client initialization, or in plain unit tests.</p>
 */
public interface ClientQueryBackend {
    /**
     * {@return whether the current server negotiated the fixed-wing aero telemetry channel}
     * @since 1.12
     */
    default boolean aeroAvailable() { return false; }

    /**
     * {@return the local pilot's latest fixed-wing aero telemetry, if available}
     * @since 1.12
     */
    default Optional<AeroStatus> currentAeroStatus() { return Optional.empty(); }

    /**
     * {@return the tracked fixed-wing aero telemetry, if available}
     * @param instanceId server-issued vehicle instance UUID string
     * @since 1.12
     */
    default Optional<AeroStatus> aeroStatus(String instanceId) { return Optional.empty(); }

    /**
     * {@return the local pilot's latest fixed-wing envelope snapshot, if available}
     * @since 1.12
     */
    default Optional<AeroParams> currentAeroParams() { return Optional.empty(); }

    /**
     * {@return the tracked fixed-wing envelope snapshot, if available}
     * @param instanceId server-issued vehicle instance UUID string
     * @since 1.12
     */
    default Optional<AeroParams> aeroParams(String instanceId) { return Optional.empty(); }

    /**
     * {@return the latest pilot-only four-wheel sample for the given proxy entity, if available}
     *
     * @param entityId proxy entity id that carries the vehicle
     * @since 1.11
     */
    default Optional<GroundWheelTelemetry> groundWheelTelemetry(int entityId) { return Optional.empty(); }

    /**
     * {@return whether the current server negotiated the absolute collective channel}
     * @since 1.7
     */
    default boolean collectiveAvailable() { return false; }

    /**
     * Returns whether the connected server accepts optional ship coast frames.
     *
     * @return whether the connected server accepts optional ship coast frames
     * @since 1.12
     */
    default boolean shipCoastAvailable() { return false; }

    /**
     * {@return the tracked rotor telemetry, if available}
     * @param instanceId server-issued vehicle instance UUID string
     * @since 1.7
     */
    default Optional<RotorStatus> rotorStatus(String instanceId) { return Optional.empty(); }
    /**
     * {@return the tracked ship procedure, if available}
     *
     * @param id server-issued vehicle instance UUID string
     * @since 1.6
     */
    default Optional<ShipProgram> shipProgram(String id) { return Optional.empty(); }

    /**
     * {@return the tracked engine visual telemetry, if available}
     *
     * @param instanceId server-issued vehicle instance UUID string
     * @since 1.4
     */
    default Optional<EngineStatus> engineStatus(String instanceId) {
        return Optional.empty();
    }
    /** {@return the local client player's current vehicle attitude, if available} */
    Optional<VehicleAttitude> currentVehicleAttitude();

    /**
     * {@return the tracked attitude, if available}
     * @param instanceId server-issued UUID string
     */
    Optional<VehicleAttitude> vehicleAttitude(String instanceId);

    /** {@return the local client player's current flight parameters, if available} */
    Optional<VehicleFlightParams> currentVehicleFlightParams();

    /**
     * {@return the tracked flight parameters, if available}
     * @param instanceId server-issued UUID string
     */
    Optional<VehicleFlightParams> vehicleFlightParams(String instanceId);

    /** {@return pilot-only status on the client replay clock} */
    default Optional<VehicleStatus> currentVehicleStatus() {
        return Optional.empty();
    }

    /**
     * Changes the session visibility of the numeric HUD only.
     * @param visible whether the panel may render for this pilot session
     */
    default void setVehicleHudPanelVisible(boolean visible) {
    }

    /** {@return capabilities for the active pilot session} */
    default Optional<FlightControlCapabilities> currentControlCapabilities() {
        return Optional.empty();
    }

    /**
     * {@return a provisional request for the provider currently being sampled}
     * @param ownerId add-on identifier
     * @param instanceId server-issued UUID string
     * @param options temporary camera settings
     */
    default Optional<CameraOverrideHandle> requestCameraOverride(
            String ownerId, String instanceId, CameraFollowOptions options) {
        return Optional.empty();
    }

    /**
     * {@return the local pilot's ground telemetry, if available}
     * @since 1.3
     */
    default Optional<GroundVehicleStatus> currentGroundStatus() {
        return Optional.empty();
    }

    /**
     * {@return the tracked ground telemetry, if available}
     * @param instanceId server-issued UUID string
     * @since 1.3
     */
    default Optional<GroundVehicleStatus> groundStatus(String instanceId) {
        return Optional.empty();
    }

    /**
     * {@return the local pilot's ground envelope parameters, if available}
     * @since 1.3
     */
    default Optional<GroundVehicleParams> currentGroundParams() {
        return Optional.empty();
    }

    /**
     * {@return the tracked ground envelope parameters, if available}
     * @param instanceId server-issued UUID string
     * @since 1.3
     */
    default Optional<GroundVehicleParams> groundParams(String instanceId) {
        return Optional.empty();
    }

    /**
     * {@return the local pilot's persisted appearance snapshot, if available}
     * @since 1.10
     */
    default Optional<VehicleAppearance> currentVehicleAppearance() {
        return Optional.empty();
    }

    /**
     * {@return the tracked appearance of one instance, if available}
     * @param instanceId server-issued vehicle instance UUID string
     * @since 1.10
     */
    default Optional<VehicleAppearance> vehicleAppearance(String instanceId) {
        return Optional.empty();
    }

    /**
     * {@return the local player's "hide other players' custom lights" preference}
     * @since 1.10
     */
    default boolean otherCustomLightsHidden() {
        return false;
    }

    /**
     * Requests a server-authoritative toggle of the current GROUND vehicle's ambient light.
     *
     * @return {@code true} when the request was handed to the network layer
     * @since 1.10
     */
    default boolean toggleCurrentAmbientLight() {
        return false;
    }

    /**
     * Requests a server-authoritative toggle of the current AIR vehicle's smoke trail.
     *
     * @return {@code true} when the request was handed to the network layer
     * @since 1.10
     */
    default boolean toggleCurrentSmokeTrail() {
        return false;
    }
}
