package dev.flymetothemcoo.core;

import dev.flymetothemcoo.core.actuator.ActuatorConfig;
import dev.flymetothemcoo.core.actuator.ActuatorFlags;
import dev.flymetothemcoo.core.appearance.VehicleAppearance;
import dev.flymetothemcoo.core.physics.AirAdvancedAxes;
import dev.flymetothemcoo.core.physics.AirPhysicsSolver;
import dev.flymetothemcoo.core.physics.VehicleTuning;
import java.util.UUID;

public final class VehicleInstance {
    private final UUID instanceId;
    private final String definitionId;
    private final UUID owner;
    private float health;
    private float fuel;
    private String dimension;
    private double x;
    private double y;
    private double z;
    private float yaw;
    private float pitch;
    private InstanceState state;
    private final VehicleInstanceToggles toggles;
    private final VehicleInstanceStats stats;
    private boolean actuatorDefaultsPending;
    private int actuatorFlags;
    private long lastUsedAt;
    private VehicleTuning tuning;
    private VehicleAppearance appearance;

    public VehicleInstance(UUID instanceId, String definitionId, UUID owner, float health, float fuel,
                           String dimension, double x, double y, double z, float yaw, float pitch,
                           InstanceState state) {
        this(instanceId, definitionId, owner, health, fuel, dimension, x, y, z, yaw, pitch, state,
                new VehicleInstanceToggles(), new VehicleInstanceStats(), 0L);
    }

    public VehicleInstance(UUID instanceId, String definitionId, UUID owner, float health, float fuel,
                           String dimension, double x, double y, double z, float yaw, float pitch,
                           InstanceState state, VehicleInstanceToggles toggles,
                           VehicleInstanceStats stats, long lastUsedAt) {
        this(instanceId, definitionId, owner, health, fuel, dimension, x, y, z, yaw, pitch, state,
                toggles, stats, lastUsedAt, ActuatorFlags.DEFAULT_FLAGS, true, VehicleTuning.STOCK);
    }

    /** Full constructor for callers that already know the persisted actuator bit layout. */
    public VehicleInstance(UUID instanceId, String definitionId, UUID owner, float health, float fuel,
                           String dimension, double x, double y, double z, float yaw, float pitch,
                           InstanceState state, VehicleInstanceToggles toggles,
                           VehicleInstanceStats stats, long lastUsedAt, int actuatorFlags) {
        this(instanceId, definitionId, owner, health, fuel, dimension, x, y, z, yaw, pitch, state,
                toggles, stats, lastUsedAt, actuatorFlags, false, VehicleTuning.STOCK);
    }

    /** Full constructor with a persisted tuning profile. */
    public VehicleInstance(UUID instanceId, String definitionId, UUID owner, float health, float fuel,
                           String dimension, double x, double y, double z, float yaw, float pitch,
                           InstanceState state, VehicleInstanceToggles toggles,
                           VehicleInstanceStats stats, long lastUsedAt, int actuatorFlags,
                           VehicleTuning tuning) {
        this(instanceId, definitionId, owner, health, fuel, dimension, x, y, z, yaw, pitch, state,
                toggles, stats, lastUsedAt, actuatorFlags, false, tuning);
    }

    /** Legacy constructor that still waits for the pack's actuator defaults on first load. */
    public VehicleInstance(UUID instanceId, String definitionId, UUID owner, float health, float fuel,
                           String dimension, double x, double y, double z, float yaw, float pitch,
                           InstanceState state, VehicleInstanceToggles toggles,
                           VehicleInstanceStats stats, long lastUsedAt, VehicleTuning tuning) {
        this(instanceId, definitionId, owner, health, fuel, dimension, x, y, z, yaw, pitch, state,
                toggles, stats, lastUsedAt, ActuatorFlags.DEFAULT_FLAGS, true, tuning);
    }

    private VehicleInstance(UUID instanceId, String definitionId, UUID owner, float health,
                            float fuel, String dimension, double x, double y, double z, float yaw,
                            float pitch, InstanceState state, VehicleInstanceToggles toggles,
                            VehicleInstanceStats stats, long lastUsedAt, int actuatorFlags,
                            boolean actuatorDefaultsPending, VehicleTuning tuning) {
        this.instanceId = instanceId;
        this.definitionId = definitionId;
        this.owner = owner;
        this.health = health;
        this.fuel = fuel;
        this.dimension = dimension;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
        this.state = state == null ? InstanceState.STORED : state;
        this.toggles = toggles == null ? new VehicleInstanceToggles() : toggles;
        this.stats = stats == null ? new VehicleInstanceStats() : stats;
        this.actuatorFlags = actuatorFlags & ActuatorFlags.KNOWN_MASK;
        this.actuatorDefaultsPending = actuatorDefaultsPending;
        this.lastUsedAt = Math.max(0L, lastUsedAt);
        this.tuning = tuning == null ? VehicleTuning.STOCK : tuning;
        this.appearance = VehicleAppearance.DEFAULT;
    }

    public static VehicleInstance create(String definitionId, UUID owner, float maxHealth, float fuel,
                                         String dimension, double x, double y, double z) {
        return new VehicleInstance(UUID.randomUUID(), definitionId, owner, maxHealth, fuel, dimension,
                x, y, z, 0f, 0f, InstanceState.STORED);
    }

    /** Creates an instance whose initial actuator bits already match the definition defaults. */
    public static VehicleInstance create(String definitionId, UUID owner, float maxHealth, float fuel,
                                         String dimension, double x, double y, double z,
                                         ActuatorConfig actuators) {
        ActuatorConfig config = actuators == null ? ActuatorConfig.NONE : actuators;
        return new VehicleInstance(UUID.randomUUID(), definitionId, owner, maxHealth, fuel, dimension,
                x, y, z, 0f, 0f, InstanceState.STORED, new VehicleInstanceToggles(),
                new VehicleInstanceStats(), 0L, ActuatorFlags.defaultFlags(config));
    }

    public UUID instanceId() {
        return instanceId;
    }

    public String definitionId() {
        return definitionId;
    }

    public UUID owner() {
        return owner;
    }

    public float health() {
        return health;
    }

    /**
     * Sets health and, for an {@code ACTIVE_DISABLED} instance, restores {@code ACTIVE} as soon as
     * the value is positive again (P6-13 repair / {@code /fmtm restore} contract). {@code STORED}
     * instances deliberately never auto-summon, and a zero-health write keeps the disabled state.
     */
    public void setHealth(float health) {
        this.health = health;
        if (state == InstanceState.ACTIVE_DISABLED && health > 0f) {
            state = InstanceState.ACTIVE;
        }
    }

    public float fuel() {
        return fuel;
    }

    public void setFuel(float fuel) {
        this.fuel = fuel;
    }

    public String dimension() {
        return dimension;
    }

    public void setDimension(String dimension) {
        this.dimension = dimension;
    }

    public double x() {
        return x;
    }

    public double y() {
        return y;
    }

    public double z() {
        return z;
    }

    public void setPosition(double x, double y, double z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public float yaw() {
        return yaw;
    }

    public float pitch() {
        return pitch;
    }

    public void setRotation(float yaw, float pitch) {
        this.yaw = yaw;
        this.pitch = pitch;
    }

    public InstanceState state() {
        return state;
    }

    public void setState(InstanceState state) {
        this.state = state;
    }

    public VehicleInstanceToggles toggles() {
        return toggles;
    }

    public VehicleInstanceStats stats() {
        return stats;
    }

    public long lastUsedAt() {
        return lastUsedAt;
    }

    public void setLastUsedAt(long epochMillis) {
        if (epochMillis > lastUsedAt) {
            lastUsedAt = epochMillis;
        }
    }

    public void touch(long epochMillis) {
        setLastUsedAt(epochMillis);
    }

    /** @return the per-instance ground tuning; never null, defaults to {@link VehicleTuning#STOCK} */
    public VehicleTuning tuning() {
        return tuning;
    }

    /**
     * Overwrites the per-instance tuning.
     *
     * @return true when the value changed and the store should be marked dirty
     */
    public boolean setTuning(VehicleTuning tuning) {
        VehicleTuning next = tuning == null ? VehicleTuning.STOCK : tuning;
        if (next.equals(this.tuning)) {
            return false;
        }
        this.tuning = next;
        return true;
    }

    /**
     * Re-applies definition capability invariants after a pack load or hot reload: non-tunable
     * definitions lose every tuning axis, GROUND vehicles clamp to the current
     * {@code ground.tuning_bounds} and drivetrain capabilities, and AIR vehicles clamp the five
     * base axes to {@code physics.tuning_bounds} while zeroing all three differential axes.
     * Fixed-wing airplanes additionally keep their twelve advanced axes in slots {@code 0..11} of
     * the shared carrier; every other air profile zeroes all advanced slots.
     *
     * @return true when the stored tuning changed and the caller should persist the instance
     */
    public boolean sanitizeTuning(VehicleDefinition definition) {
        if (definition == null) {
            return setTuning(VehicleTuning.STOCK);
        }
        VehicleTuning sanitized;
        if (definition.isGround()) {
            if (definition.groundPhysics() == null) {
                sanitized = VehicleTuning.STOCK;
            } else {
                sanitized = tuning.clampTo(definition.groundPhysics().tuningBounds(),
                        definition.groundPhysics().drivetrain());
            }
        } else {
            String profile = AirPhysicsSolver.normalizeFlightProfile(definition.flightProfile());
            if (VehicleDefinition.FLIGHT_PROFILE_AIRPLANE.equals(profile)) {
                VehicleTuning clamped = tuning.clampTo(definition.airTuningBounds(), null);
                sanitized = new VehicleTuning(clamped.gearRatio(), clamped.driftBalance(),
                        clamped.brakeBias(), clamped.suspension(), clamped.steeringRatio(),
                        0f, 0f, 0f, clamped.presetName(),
                        AirAdvancedAxes.fromGroundAxes(tuning.advanced()).toGroundAxes());
            } else {
                sanitized = tuning.withoutAdvanced().clampTo(definition.airTuningBounds(), null);
            }
        }
        return setTuning(sanitized);
    }

    public int actuatorFlags() {
        return actuatorFlags;
    }

    public void setActuatorFlags(int flags) {
        this.actuatorFlags = flags & ActuatorFlags.KNOWN_MASK;
        this.actuatorDefaultsPending = false;
    }

    /** @return the persisted visual appearance; never null, defaults to factory colors */
    public VehicleAppearance appearance() {
        return appearance;
    }

    public void setAppearance(VehicleAppearance appearance) {
        this.appearance = appearance == null ? VehicleAppearance.DEFAULT : appearance;
    }

    /**
     * Re-applies definition capability invariants after a pack load or reload: a GROUND vehicle
     * can never keep the AIR-only performance smoke enabled.
     *
     * @return true when the appearance changed and the caller should persist the instance
     */
    public boolean sanitizeAppearance(VehicleType type) {
        VehicleAppearance sanitized = appearance.sanitize(type);
        if (sanitized.equals(appearance)) {
            return false;
        }
        appearance = sanitized;
        return true;
    }

    public boolean isDoorOpen(int index) {
        return ActuatorFlags.isDoorOpen(actuatorFlags, index);
    }

    public void setDoorOpen(int index, boolean open) {
        actuatorFlags = ActuatorFlags.setDoorOpen(actuatorFlags, index, open);
        actuatorDefaultsPending = false;
    }

    public void closeAllDoors() {
        actuatorFlags = ActuatorFlags.closeAllDoors(actuatorFlags);
        actuatorDefaultsPending = false;
    }

    public boolean lightsOn() {
        return ActuatorFlags.lightsOn(actuatorFlags);
    }

    public void setLightsOn(boolean on) {
        actuatorFlags = ActuatorFlags.setLightsOn(actuatorFlags, on);
        actuatorDefaultsPending = false;
    }

    public boolean gearDeployed() {
        return ActuatorFlags.gearDeployed(actuatorFlags);
    }

    public void setGearDeployed(boolean deployed) {
        actuatorFlags = ActuatorFlags.setGearDeployed(actuatorFlags, deployed);
        actuatorDefaultsPending = false;
    }

    /**
     * Applies pack defaults once (legacy saves and legacy constructors) and then strips bits for
     * features the current definition does not expose.
     *
     * @return true when the persisted bit set changed
     */
    public boolean applyActuatorConfiguration(ActuatorConfig config) {
        boolean changed = false;
        if (actuatorDefaultsPending) {
            actuatorDefaultsPending = false;
            int defaults = ActuatorFlags.defaultFlags(config);
            if (defaults != actuatorFlags) {
                actuatorFlags = defaults;
                changed = true;
            }
        }
        int sanitized = ActuatorFlags.sanitize(actuatorFlags, config);
        if (sanitized != actuatorFlags) {
            actuatorFlags = sanitized;
            changed = true;
        }
        return changed;
    }

    /**
     * Forces definition-capability invariants on the persisted toggle set:
     * {@code GROUND} never keeps {@code flightSimulator}, and a definition without afterburner
     * support never keeps {@code afterburner}.
     *
     * @return true when a toggle changed and the store should be marked dirty.
     */
    public boolean applyToggleCapabilities(VehicleDefinition definition) {
        boolean afterburnerSupported = definition != null && definition.afterburner().enabled();
        boolean flightSimulatorSupported = definition != null
                && definition.type() == VehicleType.AIR
                && definition.flightSimulator().supported();
        return toggles.applyCapabilities(afterburnerSupported, flightSimulatorSupported);
    }
}