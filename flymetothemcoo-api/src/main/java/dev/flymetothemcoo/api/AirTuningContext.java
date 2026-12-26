package dev.flymetothemcoo.api;

import java.util.List;

/**
 * Read-only per-instance airborne tuning context handed to an {@link AirTuningAddon}
 * (API 1.9 / 1.10 / 1.13, Phase 7C FR-16).
 *
 * <p>The platform builds a fresh immutable snapshot whenever the tuning entry is opened. Values
 * mirror the server-authoritative garage state: {@code currentTuning} is the persisted five-axis
 * airborne tuning, {@code currentAdvanced} carries the twelve fixed-wing advanced axes, and
 * {@code bounds} is the pack/profile-authored allowed range. Since API 1.10 {@code presets} carries
 * the fused official/pack preset catalogue and {@code packAuthoredPresets} tells the add-on which
 * source it came from.</p>
 *
 * <p>Submissions must go through {@link #submit}; the platform translates them into the same
 * server-authoritative {@code v4/apply_ground_tuning} channel used by the native air tuning
 * workshop. The server remains the final authority and may reject a frame while airborne or
 * moving.</p>
 *
 * <p><strong>Compatibility:</strong> the original API 1.9 eight-argument constructor and the API
 * 1.10 ten-argument constructor still exist and default the advanced axes to
 * {@link AirAdvancedTuning#STOCK}.</p>
 *
 * @param instanceId    server-issued vehicle instance UUID string
 * @param definitionId  vehicle pack definition id
 * @param displayName   localized or fallback vehicle display name
 * @param flightProfile normalized flight-profile token, never {@code null}
 * @param currentTuning persisted five-axis tuning of this instance
 * @param currentAdvanced persisted twelve-axis fixed-wing advanced tuning of this instance
 * @param bounds        pack/profile-authored allowed tuning range
 * @param presetName    persisted preset name, never {@code null}
 * @param presets       resolved airborne tuning preset catalogue, never {@code null}
 * @param packAuthoredPresets whether {@code presets} came from the vehicle pack
 * @param submitter     platform submission callback; may be {@code null} when detached
 * @since 1.9
 */
public record AirTuningContext(String instanceId, String definitionId, String displayName,
                               String flightProfile, AirTuning currentTuning,
                               AirAdvancedTuning currentAdvanced, AirTuningBounds bounds,
                               String presetName, List<AirTuningPreset> presets,
                               boolean packAuthoredPresets, AirTuningSubmitter submitter) {

    /**
     * API 1.9 compatibility constructor: no preset catalogue and no fixed-wing advanced axes.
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
        this(instanceId, definitionId, displayName, flightProfile, currentTuning,
                AirAdvancedTuning.STOCK, bounds, presetName, List.of(), false, submitter);
    }

    /**
     * API 1.10 compatibility constructor: preset catalogue but no fixed-wing advanced axes.
     *
     * @param instanceId          server-issued vehicle instance UUID string
     * @param definitionId        vehicle pack definition id
     * @param displayName         localized or fallback vehicle display name
     * @param flightProfile       normalized flight-profile token
     * @param currentTuning       persisted five-axis tuning
     * @param bounds              pack/profile-authored allowed range
     * @param presetName          persisted preset name
     * @param presets             resolved airborne tuning preset catalogue
     * @param packAuthoredPresets whether the presets came from the vehicle pack
     * @param submitter           platform submission callback
     * @since 1.10
     */
    public AirTuningContext(String instanceId, String definitionId, String displayName,
                            String flightProfile, AirTuning currentTuning,
                            AirTuningBounds bounds, String presetName,
                            List<AirTuningPreset> presets, boolean packAuthoredPresets,
                            AirTuningSubmitter submitter) {
        this(instanceId, definitionId, displayName, flightProfile, currentTuning,
                AirAdvancedTuning.STOCK, bounds, presetName, presets, packAuthoredPresets,
                submitter);
    }

    /** Creates a normalized immutable airborne tuning context. */
    public AirTuningContext {
        instanceId = instanceId == null ? "" : instanceId;
        definitionId = definitionId == null ? "" : definitionId;
        displayName = displayName == null ? "" : displayName;
        flightProfile = flightProfile == null ? ""
                : flightProfile.trim().toUpperCase(java.util.Locale.ROOT);
        currentTuning = currentTuning == null ? AirTuning.STOCK : currentTuning;
        currentAdvanced = currentAdvanced == null ? AirAdvancedTuning.STOCK : currentAdvanced;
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

    /**
     * Submits a full fixed-wing draft (five base axes plus twelve advanced axes) through the
     * platform's server-authoritative channel.
     *
     * <p>The base axes are clamped to {@link #bounds}; the server independently re-clamps every
     * value, validates ownership, timing and profile, and zeroes advanced slots for non-airplane
     * profiles.</p>
     *
     * @param tuning     five-axis draft; {@code null} maps to {@link AirTuning#STOCK}
     * @param advanced   twelve-axis advanced draft; {@code null} maps to
     *                   {@link AirAdvancedTuning#STOCK}
     * @param presetName optional display name, normalized by the platform
     * @return {@code true} when the payload was handed to the network layer
     * @since 1.13
     */
    public boolean submit(AirTuning tuning, AirAdvancedTuning advanced, String presetName) {
        if (submitter == null) {
            return false;
        }
        return submitter.submit(bounds.clamp(tuning),
                advanced == null ? AirAdvancedTuning.STOCK : advanced, presetName);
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

        /**
         * Sends one validated fixed-wing draft (base plus advanced axes) through the platform's
         * server-authoritative channel.
         *
         * <p>The default implementation drops the advanced axes and delegates to
         * {@link #submit(AirTuning, String)}, so every existing API 1.9 submitter keeps working
         * unchanged.</p>
         *
         * @param tuning     five-axis draft
         * @param advanced   twelve-axis advanced draft
         * @param presetName optional display name
         * @return {@code true} when the frame was sent
         * @since 1.13
         */
        default boolean submit(AirTuning tuning, AirAdvancedTuning advanced, String presetName) {
            return submit(tuning, presetName);
        }
    }
}
