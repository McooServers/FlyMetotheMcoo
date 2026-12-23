package dev.flymetothemcoo.core.physics;

import dev.flymetothemcoo.core.VehicleState;
import dev.flymetothemcoo.core.VehicleType;

/**
 * Strategy contract for server-authoritative vehicle physics ({@code VEHICLE_PACK_SPEC.md} §9.1).
 *
 * <p>Implementations run on the server main thread only. The solver owns position, velocity,
 * attitude, fuel, and health; callers must never write those values directly. Selection is by
 * {@link VehicleType} followed by the definition's {@code flight_profile}; branching on a concrete
 * definition id is forbidden (Iron Rule 3).</p>
 */
public interface VehiclePhysicsSolver {
    VehicleType type();

    /** Advances one 50 ms server tick. Inputs are clamped internally. */
    void step(VehiclePhysicsInput input);

    VehiclePhysicsState state();

    void restore(VehiclePhysicsState saved);

    void setMaxAltitudeY(double maxAltitudeY);

    void setFuel(float fuel);

    void setHealth(float health);

    void addFuel(float amount);

    /**
     * Feeds an authoritative block-collision clamp back into the solver after {@link #step}.
     * Damp factors are in {@code [0, 1]}: 0 stops that axis completely, 1 keeps it unchanged.
     *
     * @param grounded true when the clamp landed the vehicle on a supporting block
     */
    default void resolveCollision(double resolvedX, double resolvedY, double resolvedZ,
                                  double dampVx, double dampVy, double dampVz, boolean grounded) {
        // Optional for third-party solvers; the built-in solvers override this.
    }

    /**
     * Writes an authoritative vehicle↔vehicle separation back into the solver before the next
     * tick. Unlike {@link #resolveCollision}, this is a full position+velocity override because
     * the pair coordinator has already applied mass-ratio splitting and block validation.
     */
    default void applyVehicleCollision(double newX, double newY, double newZ,
                                       double newVx, double newVy, double newVz) {
        // Optional for third-party solvers; the built-in solvers override this.
    }

    /**
     * Subtracts durability clamped to the pack's minimum durability floor.
     *
     * @return the amount actually lost; {@code 0f} when already at the floor
     */
    default float applyDamage(float amount) {
        if (!Float.isFinite(amount) || amount <= 0f || health() <= 0f) {
            return 0f;
        }
        float before = health();
        setHealth(Math.max(0f, before - amount));
        return before - health();
    }

    boolean isPowered();

    boolean afterburnerActive();

    /** Fuel consumed during the most recent {@link #step(VehiclePhysicsInput)}. */
    float lastTickFuelConsumed();

    /** Actual displacement during the most recent {@link #step(VehiclePhysicsInput)}, in blocks. */
    double lastTickDistanceMoved();

    double x();

    double y();

    double z();

    double vx();

    double vy();

    double vz();

    float yaw();

    float pitch();

    float roll();

    float enginePower();

    float engineTarget();

    float engineRotation();

    float pressingX();

    float pressingY();

    float pressingZ();

    boolean onGround();

    float fuel();

    float maxFuel();

    float health();

    float maxHealth();

    double maxAltitudeY();

    double speedBlocksPerTick();

    double speedMetersPerSecond();

    VehicleState snapshot();
}