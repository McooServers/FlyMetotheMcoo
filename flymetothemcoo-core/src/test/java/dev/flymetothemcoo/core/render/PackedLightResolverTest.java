package dev.flymetothemcoo.core.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Buried-vehicle light merge policy: pass-through, cave darkness, recovery and floor. */
class PackedLightResolverTest {

    @Test
    void clearLineOfSightPassesVanillaLightThroughEvenWhenItIsZero() {
        int bright = PackedLightResolver.pack(12, 15);
        assertEquals(bright, PackedLightResolver.resolve(bright, false, 0, 0, false),
                "a normally lit probe must be returned bit-for-bit");
        assertEquals(0, PackedLightResolver.resolve(0, false, 15, 15, false),
                "an air-filled pitch-black cave must stay dark, not use the sampled envelope");
    }

    @Test
    void halfBuriedVehicleRecoversSkyAndTorchLight() {
        assertEquals(PackedLightResolver.pack(0, 15),
                PackedLightResolver.resolve(0, true, 0, 15, false),
                "a sand-covered probe with an exposed sky-lit roof must recover daylight");
        assertEquals(PackedLightResolver.pack(14, 0),
                PackedLightResolver.resolve(0, true, 14, 0, false),
                "a sand-covered probe next to a torch must recover block light");
    }

    @Test
    void fullyBuriedVehicleFallsBackToReadableFloor() {
        int floor = PackedLightResolver.floorPackedLight();
        assertEquals(PackedLightResolver.pack(5, 0), floor);
        assertEquals(floor, PackedLightResolver.resolve(0, true, 0, 0, true),
                "fully enclosed solid blocks must not render a pure black silhouette");
    }

    @Test
    void occludedWithoutEnclosureAndWithoutSamplesKeepsVanilla() {
        assertEquals(0, PackedLightResolver.resolve(0, true, 0, 0, false),
                "an occluded probe without light and without full enclosure is not a burial case");
        assertEquals(PackedLightResolver.pack(3, 9),
                PackedLightResolver.resolve(PackedLightResolver.pack(3, 9), true, 0, 0, false));
    }

    @Test
    void packedComponentsRoundTripAndClamp() {
        int packed = PackedLightResolver.pack(15, 15);
        assertEquals(15, PackedLightResolver.block(packed));
        assertEquals(15, PackedLightResolver.sky(packed));
        assertEquals(PackedLightResolver.pack(15, 15),
                PackedLightResolver.resolve(0, true, 99, 99, false));
    }
}
