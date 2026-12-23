package dev.flymetothemcoo.core.render;

import dev.flymetothemcoo.core.appearance.LightCustomSlot;
import dev.flymetothemcoo.core.pack.PackSecurity;
import dev.flymetothemcoo.core.pack.StrictJson;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure-Java light definition model used by both server-side pack validation and client rendering.
 *
 * <p>The format is intentionally tolerant: unknown variables are accepted (they evaluate to 0 at
 * runtime) so third-party light sets never reject a whole pack just because they reference a
 * reserved emission variable.</p>
 */
public final class LightDefinition {
    public static final int MAX_ANIMATIONS_PER_LIGHT = 8;
    public static final int MAX_COMPONENTS_PER_LIGHT = 8;
    public static final int MAX_OBJECT_NAME_LENGTH = 128;
    public static final float MAX_COORDINATE = 4096.0f;

    private final String objectName;
    private final boolean emissive;
    private final boolean independent;
    private final int colorRgb;
    private final float[] center;
    private final List<BrightnessAnimation> brightnessAnimations;
    private final List<BlendableComponent> blendableComponents;
    private final LightCustomSlot customSlot;

    public LightDefinition(String objectName, boolean emissive, int colorRgb, float[] center,
                           List<BrightnessAnimation> brightnessAnimations,
                           List<BlendableComponent> blendableComponents) {
        this(objectName, emissive, false, colorRgb, center, brightnessAnimations,
                blendableComponents, null);
    }

    /** Full constructor with the optional pack-authored customization slot override. */
    public LightDefinition(String objectName, boolean emissive, int colorRgb, float[] center,
                           List<BrightnessAnimation> brightnessAnimations,
                           List<BlendableComponent> blendableComponents,
                           LightCustomSlot customSlot) {
        this(objectName, emissive, false, colorRgb, center, brightnessAnimations,
                blendableComponents, customSlot);
    }

    private LightDefinition(String objectName, boolean emissive, boolean independent, int colorRgb, float[] center,
                            List<BrightnessAnimation> brightnessAnimations,
                            List<BlendableComponent> blendableComponents,
                            LightCustomSlot customSlot) {
        this.objectName = normalizeObjectName(objectName);
        this.emissive = emissive;
        this.independent = independent;
        if (colorRgb < 0 || colorRgb > 0xFFFFFF) {
            throw new IllegalArgumentException("LIGHTS_INVALID: color must be a 24-bit RGB value");
        }
        this.colorRgb = colorRgb;
        this.center = center == null ? null : normalizeVector(center, "center");
        this.brightnessAnimations = copyAnimations(brightnessAnimations);
        this.blendableComponents = copyComponents(blendableComponents);
        this.customSlot = customSlot;
    }

    public String objectName() {
        return objectName;
    }

    public boolean emissive() {
        return emissive;
    }

    public boolean independent() {
        return independent;
    }

    public int colorRgb() {
        return colorRgb;
    }

    public float[] center() {
        return center == null ? null : center.clone();
    }

    public List<BrightnessAnimation> brightnessAnimations() {
        return brightnessAnimations;
    }

    public List<BlendableComponent> blendableComponents() {
        return blendableComponents;
    }

    /** @return the pack-authored custom color slot override, or {@code null} for automatic rules */
    public LightCustomSlot customSlot() {
        return customSlot;
    }

    /** Parsed file plus non-fatal warnings (currently reserved for future tolerant checks). */
    public record Result(List<LightDefinition> lights, List<String> warnings) {
        public Result {
            lights = lights == null ? List.of() : List.copyOf(lights);
            warnings = warnings == null ? List.of() : List.copyOf(warnings);
        }
    }

    /** One brightness driver sampled per frame from the client's light state. */
    public record BrightnessAnimation(
            String variable,
            boolean negated,
            String animationType,
            float clampMin,
            float clampMax,
            float[] axis,
            float offset) {

        public BrightnessAnimation {
            if (variable == null || variable.isBlank()) {
                throw new IllegalArgumentException("LIGHTS_INVALID: animation variable must not be blank");
            }
            String raw = variable.trim();
            if (raw.startsWith("!")) {
                negated = !negated;
                raw = raw.substring(1).trim();
            }
            if (raw.isEmpty() || raw.length() > 64 || !isIdentifier(raw)) {
                throw new IllegalArgumentException(
                        "LIGHTS_INVALID: invalid animation variable: " + variable);
            }
            variable = raw;
            animationType = animationType == null || animationType.isBlank()
                    ? "visibility" : animationType.trim().toLowerCase(Locale.ROOT);
            if (!"visibility".equals(animationType) && !"inhibitor".equals(animationType)
                    && !"translation".equals(animationType)) {
                throw new IllegalArgumentException(
                        "LIGHTS_INVALID: animation_type must be visibility/inhibitor/translation");
            }
            clampMin = Float.isFinite(clampMin) ? clampMin : 0f;
            clampMax = Float.isFinite(clampMax) ? clampMax : 1f;
            if (clampMax < clampMin) {
                float swap = clampMin;
                clampMin = clampMax;
                clampMax = swap;
            }
            axis = normalizeVector(axis, "animation axis");
            offset = Float.isFinite(offset) ? offset : 0f;
        }

        @Override
        public float[] axis() {
            return axis.clone();
        }
    }

    /**
     * Optional additive flare/beam anchor in model space.
     *
     * <p>{@code beamDiameter}/{@code beamLength} are the authored cone dimensions (model pixels).
     * A component with either value at zero is a flare-only component; the Civilian Aviation
     * light sets use this to keep navigation/strobe lamps from casting long ground beams.</p>
     */
    public record BlendableComponent(
            float[] pos,
            float[] axis,
            float flareWidth,
            float flareHeight,
            float beamDiameter,
            float beamLength) {

        public BlendableComponent {
            pos = normalizeVector(pos, "component pos");
            axis = normalizeVector(axis, "component axis");
            if (!Float.isFinite(flareWidth) || flareWidth < 0f
                    || !Float.isFinite(flareHeight) || flareHeight < 0f) {
                throw new IllegalArgumentException(
                        "LIGHTS_INVALID: flare dimensions must be finite and >= 0");
            }
            if (!Float.isFinite(beamDiameter) || beamDiameter < 0f
                    || !Float.isFinite(beamLength) || beamLength < 0f) {
                throw new IllegalArgumentException(
                        "LIGHTS_INVALID: beam dimensions must be finite and >= 0");
            }
        }

        /** Backwards-compatible flare-only constructor used by older third-party packs/tests. */
        public BlendableComponent(float[] pos, float[] axis, float flareWidth, float flareHeight) {
            this(pos, axis, flareWidth, flareHeight, 0f, 0f);
        }

        @Override
        public float[] pos() {
            return pos.clone();
        }

        @Override
        public float[] axis() {
            return axis.clone();
        }
    }

    /**
     * Parses a lights JSON file. Accepts a root array, a {@code {"lights":[...]}} wrapper, or a
     * single light object so common third-party layouts keep working.
     */
    public static Result parse(String json) {
        Object parsed;
        try {
            parsed = StrictJson.parse(json, PackSecurity.MAX_VEHICLE_JSON_DEPTH);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("LIGHTS_INVALID: " + exception.getMessage(), exception);
        }
        List<Object> entries;
        if (parsed instanceof List<?> list) {
            entries = new ArrayList<>(list);
        } else {
            Map<String, Object> root = StrictJson.requireObject(parsed, "lights root");
            Object nested = root.get("lights");
            if (nested != null) {
                entries = new ArrayList<>(StrictJson.requireArray(nested, "lights"));
            } else {
                entries = List.of(parsed);
            }
        }
        if (entries.size() > PackSecurity.MAX_LIGHTS_COUNT) {
            throw new IllegalArgumentException("LIGHTS_INVALID: too many light definitions: "
                    + entries.size() + " > " + PackSecurity.MAX_LIGHTS_COUNT);
        }
        List<LightDefinition> lights = new ArrayList<>(entries.size());
        List<String> warnings = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            lights.add(parseEntry(entries.get(i), i, warnings));
        }
        return new Result(lights, warnings);
    }

    private static LightDefinition parseEntry(Object value, int index, List<String> warnings) {
        Map<String, Object> object = StrictJson.requireObject(value, "lights[" + index + "]");
        String objectName = requireString(object, "objectName", "object_name", "lights[" + index + "]");
        boolean emissive = booleanValue(object.get("emissive"), false, "emissive");
        boolean independent = booleanValue(object.get("independent"), false, "independent");
        int color = readColor(object);
        float[] center = object.containsKey("center")
                ? readVector(object.get("center"), 3, "center") : null;
        List<BrightnessAnimation> animations = readAnimations(object, index, warnings);
        List<BlendableComponent> components = readComponents(object, index);
        LightCustomSlot customSlot = readCustomSlot(object);
        return new LightDefinition(objectName, emissive, independent, color, center, animations,
                components, customSlot);
    }

    private static LightCustomSlot readCustomSlot(Map<String, Object> object) {
        Object raw = firstPresent(object, "customSlot", "custom_slot");
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof String text)) {
            throw new IllegalArgumentException(
                    "LIGHTS_INVALID: custom_slot must be a string");
        }
        try {
            return LightCustomSlot.fromName(text);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException(exception.getMessage(), exception);
        }
    }

    private static List<BrightnessAnimation> readAnimations(Map<String, Object> object, int index,
                                                            List<String> warnings) {
        Object raw = firstPresent(object, "brightnessAnimations", "brightness_animations");
        if (raw == null) {
            return List.of();
        }
        List<Object> array = StrictJson.requireArray(raw, "lights[" + index + "].brightnessAnimations");
        int limit = Math.min(array.size(), MAX_ANIMATIONS_PER_LIGHT);
        if (array.size() > MAX_ANIMATIONS_PER_LIGHT) {
            warnings.add("event=lights.truncated section=brightnessAnimations count=" + array.size());
        }
        List<BrightnessAnimation> result = new ArrayList<>(limit);
        for (int i = 0; i < limit; i++) {
            Map<String, Object> entry = StrictJson.requireObject(array.get(i),
                    "brightnessAnimations[" + i + "]");
            String variable = requireString(entry, "variable", null,
                    "brightnessAnimations[" + i + "].variable");
            String type = stringValue(firstPresent(entry, "animationType", "animation_type"),
                    "visibility");
            result.add(new BrightnessAnimation(variable, false, type,
                    floatValue(entry.get("clampMin"), 0f),
                    floatValue(entry.get("clampMax"), 1f),
                    readVector(entry.get("axis"), 3, "animation axis"),
                    floatValue(entry.get("offset"), 0f)));
        }
        return result;
    }

    private static List<BlendableComponent> readComponents(Map<String, Object> object, int index) {
        Object raw = firstPresent(object, "blendableComponents", "blendable_components", "components");
        if (raw == null) {
            return List.of();
        }
        List<Object> array = StrictJson.requireArray(raw, "lights[" + index + "].blendableComponents");
        int limit = Math.min(array.size(), MAX_COMPONENTS_PER_LIGHT);
        List<BlendableComponent> result = new ArrayList<>(limit);
        for (int i = 0; i < limit; i++) {
            Map<String, Object> entry = StrictJson.requireObject(array.get(i),
                    "blendableComponents[" + i + "]");
            result.add(new BlendableComponent(
                    readVector(entry.get("pos"), 3, "component pos"),
                    readVector(entry.get("axis"), 3, "component axis"),
                    floatValue(firstPresent(entry, "flareWidth", "flare_width"), 0f),
                    floatValue(firstPresent(entry, "flareHeight", "flare_height"), 0f),
                    floatValue(firstPresent(entry, "beamDiameter", "beam_diameter"), 0f),
                    floatValue(firstPresent(entry, "beamLength", "beam_length"), 0f)));
        }
        return result;
    }

    private static int readColor(Map<String, Object> object) {
        Object rgb = object.get("color_rgb");
        if (rgb instanceof Number number) {
            int value = number.intValue();
            if (value < 0 || value > 0xFFFFFF) {
                throw new IllegalArgumentException("LIGHTS_INVALID: color_rgb out of range");
            }
            return value;
        }
        Object color = object.get("color");
        if (color == null) {
            return 0xFFFFFF;
        }
        if (!(color instanceof String text)) {
            throw new IllegalArgumentException("LIGHTS_INVALID: color must be a 6-digit hex string");
        }
        String hex = text.trim();
        if (hex.startsWith("#")) {
            hex = hex.substring(1);
        }
        if (hex.length() != 6) {
            throw new IllegalArgumentException("LIGHTS_INVALID: color must be a 6-digit hex string");
        }
        try {
            return Integer.parseInt(hex, 16);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("LIGHTS_INVALID: invalid color: " + text, exception);
        }
    }

    private static float[] readVector(Object raw, int size, String field) {
        if (raw == null) {
            return field.contains("axis") ? new float[] {0f, 1f, 0f} : new float[size];
        }
        if (raw instanceof Map<?, ?> map) {
            float[] result = new float[3];
            result[0] = floatValue(map.get("x"), 0f);
            result[1] = floatValue(map.get("y"), field.contains("axis") ? 1f : 0f);
            result[2] = floatValue(map.get("z"), 0f);
            return result;
        }
        List<Object> list = StrictJson.requireArray(raw, field);
        if (list.size() != size) {
            throw new IllegalArgumentException("LIGHTS_INVALID: " + field + " must have " + size
                    + " values");
        }
        float[] result = new float[size];
        for (int i = 0; i < size; i++) {
            Object element = list.get(i);
            if (!(element instanceof Number number)) {
                throw new IllegalArgumentException("LIGHTS_INVALID: " + field + " must contain numbers");
            }
            result[i] = number.floatValue();
        }
        return normalizeVector(result, field);
    }

    private static float[] normalizeVector(float[] raw, String field) {
        if (raw == null || raw.length != 3) {
            return field.contains("axis") ? new float[] {0f, 1f, 0f} : new float[] {0f, 0f, 0f};
        }
        float[] result = new float[3];
        for (int i = 0; i < 3; i++) {
            if (!Float.isFinite(raw[i]) || Math.abs(raw[i]) > MAX_COORDINATE) {
                throw new IllegalArgumentException("LIGHTS_INVALID: " + field + " out of bounds");
            }
            result[i] = raw[i];
        }
        return result;
    }

    private static List<BrightnessAnimation> copyAnimations(List<BrightnessAnimation> source) {
        if (source == null || source.isEmpty()) {
            return List.of();
        }
        List<BrightnessAnimation> result = new ArrayList<>(
                Math.min(source.size(), MAX_ANIMATIONS_PER_LIGHT));
        for (BrightnessAnimation animation : source) {
            if (animation != null && result.size() < MAX_ANIMATIONS_PER_LIGHT) {
                result.add(animation);
            }
        }
        return List.copyOf(result);
    }

    private static List<BlendableComponent> copyComponents(List<BlendableComponent> source) {
        if (source == null || source.isEmpty()) {
            return List.of();
        }
        List<BlendableComponent> result = new ArrayList<>(
                Math.min(source.size(), MAX_COMPONENTS_PER_LIGHT));
        for (BlendableComponent component : source) {
            if (component != null && result.size() < MAX_COMPONENTS_PER_LIGHT) {
                result.add(component);
            }
        }
        return List.copyOf(result);
    }

    private static String requireString(Map<String, Object> object, String key, String alias,
                                       String field) {
        Object value = object.get(key);
        if (value == null && alias != null) {
            value = object.get(alias);
        }
        if (!(value instanceof String text) || text.isBlank()) {
            throw new IllegalArgumentException("LIGHTS_INVALID: " + field + " must not be blank");
        }
        return text;
    }

    private static Object firstPresent(Map<String, Object> object, String... keys) {
        for (String key : keys) {
            if (object.containsKey(key)) {
                return object.get(key);
            }
        }
        return null;
    }

    private static String stringValue(Object raw, String fallback) {
        return raw instanceof String text && !text.isBlank() ? text : fallback;
    }

    private static boolean booleanValue(Object raw, boolean fallback, String field) {
        if (raw == null) {
            return fallback;
        }
        if (!(raw instanceof Boolean value)) {
            throw new IllegalArgumentException("LIGHTS_INVALID: " + field + " must be a boolean");
        }
        return value;
    }

    private static float floatValue(Object raw, float fallback) {
        if (raw == null) {
            return fallback;
        }
        if (!(raw instanceof Number number)) {
            throw new IllegalArgumentException("LIGHTS_INVALID: expected a number");
        }
        float value = number.floatValue();
        if (!Float.isFinite(value)) {
            throw new IllegalArgumentException("LIGHTS_INVALID: non-finite number");
        }
        return value;
    }

    private static String normalizeObjectName(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("LIGHTS_INVALID: objectName must not be blank");
        }
        String value = raw.trim();
        if (value.length() > MAX_OBJECT_NAME_LENGTH) {
            throw new IllegalArgumentException("LIGHTS_INVALID: objectName too long");
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < 0x20 || c == 0x7F) {
                throw new IllegalArgumentException("LIGHTS_INVALID: objectName contains control chars");
            }
        }
        return value;
    }

    private static boolean isIdentifier(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '_' || c == '.' || c == '-';
            if (!ok) {
                return false;
            }
        }
        return true;
    }
}
