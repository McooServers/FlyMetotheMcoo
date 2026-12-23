package dev.flymetothemcoo.api;

import java.util.List;
import java.util.Objects;

/**
 * Immutable per-frame snapshot handed to a custom aircraft smoke-trail renderer (API 1.10).
 *
 * <p>{@code emitters} contains the resolved nozzle positions: each emitter carries both its
 * model-local offset and its interpolated world position. {@code smokeActive} is the
 * server-authoritative appearance switch combined with a live telemetry gate, so a custom
 * renderer can keep drawing while the platform's default puff buffer is still empty.</p>
 *
 * <p>This class is a {@code final class} rather than a record so future minor versions can add
 * accessors without breaking binary compatibility.</p>
 *
 * @since 1.10
 */
public final class SmokeTrailSnapshot {
    private final String instanceId;
    private final String definitionId;
    private final boolean localPlayerPiloting;
    private final boolean smokeActive;
    private final int smokeRgb;
    private final double x;
    private final double y;
    private final double z;
    private final float yawDeg;
    private final float pitchDeg;
    private final float rollDeg;
    private final float speedMps;
    private final List<Emitter> emitters;

    /**
     * Creates an immutable smoke-trail snapshot.
     *
     * @param instanceId          server-issued vehicle instance UUID string; {@code null} becomes
     *                            {@code ""}
     * @param definitionId        vehicle pack definition id; {@code null} becomes {@code ""}
     * @param localPlayerPiloting whether the local player is piloting this vehicle
     * @param smokeActive         whether the authoritative appearance enables the smoke trail
     * @param smokeRgb            smoke tint in 24-bit RGB
     * @param x                   interpolated world X position
     * @param y                   interpolated world Y position
     * @param z                   interpolated world Z position
     * @param yawDeg              heading yaw in degrees
     * @param pitchDeg            body pitch in degrees
     * @param rollDeg             body roll in degrees
     * @param speedMps            current speed in metres per second
     * @param emitters            resolved nozzle emitters; {@code null} becomes an empty list
     * @since 1.10
     */
    public SmokeTrailSnapshot(String instanceId, String definitionId, boolean localPlayerPiloting,
                              boolean smokeActive, int smokeRgb, double x, double y, double z,
                              float yawDeg, float pitchDeg, float rollDeg, float speedMps,
                              List<Emitter> emitters) {
        this.instanceId = instanceId == null ? "" : instanceId;
        this.definitionId = definitionId == null ? "" : definitionId;
        this.localPlayerPiloting = localPlayerPiloting;
        this.smokeActive = smokeActive;
        this.smokeRgb = smokeRgb;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yawDeg = yawDeg;
        this.pitchDeg = pitchDeg;
        this.rollDeg = rollDeg;
        this.speedMps = speedMps;
        this.emitters = emitters == null ? List.of() : List.copyOf(emitters);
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

    /** {@return whether the authoritative appearance enables the smoke trail} */
    public boolean smokeActive() {
        return smokeActive;
    }

    /** {@return the smoke tint in 24-bit RGB} */
    public int smokeRgb() {
        return smokeRgb;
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

    /** {@return body pitch in degrees} */
    public float pitchDeg() {
        return pitchDeg;
    }

    /** {@return body roll in degrees} */
    public float rollDeg() {
        return rollDeg;
    }

    /** {@return current speed in metres per second} */
    public float speedMps() {
        return speedMps;
    }

    /** {@return an immutable list of resolved nozzle emitters, never {@code null}} */
    public List<Emitter> emitters() {
        return emitters;
    }

    /**
     * One resolved smoke emitter in model-local and world space.
     *
     * @param localX model-local X offset in blocks
     * @param localY model-local Y offset in blocks
     * @param localZ model-local Z offset in blocks
     * @param worldX interpolated world X position
     * @param worldY interpolated world Y position
     * @param worldZ interpolated world Z position
     * @since 1.10
     */
    public record Emitter(float localX, float localY, float localZ, double worldX, double worldY,
                          double worldZ) {
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof SmokeTrailSnapshot that)) {
            return false;
        }
        return localPlayerPiloting == that.localPlayerPiloting
                && smokeActive == that.smokeActive
                && smokeRgb == that.smokeRgb
                && instanceId.equals(that.instanceId)
                && definitionId.equals(that.definitionId)
                && Double.compare(x, that.x) == 0
                && Double.compare(y, that.y) == 0
                && Double.compare(z, that.z) == 0
                && Float.compare(yawDeg, that.yawDeg) == 0
                && Float.compare(pitchDeg, that.pitchDeg) == 0
                && Float.compare(rollDeg, that.rollDeg) == 0
                && Float.compare(speedMps, that.speedMps) == 0
                && emitters.equals(that.emitters);
    }

    @Override
    public int hashCode() {
        return Objects.hash(instanceId, definitionId, localPlayerPiloting, smokeActive, smokeRgb,
                x, y, z, yawDeg, pitchDeg, rollDeg, speedMps, emitters);
    }

    @Override
    public String toString() {
        return "SmokeTrailSnapshot{instanceId='" + instanceId + "', definitionId='"
                + definitionId + "', localPlayerPiloting=" + localPlayerPiloting
                + ", smokeActive=" + smokeActive + ", smokeRgb=" + smokeRgb + ", x=" + x
                + ", y=" + y + ", z=" + z + ", yawDeg=" + yawDeg + ", pitchDeg=" + pitchDeg
                + ", rollDeg=" + rollDeg + ", speedMps=" + speedMps + ", emitters=" + emitters
                + "}";
    }
}
