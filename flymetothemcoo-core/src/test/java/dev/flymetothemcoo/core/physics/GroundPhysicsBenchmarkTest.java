package dev.flymetothemcoo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.core.VehicleInput;
import dev.flymetothemcoo.core.perf.LatencyStats;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * 100 active ground solvers, each with a four-wheel terrain sample and a step-climb attempt per
 * tick. This isolates the pure-core floor of the P6-1 budget (&lt; 0.3 ms/tick for ground physics
 * plus collision targets); runtime block probes are measured separately.
 */
class GroundPhysicsBenchmarkTest {
    private static final int INSTANCES = 100;
    private static final int WARMUP_TICKS = 40;
    private static final int SAMPLE_TICKS = 200;

    @Test
    void hundredGroundSolversProduceDeterministicMotion() {
        Run run = run(0, 20);

        assertEquals(20, run.stats().count());
        assertTrue(run.solvers().stream().anyMatch(solver -> solver.speedBlocksPerTick() > 0.01));
    }

    @Test
    @Tag("benchmark")
    void hundredGroundSolversWithTerrainAndStepsStayUnderOneMillisecondPerTick() {
        Run run = run(WARMUP_TICKS, SAMPLE_TICKS);
        LatencyStats.Snapshot stats = run.stats();
        System.out.println("[p6-1-ground-bench] " + stats.format("GroundPhysicsSolver x100"));
        System.out.println("[p6-1-ground-bench] per-instance avg="
                + String.format(Locale.ROOT, "%.4f", stats.avgMs() / INSTANCES) + " ms/tick");
        assertTrue(stats.avgMs() < 1.0,
                "100 ground solvers must stay under 1.0 ms/tick, measured avg=" + stats.avgMs());
        assertEquals(SAMPLE_TICKS, stats.count());
        assertTrue(run.solvers().stream().anyMatch(solver -> solver.speedBlocksPerTick() > 0.01));
    }

    @Test
    @Tag("benchmark")
    void hundredGroundSolversOnGravelStayUnderOneMillisecondPerTick() {
        Run run = run(WARMUP_TICKS, SAMPLE_TICKS, true);
        System.out.println(run.stats().format("GroundPhysicsSolver gravel x100"));
        assertTrue(run.stats().avgMs() < 1.0);
    }

    private static Run run(int warmupTicks, int sampleTicks) {
        return run(warmupTicks, sampleTicks, false);
    }

    private static Run run(int warmupTicks, int sampleTicks, boolean gravel) {
        GroundPhysicsSolver[] solvers = new GroundPhysicsSolver[INSTANCES];
        GroundTerrainSample[] samples = new GroundTerrainSample[INSTANCES];
        GroundProfile[] profiles = {GroundProfile.STREET, GroundProfile.RACE, GroundProfile.OFFROAD};
        for (int index = 0; index < INSTANCES; index++) {
            GroundPhysicsConfig config = GroundPhysicsConfig.defaultsFor(profiles[index % 3]);
            solvers[index] = new GroundPhysicsSolver(config, index * 4.0, 64.0, 0.0, 0f);
            float slope = (index % 5) * 0.05f;
            samples[index] = gravel
                    ? new GroundTerrainSample(.6f, true, 64f + slope, 64f + slope, 64f, 64f,
                            false, .72f, .72f, 1f)
                    : GroundTerrainSample.fourWheel(.8f, 64f + slope, 64f + slope, 64f, 64f, false);
        }
        GroundStepResolver.Result stepResult = new GroundStepResolver.Result();
        SweptBlockCollision.BlockProbe freeProbe = (minX, minY, minZ, maxX, maxY, maxZ) -> true;
        GroundStepResolver.SupportSurfaceProbe stepSurface =
                (minX, maxX, minZ, maxZ, minY, maxY) -> minY + 0.45;
        // P6-11 batch 16: exercise the oriented multi-box ground move resolver for every
        // instance as well. Flat open ground hits the sweep-clear fast path, which is exactly the
        // 100-instance steady state the Iron Law 11 budget covers.
        GroundMoveResolver.Result[] moves = new GroundMoveResolver.Result[INSTANCES];
        for (int index = 0; index < INSTANCES; index++) {
            moves[index] = new GroundMoveResolver.Result();
        }

        long[] latencies = new long[sampleTicks];
        int totalTicks = warmupTicks + sampleTicks;
        for (int tick = 0; tick < totalTicks; tick++) {
            long start = System.nanoTime();
            for (int index = 0; index < INSTANCES; index++) {
                float throttle = 0.85f + 0.10f * (float) Math.sin(tick * 0.11 + index * 0.7);
                float steer = 0.25f + 0.15f * (float) Math.sin(tick * 0.05 + index * 1.3);
                GroundPhysicsSolver solver = solvers[index];
                solver.step(new VehiclePhysicsInput(
                        new VehicleInput(tick, throttle, steer, 0f, false, false), true,
                        false, false, samples[index].averageHeight(), false, 0f, samples[index]));
                GroundStepResolver.resolve(freeProbe, stepSurface, 0.0, 64.0, 0.0, 0.3, 0.2,
                        1.2f, 1.0f, 0.5f, 0.28f, stepResult);
                double nextX = solver.x() + solver.vx();
                double nextZ = solver.z() + solver.vz();
                GroundMoveResolver.resolve((minX, minY, minZ, maxX, maxY, maxZ) -> true,
                        freeProbe, (minX, maxX, minZ, maxZ, minY, maxY) -> Double.NaN,
                        solver.x(), solver.y(), solver.z(), nextX, solver.y(), nextZ,
                        2.53f, 1.86f, solver.config().stepHeight(), solver.config().climbSpeed(),
                        solver.yaw(), solver.config().bodyLength(), solver.onGround(),
                        solver.onGround(), moves[index]);
            }
            long elapsed = System.nanoTime() - start;
            if (tick >= warmupTicks) {
                latencies[tick - warmupTicks] = elapsed;
            }
        }
        return new Run(LatencyStats.ofNanos(latencies), List.of(solvers));
    }

    private record Run(LatencyStats.Snapshot stats, List<GroundPhysicsSolver> solvers) {
    }
}
