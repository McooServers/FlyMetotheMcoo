package dev.flymetothemcoo.adapter262.server;

import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.physics.AirHitbox;
import dev.flymetothemcoo.core.physics.AxleGrip;
import dev.flymetothemcoo.core.physics.GroundImpactRules;
import dev.flymetothemcoo.core.physics.GroundMoveResolver;
import dev.flymetothemcoo.core.physics.GroundPhysicsConfig;
import dev.flymetothemcoo.core.physics.GroundPhysicsSolver;
import dev.flymetothemcoo.core.physics.GroundScan;
import dev.flymetothemcoo.core.physics.GroundStepResolver;
import dev.flymetothemcoo.core.physics.GroundTerrainSample;
import dev.flymetothemcoo.core.physics.GroundWaterProbe;
import dev.flymetothemcoo.core.physics.SweptBlockCollision;
import dev.flymetothemcoo.core.physics.TireType;
import dev.flymetothemcoo.core.physics.TireType.Surface;
import dev.flymetothemcoo.core.physics.VehiclePhysicsSolver;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Ground-specific terrain sampling, four-wheel friction, submersion probing and ground move
 * resolution for one {@link VehicleRuntime}.
 *
 * <p>The collaborator is created once per runtime and owns all previously inline mutable caches
 * (wheel heights, last ground sample, chunk palette cache, safe-pose context, water probe) so the
 * tick path keeps the exact zero-allocation behaviour of the original implementation.</p>
 */
final class VehicleGroundRuntime {
    private static final Logger LOGGER = LoggerFactory.getLogger(
            FlyMeToTheMcoo.MOD_ID + "/physics");

    private final VehicleRuntime runtime;
    private final BlockPos.MutableBlockPos terrainScanPos = new BlockPos.MutableBlockPos();
    private final GroundScan.SurfaceProbe terrainProbe = this::probeTerrainSurface;
    private BlockState lastSupport;
    private final BlockState[] wheelSupports = new BlockState[4];
    private final GroundScan.ColumnSurfaceProbe columnProbe = this::probeColumnTop;
    private final GroundStepResolver.Result stepResult = new GroundStepResolver.Result();
    private final GroundMoveResolver.Result groundMoveResult = new GroundMoveResolver.Result();
    private final GroundStepResolver.SupportSurfaceProbe stepSurfaceProbe = this::probeStepSurface;
    private final float[] wheelSampleHeights = new float[4];
    private final float[] wheelGrip = new float[4];
    private final boolean[] wheelRaining = new boolean[4];
    private GroundTerrainSample lastGroundSample;
    private double groundSampleX;
    private double groundSampleY;
    private double groundSampleZ;
    private int groundSampleRecheck;
    private int terrainScanX;
    private final AirHitbox airBox = new AirHitbox();
    private int terrainScanZ;
    private ServerLevel terrainScanLevel;
    /** One-chunk cache shared by the four-wheel and step terrain probes (no per-block map lookups). */
    private LevelChunk terrainScanChunk;
    private ServerLevel terrainScanChunkLevel;
    private int terrainScanChunkX = Integer.MIN_VALUE;
    private int terrainScanChunkZ = Integer.MIN_VALUE;
    private ServerLevel collisionLevel;
    /** Y where the current airborne phase started; NaN while grounded or before the first tick. */
    private double groundFallStartY = Double.NaN;
    /** P6-13: reusable rotation/safe-pose context; never allocated on the tick path. */
    private final GroundMoveResolver.Context moveContext = new GroundMoveResolver.Context();
    /** P6-13: last resolved pose that was proven completely free. */
    private double lastSafeX;
    private double lastSafeZ;
    private float lastSafeYaw;
    private boolean hasLastSafePose;
    /** P6-13: reusable water-surface bridge for the ground water-damage probe. */
    private final GroundWaterProbe.WaterSurfaceProbe waterSurfaceProbe = this::sampleWaterSurface;
    private final BlockPos.MutableBlockPos waterSamplePos = new BlockPos.MutableBlockPos();
    private ServerLevel waterSurfaceLevel;

    VehicleGroundRuntime(VehicleRuntime runtime) {
        this.runtime = runtime;
    }

    /** Keeps the step/column probes bound to the level currently being resolved. */
    void setCollisionLevel(ServerLevel level) {
        this.collisionLevel = level;
    }

    GroundStepResolver.SupportSurfaceProbe stepSurfaceProbe() {
        return stepSurfaceProbe;
    }

    /**
     * Samples the top of the <em>real solid support</em> below the ship for the landing gate,
     * returning {@link Double#NaN} when the column holds nothing solid beneath the vehicle.
     *
     * <p>{@link #sampleTerrainHeight(ServerLevel)} (still used for physics contact) clamps an empty
     * column to {@code level.getMinY()} so normal flight always has a floor. The landing procedure
     * must not treat that sentinel as ground: over the End void it would look like the ship is ten
     * blocks above "terrain" and trigger a bogus landing confirmation. This variant returns NaN so
     * the state machine can refuse to start a descent with no support, while a real surface within
     * ten blocks above ground still reports its true height.</p>
     */
    double sampleGroundSupportHeight(ServerLevel level) {
        VehiclePhysicsSolver solver = runtime.solver();
        int blockX = Mth.floor(solver.x());
        int blockZ = Mth.floor(solver.z());
        LevelChunk chunk = level.getChunkSource().getChunkNow(blockX >> 4, blockZ >> 4);
        if (chunk == null) {
            return Double.NaN;
        }
        int columnTop = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                blockX & 15, blockZ & 15) + 1;
        terrainScanX = blockX;
        terrainScanZ = blockZ;
        terrainScanLevel = level;
        double top = GroundScan.findExactSupportTop(solver.y(), level.getMinY(), columnTop,
                terrainProbe, GroundScan.OVERHEAD_MARGIN, true);
        // findExactSupportTop falls back to level.getMinY() when nothing solid supports the ship.
        return top <= level.getMinY() ? Double.NaN : top;
    }

    double sampleTerrainHeight(ServerLevel level) {
        VehiclePhysicsSolver solver = runtime.solver();
        double x = solver.x(), y = solver.y(), z = solver.z();
        if (runtime.definition().isAir()) {
            var hitbox = runtime.definition().hitbox();
            airBox.update(hitbox.height(), solver.yaw(), solver.pitch(), solver.roll());
            x += airBox.x;
            y += airBox.y;
            z += airBox.z;
        }
        int blockX = Mth.floor(x);
        int blockZ = Mth.floor(z);
        // One chunk-table lookup replaces the previous hasChunk + getHeight pair. getChunkNow
        // never forces generation, so an unloaded column still falls back to minY immediately.
        LevelChunk chunk = level.getChunkSource().getChunkNow(blockX >> 4, blockZ >> 4);
        if (chunk == null) {
            return level.getMinY();
        }
        // Level#getHeight adds +1 to LevelChunk#getHeight (first air Y above the highest blocking
        // block). GroundScan expects the Level#getHeight convention, so restore +1 here.
        int columnTop = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                blockX & 15, blockZ & 15) + 1;
        // Roofs, bridges and cave ceilings above the vehicle must never be treated as ground.
        // The heightmap fast path keeps the common open-sky case O(1); only a column with
        // overhead blocks pays for the exact downward scan.
        terrainScanX = blockX;
        terrainScanZ = blockZ;
        terrainScanLevel = level;
        return GroundScan.findExactSupportTop(y, level.getMinY(), columnTop, terrainProbe,
                GroundScan.OVERHEAD_MARGIN, true);
    }

    /**
     * Samples the ground contact state for a {@code GROUND} vehicle.
     *
     * <p>Dormant fast path: an unmanned, stationary vehicle that was already steady on the ground
     * reuses the previous sample and only rechecks once every 20 ticks. Four-wheel sampling is
     * skipped for vehicles more than 96 blocks from every player and replaced by a single center
     * sample, keeping the tick cost negligible for parked/remote vehicles.</p>
     */
    GroundTerrainSample sampleGroundTerrain(ServerLevel level, double groundY,
                                            boolean hasControl) {
        VehiclePhysicsSolver solver = runtime.solver();
        GroundPhysicsConfig config = runtime.effectiveGroundPhysics();
        boolean inWater = runtime.proxy().isInWater();
        if (config == null) {
            return GroundTerrainSample.singlePoint(
                    GroundTerrainSample.DEFAULT_SURFACE_FRICTION, groundY, inWater);
        }
        boolean stationary = Math.abs(solver.vx()) < 1.0E-4 && Math.abs(solver.vz()) < 1.0E-4
                && Math.abs(solver.vy()) < 1.0E-4;
        double movedSq = square(solver.x() - groundSampleX) + square(solver.y() - groundSampleY)
                + square(solver.z() - groundSampleZ);
        if (!hasControl && solver.onGround() && stationary && movedSq < 1.0E-6
                && lastGroundSample != null) {
            groundSampleRecheck++;
            if (groundSampleRecheck < 20) {
                return lastGroundSample;
            }
        } else {
            groundSampleRecheck = 0;
        }
        BlockState center = centerSurface(level);
        float friction = center.getBlock().getFriction();
        GroundTerrainSample sample;
        if (level.getNearestPlayer(runtime.proxy(), 96.0) == null) {
            sample = GroundTerrainSample.singlePoint(friction, groundY, inWater,
                    stationary ? 0 : looseResistance(center));
        } else {
            sample = sampleFourWheelTerrain(level, config, friction, inWater, hasControl);
        }
        lastGroundSample = sample;
        groundSampleX = solver.x();
        groundSampleY = solver.y();
        groundSampleZ = solver.z();
        groundSampleRecheck = 0;
        return sample;
    }

    private GroundTerrainSample sampleFourWheelTerrain(ServerLevel level, GroundPhysicsConfig config,
                                                       float friction, boolean inWater,
                                                       boolean hasControl) {
        VehiclePhysicsSolver solver = runtime.solver();
        double yawRadians = Math.toRadians(solver.yaw());
        double cos = Math.cos(yawRadians);
        double sin = Math.sin(yawRadians);
        List<GroundPhysicsConfig.WheelPosition> wheels = config.wheelPositions();
        // P6-11 batch 16: a wheel may only sample a support it can actually climb. The old +0.6
        // let a 0.5-step car sample a full-block wall top as its front-wheel ground and pitch the
        // nose through it; +0.05 keeps 0.5 slabs (0.5 <= 0.55) and OFFROAD full blocks (1.0 <=
        // 1.05) climbable while 1.0 walls are invisible to a STREET wheel and every curb to a RACE.
        double maxRise = config.stepHeight() + 0.05;
        float looseDrag = 0;
        double horizontalSpeed = Math.sqrt(solver.vx() * solver.vx() + solver.vz() * solver.vz());
        // Stage 4: near-range four-wheel sampling is a pure LOD decision (active vehicle), never
        // a transport drift-flag branch. Default and custom tyres, dry and rain all sample the
        // same per-wheel grip whenever the vehicle is manned or moving.
        boolean sampleTires = shouldSampleTireGrips(hasControl, horizontalSpeed);
        for (int index = 0; index < 4; index++) {
            GroundPhysicsConfig.WheelPosition wheel = wheels.get(index);
            double worldX = solver.x() + wheel.x() * cos - wheel.z() * sin;
            double worldZ = solver.z() + wheel.x() * sin + wheel.z() * cos;
            wheelSampleHeights[index] = sampleColumnTop(level, worldX, worldZ, maxRise);
            float height = wheelSampleHeights[index];
            boolean supported = height > level.getMinY()
                    && height >= solver.y() - config.suspensionTravel() - .1;
            // Reuse the last successful height probe even on DEFAULT tyres. No extra
            // world reads. A manned vehicle classifies loose material from the first tick so the
            // DEFAULT tyre reaches the ROAD four-wheel grip baseline immediately; a coasting
            // vehicle still does too. Unmanned parked vehicles are skipped by the dormant cache
            // above, so the extra classification never reaches a stationary parking tick.
            wheelSupports[index] = supported ? lastSupport : null;
            if ((hasControl || horizontalSpeed > 1.0E-4) && wheelSupports[index] != null) {
                looseDrag += looseResistance(wheelSupports[index]) * .25f;
            }
        }
        boolean raining = sampleTires && level.isRaining();
        float rain = raining ? level.getRainLevel(1f) : 0f;
        if (rain > 0f) {
            for (int index = 0; index < 4; index++) {
                GroundPhysicsConfig.WheelPosition wheel = wheels.get(index);
                int x = Mth.floor(solver.x() + wheel.x() * cos - wheel.z() * sin);
                int z = Mth.floor(solver.z() + wheel.x() * sin + wheel.z() * cos);
                wheelRaining[index] = level.isRainingAt(terrainScanPos.set(
                        x, Mth.floor(wheelSampleHeights[index] - .001) + 1, z));
            }
        } else {
            java.util.Arrays.fill(wheelRaining, false);
        }
        return assembleFourWheelSample(friction, wheelSampleHeights, wheelSupports, looseDrag,
                inWater, config.tireType(), sampleTires, raining, rain, wheelRaining, wheelGrip);
    }

    /** Active near-range vehicles sample per-wheel grip; drifting never widens the LOD. */
    static boolean shouldSampleTireGrips(boolean hasControl, double horizontalSpeed) {
        return hasControl || horizontalSpeed > 0.05;
    }

    /**
     * Pure per-wheel grip aggregation used by the near-range sampler and its unit tests. Grip
     * depends only on the sampled support blocks, tyre compound and weather, never on whether
     * this tick arrived through a DriftPayload or a plain ControlGroundPayload frame.
     */
    static GroundTerrainSample assembleFourWheelSample(float friction, float[] heights,
            BlockState[] supports, float looseDrag, boolean inWater, TireType tireType,
            boolean sampleTires, boolean raining, float rain, boolean[] rainingAtWheel,
            float[] wheelGrip) {
        float front = 0;
        float rear = 0;
        if (sampleTires || looseDrag > 0) {
            for (int index = 0; index < 4; index++) {
                BlockState block = supports[index];
                float grip = .1f;
                if (block != null) {
                    grip = roadGrip(block, tireType);
                    if (raining && rain > 0f && rainingAtWheel[index]) {
                        grip = AxleGrip.wetGrip(grip, rain);
                    }
                }
                wheelGrip[index] = grip;
                if (index < 2) {
                    front += grip * .5f;
                } else {
                    rear += grip * .5f;
                }
            }
        } else {
            front = rear = GroundTerrainSample.defaultGrip(friction);
            java.util.Arrays.fill(wheelGrip, front);
        }
        return new GroundTerrainSample(friction, true, heights[0], heights[1], heights[2],
                heights[3], inWater, front, rear, looseDrag, wheelGrip[0], wheelGrip[1],
                wheelGrip[2], wheelGrip[3]);
    }

    static float looseResistance(BlockState state) {
        if (state.is(BlockTags.SAND)) return 1.5f;
        if (state.is(Blocks.GRAVEL) || state.is(BlockTags.CONCRETE_POWDERS)) return 1f;
        return 0f;
    }

    static float roadGrip(BlockState state, TireType tire) {
        if (state.is(Blocks.BLUE_ICE)) {
            return tire.grip(Surface.BLUE_ICE);
        }
        if (state.is(BlockTags.ICE)) {
            return tire.grip(Surface.ICE);
        }
        if (state.is(BlockTags.SNOW)) {
            return tire.grip(Surface.SNOW);
        }
        if (state.is(BlockTags.MUD)) {
            return tire.grip(Surface.MUD);
        }
        if (state.is(BlockTags.SAND)) {
            return tire.grip(Surface.SAND);
        }
        if (state.is(Blocks.GRAVEL) || state.is(BlockTags.CONCRETE_POWDERS)) {
            return tire.grip(Surface.GRAVEL);
        }
        if (state.is(Blocks.GRASS_BLOCK) || state.is(BlockTags.DIRT)
                || state.is(Blocks.DIRT_PATH)) {
            return tire.grip(Surface.DIRT);
        }
        return tire.grip(Surface.HARD)
                * GroundTerrainSample.defaultGrip(state.getBlock().getFriction());
    }

    private float sampleColumnTop(ServerLevel level, double worldX, double worldZ, double maxRise) {
        lastSupport = null;
        VehiclePhysicsSolver solver = runtime.solver();
        int blockX = Mth.floor(worldX);
        int blockZ = Mth.floor(worldZ);
        LevelChunk chunk = level.getChunkSource().getChunkNow(blockX >> 4, blockZ >> 4);
        if (chunk == null) {
            return (float) level.getMinY();
        }
        // Level#getHeight = LevelChunk#getHeight + 1 (first air Y); GroundScan expects that unit.
        int columnTop = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                blockX & 15, blockZ & 15) + 1;
        terrainScanX = blockX;
        terrainScanZ = blockZ;
        terrainScanLevel = level;
        terrainScanChunk = chunk;
        terrainScanChunkLevel = level;
        terrainScanChunkX = blockX >> 4;
        terrainScanChunkZ = blockZ >> 4;
        return (float) GroundScan.findExactSupportTop(solver.y(), level.getMinY(), columnTop,
                terrainProbe, maxRise, true);
    }

    private BlockState centerSurface(ServerLevel level) {
        VehiclePhysicsSolver solver = runtime.solver();
        int blockX = Mth.floor(solver.x());
        int blockZ = Mth.floor(solver.z());
        int blockY = Mth.floor(solver.y() - 0.05);
        return terrainStateAt(level, blockX, blockY, blockZ);
    }

    /** Reusable probe: no per-tick lambda allocation for the step support lookup. */
    private double probeStepSurface(double minX, double maxX, double minZ, double maxZ,
                                    double minY, double maxY) {
        if (collisionLevel == null) {
            return Double.NaN;
        }
        int minBlockX = SweptBlockCollision.blockMin(minX);
        int maxBlockX = SweptBlockCollision.blockMax(maxX);
        int minBlockZ = SweptBlockCollision.blockMin(minZ);
        int maxBlockZ = SweptBlockCollision.blockMax(maxZ);
        int startY = (int) Math.floor(maxY);
        int endY = Math.max((int) Math.floor(minY), startY - 8);
        // P6-14: delegates to the pure-core exposed-surface scan. Each column stops at its first
        // solid block, so a 2-block wall's buried lower top (1.0) can never be reported as a step,
        // while a truly exposed 1.0 step (or a real 1.0 -> 2.0 ladder) still is.
        return GroundScan.highestExposedSupportTop(minBlockX, maxBlockX, minBlockZ, maxBlockZ,
                startY, endY, minY, maxY, columnProbe);
    }

    private double probeColumnTop(int blockX, int blockY, int blockZ) {
        BlockState state = terrainStateAt(collisionLevel, blockX, blockY, blockZ);
        if (state.isAir()) {
            return Double.NaN;
        }
        terrainScanPos.set(blockX, blockY, blockZ);
        VoxelShape shape = state.getCollisionShape(collisionLevel, terrainScanPos);
        if (shape.isEmpty()) {
            return Double.NaN;
        }
        return blockY + shape.max(Direction.Axis.Y);
    }

    private static double square(double value) {
        return value * value;
    }

    /**
     * Tracks the true height of the current ground fall (issue 5a). The solver's per-tick
     * displacement is only the last 1.2 blocks of a long fall, so the landing rule needs the
     * height at which the support surface was left. Grounded ticks continuously re-anchor it; an
     * airborne vehicle keeps the anchor until the next support contact.
     */
    double updateFallHeight(double previousY, boolean wasOnGround) {
        VehiclePhysicsSolver solver = runtime.solver();
        if (!runtime.definition().isGround()) {
            groundFallStartY = Double.NaN;
            return Double.NaN;
        }
        if (solver.onGround()) {
            double fallHeight = !wasOnGround && Double.isFinite(groundFallStartY)
                    ? Math.max(0.0, groundFallStartY - solver.y()) : 0.0;
            groundFallStartY = solver.y();
            return fallHeight;
        }
        if (wasOnGround || !Double.isFinite(groundFallStartY)) {
            groundFallStartY = previousY;
        }
        return Double.NaN;
    }

    /** Reusable probe: no per-tick lambda allocation for the overhead-block scan. */
    private double probeTerrainSurface(int blockY) {
        BlockState state = terrainStateAt(terrainScanLevel, terrainScanX, blockY, terrainScanZ);
        if (state.isAir()) {
            return Double.NaN;
        }
        terrainScanPos.set(terrainScanX, blockY, terrainScanZ);
        var shape = state.getCollisionShape(terrainScanLevel, terrainScanPos);
        if (shape.isEmpty()) {
            return Double.NaN;
        }
        lastSupport = state;
        return blockY + shape.max(Direction.Axis.Y);
    }

    /**
     * Direct palette lookup for the terrain probes. {@code Level#getBlockState} resolves the
     * chunk map, section and local coordinates on every block read; the wheel sampler and the
     * step-support scan hammer the same few columns, so caching the last chunk removes that
     * repeated overhead. A missing chunk falls back to the vanilla lookup to preserve forced
     * loading semantics.
     */
    private BlockState terrainStateAt(ServerLevel level, int blockX, int blockY, int blockZ) {
        int chunkX = blockX >> 4;
        int chunkZ = blockZ >> 4;
        if (level != terrainScanChunkLevel || chunkX != terrainScanChunkX
                || chunkZ != terrainScanChunkZ) {
            terrainScanChunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
            terrainScanChunkLevel = level;
            terrainScanChunkX = chunkX;
            terrainScanChunkZ = chunkZ;
        }
        LevelChunk chunk = terrainScanChunk;
        if (chunk == null) {
            return level.getBlockState(terrainScanPos.set(blockX, blockY, blockZ));
        }
        if (blockY < level.getMinY() || blockY >= level.getMaxY()) {
            return Blocks.AIR.defaultBlockState();
        }
        LevelChunkSection[] sections = chunk.getSections();
        int sectionIndex = chunk.getSectionIndex(blockY);
        if (sectionIndex < 0 || sectionIndex >= sections.length) {
            return Blocks.AIR.defaultBlockState();
        }
        LevelChunkSection section = sections[sectionIndex];
        return section == null ? Blocks.AIR.defaultBlockState()
                : section.getBlockState(blockX & 15, blockY & 15, blockZ & 15);
    }

    /**
     * Issue 2 (P6-6 batch 12): ground vehicles resolve their tick through
     * {@link GroundMoveResolver} instead of one whole-tick swept box.
     *
     * <p>At 28 m/s a tick covers 1.4 blocks, so one-block half slabs and short ledges were
     * skipped by the single sweep: the target landed behind the slab, the step probe saw flat
     * ground, the vehicle was clamped back and the whole velocity was charged as a wall impact.
     * Sub-stepping (<= 0.35 blocks per step) lets every climbable rung snap the feet onto its
     * top while keeping the full horizontal velocity, and only a genuinely unclimbable wall
     * reaches the impact rules.</p>
     */
    void resolveGroundMove(ServerLevel level, double previousX, double previousY,
                           double previousZ, float previousYaw, double previousVy,
                           boolean wasOnGround, double fallHeight, double nextX,
                           double nextY, double nextZ, float width, float height) {
        VehicleDefinition definition = runtime.definition();
        VehiclePhysicsSolver solver = runtime.solver();
        VehicleCollisionQuery query = runtime.collision().query();
        query.setLevel(level);
        this.collisionLevel = level;
        GroundPhysicsConfig config = runtime.effectiveGroundPhysics();
        moveContext.set(previousYaw, lastSafeX, lastSafeZ, lastSafeYaw, hasLastSafePose);
        GroundMoveResolver.resolve(query, query, stepSurfaceProbe,
                previousX, previousY, previousZ, nextX, nextY, nextZ,
                width, height, config.stepHeight(), config.climbSpeed(),
                solver.yaw(), config.bodyLength(), moveContext,
                wasOnGround, solver.onGround(), groundMoveResult);
        // P6-13: the resolver clips a rotation that would sweep the long body into a wall. Write
        // the accepted yaw back so the solver's steering converges instead of ratcheting.
        if (solver instanceof GroundPhysicsSolver groundSolver
                && Float.isFinite(groundMoveResult.yaw)
                && Math.abs(groundMoveResult.yaw - groundSolver.yaw()) > 1.0E-4f) {
            groundSolver.setYaw(groundMoveResult.yaw);
        }
        if (groundMoveResult.safePose) {
            lastSafeX = groundMoveResult.x;
            lastSafeZ = groundMoveResult.z;
            lastSafeYaw = groundMoveResult.yaw;
            hasLastSafePose = true;
        }
        // Critical (P6-11 batch 16): a first-sub-step wall hit leaves cursorX/cursorZ at the
        // previous position, so moved=false even though the solver had already advanced x/z into
        // the block and kept all velocity. Any blocked/stepped tick - and any position that
        // differs from the solver target - must be written back, otherwise the car drills into a
        // wall for one tick and then keeps skipping the clamp on every OVERLAPPING follow-up.
        boolean positionDiffers = Math.abs(groundMoveResult.x - nextX) > 1.0E-9
                || Math.abs(groundMoveResult.y - nextY) > 1.0E-9
                || Math.abs(groundMoveResult.z - nextZ) > 1.0E-9;
        if (groundMoveResult.moved || groundMoveResult.blocked || groundMoveResult.stepped
                || groundMoveResult.frozen || positionDiffers) {
            solver.resolveCollision(groundMoveResult.x, groundMoveResult.y, groundMoveResult.z,
                    groundMoveResult.blockedX ? 0.0 : 1.0, 1.0,
                    groundMoveResult.blockedZ ? 0.0 : 1.0, groundMoveResult.grounded);
        }
        double verticalSlamMps = SweptBlockCollision.verticalSlamMps(
                wasOnGround, solver.onGround() || groundMoveResult.grounded, previousVy);
        verticalSlamMps = GroundImpactRules.verticalSlamForDamage(true, config.stepHeight(),
                fallHeight, verticalSlamMps);
        double impactSpeedMps = SweptBlockCollision.impactSpeedMps(
                groundMoveResult.blocked, groundMoveResult.blockedSpeedMps, verticalSlamMps);
        if (!groundMoveResult.blocked && impactSpeedMps <= definition.collisionSafeSpeed()) {
            return;
        }
        runtime.collision().applyImpactDamage(level, impactSpeedMps, height);
    }

    /**
     * P6-13: authoritative water-intrusion test for a {@code GROUND} vehicle.
     *
     * <p>Vanilla {@code Entity#isInWater()} is not sufficient on a {@code noPhysics} proxy (fluid
     * updates can lag or be skipped for a gravity-less minecart), so the chassis is sampled
     * directly against real {@code FluidTags.WATER} fluid blocks in the server level. Rain has no
     * fluid block and can never trigger this path.</p>
     */
    boolean groundVehicleSubmerged(ServerLevel level) {
        VehicleDefinition definition = runtime.definition();
        VehiclePhysicsSolver solver = runtime.solver();
        GroundPhysicsConfig config = runtime.effectiveGroundPhysics();
        if (config == null || !(config.bodyLength() > 0f)) {
            return false;
        }
        waterSurfaceLevel = level;
        try {
            return GroundWaterProbe.isSubmerged(solver.x(), solver.y(), solver.z(),
                    Math.max(0.1f, definition.hitbox().width()), config.bodyLength(),
                    solver.yaw(), waterSurfaceProbe);
        } finally {
            waterSurfaceLevel = null;
        }
    }

    /** Reusable water-surface bridge for {@link GroundWaterProbe}; never allocates a lambda. */
    private double sampleWaterSurface(double x, double y, double z) {
        ServerLevel level = waterSurfaceLevel;
        if (level == null) {
            return Double.NaN;
        }
        waterSamplePos.set(Mth.floor(x), Mth.floor(y), Mth.floor(z));
        FluidState fluid = level.getFluidState(waterSamplePos);
        if (!fluid.is(FluidTags.WATER)) {
            return Double.NaN;
        }
        return waterSamplePos.getY() + fluid.getHeight(level, waterSamplePos);
    }

    /**
     * P6-13: waterlogged GROUND vehicle destruction feedback (D6: never delete, never drop items).
     *
     * <p>The authoritative health is zeroed through the solver, the horizontal velocity is cut so
     * the wreck cannot keep taxiing underwater, the instance is persisted as
     * {@code ACTIVE_DISABLED}, and the seated owner gets one localised action-bar warning plus
     * vanilla splash/smoke particles and an extinguish sound. The {@code health > 0} gate in the
     * caller guarantees this only runs once per damage event.</p>
     */
    void applyWaterDamage(ServerLevel level, ServerPlayer pilot) {
        VehiclePhysicsSolver solver = runtime.solver();
        float before = solver.health();
        if (!GroundWaterProbe.shouldDamage(true, before, true)) {
            return;
        }
        solver.setHealth(0f);
        solver.resolveCollision(solver.x(), solver.y(), solver.z(), 0.0, 1.0, 0.0,
                solver.onGround());
        runtime.instance().setHealth(0f);
        runtime.instance().setState(VehicleRuntime.waterDamageState());
        runtime.markDirty();
        if (pilot != null) {
            pilot.sendSystemMessage(Component.translatableWithFallback(
                    "flymetothemcoo.hint.water_damage",
                    "载具进水损坏，已失去动力").withStyle(ChatFormatting.RED), true);
        }
        double fx = solver.x();
        double fy = solver.y() + 0.4;
        double fz = solver.z();
        level.sendParticles(ParticleTypes.SPLASH, fx, fy, fz, 18, 0.6, 0.25, 0.6, 0.05);
        level.sendParticles(ParticleTypes.SMOKE, fx, fy + 0.3, fz, 10, 0.4, 0.25, 0.4, 0.02);
        level.playSound(null, fx, fy, fz, SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL,
                1.0f, 0.7f);
        LOGGER.info("event=physics.water_damage instance={} def={} pos={} {} {} healthBefore={}",
                runtime.instance().instanceId(), runtime.definition().id(), fx, solver.y(), fz,
                before);
    }
}
