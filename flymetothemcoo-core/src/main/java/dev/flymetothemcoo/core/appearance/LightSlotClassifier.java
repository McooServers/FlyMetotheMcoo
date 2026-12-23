package dev.flymetothemcoo.core.appearance;

import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.render.LightDefinition;
import java.util.Locale;
import java.util.Set;

/**
 * Decides which authored light may be recolored and into which slot.
 *
 * <p>Safety and cockpit lights are hard-locked to their factory colors: brake/reverse/turn/hazard
 * lights must keep their legal meaning, and instrument/engine-glow lamps must not turn into
 * decorative ambient lights. Packs may override any decision with an explicit {@code custom_slot};
 * {@code "none"} locks a light, {@code "primary"}/{@code "accent"} opts in deliberately.</p>
 *
 * <p>Pure and allocation-light; callers should cache the result per parsed light list because the
 * classifier is invoked from the render path.</p>
 */
public final class LightSlotClassifier {
    /** Brake / reverse / turn / hazard / navigation must never be recolored. */
    private static final Set<String> SAFETY_VARIABLES = Set.of(
            "brake_light", "brake_lights", "reverse_light", "reverse_lights",
            "turn_left_light", "turn_right_light", "turn_signal_left", "turn_signal_right",
            "left_turn_light", "right_turn_light", "hazard_light", "hazard_lights",
            "navigation_light");

    /** Cockpit / instrument object-name keywords (lowercase, substring match). */
    private static final Set<String> COCKPIT_KEYWORDS = Set.of(
            "cockpit", "glovebox", "radio", "dash", "mach", "fuellow", "battery", "genoff",
            "mag", "pbrake", "autopilot", "oillow", "spotlight", "gearin", "gearout");

    /** Exact cockpit/navigation object names (lowercase, '&' prefix stripped). */
    private static final Set<String> COCKPIT_EXACT = Set.of(
            "light_nav", "light_strobe", "light_taxi", "light_land", "power bus");

    /** Cockpit runtime variables that never justify a custom color on their own. */
    private static final Set<String> COCKPIT_RUNTIME_VARIABLES = Set.of(
            "fuel", "electric_power", "gear_setpoint", "gear_moving", "engines_on",
            "engines_running");
    private static final String[] COCKPIT_RUNTIME_PREFIXES = {
            "engine_magneto", "engine_running", "engine_starter"};

    /** Variables that identify a real exterior lamp; "contains any cockpit var" checks stop here. */
    private static final Set<String> MAIN_LIGHT_VARIABLES = Set.of(
            "headlight", "headlights", "landing_light", "taxi_light", "flight_speed",
            "strobe_light", "beacon_light", "navigation_light");

    private LightSlotClassifier() {
    }

    /**
     * Classifies one light definition.
     *
     * @param light       parsed pack light; {@code null} yields {@link LightCustomSlot#NONE}
     * @param vehicleType the owning definition's type; never {@code null} in production
     */
    public static LightCustomSlot classify(LightDefinition light, VehicleType vehicleType) {
        if (light == null) {
            return LightCustomSlot.NONE;
        }
        if (light.customSlot() != null) {
            return light.customSlot();
        }
        for (LightDefinition.BrightnessAnimation animation : light.brightnessAnimations()) {
            if (SAFETY_VARIABLES.contains(animation.variable().toLowerCase(Locale.ROOT))) {
                return LightCustomSlot.NONE;
            }
        }
        String objectName = normalizeObjectName(light.objectName());
        if (matchesCockpitObject(objectName)) {
            return LightCustomSlot.NONE;
        }
        if (light.independent() && light.brightnessAnimations().isEmpty()) {
            return LightCustomSlot.NONE;
        }
        if (onlyCockpitRuntimeVariables(light)) {
            return LightCustomSlot.NONE;
        }
        if (vehicleType == VehicleType.GROUND) {
            return classifyGround(light, objectName);
        }
        if (vehicleType == VehicleType.AIR) {
            return classifyAir(light);
        }
        return LightCustomSlot.NONE;
    }

    private static LightCustomSlot classifyGround(LightDefinition light, String objectName) {
        boolean hasHeadlightVariable = hasVariable(light, "headlight") || hasVariable(light, "headlights");
        if (!hasHeadlightVariable) {
            return LightCustomSlot.NONE;
        }
        boolean beam = false;
        for (LightDefinition.BlendableComponent component : light.blendableComponents()) {
            if (component.beamLength() > 0f && component.beamDiameter() > 0f) {
                beam = true;
                break;
            }
        }
        return beam || objectName.contains("headlight")
                ? LightCustomSlot.PRIMARY
                : LightCustomSlot.ACCENT;
    }

    private static LightCustomSlot classifyAir(LightDefinition light) {
        if (hasVariable(light, "landing_light") || hasVariable(light, "taxi_light")) {
            return LightCustomSlot.PRIMARY;
        }
        if (hasVariable(light, "flight_speed")) {
            return LightCustomSlot.PRIMARY;
        }
        if (hasVariable(light, "strobe_light") || hasVariable(light, "beacon_light")) {
            return LightCustomSlot.ACCENT;
        }
        return LightCustomSlot.NONE;
    }

    private static boolean onlyCockpitRuntimeVariables(LightDefinition light) {
        boolean any = false;
        for (LightDefinition.BrightnessAnimation animation : light.brightnessAnimations()) {
            String variable = animation.variable().toLowerCase(Locale.ROOT);
            any = true;
            if (MAIN_LIGHT_VARIABLES.contains(variable)) {
                return false;
            }
            if (!isCockpitRuntimeVariable(variable)) {
                return false;
            }
        }
        return any;
    }

    private static boolean isCockpitRuntimeVariable(String variable) {
        if (COCKPIT_RUNTIME_VARIABLES.contains(variable)) {
            return true;
        }
        for (String prefix : COCKPIT_RUNTIME_PREFIXES) {
            if (variable.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesCockpitObject(String objectName) {
        if (COCKPIT_EXACT.contains(objectName)) {
            return true;
        }
        for (String keyword : COCKPIT_KEYWORDS) {
            if (objectName.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    private static String normalizeObjectName(String raw) {
        String value = raw == null ? "" : raw.toLowerCase(Locale.ROOT);
        while (value.startsWith("&")) {
            value = value.substring(1);
        }
        return value;
    }

    private static boolean hasVariable(LightDefinition light, String expected) {
        for (LightDefinition.BrightnessAnimation animation : light.brightnessAnimations()) {
            if (animation.variable().equalsIgnoreCase(expected)) {
                return true;
            }
        }
        return false;
    }
}
