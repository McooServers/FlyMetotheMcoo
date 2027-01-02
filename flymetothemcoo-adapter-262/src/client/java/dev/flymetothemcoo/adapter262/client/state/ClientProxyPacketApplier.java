package dev.flymetothemcoo.adapter262.client.state;

import dev.flymetothemcoo.adapter262.VehicleNetworking.ActuatorSync;
import dev.flymetothemcoo.adapter262.VehicleNetworking.DoorSync;
import dev.flymetothemcoo.adapter262.VehicleNetworking.GearSync;
import dev.flymetothemcoo.adapter262.VehicleNetworking.PropellerBlurSync;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyConfigPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyGroundTelemetryPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyTelemetryPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.RenderSync;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry.ClientProxyState;
import dev.flymetothemcoo.adapter262.proxy.EntityProxyAccess;
import dev.flymetothemcoo.api.AeroStatus;
import dev.flymetothemcoo.core.actuator.ActuatorConfig;
import dev.flymetothemcoo.core.actuator.ActuatorFlags;
import dev.flymetothemcoo.core.actuator.DoorAnimator;
import dev.flymetothemcoo.core.actuator.DoorConfig;
import dev.flymetothemcoo.core.actuator.LandingGearConfig;
import dev.flymetothemcoo.core.actuator.LightsConfig;
import dev.flymetothemcoo.core.physics.GroundStateSnapshot;
import dev.flymetothemcoo.core.net.VehiclePoseBuffer;
import dev.flymetothemcoo.core.render.PropellerBlurConfig;
import dev.flymetothemcoo.core.render.RenderConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.world.entity.Entity;

/**
 * Stateless application of S2C payloads to a tracked {@link ClientProxyState}: config conversion,
 * telemetry mirroring and per-tick actuator/visual smoothing. Extracted from
 * {@link ClientProxyStateRegistry} with identical field updates and allocation behaviour.
 */
final class ClientProxyPacketApplier {
    private ClientProxyPacketApplier() {
    }

    /** Pure config application seam; global entity/model bookkeeping stays in the registry. */
    static void applyConfig(ClientProxyState state, ProxyConfigPayload payload) {
        if (state.config != null && !state.config.trails().equals(payload.trails())) {
            state.wingWake = null;
        }
        state.config = payload;
        state.flightLimits = null;
        try {
            state.controlId = UUID.fromString(payload.instanceId());
        } catch (IllegalArgumentException invalid) {
            state.controlId = null;
        }
        state.actuatorConfig = toActuatorConfig(payload.actuators());
        state.renderConfig = toRenderConfig(payload.render());
        state.prevEnginePower = 0f;
        state.engineSpinUpStrength = 0f;
        state.engineSoundTimer = 0f;
        state.wasEngineActive = false;
    }

    /** Pure telemetry application seam shared by the network handler and regression tests. */
    static void applyTelemetry(ClientProxyState state, ProxyTelemetryPayload payload) {
        state.enginePower = payload.enginePower();
        state.engineTarget = payload.engineTarget();
        state.targetPressingX = payload.pressingX();
        state.targetPressingY = payload.pressingY();
        state.targetPressingZ = payload.pressingZ();
        state.vx = payload.vx();
        state.vy = payload.vy();
        state.vz = payload.vz();
        int serverTick = payload.serverTick();
        if (serverTick <= 0) {
            // Compatibility constructor (no authoritative stamp): keep a monotonic 10 Hz timeline.
            serverTick = state.poseBuffer.isInitialized()
                    ? state.poseBuffer.latestServerTick() + 2 : 1;
        }
        state.poseBuffer.push(serverTick, payload.x(), payload.y(), payload.z(),
                payload.vx(), payload.vy(), payload.vz(),
                payload.yaw(), payload.pitch(), payload.roll());
        syncPose(state);
        state.onGround = payload.onGround();
        state.afterburner = payload.afterburner();
        state.lowFuelAlert = payload.lowFuelAlert();
        state.lowHealthAlert = payload.lowHealthAlert();
        state.flightSimulator = payload.flightSimulator();
        int previousFlags = state.actuatorFlags;
        boolean firstActuatorSample = !state.actuatorInitialized;
        state.actuatorFlags = payload.actuatorFlags();
        if (firstActuatorSample) {
            snapActuatorProgress(state);
        } else {
            noteDoorDirectionChanges(state, previousFlags);
        }
        state.hasTelemetry = true;
        state.telemetryTick = ClientProxyStateRegistry.clientTick();
    }

    /** Pure ground-frame application seam shared by the network handler and regression tests. */
    static void applyGroundTelemetry(ClientProxyState state, ProxyGroundTelemetryPayload payload) {
        state.hasGroundTelemetry = true;
        state.groundTelemetryTick = ClientProxyStateRegistry.clientTick();
        state.groundBraking = payload.braking();
        state.groundHandbraking = payload.handbraking();
        state.groundReversing = payload.reversing();
        state.groundDrifting = payload.drifting();
        state.groundOnGround = payload.onGround();
        state.groundLaunchCharge = payload.launchCharge();
        state.groundTurnLeft = payload.turnLeft();
        state.groundTurnRight = payload.turnRight();
        state.groundHazard = payload.hazard();
        state.groundTelemetry.accept(new GroundStateSnapshot(
                payload.wheelSpinDeg(), payload.wheelSteerDeg(), payload.steeringWheelNorm(),
                payload.forwardSpeedMps(), payload.speedMps(), payload.driftAngleDeg(),
                payload.bodyPitchDynDeg(), payload.bodyRollDynDeg(),
                payload.suspensionFl(), payload.suspensionFr(), payload.suspensionRl(),
                payload.suspensionRr(), payload.braking(), payload.reversing(),
                payload.handbraking(), payload.drifting(), payload.onGround(),
                payload.launchCharge(), payload.turnLeft(), payload.turnRight(),
                payload.hazard()));
    }

    /**
     * Applies a fixed-wing aero snapshot or its explicit clear frame ({@code status == null}).
     * The arrival tick is stamped so the shared 10-tick freshness window matches the 10 Hz feed.
     */
    static void applyAeroTelemetry(ClientProxyState state, AeroStatus status) {
        state.aero = status;
        state.aeroTick = ClientProxyStateRegistry.clientTick();
    }

    /**
     * Mirrors the replay buffer's current/previous sample into the flat fields consumed by the
     * renderer, camera transform, trail, audio and input controllers. Runs once per client tick
     * (and once per packet) with no allocation.
     */
    static void syncPose(ClientProxyState state) {
        VehiclePoseBuffer buffer = state.poseBuffer;
        state.posInitialized = buffer.isInitialized();
        state.posX = buffer.posX();
        state.posY = buffer.posY();
        state.posZ = buffer.posZ();
        state.prevPosX = buffer.prevPosX();
        state.prevPosY = buffer.prevPosY();
        state.prevPosZ = buffer.prevPosZ();
        state.yaw = buffer.yaw();
        state.pitch = buffer.pitch();
        state.roll = buffer.roll();
        state.prevYaw = buffer.prevYaw();
        state.prevPitch = buffer.prevPitch();
        state.prevRoll = buffer.prevRoll();
    }

    /**
     * One client tick of the purely visual heave absorber. Only GROUND proxies with live ground
     * telemetry and a seeded replay pose participate; AIR vehicles reset the absorber.
     */
    static void updateGroundVisualSuspension(ClientProxyState state) {
        if (state.config == null || state.config.airplane()) {
            state.visualSuspension.reset();
            return;
        }
        if (!state.posInitialized || !state.hasGroundTelemetry
                || !state.groundTelemetry.isInitialized()) {
            return;
        }
        state.visualSuspension.update(state.posY, state.groundVisualProfile());
    }

    static void applyConfigToEntity(Entity entity, ProxyConfigPayload config) {
        EntityProxyAccess access = (EntityProxyAccess) entity;
        float eyeHeight = config.eyeHeight() > 0f ? config.eyeHeight() : config.hitboxHeight() * 0.85f;
        access.flyme$setCustomDimensions(config.hitboxWidth(), config.hitboxHeight(), eyeHeight, config.airplane());
        access.flyme$setSeatOffset(config.seatX(), config.seatY(), config.seatZ());
        entity.refreshDimensions();
        entity.blocksBuilding = true;
        entity.setNoGravity(true);
    }

    /** One-time conversion so render/tick paths never traverse the wire DTO. */
    static ActuatorConfig toActuatorConfig(ActuatorSync sync) {
        if (sync == null) {
            return ActuatorConfig.NONE;
        }
        List<DoorConfig> doors = new ArrayList<>(sync.doors().size());
        for (DoorSync door : sync.doors()) {
            if (door != null) {
                doors.add(door.toConfig());
            }
        }
        LightsConfig lights = new LightsConfig(sync.lights().enabled(),
                sync.lights().defaultOn(), "", sync.lights().lodDistance());
        GearSync gear = sync.landingGear();
        LandingGearConfig landingGear = new LandingGearConfig(gear.enabled(),
                gear.deployedByDefault(), gear.gearVariable(), gear.hatchVariable(),
                gear.moveTicks());
        return new ActuatorConfig(doors, lights, landingGear);
    }

    static RenderConfig toRenderConfig(RenderSync sync) {
        if (sync == null) {
            return RenderConfig.DEFAULT;
        }
        List<PropellerBlurConfig> blurs = new ArrayList<>(sync.propellerBlurs().size());
        for (PropellerBlurSync blur : sync.propellerBlurs()) {
            if (blur != null) {
                blurs.add(new PropellerBlurConfig(blur.bladeBone(), blur.blurBone(),
                        blur.blurStart(), blur.blurFull()));
            }
        }
        return new RenderConfig(sync.translucentParts(), blurs);
    }

    /**
     * Seeds animation progress from the first authoritative flag sample. Doors already open and
     * retracted gear therefore appear in their settled pose instead of replaying the transition.
     */
    static void snapActuatorProgress(ClientProxyState state) {
        state.actuatorInitialized = true;
        for (int i = 0; i < ActuatorFlags.DOOR_COUNT; i++) {
            float progress = state.isDoorOpen(i) ? 1f : 0f;
            state.doorProgress[i] = progress;
            state.prevDoorProgress[i] = progress;
        }
        state.gearAnimation.snap(state.gearDeployed());
        state.prevGearProgress = state.gearAnimation.gear;
        state.prevHatchProgress = state.gearAnimation.hatch;
        state.gearMoving = false;
    }

    /** Emits at most one opening/closing event per door when the authoritative bit flips. */
    static void noteDoorDirectionChanges(ClientProxyState state, int previousFlags) {
        for (int i = 0; i < ActuatorFlags.DOOR_COUNT; i++) {
            boolean wasOpen = ActuatorFlags.isDoorOpen(previousFlags, i);
            boolean isOpen = state.isDoorOpen(i);
            int direction = DoorAnimator.directionChange(wasOpen, isOpen, true);
            if (direction != DoorAnimator.NONE) {
                state.doorSoundEvents[i] = direction;
            }
        }
    }

    /** Per-tick smoothing; previous progress is preserved for partial-tick interpolation. */
    static void tickActuatorProgress(ClientProxyState state) {
        if (state.config == null) {
            // Wait for the authoritative config before advancing; otherwise an already-open door
            // would be forced back to 0 and replay its opening animation on first sight.
            return;
        }
        System.arraycopy(state.doorProgress, 0, state.prevDoorProgress, 0,
                ActuatorFlags.DOOR_COUNT);
        int doorCount = Math.min(ActuatorFlags.DOOR_COUNT, state.actuatorConfig.doorCount());
        for (int i = 0; i < doorCount; i++) {
            DoorConfig door = state.actuatorConfig.door(i);
            if (door != null) {
                state.doorProgress[i] = DoorAnimator.approach(state.doorProgress[i],
                        state.isDoorOpen(i), door.moveTicks());
            }
        }
        for (int i = doorCount; i < ActuatorFlags.DOOR_COUNT; i++) {
            state.doorProgress[i] = 0f;
        }
        state.prevGearProgress = state.gearAnimation.gear;
        state.prevHatchProgress = state.gearAnimation.hatch;
        LandingGearConfig gear = state.actuatorConfig.landingGear();
        if (gear.enabled()) {
            state.gearAnimation.advance(state.gearDeployed(), 1f / gear.moveTicks());
        }
        state.gearMoving = state.gearAnimation.moving;
    }
}
