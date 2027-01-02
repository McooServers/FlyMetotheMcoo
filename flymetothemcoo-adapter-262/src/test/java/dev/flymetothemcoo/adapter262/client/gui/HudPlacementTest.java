package dev.flymetothemcoo.adapter262.client.gui;

import static dev.flymetothemcoo.adapter262.client.hud.VehicleHudState.Corner.*;
import static org.junit.jupiter.api.Assertions.*;

import dev.flymetothemcoo.adapter262.client.config.ClientSettings.HudOffset;
import dev.flymetothemcoo.adapter262.client.hud.VehicleHudState.Corner;
import dev.hiore.components.layout.HudSnapshot;
import dev.hiore.components.layout.HudSnapshot.Area;
import dev.hiore.components.layout.HudSnapshot.Source;
import dev.hiore.core.geom.Rect2f;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class HudPlacementTest {
    private final HudPlacement layout = new HudPlacement();
    private final Rect2f alerts = new Rect2f();

    private static Area area(float x, float y, float w, float h) {
        return new Area(Source.REGISTERED, "map", 10, Area.UNTIL_RELEASED, new Rect2f(x, y, w, h).snapshot());
    }

    private static HudSnapshot frame(int width, int height, Area... obstacles) {
        return new HudSnapshot(new Rect2f(0, 0, width, height).snapshot(), true,
                List.of(obstacles), Set.of(Source.UNREGISTERED));
    }

    private void expect(HudSnapshot snapshot, Corner corner, float height, float x, float y) {
        assertTrue(layout.place(snapshot, corner, height, alerts, HudOffset.ZERO, null));
        assertEquals(x, layout.bounds().x(), .01);
        assertEquals(y, layout.bounds().y(), .01);
    }

    @Test void singleSelectedCornerUsesViewportAndKeepsReadingDirection() {
        for (float height : new float[] {56, 77, 94}) {
            HudSnapshot snapshot = frame(801, 450);
            expect(snapshot, TOP_LEFT, height, 18, 18);
            expect(snapshot, TOP_RIGHT, height, 615, 18);
            expect(snapshot, BOTTOM_LEFT, height, 18, 432 - height);
            expect(snapshot, BOTTOM_RIGHT, height, 615, 432 - height);
            assertFalse(layout.place(snapshot, OFF, height, alerts, HudOffset.ZERO, null));
        }
        expect(frame(960, 270), TOP_RIGHT, 94, 782, 10);
    }

    @Test void changingRegistrationShiftsOnlyTheAffectedCornerAndRestoresIt() {
        var map = frame(801, 450, area(685, 9, 110, 111));
        expect(map, TOP_RIGHT, 77, 615, 132);
        expect(map, TOP_LEFT, 77, 18, 18);
        expect(map, BOTTOM_RIGHT, 77, 615, 355);
        expect(frame(801, 450, area(685, 9, 110, 146)), TOP_RIGHT, 77, 615, 167);
        expect(frame(801, 450), TOP_RIGHT, 77, 615, 18);
    }

    @Test void chainedIntersectionsAreIndependentOfSnapshotOrder() {
        Area map = area(685, 9, 110, 111);
        Area effect = area(653, 155, 70, 36);
        expect(frame(801, 450, effect, map), TOP_RIGHT, 77, 615, 203);
        expect(frame(801, 450, map, effect), TOP_RIGHT, 77, 615, 203);
    }

    @Test void chatAndNarrowHotbarMoveUpWithoutChangingSide() {
        expect(frame(801, 450, area(0, 363, 498, 27)), BOTTOM_LEFT, 77, 18, 274);
        var narrow = frame(427, 240, area(121, 217, 183, 23));
        expect(narrow, BOTTOM_RIGHT, 56, 282.6f, 165.2f);
        expect(narrow, BOTTOM_LEFT, 56, 10, 165.2f);
    }

    @Test void alertsReserveSpaceOnlyWhenTheyWouldOverlapThePanel() {
        alerts.set(320, 12, 160, 60);
        expect(frame(801, 450), TOP_RIGHT, 77, 615, 18);
        alerts.set(133, 12, 160, 60);
        expect(frame(427, 240), TOP_RIGHT, 77, 282.6f, 79);
    }

    @Test void offsetIsAppliedFromEachEdgeBeforeAvoidanceAndClampsToTheViewport() {
        assertTrue(layout.place(frame(801, 450), TOP_RIGHT, 77, alerts, new HudOffset(15, 110), null));
        assertEquals(600, layout.bounds().x());
        assertEquals(128, layout.bounds().y());
        assertTrue(layout.place(frame(427, 240), BOTTOM_LEFT, 94, alerts, new HudOffset(512, 512), null));
        assertTrue(layout.bounds().right() <= 427);
        assertTrue(layout.bounds().bottom() <= 240);
    }

    @Test void hiddenAndExhaustedViewportsNeverDrawOutsideTheWindow() {
        assertFalse(layout.place(frame(427, 240, area(0, 0, 427, 240)), TOP_LEFT, 77, alerts, HudOffset.ZERO, null));
        assertFalse(layout.place(frame(15, 10), TOP_LEFT, 77, alerts, HudOffset.ZERO, null));
        var hidden = new HudSnapshot(frame(800, 450).viewport(), false, List.of(), Set.of());
        assertFalse(layout.place(hidden, BOTTOM_LEFT, 56, alerts, HudOffset.ZERO, null));
    }

    @Test void instrumentFormattingKeepsTenthsAndNormalizesSignedZero() {
        assertEquals(1080, DrivingInstruments.speedTenths(30, true));
        assertEquals(426, DrivingInstruments.speedTenths(42.6f, false));
        assertEquals(0, DrivingInstruments.speedTenths(Float.NaN, true));
        assertEquals("-0.1", DrivingInstruments.decimal(-1, true));
        assertEquals("0.0", DrivingInstruments.decimal(0, true));
        assertEquals("+2.4", DrivingInstruments.decimal(24, true));
    }
}
