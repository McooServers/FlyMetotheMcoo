package dev.flymetothemcoo.api;

import java.util.Objects;
import java.util.UUID;

/**
 * Immutable server-side vehicle-destroyed lifecycle event (API 1.10).
 *
 * <p>The platform dispatches exactly one event when a piloted vehicle crosses into the destroyed
 * durability range (at or below 1% of maximum health), when a submerged {@code GROUND} vehicle is
 * destroyed by water intrusion, and when a vehicle-to-vehicle collision destroys a parked or
 * third-party vehicle without a driver. Dispatch is independent of the optional chat broadcast
 * configuration switch.</p>
 *
 * <p>This class is a {@code final class} rather than a record so future minor versions can add
 * accessors without breaking binary compatibility.</p>
 *
 * @since 1.10
 */
public final class VehicleDestroyedEvent {
    private final String instanceId;
    private final String definitionId;
    private final String vehicleName;
    private final UUID ownerUuid;
    private final UUID pilotUuid;
    private final String pilotName;
    private final boolean underwater;

    /**
     * Creates an immutable vehicle-destroyed event.
     *
     * @param instanceId  server-issued vehicle instance UUID string; {@code null} becomes {@code ""}
     * @param definitionId vehicle pack definition id; {@code null} becomes {@code ""}
     * @param vehicleName localized or fallback display name; {@code null} becomes {@code ""}
     * @param ownerUuid   owner player UUID, or {@code null} when unknown
     * @param pilotUuid   pilot player UUID, or {@code null} when the wreck was not piloted
     * @param pilotName   pilot display name; {@code null} becomes {@code ""}
     * @param underwater  whether the destruction was caused by water intrusion
     * @since 1.10
     */
    public VehicleDestroyedEvent(String instanceId, String definitionId, String vehicleName,
                                 UUID ownerUuid, UUID pilotUuid, String pilotName,
                                 boolean underwater) {
        this.instanceId = instanceId == null ? "" : instanceId;
        this.definitionId = definitionId == null ? "" : definitionId;
        this.vehicleName = vehicleName == null ? "" : vehicleName;
        this.ownerUuid = ownerUuid;
        this.pilotUuid = pilotUuid;
        this.pilotName = pilotName == null ? "" : pilotName;
        this.underwater = underwater;
    }

    /** {@return server-issued vehicle instance id, never {@code null}} */
    public String instanceId() {
        return instanceId;
    }

    /** {@return vehicle pack definition id, never {@code null}} */
    public String definitionId() {
        return definitionId;
    }

    /** {@return localized or fallback vehicle display name, never {@code null}} */
    public String vehicleName() {
        return vehicleName;
    }

    /** {@return the owner player UUID, or {@code null} when unknown} */
    public UUID ownerUuid() {
        return ownerUuid;
    }

    /** {@return the pilot player UUID, or {@code null} when the wreck was not piloted} */
    public UUID pilotUuid() {
        return pilotUuid;
    }

    /** {@return the pilot display name, never {@code null}} */
    public String pilotName() {
        return pilotName;
    }

    /** {@return true when the destruction was caused by water intrusion} */
    public boolean underwater() {
        return underwater;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof VehicleDestroyedEvent that)) {
            return false;
        }
        return underwater == that.underwater
                && instanceId.equals(that.instanceId)
                && definitionId.equals(that.definitionId)
                && vehicleName.equals(that.vehicleName)
                && Objects.equals(ownerUuid, that.ownerUuid)
                && Objects.equals(pilotUuid, that.pilotUuid)
                && pilotName.equals(that.pilotName);
    }

    @Override
    public int hashCode() {
        return Objects.hash(instanceId, definitionId, vehicleName, ownerUuid, pilotUuid,
                pilotName, underwater);
    }

    @Override
    public String toString() {
        return "VehicleDestroyedEvent{instanceId='" + instanceId + "', definitionId='"
                + definitionId + "', vehicleName='" + vehicleName + "', ownerUuid=" + ownerUuid
                + ", pilotUuid=" + pilotUuid + ", pilotName='" + pilotName + "', underwater="
                + underwater + "}";
    }
}
