package dev.flymetothemcoo.adapter262.client.camera;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.adapter262.client.camera.CameraAttitudeMath.CameraAxesPolicy;
import dev.flymetothemcoo.adapter262.client.config.ClientSettings;
import dev.flymetothemcoo.api.CameraFollowOptions;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.junit.jupiter.api.Test;

class CameraPolicyResolverTest {
    private final ClientSettings base = ClientSettings.blankForTest();

    @Test
    void temporaryFollowSuspendsMouseAndLeavesBasePreferencesUntouched() {
        assertTrue(CameraPolicyResolver.mouseFlightEnabled(true, null));
        assertFalse(CameraPolicyResolver.mouseFlightEnabled(true, CameraFollowOptions.FULL));
        for (boolean detached : new boolean[] {false, true}) {
            assertEquals(CameraAxesPolicy.NONE, resolve(detached, true, false, null));
            CameraAxesPolicy active = resolve(detached, true, false, CameraFollowOptions.FULL);
            assertEquals(new CameraAxesPolicy(true, true, true, true, detached), active);
            assertEquals(CameraAxesPolicy.NONE, resolve(detached, true, false, null));
        }
        assertTrue(CameraPolicyResolver.mouseFlightEnabled(true, null));
        assertFalse(CameraPolicyResolver.mouseFlightEnabled(false, null));
        assertFalse(base.threeAxisFreeCamera());
        assertFalse(base.thirdPersonRollSync());
        assertFalse(resolve(true, false, false, null).followRoll());
    }

    @Test
    void selectiveFollowRespectsFreeLookAndBothRollSyncFlags() {
        CameraFollowOptions pitchOnly = new CameraFollowOptions(true, true, true,
                false, true, false, false, false);
        assertEquals(new CameraAxesPolicy(false, true, false, true, false),
                resolve(false, true, false, pitchOnly));
        assertEquals(new CameraAxesPolicy(false, true, false, true, true),
                resolve(true, true, false, pitchOnly));
        assertEquals(CameraAxesPolicy.NONE, resolve(true, true, true, pitchOnly));
        assertFalse(resolve(false, true, true, CameraFollowOptions.FULL).followYaw());
        // FA-only roll remains readable during free look without moving the third-person anchor.
        assertEquals(new CameraAxesPolicy(false, false, true, true, false),
                resolve(true, true, true, CameraFollowOptions.FULL));
        assertTrue(resolve(false, false, false, null).followRoll());
    }

    @Test
    void activeLeaseCannotAttachToAnUnmanagedCameraOrInventTelemetry() {
        for (int flags = 0; flags < 7; flags++) {
            assertEquals(CameraAxesPolicy.NONE, CameraPolicyResolver.resolve(true,
                    (flags & 1) != 0, (flags & 2) != 0, (flags & 4) != 0,
                    true, false, base, CameraFollowOptions.FULL));
        }
    }

    @Test
    void cockpitAndThirdPersonMatricesExposeTheSameSingleBankAcrossTheRollSeam() {
        float yaw = 137f;
        Quaternionf baseView = CameraAttitudeMath.baseViewRotation(0f, yaw);
        for (float pitch : new float[] {-75f, -48f, 0f, 48f, 75f}) {
            for (float roll : new float[] {-179.9f, -90f, 0f, 90f, 179.9f}) {
                Quaternionf cockpit = CameraAttitudeMath.syncedCameraRotation(
                        CameraAttitudeMath.baseCameraRotation(0f, yaw), pitch, roll);
                Quaternionf exterior = CameraAttitudeMath.thirdPersonCameraRotation(pitch, yaw, roll);
                for (Quaternionf camera : new Quaternionf[] {cockpit, exterior}) {
                    // MC 26.2 Camera.getViewRotationMatrix uses the conjugate of Camera.rotation.
                    Quaternionf view = camera.conjugate(new Quaternionf());
                    assertEquals(roll, CameraAttitudeMath.extractRoll(view, baseView), 1.0e-4f);
                    assertTrue(new Matrix4f().rotation(view).equals(new Matrix4f().rotation(
                            CameraAttitudeMath.syncedViewRotation(baseView, pitch, roll)), 1.0e-5f));
                }
            }
        }
    }

    @Test
    void seatYawSuppressionRespectsFollowYawAndFreeLook() {
        assertFalse(CameraPolicyResolver.suppressSeatYaw(false, false, false, true, true, true));
        assertTrue(CameraPolicyResolver.suppressSeatYaw(false, true, false, true, true, true),
                "holding free-look must stop the seat from dragging yaw");

        assertTrue(CameraPolicyResolver.suppressSeatYaw(false, false, true, true, true, false));
        assertTrue(CameraPolicyResolver.suppressSeatYaw(true, false, true, true, true, false));

        assertFalse(CameraPolicyResolver.suppressSeatYaw(false, false, true, true, true, true));
        assertFalse(CameraPolicyResolver.suppressSeatYaw(true, false, true, true, true, true));
        assertTrue(CameraPolicyResolver.suppressSeatYaw(true, false, true, true, false, true));
    }

    private CameraAxesPolicy resolve(boolean detached, boolean mouseFlight, boolean freeLook,
                                     CameraFollowOptions override) {
        return CameraPolicyResolver.resolve(detached, true, true, true, mouseFlight, freeLook,
                base, override);
    }
}
