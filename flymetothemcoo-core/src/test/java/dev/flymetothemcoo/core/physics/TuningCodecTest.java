package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.physics.TuningCodec.TuningDocument;
import dev.flymetothemcoo.core.physics.TuningCodec.TuningParseResult;
import org.junit.jupiter.api.Test;

/** TXT/JSONC/FMTM1 codec: round trips, diagnostics, tamper protection and size guards. */
class TuningCodecTest {

    private static final VehicleTuning SAMPLE = new VehicleTuning(
            -0.5f, 0.25f, -0.75f, 0.1f, 0.9f, 0.3f, -0.2f, 0.05f, "Track Day");

    @Test
    void txtRoundTripPreservesEveryAxisAndMetadata() {
        TuningDocument document = new TuningDocument(1, "example:mustang", "Track Day", SAMPLE);
        String text = TuningCodec.exportTxt(document);

        assertTrue(text.startsWith("# FlyMetotheMcoo Vehicle Tuning v1"));
        assertTrue(text.contains("format_version=1"));
        assertTrue(text.contains("vehicle_id=example:mustang"));
        assertTrue(text.contains("name=Track Day"));
        assertTrue(text.contains("tuning.gear_ratio=-0.5"));
        assertTrue(text.contains("drivetrain.diff_coast=0.05"));

        TuningParseResult parsed = TuningCodec.parseTxt(text);
        assertTrue(parsed.ok(), parsed.errorDetail());
        assertEquals("example:mustang", parsed.document().vehicleId());
        assertEquals("Track Day", parsed.document().name());
        assertTuningEquals(SAMPLE, parsed.document().tuning(), 0f);
        assertTrue(parsed.warnings().isEmpty());
    }

    @Test
    void txtIgnoresCommentsAndDiagnosesUnknownKeysAndOutOfRangeValues() {
        String text = """
                # exported preset
                // legacy shader-style comment
                format_version=1
                vehicle_id=example:car
                name=Rain Setup
                tuning.gear_ratio=2.5
                tuning.drift_balance=0.2
                unknown.key=value
                not a pair
                """;
        TuningParseResult parsed = TuningCodec.parseTxt(text);
        assertTrue(parsed.ok(), parsed.errorDetail());
        assertEquals(1f, parsed.document().tuning().gearRatio(), 0f, "out-of-range clamps to 1");
        assertEquals(0.2f, parsed.document().tuning().driftBalance(), 0f);
        assertTrue(parsed.warnings().stream().anyMatch(w -> w.startsWith("out_of_range:")));
        assertTrue(parsed.warnings().contains("unknown_key:unknown.key"));
        assertTrue(parsed.warnings().stream().anyMatch(w -> w.startsWith("invalid_line:")));
    }

    @Test
    void txtRejectsMalformedNumbersAndUnsupportedVersions() {
        assertEquals("INVALID_NUMBER",
                TuningCodec.parseTxt("format_version=1\ntuning.gear_ratio=abc").errorCode());
        assertEquals("INVALID_NUMBER",
                TuningCodec.parseTxt("format_version=1\ntuning.suspension=NaN").errorCode());
        assertEquals("INVALID_NUMBER",
                TuningCodec.parseTxt("format_version=1\ntuning.brake_bias=Infinity").errorCode());
        assertEquals("UNSUPPORTED_FORMAT_VERSION",
                TuningCodec.parseTxt("format_version=2").errorCode());
        assertEquals("UNSUPPORTED_FORMAT_VERSION",
                TuningCodec.parseTxt("format_version=abc").errorCode());
    }

    @Test
    void textEntrypointsRejectOversizeNullAndControlCharacters() {
        String oversize = "x".repeat(TuningCodec.MAX_TEXT_BYTES + 1);
        assertEquals("TEXT_TOO_LARGE", TuningCodec.parseTxt(oversize).errorCode());
        assertEquals("TEXT_TOO_LARGE", TuningCodec.parseJsonc(oversize).errorCode());
        assertEquals("NULL_INPUT", TuningCodec.parseTxt(null).errorCode());
        assertEquals("NULL_INPUT", TuningCodec.parseJsonc(null).errorCode());
        assertEquals("INVALID_CONTROL_CHAR",
                TuningCodec.parseTxt("name=a\0b").errorCode());
        assertEquals("INVALID_CONTROL_CHAR",
                TuningCodec.parseJsonc("{\"name\":\"a\0b\"}").errorCode());
    }

    @Test
    void jsoncSupportsNestedAndFlatObjectsAndKeepsCommentLikeStrings() {
        String nested = """
                {
                  // line comment outside strings
                  "format_version": 1,
                  "vehicle_id": "example:car",
                  "name": "a//b /* c */",
                  /* block comment */
                  "tuning": {
                    "gear_ratio": -0.4,
                    "drift_balance": 0.3,
                    "brake_bias": -0.2,
                    "suspension": 0.6,
                    "steering_ratio": 0.1,
                  },
                  "drivetrain": {
                    "diff_split": 0.5,
                    "diff_accel": -0.5,
                    "diff_coast": 0.25
                  }
                }
                """;
        TuningParseResult parsed = TuningCodec.parseJsonc(nested);
        assertTrue(parsed.ok(), parsed.errorDetail());
        assertEquals("a//b /* c */", parsed.document().name(),
                "comment markers inside strings must survive");
        assertEquals(-0.4f, parsed.document().tuning().gearRatio(), 0f);
        assertEquals(0.3f, parsed.document().tuning().driftBalance(), 0f);
        assertEquals(-0.2f, parsed.document().tuning().brakeBias(), 0f);
        assertEquals(0.6f, parsed.document().tuning().suspension(), 0f);
        assertEquals(0.1f, parsed.document().tuning().steeringRatio(), 0f);
        assertEquals(0.5f, parsed.document().tuning().diffSplit(), 0f);
        assertEquals(-0.5f, parsed.document().tuning().diffAccel(), 0f);
        assertEquals(0.25f, parsed.document().tuning().diffCoast(), 0f);

        TuningParseResult flat = TuningCodec.parseJsonc(
                "{\"format_version\":1,\"vehicle_id\":\"x\",\"tuning.gear_ratio\":0.15,"
                        + "\"diff_split\":-0.25,\"custom\":true}");
        assertTrue(flat.ok(), flat.errorDetail());
        assertEquals(0.15f, flat.document().tuning().gearRatio(), 0f);
        assertEquals(-0.25f, flat.document().tuning().diffSplit(), 0f);
        assertTrue(flat.warnings().contains("unknown_key:custom"));
    }

    @Test
    void jsoncRejectsMalformedJsonAndWrongValueTypes() {
        assertEquals("INVALID_JSON", TuningCodec.parseJsonc("{").errorCode());
        assertEquals("INVALID_JSON", TuningCodec.parseJsonc("[]").errorCode());
        assertEquals("INVALID_JSON", TuningCodec.parseJsonc("{\"a\":1} trailing").errorCode());
        assertEquals("INVALID_JSON_VALUE",
                TuningCodec.parseJsonc("{\"vehicle_id\":42}").errorCode());
        assertEquals("INVALID_NUMBER",
                TuningCodec.parseJsonc("{\"tuning\":{\"gear_ratio\":\"oops\"}}").errorCode());
        assertEquals("UNSUPPORTED_FORMAT_VERSION",
                TuningCodec.parseJsonc("{\"format_version\":2}").errorCode());
        assertEquals("INVALID_JSON",
                TuningCodec.parseJsonc("{\"tuning\":{\"gear_ratio\":0.1} /* unterminated").errorCode());
    }

    @Test
    void shareCodeRoundTripIsCompactAndStable() {
        TuningDocument document = new TuningDocument(1, "example:mustang", "Track Day", SAMPLE);
        String code = TuningCodec.exportShareCode(document);

        assertTrue(code.startsWith(TuningCodec.SHARE_CODE_PREFIX));
        assertTrue(code.length() < 100, "typical share code stays compact, got " + code.length());
        TuningParseResult parsed = TuningCodec.parseShareCode(code);
        assertTrue(parsed.ok(), parsed.errorDetail());
        assertEquals("example:mustang", parsed.document().vehicleId());
        assertEquals("Track Day", parsed.document().name());
        assertTuningEquals(SAMPLE, parsed.document().tuning(), 1.0e-4f);
        assertEquals(1, parsed.document().formatVersion());
    }

    @Test
    void shareCodeRejectsTamperingTruncationAndBadInput() {
        String code = TuningCodec.exportShareCode(
                new TuningDocument(1, "example:car", "Name", SAMPLE));
        int tamperIndex = TuningCodec.SHARE_CODE_PREFIX.length() + 8;
        char original = code.charAt(tamperIndex);
        char replacement = original == 'A' ? 'B' : 'A';
        String tampered = code.substring(0, tamperIndex) + replacement
                + code.substring(tamperIndex + 1);
        TuningParseResult tamperedResult = TuningCodec.parseShareCode(tampered);
        assertFalse(tamperedResult.ok());
        assertEquals("SHARE_CODE_CHECKSUM", tamperedResult.errorCode(),
                "a single-character edit must be caught by CRC16");

        assertEquals("SHARE_CODE_CHECKSUM",
                TuningCodec.parseShareCode(code.substring(0, code.length() - 4)).errorCode(),
                "truncation must be caught before any field is trusted");
        assertEquals("INVALID_SHARE_CODE", TuningCodec.parseShareCode("NOPE").errorCode());
        assertEquals("INVALID_SHARE_CODE",
                TuningCodec.parseShareCode("FMTM1:@@@@").errorCode());
        assertEquals("SHARE_CODE_TOO_LONG", TuningCodec.parseShareCode(
                TuningCodec.SHARE_CODE_PREFIX + "A".repeat(TuningCodec.MAX_SHARE_CODE_CHARS))
                .errorCode());
    }

    @Test
    void parseAutoSniffsEveryFormat() {
        TuningDocument document = new TuningDocument(1, "example:car", "Track Day", SAMPLE);
        TuningParseResult txt = TuningCodec.parseAuto(TuningCodec.exportTxt(document));
        TuningParseResult json = TuningCodec.parseAuto(
                "{\"format_version\":1,\"vehicle_id\":\"example:car\",\"name\":\"Track Day\","
                        + "\"tuning\":{\"gear_ratio\":-0.5}}");
        TuningParseResult share = TuningCodec.parseAuto(TuningCodec.exportShareCode(document));

        assertTrue(txt.ok() && json.ok() && share.ok());
        assertEquals(-0.5f, txt.document().tuning().gearRatio(), 0f);
        assertEquals(-0.5f, json.document().tuning().gearRatio(), 0f);
        assertTuningEquals(SAMPLE, share.document().tuning(), 1.0e-4f);
    }

    @Test
    void threeFormatsConvertWithoutLosingValues() {
        TuningDocument original = new TuningDocument(1, "example:buggy", "Track Day", SAMPLE);
        TuningParseResult viaTxt = TuningCodec.parseTxt(TuningCodec.exportTxt(original));
        TuningParseResult viaShare = TuningCodec.parseShareCode(
                TuningCodec.exportShareCode(original));
        TuningParseResult viaJson = TuningCodec.parseJsonc("""
                {
                  "format_version": 1,
                  "vehicle_id": "example:buggy",
                  "name": "Track Day",
                  "tuning": {
                    "gear_ratio": -0.5, "drift_balance": 0.25, "brake_bias": -0.75,
                    "suspension": 0.1, "steering_ratio": 0.9
                  },
                  "drivetrain": {
                    "diff_split": 0.3, "diff_accel": -0.2, "diff_coast": 0.05
                  }
                }
                """);

        assertTrue(viaTxt.ok() && viaShare.ok() && viaJson.ok());
        assertTuningEquals(original.tuning(), viaTxt.document().tuning(), 0f);
        assertTuningEquals(original.tuning(), viaJson.document().tuning(), 0f);
        assertTuningEquals(original.tuning(), viaShare.document().tuning(), 1.0e-4f);
    }

    @Test
    void documentNormalizesNamesAndNullTuning() {
        TuningDocument document = new TuningDocument(1, null, " A\u0000B ", null);
        assertEquals("", document.vehicleId());
        assertEquals("AB", document.name());
        assertEquals(VehicleTuning.STOCK, document.tuning());
        assertNotNull(TuningCodec.exportTxt(null));
    }

    private static void assertTuningEquals(VehicleTuning expected, VehicleTuning actual, float delta) {
        assertEquals(expected.gearRatio(), actual.gearRatio(), delta);
        assertEquals(expected.driftBalance(), actual.driftBalance(), delta);
        assertEquals(expected.brakeBias(), actual.brakeBias(), delta);
        assertEquals(expected.suspension(), actual.suspension(), delta);
        assertEquals(expected.steeringRatio(), actual.steeringRatio(), delta);
        assertEquals(expected.diffSplit(), actual.diffSplit(), delta);
        assertEquals(expected.diffAccel(), actual.diffAccel(), delta);
        assertEquals(expected.diffCoast(), actual.diffCoast(), delta);
        assertEquals(expected.presetName(), actual.presetName());
    }
}
