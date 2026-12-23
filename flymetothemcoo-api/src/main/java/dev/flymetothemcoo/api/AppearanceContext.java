package dev.flymetothemcoo.api;

import java.util.List;

/**
 * Read-only per-instance appearance context handed to an {@link AppearanceAddon} (API 1.10).
 *
 * <p>The platform builds a fresh immutable snapshot whenever the appearance workshop entry is
 * opened. {@code currentAppearance} is the server-authoritative persisted appearance of the
 * selected instance, {@code presets} is the resolved preset list (pack-authored when the pack
 * declares any, otherwise the official catalogue), and {@code packAuthoredPresets} tells the
 * add-on which catalogue it is looking at.</p>
 *
 * <p>Submissions must go through {@link #submit(VehicleAppearance)}; the platform translates them
 * into the server-authoritative {@code v4/apply_appearance} payload. The server remains the final
 * authority for ownership, bounds and per-vehicle-type capability rules.</p>
 *
 * @param instanceId        server-issued vehicle instance UUID string
 * @param definitionId      vehicle pack definition id
 * @param displayName       localized or fallback vehicle display name
 * @param airborne          {@code true} for AIR vehicles, {@code false} for GROUND vehicles
 * @param currentAppearance persisted appearance of this instance, never {@code null}
 * @param presets           resolved preset catalogue, never {@code null}
 * @param packAuthoredPresets whether {@code presets} came from the vehicle pack
 * @param submitter         platform submission callback; may be {@code null} when detached
 * @since 1.10
 */
public record AppearanceContext(String instanceId, String definitionId, String displayName,
                                boolean airborne, VehicleAppearance currentAppearance,
                                List<AppearancePreset> presets, boolean packAuthoredPresets,
                                AppearanceSubmitter submitter) {

    /** Creates a null-safe immutable appearance context. */
    public AppearanceContext {
        instanceId = instanceId == null ? "" : instanceId;
        definitionId = definitionId == null ? "" : definitionId;
        displayName = displayName == null ? "" : displayName;
        currentAppearance = currentAppearance == null
                ? VehicleAppearance.DEFAULT : currentAppearance;
        presets = presets == null ? List.of() : List.copyOf(presets);
    }

    /**
     * Submits an appearance draft through the platform's server-authoritative channel.
     *
     * <p>The draft is sanitized for the current vehicle type before sending so a GROUND vehicle
     * can never request smoke and an AIR vehicle can never request chassis ambient light. The
     * server independently re-validates ownership and capability rules.</p>
     *
     * @param appearance appearance draft; {@code null} maps to {@link VehicleAppearance#DEFAULT}
     * @return {@code true} when the payload was handed to the network layer; {@code false} when
     *         the platform channel is unavailable or detached
     * @since 1.10
     */
    public boolean submit(VehicleAppearance appearance) {
        if (submitter == null) {
            return false;
        }
        VehicleAppearance value = appearance == null ? VehicleAppearance.DEFAULT : appearance;
        return submitter.submit(value.sanitize(airborne));
    }

    /** Platform-provided appearance submission callback. */
    @FunctionalInterface
    public interface AppearanceSubmitter {
        /**
         * Sends one sanitized appearance through the platform's server-authoritative channel.
         *
         * @param appearance sanitized appearance draft
         * @return {@code true} when the frame was sent
         * @since 1.10
         */
        boolean submit(VehicleAppearance appearance);
    }
}
