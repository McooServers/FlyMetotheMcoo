package dev.flymetothemcoo.adapter262.proxy;

import net.minecraft.world.entity.EntityDimensions;

/**
 * Duck interface implemented by {@code EntityDimensionsMixin} on {@code Entity} to apply
 * data-driven unified proxy hitboxes, pilot seat offsets, and flight attitude without
 * registering custom {@code EntityType}s.
 */
public interface EntityProxyAccess {
    void flyme$setCustomDimensions(float width, float height, float eyeHeight, boolean air);

    boolean flyme$hasCustomDimensions();

    EntityDimensions flyme$getCustomDimensions();

    void flyme$setSeatOffset(float x, float y, float z);

    boolean flyme$hasCustomSeat();

    float flyme$seatX();

    float flyme$seatY();

    float flyme$seatZ();

    void flyme$setFlightAttitude(float yaw, float pitch, float roll);

    float flyme$flightYaw();

    float flyme$flightPitch();

    float flyme$flightRoll();

    void flyme$setRot(float yaw, float pitch);

    /**
     * Writes the authoritative ground flag without triggering vanilla's supporting-block
     * rescan. A managed proxy has no gravity/AI and never needs {@code mainSupportingBlockPos};
     * skipping that scan removes a per-tick block iteration for every ground vehicle while
     * keeping the entity flag, tracking and client sync identical.
     */
    void flyme$setOnGround(boolean onGround);
}
