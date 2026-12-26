package dev.flymetothemcoo.adapter262.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.adapter262.client.render.ProxyModelRenderer.ProxyRenderState;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyFlightParamsPayload;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry.ClientProxyState;
import dev.flymetothemcoo.api.AeroStatus;
import dev.flymetothemcoo.core.ia.TrailEmitterConfig;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WingWakeTest {
    private static final TrailEmitterConfig RIGHT = new TrailEmitterConfig(6, 0, 0, 4, 1, 24, 0.04f);
    private static final TrailEmitterConfig LEFT = new TrailEmitterConfig(-6, 0, 0, 4, 1, 24, 0.04f);

    @Test
    void spaceshipCenterlineWakeStartsAtTailAndCurlsDownstream() {
        var emitter = new TrailEmitterConfig(0, 1.125f, -1.95f, 6, 1, 24, .025f);
        var wake = new WingWake(List.of(emitter), true);
        var state = flying(30);
        wake.tick(state);
        var ribbon = wake.ribbons[0];
        var sample = ribbon.newest();
        assertEquals(state.posX, sample.x, 1e-5);
        assertEquals(state.posY + 1.125, sample.y, 1e-5);
        assertEquals(state.posZ - 1.95, sample.z, 1e-5);
        var point = new WingWakeRenderer.Point();
        var origin = new ProxyRenderState<>();
        point.prepare(sample, ribbon, 0, 0, 0, origin, 1, 1);
        assertEquals(0, point.curlAlpha);
        point.prepare(sample, ribbon, 12, 0, 18, origin, 1, 1);
        assertTrue(point.curlAlpha > 0);
        assertTrue(point.curlX != point.x || point.curlY != point.y);
    }

    @Test
    void boundedHistoryLeavesALongerTrailAtHigherSpeed() {
        WingWake slow = recordStraightFlight(8);
        WingWake fast = recordStraightFlight(40);
        assertEquals(26, slow.ribbons[0].count);
        assertEquals(26, fast.ribbons[0].count);
        assertEquals(9.6, pathOverLifetime(slow.ribbons[0]), 1e-4);
        assertEquals(48.0, pathOverLifetime(fast.ribbons[0]), 1e-4);
    }

    @Test
    void landingFadesHistoryAndResumeOrTeleportCannotDrawABridge() {
        ClientProxyState state = flying(40);
        WingWake wake = new WingWake(List.of(RIGHT));
        wake.tick(state);
        state.posZ += 2.0;
        wake.tick(state);
        state.onGround = true;
        wake.tick(state);
        var ribbon = wake.ribbons[0];
        assertFalse(ribbon.emitting);
        assertTrue(wake.hasTrail());
        int beforeLanding = ribbon.newest().run;
        state.onGround = false;
        wake.tick(state);
        assertTrue(ribbon.newest().run > beforeLanding);
        assertEquals(beforeLanding, ribbon.previous(1).run);

        state.posZ += 100;
        wake.tick(state);
        assertEquals(1, ribbon.count);
        assertTrue(wake.hasTrail());
        wake.tick(state);
        state.onGround = true;
        for (int i = 0; i <= RIGHT.lifetime() + 1; i++) {
            wake.tick(state);
        }
        assertFalse(wake.hasTrail());
    }

    @Test
    void sparseEmitterDoesNotJoinSamplesThatOutliveTheirInterval() {
        var wake = new WingWake(List.of(new TrailEmitterConfig(6, 0, 0, 4, 6, 3, 0.04f)));
        var state = flying(8);
        for (int i = 0; i < 7; i++) {
            state.posZ += state.vz;
            wake.tick(state);
        }
        var ribbon = wake.ribbons[0];
        assertEquals(2, ribbon.count);
        assertEquals(6, ribbon.newest().tick - ribbon.previous(1).tick);
        assertTrue(ribbon.newest().run > ribbon.previous(1).run);
    }

    @Test
    void banksEmitterInWorldSpaceWithoutRoundingLargeWorldCoordinates() {
        ClientProxyState state = flying(20);
        state.posX = 29_000_000.2;
        state.posY = 110.125;
        state.roll = 90f;
        WingWake wake = new WingWake(List.of(RIGHT, LEFT));
        wake.tick(state);
        assertEquals(state.posX, wake.ribbons[0].newest().x, 1e-5);
        assertEquals(state.posY + 6, wake.ribbons[0].newest().y, 1e-5);
        assertEquals(state.posY - 6, wake.ribbons[1].newest().y, 1e-5);
    }

    @Test
    void nearTipAndSlowWakeRemainStraightWhileFastDownstreamWakeRollsInOppositeDirections() {
        WingWake slow = recordStraightFlight(8);
        WingWake fast = recordStraightFlight(40);
        var origin = new ProxyRenderState<>();
        var right = new WingWakeRenderer.Point();
        var left = new WingWakeRenderer.Point();
        right.prepare(slow.ribbons[0].newest(), slow.ribbons[0], 12, 0, 5, origin, 1, 1);
        assertEquals(0, right.curlAlpha);
        assertEquals(0.0f, right.y);
        right.prepare(fast.ribbons[0].newest(), fast.ribbons[0], 2, 0, 4, origin, 1, 1);
        assertEquals(0, right.curlAlpha);

        right.prepare(fast.ribbons[0].newest(), fast.ribbons[0], 12, 0, 24, origin, 1, 1);
        left.prepare(fast.ribbons[1].newest(), fast.ribbons[1], 12, 0, 24, origin, 1, 1);
        assertTrue(right.curlAlpha > 0);
        assertEquals(right.curlY - right.y, -(left.curlY - left.y), 1e-6);
        assertTrue(right.y < 0 && left.y < 0);

        right.prepare(fast.ribbons[0].newest(), fast.ribbons[0], 12, 0, 24, origin, 0, 1);
        assertEquals(0, right.curlAlpha);
        assertTrue(right.alpha > 0);
        right.prepare(fast.ribbons[0].newest(), fast.ribbons[0], 12, 0, 72, origin, 1, 1);
        assertEquals(0, right.alpha);
        assertEquals(0, right.curlAlpha);
    }

    @Test
    void condensationStartsBrightAndExpandsWithDownstreamDispersion() {
        WingWake slow = recordStraightFlight(8);
        WingWake fast = recordStraightFlight(40);
        var origin = new ProxyRenderState<>();
        var point = new WingWakeRenderer.Point();
        var fastRibbon = fast.ribbons[0];
        point.prepare(fastRibbon.newest(), fastRibbon, 0, 12, 0, origin, 1, 1);
        float tipWidth = point.width;
        assertTrue(point.alpha >= 220);
        assertEquals(0, point.curlAlpha);

        var slowRibbon = slow.ribbons[0];
        point.prepare(slowRibbon.newest(), slowRibbon, 12, 12, 5, origin, 1, 1);
        float slowWidth = point.width;
        float slowTextureV = point.textureV;
        assertTrue(slowWidth > tipWidth);

        point.prepare(fastRibbon.newest(), fastRibbon, 12, 12, 24, origin, 1, 1);
        assertTrue(point.width > slowWidth * 1.7f);
        assertTrue(point.textureV > slowTextureV);
        double wispOffset = Math.hypot(point.curlX - point.x, point.curlY - point.y);
        assertTrue(wispOffset < point.width * (1.0 + point.curlWidthScale));
    }

    @Test
    void highLoadAndStallBoostOnlySamplesEmittedUnderAeroLoad() {
        AeroStatus calmStatus = new AeroStatus(30f, 2f, 0f, 0f, 0f, 0f, 1.0f, 0.05f, false, true);
        AeroStatus loadedStatus = new AeroStatus(30f, 8f, 0f, 0f, 0f, 0f, 4.5f, 0.6f, false, true);
        assertEquals(0f, WingWake.aeroIntensity(calmStatus), 1e-4f);
        assertTrue(WingWake.aeroIntensity(loadedStatus) > 0.5f);
        assertEquals(0f, WingWake.aeroIntensity(null), 0f);
        assertEquals(0f, WingWake.aeroIntensity(new AeroStatus(30f, 8f, 0f, 0f, 0f, 0f, 4.5f,
                0.6f, false, false)), 0f, "grounded snapshots must not boost the wake");

        WingWake calm = recordStraightFlight(30, calmStatus);
        WingWake loaded = recordStraightFlight(30, loadedStatus);
        var origin = new ProxyRenderState<>();
        var calmPoint = new WingWakeRenderer.Point();
        var loadedPoint = new WingWakeRenderer.Point();
        calmPoint.prepare(calm.ribbons[0].newest(), calm.ribbons[0], 2, 2, 4, origin, 1, 1);
        loadedPoint.prepare(loaded.ribbons[0].newest(), loaded.ribbons[0], 2, 2, 4, origin, 1, 1);
        assertTrue(loadedPoint.width > calmPoint.width * 1.2f);
        assertTrue(loadedPoint.alpha >= calmPoint.alpha);
        assertTrue(loaded.ribbons[0].newest().strength > 0.5f);
        assertEquals(0f, calm.ribbons[0].newest().strength, 1e-6f);
    }

    private static WingWake recordStraightFlight(float speed) {
        ClientProxyState state = flying(speed);
        WingWake wake = new WingWake(List.of(RIGHT, LEFT));
        for (int i = 0; i < 100; i++) {
            state.posZ += state.vz;
            wake.tick(state);
        }
        return wake;
    }

    private static WingWake recordStraightFlight(float speed, AeroStatus aero) {
        ClientProxyState state = flying(speed, aero);
        WingWake wake = new WingWake(List.of(RIGHT, LEFT));
        for (int i = 0; i < 100; i++) {
            state.posZ += state.vz;
            wake.tick(state);
        }
        return wake;
    }

    private static ClientProxyState flying(float speed) {
        var state = new ClientProxyState();
        state.controlId = UUID.randomUUID();
        state.hasTelemetry = true;
        state.onGround = false;
        state.vz = speed / 20f;
        return state;
    }

    private static ClientProxyState flying(float speed, AeroStatus aero) {
        ClientProxyState state = flying(speed);
        state.aero = aero;
        state.flightParams = new ProxyFlightParamsPayload(1, "AIRPLANE",
                1f, 1f, 1f, 1f, 1f, 1f, 1f);
        return state;
    }

    private static double pathOverLifetime(WingWake.Ribbon ribbon) {
        return ribbon.newest().z - ribbon.previous(RIGHT.lifetime()).z;
    }
}
