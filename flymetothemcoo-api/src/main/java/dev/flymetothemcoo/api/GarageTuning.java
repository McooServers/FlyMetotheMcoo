package dev.flymetothemcoo.api;

import java.util.Objects;
import java.util.function.Consumer;

/** Read-only selection in the local player's garage, independent of the mounted vehicle.
 * @since 1.11
 */
public record GarageTuning(String instanceId, String definitionId, String name, Specs specs) {
    /** A null differential denotes a legacy pack without a configurable drivetrain. */
    public record Specs(GroundTuningBounds bounds, Differential differential) {}

    private static Consumer<GarageTuning> editor;
    private static String label;

    /** Register once on the client thread. Returns false if another editor is installed. */
    public static boolean register(String translationKey, Consumer<GarageTuning> opener) {
        if (editor!=null) return false;
        label=Objects.requireNonNull(translationKey);
        editor=Objects.requireNonNull(opener);
        return true;
    }

    public static String labelKey() { return label; }
    public void open() { if (editor!=null) editor.accept(this); }
}
