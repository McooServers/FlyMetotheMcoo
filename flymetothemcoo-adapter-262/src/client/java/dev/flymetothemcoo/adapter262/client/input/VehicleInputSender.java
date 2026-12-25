package dev.flymetothemcoo.adapter262.client.input;

import dev.flymetothemcoo.adapter262.DevHooks;
import dev.flymetothemcoo.adapter262.VehicleNetworking;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ActuatorActionPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.HudPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyConfigPayload;
import dev.flymetothemcoo.adapter262.client.camera.MouseFlight;
import dev.flymetothemcoo.adapter262.client.compat.GroundControlProviderBridge;
import dev.flymetothemcoo.adapter262.client.compat.GroundControlProviderBridge.GroundControlSample;
import dev.flymetothemcoo.adapter262.client.compat.McooFlightSimCompat;
import dev.flymetothemcoo.adapter262.client.config.ClientSettings;
import dev.flymetothemcoo.adapter262.client.hud.VehicleHudState;
import dev.flymetothemcoo.adapter262.client.net.ClientHandshake;
import dev.flymetothemcoo.adapter262.client.net.T5TrafficProbe;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry.ClientProxyState;
import dev.flymetothemcoo.api.AdvancedVehicleInputSink;
import dev.flymetothemcoo.api.FlightControlCapabilities;
import dev.flymetothemcoo.api.FlightSimContext;
import dev.flymetothemcoo.api.FlyMeApi;
import dev.flymetothemcoo.api.GroundControlContext;
import dev.flymetothemcoo.api.VehicleInputSink;
import dev.flymetothemcoo.core.ProxyTags;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.input.GroundControlMapper;
import dev.flymetothemcoo.core.physics.AdvancedControls;
import java.util.Optional;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Sends one control sample per client tick (20 Hz) while riding an owned proxy, blending
 * manual keyboard axes with {@link MouseFlight} steering when no provider committed input.
 * The channels share the same sequence and never transmit a position or attitude.
 */
public final class VehicleInputSender {
    private static final SampleSink SAMPLE_SINK = new SampleSink();
    private static final VehicleInputSink SIMPLE_SINK = SAMPLE_SINK::set;
    private static final RoutingState ROUTING = new RoutingState();
    /** Dedicated request sequence for the appearance hot keys (the replay window is global). */
    private static int appearanceRequestSequence = (int) (System.nanoTime() & 0x3FFFFFFF);

    /** Per-connection routing state, extracted so sequence/reset contracts are unit-testable. */
    static final class RoutingState {
        private int sequence;
        private int lastProxyId;
        private Boolean sentWheelSteering;

        int nextSequence() {
            return sequence++;
        }

        boolean vehicleChanged(int proxyId) {
            boolean changed = lastProxyId != proxyId;
            lastProxyId = proxyId;
            return changed;
        }

        boolean needsWheelSteeringSync(boolean wheels) {
            return sentWheelSteering == null || sentWheelSteering != wheels;
        }

        void markWheelSteeringSent(boolean wheels) {
            sentWheelSteering = wheels;
        }

        void resetTransient() {
            lastProxyId = 0;
            sentWheelSteering = null;
        }

        int sequence() {
            return sequence;
        }

        int lastProxyId() {
            return lastProxyId;
        }

        Boolean sentWheelSteering() {
            return sentWheelSteering;
        }
    }

    private VehicleInputSender() {
    }

    public static void tick(Minecraft minecraft) {
        handleAppearanceKeys(minecraft);
        Entity vehicle = pilotVehicle(minecraft);
        if (vehicle == null) {
            ROUTING.resetTransient();
            McooFlightSimCompat.reset();
            GroundControlProviderBridge.reset();
            VehicleHudState.clear();
            MouseFlight.syncCameraOverride(minecraft);
            return;
        }
        boolean wheels = ClientSettings.get().wheelSteering();
        if (ROUTING.needsWheelSteeringSync(wheels)
                && ClientPlayNetworking.canSend(VehicleNetworking.WheelSteeringPayload.TYPE)) {
            ClientPlayNetworking.send(new VehicleNetworking.WheelSteeringPayload(wheels));
            ROUTING.markWheelSteeringSent(wheels);
        }
        if (ROUTING.vehicleChanged(vehicle.getId())) {
            McooFlightSimCompat.reset();
            GroundControlProviderBridge.reset();
        }
        boolean autoDrive = DevHooks.flag("flymetothemcoo.autodrive");
        ClientProxyState state = ClientProxyStateRegistry.get(vehicle);
        if (isGroundVehicle(state)) {
            // Ground packs use W for throttle, Space for the foot brake, S for brake/reverse and
            // Shift for the dedicated drift handbrake. MouseFlight never owns the mouse on a
            // ground vehicle, so the player keeps a free look camera while A/D steer.
            MouseFlight.syncCameraOverride(minecraft);
            sampleGround(minecraft, vehicle, state, autoDrive);
            T5TrafficProbe.onInputSent();
            return;
        }
        boolean spaceship = state != null && state.flightParams != null && isSpaceship(state.flightParams);
        boolean spaceshipControl = spaceship && state.controlId != null
                && axesAvailable(state.flightParams, true, spaceshipChannel());
        boolean providerAllowed = !autoDrive && supportsProvider(state);
        boolean claimed = false;
        if (providerAllowed && FlyMeApi.hasRegisteredFlightSimProvider()) {
            boolean live = state.hasLiveProfile();
            boolean axes = live && axesAvailable(state.flightParams, axesChannel(), spaceshipControl);
            claimed = McooFlightSimCompat.sampleForControlChannel(
                    buildContext(minecraft, vehicle, state.config, state),
                    axes ? SAMPLE_SINK : SIMPLE_SINK, live, spaceshipControl);
        } else {
            McooFlightSimCompat.reset();
        }
        MouseFlight.syncCameraOverride(minecraft);
        if (!claimed) {
            sampleNative(vehicle, autoDrive, spaceship, spaceshipControl, providerAllowed);
        }
        if (SAMPLE_SINK.advanced) {
            var axes = new VehicleNetworking.ControlAxesPayload(ROUTING.nextSequence(),
                    state.controlId, SAMPLE_SINK.throttle, SAMPLE_SINK.horizontal,
                    SAMPLE_SINK.pitch, SAMPLE_SINK.roll, SAMPLE_SINK.brake);
            if (SAMPLE_SINK.spaceship) {
                var frame = new VehicleNetworking.ControlSpaceshipAxesPayload(axes,
                        SAMPLE_SINK.longitudinal, SAMPLE_SINK.lateral, SAMPLE_SINK.spaceshipBody);
                if (SAMPLE_SINK.program != null && SAMPLE_SINK.program.phase() != dev.flymetothemcoo.api.ShipProgram.Phase.IDLE
                        && ClientPlayNetworking.canSend(VehicleNetworking.ProgramControl.TYPE)) {
                    ClientPlayNetworking.send(new VehicleNetworking.ProgramControl(frame,SAMPLE_SINK.boost,SAMPLE_SINK.program));
                } else if (SAMPLE_SINK.boost && ClientPlayNetworking.canSend(VehicleNetworking.ShipBoostPayload.TYPE)) {
                    ClientPlayNetworking.send(new VehicleNetworking.ShipBoostPayload(frame));
                } else if (SAMPLE_SINK.coast && !SAMPLE_SINK.boost && SAMPLE_SINK.spaceshipBody
                        && SAMPLE_SINK.throttle == 0 && SAMPLE_SINK.longitudinal == 0 && SAMPLE_SINK.lateral == 0
                        && ClientPlayNetworking.canSend(VehicleNetworking.ShipCoastPayload.TYPE)) {
                    ClientPlayNetworking.send(new VehicleNetworking.ShipCoastPayload(frame));
                } else ClientPlayNetworking.send(frame);
            } else if (SAMPLE_SINK.rotor && rotorChannel()
                    && VehicleDefinition.FLIGHT_PROFILE_HELICOPTER.equals(state.flightParams.flightProfile())) {
                if (SAMPLE_SINK.absolute && ClientPlayNetworking.canSend(VehicleNetworking.CollectiveControl.TYPE))
                    ClientPlayNetworking.send(new VehicleNetworking.CollectiveControl(axes));
                else ClientPlayNetworking.send(new VehicleNetworking.ControlRotorAxesPayload(axes, SAMPLE_SINK.lateral));
            } else {
                ClientPlayNetworking.send(axes);
            }
        } else {
            ClientPlayNetworking.send(new VehicleNetworking.ControlPayload(ROUTING.nextSequence(),
                    SAMPLE_SINK.throttle, SAMPLE_SINK.horizontal, SAMPLE_SINK.pitch, SAMPLE_SINK.brake));
        }
        T5TrafficProbe.onInputSent();
    }

    /**
     * Consumes the ambient-light and smoke hot keys even when no vehicle is ridden, so the click
     * queue never leaks into a later mount. A frame is only sent while seated in an owned proxy
     * with an operational handshake; the server remains the authority for the actual toggle.
     */
    private static void handleAppearanceKeys(Minecraft minecraft) {
        boolean accepts = minecraft != null && minecraft.gui != null
                && minecraft.gui.screen() == null && minecraft.isWindowActive();
        while (VehicleKeyBindings.TOGGLE_AMBIENT_LIGHT_KEY.consumeClick()) {
            if (accepts) {
                sendAppearanceToggle(minecraft, ActuatorActionPayload.ACTION_TOGGLE_AMBIENT);
            }
        }
        while (VehicleKeyBindings.TOGGLE_SMOKE_KEY.consumeClick()) {
            if (accepts) {
                sendAppearanceToggle(minecraft, ActuatorActionPayload.ACTION_TOGGLE_SMOKE);
            }
        }
    }

    /**
     * Sends one server-authoritative appearance hot-toggle.
     *
     * <p>Returns {@code true} only when the local player is seated in an owned managed proxy with
     * an operational handshake, the request matches the synced vehicle type (GROUND ambient /
     * AIR smoke) and the {@code v4} actuator channel is available. The server still validates
     * ownership, type, state and rate limits independently.</p>
     *
     * @param minecraft client instance
     * @param action    {@link ActuatorActionPayload#ACTION_TOGGLE_AMBIENT} or
     *                  {@link ActuatorActionPayload#ACTION_TOGGLE_SMOKE}
     * @return {@code true} when the request was handed to the network layer
     * @since 1.10
     */
    public static boolean sendAppearanceToggle(Minecraft minecraft, int action) {
        if (minecraft == null) {
            return false;
        }
        if (action != ActuatorActionPayload.ACTION_TOGGLE_AMBIENT
                && action != ActuatorActionPayload.ACTION_TOGGLE_SMOKE) {
            return false;
        }
        Entity vehicle = pilotVehicle(minecraft);
        if (vehicle == null) {
            return false;
        }
        ClientProxyState state = ClientProxyStateRegistry.get(vehicle);
        if (state == null || state.config == null
                || !ClientHandshake.isOperational()
                || !ClientPlayNetworking.canSend(ActuatorActionPayload.TYPE)) {
            return false;
        }
        if (minecraft.player == null || state.ownerId == null
                || !state.ownerId.equals(minecraft.player.getUUID())) {
            return false;
        }
        boolean ambientAction = action == ActuatorActionPayload.ACTION_TOGGLE_AMBIENT;
        if (ambientAction == state.config.airplane()) {
            return false;
        }
        appearanceRequestSequence = (appearanceRequestSequence + 1) & 0x3FFFFFFF;
        ClientPlayNetworking.send(new ActuatorActionPayload(state.config.entityId(), action, -1,
                appearanceRequestSequence));
        return true;
    }

    /**
     * Requests a server-authoritative toggle of the current GROUND vehicle's ambient light.
     *
     * @param minecraft client instance
     * @return {@code true} when the request was handed to the network layer
     * @since 1.10
     */
    public static boolean toggleCurrentAmbientLight(Minecraft minecraft) {
        return sendAppearanceToggle(minecraft, ActuatorActionPayload.ACTION_TOGGLE_AMBIENT);
    }

    /**
     * Requests a server-authoritative toggle of the current AIR vehicle's smoke trail.
     *
     * @param minecraft client instance
     * @return {@code true} when the request was handed to the network layer
     * @since 1.10
     */
    public static boolean toggleCurrentSmokeTrail(Minecraft minecraft) {
        return sendAppearanceToggle(minecraft, ActuatorActionPayload.ACTION_TOGGLE_SMOKE);
    }

    static Entity pilotVehicle(Minecraft client) {        LocalPlayer player = client.player;
        Entity vehicle = player == null ? null : player.getVehicle();
        return vehicle != null && !vehicle.isRemoved() && vehicle.level() == client.level
                && vehicle.getFirstPassenger() == player && isProxy(vehicle)
                && ClientHandshake.isOperational()
                && (ClientPlayNetworking.canSend(VehicleNetworking.ControlPayload.TYPE)
                || ClientPlayNetworking.canSend(VehicleNetworking.ControlGroundPayload.TYPE))
                ? vehicle : null;
    }

    /** True when the synced config describes a {@link VehicleType.GROUND} proxy. */
    public static boolean isGroundVehicle(ClientProxyState state) {
        return state != null && state.config != null && !state.config.airplane();
    }

    /**
     * Samples the ground key set and sends the dedicated ground frame. If the server predates the
     * channel the legacy {@code control} payload is used instead; the handbrake bit is then
     * unavailable, matching the documented backward-compatible fallback.
     *
     * <p>Pressing {@code Left Shift} also marks the frame as a drift request (when the optional
     * v4 drift channel is available), so the server's dynamic rear-axle model engages for native
     * keyboard drivers instead of treating the handbrake as a plain decelerator.</p>
     */
    private static void sampleGroundNative(ClientProxyState state, boolean autoDrive) {
        GroundControlMapper.Controls controls = autoDrive
                ? new GroundControlMapper.Controls(1f, 0f, false, false)
                : GroundControlMapper.map(
                        VehicleKeyBindings.PITCH_DOWN_KEY.isDown(),
                        VehicleKeyBindings.THROTTLE_UP_KEY.isDown(),
                        VehicleKeyBindings.PITCH_UP_KEY.isDown(),
                        VehicleKeyBindings.STEER_LEFT_KEY.isDown(),
                        VehicleKeyBindings.STEER_RIGHT_KEY.isDown(),
                        VehicleKeyBindings.THROTTLE_DOWN_KEY.isDown());
        recordLocalGroundSteer(state, controls.steer());
        sendGroundControls(state, controls.throttle(), controls.steer(), controls.brake(),
                controls.handbrake(), controls.handbrake());
    }

    /**
     * Ground-provider front end. A successfully committed provider sample replaces the keyboard
     * axes for this tick; otherwise the original {@link GroundControlMapper} path runs unchanged.
     */
    private static void sampleGround(Minecraft minecraft, Entity vehicle, ClientProxyState state,
                                     boolean autoDrive) {
        GroundControlSample sample = GroundControlSample.none();
        if (!autoDrive && state.hasLiveTelemetry() && FlyMeApi.hasRegisteredGroundControlProvider()) {
            sample = GroundControlProviderBridge.sample(
                    buildGroundContext(minecraft, vehicle, state), state.controlId != null
                            && ClientPlayNetworking.canSend(VehicleNetworking.DriftPayload.TYPE),
                    ClientPlayNetworking.canSend(VehicleNetworking.PedalPayload.TYPE));
        } else {
            GroundControlProviderBridge.reset();
        }
        if (!sample.claimed()) {
            state.groundProviderRevving = false;
            sampleGroundNative(state, autoDrive);
            return;
        }
        state.groundProviderRevving = sample.revving();
        // A third-party provider owns the rack for this tick; the local visual lead would fight it.
        clearLocalGroundSteer(state);
        if (sample.horn() && ClientPlayNetworking.canSend(VehicleNetworking.HornPayload.TYPE)) {
            ClientPlayNetworking.send(new VehicleNetworking.HornPayload(ROUTING.nextSequence()));
        }
        if (GroundControlProviderBridge.driftRequested()) {
            var frame = new VehicleNetworking.ControlGroundPayload(ROUTING.nextSequence(), state.controlId,
                    sample.throttle(), sample.steer(), sample.brake(), sample.handbrake());
            float pressure = GroundControlProviderBridge.brakePressure();
            if (pressure > 0) ClientPlayNetworking.send(new VehicleNetworking.PedalPayload(frame, pressure));
            else ClientPlayNetworking.send(new VehicleNetworking.DriftPayload(frame));
        } else {
            sendGroundControls(state, sample.throttle(), sample.steer(), sample.brake(), sample.handbrake(),
                    false);
        }
    }

    /**
     * Records the native keyboard steer request for this tick. It is a local visual feed-forward
     * channel only: the authoritative server still receives the same control payload and decides
     * the real rack, and a stale sample expires after one tick.
     */
    private static void recordLocalGroundSteer(ClientProxyState state, float steer) {
        if (state == null) {
            return;
        }
        state.localGroundSteer = Float.isFinite(steer) ? Math.max(-1f, Math.min(1f, steer)) : 0f;
        state.localGroundSteerTick = ClientProxyStateRegistry.clientTick();
    }

    /** Third-party provider takeover: stop leading the visuals with a keyboard-era request. */
    private static void clearLocalGroundSteer(ClientProxyState state) {
        if (state == null) {
            return;
        }
        state.localGroundSteer = 0f;
        state.localGroundSteerTick = -1000;
    }

    private static void sendGroundControls(ClientProxyState state, float throttle, float steer,
                                           boolean brake, boolean handbrake, boolean driftRequest) {
        if (state != null) {
            // Exact local request for the automatic rev scheduler; the authoritative engine target
            // decays too slowly to distinguish a lift from a deliberate throttle re-application.
            state.localThrottle = throttle;
        }
        var frame = new VehicleNetworking.ControlGroundPayload(
                ROUTING.nextSequence(),
                state == null ? null : state.controlId, throttle, steer, brake, handbrake);
        if (ClientPlayNetworking.canSend(VehicleNetworking.ControlGroundPayload.TYPE)) {
            if (driftRequest && ClientPlayNetworking.canSend(VehicleNetworking.DriftPayload.TYPE)) {
                ClientPlayNetworking.send(new VehicleNetworking.DriftPayload(frame));
            } else {
                ClientPlayNetworking.send(frame);
            }
        } else {
            ClientPlayNetworking.send(new VehicleNetworking.ControlPayload(frame.seq(),
                    throttle, steer, 0f, brake));
        }
    }

    /** Builds the read-only API context from the same smoothed fields the renderer uses. */
    private static GroundControlContext buildGroundContext(Minecraft minecraft, Entity vehicle,
                                                           ClientProxyState state) {
        HudPayload hud = VehicleHudState.payload();
        float fuel = hud == null ? 0f : hud.fuel();
        float maxFuel = hud == null ? 0f : hud.maxFuel();
        float health = hud == null ? 0f : hud.health();
        float maxHealth = hud == null ? 0f : hud.maxHealth();
        float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        var ground = state.groundTelemetry;
        String profile = state.groundConfig == null ? "" : state.groundConfig.groundProfile();
        return new GroundControlContext(
                state.config.instanceId(), state.config.definitionId(), profile,
                vehicle.getX(), vehicle.getY(), vehicle.getZ(), state.vx, state.vy, state.vz,
                state.yaw(partialTick), state.pitch(partialTick), state.roll(partialTick),
                ground.forwardSpeedMps(partialTick), ground.driftAngleDeg(partialTick),
                ground.steeringWheelNorm(partialTick), state.groundOnGround, state.groundBraking,
                state.groundReversing, state.groundHandbraking, state.groundDrifting,
                state.groundTurnLeft, state.groundTurnRight, state.groundHazard,
                ground.launchCharge(partialTick), fuel, maxFuel, health, maxHealth,
                hud != null && hud.powered(), state.lightsOn());
    }

    static boolean supportsProvider(ClientProxyState state) {
        return state != null && state.config != null && state.hasLiveTelemetry()
                && state.config.airplane() && state.config.flightSimulatorSupported();
    }

    /** Pure routing decision for native mouse steering; ground/spaceship/autodrive use key axes. */
    static boolean useMouseFlightForInput(boolean ground, boolean spaceship, boolean autoDrive) {
        return !ground && !spaceship && !autoDrive;
    }

    private static boolean axesChannel() {
        return ClientHandshake.controlAxesNegotiated()
                && ClientPlayNetworking.canSend(VehicleNetworking.ControlAxesPayload.TYPE);
    }

    private static boolean rotorChannel() {
        return ClientHandshake.rotorAxesNegotiated()
                && ClientPlayNetworking.canSend(VehicleNetworking.ControlRotorAxesPayload.TYPE);
    }

    private static boolean spaceshipChannel() {
        return ClientHandshake.spaceshipAxesNegotiated()
                && ClientPlayNetworking.canSend(VehicleNetworking.ControlSpaceshipAxesPayload.TYPE);
    }

    static boolean isSpaceship(VehicleNetworking.ProxyFlightParamsPayload params) {
        return VehicleDefinition.FLIGHT_PROFILE_SPACESHIP.equals(params.flightProfile());
    }

    private static boolean axesAvailable(VehicleNetworking.ProxyFlightParamsPayload params,
                                         boolean negotiated, boolean spaceshipAxes) {
        return negotiated && (!isSpaceship(params) || spaceshipAxes) && AdvancedControls.supported(params.flightProfile(),
                params.yawSpeed(), params.pitchSpeed(), params.rollFactor());
    }

    public static Optional<FlightControlCapabilities> currentCapabilities(Minecraft client) {
        ClientProxyState state = ClientProxyStateRegistry.get(pilotVehicle(client));
        if (!supportsProvider(state) || !state.hasLiveProfile()) {
            return Optional.empty();
        }
        return Optional.of(capabilities(state.config.instanceId(), state.flightParams, axesChannel(),
                ClientHandshake.bodyAxesNegotiated(), rotorChannel(), spaceshipChannel()));
    }

    static FlightControlCapabilities capabilities(String id,
            VehicleNetworking.ProxyFlightParamsPayload params, boolean negotiated) {
        return capabilities(id, params, negotiated, false, false, false);
    }

    static FlightControlCapabilities capabilities(String id,
            VehicleNetworking.ProxyFlightParamsPayload params, boolean negotiated, boolean bodyAxes,
            boolean rotorAxes, boolean spaceshipAxes) {
        String profile = params.flightProfile();
        if (!axesAvailable(params, negotiated, spaceshipAxes)) {
            return new FlightControlCapabilities(id, profile, false, 0, 0, 0, 0, 0, false);
        }
        boolean airplane = VehicleDefinition.FLIGHT_PROFILE_AIRPLANE.equals(profile);
        boolean rotor = rotorAxes && VehicleDefinition.FLIGHT_PROFILE_HELICOPTER.equals(profile);
        return new FlightControlCapabilities(id, profile, true, params.yawSpeed(), params.pitchSpeed(),
                AdvancedControls.rollRate(params.rollFactor()), (rotor || bodyAxes && airplane) ? 180f
                        : AdvancedControls.pitchLimit(profile), rotor ? 180f : AdvancedControls.rollLimit(profile),
                rotor || airplane || isSpaceship(params));
    }

    private static void sampleNative(Entity vehicle, boolean autoDrive, boolean spaceship, boolean spaceshipControl,
                                     boolean providerAllowed) {
        // Use the FlyMe rebindable mappings (defaults coincide with vanilla WASD) so the garage
        // key-binding editor and vanilla Controls edit the same KeyMapping objects.
        float manualSteer = autoDrive ? 0f : axis(VehicleKeyBindings.STEER_LEFT_KEY,
                VehicleKeyBindings.STEER_RIGHT_KEY);
        float manualPitch = autoDrive ? 0f : axis(VehicleKeyBindings.PITCH_DOWN_KEY,
                VehicleKeyBindings.PITCH_UP_KEY);
        float throttle = autoDrive ? 1f : axis(VehicleKeyBindings.THROTTLE_UP_KEY,
                VehicleKeyBindings.THROTTLE_DOWN_KEY);
        boolean brake = !autoDrive && VehicleKeyBindings.THROTTLE_DOWN_KEY.isDown();

        if (spaceshipControl) {
            if (providerAllowed && VehicleKeyBindings.acceptsPilotInput(Minecraft.getInstance())) {
                var pad = McooFlightSimCompat.spaceshipTravelInput();
                if (pad != null) {
                    if (!held(VehicleKeyBindings.STEER_LEFT_KEY, VehicleKeyBindings.STEER_RIGHT_KEY)) {
                        manualSteer = -pad.yaw();
                    }
                    if (!held(VehicleKeyBindings.PITCH_DOWN_KEY, VehicleKeyBindings.PITCH_UP_KEY)) {
                        manualPitch = pad.longitudinal();
                    }
                    if (!held(VehicleKeyBindings.THROTTLE_UP_KEY, VehicleKeyBindings.THROTTLE_DOWN_KEY)) {
                        throttle = pad.vertical();
                    }
                }
            }
            float strafe = autoDrive ? 0f : axis(VehicleKeyBindings.STRAFE_RIGHT_KEY,
                    VehicleKeyBindings.STRAFE_LEFT_KEY);
            SAMPLE_SINK.setSpaceshipAxes(throttle, -manualSteer, 0f, 0f, manualPitch, strafe);
            SAMPLE_SINK.spaceshipBody = false;
            return;
        }

        boolean mouseFlight = useMouseFlightForInput(false, spaceship, autoDrive);
        float steer = mouseFlight ? MouseFlight.yawInput(vehicle, manualSteer) : manualSteer;
        float pitch = mouseFlight ? MouseFlight.pitchInput(vehicle, manualPitch) : manualPitch;

        SAMPLE_SINK.set(throttle, steer, pitch, brake);
    }

    private static FlightSimContext buildContext(Minecraft minecraft, Entity vehicle,
                                                 ProxyConfigPayload config, ClientProxyState state) {
        HudPayload hud = VehicleHudState.payload();
        float fuel = hud == null ? 0f : hud.fuel();
        float maxFuel = hud == null ? 0f : hud.maxFuel();
        float health = hud == null ? 0f : hud.health();
        float maxHealth = hud == null ? 0f : hud.maxHealth();
        double velocityX = state.hasTelemetry ? state.vx : vehicle.getDeltaMovement().x;
        double velocityY = state.hasTelemetry ? state.vy : vehicle.getDeltaMovement().y;
        double velocityZ = state.hasTelemetry ? state.vz : vehicle.getDeltaMovement().z;
        float yaw = state.hasTelemetry ? state.yaw : vehicle.getYRot();
        float pitch = state.hasTelemetry ? state.pitch : vehicle.getXRot();
        float roll = state.hasTelemetry ? state.roll : 0f;
        float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        return new FlightSimContext(config.definitionId(), config.instanceId(),
                vehicle.getX(), vehicle.getY(), vehicle.getZ(), velocityX, velocityY, velocityZ,
                yaw, pitch, roll, fuel, maxFuel, health, maxHealth, state.onGround, partialTick,
                MouseFlight.isEnabledFor(vehicle));
    }

    private static float axis(KeyMapping positive, KeyMapping negative) {
        float value = 0f;
        if (positive.isDown()) {
            value += 1f;
        }
        if (negative.isDown()) {
            value -= 1f;
        }
        return value;
    }

    private static boolean held(KeyMapping first, KeyMapping second) {
        return first.isDown() || second.isDown();
    }

    /** Managed by the server registry, or still carrying the proxy marker before config arrives. */
    public static boolean isProxy(Entity entity) {
        return ClientProxyStateRegistry.isManagedProxy(entity)
                || (entity.getCustomName() != null && ProxyTags.PROXY.equals(entity.getCustomName().getString()));
    }

    /** Reused per-tick accumulator; avoids allocations in the 20 Hz client input path. */
    private static final class SampleSink implements AdvancedVehicleInputSink {
        private float throttle;
        private float horizontal;
        private float pitch;
        private float roll;
        private boolean brake;
        private boolean advanced;
        private boolean rotor;
        private boolean absolute;
        @Override public void setCollectiveAxes(float collective,float yaw,float pitch,float roll) {
            setRotorAxes(collective,yaw,pitch,roll,0);
            absolute = true;
        }
        private boolean spaceship;
        private boolean spaceshipBody;
        private boolean boost, coast;
        private dev.flymetothemcoo.api.ShipProgram program;
        @Override public void setShipProgram(dev.flymetothemcoo.api.ShipProgram value) { program = value; }

        @Override public void coastSpaceship() { coast = spaceship; }
        @Override public void boostSpaceship() { boost = spaceship; }
        @Override public void retainShipFlight() { brake = spaceship; }
        private float longitudinal;
        private float lateral;

        @Override
        public void set(float throttle, float steer, float pitch, boolean brake) {
            setAxes(throttle, steer, pitch, 0f, brake);
            advanced = false;
        }

        @Override
        public void setAxes(float throttle, float yaw, float pitch, float roll, boolean brake) {
            this.throttle = throttle;
            this.horizontal = yaw;
            this.pitch = pitch;
            this.roll = roll;
            this.brake = brake;
            advanced = true;
            rotor = false;
            absolute = false;
            spaceship = false;
            coast = false;
            program = null;
            boost = false;
            lateral = 0f;
        }

        @Override
        public void setRotorAxes(float throttle, float yaw, float pitch, float roll, float lateral) {
            setAxes(throttle, yaw, pitch, roll, false);
            rotor = true;
            this.lateral = lateral;
        }

        @Override
        public void setSpaceshipAxes(float vertical, float yaw, float pitch, float roll, float longitudinal,
                                     float strafe) {
            setAxes(vertical, yaw, pitch, roll, false);
            spaceship = true;
            spaceshipBody = true;
            this.longitudinal = longitudinal;
            lateral = strafe;
        }
    }
}
