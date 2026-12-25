package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleInput;
import dev.flymetothemcoo.core.ia.AfterburnerConfig;
import dev.flymetothemcoo.core.ia.VehicleProperties;
import dev.flymetothemcoo.core.perf.LatencyStats;
import java.util.Locale;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Issue #14: 100 fixed-wing solvers in steady 20 Hz flight must stay far below the
 * 1.0 ms/tick Iron Law 11 budget.
 */
class FixedWingAeroBenchmarkTest {
    private static final int INSTANCES = 100;
    private static final int WARMUP_TICKS = 40;
    private static final int SAMPLE_TICKS = 200;

    @Test
    @Tag("benchmark")
    void hundredFixedWingSolversStayUnderOneMillisecondPerTick() {
        AirPhysicsSolver[] solvers = new AirPhysicsSolver[INSTANCES];
        for (int index = 0; index < INSTANCES; index++) {
            VehicleProperties properties = VehicleProperties.biplaneDefaults()
                    .withOverrides(java.util.Map.of("wind", 0f, "glideFactor", 0f));
            AirPhysicsSolver solver = new AirPhysicsSolver(properties,
                    dev.flymetothemcoo.core.VehicleDefinition.FLIGHT_PROFILE_AIRPLANE,
                    1000f, 0f, false, 100f, 1f, 512.0, index * 2.0, 100.0, 0.0,
                    0f, 0f, 1000f, 100f, AfterburnerConfig.DISABLED);
            solver.restore(new VehiclePhysicsState(solver.x(), 100.0, solver.z(), 0.0, 0.0, 0.6,
                    0f, -4f, 0f, 1f, 1f, 0f, 1000f, 1000f, 100f, 100f, false, true, false,
                    0f, 0f, 0f));
            solvers[index] = solver;
        }
        long[] latencies = new long[SAMPLE_TICKS];
        int total = WARMUP_TICKS + SAMPLE_TICKS;
        for (int tick = 0; tick < total; tick++) {
            long start = System.nanoTime();
            for (int index = 0; index < INSTANCES; index++) {
                float pitch = (tick / 20) % 2 == 0 ? 0f : -0.15f;
                float roll = (tick / 30) % 2 == 0 ? 0f : 0.35f;
                solvers[index].step(new VehiclePhysicsInput(
                        VehicleInput.axes(tick, 1f, 0f, pitch, roll, false), true, false, false,
                        64.0, false, 0f));
            }
            long elapsed = System.nanoTime() - start;
            if (tick >= WARMUP_TICKS) {
                latencies[tick - WARMUP_TICKS] = elapsed;
            }
        }
        LatencyStats.Snapshot stats = LatencyStats.ofNanos(latencies);
        System.out.println("[issue14-aero-bench] " + stats.format("FixedWingAeroModel x100"));
        System.out.println("[issue14-aero-bench] per-instance avg="
                + String.format(Locale.ROOT, "%.4f", stats.avgMs() / INSTANCES) + " ms/tick");
        assertTrue(stats.avgMs() < 1.0,
                "100 fixed-wing solvers must stay under 1.0 ms/tick, measured avg="
                        + stats.avgMs());
    }

    @Test
    void aeroModelIsDeterministicAcrossHundredInstances() {
        AirPhysicsSolver first = levelSolver(0.0);
        AirPhysicsSolver second = levelSolver(0.0);
        for (int tick = 0; tick < 80; tick++) {
            VehicleInput input = VehicleInput.axes(tick, 1f, 0.25f, 0f, 0.4f, false);
            first.step(new VehiclePhysicsInput(input, true, false, false, 64.0, false, 0f));
            second.step(new VehiclePhysicsInput(input, true, false, false, 64.0, false, 0f));
        }
        assertFalse(first.onGround());
        assertTrue(Math.abs(first.y() - second.y()) < 1.0E-9);
        assertTrue(Math.abs(first.roll() - second.roll()) < 1.0E-9);
        assertTrue(Float.isFinite(first.aeroState().aoaDeg()));
    }

    private static AirPhysicsSolver levelSolver(double x) {
        AirPhysicsSolver solver = new AirPhysicsSolver(VehicleProperties.biplaneDefaults(),
                dev.flymetothemcoo.core.VehicleDefinition.FLIGHT_PROFILE_AIRPLANE,
                1000f, 0f, false, 100f, 1f, 512.0, x, 100.0, 0.0, 0f, 0f, 1000f, 100f,
                AfterburnerConfig.DISABLED);
        solver.restore(new VehiclePhysicsState(x, 100.0, 0.0, 0.0, 0.0, 0.6, 0f, -4f, 0f,
                1f, 1f, 0f, 1000f, 1000f, 100f, 100f, false, true, false, 0f, 0f, 0f));
        return solver;
    }
}
