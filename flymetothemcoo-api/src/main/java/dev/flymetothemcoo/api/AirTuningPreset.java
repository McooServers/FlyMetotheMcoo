package dev.flymetothemcoo.api;

/**
 * One airborne-tuning preset offered to an {@link AirTuningAddon} (API 1.10 / 1.13).
 *
 * <p>The platform fuses official presets with pack-authored presets before handing them to a
 * third-party tuning editor. Applying a preset still goes through
 * {@link AirTuningContext#submit(AirTuning, String)} or
 * {@link AirTuningContext#submit(AirTuning, AirAdvancedTuning, String)} and the
 * server-authoritative tuning channel.</p>
 *
 * @param id             stable preset identifier
 * @param nameKey        localization key for the display name, never {@code null}
 * @param name           fallback display name, never {@code null}
 * @param descriptionKey localization key for the description, never {@code null}
 * @param description    fallback description, never {@code null}
 * @param tuning         five-axis preset tuning, never {@code null}
 * @param advanced       twelve fixed-wing advanced axes; stock for other profiles
 * @since 1.10
 */
public record AirTuningPreset(String id, String nameKey, String name, String descriptionKey,
                              String description, AirTuning tuning,
                              AirAdvancedTuning advanced) {

    /**
     * API 1.10 compatibility constructor: no fixed-wing advanced axes.
     *
     * @param id             stable preset identifier
     * @param nameKey        localization key for the display name
     * @param name           fallback display name
     * @param descriptionKey localization key for the description
     * @param description    fallback description
     * @param tuning         five-axis preset tuning
     * @since 1.10
     */
    public AirTuningPreset(String id, String nameKey, String name, String descriptionKey,
                           String description, AirTuning tuning) {
        this(id, nameKey, name, descriptionKey, description, tuning, AirAdvancedTuning.STOCK);
    }

    /** Creates a null-safe immutable airborne tuning preset. */
    public AirTuningPreset {
        id = id == null ? "" : id;
        nameKey = nameKey == null ? "" : nameKey;
        name = name == null ? "" : name;
        descriptionKey = descriptionKey == null ? "" : descriptionKey;
        description = description == null ? "" : description;
        tuning = tuning == null ? AirTuning.STOCK : tuning;
        advanced = advanced == null ? AirAdvancedTuning.STOCK : advanced;
    }
}
