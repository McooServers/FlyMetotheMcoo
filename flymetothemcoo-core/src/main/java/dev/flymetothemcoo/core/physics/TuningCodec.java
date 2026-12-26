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
 * written JSON/JSONC reader, and a compact self-contained {@code FMTM2:} Base64URL clipboard share
 * code. All entry points enforce a 16 KiB text cap, reject NUL/control input and never throw on
 * malformed user data: they return a structured {@link TuningParseResult} with diagnostics.</p>
 *
 * <p>v2 is the default export ({@code format_version=2} with module-grouped keys and 29 axes).
 * Every v1 input remains readable: {@code format_version=1} files and {@code FMTM1:} codes are
 * decoded into the same {@link VehicleTuning} with the advanced axes at stock, so no existing
 * player preset is lost.</p>
 *
 * <p>The v2 share code layout is {@code version(1B) | flags(1B) |
 * vehicleId(len-prefixed UTF-8) | name(len-prefixed UTF-8) | axisMask(4B) |
 * nonzero axes(int16 fixed point 1/10000) | CRC16-CCITT(2B)}. Only non-zero axes are encoded, so
 * a typical code stays compact. The legacy v1 layout keeps its 1-byte mask.</p>
 */
public final class TuningCodec {
    /** Hard cap for every text import, in UTF-8 bytes. */
    public static final int MAX_TEXT_BYTES = 16 * 1024;

    /** Hard cap for a clipboard share code, in characters. */
    public static final int MAX_SHARE_CODE_CHARS = 1024;

    /** Current document format version written by default. */
    public static final int FORMAT_VERSION = 2;

    /** Legacy document format version still accepted by every parser. */
    public static final int LEGACY_FORMAT_VERSION = 1;

    /** Clipboard share code prefix for the current format. */
    public static final String SHARE_CODE_PREFIX = "FMTM2:";

    /** Legacy clipboard share code prefix, still parsed for old presets. */
    public static final String SHARE_CODE_PREFIX_V1 = "FMTM1:";

    /** Fixed-point scale used by the share code (four decimal places). */
    public static final int SHARE_CODE_SCALE = 10_000;

    private static final int V1_AXIS_COUNT = 8;
    private static final int AXIS_COUNT = V1_AXIS_COUNT + GroundTuningAxes.AXIS_COUNT;
    private static final int MASK_ALL = (1 << AXIS_COUNT) - 1;
    private static final int CRC16_POLY = 0x1021;
    private static final int SHARE_FLAG_HAS_NAME = 0x01;

    private TuningCodec() {
    }

    /** Parsed tuning document shared by every format. */
    public record TuningDocument(int formatVersion, String vehicleId, String name,
                                 VehicleTuning tuning) {
        public TuningDocument {
            formatVersion = formatVersion == LEGACY_FORMAT_VERSION
                    ? LEGACY_FORMAT_VERSION : FORMAT_VERSION;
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

    /**
     * Exports the human-readable {@code .txt} format. A document explicitly created with
     * {@code formatVersion == 1} keeps the legacy flat layout; every other document exports the
     * current grouped v2 layout.
     */
    public static String exportTxt(TuningDocument document) {
        TuningDocument doc = document == null
                ? new TuningDocument(FORMAT_VERSION, "", "", VehicleTuning.STOCK) : document;
        return doc.formatVersion() == LEGACY_FORMAT_VERSION
                ? exportTxtV1(doc) : exportTxtV2(doc);
    }

    /** Exports the legacy v1 flat {@code .txt} layout (kept for old clients and migrations). */
    public static String exportTxtV1(TuningDocument document) {
        TuningDocument doc = document == null
                ? new TuningDocument(LEGACY_FORMAT_VERSION, "", "", VehicleTuning.STOCK) : document;
        VehicleTuning tuning = doc.tuning();
        StringBuilder out = new StringBuilder(512);
        out.append("# FlyMetotheMcoo Vehicle Tuning v1\n");
        out.append("# Human-readable tuning preset. Import in-game; the server validates on apply.\n");
        out.append("format_version=").append(LEGACY_FORMAT_VERSION).append('\n');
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

    /** Exports the grouped v2 {@code .txt} layout with comments for every professional module. */
    public static String exportTxtV2(TuningDocument document) {
        TuningDocument doc = document == null
                ? new TuningDocument(FORMAT_VERSION, "", "", VehicleTuning.STOCK) : document;
        VehicleTuning tuning = doc.tuning();
        GroundTuningAxes advanced = tuning.advanced() == null
                ? GroundTuningAxes.STOCK : tuning.advanced();
        StringBuilder out = new StringBuilder(1024);
        out.append("# FlyMetotheMcoo Vehicle Tuning v2\n");
        out.append("# Grouped human-readable preset. Import in-game; the server validates on apply.\n");
        out.append("format_version=").append(FORMAT_VERSION).append('\n');
        out.append("vehicle_id=").append(stripControl(doc.vehicleId())).append('\n');
        out.append("name=").append(doc.name()).append('\n');
        out.append("# tires\n");
        appendTxtAxis(out, "tires.pressure_front", advanced.tirePressureFront());
        appendTxtAxis(out, "tires.pressure_rear", advanced.tirePressureRear());
        out.append("# gearing\n");
        appendTxtAxis(out, "gearing.final_drive_offset", tuning.gearRatio());
        appendTxtAxis(out, "gearing.low_end_torque_bias", advanced.lowEndTorqueBias());
        out.append("# alignment\n");
        appendTxtAxis(out, "alignment.camber_front", advanced.camberFront());
        appendTxtAxis(out, "alignment.camber_rear", advanced.camberRear());
        appendTxtAxis(out, "alignment.toe_front", advanced.toeFront());
        appendTxtAxis(out, "alignment.toe_rear", advanced.toeRear());
        out.append("# anti-roll bars\n");
        appendTxtAxis(out, "arb.front", advanced.arbFront());
        appendTxtAxis(out, "arb.rear", advanced.arbRear());
        out.append("# springs and ride height\n");
        appendTxtAxis(out, "springs.front", advanced.springFront());
        appendTxtAxis(out, "springs.rear", advanced.springRear());
        appendTxtAxis(out, "springs.ride_height_offset", advanced.rideHeightOffset());
        out.append("# damping (bump and rebound, front and rear)\n");
        appendTxtAxis(out, "damping.bump_front", advanced.dampingBumpFront());
        appendTxtAxis(out, "damping.bump_rear", advanced.dampingBumpRear());
        appendTxtAxis(out, "damping.rebound_front", advanced.dampingReboundFront());
        appendTxtAxis(out, "damping.rebound_rear", advanced.dampingReboundRear());
        out.append("# aerodynamics\n");
        appendTxtAxis(out, "aero.downforce_front", advanced.downforceFront());
        appendTxtAxis(out, "aero.downforce_rear", advanced.downforceRear());
        out.append("# brakes\n");
        appendTxtAxis(out, "brakes.front_bias", advanced.brakeFrontBias());
        appendTxtAxis(out, "brakes.pressure", advanced.brakePressure());
        out.append("# drivetrain and differential\n");
        appendTxtAxis(out, "tuning.drift_balance", tuning.driftBalance());
        appendTxtAxis(out, "tuning.brake_bias", tuning.brakeBias());
        appendTxtAxis(out, "tuning.suspension", tuning.suspension());
        appendTxtAxis(out, "tuning.steering_ratio", tuning.steeringRatio());
        appendTxtAxis(out, "drivetrain.diff_split", tuning.diffSplit());
        appendTxtAxis(out, "drivetrain.diff_accel", tuning.diffAccel());
        appendTxtAxis(out, "drivetrain.diff_coast", tuning.diffCoast());
        appendTxtAxis(out, "drivetrain.preload", advanced.lsdPreload());
        return out.toString();
    }

    /**
     * Exports the fixed-wing v2 {@code .txt} layout with dedicated {@code air_base},
     * {@code air_aero}, {@code air_control} and {@code air_assist} sections.
     *
     * <p>Every key is also accepted by {@link #parseTxt(String)}, so the five base axes and all
     * twelve advanced axes round-trip losslessly through this format. The twelve advanced values
     * live in the same slots {@code 8..19} of the 29-axis codec layout that
     * {@link AirAdvancedAxes#toGroundAxes()} uses.</p>
     *
     * @param document fixed-wing tuning document; {@code null} maps to an empty stock document
     * @return the human-readable v2 text, never {@code null}
     */
    public static String exportAirTxt(TuningDocument document) {
        TuningDocument doc = document == null
                ? new TuningDocument(FORMAT_VERSION, "", "", VehicleTuning.STOCK) : document;
        VehicleTuning tuning = doc.tuning();
        AirAdvancedAxes advanced = AirAdvancedAxes.fromGroundAxes(tuning.advanced());
        StringBuilder out = new StringBuilder(1024);
        out.append("# FlyMetotheMcoo Fixed-Wing Tuning v2\n");
        out.append("# Grouped fixed-wing preset. Import in-game; the server validates on apply.\n");
        out.append("format_version=").append(FORMAT_VERSION).append('\n');
        out.append("vehicle_id=").append(stripControl(doc.vehicleId())).append('\n');
        out.append("name=").append(doc.name()).append('\n');
        out.append("# air_base\n");
        appendTxtAxis(out, "tuning.gear_ratio", tuning.gearRatio());
        appendTxtAxis(out, "tuning.drift_balance", tuning.driftBalance());
        appendTxtAxis(out, "tuning.brake_bias", tuning.brakeBias());
        appendTxtAxis(out, "tuning.suspension", tuning.suspension());
        appendTxtAxis(out, "tuning.steering_ratio", tuning.steeringRatio());
        out.append("# air_aero\n");
        appendTxtAxis(out, "air_aero.wing_camber", advanced.wingCamber());
        appendTxtAxis(out, "air_aero.wing_aspect", advanced.wingAspect());
        appendTxtAxis(out, "air_aero.knife_edge", advanced.knifeEdge());
        appendTxtAxis(out, "air_aero.corner_speed_bias", advanced.cornerSpeedBias());
        appendTxtAxis(out, "air_aero.high_speed_authority", advanced.highSpeedAuthority());
        out.append("# air_control\n");
        appendTxtAxis(out, "air_control.roll_response", advanced.rollResponse());
        appendTxtAxis(out, "air_control.pitch_response", advanced.pitchResponse());
        appendTxtAxis(out, "air_control.yaw_response", advanced.yawResponse());
        out.append("# air_assist\n");
        appendTxtAxis(out, "air_assist.auto_level", advanced.assistAutoLevel());
        appendTxtAxis(out, "air_assist.coord_turn", advanced.assistCoordTurn());
        appendTxtAxis(out, "air_assist.auto_trim", advanced.assistAutoTrim());
        appendTxtAxis(out, "air_assist.aoa_cushion", advanced.assistAoaCushion());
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
            int version = formatVersion == null ? FORMAT_VERSION : formatVersion;
            return TuningParseResult.success(
                    documentOf(axes, name, vehicleId, version), warnings);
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

    /** Encodes a compact self-contained clipboard share code in the document's format. */
    public static String exportShareCode(TuningDocument document) {
        TuningDocument doc = document == null
                ? new TuningDocument(FORMAT_VERSION, "", "", VehicleTuning.STOCK) : document;
        return doc.formatVersion() == LEGACY_FORMAT_VERSION
                ? exportShareCodeV1(doc) : exportShareCodeV2(doc);
    }

    /** Encodes the legacy {@code FMTM1:} eight-axis share code. */
    public static String exportShareCodeV1(TuningDocument document) {
        TuningDocument doc = document == null
                ? new TuningDocument(LEGACY_FORMAT_VERSION, "", "", VehicleTuning.STOCK) : document;
        byte[] vehicleBytes = stripControl(doc.vehicleId()).getBytes(StandardCharsets.UTF_8);
        byte[] nameBytes = doc.name().getBytes(StandardCharsets.UTF_8);
        requireShareText(vehicleBytes, nameBytes);
        int mask = axisMask(doc.tuning()) & ((1 << V1_AXIS_COUNT) - 1);
        int axisBytes = Integer.bitCount(mask) * 2;
        byte[] out = new byte[2 + 1 + vehicleBytes.length + 1 + nameBytes.length + 1 + axisBytes + 2];
        int cursor = 0;
        out[cursor++] = (byte) LEGACY_FORMAT_VERSION;
        out[cursor++] = (byte) (nameBytes.length == 0 ? 0 : SHARE_FLAG_HAS_NAME);
        out[cursor++] = (byte) vehicleBytes.length;
        System.arraycopy(vehicleBytes, 0, out, cursor, vehicleBytes.length);
        cursor += vehicleBytes.length;
        out[cursor++] = (byte) nameBytes.length;
        System.arraycopy(nameBytes, 0, out, cursor, nameBytes.length);
        cursor += nameBytes.length;
        out[cursor++] = (byte) mask;
        return finishShareCode(out, cursor, mask, V1_AXIS_COUNT, doc.tuning(),
                SHARE_CODE_PREFIX_V1);
    }

    /** Encodes the current compact {@code FMTM2:} share code (up to 29 axes). */
    public static String exportShareCodeV2(TuningDocument document) {
        TuningDocument doc = document == null
                ? new TuningDocument(FORMAT_VERSION, "", "", VehicleTuning.STOCK) : document;
        byte[] vehicleBytes = stripControl(doc.vehicleId()).getBytes(StandardCharsets.UTF_8);
        byte[] nameBytes = doc.name().getBytes(StandardCharsets.UTF_8);
        requireShareText(vehicleBytes, nameBytes);
        int mask = axisMask(doc.tuning());
        int axisBytes = Integer.bitCount(mask) * 2;
        byte[] out = new byte[2 + 1 + vehicleBytes.length + 1 + nameBytes.length + 4 + axisBytes + 2];
        int cursor = 0;
        out[cursor++] = (byte) FORMAT_VERSION;
        out[cursor++] = (byte) (nameBytes.length == 0 ? 0 : SHARE_FLAG_HAS_NAME);
        out[cursor++] = (byte) vehicleBytes.length;
        System.arraycopy(vehicleBytes, 0, out, cursor, vehicleBytes.length);
        cursor += vehicleBytes.length;
        out[cursor++] = (byte) nameBytes.length;
        System.arraycopy(nameBytes, 0, out, cursor, nameBytes.length);
        cursor += nameBytes.length;
        out[cursor++] = (byte) (mask >>> 24);
        out[cursor++] = (byte) (mask >>> 16);
        out[cursor++] = (byte) (mask >>> 8);
        out[cursor++] = (byte) mask;
        return finishShareCode(out, cursor, mask, AXIS_COUNT, doc.tuning(), SHARE_CODE_PREFIX);
    }

    private static String finishShareCode(byte[] out, int cursor, int mask, int axisCount,
                                          VehicleTuning tuning, String prefix) {
        float[] axes = axesOf(tuning);
        for (int axis = 0; axis < axisCount; axis++) {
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
        return prefix + Base64.getUrlEncoder().withoutPadding().encodeToString(out);
    }

    private static void requireShareText(byte[] vehicleBytes, byte[] nameBytes) {
        if (vehicleBytes.length > 255 || nameBytes.length > 255) {
            throw new IllegalArgumentException(
                    "TUNING_INVALID: vehicle_id/name too long for the share code");
        }
    }

    /** Parses and CRC-validates a v2 {@code FMTM2:} or legacy {@code FMTM1:} share code. */
    public static TuningParseResult parseShareCode(String code) {
        List<String> warnings = new ArrayList<>();
        try {
            String trimmed = code == null ? "" : code.trim();
            boolean v2 = trimmed.startsWith(SHARE_CODE_PREFIX);
            boolean v1 = trimmed.startsWith(SHARE_CODE_PREFIX_V1);
            if (!v1 && !v2) {
                throw new ParseFailure("INVALID_SHARE_CODE", "missing FMTM2:/FMTM1: prefix");
            }
            if (trimmed.length() > MAX_SHARE_CODE_CHARS) {
                throw new ParseFailure("SHARE_CODE_TOO_LONG",
                        "share code exceeds " + MAX_SHARE_CODE_CHARS + " characters");
            }
            String prefix = v2 ? SHARE_CODE_PREFIX : SHARE_CODE_PREFIX_V1;
            byte[] data;
            try {
                data = Base64.getUrlDecoder().decode(trimmed.substring(prefix.length()));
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
            int expectedVersion = v2 ? FORMAT_VERSION : LEGACY_FORMAT_VERSION;
            if (version != expectedVersion) {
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
            int mask;
            if (v2) {
                if (cursor + 4 > data.length - 2) {
                    throw new ParseFailure("SHARE_CODE_TRUNCATED", "missing axis mask");
                }
                mask = ((data[cursor] & 0xFF) << 24) | ((data[cursor + 1] & 0xFF) << 16)
                        | ((data[cursor + 2] & 0xFF) << 8) | (data[cursor + 3] & 0xFF);
                cursor += 4;
                if ((mask & ~MASK_ALL) != 0) {
                    throw new ParseFailure("SHARE_CODE_INVALID_VALUE",
                            "axis mask contains unknown bits");
                }
            } else {
                if (cursor >= data.length - 2) {
                    throw new ParseFailure("SHARE_CODE_TRUNCATED", "missing axis mask");
                }
                mask = data[cursor++] & 0xFF;
            }
            int axisCount = v2 ? AXIS_COUNT : V1_AXIS_COUNT;
            int payloadEnd = data.length - 2;
            if (mask == 0 && cursor != payloadEnd) {
                throw new ParseFailure("SHARE_CODE_TRUNCATED", "unexpected trailing axis bytes");
            }
            float[] axes = new float[AXIS_COUNT];
            for (int axis = 0; axis < axisCount; axis++) {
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
            return TuningParseResult.success(
                    documentOf(axes, name, vehicleId, version), warnings);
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
        if (trimmed.startsWith(SHARE_CODE_PREFIX)
                || trimmed.startsWith(SHARE_CODE_PREFIX_V1)) {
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

    private static TuningDocument documentOf(float[] axes, String name, String vehicleId,
                                             int formatVersion) {
        GroundTuningAxes advanced = GroundTuningAxes.fromArray(axes, V1_AXIS_COUNT);
        VehicleTuning tuning = VehicleTuning.sanitize(axes[0], axes[1], axes[2], axes[3],
                axes[4], axes[5], axes[6], axes[7], name, advanced);
        return new TuningDocument(formatVersion, vehicleId, tuning.presetName(), tuning);
    }

    private static float[] axesOf(VehicleTuning tuning) {
        float[] v1 = new float[] {tuning.gearRatio(), tuning.driftBalance(), tuning.brakeBias(),
                tuning.suspension(), tuning.steeringRatio(), tuning.diffSplit(),
                tuning.diffAccel(), tuning.diffCoast()};
        float[] all = new float[AXIS_COUNT];
        System.arraycopy(v1, 0, all, 0, V1_AXIS_COUNT);
        float[] advanced = (tuning.advanced() == null ? GroundTuningAxes.STOCK : tuning.advanced())
                .toArray();
        System.arraycopy(advanced, 0, all, V1_AXIS_COUNT, advanced.length);
        return all;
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
            case "tuning.gear_ratio", "gear_ratio", "gearRatio",
                 "gearing.final_drive_offset" -> 0;
            case "tuning.drift_balance", "drift_balance", "driftBalance" -> 1;
            case "tuning.brake_bias", "brake_bias", "brakeBias" -> 2;
            case "tuning.suspension", "suspension" -> 3;
            case "tuning.steering_ratio", "steering_ratio", "steeringRatio" -> 4;
            case "drivetrain.diff_split", "tuning.diff_split", "diff_split", "diffSplit" -> 5;
            case "drivetrain.diff_accel", "tuning.diff_accel", "diff_accel", "diffAccel" -> 6;
            case "drivetrain.diff_coast", "tuning.diff_coast", "diff_coast", "diffCoast" -> 7;
            case "tires.pressure_front", "tire_pressure_front" -> 8;
            case "tires.pressure_rear", "tire_pressure_rear" -> 9;
            case "gearing.low_end_torque_bias", "low_end_torque_bias" -> 10;
            case "alignment.camber_front", "camber_front" -> 11;
            case "alignment.camber_rear", "camber_rear" -> 12;
            case "alignment.toe_front", "toe_front" -> 13;
            case "alignment.toe_rear", "toe_rear" -> 14;
            case "arb.front", "arb_front" -> 15;
            case "arb.rear", "arb_rear" -> 16;
            case "springs.front", "spring_front" -> 17;
            case "springs.rear", "spring_rear" -> 18;
            case "damping.bump_front", "damping_bump_front" -> 19;
            case "damping.bump_rear", "damping_bump_rear" -> 20;
            case "damping.rebound_front", "damping_rebound_front" -> 21;
            case "damping.rebound_rear", "damping_rebound_rear" -> 22;
            case "springs.ride_height_offset", "ride_height_offset" -> 23;
            case "aero.downforce_front", "downforce_front" -> 24;
            case "aero.downforce_rear", "downforce_rear" -> 25;
            case "brakes.front_bias", "brake_front_bias" -> 26;
            case "brakes.pressure", "brake_pressure" -> 27;
            case "drivetrain.preload", "lsd_preload" -> 28;
            case "air_aero.wing_camber", "wing_camber" -> 8;
            case "air_aero.wing_aspect", "wing_aspect" -> 9;
            case "air_aero.knife_edge", "knife_edge" -> 10;
            case "air_aero.corner_speed_bias", "corner_speed_bias" -> 11;
            case "air_aero.high_speed_authority", "high_speed_authority" -> 12;
            case "air_control.roll_response", "roll_response" -> 13;
            case "air_control.pitch_response", "pitch_response" -> 14;
            case "air_control.yaw_response", "yaw_response" -> 15;
            case "air_assist.auto_level", "assist_auto_level" -> 16;
            case "air_assist.coord_turn", "assist_coord_turn" -> 17;
            case "air_assist.auto_trim", "assist_auto_trim" -> 18;
            case "air_assist.aoa_cushion", "assist_aoa_cushion" -> 19;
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
            if (!Float.isFinite(value)
                    || (value != LEGACY_FORMAT_VERSION && value != FORMAT_VERSION)) {
                throw new ParseFailure("UNSUPPORTED_FORMAT_VERSION",
                        "format_version " + raw + " is not supported");
            }
            return (int) value;
        } catch (NumberFormatException exception) {
            throw new ParseFailure("UNSUPPORTED_FORMAT_VERSION",
                    "format_version is not a number: " + abbreviate(raw));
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
        Map<String, Map<String, Object>> groupedObjects = new LinkedHashMap<>();
        try {
            for (Map.Entry<String, Object> entry : root.entrySet()) {
                String key = entry.getKey();
                Object value = entry.getValue();
                switch (key) {
                    case "format_version", "formatVersion" ->
                            formatVersion = parseFormatVersion(String.valueOf(jsonNumber(key, value)));
                    case "vehicle_id", "vehicleId" -> vehicleId = jsonString(key, value);
                    case "name", "preset_name", "presetName" -> name = jsonString(key, value);
                    case "tuning", "drivetrain", "tires", "gearing", "alignment", "arb",
                         "springs", "damping", "aero", "brakes", "air_aero", "air_control",
                         "air_assist" ->
                            groupedObjects.put(key, jsonObjectOrEmpty(key, value));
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
            for (Map.Entry<String, Map<String, Object>> group : groupedObjects.entrySet()) {
                applyJsonAxisObject(group.getValue(), group.getKey(), axes, seen, warnings);
            }
            int version = formatVersion == null ? FORMAT_VERSION : formatVersion;
            return TuningParseResult.success(
                    documentOf(axes, name, vehicleId, version), warnings);
        } catch (ParseFailure failure) {
            return TuningParseResult.failure(failure.code, failure.detail, warnings);
        }
    }

    private static void applyJsonAxisObject(Map<String, Object> object, String prefix, float[] axes,
                                            boolean[] seen, List<String> warnings) {
        for (Map.Entry<String, Object> entry : object.entrySet()) {
            String key = entry.getKey();
            int axis = axisIndex(prefix + "." + key);
            if (axis < 0) {
                axis = axisIndex(key);
            }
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
