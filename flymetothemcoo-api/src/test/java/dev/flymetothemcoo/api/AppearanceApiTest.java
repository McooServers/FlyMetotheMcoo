package dev.flymetothemcoo.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.api.internal.ClientQueryBackend;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Pure-Java contract tests for the API 1.10 appearance, renderer and lifecycle surface. */
class AppearanceApiTest {
    private final List<AutoCloseable> handles = new ArrayList<>();

    @BeforeEach
    @AfterEach
    void resetFacade() {
        for (AutoCloseable handle : handles) {
            try {
                handle.close();
            } catch (Exception ignored) {
                // Test cleanup only.
            }
        }
        handles.clear();
        FlyMeApi.clearAppearanceAddons();
        FlyMeApi.clearVehicleDestroyedListeners();
        FlyMeApi.bindClientQueryBackend(null);
    }

    @Test
    void vehicleAppearanceNormalizesClampsAndSanitizesByType() {
        VehicleAppearance raw = new VehicleAppearance(-5, 0x1FFFFFF, true, null, -1,
                0x1FFFFFF, Float.NaN, true, -2);
        assertEquals(VehicleAppearance.STOCK_COLOR, raw.primaryLightRgb());
        assertEquals(0xFFFFFF, raw.accentLightRgb());
        assertFalse(raw.ambientEnabled(), "OFF mode must force ambient disabled");
        assertEquals(AmbientLightMode.OFF, raw.ambientMode());
        assertEquals(0, raw.ambientPrimaryRgb());
        assertEquals(0xFFFFFF, raw.ambientSecondaryRgb());
        assertEquals(VehicleAppearance.DEFAULT_CYCLE_SECONDS, raw.ambientCycleSeconds());
        assertTrue(raw.smokeEnabled());
        assertEquals(0, raw.smokeRgb());

        VehicleAppearance fast = raw.withAmbient(true, AmbientLightMode.STATIC, 0x112233,
                0x445566, 0.25f);
        assertEquals(VehicleAppearance.MIN_CYCLE_SECONDS, fast.ambientCycleSeconds());
        assertEquals(VehicleAppearance.MAX_CYCLE_SECONDS,
                fast.withAmbient(true, AmbientLightMode.STATIC, 0x112233, 0x445566, 99f)
                        .ambientCycleSeconds());
        assertEquals(VehicleAppearance.DEFAULT_CYCLE_SECONDS,
                fast.withAmbient(true, AmbientLightMode.STATIC, 0x112233, 0x445566,
                        Float.POSITIVE_INFINITY).ambientCycleSeconds());

        assertFalse(raw.sanitize(false).smokeEnabled(), "GROUND must strip smoke");
        assertFalse(raw.sanitize(false).ambientEnabled(), "OFF mode stays disabled");
        assertTrue(fast.sanitize(false).ambientEnabled());
        assertFalse(fast.sanitize(true).ambientEnabled(), "AIR must strip ambient");
        assertEquals(AmbientLightMode.OFF, fast.sanitize(true).ambientMode());
        VehicleAppearance validGround = fast.withSmoke(false, 0xFFFFFF);
        assertSame(validGround, validGround.sanitize(false));

        assertTrue(VehicleAppearance.DEFAULT.isDefault());
        assertFalse(VehicleAppearance.DEFAULT.withPrimaryLightRgb(0x010203).isDefault());
        assertTrue(VehicleAppearance.DEFAULT.withPrimaryLightRgb(0x010203)
                .hasCustomPrimaryLight());
        assertFalse(VehicleAppearance.DEFAULT.hasCustomAccentLight());
        assertEquals(0x010203, VehicleAppearance.DEFAULT.withAccentLightRgb(0x010203)
                .accentLightRgb());
        assertEquals(VehicleAppearance.DEFAULT, new VehicleAppearance(-1, -1, false,
                AmbientLightMode.OFF, 0x38BDF8, 0xA855F7, 4f, false, 0xFFFFFF));
        assertNotEquals(VehicleAppearance.DEFAULT, raw);
        assertTrue(raw.toString().contains("VehicleAppearance"));
    }

    @Test
    void synchronizedColorMathMatchesThePlatformContract() {
        VehicleAppearance staticLight = new VehicleAppearance(-1, -1, true,
                AmbientLightMode.STATIC, 0x123456, 0x654321, 4f, false, 0xFFFFFF);
        assertEquals(0x123456, staticLight.resolveAmbientRgb(123.4));
        assertEquals(1f, staticLight.resolveAmbientAlpha(123.4));

        VehicleAppearance breathing = new VehicleAppearance(-1, -1, true,
                AmbientLightMode.BREATHING, 0x112233, 0x445566, 4f, false, 0xFFFFFF);
        assertEquals(0.35f, breathing.resolveAmbientAlpha(0.0), 1.0E-6f);
        assertEquals(1.0f, breathing.resolveAmbientAlpha(2.0), 1.0E-6f);
        assertEquals(0x112233, breathing.resolveAmbientRgb(2.0));

        VehicleAppearance rainbow = new VehicleAppearance(-1, -1, true,
                AmbientLightMode.RAINBOW, 0, 0, 4f, false, 0xFFFFFF);
        assertEquals(0xFF2626, rainbow.resolveAmbientRgb(0.0));
        assertEquals(0xFF2626, rainbow.resolveAmbientRgb(Double.NaN));

        VehicleAppearance dual = new VehicleAppearance(-1, -1, true,
                AmbientLightMode.DUAL_ALTERNATE, 0x000000, 0xFFFFFF, 4f, false, 0xFFFFFF);
        assertEquals(0x000000, dual.resolveAmbientRgb(0.0));
        assertEquals(0xFFFFFF, dual.resolveAmbientRgb(2.0));
        assertEquals(0x808080, dual.resolveAmbientRgb(1.0));

        VehicleAppearance off = new VehicleAppearance(-1, -1, false, AmbientLightMode.OFF,
                0x123456, 0x654321, 4f, false, 0xFFFFFF);
        assertEquals(0, off.resolveAmbientRgb(1.0));
        assertEquals(0f, off.resolveAmbientAlpha(1.0));
    }

    @Test
    void appearanceContextSanitizesSubmissionsAndCopiesPresets() {
        AtomicReference<VehicleAppearance> submitted = new AtomicReference<>();
        AppearancePreset preset = new AppearancePreset("ice", null, null, null, null, null);
        assertEquals("ice", preset.id());
        assertEquals(VehicleAppearance.DEFAULT, preset.appearance());

        AppearanceContext context = new AppearanceContext("i", "p:car", "Car", true,
                null, List.of(preset), false, value -> {
                    submitted.set(value);
                    return true;
                });
        assertEquals("i", context.instanceId());
        assertEquals(VehicleAppearance.DEFAULT, context.currentAppearance());
        assertEquals(1, context.presets().size());
        assertThrows(UnsupportedOperationException.class,
                () -> context.presets().add(preset));

        VehicleAppearance groundDraft = VehicleAppearance.DEFAULT
                .withAmbient(true, AmbientLightMode.STATIC, 0x112233, 0x445566, 4f)
                .withSmoke(true, 0xAABBCC);
        assertTrue(context.submit(groundDraft));
        assertFalse(submitted.get().ambientEnabled(), "AIR submission must strip ambient");
        assertTrue(submitted.get().smokeEnabled(), "AIR smoke is a supported capability");
        assertEquals(0xAABBCC, submitted.get().smokeRgb());

        assertTrue(context.submit(null));
        assertTrue(submitted.get().isDefault());

        AppearanceContext detached = new AppearanceContext(null, null, null, false, null, null,
                false, null);
        assertEquals("", detached.instanceId());
        assertTrue(detached.presets().isEmpty());
        assertFalse(detached.submit(groundDraft));
    }

    @Test
    void appearanceAddonsRegisterDeduplicateAndSnapshotInOrder() {
        AppearanceAddon first = new AppearanceAddon() {
            @Override
            public boolean overridesNativeEditor(AppearanceContext context) {
                return true;
            }

            @Override
            public void openEditor(AppearanceContext context) {
            }
        };
        AppearanceAddon second = new AppearanceAddon() {
            @Override
            public boolean overridesNativeEditor(AppearanceContext context) {
                return false;
            }

            @Override
            public void openEditor(AppearanceContext context) {
            }
        };
        assertFalse(FlyMeApi.registerAppearanceAddon(null));
        assertTrue(FlyMeApi.registerAppearanceAddon(first));
        assertFalse(FlyMeApi.registerAppearanceAddon(first));
        assertTrue(FlyMeApi.registerAppearanceAddon(second));
        assertEquals(2, FlyMeApi.registeredAppearanceAddonCount());
        assertTrue(FlyMeApi.hasRegisteredAppearanceAddon());
        assertSame(first, FlyMeApi.appearanceAddonSnapshot().get(0));
        assertSame(second, FlyMeApi.appearanceAddonSnapshot().get(1));
        assertTrue(FlyMeApi.unregisterAppearanceAddon(first));
        assertFalse(FlyMeApi.unregisterAppearanceAddon(first));
        assertFalse(FlyMeApi.unregisterAppearanceAddon(null));
        assertEquals(1, FlyMeApi.registeredAppearanceAddonCount());
        FlyMeApi.clearAppearanceAddons();
        assertFalse(FlyMeApi.hasRegisteredAppearanceAddon());
    }

    @Test
    void groundTuningContextKeeps18And19ConstructorsAndCarries110Presets() {
        GroundTuningBounds bounds = new GroundTuningBounds(-0.5f, 0.5f, -1f, 1f, -1f, 1f,
                -1f, 1f, -1f, 1f);
        GroundTuningContext legacy18 = new GroundTuningContext("i", "p:car", "Car",
                GroundTuning.STOCK, bounds, "AWD", Differential.ZERO, Differential.ZERO, "",
                (tuning, differential, name) -> true);
        assertEquals(GroundAdvancedTuning.STOCK, legacy18.currentAdvancedTuning());
        assertTrue(legacy18.presets().isEmpty());
        assertFalse(legacy18.packAuthoredPresets());

        GroundTuningContext legacy19 = new GroundTuningContext("i", "p:car", "Car",
                GroundTuning.STOCK, bounds, "AWD", Differential.ZERO, Differential.ZERO, "",
                GroundAdvancedTuning.STOCK, (tuning, differential, name) -> true);
        assertTrue(legacy19.presets().isEmpty());

        GroundTuningPreset preset = new GroundTuningPreset(null, null, null, null, null, null,
                null, null);
        assertEquals("", preset.id());
        assertEquals(GroundTuning.STOCK, preset.tuning());
        assertEquals(GroundAdvancedTuning.STOCK, preset.advancedTuning());
        assertEquals(Differential.ZERO, preset.differentialOffset());

        List<GroundTuningPreset> presets = List.of(preset);
        GroundTuningContext context = new GroundTuningContext("i", "p:car", "Car",
                GroundTuning.STOCK, bounds, "AWD", Differential.ZERO, Differential.ZERO, "",
                GroundAdvancedTuning.STOCK, presets, true,
                (tuning, differential, name) -> true);
        assertEquals(1, context.presets().size());
        assertTrue(context.packAuthoredPresets());
        assertThrows(UnsupportedOperationException.class, () -> context.presets().add(preset));

        GroundTuningContext nullPresets = new GroundTuningContext("i", "p:car", "Car",
                GroundTuning.STOCK, bounds, "AWD", Differential.ZERO, Differential.ZERO, "",
                GroundAdvancedTuning.STOCK, null, false, null);
        assertTrue(nullPresets.presets().isEmpty());
        assertFalse(nullPresets.packAuthoredPresets());
    }

    @Test
    void airTuningContextKeeps19ConstructorAndCarries110Presets() {
        AirTuningBounds bounds = new AirTuningBounds(-1f, 1f, -1f, 1f, -1f, 1f, -1f, 1f,
                -1f, 1f);
        AirTuningContext legacy = new AirTuningContext("i", "p:plane", "Plane", "AIRPLANE",
                AirTuning.STOCK, bounds, "", (tuning, name) -> true);
        assertTrue(legacy.presets().isEmpty());
        assertFalse(legacy.packAuthoredPresets());

        AirTuningPreset preset = new AirTuningPreset(null, null, null, null, null, null);
        assertEquals("", preset.id());
        assertEquals(AirTuning.STOCK, preset.tuning());
        List<AirTuningPreset> presets = List.of(preset);
        AirTuningContext context = new AirTuningContext("i", "p:plane", "Plane", "AIRPLANE",
                AirTuning.STOCK, bounds, "", presets, true, (tuning, name) -> true);
        assertEquals(1, context.presets().size());
        assertTrue(context.packAuthoredPresets());
        assertThrows(UnsupportedOperationException.class, () -> context.presets().add(preset));
    }

    @Test
    void underglowRendererRegistrationIsExclusiveCloseableAndFaultIsolated() throws Exception {
        assertFalse(FlyMeApi.hasUnderglowRenderer());
        assertFalse(FlyMeApi.submitUnderglow(null));

        AtomicReference<UnderglowSnapshot> received = new AtomicReference<>();
        AutoCloseable handle = FlyMeApi.registerUnderglowRenderer(snapshot -> {
            received.set(snapshot);
            return true;
        });
        handles.add(handle);
        assertTrue(FlyMeApi.hasUnderglowRenderer());
        UnderglowSnapshot snapshot = underglowSnapshot();
        assertTrue(FlyMeApi.submitUnderglow(snapshot));
        assertSame(snapshot, received.get());
        assertThrows(IllegalStateException.class,
                () -> FlyMeApi.registerUnderglowRenderer(ignored -> true));
        handle.close();
        assertFalse(FlyMeApi.hasUnderglowRenderer());
        assertFalse(FlyMeApi.submitUnderglow(snapshot));
        handle.close();

        AutoCloseable throwing = FlyMeApi.registerUnderglowRenderer(ignored -> {
            throw new IllegalStateException("boom");
        });
        handles.add(throwing);
        assertFalse(FlyMeApi.submitUnderglow(snapshot));
        throwing.close();

        AutoCloseable linkage = FlyMeApi.registerUnderglowRenderer(ignored -> {
            throw new NoClassDefFoundError("missing");
        });
        handles.add(linkage);
        assertFalse(FlyMeApi.submitUnderglow(snapshot));
        linkage.close();
    }

    @Test
    void smokeRendererRegistrationIsExclusiveCloseableAndFaultIsolated() throws Exception {
        assertFalse(FlyMeApi.hasSmokeRenderer());
        assertFalse(FlyMeApi.submitSmoke(null));

        AtomicReference<SmokeTrailSnapshot> received = new AtomicReference<>();
        AutoCloseable handle = FlyMeApi.registerSmokeRenderer(snapshot -> {
            received.set(snapshot);
            return true;
        });
        handles.add(handle);
        SmokeTrailSnapshot snapshot = smokeSnapshot();
        assertTrue(FlyMeApi.submitSmoke(snapshot));
        assertSame(snapshot, received.get());
        assertThrows(IllegalStateException.class,
                () -> FlyMeApi.registerSmokeRenderer(ignored -> true));
        handle.close();
        assertFalse(FlyMeApi.hasSmokeRenderer());
        assertFalse(FlyMeApi.submitSmoke(snapshot));
        handle.close();

        AutoCloseable refusing = FlyMeApi.registerSmokeRenderer(ignored -> false);
        handles.add(refusing);
        assertFalse(FlyMeApi.submitSmoke(snapshot));
        refusing.close();
    }

    @Test
    void vehicleDestroyedEventNormalizesAndDispatchIsolatesBrokenListeners() {
        VehicleDestroyedEvent event = new VehicleDestroyedEvent(null, null, null, null, null,
                null, true);
        assertEquals("", event.instanceId());
        assertEquals("", event.definitionId());
        assertEquals("", event.vehicleName());
        assertEquals("", event.pilotName());
        assertEquals(null, event.ownerUuid());
        assertTrue(event.underwater());
        assertEquals(new VehicleDestroyedEvent("", "", "", null, null, "", true), event);
        assertTrue(event.toString().contains("VehicleDestroyedEvent"));

        List<String> calls = new ArrayList<>();
        VehicleDestroyedListener broken = ignored -> {
            throw new AssertionError("broken listener");
        };
        VehicleDestroyedListener recorder = ignored -> calls.add("second");
        assertTrue(FlyMeApi.registerVehicleDestroyedListener(broken));
        assertTrue(FlyMeApi.registerVehicleDestroyedListener(recorder));
        assertFalse(FlyMeApi.registerVehicleDestroyedListener(recorder));
        assertEquals(2, FlyMeApi.registeredVehicleDestroyedListenerCount());
        FlyMeApi.dispatchVehicleDestroyed(event);
        assertEquals(List.of("second"), calls, "one broken listener must not block the next");
        FlyMeApi.dispatchVehicleDestroyed(null);
        assertTrue(FlyMeApi.unregisterVehicleDestroyedListener(broken));
        assertFalse(FlyMeApi.unregisterVehicleDestroyedListener(broken));
        assertTrue(FlyMeApi.hasRegisteredVehicleDestroyedListener());
        FlyMeApi.clearVehicleDestroyedListeners();
        assertFalse(FlyMeApi.hasRegisteredVehicleDestroyedListener());
    }

    @Test
    void appearanceQueriesAndTogglesDelegateToBoundBackend() {
        VehicleAppearance appearance = VehicleAppearance.DEFAULT.withSmoke(true, 0x123456);
        FlyMeApi.bindClientQueryBackend(new StubBackend() {
            @Override
            public Optional<VehicleAppearance> currentVehicleAppearance() {
                return Optional.of(appearance);
            }

            @Override
            public Optional<VehicleAppearance> vehicleAppearance(String instanceId) {
                return "known".equals(instanceId) ? Optional.of(appearance) : Optional.empty();
            }

            @Override
            public boolean otherCustomLightsHidden() {
                return true;
            }

            @Override
            public boolean toggleCurrentAmbientLight() {
                return true;
            }

            @Override
            public boolean toggleCurrentSmokeTrail() {
                return true;
            }
        });
        assertEquals(appearance, FlyMeApi.currentVehicleAppearance().orElseThrow());
        assertEquals(appearance, FlyMeApi.vehicleAppearance("known").orElseThrow());
        assertTrue(FlyMeApi.vehicleAppearance("unknown").isEmpty());
        assertTrue(FlyMeApi.vehicleAppearance(" ").isEmpty());
        assertTrue(FlyMeApi.otherCustomLightsHidden());
        assertTrue(FlyMeApi.toggleCurrentAmbientLight());
        assertTrue(FlyMeApi.toggleCurrentSmokeTrail());

        FlyMeApi.bindClientQueryBackend(new StubBackend() {
            @Override
            public Optional<VehicleAppearance> currentVehicleAppearance() {
                throw new IllegalStateException("boom");
            }

            @Override
            public boolean otherCustomLightsHidden() {
                throw new IllegalStateException("boom");
            }

            @Override
            public boolean toggleCurrentAmbientLight() {
                throw new IllegalStateException("boom");
            }
        });
        assertTrue(FlyMeApi.currentVehicleAppearance().isEmpty());
        assertFalse(FlyMeApi.otherCustomLightsHidden());
        assertFalse(FlyMeApi.toggleCurrentAmbientLight());
        assertFalse(FlyMeApi.toggleCurrentSmokeTrail());
    }

    private static UnderglowSnapshot underglowSnapshot() {
        return new UnderglowSnapshot("i", "p:car", true, true, 0x112233, 0.8f,
                VehicleAppearance.DEFAULT, 1.5, 64.0, -2.5, 45f, 0.1f, -1f, 1f, -2f, 2f, 0f,
                -1.2f, -0.4f, 0.4f, 1.2f, -1.6f, 1.6f, 0.072f);
    }

    private static SmokeTrailSnapshot smokeSnapshot() {
        return new SmokeTrailSnapshot("i", "p:plane", false, true, 0xABCDEF, 10.0, 70.0, 5.0,
                90f, 10f, -20f, 42f, List.of(new SmokeTrailSnapshot.Emitter(0f, 0.2f, -1.4f,
                10.0, 70.2, 3.6)));
    }

    private static class StubBackend implements ClientQueryBackend {
        @Override
        public Optional<VehicleAttitude> currentVehicleAttitude() {
            return Optional.empty();
        }

        @Override
        public Optional<VehicleAttitude> vehicleAttitude(String instanceId) {
            return Optional.empty();
        }

        @Override
        public Optional<VehicleFlightParams> currentVehicleFlightParams() {
            return Optional.empty();
        }

        @Override
        public Optional<VehicleFlightParams> vehicleFlightParams(String instanceId) {
            return Optional.empty();
        }
    }
}
