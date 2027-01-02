package dev.flymetothemcoo.adapter262.server;

import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.physics.AirHitbox;
import dev.flymetothemcoo.core.physics.AirPhysicsSolver;
import dev.flymetothemcoo.core.physics.GroundImpactRules;
import dev.flymetothemcoo.core.physics.GroundPhysicsConfig;
import dev.flymetothemcoo.core.physics.GroundPhysicsSolver;
import dev.flymetothemcoo.core.physics.GroundStepResolver;
import dev.flymetothemcoo.core.physics.SweptBlockCollision;
import dev.flymetothemcoo.core.physics.VehiclePhysicsSolver;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Per-axis block collision clamp and impact-damage feedback for one {@link VehicleRuntime}.
 *
 * <p>Created once per runtime. The ground branch delegates to {@link VehicleGroundRuntime}'s
 * sub-stepped move resolver; the airborne branch keeps the original Stage-0/Stage-1 sweep and
 * step-up fallback. No collection or lambda is allocated on the tick path.</p>
 */
final class VehicleCollisionResolver {
    private static final Logger LOGGER = LoggerFactory.getLogger(
            FlyMeToTheMcoo.MOD_ID + "/physics");
    private static final int COLLISION_DAMAGE_COOLDOWN_TICKS = 10;

    private final VehicleRuntime runtime;
    private final VehicleCollisionQuery query = new VehicleCollisionQuery();
    private final SweptBlockCollision.Result collisionResult = new SweptBlockCollision.Result();
    private final AirHitbox previousBox = new AirHitbox();
    private final AirHitbox currentBox = new AirHitbox();
    private final GroundStepResolver.Result stepResult = new GroundStepResolver.Result();
    private int collisionDamageCooldownTicks;

    VehicleCollisionResolver(VehicleRuntime runtime) {
        this.runtime = runtime;
    }

    VehicleCollisionQuery query() {
        return query;
    }

    void tickCooldowns() {
        if (collisionDamageCooldownTicks > 0) {
            collisionDamageCooldownTicks--;
        }
    }

    /**
     * Tests whether the proxy body box at a candidate feet position is clear of every block.
     * Used by the pair coordinator before accepting a vehicle↔vehicle separation so a car is
     * never pushed into a wall, a cliff face or the ground.
     */
    boolean isPoseFree(ServerLevel level, double x, double y, double z) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            return false;
        }
        var hitbox = runtime.definition().hitbox();
        float width = Math.max(0.1f, hitbox.width());
        float height = Math.max(0.1f, hitbox.height());
        if (runtime.definition().isAir()) {
            var solver = runtime.solver();
            if (y > solver.maxAltitudeY()) {
                return false;
            }
            currentBox.update(height, solver.yaw(), solver.pitch(), solver.roll());
            x += currentBox.x;
            y += currentBox.y;
            z += currentBox.z;
        }
        double half = Math.max(SweptBlockCollision.MIN_HALF_WIDTH,
                width * 0.5 - SweptBlockCollision.BODY_DEFLATE);
        double topOffset = Math.max(SweptBlockCollision.MIN_BODY_TOP,
                height - SweptBlockCollision.BODY_DEFLATE);
        double bottom = y + SweptBlockCollision.BODY_LIFT;
        double top = y + topOffset;
        query.setLevel(level);
        query.prepare(x - half, bottom, z - half, x + half, top, z + half);
        return query.isFree(x - half, bottom, z - half, x + half, top, z + half);
    }

    /**
     * Per-axis block collision clamp for the authoritative kinematics.
     *
     * <p>The body box is lifted 0.15 above the feet and deflated by 0.05 so flat-ground taxiing
     * never produces false wall hits. Each axis is tested separately against the real level
     * collision shape, so a vehicle slides along walls and ceilings instead of clipping through a
     * mountain or getting permanently stuck.</p>
     *
     * <p>Stage 0 skips the vanilla block scan entirely when every covered chunk section is air or
     * every covered column is more than two blocks below the swept body. Stage 1 first lets an
     * already-overlapping body slide out (the normal grounded state), then probes the swept union
     * once; the exact per-axis probes only run when that union really intersects a block. A clear
     * sweep still falls through to the {@code verticalSlamMps} damage path.</p>
     */
    void resolve(ServerLevel level, double previousX, double previousY, double previousZ,
                 float previousYaw, float previousPitch, float previousRoll,
                 double previousVy, boolean wasOnGround, double fallHeight) {
        VehicleDefinition definition = runtime.definition();
        VehiclePhysicsSolver solver = runtime.solver();
        GroundPhysicsConfig ground = runtime.effectiveGroundPhysics();
        double nextX = solver.x();
        double nextY = solver.y();
        double nextZ = solver.z();
        var hitbox = definition.hitbox();
        float width = Math.max(0.1f, hitbox.width());
        float height = Math.max(0.1f, hitbox.height());
        query.setLevel(level);
        runtime.ground().setCollisionLevel(level);
        if (definition.isGround() && ground != null) {
            // GROUND owns the sub-stepped move resolver, including step-ups and impact damage.
            runtime.ground().resolveGroundMove(level, previousX, previousY, previousZ,
                    previousYaw, previousVy, wasOnGround, fallHeight, nextX, nextY, nextZ,
                    width, height);
            return;
        }
        // Legacy swept/step fallback: reachable in production only by AIR definitions. Every
        // constructed GROUND definition carries a non-null ground config and returned above;
        // the isGround() guards below stay as a defensive no-regression path for definitions
        // built without effective ground physics.
        boolean profiled = VehicleRuntimeProfiler.enabled();
        long collisionStart = profiled ? System.nanoTime() : 0L;
        if (definition.isAir()) {
            previousBox.update(height, previousYaw, previousPitch, previousRoll);
            sweepAir(solver, previousX, previousY, previousZ, width, height);
            if (collisionResult.blockedY && collisionResult.resolvedY > solver.maxAltitudeY()
                    && solver instanceof AirPhysicsSolver air) {
                // A ledge outside the centre column can stop the feet. Retest the
                // translation at the last valid attitude so the box clears the ledge.
                air.rejectRotation();
                sweepAir(solver, previousX, previousY, previousZ, width, height);
            }
        } else {
            SweptBlockCollision.resolve(query, query,
                    previousX, previousY, previousZ, nextX, nextY, nextZ,
                    width, height, solver.onGround(), collisionResult);
        }
        if (profiled) {
            VehicleRuntimeProfiler.recordCollision(collisionResult.outcome,
                    System.nanoTime() - collisionStart, collisionResult.blockedX,
                    collisionResult.blockedY, collisionResult.blockedZ);
        }
        boolean horizontalMove = Math.abs(nextX - previousX) + Math.abs(nextZ - previousZ) > 1.0E-7;
        boolean steppedObstacle = collisionResult.outcome == SweptBlockCollision.OUTCOME_BLOCKED
                && (collisionResult.blockedX || collisionResult.blockedZ);
        // Issue 5b: a vehicle standing on a 0.5 step starts the tick already overlapping the
        // adjacent full block's side (body bottom = 0.65 < block top 1.0). The swept resolver
        // correctly reports OVERLAPPING and never reaches the step resolver, so the 0.5→1.0 rung
        // was impossible. Vanilla Entity#move offers the step-up on the same collision; do the
        // same here. A too-tall wall still fails GroundStepResolver's raised clearance check.
        boolean overlapStep = collisionResult.outcome == SweptBlockCollision.OUTCOME_OVERLAPPING
                && horizontalMove;
        if ((steppedObstacle || overlapStep)
                && definition.isGround()
                && ground != null
                && ground.stepHeight() > 0f
                && (solver.onGround() || wasOnGround)) {
            GroundStepResolver.resolve(query, runtime.ground().stepSurfaceProbe(),
                    previousX, nextY, previousZ, nextX, nextZ, width, height,
                    ground.stepHeight(), ground.climbSpeed(), stepResult);
            if (stepResult.allowed) {
                if (solver instanceof GroundPhysicsSolver groundSolver) {
                    // Vanilla-style authoritative snap: leaving the obstacle's side box in the
                    // same tick avoids the next tick's overlap escape pushing the vehicle back
                    // before a 1.0-block climb can finish. Client Y interpolation stays smooth.
                    groundSolver.snapToStepTop(stepResult.stepTopY);
                }
                solver.resolveCollision(stepResult.nextX, stepResult.stepTopY, stepResult.nextZ,
                        1.0, 1.0, 1.0, true);
                return;
            }
        }
        if (collisionResult.outcome == SweptBlockCollision.OUTCOME_NO_MOVE
                || collisionResult.outcome == SweptBlockCollision.OUTCOME_OVERLAPPING) {
            return;
        }
        boolean blocked = collisionResult.outcome == SweptBlockCollision.OUTCOME_BLOCKED;
        double verticalSlamMps = SweptBlockCollision.verticalSlamMps(
                wasOnGround, solver.onGround(), previousVy);
        if (definition.isGround() && ground != null) {
            // A curb, half slab or short ledge landing must never hurt (issue 5a). Real cliffs
            // keep their terminal slam, and horizontal wall impacts still use the pack's
            // collision_safe_speed.
            verticalSlamMps = GroundImpactRules.verticalSlamForDamage(true,
                    ground.stepHeight(), fallHeight, verticalSlamMps);
        }
        double impactSpeedMps = SweptBlockCollision.impactSpeedMps(
                blocked, collisionResult.blockedSpeedMps, verticalSlamMps);
        if (!blocked && impactSpeedMps <= definition.collisionSafeSpeed()) {
            return;
        }
        if (blocked) {
            solver.resolveCollision(collisionResult.resolvedX, collisionResult.resolvedY,
                    collisionResult.resolvedZ,
                    collisionResult.blockedX ? 0.0 : 1.0,
                    collisionResult.blockedY ? 0.0 : 1.0,
                    collisionResult.blockedZ ? 0.0 : 1.0,
                    collisionResult.grounded);
        }
        if (impactSpeedMps <= definition.collisionSafeSpeed()
                || collisionDamageCooldownTicks > 0) {
            return;
        }
        applyImpactDamage(level, impactSpeedMps, height);
    }

    /** Sweep box feet even for an in-place roll, then return to model-origin coordinates. */
    private void sweepAir(VehiclePhysicsSolver solver, double previousX, double previousY,
                          double previousZ, float width, float height) {
        currentBox.update(height, solver.yaw(), solver.pitch(), solver.roll());
        SweptBlockCollision.resolve(query, query,
                previousX + previousBox.x, previousY + previousBox.y, previousZ + previousBox.z,
                solver.x() + currentBox.x, solver.y() + currentBox.y, solver.z() + currentBox.z,
                width, height, solver.onGround(), collisionResult);
        collisionResult.resolvedX -= currentBox.x;
        collisionResult.resolvedY -= currentBox.y;
        collisionResult.resolvedZ -= currentBox.z;
    }

    /** Applies health loss, cooldown and crash feedback for a validated impact speed. */
    void applyImpactDamage(ServerLevel level, double impactSpeedMps, float height) {
        VehicleDefinition definition = runtime.definition();
        VehiclePhysicsSolver solver = runtime.solver();
        if (impactSpeedMps <= definition.collisionSafeSpeed()
                || collisionDamageCooldownTicks > 0) {
            return;
        }
        float damage = VehicleDefinition.computeCollisionDamage(impactSpeedMps,
                definition.collisionSafeSpeed(), definition.collisionDamageScale());
        if (damage <= 0f) {
            return;
        }
        float applied = solver.applyDamage(damage);
        if (applied <= 0f) {
            return;
        }
        collisionDamageCooldownTicks = COLLISION_DAMAGE_COOLDOWN_TICKS;
        runtime.markDirty();
        var proxy = runtime.proxy();
        double fx = proxy.getX();
        double fy = proxy.getY() + height * 0.5;
        double fz = proxy.getZ();
        level.playSound(null, fx, fy, fz, SoundEvents.WOOD_BREAK, SoundSource.NEUTRAL, 0.8f, 0.9f);
        level.sendParticles(ParticleTypes.CRIT, fx, fy, fz, 6, 0.2, 0.2, 0.2, 0.02);
        LOGGER.info(
                "event=physics.collision_damage instance={} def={} speedMps={} safeSpeed={} "
                        + "damage={} health={}",
                runtime.instance().instanceId(), definition.id(), impactSpeedMps,
                definition.collisionSafeSpeed(), applied, solver.health());
    }
}
