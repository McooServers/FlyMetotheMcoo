package dev.flymetothemcoo.api;

import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Read-only selection in the local player's garage, independent of the mounted vehicle.
 * @since 1.11
 */
public record GarageTuning(String instanceId, String definitionId, String name, Specs specs) {
    /** A null differential denotes a legacy pack without a configurable drivetrain. */
    public record Specs(GroundTuningBounds bounds, Differential differential) {}

    private static Consumer<GarageTuning> editor;
    private static String label;
    private static Supplier<String> disabledReason = () -> null;

    /** Register once on the client thread. Returns false if another editor is installed. */
    public static boolean register(String translationKey, Consumer<GarageTuning> opener) {
        return register(translationKey, opener, () -> null);
    }

    /** The reason supplier returns a tooltip translation key, or null when editing is allowed. */
    public static boolean register(String translationKey, Consumer<GarageTuning> opener, Supplier<String> reason) {
        if (editor!=null) return false;
        Objects.requireNonNull(opener);
        Objects.requireNonNull(reason);
        label=Objects.requireNonNull(translationKey);
        editor=opener;
        disabledReason=reason;
        return true;
    }

    public static String labelKey() { return label; }
    public static String disabledReasonKey() { return disabledReason.get(); }
    public void open() { if (editor!=null && disabledReasonKey()==null) editor.accept(this); }
}
