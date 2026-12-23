package dev.flymetothemcoo.api;

/**
 * One ground-tuning preset offered to a {@link GroundTuningAddon} (API 1.10).
 *
 * <p>The platform fuses official presets with pack-authored presets before handing them to a
 * third-party tuning editor. Applying a preset still goes through
 * {@link GroundTuningContext#submit(GroundTuning, Differential, String)} or its advanced overload
 * and the server-authoritative tuning channel.</p>
 *
 * @param id             stable preset identifier
 * @param nameKey        localization key for the display name, never {@code null}
 * @param name           fallback display name, never {@code null}
 * @param descriptionKey localization key for the description, never {@code null}
 * @param description    fallback description, never {@code null}
 * @param tuning         five-axis preset tuning, never {@code null}
 * @param advancedTuning 21-axis advanced preset tuning, never {@code null}
 * @param differentialOffset differential preset offset, never {@code null}
 * @since 1.10
 */
public record GroundTuningPreset(String id, String nameKey, String name, String descriptionKey,
                                 String description, GroundTuning tuning,
                                 GroundAdvancedTuning advancedTuning,
                                 Differential differentialOffset) {

    /** Creates a null-safe immutable ground tuning preset. */
    public GroundTuningPreset {
        id = id == null ? "" : id;
        nameKey = nameKey == null ? "" : nameKey;
        name = name == null ? "" : name;
        descriptionKey = descriptionKey == null ? "" : descriptionKey;
        description = description == null ? "" : description;
        tuning = tuning == null ? GroundTuning.STOCK : tuning;
        advancedTuning = advancedTuning == null ? GroundAdvancedTuning.STOCK : advancedTuning;
        differentialOffset = differentialOffset == null ? Differential.ZERO : differentialOffset;
    }
}
