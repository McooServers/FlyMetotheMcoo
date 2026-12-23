package dev.flymetothemcoo.api;

/**
 * One appearance preset offered to a {@link AppearanceAddon} (API 1.10).
 *
 * <p>The platform fuses official presets with pack-authored presets before handing them to a
 * third-party appearance editor. Everything in this record is presentation data: applying the
 * preset still goes through {@link AppearanceContext#submit(VehicleAppearance)} and the
 * server-authoritative appearance channel.</p>
 *
 * @param id             stable preset identifier
 * @param nameKey        localization key for the display name, never {@code null}
 * @param name           fallback display name, never {@code null}
 * @param descriptionKey localization key for the description, never {@code null}
 * @param description    fallback description, never {@code null}
 * @param appearance     complete preset appearance, never {@code null}
 * @since 1.10
 */
public record AppearancePreset(String id, String nameKey, String name, String descriptionKey,
                               String description, VehicleAppearance appearance) {

    /** Creates a null-safe immutable appearance preset. */
    public AppearancePreset {
        id = id == null ? "" : id;
        nameKey = nameKey == null ? "" : nameKey;
        name = name == null ? "" : name;
        descriptionKey = descriptionKey == null ? "" : descriptionKey;
        description = description == null ? "" : description;
        appearance = appearance == null ? VehicleAppearance.DEFAULT : appearance;
    }
}
