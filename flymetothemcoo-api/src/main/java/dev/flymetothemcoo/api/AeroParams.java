package dev.flymetothemcoo.api;

/**
 * Immutable fixed-wing envelope snapshot for the unified simcade aero model (Issue #14, API 1.12).
 *
 * <p>This value object exposes the static aerodynamic parameters the server currently uses for
 * one {@code AIRPLANE} instance, including any five-axis air-tuning projection that has already
 * been applied. It complements {@link AeroStatus}, which carries the dynamic per-tick sample:
 * instruments can use {@code AeroParams} to label gauge bands, stall margins and authority
 * limits, and {@code AeroStatus} to draw the live needle.</p>
 *
 * <p>The canonical constructor sanitises every component, so a snapshot decoded from the network
 * or built by an adapter is always safe to render without extra defensive checks. {@code null}
 * identifiers become the empty string; non-finite floats become {@code 0}; finite values are
 * clamped to the same safe intervals {@code FixedWingAeroConfig} enforces in the server core.</p>
 *
 * <p>Snapshots are value objects; query methods return a fresh record and never a live handle into
 * server state. The platform sends a new snapshot only when tracking starts, a configuration is
 * rebroadcast (reload or tuning save) or the affected vehicle stops being a fixed wing, so there
 * is no steady-state traffic.</p>
 *
 * @param instanceId           server-issued vehicle instance UUID string, never {@code null}
 * @param definitionId         pack definition identifier, never {@code null}
 * @param referenceSpeed       aerodynamic reference speed in metres per second, {@code 0–200}
 * @param stallSpeed           stall speed in metres per second, {@code 0–200}
 * @param cornerSpeed          best turn-rate speed in metres per second, {@code 0–200}
 * @param cl0                  zero-angle lift coefficient, {@code 0–2}
 * @param liftSlope            lift-curve slope per degree, {@code 0–0.5}
 * @param invertedLiftRatio    inverted-flight lift fraction, {@code 0–1.5}
 * @param maxLiftG             structural lift ceiling in G, {@code 0–15}
 * @param stallAoaDeg          critical angle of attack in degrees, {@code 0–45}
 * @param postStallLiftFloor   retained lift fraction after stall, {@code 0–1}
 * @param stallNoseDrop        post-stall nose-drop authority, {@code 0–2}
 * @param inducedDrag          induced-drag coefficient, {@code 0–0.5}
 * @param sideForceGain        lateral side-force gain, {@code 0–2}
 * @param knifeEdgeLift        knife-edge lift fraction, {@code 0–2}
 * @param highSpeedAuthority   control authority retained at high speed, {@code 0–1}
 * @param rollResponse         roll-rate response gain, {@code 0–2}
 * @param pitchResponse        pitch-rate response gain, {@code 0–2}
 * @param yawResponse          yaw-rate response gain, {@code 0–2}
 * @param angularDamping       angular-rate damping, {@code 0–1.5}
 * @since 1.12
 */
public record AeroParams(
        String instanceId,
        String definitionId,
        float referenceSpeed,
        float stallSpeed,
        float cornerSpeed,
        float cl0,
        float liftSlope,
        float invertedLiftRatio,
        float maxLiftG,
        float stallAoaDeg,
        float postStallLiftFloor,
        float stallNoseDrop,
        float inducedDrag,
        float sideForceGain,
        float knifeEdgeLift,
        float highSpeedAuthority,
        float rollResponse,
        float pitchResponse,
        float yawResponse,
        float angularDamping
) {
    /** Clamps every numeric component to its documented finite range. */
    public AeroParams {
        instanceId = instanceId == null ? "" : instanceId;
        definitionId = definitionId == null ? "" : definitionId;
        referenceSpeed = range(referenceSpeed, 0f, 200f);
        stallSpeed = range(stallSpeed, 0f, 200f);
        cornerSpeed = range(cornerSpeed, 0f, 200f);
        cl0 = range(cl0, 0f, 2f);
        liftSlope = range(liftSlope, 0f, 0.5f);
        invertedLiftRatio = range(invertedLiftRatio, 0f, 1.5f);
        maxLiftG = range(maxLiftG, 0f, 15f);
        stallAoaDeg = range(stallAoaDeg, 0f, 45f);
        postStallLiftFloor = range(postStallLiftFloor, 0f, 1f);
        stallNoseDrop = range(stallNoseDrop, 0f, 2f);
        inducedDrag = range(inducedDrag, 0f, 0.5f);
        sideForceGain = range(sideForceGain, 0f, 2f);
        knifeEdgeLift = range(knifeEdgeLift, 0f, 2f);
        highSpeedAuthority = range(highSpeedAuthority, 0f, 1f);
        rollResponse = range(rollResponse, 0f, 2f);
        pitchResponse = range(pitchResponse, 0f, 2f);
        yawResponse = range(yawResponse, 0f, 2f);
        angularDamping = range(angularDamping, 0f, 1.5f);
    }

    private static float range(float value, float min, float max) {
        return Float.isFinite(value) ? Math.clamp(value, min, max) : 0f;
    }
}
