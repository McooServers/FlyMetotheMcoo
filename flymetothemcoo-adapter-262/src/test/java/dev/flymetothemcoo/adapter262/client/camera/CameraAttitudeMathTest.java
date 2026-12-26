package dev.flymetothemcoo.adapter262.client.camera;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.math.Axis;
import dev.flymetothemcoo.adapter262.client.camera.CameraAttitudeMath.CameraAxesPolicy;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

/** Pure matrix/quaternion tests for the first-person camera attitude sync pipeline. */
class CameraAttitudeMathTest {
    private static final float EPSILON = 1.0E-4f;

    @Test
    void syncedViewIsLegacyWorldRotationTimesBaseView() {
        for (float yaw : new float[] {0f, 37f, -120f}) {
            for (float cameraPitch : new float[] {0f, 11f, -8f}) {
                for (float pitch : new float[] {0f, 15f, -22f}) {
                    for (float roll : new float[] {0f, 25f, -45f}) {
                        Quaternionf baseView = CameraAttitudeMath.baseViewRotation(cameraPitch, yaw);
                        Quaternionf expected = CameraAttitudeMath.vehicleLocalRotation(pitch, roll)
                                .mul(new Quaternionf(baseView));
                        Quaternionf actual = CameraAttitudeMath.syncedViewRotation(
                                baseView, pitch, roll);
                        assertQuaternionEquals(expected, actual, "yaw=" + yaw + " pitch=" + pitch
                                + " roll=" + roll);
                    }
                }
            }
        }
    }

    @Test
    void cameraRotationIsTheInverseOfTheSyncedView() {
        Quaternionf baseView = CameraAttitudeMath.baseViewRotation(7f, 53f);
        Quaternionf baseCameraRotation = baseView.conjugate(new Quaternionf());
        for (float pitch : new float[] {0f, 12f, -31f}) {
            for (float roll : new float[] {0f, 25f, -25f, 45f, -45f}) {
                Quaternionf syncedView = CameraAttitudeMath.syncedViewRotation(
                        baseView, pitch, roll);
                Quaternionf syncedCamera = CameraAttitudeMath.syncedCameraRotation(
                        baseCameraRotation, pitch, roll);
                assertQuaternionEquals(syncedView,
                        syncedCamera.conjugate(new Quaternionf()),
                        "pitch=" + pitch + " roll=" + roll);
            }
        }
    }

    @Test
    void shipLookViewMatchesCameraRotationComposition() {
        for (float yaw : new float[] {0f, 37f, -120f}) {
            for (float pitch : new float[] {0f, 12f, -31f}) {
                for (float shipYaw : new float[] {0f, 45f, -90f}) {
                    for (float shipPitch : new float[] {0f, 20f, -35f}) {
                        Quaternionf baseView = CameraAttitudeMath.baseViewRotation(pitch, yaw);
                        Quaternionf syncedView = CameraAttitudeMath.syncedViewRotation(
                                baseView, 18f, -12f);
                        Quaternionf expected = syncedView;
                        if (shipYaw != 0f || shipPitch != 0f) {
                            // Camera.rotation = C * R^-1 * Ry(-shipYaw) * Rx(shipPitch); the view
                            // is its conjugate, i.e. Rx(-shipPitch) * Ry(shipYaw) * syncedView.
                            Quaternionf camera = CameraAttitudeMath.syncedCameraRotation(
                                    CameraAttitudeMath.baseCameraRotation(pitch, yaw), 18f, -12f);
                            Quaternionf rotated = new Quaternionf(camera)
                                    .rotateY((float) Math.toRadians(-shipYaw))
                                    .rotateX((float) Math.toRadians(shipPitch));
                            expected = rotated.conjugate(new Quaternionf());
                        }
                        Quaternionf actual = CameraAttitudeMath.withShipLook(
                                new Quaternionf(syncedView), shipYaw, shipPitch);
                        assertQuaternionEquals(expected, actual,
                                "shipYaw=" + shipYaw + " shipPitch=" + shipPitch);
                    }
                }
            }
        }
        Quaternionf untouched = CameraAttitudeMath.baseViewRotation(0f, 0f);
        assertSame(untouched, CameraAttitudeMath.withShipLook(untouched, 0f, 0f));
    }

    @Test
    void rollIsRecoveredExactlyFromTheRelativeViewMatrix() {
        Quaternionf baseView = CameraAttitudeMath.baseViewRotation(11f, 37f);
        for (float pitch : new float[] {0f, 15f, -30f}) {
            for (float roll : new float[] {0f, 25f, -25f, 45f, -45f}) {
                Quaternionf syncedView = CameraAttitudeMath.syncedViewRotation(
                        baseView, pitch, roll);
                assertEquals(roll, CameraAttitudeMath.extractRoll(syncedView, baseView), EPSILON,
                        "pitch=" + pitch + " roll=" + roll);
            }
        }
    }

    @Test
    void ordinaryBankingProducesNonZeroReadableRollWithoutStuntGating() {
        Quaternionf baseView = CameraAttitudeMath.baseViewRotation(0f, 0f);
        Quaternionf syncedView = CameraAttitudeMath.syncedViewRotation(baseView, 0f, 18f);
        assertEquals(18f, CameraAttitudeMath.extractRoll(syncedView, baseView), EPSILON,
                "an ordinary 18-degree bank must be visible to a read-only HUD");
        Matrix4f viewMatrix = new Matrix4f().rotation(syncedView.conjugate(new Quaternionf()));
        assertTrue(Math.abs(viewMatrix.m01()) > 1.0E-3f,
                "the view rotation matrix must contain a roll term");
    }

    @Test
    void newCockpitPipelineIsEquivalentToTheLegacyPipelineOnWorldPoints() {
        float cameraXRot = 11f;
        float cameraYRot = 37f;
        float vehicleYaw = 82f;
        float vehiclePitch = 15f;
        float vehicleRoll = 25f;
        Vector3f eyeOffset = new Vector3f(0.2f, 1.5f, -0.4f);

        Quaternionf baseView = CameraAttitudeMath.baseViewRotation(cameraXRot, cameraYRot);
        Quaternionf vehicleRotation = CameraAttitudeMath.vehicleLocalRotation(
                vehiclePitch, vehicleRoll);
        Quaternionf syncedView = CameraAttitudeMath.syncedViewRotation(
                baseView, vehiclePitch, vehicleRoll);

        Matrix4f vOld = new Matrix4f().rotation(baseView);
        Matrix4f vNew = new Matrix4f().rotation(syncedView);
        Matrix4f local = new Matrix4f().rotation(vehicleRotation);
        Matrix4f offset = new Matrix4f().translation(eyeOffset);

        // Legacy: pose stack applies local roll/pitch, then the camera-space offset is conjugated
        // with V_old; the camera view follows.
        Matrix4f oldConjugatedOffset = new Matrix4f(vOld).mul(offset)
                .mul(new Matrix4f(vOld).invert());
        Matrix4f oldTotal = new Matrix4f(local).mul(oldConjugatedOffset).mul(vOld);

        // New: the camera already contains V_new = R_vehicle * V_old, and the pose only conjugates
        // the offset with V_new.
        Matrix4f newConjugatedOffset = new Matrix4f(vNew).mul(offset)
                .mul(new Matrix4f(vNew).invert());
        Matrix4f newTotal = new Matrix4f(newConjugatedOffset).mul(vNew);

        for (Vector4f point : worldPoints(vehicleYaw)) {
            Vector4f expected = oldTotal.transform(new Vector4f(point));
            Vector4f actual = newTotal.transform(new Vector4f(point));
            assertEquals(expected.x, actual.x, EPSILON, "x");
            assertEquals(expected.y, actual.y, EPSILON, "y");
            assertEquals(expected.z, actual.z, EPSILON, "z");
            assertEquals(expected.w, actual.w, EPSILON, "w");
        }
    }

    @Test
    void zeroAttitudeKeepsTheVanillaViewAndDirections() {
        Quaternionf baseView = CameraAttitudeMath.baseViewRotation(13f, -71f);
        Quaternionf syncedView = CameraAttitudeMath.syncedViewRotation(baseView, 0f, 0f);
        assertQuaternionEquals(baseView, syncedView, "zero attitude must be an identity change");
        assertEquals(0f, CameraAttitudeMath.extractRoll(syncedView, baseView), EPSILON);
    }

    @Test
    void baseCameraRotationMatchesMinecraftYawConvention() {
        assertForward(0f, 0f, 0f, 0f, 1f, "yaw 0 faces south +Z");
        assertForward(90f, 0f, -1f, 0f, 0f, "yaw 90 faces west -X");
        assertForward(-90f, 0f, 1f, 0f, 0f, "yaw -90 faces east +X");
        assertForward(180f, 0f, 0f, 0f, -1f, "yaw 180 faces north -Z");

        Vector3f down = forwardOf(0f, 30f);
        assertTrue(down.y < 0f, "positive xRot looks downward: " + down);
        assertTrue(down.z > 0f, "positive xRot still faces south: " + down);
    }

    @Test
    void baseViewAndCameraRotationsMatchMojangAxisComposition() {
        for (float yaw : new float[] {0f, 37f, -120f, 180f}) {
            for (float pitch : new float[] {0f, 11f, -8f}) {
                Quaternionf expectedView = Axis.XP.rotationDegrees(pitch)
                        .mul(Axis.YP.rotationDegrees(yaw + 180.0f));
                Quaternionf actualView = CameraAttitudeMath.baseViewRotation(pitch, yaw);
                assertQuaternionEquals(expectedView, actualView,
                        "baseView yaw=" + yaw + " pitch=" + pitch);

                Quaternionf expectedCamera = expectedView.conjugate(new Quaternionf());
                Quaternionf actualCamera = CameraAttitudeMath.baseCameraRotation(pitch, yaw);
                assertQuaternionEquals(expectedCamera, actualCamera,
                        "baseCamera yaw=" + yaw + " pitch=" + pitch);
            }
        }
    }

    @Test
    void vehicleOrientationMatchesMojangAxisComposition() {
        for (float yaw : new float[] {0f, 37f, -120f}) {
            for (float pitch : new float[] {0f, 15f, -22f}) {
                for (float roll : new float[] {0f, 25f, -45f}) {
                    Quaternionf expected = Axis.YP.rotationDegrees(-yaw)
                            .mul(Axis.XP.rotationDegrees(pitch))
                            .mul(Axis.ZP.rotationDegrees(roll));
                    Quaternionf actual = CameraAttitudeMath.vehicleOrientation(
                            yaw, pitch, roll);
                    assertQuaternionEquals(expected, actual, "yaw=" + yaw + " pitch=" + pitch
                            + " roll=" + roll);
                }
            }
        }
    }

    @Test
    void directionVectorsAtNonZeroYawExposeTheTrueRoll() {
        float yaw = 90f;
        float roll = 25f;
        Quaternionf baseCamera = CameraAttitudeMath.baseCameraRotation(0f, yaw);
        Quaternionf syncedCamera = CameraAttitudeMath.syncedCameraRotation(
                baseCamera, 0f, roll);
        Vector3f forwards = new Vector3f();
        Vector3f up = new Vector3f();
        Vector3f left = new Vector3f();
        CameraAttitudeMath.updateDirections(syncedCamera, forwards, up, left);

        float rollRadians = (float) Math.toRadians(roll);
        assertEquals(-1f, forwards.x(), EPSILON, "yaw 90 faces west");
        assertEquals(0f, forwards.y(), EPSILON);
        assertEquals(0f, forwards.z(), EPSILON);
        assertEquals(Math.cos(rollRadians), up.y(), EPSILON);
        assertEquals(-Math.sin(rollRadians), up.z(), EPSILON);
        assertEquals(Math.sin(rollRadians), left.y(), EPSILON);
        assertEquals(Math.cos(rollRadians), left.z(), EPSILON);
    }

    @Test
    void directionVectorsExposeTheTrueRoll() {
        Quaternionf baseView = CameraAttitudeMath.baseViewRotation(0f, 0f);
        Quaternionf baseCamera = baseView.conjugate(new Quaternionf());
        Quaternionf syncedCamera = CameraAttitudeMath.syncedCameraRotation(
                baseCamera, 0f, 25f);
        Vector3f forwards = new Vector3f();
        Vector3f up = new Vector3f();
        Vector3f left = new Vector3f();
        CameraAttitudeMath.updateDirections(syncedCamera, forwards, up, left);

        float rollRadians = (float) Math.toRadians(25.0);
        assertEquals(-Math.sin(rollRadians), up.x(), EPSILON, "roll tilts the up vector");
        assertEquals(Math.cos(rollRadians), up.y(), EPSILON, "roll keeps the up vector unit-ish");
        assertEquals(1f, forwards.z(), EPSILON, "zero yaw looks toward +Z (south) in MC");
        assertEquals(Math.cos(rollRadians), left.x(), EPSILON);
        assertEquals(Math.sin(rollRadians), left.y(), EPSILON,
                "roll visibly rotates the camera left vector");
    }

    @Test
    void syncPredicateGatesEveryDisabledCase() {
        assertTrue(CameraAttitudeMath.shouldSync(false, true, true, true, false));
        assertFalse(CameraAttitudeMath.shouldSync(true, true, true, true, false),
                "third person must not tilt");
        assertFalse(CameraAttitudeMath.shouldSync(false, false, true, true, false),
                "only the local player camera may sync");
        assertFalse(CameraAttitudeMath.shouldSync(false, true, false, true, false),
                "vanilla/unmanaged vehicles must not sync");
        assertFalse(CameraAttitudeMath.shouldSync(false, true, true, false, false),
                "the client setting must be enabled");
        assertFalse(CameraAttitudeMath.shouldSync(false, true, true, true, true),
                "MouseFlight keeps a level aiming view");
    }

    @Test
    void defaultPolicyKeepsLegacyFirstPersonAndLevelThirdPerson() {
        CameraAxesPolicy legacy = policy(false, false, false, false, true, true,
                true, true, true, true, false);
        assertTrue(legacy.followYaw());
        assertTrue(legacy.followPitch());
        assertTrue(legacy.followRoll());
        assertTrue(legacy.syncCameraRotation(),
                "26.33.63 first-person roll/pitch sync must remain the default");
        assertFalse(legacy.thirdPersonBodyOffset());

        CameraAxesPolicy level = policy(false, false, false, false, true, true,
                true, true, true, false, false);
        assertTrue(level.followYaw());
        assertFalse(level.followPitch());
        assertFalse(level.followRoll());
        assertFalse(level.syncCameraRotation(),
                "disabling the first-person roll sync must return a level camera");

        CameraAxesPolicy third = policy(true, false, false, false, true, true,
                true, true, true, true, false);
        assertFalse(third.syncCameraRotation(), "default third person stays level");
        assertFalse(third.thirdPersonBodyOffset());

        CameraAxesPolicy thirdFa = policy(true, false, false, false, true, true,
                true, true, true, false, true);
        assertFalse(thirdFa.followYaw());
        assertFalse(thirdFa.followPitch());
        assertTrue(thirdFa.followRoll());
        assertTrue(thirdFa.syncCameraRotation(),
                "thirdPersonRollSync must expose the real roll even with the master switch off");
        assertFalse(thirdFa.thirdPersonBodyOffset(),
                "roll-only FA compatibility must not move the vanilla anchor");
    }

    @Test
    void splitAxisPolicyResolvesEveryFirstPersonBranch() {
        CameraAxesPolicy all = policy(false, false, false, true, true, true,
                true, true, true, true, false);
        assertTrue(all.followYaw());
        assertTrue(all.followPitch());
        assertTrue(all.followRoll());
        assertTrue(all.syncCameraRotation());

        CameraAxesPolicy yawOff = policy(false, false, false, true, true, true,
                false, true, true, false, false);
        assertFalse(yawOff.followYaw(), "the yaw switch must really detach yaw");
        assertTrue(yawOff.followPitch());
        assertTrue(yawOff.followRoll());

        CameraAxesPolicy rollOff = policy(false, false, false, true, true, true,
                true, true, false, false, false);
        assertFalse(rollOff.followRoll());
        assertTrue(rollOff.followPitch());
        assertTrue(rollOff.syncCameraRotation());

        CameraAxesPolicy rollOffDespiteFaSync = policy(false, false, false, true, true, true,
                true, true, false, true, false);
        assertFalse(rollOffDespiteFaSync.followRoll(),
                "disabling followRoll in three-axis mode must stop first-person roll even when FA sync defaults on");
        assertTrue(rollOffDespiteFaSync.followPitch());
        assertTrue(rollOffDespiteFaSync.syncCameraRotation());

        CameraAxesPolicy pitchOnly = policy(false, false, false, true, true, true,
                false, true, false, false, false);
        assertFalse(pitchOnly.followYaw());
        assertTrue(pitchOnly.followPitch());
        assertFalse(pitchOnly.followRoll());
        assertTrue(pitchOnly.syncCameraRotation());

        CameraAxesPolicy yawOnly = policy(false, false, false, true, true, true,
                true, false, false, false, false);
        assertTrue(yawOnly.followYaw());
        assertFalse(yawOnly.syncCameraRotation(),
                "yaw alone flows through the player view, not the Camera rotation");

        CameraAxesPolicy freeLook = policy(false, false, true, true, true, true,
                true, true, true, false, false);
        assertFalse(freeLook.followYaw(), "free look always keeps the player yaw");
        assertTrue(freeLook.followPitch());
        assertTrue(freeLook.followRoll());

        CameraAxesPolicy masterOff = policy(false, false, false, false, true, true,
                false, false, false, false, false);
        assertTrue(masterOff.followYaw(),
                "with the master switch off the legacy first-person yaw stays in charge");
        assertFalse(masterOff.syncCameraRotation());
    }

    @Test
    void thirdPersonPolicyFollowsOnlyEnabledAxes() {
        CameraAxesPolicy all = policy(true, false, false, true, true, true,
                true, true, true, true, false);
        assertTrue(all.followYaw());
        assertTrue(all.followPitch());
        assertTrue(all.followRoll());
        assertTrue(all.syncCameraRotation());
        assertTrue(all.thirdPersonBodyOffset());

        CameraAxesPolicy yawOnly = policy(true, false, false, true, true, true,
                true, false, false, true, false);
        assertTrue(yawOnly.followYaw());
        assertFalse(yawOnly.followPitch());
        assertFalse(yawOnly.followRoll());
        assertTrue(yawOnly.syncCameraRotation());
        assertTrue(yawOnly.thirdPersonBodyOffset());

        CameraAxesPolicy none = policy(true, false, false, true, true, true,
                false, false, false, true, false);
        assertFalse(none.syncCameraRotation());
        assertFalse(none.thirdPersonBodyOffset());

        CameraAxesPolicy followOff = policy(true, false, false, true, true, false,
                true, true, true, true, false);
        assertFalse(followOff.syncCameraRotation(),
                "thirdPersonAttitudeFollow=false disables the three-axis follow");
        assertFalse(followOff.thirdPersonBodyOffset());

        CameraAxesPolicy freeLook = policy(true, false, true, true, true, true,
                true, true, true, true, false);
        assertFalse(freeLook.syncCameraRotation(),
                "free look suspends the third-person follow so the player can orbit");
        assertFalse(freeLook.thirdPersonBodyOffset());

        CameraAxesPolicy faOnly = policy(true, false, false, false, true, true,
                true, true, true, true, true);
        assertFalse(faOnly.followYaw());
        assertFalse(faOnly.followPitch());
        assertTrue(faOnly.followRoll());
        assertTrue(faOnly.syncCameraRotation());
        assertFalse(faOnly.thirdPersonBodyOffset());
    }

    @Test
    void policyRequiresLocalManagedTelemetryAndNoMouseFlight() {
        assertAllFalse(CameraAxesPolicy.resolvePolicy(false, false, true, true, false, false,
                true, true, true, true, true, true, true, true));
        assertAllFalse(CameraAxesPolicy.resolvePolicy(false, true, false, true, false, false,
                true, true, true, true, true, true, true, true));
        assertAllFalse(CameraAxesPolicy.resolvePolicy(false, true, true, true, true, false,
                true, true, true, true, true, true, true, true));
        assertAllFalse(CameraAxesPolicy.resolvePolicy(false, true, true, false, false, false,
                true, true, true, true, true, true, true, true));
        CameraAxesPolicy noFirstSync = CameraAxesPolicy.resolvePolicy(false, true, true, true,
                false, false, false, true, true, true, true, true, false, false);
        assertFalse(noFirstSync.syncCameraRotation());
        assertFalse(noFirstSync.followPitch());
        assertFalse(noFirstSync.followRoll());
        assertAllFalse(CameraAxesPolicy.resolvePolicy(true, true, true, false, false, false,
                true, true, true, true, true, true, true, true));
    }

    @Test
    void firstPersonPartialAxesCarryExactlyOneRotation() {
        Quaternionf baseView = CameraAttitudeMath.baseViewRotation(5f, 40f);

        Quaternionf rollOnly = CameraAttitudeMath.syncedViewRotation(baseView, 0f, 25f);
        assertEquals(25f, CameraAttitudeMath.extractRoll(rollOnly, baseView), EPSILON);
        Quaternionf baseCamera = baseView.conjugate(new Quaternionf());
        Quaternionf rollCamera = CameraAttitudeMath.syncedCameraRotation(baseCamera, 0f, 25f);
        Vector3f baseForward = new Vector3f(0f, 0f, -1f).rotate(baseCamera);
        Vector3f rollForward = new Vector3f(0f, 0f, -1f).rotate(rollCamera);
        assertEquals(baseForward.x, rollForward.x, EPSILON,
                "roll alone must not change the camera facing direction");
        assertEquals(baseForward.y, rollForward.y, EPSILON);
        assertEquals(baseForward.z, rollForward.z, EPSILON);

        Quaternionf pitchOnly = CameraAttitudeMath.syncedViewRotation(baseView, 15f, 0f);
        assertEquals(0f, CameraAttitudeMath.extractRoll(pitchOnly, baseView), EPSILON,
                "pitch alone must not leak any roll");
        Quaternionf pitchCamera = CameraAttitudeMath.syncedCameraRotation(baseCamera, 15f, 0f);
        Vector3f pitchForward = new Vector3f(0f, 0f, -1f).rotate(pitchCamera);
        assertTrue(Math.abs(pitchForward.y - baseForward.y) > 0.01f,
                "pitch alone must actually tilt the camera");

        Quaternionf both = CameraAttitudeMath.syncedViewRotation(baseView, 15f, 25f);
        assertEquals(25f, CameraAttitudeMath.extractRoll(both, baseView), EPSILON,
                "the full pipeline applies the roll exactly once");
    }

    @Test
    void firstPersonPoseConjugationUsesTheAppliedViewExactlyOnce() {
        float cameraPitch = 5f;
        float cameraYaw = 40f;
        float appliedPitch = 15f;
        float appliedRoll = -25f;
        Vector3f eyeOffset = new Vector3f(0.2f, 1.5f, -0.4f);

        Quaternionf baseView = CameraAttitudeMath.baseViewRotation(cameraPitch, cameraYaw);
        Quaternionf view = CameraAttitudeMath.syncedViewRotation(
                baseView, appliedPitch, appliedRoll);
        Quaternionf camera = CameraAttitudeMath.syncedCameraRotation(
                baseView.conjugate(new Quaternionf()), appliedPitch, appliedRoll);
        assertQuaternionEquals(view, camera.conjugate(new Quaternionf()),
                "the pose basis must be the exact camera basis");

        Matrix4f v = new Matrix4f().rotation(view);
        Matrix4f translation = new Matrix4f().translation(eyeOffset);
        Matrix4f pose = new Matrix4f(v).mul(translation)
                .mul(new Matrix4f(v).invert());
        Matrix4f total = pose.mul(v);
        Matrix4f expected = new Matrix4f(v).mul(translation);
        assertMatrixEquals(expected, total,
                "the camera view must be applied once, not again by the cockpit conjugation");
        assertEquals(appliedRoll, CameraAttitudeMath.extractRoll(view, baseView), EPSILON,
                "the split-axis pipeline must expose exactly the applied roll");
    }

    @Test
    void thirdPersonRotationKeepsTheViewDirectionAndExposesRoll() {
        for (float yaw : new float[] {0f, 37f, -120f}) {
            for (float pitch : new float[] {0f, 15f, -22f}) {
                for (float roll : new float[] {0f, 25f, -45f}) {
                    Quaternionf baseCamera = CameraAttitudeMath.baseCameraRotation(pitch, yaw);
                    Quaternionf camera = CameraAttitudeMath.thirdPersonCameraRotation(
                            pitch, yaw, roll);
                    Vector3f expected = new Vector3f(0f, 0f, -1f).rotate(baseCamera);
                    Vector3f actual = new Vector3f(0f, 0f, -1f).rotate(camera);
                    assertEquals(expected.x, actual.x, EPSILON,
                            "pitch/yaw direction yaw=" + yaw + " pitch=" + pitch);
                    assertEquals(expected.y, actual.y, EPSILON);
                    assertEquals(expected.z, actual.z, EPSILON);

                    Quaternionf baseView = CameraAttitudeMath.baseViewRotation(pitch, yaw);
                    Quaternionf view = camera.conjugate(new Quaternionf());
                    assertEquals(roll, CameraAttitudeMath.extractRoll(view, baseView), EPSILON,
                            "third-person view must expose roll=" + roll);
                }
            }
        }
    }

    @Test
    void thirdPersonBodyOffsetIsBuiltFromRolledLocalAxes() {
        float distance = 7f;
        float yOffset = 1.4f;
        float pitch = 18f;
        float yaw = -63f;
        float roll = 32f;
        Quaternionf rotation = CameraAttitudeMath.thirdPersonCameraRotation(pitch, yaw, roll);
        Vector3f forward = new Vector3f(0f, 0f, -1f).rotate(rotation);
        Vector3f up = new Vector3f(0f, 1f, 0f).rotate(rotation);
        Vector3f expected = new Vector3f(forward).mul(-distance)
                .add(new Vector3f(up).mul(yOffset));

        Vector3f actual = CameraAttitudeMath.thirdPersonOffset(
                distance, yOffset, pitch, yaw, roll);
        assertEquals(expected.x, actual.x, EPSILON, "x");
        assertEquals(expected.y, actual.y, EPSILON, "y");
        assertEquals(expected.z, actual.z, EPSILON, "z");
        assertTrue(Math.abs(actual.x) + Math.abs(actual.z) > 0.0f,
                "a five-axis attitude must produce a rotated horizontal offset");
    }

    @Test
    void zeroRollThirdPersonCameraRestoresTheLevelHorizon() {
        Quaternionf rotation = CameraAttitudeMath.thirdPersonCameraRotation(0f, 0f, 0f);
        Vector3f up = new Vector3f(0f, 1f, 0f).rotate(rotation);
        assertEquals(0f, up.x, EPSILON);
        assertEquals(1f, up.y, EPSILON);
        assertEquals(0f, up.z, EPSILON);

        Vector3f offset = CameraAttitudeMath.thirdPersonOffset(4f, 1f, 0f, 0f, 0f);
        assertEquals(0f, offset.x, EPSILON);
        assertEquals(1f, offset.y, EPSILON);
        assertEquals(-4f, offset.z, EPSILON,
                "yaw 0 faces +Z, so the camera sits at -Z with a level horizon");
    }

    @Test
    void mouseFlightAttitudeSyncEnablesRollOnlyWithoutDoublingPitch() {
        CameraAxesPolicy disabled = CameraAxesPolicy.resolvePolicy(
                false, true, true, true, true, false,
                false, true, true, true, true, true, true, false, false);
        assertAllFalse(disabled);

        CameraAxesPolicy firstPerson = CameraAxesPolicy.resolvePolicy(
                false, true, true, true, true, false,
                false, true, true, true, true, true, true, false, true);
        assertFalse(firstPerson.followYaw(), "MouseFlight owns world yaw");
        assertFalse(firstPerson.followPitch(), "MouseFlight owns world pitch");
        assertTrue(firstPerson.followRoll(), "first-person roll breaks horizon");
        assertTrue(firstPerson.syncCameraRotation());
        assertFalse(firstPerson.thirdPersonBodyOffset());

        CameraAxesPolicy firstPersonSyncOff = CameraAxesPolicy.resolvePolicy(
                false, true, true, true, true, false,
                false, true, true, true, true, true, false, false, true);
        assertAllFalse(firstPersonSyncOff);

        CameraAxesPolicy thirdPerson = CameraAxesPolicy.resolvePolicy(
                true, true, true, true, true, false,
                false, true, true, true, true, true, true, true, true);
        assertFalse(thirdPerson.followYaw());
        assertFalse(thirdPerson.followPitch());
        assertTrue(thirdPerson.followRoll());
        assertTrue(thirdPerson.syncCameraRotation());
        assertFalse(thirdPerson.thirdPersonBodyOffset());
    }

    private static CameraAxesPolicy policy(boolean detached, boolean mouseFlight,
                                           boolean freeLook, boolean threeAxis,
                                           boolean firstFollow, boolean thirdFollow,
                                           boolean yaw, boolean pitch, boolean roll,
                                           boolean firstSync, boolean thirdSync) {
        return CameraAxesPolicy.resolvePolicy(detached, true, true, true, mouseFlight, freeLook,
                threeAxis, firstFollow, thirdFollow, yaw, pitch, roll, firstSync, thirdSync);
    }

    private static void assertAllFalse(CameraAxesPolicy policy) {
        assertFalse(policy.followYaw());
        assertFalse(policy.followPitch());
        assertFalse(policy.followRoll());
        assertFalse(policy.syncCameraRotation());
        assertFalse(policy.thirdPersonBodyOffset());
    }

    private static void assertForward(float yaw, float xRot, float expectedX, float expectedY,
                                      float expectedZ, String label) {
        Vector3f forward = forwardOf(yaw, xRot);
        assertEquals(expectedX, forward.x(), EPSILON, label + " x");
        assertEquals(expectedY, forward.y(), EPSILON, label + " y");
        assertEquals(expectedZ, forward.z(), EPSILON, label + " z");
    }

    private static Vector3f forwardOf(float yaw, float xRot) {
        Quaternionf rotation = CameraAttitudeMath.baseCameraRotation(xRot, yaw);
        return new Vector3f(0f, 0f, -1f).rotate(rotation);
    }

    private static Vector4f[] worldPoints(float vehicleYaw) {
        float yawRadians = (float) Math.toRadians(vehicleYaw);
        Vector4f nose = new Vector4f(-(float) Math.sin(yawRadians) * 12f, 64f,
                (float) Math.cos(yawRadians) * 12f, 1f);
        return new Vector4f[] {
                nose,
                new Vector4f(3f, 70f, -2f, 1f),
                new Vector4f(-7f, 58f, 9f, 1f),
                new Vector4f(0.5f, 64.25f, 0.5f, 1f)
        };
    }

    private static void assertQuaternionEquals(Quaternionf expected, Quaternionf actual,
                                               String label) {
        Matrix4f expectedMatrix = new Matrix4f().rotation(expected);
        Matrix4f actualMatrix = new Matrix4f().rotation(actual);
        assertMatrixEquals(expectedMatrix, actualMatrix, label);
    }

    private static void assertMatrixEquals(Matrix4f expected, Matrix4f actual, String label) {
        for (int column = 0; column < 4; column++) {
            for (int row = 0; row < 4; row++) {
                assertEquals(expected.get(column, row), actual.get(column, row), EPSILON,
                        label + " cell(" + column + "," + row + ")");
            }
        }
    }
}