package dev.flymetothemcoo.api;

/**
 * Read-only per-instance tuning context handed to a {@link GroundTuningAddon} (API 1.8 / FR-16).
 *
 * <p>The platform builds a fresh immutable snapshot whenever the editor is opened. Values mirror
 * the server-authoritative garage state: {@code currentTuning} is the persisted per-instance
 * tuning, {@code bounds} is the pack's authored allowed range, and the differential fields split
 * the authored stock configuration from the current tuning offset.</p>
 *
 * <p>Submissions must go through {@link #submit}; the platform translates them into the
 * server-authoritative {@code v4/apply_ground_tuning} payload. The server remains the final
 * authority and may reject a frame (for example while airborne or moving).</p>
 *
 * @param instanceId               server-issued vehicle instance UUID string
 * @param definitionId             vehicle pack definition id
 * @param displayName              localized or fallback vehicle display name
 * @param currentTuning            persisted tuning of this instance
 * @param bounds                   pack-authored allowed tuning range
 * @param drivetrainType           {@code ""}, {@code "FWD"}, {@code "RWD"} or {@code "AWD"}
 * @param stockDifferential        authored differential configuration
 * @param currentDifferentialOffset current per-instance differential tuning offset
 * @param presetName               persisted preset name, never {@code null}
 * @param submitter                platform submission callback; may be {@code null} when detached
 * @since 1.8
 */
public record GroundTuningContext(String instanceId, String definitionId, String displayName,
                                  GroundTuning currentTuning, GroundTuningBounds bounds,
                                  String drivetrainType, Differential stockDifferential,
                                  Differential currentDifferentialOffset, String presetName,
                                  GroundTuningSubmitter submitter) {

    public GroundTuningContext {
        instanceId = instanceId == null ? "" : instanceId;
        definitionId = definitionId == null ? "" : definitionId;
        displayName = displayName == null ? "" : displayName;
        currentTuning = currentTuning == null ? GroundTuning.STOCK : currentTuning;
        bounds = bounds == null ? GroundTuningBounds.FULL : bounds;
        drivetrainType = normalizeDrivetrain(drivetrainType);
        stockDifferential = stockDifferential == null ? Differential.ZERO : stockDifferential;
        currentDifferentialOffset = currentDifferentialOffset == null
                ? Differential.ZERO : currentDifferentialOffset;
        presetName = presetName == null ? "" : presetName;
    }

    /**
     * Submits a draft through the platform's server-authoritative channel.
     *
     * <p>The draft is clamped to {@link #bounds} before sending so the preview and the submitted
     * values agree; the server independently re-clamps and validates. Calling this method from a
     * thread other than the client thread is unsupported.</p>
     *
     * @param tuning            five-axis draft; {@code null} maps to {@link GroundTuning#STOCK}
     * @param differentialOffset differential offset; {@code null} maps to {@link Differential#ZERO}
     * @param presetName        optional display name, normalized by the platform
     * @return {@code true} when the payload was handed to the network layer; {@code false} when
     *         the platform channel is unavailable or detached
     * @since 1.8
     */
    public boolean submit(GroundTuning tuning, Differential differentialOffset,
                          String presetName) {
        if (submitter == null) {
            return false;
        }
        return submitter.submit(bounds.clamp(tuning), differentialOffset, presetName);
    }

    /** Platform-provided submission callback; implementations must not call it before assignment. */
    @FunctionalInterface
    public interface GroundTuningSubmitter {
        /**
         * Sends one validated draft through the platform's server-authoritative channel.
         *
         * @return {@code true} when the frame was sent
         */
        boolean submit(GroundTuning tuning, Differential differentialOffset, String presetName);
    }

    private static String normalizeDrivetrain(String value) {
        if (value == null) {
            return "";
        }
        return switch (value.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "FWD", "RWD", "AWD" -> value.trim().toUpperCase(java.util.Locale.ROOT);
            default -> "";
        };
    }
}
