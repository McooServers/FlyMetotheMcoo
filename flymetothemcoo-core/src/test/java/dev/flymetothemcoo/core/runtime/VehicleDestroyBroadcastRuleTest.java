package dev.flymetothemcoo.core.runtime;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Pure contract for the once-per-damage-cycle vehicle destruction broadcast edge. */
class VehicleDestroyBroadcastRuleTest {
    private static final float MAX_HEALTH = 100f;

    @Test
    void firesWhenDurabilityCrossesStrictlyAboveOnePercentToAtOrBelow() {
        VehicleDestroyBroadcastRule rule = new VehicleDestroyBroadcastRule(MAX_HEALTH, MAX_HEALTH);

        assertFalse(rule.update(true, true, 1.01f, MAX_HEALTH),
                "1.01% is still above the destroyed threshold");
        assertTrue(rule.update(true, true, 1f, MAX_HEALTH),
                "exactly 1% counts as destroyed and must fire once");
        assertFalse(rule.update(true, true, 0.5f, MAX_HEALTH),
                "the same damage cycle must never announce twice");
        assertFalse(rule.update(true, true, 0f, MAX_HEALTH));
    }

    @Test
    void waterInstantlyZeroingTheHullFires() {
        VehicleDestroyBroadcastRule rule = new VehicleDestroyBroadcastRule(MAX_HEALTH, MAX_HEALTH);

        assertTrue(rule.update(true, true, 0f, MAX_HEALTH),
                "a ground vehicle flooding to 0% is a destroyed crossing");
        assertFalse(rule.update(true, true, 0f, MAX_HEALTH));
    }

    @Test
    void anAlreadyDestroyedSummonNeverAnnounces() {
        VehicleDestroyBroadcastRule rule = new VehicleDestroyBroadcastRule(0.5f, MAX_HEALTH);

        assertFalse(rule.update(true, true, 0f, MAX_HEALTH),
                "a wreck summoned at or below 1% is not a new player-caused destruction");
        assertFalse(rule.update(true, true, 0.5f, MAX_HEALTH));
    }

    @Test
    void anUnpilotedCrashIsConsumedAndNeverAnnouncedLater() {
        VehicleDestroyBroadcastRule rule = new VehicleDestroyBroadcastRule(MAX_HEALTH, MAX_HEALTH);

        assertFalse(rule.update(true, false, 0f, MAX_HEALTH),
                "without a driver there is nobody to credit the destruction to");
        assertFalse(rule.update(true, true, 0f, MAX_HEALTH),
                "mounting the wreck afterwards must not fire a delayed broadcast");
    }

    @Test
    void collisionEdgeFiresWithoutADriverAndOnlyOnce() {
        VehicleDestroyBroadcastRule rule = new VehicleDestroyBroadcastRule(MAX_HEALTH, MAX_HEALTH);

        assertFalse(rule.update(true, false, MAX_HEALTH, MAX_HEALTH),
                "a parked healthy vehicle has no destruction edge yet");
        assertTrue(rule.updateOnCollision(1f, MAX_HEALTH),
                "a parked vehicle rammed to <=1% must announce this tick");
        assertFalse(rule.updateOnCollision(0.5f, MAX_HEALTH),
                "additional collision damage in the same cycle must not spam the server");
        assertFalse(rule.update(true, false, 0f, MAX_HEALTH),
                "the next regular tick must not replay the collision edge");
    }

    @Test
    void anAlreadyDestroyedCollisionWreckNeverAnnounces() {
        VehicleDestroyBroadcastRule rule = new VehicleDestroyBroadcastRule(0.5f, MAX_HEALTH);

        assertFalse(rule.updateOnCollision(0.5f, MAX_HEALTH),
                "a wreck summoned at or below 1% is not a new destruction");
        assertFalse(rule.updateOnCollision(0f, MAX_HEALTH));
    }

    @Test
    void repairingAboveTheThresholdRearmsTheCollisionEdge() {
        VehicleDestroyBroadcastRule rule = new VehicleDestroyBroadcastRule(MAX_HEALTH, MAX_HEALTH);

        assertTrue(rule.updateOnCollision(1f, MAX_HEALTH));
        assertFalse(rule.updateOnCollision(1f, MAX_HEALTH));
        assertFalse(rule.update(true, false, 50f, MAX_HEALTH));
        assertTrue(rule.updateOnCollision(1f, MAX_HEALTH),
                "the next real collision after a repair must announce again");
    }

    @Test
    void disabledConfigurationConsumesTheEdgeWithoutAnnouncing() {
        VehicleDestroyBroadcastRule rule = new VehicleDestroyBroadcastRule(MAX_HEALTH, MAX_HEALTH);

        assertFalse(rule.update(false, true, 0f, MAX_HEALTH));
        assertFalse(rule.update(true, true, 0f, MAX_HEALTH),
                "re-enabling the option must not replay an old destruction");
    }

    @Test
    void repairingAboveTheThresholdRearmsTheRule() {
        VehicleDestroyBroadcastRule rule = new VehicleDestroyBroadcastRule(MAX_HEALTH, MAX_HEALTH);

        assertTrue(rule.update(true, true, 0f, MAX_HEALTH));
        assertFalse(rule.update(true, true, 50f, MAX_HEALTH), "a healthy hull is not destroyed");
        assertTrue(rule.armed());
        assertTrue(rule.update(true, true, 1f, MAX_HEALTH),
                "the next real crash must announce again");
    }

    @Test
    void invalidCapacitiesAndNonFiniteValuesNeverSpamTheServer() {
        VehicleDestroyBroadcastRule rule = new VehicleDestroyBroadcastRule(MAX_HEALTH, MAX_HEALTH);

        assertFalse(rule.update(true, true, 0f, 0f));
        assertFalse(rule.update(true, true, 0f, -10f));
        assertFalse(rule.update(true, true, Float.NaN, MAX_HEALTH));
        assertFalse(rule.update(true, true, 0f, Float.POSITIVE_INFINITY));
        assertTrue(rule.armed(), "invalid readings must not consume a future valid crossing");
    }

    @Test
    void ratioBoundaryIsInclusiveAtOnePercent() {
        assertFalse(VehicleDestroyBroadcastRule.isAtOrBelowThreshold(1.01f, MAX_HEALTH));
        assertTrue(VehicleDestroyBroadcastRule.isAtOrBelowThreshold(1f, MAX_HEALTH));
        assertTrue(VehicleDestroyBroadcastRule.isAtOrBelowThreshold(0f, MAX_HEALTH));
        assertFalse(VehicleDestroyBroadcastRule.isAtOrBelowThreshold(0f, 0f));
    }
}