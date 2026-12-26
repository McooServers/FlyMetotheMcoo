package dev.flymetothemcoo.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Pure-Java contract tests for the API 1.12 static fixed-wing envelope snapshot. */
class AeroParamsTest {
    @Test
    void keepsEveryFiniteValueAndNullIdentifiersBecomeEmpty() {
        AeroParams params = new AeroParams("instance-a", "pack:plane", 40f, 18f, 36f, 0.3f,
                0.09f, 0.6f, 6f, 16f, 0.35f, 0.8f, 0.05f, 0.8f, 0.4f, 0.7f, 1.2f, 1.1f,
                0.9f, 0.5f);
        assertEquals("instance-a", params.instanceId());
        assertEquals("pack:plane", params.definitionId());
        assertEquals(40f, params.referenceSpeed());
        assertEquals(18f, params.stallSpeed());
        assertEquals(36f, params.cornerSpeed());
        assertEquals(0.3f, params.cl0());
        assertEquals(0.09f, params.liftSlope());
        assertEquals(0.6f, params.invertedLiftRatio());
        assertEquals(6f, params.maxLiftG());
        assertEquals(16f, params.stallAoaDeg());
        assertEquals(0.35f, params.postStallLiftFloor());
        assertEquals(0.8f, params.stallNoseDrop());
        assertEquals(0.05f, params.inducedDrag());
        assertEquals(0.8f, params.sideForceGain());
        assertEquals(0.4f, params.knifeEdgeLift());
        assertEquals(0.7f, params.highSpeedAuthority());
        assertEquals(1.2f, params.rollResponse());
        assertEquals(1.1f, params.pitchResponse());
        assertEquals(0.9f, params.yawResponse());
        assertEquals(0.5f, params.angularDamping());

        AeroParams nullIds = new AeroParams(null, null, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f,
                1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f);
        assertEquals("", nullIds.instanceId());
        assertEquals("", nullIds.definitionId());
    }

    @Test
    void clampsEveryDocumentedRange() {
        AeroParams params = new AeroParams(null, null, 999f, -5f, 300f, -1f, 2f, -1f, 99f,
                100f, -1f, 9f, 2f, 9f, -1f, 9f, 9f, -1f, 9f, 9f);
        assertEquals(200f, params.referenceSpeed());
        assertEquals(0f, params.stallSpeed());
        assertEquals(200f, params.cornerSpeed());
        assertEquals(0f, params.cl0());
        assertEquals(0.5f, params.liftSlope());
        assertEquals(0f, params.invertedLiftRatio());
        assertEquals(15f, params.maxLiftG());
        assertEquals(45f, params.stallAoaDeg());
        assertEquals(0f, params.postStallLiftFloor());
        assertEquals(2f, params.stallNoseDrop());
        assertEquals(0.5f, params.inducedDrag());
        assertEquals(2f, params.sideForceGain());
        assertEquals(0f, params.knifeEdgeLift());
        assertEquals(1f, params.highSpeedAuthority());
        assertEquals(2f, params.rollResponse());
        assertEquals(0f, params.pitchResponse());
        assertEquals(2f, params.yawResponse());
        assertEquals(1.5f, params.angularDamping());
    }

    @Test
    void nonFiniteValuesBecomeZero() {
        AeroParams params = new AeroParams("a", "b",
                Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NaN,
                Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NaN,
                Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NaN,
                Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NaN,
                Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NaN,
                Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY);
        assertEquals(0f, params.referenceSpeed());
        assertEquals(0f, params.stallSpeed());
        assertEquals(0f, params.cornerSpeed());
        assertEquals(0f, params.cl0());
        assertEquals(0f, params.liftSlope());
        assertEquals(0f, params.invertedLiftRatio());
        assertEquals(0f, params.maxLiftG());
        assertEquals(0f, params.stallAoaDeg());
        assertEquals(0f, params.postStallLiftFloor());
        assertEquals(0f, params.stallNoseDrop());
        assertEquals(0f, params.inducedDrag());
        assertEquals(0f, params.sideForceGain());
        assertEquals(0f, params.knifeEdgeLift());
        assertEquals(0f, params.highSpeedAuthority());
        assertEquals(0f, params.rollResponse());
        assertEquals(0f, params.pitchResponse());
        assertEquals(0f, params.yawResponse());
        assertEquals(0f, params.angularDamping());
    }
}
