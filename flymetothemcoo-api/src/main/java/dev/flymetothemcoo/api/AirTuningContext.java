package dev.flymetothemcoo.api;

import java.util.List;

/**
 * Read-only per-instance airborne tuning context handed to an {@link AirTuningAddon}
 * (API 1.9 / 1.10, Phase 7C FR-16).
 *
 * <p>The platform builds a fresh immutable snapshot whenever the tuning entry is opened. Values
 * mirror the server-authoritative garage state: {@code currentTuning} is the persisted five-axis
 * airborne tuning, {@code bounds} is the pack/profile-authored allowed range, and
 * {@code flightProfile} is the normalized profile token ({@code AIRPLANE}, {@code AIRSHIP},
 * {@code HELICOPTER}, {@code ROTORCRAFT}, {@code QUADCOPTER} or {@code SPACESHIP}). Since API 1.10
 * {@code presets} carries the fused official/pack preset catalogue and
 * {@code packAuthoredPresets} tells the add-on which source it came from.</p>
 *
 * <p>Submissions must go through {@link #submit}; the platform translates them into the same
 * server-authoritative {@code v4/apply_ground_tuning} channel used by the native air tuning
 * workshop. The server remains the final authority and may reject a frame while airborne or
 * moving.</p>
 *
 * <p><strong>API 1.9 compatibility:</strong> the original eight-argument constructor still exists
 * and leaves {@code presets} empty with {@code packAuthoredPresets == false}.</p>
 *
 * @param instanceId    server-issued vehicle instance UUID string
 * @param definitionId  vehicle pack definition id
 * @param displayName   localized or fallback vehicle display name
 * @param flightProfile normalized flight-profile token, never {@code null}
 * @param currentTuning persisted five-axis tuning of this instance
 * @param bounds        pack/profile-authored allowed tuning range
 * @param presetName    persisted preset name, never {@code null}
 * @param presets       resolved airborne tuning preset catalogue, never {@code null}
 * @param packAuthoredPresets whether {@code presets} came from the vehicle pack
 * @param submitter     platform submission callback; may be {@code null} when detached
 * @since 1.9
 */
public record AirTuningContext(String instanceId, String definitionId, String displayName,
                               String flightProfile, AirTuning currentTuning,
                               AirTuningBounds bounds, String presetName,
                               List<AirTuningPreset> presets, boolean packAuthoredPresets,
                               AirTuningSubmitter submitter) {

    /**
     * API 1.9 compatibility constructor: no preset catalogue.
     *
     * @param instanceId    server-issued vehicle instance UUID string
     * @param definitionId  vehicle pack definition id
     * @param displayName   localized or fallback vehicle display name
     * @param flightProfile normalized flight-profile token
     * @param currentTuning persisted five-axis tuning
     * @param bounds        pack/profile-authored allowed range
     * @param presetName    persisted preset name
     * @param submitter     platform submission callback
     * @since 1.9
     */
    public AirTuningContext(String instanceId, String definitionId, String displayName,
                            String flightProfile, AirTuning currentTuning,
                            AirTuningBounds bounds, String presetName,
                            AirTuningSubmitter submitter) {
        this(instanceId, definitionId, displayName, flightProfile, currentTuning, bounds,
                presetName, List.of(), false, submitter);
    }

    /** Creates a normalized immutable airborne tuning context. */
    public AirTuningContext {
        instanceId = instanceId == null ? "" : instanceId;
        definitionId = definitionId == null ? "" : definitionId;
        displayName = displayName == null ? "" : displayName;
        flightProfile = flightProfile == null ? ""
                : flightProfile.trim().toUpperCase(java.util.Locale.ROOT);
        currentTuning = currentTuning == null ? AirTuning.STOCK : currentTuning;
        bounds = bounds == null ? AirTuningBounds.FULL : bounds;
        presetName = presetName == null ? "" : presetName;
        presets = presets == null ? List.of() : List.copyOf(presets);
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
         * @param tuning     five-axis draft
         * @param presetName optional display name
         * @return {@code true} when the frame was sent
         * @since 1.9
         */
        boolean submit(AirTuning tuning, String presetName);
    }
}