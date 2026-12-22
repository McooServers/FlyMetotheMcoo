package dev.flymetothemcoo.core.runtime;

/**
 * Pure edge detector for the server-wide "vehicle destroyed" broadcast.
 *
 * <p>A vehicle counts as destroyed once its durability ratio is at or below
 * {@link #DESTROYED_MAX_RATIO} (1%). The broadcast fires exactly once per damage cycle, on the
 * transition from strictly above 1% to 1% or less, and only while a player is actually driving.
 * Because the rule is armed only while the hull is above 1%, a vehicle that was already a wreck
 * when summoned (or that was damaged while nobody was driving) can never produce a false
 * announcement. Repairing the hull back above 1% re-arms the rule for the next real crash.</p>
 *
 * <p>The rule is deliberately MC-free so both the collision path and the ground water-intrusion
 * path can feed it with the authoritative post-tick durability and share the same test suite.</p>
 */
public final class VehicleDestroyBroadcastRule {
    /** Durability ratio at or below which a vehicle is treated as destroyed. */
    public static final float DESTROYED_MAX_RATIO = 0.01f;

    private boolean armed;

    /**
     * Creates a rule already synced with the current hull, so a summoned wreck cannot announce.
     *
     * @param initialHealth current durability
     * @param maxHealth     maximum durability of the definition
     */
    public VehicleDestroyBroadcastRule(float initialHealth, float maxHealth) {
        armed = !isAtOrBelowThreshold(initialHealth, maxHealth);
    }

    /**
     * Consumes the post-tick durability state and reports whether this tick must broadcast.
     *
     * @param enabled      server configuration switch
     * @param pilotPresent whether the owner is currently driving
     * @param health       authoritative durability after all damage paths of this tick
     * @param maxHealth    maximum durability of the definition
     * @return true exactly once for a player-driven crossing into the destroyed range
     */
    public boolean update(boolean enabled, boolean pilotPresent, float health, float maxHealth) {
        if (!isAtOrBelowThreshold(health, maxHealth)) {
            armed = true;
            return false;
        }
        if (!armed) {
            return false;
        }
        // Consume the edge even when muted: an unpiloted crash must not be announced later when
        // someone mounts the wreck, and a disabled broadcast must not fire after re-enabling.
        armed = false;
        return enabled && pilotPresent;
    }

    /** @return true while the hull is above the destroyed threshold (next crossing may fire) */
    public boolean armed() {
        return armed;
    }

    /**
     * Pure ratio boundary. Invalid capacities or non-finite values are never "destroyed" so a
     * malformed definition cannot spam the whole server.
     */
    public static boolean isAtOrBelowThreshold(float health, float maxHealth) {
        if (!Float.isFinite(health) || !Float.isFinite(maxHealth) || maxHealth <= 0f) {
            return false;
        }
        return health / maxHealth <= DESTROYED_MAX_RATIO;
    }
}