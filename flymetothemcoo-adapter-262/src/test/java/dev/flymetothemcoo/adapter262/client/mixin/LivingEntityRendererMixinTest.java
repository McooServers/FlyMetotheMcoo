package dev.flymetothemcoo.adapter262.client.mixin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.flymetothemcoo.adapter262.client.render.PassengerLivingEntityRenderState;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Contract for the third-person rider heave (Issue 21). The store is the exact object the
 * render-state mixin delegates to, and {@code applyVehicleHeave} encodes the verified MC 26.2
 * sign (setupRotations runs before {@code scale(-1,-1,1)}, so +Y is up).
 */
class LivingEntityRendererMixinTest {
    private static final float EPS = 1.0e-6f;

    @Test
    void storeKeepsAttitudeAndHeave() {
        PassengerLivingEntityRenderState.Store store = new PassengerLivingEntityRenderState.Store();
        store.set(12.5f, -3.5f, 4.25f, 0.42f);
        assertTrue(store.active());
        assertEquals(12.5f, store.yaw(), EPS);
        assertEquals(-3.5f, store.pitch(), EPS);
        assertEquals(4.25f, store.roll(), EPS);
        assertEquals(0.42f, store.heave(), EPS);
    }

    @Test
    void clearResetsHeaveAndInactiveState() {
        PassengerLivingEntityRenderState.Store store = new PassengerLivingEntityRenderState.Store();
        store.set(1f, 2f, 3f, -0.35f);
        store.clear();
        assertFalse(store.active());
        assertEquals(0f, store.yaw(), EPS);
        assertEquals(0f, store.pitch(), EPS);
        assertEquals(0f, store.roll(), EPS);
        assertEquals(0f, store.heave(), EPS);
    }

    @Test
    void nonFiniteHeaveIsSanitizedToZero() {
        PassengerLivingEntityRenderState.Store store = new PassengerLivingEntityRenderState.Store();
        store.set(0f, 0f, 0f, Float.NaN);
        assertEquals(0f, store.heave(), EPS);
        store.set(0f, 0f, 0f, Float.POSITIVE_INFINITY);
        assertEquals(0f, store.heave(), EPS);
    }

    @Test
    void threeArgumentSetterDelegatesWithZeroHeave() {
        DelegatingState state = new DelegatingState();
        state.flyme$setVehicleAttitude(10f, 2f, 3f);
        assertTrue(state.flyme$hasVehicleAttitude());
        assertEquals(10f, state.flyme$vehicleYaw(), EPS);
        assertEquals(0f, state.flyme$vehicleHeave(), EPS);
    }

    @Test
    void positiveHeaveTranslatesUpBeforeTheInvertedScale() {
        PoseStack poseStack = new PoseStack();
        PassengerLivingEntityRenderState.applyVehicleHeave(poseStack, 0.35f);
        assertEquals(0.35f, poseStack.last().pose().m31(), EPS,
                "positive heave must be +Y before scale(-1,-1,1)");
    }

    @Test
    void zeroAndNonFiniteHeaveLeaveThePoseUntouched() {
        PoseStack poseStack = new PoseStack();
        PassengerLivingEntityRenderState.applyVehicleHeave(poseStack, 0f);
        PassengerLivingEntityRenderState.applyVehicleHeave(poseStack, Float.NaN);
        assertEquals(0f, poseStack.last().pose().m31(), EPS);
    }

    @Test
    void mixinClassesNeverDeclareNonPrivateStaticMethods() throws IOException {
        Pattern staticMethod = Pattern.compile("^\\s*(?:public\\s+|protected\\s+)?static\\s+(?!final\\s+class\\b|class\\b|interface\\b)[^;=]+\\(");
        List<Path> mixinDirs = List.of(
                Path.of("src/main/java/dev/flymetothemcoo/adapter262/mixin"),
                Path.of("src/client/java/dev/flymetothemcoo/adapter262/client/mixin"));
        for (Path dir : mixinDirs) {
            assertTrue(Files.isDirectory(dir), "Expected mixin directory: " + dir);
            try (Stream<Path> files = Files.list(dir)) {
                for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                    List<String> lines = Files.readAllLines(file);
                    boolean shadowPending = false;
                    for (int i = 0; i < lines.size(); i++) {
                        String trimmed = lines.get(i).trim();
                        if (trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")) {
                            continue;
                        }
                        if (trimmed.startsWith("@Shadow")) {
                            shadowPending = true;
                            continue;
                        }
                        if (trimmed.startsWith("@")) {
                            continue;
                        }
                        if (!shadowPending && staticMethod.matcher(lines.get(i)).find()) {
                            assertFalse(true,
                                    "Sponge Mixin rejects non-private static methods in @Mixin classes: "
                                            + file.getFileName() + ":" + (i + 1) + " -> " + trimmed);
                        }
                        shadowPending = false;
                    }
                }
            }
        }
    }

    private static final class DelegatingState implements PassengerLivingEntityRenderState {
        private final PassengerLivingEntityRenderState.Store store = new PassengerLivingEntityRenderState.Store();

        @Override
        public void flyme$setVehicleAttitude(float yaw, float pitch, float roll, float heave) {
            store.set(yaw, pitch, roll, heave);
        }

        @Override
        public void flyme$clearVehicleAttitude() {
            store.clear();
        }

        @Override
        public boolean flyme$hasVehicleAttitude() {
            return store.active();
        }

        @Override
        public float flyme$vehicleYaw() {
            return store.yaw();
        }

        @Override
        public float flyme$vehiclePitch() {
            return store.pitch();
        }

        @Override
        public float flyme$vehicleRoll() {
            return store.roll();
        }

        @Override
        public float flyme$vehicleHeave() {
            return store.heave();
        }
    }
}
