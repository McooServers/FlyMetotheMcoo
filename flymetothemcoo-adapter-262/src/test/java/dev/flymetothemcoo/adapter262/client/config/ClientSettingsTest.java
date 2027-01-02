package dev.flymetothemcoo.adapter262.client.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.adapter262.client.hud.VehicleHudState;
import org.junit.jupiter.api.Test;

/** Disk-free tests for the client preference parsing, clamping and corrupt-file fallback. */
class ClientSettingsTest {
    @Test
    void remembersIndependentCornerInsetsAndSanitizesInvalidValues() {
        var settings = ClientSettings.fromJsonForTest("""
                {"hudEnabled":false,"hudCorner":"BOTTOM_RIGHT",
                 "hudOffsetX_TOP_LEFT":16,"hudOffsetY_TOP_LEFT":42,
                 "hudOffsetX_BOTTOM_RIGHT":-10,"hudOffsetY_BOTTOM_RIGHT":999999,
                 "hudOffsetX_BOTTOM_LEFT":"bad"}
                """);
        var restored = ClientSettings.fromJsonForTest(settings.toJsonForTest());
        assertFalse(restored.hudEnabled());
        assertEquals(VehicleHudState.Corner.BOTTOM_RIGHT, restored.hudCorner());
        assertEquals(new ClientSettings.HudOffset(16, 42), restored.hudOffset(VehicleHudState.Corner.TOP_LEFT));
        assertEquals(new ClientSettings.HudOffset(0, 512), restored.hudOffset(VehicleHudState.Corner.BOTTOM_RIGHT));
        assertEquals(ClientSettings.HudOffset.ZERO, restored.hudOffset(VehicleHudState.Corner.BOTTOM_LEFT));
        assertEquals(ClientSettings.HudOffset.ZERO, restored.hudOffset(VehicleHudState.Corner.TOP_RIGHT));
    }

    @Test
    void parsesClampsAndAppliesEveryField() {
        ClientSettings settings = ClientSettings.fromJsonForTest("""
                {"hudEnabled":false,"hudCorner":"BOTTOM_LEFT","alertSoundEnabled":false,
                 "firstPersonModelVisible":false,"mouseFlightDefault":true,
                 "previewAutoRotate":true,"mouseFlightSensitivity":99.0,
                 "thirdPersonDistanceScale":0.01,"lodDistanceScale":9.0,
                 "actionFeedbackVisible":false}
                """);
        assertFalse(settings.hudEnabled());
        assertEquals(VehicleHudState.Corner.BOTTOM_LEFT, settings.hudCorner());
        assertFalse(settings.alertSoundEnabled());
        assertFalse(settings.firstPersonModelVisible());
        assertTrue(settings.mouseFlightDefault());
        assertTrue(settings.previewAutoRotate());
        assertEquals(ClientSettings.SENSITIVITY_MAX, settings.mouseFlightSensitivity(), 0.0001f);
        assertEquals(ClientSettings.SCALE_MIN, settings.thirdPersonDistanceScale(), 0.0001f);
        assertEquals(ClientSettings.SCALE_MAX, settings.lodDistanceScale(), 0.0001f);
        assertFalse(settings.actionFeedbackVisible());
    }

    @Test
    void serialisedDefaultsRoundTrip() {
        String json = ClientSettings.blankForTest().toJsonForTest();
        ClientSettings decoded = ClientSettings.fromJsonForTest(json);
        assertTrue(decoded.hudEnabled());
        assertEquals(VehicleHudState.Corner.TOP_RIGHT, decoded.hudCorner());
        assertTrue(decoded.alertSoundEnabled());
        assertTrue(decoded.firstPersonModelVisible());
        assertFalse(decoded.mouseFlightDefault());
        assertFalse(decoded.wheelSteering());
        assertFalse(decoded.previewAutoRotate());
        assertEquals(1.0f, decoded.mouseFlightSensitivity(), 0.0001f);
        assertEquals(1.0f, decoded.thirdPersonDistanceScale(), 0.0001f);
        assertEquals(1.0f, decoded.lodDistanceScale(), 0.0001f);
        assertTrue(decoded.actionFeedbackVisible());
    }

    @Test
    void cameraAttitudeSyncDefaultsTrueAndRoundTrips() {
        ClientSettings defaults = ClientSettings.fromJsonForTest("{}");
        assertTrue(defaults.cameraAttitudeSync(), "missing key must default to true");

        ClientSettings disabled = ClientSettings.fromJsonForTest(
                "{\"cameraAttitudeSync\":false}");
        assertFalse(disabled.cameraAttitudeSync());
        assertFalse(ClientSettings.fromJsonForTest(disabled.toJsonForTest())
                .cameraAttitudeSync(), "false must survive serialization");

        ClientSettings enabled = ClientSettings.fromJsonForTest(
                "{\"cameraAttitudeSync\":true}");
        assertTrue(enabled.cameraAttitudeSync());
        assertTrue(ClientSettings.fromJsonForTest(enabled.toJsonForTest())
                .cameraAttitudeSync());
        assertTrue(ClientSettings.blankForTest().cameraAttitudeSync(),
                "in-memory defaults must enable attitude sync");
    }

    @Test
    void wheelSteeringDefaultsFalseAndRoundTrips() {
        assertFalse(ClientSettings.fromJsonForTest("{}").wheelSteering());
        ClientSettings enabled = ClientSettings.fromJsonForTest("{\"wheelSteering\":true}");
        assertTrue(enabled.wheelSteering());
        assertTrue(ClientSettings.fromJsonForTest(enabled.toJsonForTest()).wheelSteering());
    }

    @Test
    void splitAxisCameraDefaultsAndRoundTrip() {
        ClientSettings defaults = ClientSettings.blankForTest();
        assertFalse(defaults.threeAxisFreeCamera(), "the master switch defaults off");
        assertTrue(defaults.firstPersonAttitudeFollow());
        assertTrue(defaults.thirdPersonAttitudeFollow());
        assertTrue(defaults.followYaw());
        assertTrue(defaults.followPitch());
        assertTrue(defaults.followRoll());
        assertFalse(defaults.thirdPersonRollSync(),
                "third-person roll sync stays off to avoid motion sickness by default");

        ClientSettings decoded = ClientSettings.fromJsonForTest(defaults.toJsonForTest());
        assertFalse(decoded.threeAxisFreeCamera());
        assertTrue(decoded.firstPersonAttitudeFollow());
        assertTrue(decoded.thirdPersonAttitudeFollow());
        assertTrue(decoded.followYaw());
        assertTrue(decoded.followPitch());
        assertTrue(decoded.followRoll());
        assertFalse(decoded.thirdPersonRollSync());
    }

    @Test
    void splitAxisCameraFieldsParseAndOldJsonFallsBack() {
        ClientSettings parsed = ClientSettings.fromJsonForTest("""
                {"threeAxisFreeCamera":true,"firstPersonAttitudeFollow":false,
                 "thirdPersonAttitudeFollow":false,"followYaw":false,
                 "followPitch":false,"followRoll":false,"thirdPersonRollSync":true}
                """);
        assertTrue(parsed.threeAxisFreeCamera());
        assertFalse(parsed.firstPersonAttitudeFollow());
        assertFalse(parsed.thirdPersonAttitudeFollow());
        assertFalse(parsed.followYaw());
        assertFalse(parsed.followPitch());
        assertFalse(parsed.followRoll());
        assertTrue(parsed.thirdPersonRollSync());

        ClientSettings roundTrip = ClientSettings.fromJsonForTest(parsed.toJsonForTest());
        assertTrue(roundTrip.threeAxisFreeCamera());
        assertFalse(roundTrip.firstPersonAttitudeFollow());
        assertFalse(roundTrip.thirdPersonAttitudeFollow());
        assertFalse(roundTrip.followYaw());
        assertFalse(roundTrip.followPitch());
        assertFalse(roundTrip.followRoll());
        assertTrue(roundTrip.thirdPersonRollSync());

        ClientSettings legacy = ClientSettings.fromJsonForTest("{\"cameraAttitudeSync\":false}");
        assertFalse(legacy.cameraAttitudeSync(), "legacy keys still parse");
        assertFalse(legacy.threeAxisFreeCamera());
        assertTrue(legacy.firstPersonAttitudeFollow());
        assertTrue(legacy.thirdPersonAttitudeFollow());
        assertTrue(legacy.followYaw());
        assertTrue(legacy.followPitch());
        assertTrue(legacy.followRoll());
        assertFalse(legacy.thirdPersonRollSync());
    }

    @Test
    void corruptJsonAndUnknownCornerFallBackToDefaults() {
        ClientSettings corrupt = ClientSettings.fromJsonForTest("{not-json");
        assertTrue(corrupt.hudEnabled());
        assertEquals(VehicleHudState.Corner.TOP_RIGHT, corrupt.hudCorner());
        assertEquals(1.0f, corrupt.mouseFlightSensitivity(), 0.0001f);

        ClientSettings unknown = ClientSettings.fromJsonForTest(
                "{\"hudCorner\":\"NOPE\",\"mouseFlightSensitivity\":\"abc\"}");
        assertEquals(VehicleHudState.Corner.TOP_RIGHT, unknown.hudCorner());
        assertEquals(1.0f, unknown.mouseFlightSensitivity(), 0.0001f);
    }

    @Test
    void lastSelectedDefIdRoundTripsAndDefaultsEmpty() {
        ClientSettings decoded = ClientSettings.fromJsonForTest(
                "{\"lastSelectedDefId\":\"pack:bamboo_hopper\"}");
        assertEquals("pack:bamboo_hopper", decoded.lastSelectedDefId());
        assertEquals("pack:bamboo_hopper", ClientSettings.fromJsonForTest(
                decoded.toJsonForTest()).lastSelectedDefId());
        assertEquals("", ClientSettings.blankForTest().lastSelectedDefId());
    }

    @Test
    void clampHonoursBoundsAndNonFiniteInput() {
        assertEquals(0.2f, ClientSettings.clamp(0f, 0.2f, 2.5f), 0.0001f);
        assertEquals(2.5f, ClientSettings.clamp(100f, 0.2f, 2.5f), 0.0001f);
        assertEquals(1.0f, ClientSettings.clamp(Float.NaN, 0.2f, 2.5f), 0.0001f);
        assertEquals(1.5f, ClientSettings.clamp(1.5f, 0.5f, 2.0f), 0.0001f);
    }

    @Test
    void hideOtherCustomLightsDefaultsFalseAndRoundTrips() {
        assertFalse(ClientSettings.fromJsonForTest("{}").hideOtherCustomLights());
        ClientSettings hidden = ClientSettings.fromJsonForTest(
                "{\"hideOtherCustomLights\":true}");
        assertTrue(hidden.hideOtherCustomLights());
        assertTrue(ClientSettings.fromJsonForTest(hidden.toJsonForTest())
                .hideOtherCustomLights(), "true must survive serialization");
        assertFalse(ClientSettings.blankForTest().hideOtherCustomLights(),
                "in-memory default keeps every player's customization visible");
    }

    @Test
    void mouseFlightAttitudeSyncDefaultsFalseAndRoundTrips() {
        assertFalse(ClientSettings.fromJsonForTest("{}").mouseFlightAttitudeSync());
        assertFalse(ClientSettings.blankForTest().mouseFlightAttitudeSync());
        ClientSettings enabled = ClientSettings.fromJsonForTest(
                "{\"mouseFlightAttitudeSync\":true}");
        assertTrue(enabled.mouseFlightAttitudeSync());
        assertTrue(ClientSettings.fromJsonForTest(enabled.toJsonForTest())
                .mouseFlightAttitudeSync());
    }
}