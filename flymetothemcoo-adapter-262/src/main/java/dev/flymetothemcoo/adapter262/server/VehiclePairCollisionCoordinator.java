package dev.flymetothemcoo.adapter262.server;

import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import dev.flymetothemcoo.core.physics.VehicleObbCollider;
import dev.flymetothemcoo.core.runtime.FailureLogGate;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Server-authoritative vehicle↔vehicle collision pass.
 *
 * <p>Runs once per server tick after every {@link VehicleRuntime} has stepped and resolved its
 * block collisions. Grouped by level and broad-phase limited by world AABBs, it applies the
 * mass-ratio separation and low-elastic impulse from {@link VehicleObbCollider}, validates both
 * target poses against the block collision query, transfers a blocked side's share to the free
 * side, and reuses each runtime's existing impact damage path (safe-speed threshold, 10-tick
 * per-vehicle cooldown, vanilla sound/particles).</p>
 *
 * <p>Every object used here is preallocated per runtime or per coordinator; the tick path performs
 * no per-pair allocation. Failures are isolated per pair by {@link FailureLogGate}.</p>
 */
public final class VehiclePairCollisionCoordinator {
    private static final Logger LOGGER = LoggerFactory.getLogger(
            FlyMeToTheMcoo.MOD_ID + "/vehicle-collision");
    private static final FailureLogGate FAILURE_GATE = new FailureLogGate();
    private static final VehicleObbCollider.Contact CONTACT = new VehicleObbCollider.Contact();
    private static final VehicleObbCollider.Response RESPONSE = new VehicleObbCollider.Response();
    private static final SeparationPlan TRANSFER_PLAN = new SeparationPlan();
    private static final List<VehicleRuntime> SCRATCH = new ArrayList<>();

    private VehiclePairCollisionCoordinator() {
    }

    /** Entry point called from {@link VehicleRuntimeRegistry#tickServer}. */
    public static void tick(MinecraftServer server) {
        tick(server, ServerConfig.get().vehicleCollision());
    }

    /** Test seam: an explicitly disabled switch must never touch the server or runtimes. */
    static void tick(MinecraftServer server, boolean enabled) {
        if (!enabled) {
            SCRATCH.clear();
            return;
        }
        SCRATCH.clear();
        for (VehicleRuntime runtime : VehicleRuntimeRegistry.runtimes()) {
            if (!runtime.isRemoved() && runtime.proxy().level() instanceof ServerLevel) {
                runtime.updateCollisionObb();
                SCRATCH.add(runtime);
            }
        }
        int count = SCRATCH.size();
        if (count < 2) {
            finishContactFlags();
            return;
        }
        for (int first = 0; first < count; first++) {
            VehicleRuntime a = SCRATCH.get(first);
            for (int second = first + 1; second < count; second++) {
                VehicleRuntime b = SCRATCH.get(second);
                if (a.proxy().level() != b.proxy().level()) {
                    continue;
                }
                if (!a.collisionMovedThisTick() && !b.collisionMovedThisTick()
                        && !a.hadVehicleContactLastTick() && !b.hadVehicleContactLastTick()
                        && !a.collisionObb().broadPhaseOverlaps(b.collisionObb())) {
                    continue;
                }
                try {
                    resolvePair(a, b);
                } catch (VirtualMachineError error) {
                    throw error;
                } catch (RuntimeException failure) {
                    String key = a.instance().instanceId() + ":" + b.instance().instanceId();
                    if (FAILURE_GATE.markReported(key)) {
                        LOGGER.error("event=vehicle_collision.pair_failed a={} b={} action=skip_pair",
                                a.instance().instanceId(), b.instance().instanceId(), failure);
                    } else {
                        LOGGER.debug("event=vehicle_collision.pair_failed repeat=true a={} b={}",
                                a.instance().instanceId(), b.instance().instanceId());
                    }
                }
            }
        }
        finishContactFlags();
    }

    /** Releases retained runtime references when the server stops. */
    static void clear() {
        SCRATCH.clear();
    }

    private static void finishContactFlags() {
        for (VehicleRuntime runtime : SCRATCH) {
            runtime.finishVehicleCollisionTick();
        }
    }

    private static void resolvePair(VehicleRuntime a, VehicleRuntime b) {
        VehicleObbCollider.WorldObb obbA = a.collisionObb();
        VehicleObbCollider.WorldObb obbB = b.collisionObb();
        boolean horizontalOnly = a.definition().isGround() && b.definition().isGround();
        if (!VehicleObbCollider.test(obbA, obbB, horizontalOnly, CONTACT)) {
            return;
        }
        VehicleObbCollider.computeResponse(CONTACT, a.collisionMassKg(), b.collisionMassKg(),
                a.solver().vx(), a.solver().vy(), a.solver().vz(),
                b.solver().vx(), b.solver().vy(), b.solver().vz(), RESPONSE);

        double targetAX = a.solver().x() + RESPONSE.separationAX;
        double targetAY = a.solver().y() + RESPONSE.separationAY;
        double targetAZ = a.solver().z() + RESPONSE.separationAZ;
        double targetBX = b.solver().x() + RESPONSE.separationBX;
        double targetBY = b.solver().y() + RESPONSE.separationBY;
        double targetBZ = b.solver().z() + RESPONSE.separationBZ;
        ServerLevel level = (ServerLevel) a.proxy().level();
        boolean freeA = a.collision().isPoseFree(level, targetAX, targetAY, targetAZ);
        boolean freeB = b.collision().isPoseFree(level, targetBX, targetBY, targetBZ);
        SeparationPlan plan = planSeparationInto(TRANSFER_PLAN,
                CONTACT.normalX, CONTACT.normalY, CONTACT.normalZ,
                RESPONSE.separationAX, RESPONSE.separationAY, RESPONSE.separationAZ,
                RESPONSE.separationBX, RESPONSE.separationBY, RESPONSE.separationBZ,
                freeA, freeB);
        targetAX = a.solver().x() + plan.separationAX();
        targetAY = a.solver().y() + plan.separationAY();
        targetAZ = a.solver().z() + plan.separationAZ();
        targetBX = b.solver().x() + plan.separationBX();
        targetBY = b.solver().y() + plan.separationBY();
        targetBZ = b.solver().z() + plan.separationBZ();
        boolean blockedA = !freeA;
        boolean blockedB = !freeB;
        if (!blockedA && blockedB) {
            // B was blocked at its original target; the transferred A-share may now push it into
            // a wall further away. Re-validate the enlarged target before accepting it.
            if (!a.collision().isPoseFree(level, targetAX, targetAY, targetAZ)) {
                blockedA = true;
                plan = zeroSeparation();
                targetAX = a.solver().x();
                targetAY = a.solver().y();
                targetAZ = a.solver().z();
                targetBX = b.solver().x();
                targetBY = b.solver().y();
                targetBZ = b.solver().z();
            }
        } else if (blockedA && !blockedB) {
            if (!b.collision().isPoseFree(level, targetBX, targetBY, targetBZ)) {
                blockedB = true;
                plan = zeroSeparation();
                targetAX = a.solver().x();
                targetAY = a.solver().y();
                targetAZ = a.solver().z();
                targetBX = b.solver().x();
                targetBY = b.solver().y();
                targetBZ = b.solver().z();
            }
        }
        if (blockedA && blockedB) {
            plan = zeroSeparation();
            targetAX = a.solver().x();
            targetAY = a.solver().y();
            targetAZ = a.solver().z();
            targetBX = b.solver().x();
            targetBY = b.solver().y();
            targetBZ = b.solver().z();
        }

        double velocityAX = RESPONSE.velocityAX;
        double velocityAY = RESPONSE.velocityAY;
        double velocityAZ = RESPONSE.velocityAZ;
        double velocityBX = RESPONSE.velocityBX;
        double velocityBY = RESPONSE.velocityBY;
        double velocityBZ = RESPONSE.velocityBZ;
        if (blockedA && blockedB) {
            // Both vehicles are wedged: never push through a wall, just stop the normal closing
            // component so the pair stops grinding into each other.
            double normalA = velocityAX * CONTACT.normalX + velocityAY * CONTACT.normalY
                    + velocityAZ * CONTACT.normalZ;
            double normalB = velocityBX * CONTACT.normalX + velocityBY * CONTACT.normalY
                    + velocityBZ * CONTACT.normalZ;
            velocityAX -= CONTACT.normalX * normalA;
            velocityAY -= CONTACT.normalY * normalA;
            velocityAZ -= CONTACT.normalZ * normalA;
            velocityBX -= CONTACT.normalX * normalB;
            velocityBY -= CONTACT.normalY * normalB;
            velocityBZ -= CONTACT.normalZ * normalB;
        }

        a.solver().applyVehicleCollision(targetAX, targetAY, targetAZ,
                velocityAX, velocityAY, velocityAZ);
        b.solver().applyVehicleCollision(targetBX, targetBY, targetBZ,
                velocityBX, velocityBY, velocityBZ);
        a.afterVehicleCollision();
        b.afterVehicleCollision();
        a.updateCollisionObb();
        b.updateCollisionObb();
        a.markVehicleContactThisTick();
        b.markVehicleContactThisTick();

        if (RESPONSE.impactSpeedMps > 0.0) {
            a.collision().applyImpactDamage(level, RESPONSE.impactSpeedMps,
                    a.definition().hitbox().height());
            b.collision().applyImpactDamage(level, RESPONSE.impactSpeedMps,
                    b.definition().hitbox().height());
            a.syncInstance();
            b.syncInstance();
            // The runtime tick already passed for this server tick, so the collision damage above
            // must consume the destruction edge immediately. Otherwise a parked/unpiloted wreck
            // would never announce until (and unless) a later tick re-evaluates its health.
            a.handleVehicleCollisionDestruction();
            b.handleVehicleCollisionDestruction();
        }
    }

    /**
     * Wall-aware separation plan. When one side is blocked its share is transferred to the free
     * side, capped at {@link VehicleObbCollider#MAX_TRANSFERRED_SEPARATION}; when both sides are
     * blocked the plan is zero and the caller truncates the normal velocities instead.
     *
     * <p>{@code out} is the caller's reused scratch; the tick path passes
     * {@link #TRANSFER_PLAN} and never allocates here.</p>
     */
    static SeparationPlan planSeparationInto(SeparationPlan out,
                                             double nx, double ny, double nz,
                                             double separationAX, double separationAY,
                                             double separationAZ,
                                             double separationBX, double separationBY,
                                             double separationBZ,
                                             boolean freeA, boolean freeB) {
        if (freeA && freeB) {
            out.set(separationAX, separationAY, separationAZ,
                    separationBX, separationBY, separationBZ);
            return out;
        }
        if (!freeA && !freeB) {
            out.set(0.0, 0.0, 0.0, 0.0, 0.0, 0.0);
            return out;
        }
        double magnitudeA = -(separationAX * nx + separationAY * ny + separationAZ * nz);
        double magnitudeB = separationBX * nx + separationBY * ny + separationBZ * nz;
        double magnitude = Math.min(
                VehicleObbCollider.MAX_TRANSFERRED_SEPARATION,
                Math.max(0.0, magnitudeA) + Math.max(0.0, magnitudeB));
        if (!freeA) {
            out.set(0.0, 0.0, 0.0, nx * magnitude, ny * magnitude, nz * magnitude);
        } else {
            out.set(-nx * magnitude, -ny * magnitude, -nz * magnitude, 0.0, 0.0, 0.0);
        }
        return out;
    }

    /** Test-friendly allocation; production uses {@link #planSeparationInto} with a scratch. */
    private static SeparationPlan zeroSeparation() {
        TRANSFER_PLAN.set(0.0, 0.0, 0.0, 0.0, 0.0, 0.0);
        return TRANSFER_PLAN;
    }

    static SeparationPlan planSeparation(double nx, double ny, double nz,
                                         double separationAX, double separationAY,
                                         double separationAZ,
                                         double separationBX, double separationBY,
                                         double separationBZ,
                                         boolean freeA, boolean freeB) {
        return planSeparationInto(new SeparationPlan(), nx, ny, nz,
                separationAX, separationAY, separationAZ,
                separationBX, separationBY, separationBZ, freeA, freeB);
    }

    /** Mutable output of the wall-aware separation transfer; reused on the tick path. */
    static final class SeparationPlan {
        private double separationAX;
        private double separationAY;
        private double separationAZ;
        private double separationBX;
        private double separationBY;
        private double separationBZ;

        private void set(double ax, double ay, double az, double bx, double by, double bz) {
            separationAX = ax;
            separationAY = ay;
            separationAZ = az;
            separationBX = bx;
            separationBY = by;
            separationBZ = bz;
        }

        double separationAX() {
            return separationAX;
        }

        double separationAY() {
            return separationAY;
        }

        double separationAZ() {
            return separationAZ;
        }

        double separationBX() {
            return separationBX;
        }

        double separationBY() {
            return separationBY;
        }

        double separationBZ() {
            return separationBZ;
        }
    }
}
