package dev.flymetothemcoo.api;

/**
 * Read-only per-instance airborne tuning context handed to an {@link AirTuningAddon}
 * (API 1.9 / Phase 7C FR-16).
 *
 * <p>The platform builds a fresh immutable snapshot whenever the tuning entry is opened. Values
 * mirror the server-authoritative garage state: {@code currentTuning} is the persisted five-axis
 * airborne tuning, {@code bounds} is the pack/profile-authored allowed range, and
 * {@code flightProfile} is the normalized profile token ({@code AIRPLANE}, {@code AIRSHIP},
 * {@code HELICOPTER}, {@code ROTORCRAFT}, {@code QUADCOPTER} or {@code SPACESHIP}).</p>
 *
 * <p>Submissions must go through {@link #submit}; the platform translates them into the same
 * server-authoritative {@code v4/apply_ground_tuning} channel used by the native air tuning
 * workshop. The server remains the final authority and may reject a frame while airborne or
 * moving.</p>
 *
 * @param instanceId    server-issued vehicle instance UUID string
 * @param definitionId  vehicle pack definition id
 * @param displayName   localized or fallback vehicle display name
 * @param flightProfile normalized flight-profile token, never {@code null}
 * @param currentTuning persisted five-axis tuning of this instance
 * @param bounds        pack/profile-authored allowed tuning range
 * @param presetName    persisted preset name, never {@code null}
 * @param submitter     platform submission callback; may be {@code null} when detached
 * @since 1.9
 */
public record AirTuningContext(String instanceId, String definitionId, String displayName,
                               String flightProfile, AirTuning currentTuning,
                               AirTuningBounds bounds, String presetName,
                               AirTuningSubmitter submitter) {

    public AirTuningContext {
        instanceId = instanceId == null ? "" : instanceId;
        definitionId = definitionId == null ? "" : definitionId;
        displayName = displayName == null ? "" : displayName;
        flightProfile = flightProfile == null ? ""
                : flightProfile.trim().toUpperCase(java.util.Locale.ROOT);
        currentTuning = currentTuning == null ? AirTuning.STOCK : currentTuning;
        bounds = bounds == null ? AirTuningBounds.FULL : bounds;
        presetName = presetName == null ? "" : presetName;
    }

    /**
     * Submits an airborne draft through the platform's server-authoritative channel.
     *
     * <p>The draft is clamped to {@link #bounds} before sending; the server independently
     * re-clamps and validates ownership, timing, bounds and profile.</p>
     *
     * @param tuning     five-axis draft; {@code null} maps to {@link AirTuning#STOCK}
     * @param presetName optional display name, normalized by the platform
     * @return {@code true} when the payload was handed to the network layer
     * @since 1.9
     */
    public boolean submit(AirTuning tuning, String presetName) {
        if (submitter == null) {
            return false;
        }
        return submitter.submit(bounds.clamp(tuning), presetName);
    }

    /** Platform-provided airborne submission callback. */
    @FunctionalInterface
    public interface AirTuningSubmitter {
        /**
         * Sends one validated airborne draft through the platform's server-authoritative channel.
         *
         * @return {@code true} when the frame was sent
         * @since 1.9
         */
        boolean submit(AirTuning tuning, String presetName);
    }
}