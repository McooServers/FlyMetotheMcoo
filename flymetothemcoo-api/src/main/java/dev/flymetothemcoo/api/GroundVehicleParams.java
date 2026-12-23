package dev.flymetothemcoo.api;

import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable, read-only ground-vehicle envelope and handling-profile parameters.
 *
 * <p>Values are the server-authoritative {@code GroundPhysicsConfig} values for the vehicle's
 * pack, synchronized through the optional {@code proxy_ground_config} channel. The channel is
 * additive to protocol v4: older clients and vanilla clients never receive it, and AIR vehicles
 * never declare it. Unknown or inapplicable numbers are {@link Float#NaN}; an unknown profile is
 * the empty string.</p>
 *
 * <p>This class is a {@code final class} rather than a record so future minor versions can add
 * accessors without breaking binary compatibility.</p>
 *
 * @since 1.3
 */
public final class GroundVehicleParams {
    private static final Set<String> PROFILES = Set.of("STREET", "RACE", "OFFROAD");

    private final String instanceId;
    private final String definitionId;
    private final String groundProfile;
    private final float maxForwardSpeed;
    private final float maxReverseSpeed;
    private final float stepHeight;
    private final float wheelRadius;
    private final float wheelbase;
    private final float trackWidth;
    private final float collisionSafeSpeed;
    private final boolean launchControlEnabled;
    private final float launchChargeSeconds;
    private final float launchSpeedRatio;
    private final boolean revSoundSupported;
    private final GroundTuningBounds tuningBounds;
    private final String drivetrainType;

    /**
     * Creates an immutable ground-parameter snapshot without tuning capability information.
     *
     * <p>The tuning bounds default to {@link GroundTuningBounds#LOCKED} and the drivetrain type to
     * {@code ""}: an unknown vehicle is never implicitly tunable.</p>
     *
     * @param instanceId          server-issued instance UUID string; {@code null} becomes
     *                            {@code ""}
     * @param definitionId        vehicle pack definition id; {@code null} becomes {@code ""}
     * @param groundProfile       resolved profile ({@code STREET}, {@code RACE} or
     *                            {@code OFFROAD}); unknown or {@code null} becomes {@code ""}
     * @param maxForwardSpeed     forward speed ceiling in m/s, or NaN when unknown
     * @param maxReverseSpeed     reverse speed ceiling in m/s, or NaN when unknown
     * @param stepHeight          maximum step height in blocks, or NaN when unknown
     * @param wheelRadius         wheel radius in blocks, or NaN when unknown
     * @param wheelbase           axle distance in blocks, or NaN when unknown
     * @param trackWidth          left/right track width in blocks, or NaN when unknown
     * @param collisionSafeSpeed  collision damage threshold in m/s, or NaN when unknown
     * @param launchControlEnabled whether launch control is available
     * @param launchChargeSeconds full launch-charge duration in seconds, or NaN when unknown
     * @param launchSpeedRatio    launch-release speed ratio in {@code [0, 0.7]}, or NaN when
     *                            unknown
     * @param revSoundSupported   whether the pack declares a {@code sound.loop_profile.rev} key
     */
    public GroundVehicleParams(String instanceId, String definitionId, String groundProfile,
                               float maxForwardSpeed, float maxReverseSpeed, float stepHeight,
                               float wheelRadius, float wheelbase, float trackWidth,
                               float collisionSafeSpeed, boolean launchControlEnabled,
                               float launchChargeSeconds, float launchSpeedRatio,
                               boolean revSoundSupported) {
        this(instanceId, definitionId, groundProfile, maxForwardSpeed, maxReverseSpeed, stepHeight,
                wheelRadius, wheelbase, trackWidth, collisionSafeSpeed, launchControlEnabled,
                launchChargeSeconds, launchSpeedRatio, revSoundSupported,
                GroundTuningBounds.LOCKED, "");
    }

    /**
     * Creates an immutable ground-parameter snapshot with tuning capability information (API 1.8).
     *
     * @param instanceId          server-issued instance UUID string; {@code null} becomes
     *                            {@code ""}
     * @param definitionId        vehicle pack definition id; {@code null} becomes {@code ""}
     * @param groundProfile       resolved profile; unknown or {@code null} becomes {@code ""}
     * @param maxForwardSpeed     forward speed ceiling in m/s, or NaN when unknown
     * @param maxReverseSpeed     reverse speed ceiling in m/s, or NaN when unknown
     * @param stepHeight          maximum step height in blocks, or NaN when unknown
     * @param wheelRadius         wheel radius in blocks, or NaN when unknown
     * @param wheelbase           axle distance in blocks, or NaN when unknown
     * @param trackWidth          left/right track width in blocks, or NaN when unknown
     * @param collisionSafeSpeed  collision damage threshold in m/s, or NaN when unknown
     * @param launchControlEnabled whether launch control is available
     * @param launchChargeSeconds full launch-charge duration in seconds, or NaN when unknown
     * @param launchSpeedRatio    launch-release speed ratio, or NaN when unknown
     * @param revSoundSupported   whether the pack declares a rev loop key
     * @param tuningBounds        pack-authored tuning range; {@code null} becomes
     *                            {@link GroundTuningBounds#LOCKED}
     * @param drivetrainType      {@code ""}, {@code "FWD"}, {@code "RWD"} or {@code "AWD"}
     * @since 1.8
     */
    public GroundVehicleParams(String instanceId, String definitionId, String groundProfile,
                               float maxForwardSpeed, float maxReverseSpeed, float stepHeight,
                               float wheelRadius, float wheelbase, float trackWidth,
                               float collisionSafeSpeed, boolean launchControlEnabled,
                               float launchChargeSeconds, float launchSpeedRatio,
                               boolean revSoundSupported, GroundTuningBounds tuningBounds,
                               String drivetrainType) {
        this.instanceId = instanceId == null ? "" : instanceId;
        this.definitionId = definitionId == null ? "" : definitionId;
        this.groundProfile = normalizeProfile(groundProfile);
        this.maxForwardSpeed = finiteOrNaN(maxForwardSpeed);
        this.maxReverseSpeed = finiteOrNaN(maxReverseSpeed);
        this.stepHeight = finiteOrNaN(stepHeight);
        this.wheelRadius = finiteOrNaN(wheelRadius);
        this.wheelbase = finiteOrNaN(wheelbase);
        this.trackWidth = finiteOrNaN(trackWidth);
        this.collisionSafeSpeed = finiteOrNaN(collisionSafeSpeed);
        this.launchControlEnabled = launchControlEnabled;
        this.launchChargeSeconds = finiteOrNaN(launchChargeSeconds);
        this.launchSpeedRatio = finiteOrNaN(launchSpeedRatio);
        this.revSoundSupported = revSoundSupported;
        this.tuningBounds = tuningBounds == null ? GroundTuningBounds.LOCKED : tuningBounds;
        this.drivetrainType = normalizeDrivetrain(drivetrainType);
    }

    private static float finiteOrNaN(float value) {
        return Float.isFinite(value) ? value : Float.NaN;
    }

    private static String normalizeProfile(String value) {
        if (value == null) {
            return "";
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        return PROFILES.contains(normalized) ? normalized : "";
    }

    /** {@return server-issued vehicle instance id, never {@code null}} */
    public String instanceId() {
        return instanceId;
    }

    /** {@return vehicle pack definition id, never {@code null}} */
    public String definitionId() {
        return definitionId;
    }

    /** {@return resolved ground profile, or {@code ""} when unknown} */
    public String groundProfile() {
        return groundProfile;
    }

    /** {@return forward speed ceiling in m/s, or NaN when unknown} */
    public float maxForwardSpeed() {
        return maxForwardSpeed;
    }

    /** {@return reverse speed ceiling in m/s, or NaN when unknown} */
    public float maxReverseSpeed() {
        return maxReverseSpeed;
    }

    /** {@return maximum step height in blocks, or NaN when unknown} */
    public float stepHeight() {
        return stepHeight;
    }

    /** {@return wheel radius in blocks, or NaN when unknown} */
    public float wheelRadius() {
        return wheelRadius;
    }

    /** {@return axle distance in blocks, or NaN when unknown} */
    public float wheelbase() {
        return wheelbase;
    }

    /** {@return left/right track width in blocks, or NaN when unknown} */
    public float trackWidth() {
        return trackWidth;
    }

    /** {@return collision damage threshold in m/s, or NaN when unknown} */
    public float collisionSafeSpeed() {
        return collisionSafeSpeed;
    }

    /** {@return whether launch control is available} */
    public boolean launchControlEnabled() {
        return launchControlEnabled;
    }

    /** {@return full launch-charge duration in seconds, or NaN when unknown} */
    public float launchChargeSeconds() {
        return launchChargeSeconds;
    }

    /** {@return launch-release speed ratio, or NaN when unknown} */
    public float launchSpeedRatio() {
        return launchSpeedRatio;
    }

    /** {@return whether the pack declares a rev loop key for this vehicle} */
    public boolean revSoundSupported() {
        return revSoundSupported;
    }

    /**
     * {@return the pack-authored ground tuning range}
     *
     * @since 1.8
     */
    public GroundTuningBounds tuningBounds() {
        return tuningBounds;
    }

    /**
     * {@return the drivetrain layout token, or {@code ""} when the pack has no drivetrain}
     *
     * @since 1.8
     */
    public String drivetrainType() {
        return drivetrainType;
    }

    private static String normalizeDrivetrain(String value) {
        if (value == null) {
            return "";
        }
        return switch (value.trim().toUpperCase(Locale.ROOT)) {
            case "FWD", "RWD", "AWD" -> value.trim().toUpperCase(Locale.ROOT);
            default -> "";
        };
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof GroundVehicleParams that)) {
            return false;
        }
        return instanceId.equals(that.instanceId)
                && definitionId.equals(that.definitionId)
                && groundProfile.equals(that.groundProfile)
                && Float.compare(maxForwardSpeed, that.maxForwardSpeed) == 0
                && Float.compare(maxReverseSpeed, that.maxReverseSpeed) == 0
                && Float.compare(stepHeight, that.stepHeight) == 0
                && Float.compare(wheelRadius, that.wheelRadius) == 0
                && Float.compare(wheelbase, that.wheelbase) == 0
                && Float.compare(trackWidth, that.trackWidth) == 0
                && Float.compare(collisionSafeSpeed, that.collisionSafeSpeed) == 0
                && launchControlEnabled == that.launchControlEnabled
                && Float.compare(launchChargeSeconds, that.launchChargeSeconds) == 0
                && Float.compare(launchSpeedRatio, that.launchSpeedRatio) == 0
                && revSoundSupported == that.revSoundSupported
                && tuningBounds.equals(that.tuningBounds)
                && drivetrainType.equals(that.drivetrainType);
    }

    @Override
    public int hashCode() {
        return Objects.hash(instanceId, definitionId, groundProfile, maxForwardSpeed,
                maxReverseSpeed, stepHeight, wheelRadius, wheelbase, trackWidth,
                collisionSafeSpeed, launchControlEnabled, launchChargeSeconds, launchSpeedRatio,
                revSoundSupported, tuningBounds, drivetrainType);
    }

    @Override
    public String toString() {
        return "GroundVehicleParams{instanceId='" + instanceId + "', definitionId='"
                + definitionId + "', groundProfile='" + groundProfile + "', maxForwardSpeed="
                + maxForwardSpeed + ", maxReverseSpeed=" + maxReverseSpeed + ", stepHeight="
                + stepHeight + ", wheelRadius=" + wheelRadius + ", wheelbase=" + wheelbase
                + ", trackWidth=" + trackWidth + ", collisionSafeSpeed=" + collisionSafeSpeed
                + ", launchControlEnabled=" + launchControlEnabled + ", launchChargeSeconds="
                + launchChargeSeconds + ", launchSpeedRatio=" + launchSpeedRatio
                + ", revSoundSupported=" + revSoundSupported + ", tuningBounds=" + tuningBounds
                + ", drivetrainType='" + drivetrainType + "'}";
    }
}
