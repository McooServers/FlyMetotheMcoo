package dev.flymetothemcoo.core.physics;

import dev.flymetothemcoo.core.pack.JsoncStripper;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure-Java tuning document codec (Phase 7B / FR-16).
 *
 * <p>Three import formats and one export format are supported without any third-party dependency:
 * the human-readable shader-pack-style {@code key=value} {@code .txt} (default export), a hand
 * written JSON/JSONC reader, and a compact self-contained {@code FMTM1:} Base64URL clipboard share
 * code. All entry points enforce a 16 KiB text cap, reject NUL/control input and never throw on
 * malformed user data: they return a structured {@link TuningParseResult} with diagnostics.</p>
 *
 * <p>The share code layout is {@code version(1B) | flags(1B) | vehicleId(len-prefixed UTF-8) |
 * name(len-prefixed UTF-8) | axisMask(1B) | nonzero axes(int16 fixed point 1/10000) |
 * CRC16-CCITT(2B)}. Eight full axes cost 16 bytes, so a typical code stays well below 100
 * characters.</p>
 */
public final class TuningCodec {
    /** Hard cap for every text import, in UTF-8 bytes. */
    public static final int MAX_TEXT_BYTES = 16 * 1024;

    /** Hard cap for a clipboard share code, in characters. */
    public static final int MAX_SHARE_CODE_CHARS = 512;

    /** Document format version understood by this codec. */
    public static final int FORMAT_VERSION = 1;

    /** Clipboard share code prefix. */
    public static final String SHARE_CODE_PREFIX = "FMTM1:";

    /** Fixed-point scale used by the share code (four decimal places). */
    public static final int SHARE_CODE_SCALE = 10_000;

    private static final int AXIS_COUNT = 8;
    private static final int MASK_ALL = (1 << AXIS_COUNT) - 1;
    private static final int CRC16_POLY = 0x1021;
    private static final int SHARE_FLAG_HAS_NAME = 0x01;

    private TuningCodec() {
    }

    /** Parsed tuning document shared by every format. */
    public record TuningDocument(int formatVersion, String vehicleId, String name,
                                 VehicleTuning tuning) {
        public TuningDocument {
            vehicleId = vehicleId == null ? "" : vehicleId;
            tuning = tuning == null ? VehicleTuning.STOCK : tuning;
            String normalizedName = VehicleTuning.normalizeName(name);
            name = normalizedName.isEmpty() ? tuning.presetName() : normalizedName;
        }

        /** Convenience factory for an empty document of the current format. */
        public static TuningDocument of(VehicleTuning tuning) {
            return new TuningDocument(FORMAT_VERSION, "", "", tuning);
        }
    }

    /** Immutable parse outcome: either a document or a stable machine-readable error code. */
    public record TuningParseResult(boolean ok, TuningDocument document, List<String> warnings,
                                    String errorCode, String errorDetail) {
        public TuningParseResult {
            warnings = warnings == null ? List.of() : List.copyOf(warnings);
        }

        public static TuningParseResult success(TuningDocument document, List<String> warnings) {
            return new TuningParseResult(true, document, warnings, "", "");
        }

        public static TuningParseResult failure(String errorCode, String errorDetail,
                                                List<String> warnings) {
            return new TuningParseResult(false, null, warnings,
                    errorCode == null ? "INVALID_INPUT" : errorCode,
                    errorDetail == null ? "" : errorDetail);
        }

        /** {@return the parsed tuning, or {@link VehicleTuning#STOCK} when parsing failed} */
        public VehicleTuning tuningOrStock() {
            return ok && document != null ? document.tuning() : VehicleTuning.STOCK;
        }
    }

    // ------------------------------------------------------------------ TXT

    /** Exports the human-readable default {@code .txt} format. */
    public static String exportTxt(TuningDocument document) {
        TuningDocument doc = document == null
                ? new TuningDocument(FORMAT_VERSION, "", "", VehicleTuning.STOCK) : document;
        VehicleTuning tuning = doc.tuning();
        StringBuilder out = new StringBuilder(512);
        out.append("# FlyMetotheMcoo Vehicle Tuning v").append(FORMAT_VERSION).append('\n');
        out.append("# Human-readable tuning preset. Import in-game; the server validates on apply.\n");
        out.append("format_version=").append(FORMAT_VERSION).append('\n');
        out.append("vehicle_id=").append(stripControl(doc.vehicleId())).append('\n');
        out.append("name=").append(doc.name()).append('\n');
        appendTxtAxis(out, "tuning.gear_ratio", tuning.gearRatio());
        appendTxtAxis(out, "tuning.drift_balance", tuning.driftBalance());
        appendTxtAxis(out, "tuning.brake_bias", tuning.brakeBias());
        appendTxtAxis(out, "tuning.suspension", tuning.suspension());
        appendTxtAxis(out, "tuning.steering_ratio", tuning.steeringRatio());
        appendTxtAxis(out, "drivetrain.diff_split", tuning.diffSplit());
        appendTxtAxis(out, "drivetrain.diff_accel", tuning.diffAccel());
        appendTxtAxis(out, "drivetrain.diff_coast", tuning.diffCoast());
        return out.toString();
    }

    /** Parses the human-readable {@code key=value} format, tolerating unknown keys. */
    public static TuningParseResult parseTxt(String content) {
        String text = stripBom(content);
        TuningParseResult rejected = rejectText(text);
        if (rejected != null) {
            return rejected;
        }
        List<String> warnings = new ArrayList<>();
        float[] axes = new float[AXIS_COUNT];
        boolean[] seen = new boolean[AXIS_COUNT];
        Integer formatVersion = null;
        String vehicleId = "";
        String name = "";
        try {
            for (String rawLine : text.split("\\R", -1)) {
                String line = rawLine.trim();
                if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) {
                    continue;
                }
                int equals = line.indexOf('=');
                if (equals <= 0) {
                    warnings.add("invalid_line:" + abbreviate(line));
                    continue;
                }
                String key = line.substring(0, equals).trim();
                String value = line.substring(equals + 1).trim();
                switch (key) {
                    case "format_version", "formatVersion" ->
                            formatVersion = parseFormatVersion(value);
                    case "vehicle_id", "vehicleId" -> vehicleId = value;
                    case "name", "preset_name" -> name = value;
                    default -> {
                        int axis = axisIndex(key);
                        if (axis < 0) {
                            warnings.add("unknown_key:" + key);
                        } else {
                            float parsed = parseFiniteFloat(key, value);
                            applyAxis(axes, seen, axis, key, parsed, warnings);
                        }
                    }
                }
            }
            checkFormatVersion(formatVersion);
            return TuningParseResult.success(documentOf(axes, name, vehicleId), warnings);
        } catch (ParseFailure failure) {
            return TuningParseResult.failure(failure.code, failure.detail, warnings);
        }
    }

    // ------------------------------------------------------------- JSON/JSONC

    /** Parses JSON or JSONC (line/block comments and trailing commas are accepted). */
    public static TuningParseResult parseJsonc(String content) {
        String text = stripBom(content);
        TuningParseResult rejected = rejectText(text);
        if (rejected != null) {
            return rejected;
        }
        List<String> warnings = new ArrayList<>();
        try {
            String stripped = JsoncStripper.strip(text);
            JsonReader reader = new JsonReader(stripped, warnings);
            Object value = reader.readValue();
            reader.requireEnd();
            if (!(value instanceof Map<?, ?> map)) {
                throw new ParseFailure("INVALID_JSON", "root must be a JSON object");
            }
            return jsonDocument(castObject(map), warnings);
        } catch (ParseFailure failure) {
            return TuningParseResult.failure(failure.code, failure.detail, warnings);
        } catch (IllegalArgumentException exception) {
            return TuningParseResult.failure("INVALID_JSON", exception.getMessage(), warnings);
        }
    }

    // -------------------------------------------------------------- share code

    /** Encodes a compact self-contained clipboard share code. */
    public static String exportShareCode(TuningDocument document) {
        TuningDocument doc = document == null
                ? new TuningDocument(FORMAT_VERSION, "", "", VehicleTuning.STOCK) : document;
        byte[] vehicleBytes = stripControl(doc.vehicleId()).getBytes(StandardCharsets.UTF_8);
        byte[] nameBytes = doc.name().getBytes(StandardCharsets.UTF_8);
        if (vehicleBytes.length > 255 || nameBytes.length > 255) {
            throw new IllegalArgumentException(
                    "TUNING_INVALID: vehicle_id/name too long for the share code");
        }
        int mask = axisMask(doc.tuning());
        int axisBytes = Integer.bitCount(mask) * 2;
        byte[] out = new byte[2 + 1 + vehicleBytes.length + 1 + nameBytes.length + 1 + axisBytes + 2];
        int cursor = 0;
        out[cursor++] = (byte) FORMAT_VERSION;
        out[cursor++] = (byte) (nameBytes.length == 0 ? 0 : SHARE_FLAG_HAS_NAME);
        out[cursor++] = (byte) vehicleBytes.length;
        System.arraycopy(vehicleBytes, 0, out, cursor, vehicleBytes.length);
        cursor += vehicleBytes.length;
        out[cursor++] = (byte) nameBytes.length;
        System.arraycopy(nameBytes, 0, out, cursor, nameBytes.length);
        cursor += nameBytes.length;
        out[cursor++] = (byte) mask;
        float[] axes = axesOf(doc.tuning());
        for (int axis = 0; axis < AXIS_COUNT; axis++) {
            if ((mask & (1 << axis)) == 0) {
                continue;
            }
            int fixed = Math.round(axes[axis] * SHARE_CODE_SCALE);
            out[cursor++] = (byte) (fixed >>> 8);
            out[cursor++] = (byte) fixed;
        }
        int crc = crc16(out, cursor);
        out[cursor++] = (byte) (crc >>> 8);
        out[cursor++] = (byte) crc;
        return SHARE_CODE_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(out);
    }

    /** Parses and CRC-validates a clipboard share code. */
    public static TuningParseResult parseShareCode(String code) {
        List<String> warnings = new ArrayList<>();
        try {
            String trimmed = code == null ? "" : code.trim();
            if (!trimmed.startsWith(SHARE_CODE_PREFIX)) {
                throw new ParseFailure("INVALID_SHARE_CODE", "missing FMTM1: prefix");
            }
            if (trimmed.length() > MAX_SHARE_CODE_CHARS) {
                throw new ParseFailure("SHARE_CODE_TOO_LONG",
                        "share code exceeds " + MAX_SHARE_CODE_CHARS + " characters");
            }
            byte[] data;
            try {
                data = Base64.getUrlDecoder().decode(trimmed.substring(SHARE_CODE_PREFIX.length()));
            } catch (IllegalArgumentException exception) {
                throw new ParseFailure("INVALID_SHARE_CODE", "invalid Base64URL payload");
            }
            if (data.length < 6) {
                throw new ParseFailure("SHARE_CODE_TRUNCATED", "share code is too short");
            }
            int crcStored = ((data[data.length - 2] & 0xFF) << 8) | (data[data.length - 1] & 0xFF);
            int crcComputed = crc16(data, data.length - 2);
            if (crcStored != crcComputed) {
                throw new ParseFailure("SHARE_CODE_CHECKSUM",
                        "CRC16 mismatch (tampered or truncated share code)");
            }
            int cursor = 0;
            int version = data[cursor++] & 0xFF;
            if (version != FORMAT_VERSION) {
                throw new ParseFailure("UNSUPPORTED_FORMAT_VERSION",
                        "share code version " + version + " is not supported");
            }
            cursor++; // flags are reserved for forward-compatible hints
            if (cursor >= data.length - 2) {
                throw new ParseFailure("SHARE_CODE_TRUNCATED", "missing vehicle id length");
            }
            int vehicleLength = data[cursor++] & 0xFF;
            cursor = requireBytes(data, cursor, vehicleLength);
            String vehicleId = decodeUtf8(data, cursor - vehicleLength, vehicleLength);
            if (cursor >= data.length - 2) {
                throw new ParseFailure("SHARE_CODE_TRUNCATED", "missing name length");
            }
            int nameLength = data[cursor++] & 0xFF;
            cursor = requireBytes(data, cursor, nameLength);
            String name = decodeUtf8(data, cursor - nameLength, nameLength);
            if (cursor >= data.length - 2) {
                throw new ParseFailure("SHARE_CODE_TRUNCATED", "missing axis mask");
            }
            int mask = data[cursor++] & 0xFF;
            int payloadEnd = data.length - 2;
            if (mask == 0 && cursor != payloadEnd) {
                throw new ParseFailure("SHARE_CODE_TRUNCATED", "unexpected trailing axis bytes");
            }
            float[] axes = new float[AXIS_COUNT];
            for (int axis = 0; axis < AXIS_COUNT; axis++) {
                if ((mask & (1 << axis)) == 0) {
                    continue;
                }
                if (cursor + 2 > payloadEnd) {
                    throw new ParseFailure("SHARE_CODE_TRUNCATED", "missing axis value");
                }
                int fixed = (short) (((data[cursor] & 0xFF) << 8) | (data[cursor + 1] & 0xFF));
                cursor += 2;
                float value = fixed / (float) SHARE_CODE_SCALE;
                if (value < -1f || value > 1f) {
                    throw new ParseFailure("SHARE_CODE_INVALID_VALUE",
                            "axis value outside [-1, 1]");
                }
                axes[axis] = value;
            }
            if (cursor != payloadEnd) {
                throw new ParseFailure("SHARE_CODE_TRUNCATED", "unexpected trailing bytes");
            }
            return TuningParseResult.success(documentOf(axes, name, vehicleId), warnings);
        } catch (ParseFailure failure) {
            return TuningParseResult.failure(failure.code, failure.detail, warnings);
        }
    }

    // ------------------------------------------------------------- auto sniff

    /** Detects the input format automatically: share code, JSON/JSONC or {@code key=value}. */
    public static TuningParseResult parseAuto(String input) {
        if (input == null) {
            return TuningParseResult.failure("NULL_INPUT", "input must not be null", List.of());
        }
        String trimmed = input.trim();
        if (trimmed.startsWith(SHARE_CODE_PREFIX)) {
            return parseShareCode(trimmed);
        }
        if (trimmed.startsWith("{")) {
            return parseJsonc(trimmed);
        }
        return parseTxt(trimmed);
    }

    // ---------------------------------------------------------------- helpers

    private static void appendTxtAxis(StringBuilder out, String key, float value) {
        out.append(key).append('=').append(Float.toString(value)).append('\n');
    }

    private static TuningDocument documentOf(float[] axes, String name, String vehicleId) {
        VehicleTuning tuning = VehicleTuning.sanitize(axes[0], axes[1], axes[2], axes[3],
                axes[4], axes[5], axes[6], axes[7], name);
        return new TuningDocument(FORMAT_VERSION, vehicleId, tuning.presetName(), tuning);
    }

    private static float[] axesOf(VehicleTuning tuning) {
        return new float[] {tuning.gearRatio(), tuning.driftBalance(), tuning.brakeBias(),
                tuning.suspension(), tuning.steeringRatio(), tuning.diffSplit(),
                tuning.diffAccel(), tuning.diffCoast()};
    }

    private static int axisMask(VehicleTuning tuning) {
        float[] axes = axesOf(tuning);
        int mask = 0;
        for (int axis = 0; axis < AXIS_COUNT; axis++) {
            if (axes[axis] != 0f) {
                mask |= 1 << axis;
            }
        }
        return mask & MASK_ALL;
    }

    private static int axisIndex(String key) {
        return switch (key) {
            case "tuning.gear_ratio", "gear_ratio", "gearRatio" -> 0;
            case "tuning.drift_balance", "drift_balance", "driftBalance" -> 1;
            case "tuning.brake_bias", "brake_bias", "brakeBias" -> 2;
            case "tuning.suspension", "suspension" -> 3;
            case "tuning.steering_ratio", "steering_ratio", "steeringRatio" -> 4;
            case "drivetrain.diff_split", "tuning.diff_split", "diff_split", "diffSplit" -> 5;
            case "drivetrain.diff_accel", "tuning.diff_accel", "diff_accel", "diffAccel" -> 6;
            case "drivetrain.diff_coast", "tuning.diff_coast", "diff_coast", "diffCoast" -> 7;
            default -> -1;
        };
    }

    private static void applyAxis(float[] axes, boolean[] seen, int axis, String key, float value,
                                  List<String> warnings) {
        if (seen[axis]) {
            warnings.add("duplicate_key:" + key);
        }
        seen[axis] = true;
        if (value < -1f || value > 1f) {
            float clamped = Math.max(-1f, Math.min(1f, value));
            warnings.add("out_of_range:" + key + "=" + value + " (clamped to " + clamped + ")");
            axes[axis] = clamped;
        } else {
            axes[axis] = value;
        }
    }

    private static float parseFiniteFloat(String key, String raw) {
        try {
            float value = Float.parseFloat(raw);
            if (!Float.isFinite(value)) {
                throw new ParseFailure("INVALID_NUMBER", key + " must be a finite number");
            }
            return value;
        } catch (NumberFormatException exception) {
            throw new ParseFailure("INVALID_NUMBER",
                    key + " is not a valid number: " + abbreviate(raw));
        }
    }

    private static int parseFormatVersion(String raw) {
        try {
            float value = Float.parseFloat(raw);
            if (!Float.isFinite(value) || value != FORMAT_VERSION) {
                throw new ParseFailure("UNSUPPORTED_FORMAT_VERSION",
                        "format_version " + raw + " is not supported");
            }
            return FORMAT_VERSION;
        } catch (NumberFormatException exception) {
            throw new ParseFailure("UNSUPPORTED_FORMAT_VERSION",
                    "format_version is not a number: " + abbreviate(raw));
        }
    }

    private static void checkFormatVersion(Integer formatVersion) {
        if (formatVersion != null && formatVersion != FORMAT_VERSION) {
            throw new ParseFailure("UNSUPPORTED_FORMAT_VERSION",
                    "format_version " + formatVersion + " is not supported");
        }
    }

    private static TuningParseResult rejectText(String content) {
        if (content == null) {
            return TuningParseResult.failure("NULL_INPUT", "input must not be null", List.of());
        }
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_TEXT_BYTES) {
            return TuningParseResult.failure("TEXT_TOO_LARGE",
                    "input exceeds " + MAX_TEXT_BYTES + " bytes", List.of());
        }
        if (content.indexOf('\0') >= 0) {
            return TuningParseResult.failure("INVALID_CONTROL_CHAR",
                    "input contains a NUL character", List.of());
        }
        return null;
    }

    private static String stripBom(String content) {
        if (content == null) {
            return null;
        }
        return content.startsWith("\uFEFF") ? content.substring(1) : content;
    }

    private static String stripControl(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder(value.length());
        for (int index = 0; index < value.length(); index++) {
            char c = value.charAt(index);
            if (!Character.isISOControl(c)) {
                builder.append(c);
            }
        }
        return builder.toString();
    }

    private static String abbreviate(String value) {
        if (value == null) {
            return "";
        }
        return value.length() <= 48 ? value : value.substring(0, 48) + "...";
    }

    private static int requireBytes(byte[] data, int cursor, int length) {
        int next = cursor + length;
        if (next > data.length - 2) {
            throw new ParseFailure("SHARE_CODE_TRUNCATED", "length-prefixed field overruns");
        }
        return next;
    }

    private static String decodeUtf8(byte[] data, int offset, int length) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(data, offset, length)).toString();
        } catch (CharacterCodingException exception) {
            throw new ParseFailure("INVALID_SHARE_CODE", "invalid UTF-8 text field");
        }
    }

    private static int crc16(byte[] data, int length) {
        int crc = 0xFFFF;
        for (int index = 0; index < length; index++) {
            crc ^= (data[index] & 0xFF) << 8;
            for (int bit = 0; bit < 8; bit++) {
                crc = (crc & 0x8000) != 0 ? (crc << 1) ^ CRC16_POLY : crc << 1;
            }
        }
        return crc & 0xFFFF;
    }

    // ------------------------------------------------------------- JSON reader

    private static TuningParseResult jsonDocument(Map<String, Object> root, List<String> warnings) {
        float[] axes = new float[AXIS_COUNT];
        boolean[] seen = new boolean[AXIS_COUNT];
        Integer formatVersion = null;
        String vehicleId = "";
        String name = "";
        Map<String, Object> tuningObject = null;
        Map<String, Object> drivetrainObject = null;
        try {
            for (Map.Entry<String, Object> entry : root.entrySet()) {
                String key = entry.getKey();
                Object value = entry.getValue();
                switch (key) {
                    case "format_version", "formatVersion" ->
                            formatVersion = parseFormatVersion(String.valueOf(jsonNumber(key, value)));
                    case "vehicle_id", "vehicleId" -> vehicleId = jsonString(key, value);
                    case "name", "preset_name", "presetName" -> name = jsonString(key, value);
                    case "tuning" -> tuningObject = jsonObjectOrEmpty(key, value);
                    case "drivetrain" -> drivetrainObject = jsonObjectOrEmpty(key, value);
                    default -> {
                        int axis = axisIndex(key);
                        if (axis < 0) {
                            warnings.add("unknown_key:" + key);
                        } else {
                            applyAxis(axes, seen, axis, key,
                                    (float) jsonAxisValue(key, value), warnings);
                        }
                    }
                }
            }
            if (tuningObject != null) {
                applyJsonAxisObject(tuningObject, "tuning", axes, seen, warnings);
            }
            if (drivetrainObject != null) {
                applyJsonAxisObject(drivetrainObject, "drivetrain", axes, seen, warnings);
            }
            checkFormatVersion(formatVersion);
            return TuningParseResult.success(documentOf(axes, name, vehicleId), warnings);
        } catch (ParseFailure failure) {
            return TuningParseResult.failure(failure.code, failure.detail, warnings);
        }
    }

    private static void applyJsonAxisObject(Map<String, Object> object, String prefix, float[] axes,
                                            boolean[] seen, List<String> warnings) {
        for (Map.Entry<String, Object> entry : object.entrySet()) {
            String key = entry.getKey();
            int axis = axisIndex(key);
            if (axis < 0) {
                warnings.add("unknown_key:" + prefix + "." + key);
                continue;
            }
            applyAxis(axes, seen, axis, prefix + "." + key,
                    (float) jsonAxisValue(key, entry.getValue()), warnings);
        }
    }

    private static String jsonString(String key, Object value) {
        if (value instanceof String string) {
            return string;
        }
        throw new ParseFailure("INVALID_JSON_VALUE", key + " must be a string");
    }

    private static double jsonNumber(String key, Object value) {
        if (value instanceof Number number) {
            double parsed = number.doubleValue();
            if (!Double.isFinite(parsed)) {
                throw new ParseFailure("INVALID_JSON_VALUE", key + " must be a finite number");
            }
            return parsed;
        }
        throw new ParseFailure("INVALID_JSON_VALUE", key + " must be a number");
    }

    private static double jsonAxisValue(String key, Object value) {
        if (value instanceof String string) {
            return parseFiniteFloat(key, string);
        }
        return jsonNumber(key, value);
    }

    private static Map<String, Object> jsonObjectOrEmpty(String key, Object value) {
        if (value == null) {
            return Map.of();
        }
        if (value instanceof Map<?, ?> map) {
            return castObject(map);
        }
        throw new ParseFailure("INVALID_JSON_VALUE", key + " must be an object");
    }

    private static Map<String, Object> castObject(Map<?, ?> map) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (!(entry.getKey() instanceof String key)) {
                throw new ParseFailure("INVALID_JSON_VALUE", "object keys must be strings");
            }
            result.put(key, entry.getValue());
        }
        return result;
    }

    private static final class JsonReader {
        private final String text;
        private final List<String> warnings;
        private int pos;

        private JsonReader(String text, List<String> warnings) {
            this.text = text;
            this.warnings = warnings;
        }

        private Object readValue() {
            skipWhitespace();
            if (pos >= text.length()) {
                throw new ParseFailure("INVALID_JSON", "unexpected end of input");
            }
            char c = text.charAt(pos);
            if (c == '{') {
                return readObject();
            }
            if (c == '"') {
                return readString();
            }
            if (c == '-' || (c >= '0' && c <= '9')) {
                return readNumber();
            }
            if (match("true")) {
                return Boolean.TRUE;
            }
            if (match("false")) {
                return Boolean.FALSE;
            }
            if (match("null")) {
                return null;
            }
            throw new ParseFailure("INVALID_JSON", "unexpected character '" + c + "' at " + pos);
        }

        private Map<String, Object> readObject() {
            expect('{');
            Map<String, Object> object = new LinkedHashMap<>();
            skipWhitespace();
            if (peek('}')) {
                pos++;
                return object;
            }
            while (true) {
                skipWhitespace();
                String key = readString();
                skipWhitespace();
                expect(':');
                Object value = readValue();
                if (object.containsKey(key)) {
                    warnings.add("duplicate_key:" + key);
                }
                object.put(key, value);
                skipWhitespace();
                if (peek(',')) {
                    pos++;
                    continue;
                }
                expect('}');
                return object;
            }
        }

        private String readString() {
            expect('"');
            StringBuilder builder = new StringBuilder();
            while (pos < text.length()) {
                char c = text.charAt(pos++);
                if (c == '"') {
                    return builder.toString();
                }
                if (c != '\\') {
                    builder.append(c);
                    continue;
                }
                if (pos >= text.length()) {
                    break;
                }
                char escaped = text.charAt(pos++);
                switch (escaped) {
                    case '"', '\\', '/' -> builder.append(escaped);
                    case 'b' -> builder.append('\b');
                    case 'f' -> builder.append('\f');
                    case 'n' -> builder.append('\n');
                    case 'r' -> builder.append('\r');
                    case 't' -> builder.append('\t');
                    case 'u' -> {
                        if (pos + 4 > text.length()) {
                            throw new ParseFailure("INVALID_JSON", "truncated \\u escape");
                        }
                        String hex = text.substring(pos, pos + 4);
                        try {
                            builder.append((char) Integer.parseInt(hex, 16));
                        } catch (NumberFormatException exception) {
                            throw new ParseFailure("INVALID_JSON", "invalid \\u escape: " + hex);
                        }
                        pos += 4;
                    }
                    default -> throw new ParseFailure("INVALID_JSON",
                            "invalid escape '\\" + escaped + "'");
                }
            }
            throw new ParseFailure("INVALID_JSON", "unterminated string literal");
        }

        private Double readNumber() {
            int start = pos;
            if (peek('-')) {
                pos++;
            }
            while (pos < text.length() && Character.isDigit(text.charAt(pos))) {
                pos++;
            }
            if (peek('.')) {
                pos++;
                while (pos < text.length() && Character.isDigit(text.charAt(pos))) {
                    pos++;
                }
            }
            if (peek('e') || peek('E')) {
                pos++;
                if (peek('+') || peek('-')) {
                    pos++;
                }
                while (pos < text.length() && Character.isDigit(text.charAt(pos))) {
                    pos++;
                }
            }
            String raw = text.substring(start, pos);
            try {
                double value = Double.parseDouble(raw);
                if (!Double.isFinite(value)) {
                    throw new ParseFailure("INVALID_JSON_VALUE",
                            "number outside the finite range: " + raw);
                }
                return value;
            } catch (NumberFormatException exception) {
                throw new ParseFailure("INVALID_JSON", "invalid number: " + raw);
            }
        }

        private void requireEnd() {
            skipWhitespace();
            if (pos != text.length()) {
                throw new ParseFailure("INVALID_JSON", "trailing content at " + pos);
            }
        }

        private void skipWhitespace() {
            while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) {
                pos++;
            }
        }

        private boolean match(String literal) {
            if (text.startsWith(literal, pos)) {
                pos += literal.length();
                return true;
            }
            return false;
        }

        private boolean peek(char expected) {
            return pos < text.length() && text.charAt(pos) == expected;
        }

        private void expect(char expected) {
            if (!peek(expected)) {
                throw new ParseFailure("INVALID_JSON",
                        "expected '" + expected + "' at " + pos);
            }
            pos++;
        }
    }

    private static final class ParseFailure extends RuntimeException {
        private static final long serialVersionUID = 1L;
        private final String code;
        private final String detail;

        private ParseFailure(String code, String detail) {
            super(detail);
            this.code = code;
            this.detail = detail;
        }
    }
}
