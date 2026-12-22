package dev.flymetothemcoo.api;

/**
 * Read-only per-instance tuning context handed to a {@link GroundTuningAddon} (API 1.8 / 1.9).
 *
 * <p>The platform builds a fresh immutable snapshot whenever the editor is opened. Values mirror
 * the server-authoritative garage state: {@code currentTuning} is the persisted per-instance
 * five-axis tuning, {@code currentAdvancedTuning} the persisted 21 advanced axes, {@code bounds}
 * is the pack's authored allowed range, and the differential fields split the authored stock
 * configuration from the current tuning offset.</p>
 *
 * <p>Submissions must go through {@link #submit}; the platform translates them into the
 * server-authoritative {@code v4/apply_ground_tuning} payload. The server remains the final
 * authority and may reject a frame (for example while airborne or moving).</p>
 *
 * <p><strong>API 1.8 source/binary compatibility:</strong> the original ten-argument constructor
 * still exists and fills {@code currentAdvancedTuning} with {@link GroundAdvancedTuning#STOCK}.
 * The original three-argument {@link #submit(GroundTuning, Differential, String)} is unchanged;
 * the platform's submitter keeps the instance's persisted advanced axes when a legacy 1.8 add-on
 * uses it, so a legacy editor can never silently reset the player's advanced setup.</p>
 *
 * @param instanceId                server-issued vehicle instance UUID string
 * @param definitionId              vehicle pack definition id
 * @param displayName               localized or fallback vehicle display name
 * @param currentTuning             persisted five-axis tuning of this instance
 * @param bounds                    pack-authored allowed tuning range
 * @param drivetrainType            {@code ""}, {@code "FWD"}, {@code "RWD"} or {@code "AWD"}
 * @param stockDifferential         authored differential configuration
 * @param currentDifferentialOffset current per-instance differential tuning offset
 * @param presetName                persisted preset name, never {@code null}
 * @param currentAdvancedTuning     persisted 21-axis advanced tuning, never {@code null}
 * @param submitter                 platform submission callback; may be {@code null} when detached
 * @since 1.8
 */
public record GroundTuningContext(String instanceId, String definitionId, String displayName,
                                  GroundTuning currentTuning, GroundTuningBounds bounds,
                                  String drivetrainType, Differential stockDifferential,
                                  Differential currentDifferentialOffset, String presetName,
                                  GroundAdvancedTuning currentAdvancedTuning,
                                  GroundTuningSubmitter submitter) {

    /**
     * API 1.8 compatibility constructor: no advanced snapshot and no advanced submitter. The
     * platform still preserves a persisted advanced setup through its own submitter adapter.
     *
     * @since 1.8
     */
    public GroundTuningContext(String instanceId, String definitionId, String displayName,
                               GroundTuning currentTuning, GroundTuningBounds bounds,
                               String drivetrainType, Differential stockDifferential,
                               Differential currentDifferentialOffset, String presetName,
                               GroundTuningSubmitter submitter) {
        this(instanceId, definitionId, displayName, currentTuning, bounds, drivetrainType,
                stockDifferential, currentDifferentialOffset, presetName,
                GroundAdvancedTuning.STOCK, submitter);
    }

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
        currentAdvancedTuning = currentAdvancedTuning == null
                ? GroundAdvancedTuning.STOCK : currentAdvancedTuning;
    }

    /**
     * Submits a five-axis draft through the platform's server-authoritative channel.
     *
     * <p>The draft is clamped to {@link #bounds} before sending so the preview and the submitted
     * values agree; the server independently re-clamps and validates. A legacy 1.8 add-on that
     * only edits the five base axes keeps the instance's current advanced setup.</p>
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

    /**
     * Submits the full 1.9 draft (including all 21 advanced axes).
     *
     * <p>The submitter's four-argument default delegates to the three-argument form, so an old
     * platform that only knows five axes still works; this platform overrides it and forwards the
     * advanced values into the same server-authoritative channel.</p>
     *
     * @param tuning            five-axis draft; {@code null} maps to {@link GroundTuning#STOCK}
     * @param differentialOffset differential offset; {@code null} maps to {@link Differential#ZERO}
     * @param advanced          advanced axes; {@code null} maps to
     *                          {@link GroundAdvancedTuning#STOCK}
     * @param presetName        optional display name, normalized by the platform
     * @return {@code true} when the payload was handed to the network layer
     * @since 1.9
     */
    public boolean submit(GroundTuning tuning, Differential differentialOffset,
                          GroundAdvancedTuning advanced, String presetName) {
        if (submitter == null) {
            return false;
        }
        GroundAdvancedTuning value = advanced == null
                ? GroundAdvancedTuning.STOCK : advanced;
        return submitter.submit(bounds.clamp(tuning), differentialOffset, value, presetName);
    }

    /** Platform-provided submission callback; implementations must not call it before assignment. */
    @FunctionalInterface
    public interface GroundTuningSubmitter {
        /**
         * Sends one validated five-axis draft through the platform's server-authoritative channel.
         *
         * @return {@code true} when the frame was sent
         * @since 1.8
         */
        boolean submit(GroundTuning tuning, Differential differentialOffset, String presetName);

        /**
         * Sends one full draft with advanced axes. The default drops the advanced values and
         * delegates to the three-argument form for compatibility with a 1.8 host.
         *
         * @return {@code true} when the frame was sent
         * @since 1.9
         */
        default boolean submit(GroundTuning tuning, Differential differentialOffset,
                               GroundAdvancedTuning advanced, String presetName) {
            return submit(tuning, differentialOffset, presetName);
        }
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