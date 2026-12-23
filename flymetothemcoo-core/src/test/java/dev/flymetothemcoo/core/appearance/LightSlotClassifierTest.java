package dev.flymetothemcoo.core.appearance;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.render.LightDefinition;
import java.util.List;
import org.junit.jupiter.api.Test;

class LightSlotClassifierTest {
    @Test
    void nullAndExplicitOverrides() {
        assertEquals(LightCustomSlot.NONE, LightSlotClassifier.classify(null, VehicleType.AIR));

        LightDefinition locked = light("headlight", List.of(animation("headlights")),
                List.of(beamComponent()), LightCustomSlot.NONE);
        assertEquals(LightCustomSlot.NONE,
                LightSlotClassifier.classify(locked, VehicleType.GROUND),
                "explicit none must lock even an otherwise eligible headlight");

        LightDefinition overridden = light("brake_lamp", List.of(animation("brake_lights")),
                List.of(), LightCustomSlot.PRIMARY);
        assertEquals(LightCustomSlot.PRIMARY,
                LightSlotClassifier.classify(overridden, VehicleType.GROUND),
                "explicit override wins over the safety blacklist");
    }

    @Test
    void groundMustangHeadlightsTailsAndSafetyLights() {
        LightDefinition headlight = light("mustang2", List.of(animation("headlights")),
                List.of(beamComponent()), null);
        assertEquals(LightCustomSlot.PRIMARY,
                LightSlotClassifier.classify(headlight, VehicleType.GROUND));

        LightDefinition tail = light("mustang2", List.of(animation("headlights")),
                List.of(new LightDefinition.BlendableComponent(new float[] {0, 0, 0},
                        new float[] {0, 0, -1}, 0.2f, 0.2f)), null);
        assertEquals(LightCustomSlot.ACCENT,
                LightSlotClassifier.classify(tail, VehicleType.GROUND),
                "headlight-driven lamp without a beam is a tail/marker light");

        LightDefinition headlightObject = light("headlight_left",
                List.of(animation("headlights")), List.of(), null);
        assertEquals(LightCustomSlot.PRIMARY,
                LightSlotClassifier.classify(headlightObject, VehicleType.GROUND),
                "object name alone may identify a headlight");

        assertEquals(LightCustomSlot.NONE, LightSlotClassifier.classify(
                light("tail", List.of(animation("brake_lights")), List.of(beamComponent()), null),
                VehicleType.GROUND));
        assertEquals(LightCustomSlot.NONE, LightSlotClassifier.classify(
                light("turn", List.of(animation("turn_left_light")), List.of(beamComponent()), null),
                VehicleType.GROUND));
        assertEquals(LightCustomSlot.NONE, LightSlotClassifier.classify(
                light("reverse", List.of(animation("!reverse_lights")), List.of(), null),
                VehicleType.GROUND));
        assertEquals(LightCustomSlot.NONE, LightSlotClassifier.classify(
                light("hazard", List.of(animation("hazard_lights")), List.of(), null),
                VehicleType.GROUND));
    }

    @Test
    void airConcordLightsClassified() {
        assertEquals(LightCustomSlot.PRIMARY, LightSlotClassifier.classify(
                light("wing", List.of(animation("landing_light")), List.of(beamComponent()), null),
                VehicleType.AIR));
        assertEquals(LightCustomSlot.PRIMARY, LightSlotClassifier.classify(
                light("tail_ring", List.of(animation("flight_speed")), List.of(), null),
                VehicleType.AIR));
        assertEquals(LightCustomSlot.ACCENT, LightSlotClassifier.classify(
                light("fin", List.of(animation("strobe_light")), List.of(), null),
                VehicleType.AIR));
        assertEquals(LightCustomSlot.ACCENT, LightSlotClassifier.classify(
                light("beacon", List.of(animation("beacon_light")), List.of(), null),
                VehicleType.AIR));
    }

    @Test
    void cockpitAndEngineGlowAreLockedToFactory() {
        assertEquals(LightCustomSlot.NONE, LightSlotClassifier.classify(
                light("dash_panel", List.of(animation("headlights")), List.of(beamComponent()), null),
                VehicleType.AIR));
        assertEquals(LightCustomSlot.NONE, LightSlotClassifier.classify(
                light("&cockpit_lamp", List.of(animation("headlights")), List.of(beamComponent()), null),
                VehicleType.AIR));
        assertEquals(LightCustomSlot.NONE, LightSlotClassifier.classify(
                light("radio_backlight", List.of(animation("flight_speed")), List.of(), null),
                VehicleType.AIR));
        assertEquals(LightCustomSlot.NONE, LightSlotClassifier.classify(
                light("olympus_engine", List.of(), List.of(), true),
                VehicleType.AIR), "independent lamps without animations are engine heat glow");
        assertEquals(LightCustomSlot.NONE, LightSlotClassifier.classify(
                light("gauge", List.of(animation("fuel"), animation("electric_power")),
                        List.of(), null), VehicleType.AIR));
        assertEquals(LightCustomSlot.NONE, LightSlotClassifier.classify(
                light("gauge", List.of(animation("engine_running_left")), List.of(), null),
                VehicleType.AIR));
        assertEquals(LightCustomSlot.NONE, LightSlotClassifier.classify(
                light("light_nav", List.of(animation("navigation_light")), List.of(), null),
                VehicleType.AIR));
    }

    private static LightDefinition light(String objectName,
                                         List<LightDefinition.BrightnessAnimation> animations,
                                         List<LightDefinition.BlendableComponent> components,
                                         LightCustomSlot slot) {
        return new LightDefinition(objectName, true, 0xFFFFFF, null, animations, components, slot);
    }

    private static LightDefinition light(String objectName,
                                         List<LightDefinition.BrightnessAnimation> animations,
                                         List<LightDefinition.BlendableComponent> components,
                                         boolean independent) {
        // LightDefinition has no public independent constructor; rebuild through JSON so the
        // independent flag is exercised exactly like a pack-authored light.
        String json = "{\"objectName\":\"" + objectName + "\",\"independent\":true,"
                + "\"brightnessAnimations\":[],\"blendableComponents\":[]}";
        return LightDefinition.parse(json).lights().get(0);
    }

    private static LightDefinition.BrightnessAnimation animation(String variable) {
        return new LightDefinition.BrightnessAnimation(variable, false, "visibility", 0f, 1f,
                new float[] {0f, 1f, 0f}, 0f);
    }

    private static LightDefinition.BlendableComponent beamComponent() {
        return new LightDefinition.BlendableComponent(new float[] {0f, 0f, 0f},
                new float[] {0f, 0f, 1f}, 0.2f, 0.2f, 0.3f, 8f);
    }
}
