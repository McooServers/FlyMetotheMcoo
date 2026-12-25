package dev.flymetothemcoo.core.physics;

import dev.flymetothemcoo.core.ia.VehicleProperties;
import dev.flymetothemcoo.core.ia.VehicleStat;
import java.util.Locale;

/**
 * Built-in fixed-wing simcade templates (Issue #14).
 *
 * <p>The five presets keep the Ace Combat / The Crew 2 "easy to fly, heavy but stable" feel while
 * still differentiating a light biplane from a heavy bomber. Every number is a pure coefficient:
 * {@link FixedWingAeroConfig} layers per-pack overrides on top of one of these templates.</p>
 */
public enum FixedWingAeroProfile {
    /** Slow, floaty, very forgiving: classic biplane. */
    BIPLANE(0.45f, 0.095f, 0.45f, 3.5f, 21.0f, 0.60f, 0.30f, 0.060f, 0.55f, 0.20f,
            0.82f, 0.40f, 0.36f, 0.34f, 0.48f, 0.85f, 0.75f, 0.40f, 0.75f),
    /** Neutral sightseeing / transport aircraft: stable, predictable, medium everything. */
    CRUISER(0.36f, 0.085f, 0.55f, 4.0f, 17.0f, 0.50f, 0.35f, 0.035f, 0.70f, 0.15f,
            0.80f, 0.30f, 0.28f, 0.28f, 0.52f, 0.90f, 0.80f, 0.50f, 0.80f),
    /** Light aerobatic machine: near-symmetric wing, fast rates, low stability. */
    AEROBATIC(0.06f, 0.105f, 0.96f, 7.5f, 26.0f, 0.55f, 0.20f, 0.040f, 0.85f, 0.85f,
            0.90f, 0.65f, 0.58f, 0.52f, 0.72f, 0.70f, 0.60f, 0.15f, 0.45f),
    /** Fast jet: crisp authority, strong high-speed damping, best knife-edge. */
    JET(0.22f, 0.085f, 0.78f, 8.5f, 22.0f, 0.46f, 0.35f, 0.050f, 0.75f, 0.30f,
            0.78f, 0.46f, 0.38f, 0.30f, 0.46f, 0.85f, 0.75f, 0.25f, 0.70f),
    /** Heavy bomber / airliner: sluggish, extremely stable, needs planning ahead. */
    HEAVY(0.40f, 0.075f, 0.35f, 2.6f, 15.0f, 0.38f, 0.45f, 0.045f, 0.65f, 0.05f,
            0.70f, 0.16f, 0.14f, 0.14f, 0.24f, 0.92f, 0.80f, 0.55f, 0.85f);

    private final float cl0;
    private final float liftSlope;
    private final float invertedLiftRatio;
    private final float maxLiftG;
    private final float stallAoaDeg;
    private final float postStallLiftFloor;
    private final float stallNoseDrop;
    private final float inducedDrag;
    private final float sideForceGain;
    private final float knifeEdgeLift;
    private final float highSpeedAuthority;
    private final float rollResponse;
    private final float pitchResponse;
    private final float yawResponse;
    private final float angularDamping;
    private final float assistAutoTrim;
    private final float assistCoordTurn;
    private final float assistAutoLevel;
    private final float assistAoaCushion;

    FixedWingAeroProfile(float cl0, float liftSlope, float invertedLiftRatio, float maxLiftG,
                         float stallAoaDeg, float postStallLiftFloor, float stallNoseDrop,
                         float inducedDrag, float sideForceGain, float knifeEdgeLift,
                         float highSpeedAuthority, float rollResponse, float pitchResponse,
                         float yawResponse, float angularDamping, float assistAutoTrim,
                         float assistCoordTurn, float assistAutoLevel, float assistAoaCushion) {
        this.cl0 = cl0;
        this.liftSlope = liftSlope;
        this.invertedLiftRatio = invertedLiftRatio;
        this.maxLiftG = maxLiftG;
        this.stallAoaDeg = stallAoaDeg;
        this.postStallLiftFloor = postStallLiftFloor;
        this.stallNoseDrop = stallNoseDrop;
        this.inducedDrag = inducedDrag;
        this.sideForceGain = sideForceGain;
        this.knifeEdgeLift = knifeEdgeLift;
        this.highSpeedAuthority = highSpeedAuthority;
        this.rollResponse = rollResponse;
        this.pitchResponse = pitchResponse;
        this.yawResponse = yawResponse;
        this.angularDamping = angularDamping;
        this.assistAutoTrim = assistAutoTrim;
        this.assistCoordTurn = assistCoordTurn;
        this.assistAutoLevel = assistAutoLevel;
        this.assistAoaCushion = assistAoaCushion;
    }

    public float cl0() { return cl0; }
    public float liftSlope() { return liftSlope; }
    public float invertedLiftRatio() { return invertedLiftRatio; }
    public float maxLiftG() { return maxLiftG; }
    public float stallAoaDeg() { return stallAoaDeg; }
    public float postStallLiftFloor() { return postStallLiftFloor; }
    public float stallNoseDrop() { return stallNoseDrop; }
    public float inducedDrag() { return inducedDrag; }
    public float sideForceGain() { return sideForceGain; }
    public float knifeEdgeLift() { return knifeEdgeLift; }
    public float highSpeedAuthority() { return highSpeedAuthority; }
    public float rollResponse() { return rollResponse; }
    public float pitchResponse() { return pitchResponse; }
    public float yawResponse() { return yawResponse; }
    public float angularDamping() { return angularDamping; }
    public float assistAutoTrim() { return assistAutoTrim; }
    public float assistCoordTurn() { return assistCoordTurn; }
    public float assistAutoLevel() { return assistAutoLevel; }
    public float assistAoaCushion() { return assistAoaCushion; }

    /**
     * Case-insensitive profile lookup.
     *
     * @return the matching template, or {@code null} when {@code value} is null/blank/unknown
     */
    public static FixedWingAeroProfile parse(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        for (FixedWingAeroProfile profile : values()) {
            if (profile.name().equals(normalized)) {
                return profile;
            }
        }
        return null;
    }

    /**
     * Picks the closest template from legacy IA properties so an old pack that never declared
     * {@code physics.aero} still receives a sane, data-driven fixed-wing model.
     *
     * <p>Priority: explicit aerobatics (very high roll factor and light mass), heavy airframes,
     * fast jets, classic biplanes, then the neutral cruiser template.</p>
     */
    public static FixedWingAeroProfile infer(VehicleProperties properties) {
        VehicleProperties stats = properties == null ? new VehicleProperties(null) : properties;
        float engineSpeed = stats.get(VehicleStat.ENGINE_SPEED);
        float rollFactor = stats.get(VehicleStat.ROLL_FACTOR);
        float mass = stats.get(VehicleStat.MASS);
        if (!Float.isFinite(engineSpeed) || engineSpeed <= 0f) {
            engineSpeed = 0.03f;
        }
        if (!Float.isFinite(rollFactor) || rollFactor <= 0f) {
            rollFactor = 30f;
        }
        if (!Float.isFinite(mass) || mass <= 0f) {
            mass = 1f;
        }
        if (rollFactor >= 60f && mass <= 2.0f) {
            return AEROBATIC;
        }
        if (mass >= 5.0f) {
            return HEAVY;
        }
        if (engineSpeed >= 0.06f) {
            return JET;
        }
        if (rollFactor >= 40f && engineSpeed <= 0.035f) {
            return BIPLANE;
        }
        return CRUISER;
    }
}
