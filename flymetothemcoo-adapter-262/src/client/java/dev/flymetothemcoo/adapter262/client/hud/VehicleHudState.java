package dev.flymetothemcoo.adapter262.client.hud;

import dev.flymetothemcoo.adapter262.DevHooks;
import dev.flymetothemcoo.adapter262.VehicleNetworking;
import dev.flymetothemcoo.adapter262.VehicleNetworking.PilotTelemetryPayload;
import dev.flymetothemcoo.adapter262.client.config.ClientSettings;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry.ClientProxyState;
import dev.flymetothemcoo.api.VehicleStatus;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/** Pilot HUD, including the fallback for servers that only send untagged HUD frames. */
public final class VehicleHudState {
    public enum Corner {
        TOP_LEFT,
        TOP_RIGHT,
        BOTTOM_LEFT,
        BOTTOM_RIGHT,
        OFF
    }

    /**
     * Distinct vanilla note-block cues for the two edge alerts. Both are unregistered vanilla
     * events, so no client registry content is added. The bell is brighter and the lower-pitched
     * pling is clearly different, which keeps the two warnings distinguishable when they stack.
     *
     * <p>The enum carries only the vanilla sound id and mix values so the mapping stays readable
     * and unit-testable without bootstrapping the vanilla registries; {@link #event()} resolves
     * the corresponding {@code SoundEvents} constant only when the alert actually plays.</p>
     */
    public enum AlertSound {
        /** {@code SoundEvents.NOTE_BLOCK_BELL}. */
        LOW_FUEL("block.note_block.bell", 0.7f, 1.0f),
        /** {@code SoundEvents.NOTE_BLOCK_PLING}. */
        LOW_HEALTH("block.note_block.pling", 0.75f, 0.85f);

        private final String eventId;
        private final float volume;
        private final float pitch;

        AlertSound(String eventId, float volume, float pitch) {
            this.eventId = eventId;
            this.volume = volume;
            this.pitch = pitch;
        }

        public String eventId() {
            return eventId;
        }

        public float volume() {
            return volume;
        }

        public float pitch() {
            return pitch;
        }

        SoundEvent event() {
            return switch (this) {
                case LOW_FUEL -> SoundEvents.NOTE_BLOCK_BELL.value();
                case LOW_HEALTH -> SoundEvents.NOTE_BLOCK_PLING.value();
            };
        }
    }

    private static final PilotHudSession PILOT = new PilotHudSession();
    private static final long STALE_MILLIS = 2500L;

    private static volatile VehicleNetworking.HudPayload payload;
    private static UUID mountedProxy;
    private static volatile long updatedAt;
    private static volatile Corner corner = Corner.BOTTOM_RIGHT;

    private VehicleHudState() {
    }

    public static void acceptPilot(ClientProxyState state, PilotTelemetryPayload frame) {
        PILOT.bind(state.config.entityId(), state.controlId);
        if (PILOT.accept(frame)) {
            accept(frame.hud());
        }
    }

    public static void setPanelVisible(boolean visible) {
        ClientProxyState state = ClientProxyStateRegistry.currentPilot();
        if (state == null) {
            PILOT.clear();
            return;
        }
        PILOT.bind(state.config.entityId(), state.controlId);
        PILOT.setPanelVisible(visible);
    }

    static boolean panelVisible() {
        if (PILOT.panelVisible()) {
            return true;
        }
        ClientProxyState state = ClientProxyStateRegistry.currentPilot();
        return state == null || !PILOT.matches(state.config.entityId(), state.controlId);
    }

    public static Optional<VehicleStatus> currentStatus() {
        ClientProxyState state = ClientProxyStateRegistry.currentPilot();
        if (state == null || !PILOT.matches(state.config.entityId(), state.controlId)
                || !hasMountedPayload()) {
            return Optional.empty();
        }
        float partialTick = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true);
        PilotTelemetryPayload frame = PILOT.sample(state.poseBuffer.playbackTick(partialTick));
        return frame == null ? Optional.empty() : Optional.of(PilotHudSession.status(frame,
                state.config.definitionId(), partialTick, DevHooks.flag("flymetothemcoo.autodrive")));
    }

    public static void accept(VehicleNetworking.HudPayload next) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || player.getVehicle() == null) {
            clear();
            return;
        }
        UUID proxy = player.getVehicle().getUUID();
        VehicleNetworking.HudPayload previous = proxy.equals(mountedProxy) ? payload : null;
        mountedProxy = proxy;
        payload = next;
        updatedAt = System.currentTimeMillis();
        if (!ClientSettings.get().alertSoundEnabled()) {
            return;
        }
        boolean fuelEdge = next.lowFuelAlert()
                && (previous == null || !previous.lowFuelAlert());
        boolean healthEdge = next.lowHealthAlert()
                && (previous == null || !previous.lowHealthAlert());
        if (!fuelEdge && !healthEdge) {
            return;
        }
        // Independent triggers: when both edges arrive on the same payload both cues play.
        if (fuelEdge) {
            playAlert(player, AlertSound.LOW_FUEL);
        }
        if (healthEdge) {
            playAlert(player, AlertSound.LOW_HEALTH);
        }
    }

    private static void playAlert(LocalPlayer player, AlertSound alert) {
        player.playSound(alert.event(), alert.volume(), alert.pitch());
    }

    private static boolean hasMountedPayload() {
        if (payload == null || System.currentTimeMillis() - updatedAt > STALE_MILLIS) {
            return false;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && player.getVehicle() != null
                && player.getVehicle().getUUID().equals(mountedProxy);
    }

    public static VehicleNetworking.HudPayload payload() {
        if (!hasMountedPayload()) {
            return null;
        }
        ClientProxyState state = ClientProxyStateRegistry.currentPilot();
        if (state == null) {
            return null;
        }
        if (PILOT.matches(state.config.entityId(), state.controlId)) {
            float partialTick = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true);
            PilotTelemetryPayload sample = PILOT.sample(state.poseBuffer.playbackTick(partialTick));
            if (sample != null) {
                return sample.hud();
            }
        }
        return payload; // Older servers have no instance-stamped envelope.
    }

    public static void clearInstance(int entityId, UUID instanceId) {
        if (PILOT.matches(entityId, instanceId)) {
            clear();
        }
    }

    public static void clear() {
        PILOT.clear();
        VehicleHud.clearAlerts();
        payload = null;
        mountedProxy = null;
    }

    public static Corner corner() {
        return corner;
    }

    public static void setCorner(Corner next) {
        corner = next;
    }
}
