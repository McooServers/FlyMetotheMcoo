package dev.flymetothemcoo.adapter262.client.state;

import dev.flymetothemcoo.api.GroundWheelTelemetry;
import dev.flymetothemcoo.api.WheelTelemetry;
import java.util.ArrayList;
import java.util.Optional;

/** Two snapshots per proxy. Discrete contact events take effect on receipt. */
final class WheelTimeline {
    private GroundWheelTelemetry previous, latest;
    private int received;
    private float cachedAge;
    private Optional<GroundWheelTelemetry> cached;

    void accept(GroundWheelTelemetry frame, int tick) {
        if (latest != null && frame.physicsTick() <= latest.physicsTick()) return;
        previous = latest != null && tick-received <= 15 && frame.physicsTick()-latest.physicsTick() <= 10
                && frame.wheels().size() == latest.wheels().size() ? latest : null;
        latest = frame;
        received = tick;
        cached = null;
    }

    Optional<GroundWheelTelemetry> sample(int tick, float partial) {
        if (latest == null || tick-received > 15) return Optional.empty();
        float duration = previous == null ? 0 : latest.physicsTick()-previous.physicsTick();
        float age = Math.min(duration, tick-received+partial);
        if (cached != null && age == cachedAge) return cached;
        cachedAge = age;
        if (age >= duration) return cached = Optional.of(latest);
        var wheels = new ArrayList<WheelTelemetry>(latest.wheels().size());
        for (int i=0; i<latest.wheels().size(); i++) {
            wheels.add(interpolate(previous.wheels().get(i),latest.wheels().get(i),age/duration));
        }
        return cached = Optional.of(new GroundWheelTelemetry(latest.entityId(),latest.physicsTick(),wheels));
    }

    private static WheelTelemetry interpolate(WheelTelemetry a, WheelTelemetry b, float t) {
        if (!a.grounded() || !b.grounded() || a.locked()!=b.locked() || a.driven()!=b.driven()
                || Math.abs(b.contactY()-a.contactY())>.05) return b;
        return new WheelTelemetry(b.wheelIndex(),true,b.driven(),b.locked(),
                a.contactX()+t*(b.contactX()-a.contactX()), b.contactY(), a.contactZ()+t*(b.contactZ()-a.contactZ()),
                b.normalX(),b.normalY(),b.normalZ(),mix(a.steerAngleDeg(),b.steerAngleDeg(),t),
                mix(a.angularVelocity(),b.angularVelocity(),t),b.wheelRadius(),b.wheelWidth(),
                mix(a.slipRatio(),b.slipRatio(),t),mix(a.slipAngleDeg(),b.slipAngleDeg(),t),
                mix(a.gripUsage(),b.gripUsage(),t),mix(a.normalLoad(),b.normalLoad(),t),
                mix(a.suspensionCompression(),b.suspensionCompression(),t),b.frictionCoefficient(),
                mix(a.slipPower(),b.slipPower(),t));
    }

    private static float mix(float a, float b, float t) { return a+t*(b-a); }
}
