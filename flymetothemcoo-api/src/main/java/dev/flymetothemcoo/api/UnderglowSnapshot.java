package dev.flymetothemcoo.api;

import java.util.Objects;

/**
 * Immutable per-frame snapshot handed to a custom ground-underglow renderer (API 1.10).
 *
 * <p>Every field is resolved by the platform from the authoritative replay pose and the current
 * appearance, so a custom renderer can draw an alternative glow without re-implementing the
 * synchronized colour math or the footprint/strip layout. {@code localPlayerPiloting} is
 * {@code true} when the local player is the first passenger of the vehicle.</p>
 *
 * <p>This class is a {@code final class} rather than a record so future minor versions can add
 * accessors without breaking binary compatibility.</p>
 *
 * @since 1.10
 */
public final class UnderglowSnapshot {
    private final String instanceId;
    private final String definitionId;
    private final boolean localPlayerPiloting;
    private final boolean onGround;
    private final int resolvedRgb;
    private final float resolvedAlpha;
    private final VehicleAppearance appearance;
    private final double x;
    private final double y;
    private final double z;
    private final float yawDeg;
    private final float visualHeave;
    private final float footprintMinX;
    private final float footprintMaxX;
    private final float footprintMinZ;
    private final float footprintMaxZ;
    private final float footprintMinY;
    private final float stripLeftMinX;
    private final float stripLeftMaxX;
    private final float stripRightMinX;
    private final float stripRightMaxX;
    private final float stripMinZ;
    private final float stripMaxZ;
    private final float stripY;

    /**
     * Creates an immutable underglow snapshot.
     *
     * @param instanceId          server-issued vehicle instance UUID string; {@code null} becomes
     *                            {@code ""}
     * @param definitionId        vehicle pack definition id; {@code null} becomes {@code ""}
     * @param localPlayerPiloting whether the local player is piloting this vehicle
     * @param onGround            authoritative ground-contact flag
     * @param resolvedRgb         resolved ambient colour in 24-bit RGB
     * @param resolvedAlpha       resolved ambient opacity multiplier
     * @param appearance          appearance snapshot; {@code null} becomes
     *                            {@link VehicleAppearance#DEFAULT}
     * @param x                   interpolated world X position
     * @param y                   interpolated world Y position
     * @param z                   interpolated world Z position
     * @param yawDeg              heading yaw in degrees
     * @param visualHeave         visual suspension heave offset in blocks
     * @param footprintMinX       model footprint minimum X in vehicle-local blocks
     * @param footprintMaxX       model footprint maximum X in vehicle-local blocks
     * @param footprintMinZ       model footprint minimum Z in vehicle-local blocks
     * @param footprintMaxZ       model footprint maximum Z in vehicle-local blocks
     * @param footprintMinY       model footprint minimum Y in vehicle-local blocks
     * @param stripLeftMinX       left glow strip minimum X in vehicle-local blocks
     * @param stripLeftMaxX       left glow strip maximum X in vehicle-local blocks
     * @param stripRightMinX      right glow strip minimum X in vehicle-local blocks
     * @param stripRightMaxX      right glow strip maximum X in vehicle-local blocks
     * @param stripMinZ           glow strip minimum Z in vehicle-local blocks
     * @param stripMaxZ           glow strip maximum Z in vehicle-local blocks
     * @param stripY              glow strip height in vehicle-local blocks
     * @since 1.10
     */
    public UnderglowSnapshot(String instanceId, String definitionId, boolean localPlayerPiloting,
                             boolean onGround, int resolvedRgb, float resolvedAlpha,
                             VehicleAppearance appearance, double x, double y, double z,
                             float yawDeg, float visualHeave, float footprintMinX,
                             float footprintMaxX, float footprintMinZ, float footprintMaxZ,
                             float footprintMinY, float stripLeftMinX, float stripLeftMaxX,
                             float stripRightMinX, float stripRightMaxX, float stripMinZ,
                             float stripMaxZ, float stripY) {
        this.instanceId = instanceId == null ? "" : instanceId;
        this.definitionId = definitionId == null ? "" : definitionId;
        this.localPlayerPiloting = localPlayerPiloting;
        this.onGround = onGround;
        this.resolvedRgb = resolvedRgb;
        this.resolvedAlpha = resolvedAlpha;
        this.appearance = appearance == null ? VehicleAppearance.DEFAULT : appearance;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yawDeg = yawDeg;
        this.visualHeave = visualHeave;
        this.footprintMinX = footprintMinX;
        this.footprintMaxX = footprintMaxX;
        this.footprintMinZ = footprintMinZ;
        this.footprintMaxZ = footprintMaxZ;
        this.footprintMinY = footprintMinY;
        this.stripLeftMinX = stripLeftMinX;
        this.stripLeftMaxX = stripLeftMaxX;
        this.stripRightMinX = stripRightMinX;
        this.stripRightMaxX = stripRightMaxX;
        this.stripMinZ = stripMinZ;
        this.stripMaxZ = stripMaxZ;
        this.stripY = stripY;
    }

    /** {@return server-issued vehicle instance id, never {@code null}} */
    public String instanceId() {
        return instanceId;
    }

    /** {@return vehicle pack definition id, never {@code null}} */
    public String definitionId() {
        return definitionId;
    }

    /** {@return true when the local player is piloting this vehicle} */
    public boolean localPlayerPiloting() {
        return localPlayerPiloting;
    }

    /** {@return the authoritative ground-contact flag} */
    public boolean onGround() {
        return onGround;
    }

    /** {@return the resolved ambient colour in 24-bit RGB} */
    public int resolvedRgb() {
        return resolvedRgb;
    }

    /** {@return the resolved ambient opacity multiplier} */
    public float resolvedAlpha() {
        return resolvedAlpha;
    }

    /** {@return the appearance snapshot, never {@code null}} */
    public VehicleAppearance appearance() {
        return appearance;
    }

    /** {@return interpolated world X position} */
    public double x() {
        return x;
    }

    /** {@return interpolated world Y position} */
    public double y() {
        return y;
    }

    /** {@return interpolated world Z position} */
    public double z() {
        return z;
    }

    /** {@return heading yaw in degrees} */
    public float yawDeg() {
        return yawDeg;
    }

    /** {@return visual suspension heave offset in blocks} */
    public float visualHeave() {
        return visualHeave;
    }

    /** {@return model footprint minimum X in vehicle-local blocks} */
    public float footprintMinX() {
        return footprintMinX;
    }

    /** {@return model footprint maximum X in vehicle-local blocks} */
    public float footprintMaxX() {
        return footprintMaxX;
    }

    /** {@return model footprint minimum Z in vehicle-local blocks} */
    public float footprintMinZ() {
        return footprintMinZ;
    }

    /** {@return model footprint maximum Z in vehicle-local blocks} */
    public float footprintMaxZ() {
        return footprintMaxZ;
    }

    /** {@return model footprint minimum Y in vehicle-local blocks} */
    public float footprintMinY() {
        return footprintMinY;
    }

    /** {@return left glow strip minimum X in vehicle-local blocks} */
    public float stripLeftMinX() {
        return stripLeftMinX;
    }

    /** {@return left glow strip maximum X in vehicle-local blocks} */
    public float stripLeftMaxX() {
        return stripLeftMaxX;
    }

    /** {@return right glow strip minimum X in vehicle-local blocks} */
    public float stripRightMinX() {
        return stripRightMinX;
    }

    /** {@return right glow strip maximum X in vehicle-local blocks} */
    public float stripRightMaxX() {
        return stripRightMaxX;
    }

    /** {@return glow strip minimum Z in vehicle-local blocks} */
    public float stripMinZ() {
        return stripMinZ;
    }

    /** {@return glow strip maximum Z in vehicle-local blocks} */
    public float stripMaxZ() {
        return stripMaxZ;
    }

    /** {@return glow strip height in vehicle-local blocks} */
    public float stripY() {
        return stripY;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof UnderglowSnapshot that)) {
            return false;
        }
        return localPlayerPiloting == that.localPlayerPiloting
                && onGround == that.onGround
                && resolvedRgb == that.resolvedRgb
                && Float.compare(resolvedAlpha, that.resolvedAlpha) == 0
                && instanceId.equals(that.instanceId)
                && definitionId.equals(that.definitionId)
                && appearance.equals(that.appearance)
                && Double.compare(x, that.x) == 0
                && Double.compare(y, that.y) == 0
                && Double.compare(z, that.z) == 0
                && Float.compare(yawDeg, that.yawDeg) == 0
                && Float.compare(visualHeave, that.visualHeave) == 0
                && Float.compare(footprintMinX, that.footprintMinX) == 0
                && Float.compare(footprintMaxX, that.footprintMaxX) == 0
                && Float.compare(footprintMinZ, that.footprintMinZ) == 0
                && Float.compare(footprintMaxZ, that.footprintMaxZ) == 0
                && Float.compare(footprintMinY, that.footprintMinY) == 0
                && Float.compare(stripLeftMinX, that.stripLeftMinX) == 0
                && Float.compare(stripLeftMaxX, that.stripLeftMaxX) == 0
                && Float.compare(stripRightMinX, that.stripRightMinX) == 0
                && Float.compare(stripRightMaxX, that.stripRightMaxX) == 0
                && Float.compare(stripMinZ, that.stripMinZ) == 0
                && Float.compare(stripMaxZ, that.stripMaxZ) == 0
                && Float.compare(stripY, that.stripY) == 0;
    }

    @Override
    public int hashCode() {
        return Objects.hash(instanceId, definitionId, localPlayerPiloting, onGround, resolvedRgb,
                resolvedAlpha, appearance, x, y, z, yawDeg, visualHeave, footprintMinX,
                footprintMaxX, footprintMinZ, footprintMaxZ, footprintMinY, stripLeftMinX,
                stripLeftMaxX, stripRightMinX, stripRightMaxX, stripMinZ, stripMaxZ, stripY);
    }

    @Override
    public String toString() {
        return "UnderglowSnapshot{instanceId='" + instanceId + "', definitionId='"
                + definitionId + "', localPlayerPiloting=" + localPlayerPiloting + ", onGround="
                + onGround + ", resolvedRgb=" + resolvedRgb + ", resolvedAlpha=" + resolvedAlpha
                + ", x=" + x + ", y=" + y + ", z=" + z + ", yawDeg=" + yawDeg
                + ", visualHeave=" + visualHeave + ", stripY=" + stripY + "}";
    }
}
