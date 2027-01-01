package dev.flymetothemcoo.adapter262.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.adapter262.VehicleNetworking.ActuatorActionPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ActuatorSync;
import dev.flymetothemcoo.adapter262.VehicleNetworking.DoorSync;
import dev.flymetothemcoo.adapter262.VehicleNetworking.GearSync;
import dev.flymetothemcoo.adapter262.VehicleNetworking.HudPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.LightsSync;
import dev.flymetothemcoo.adapter262.VehicleNetworking.PropellerBlurSync;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyConfigPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyModelRenderPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyTelemetryPayload;
import dev.flymetothemcoo.adapter262.VehicleNetworking.RenderSync;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.AssetDataPayload;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.ClientHelloPayload;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.DefinitionAssetSummary;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.GuiRequestPayload;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.GuiStatePayload;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.HelloReason;
import dev.flymetothemcoo.core.net.VehicleViews.DefView;
import dev.flymetothemcoo.core.net.VehicleViews.FuelView;
import dev.flymetothemcoo.core.net.VehicleViews.InstView;
import dev.flymetothemcoo.core.net.VehicleViews.MatView;
import dev.flymetothemcoo.core.net.VehicleViews.StatsView;
import dev.flymetothemcoo.core.net.VehicleViews.ToggleView;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.ManifestFileRef;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.ManifestPayload;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.ServerHelloAckPayload;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.SyncRequestPayload;
import dev.flymetothemcoo.core.ResultCode;
import dev.flymetothemcoo.core.actuator.ActuatorFlags;
import dev.flymetothemcoo.core.actuator.DoorHitbox;
import dev.flymetothemcoo.core.ia.LoopSoundProfile;
import dev.flymetothemcoo.core.ia.RpmBand;
import dev.flymetothemcoo.core.ia.TrailEmitterConfig;
import dev.flymetothemcoo.core.pack.AssetIndexEntry;
import dev.flymetothemcoo.core.pack.CooldownGate;
import dev.flymetothemcoo.core.pack.PackAssetRef;
import dev.flymetothemcoo.core.pack.PackSecurity;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.junit.jupiter.api.Test;
import dev.flymetothemcoo.adapter262.VehicleNetworking;
import dev.flymetothemcoo.api.ShipProgram;

/**
 * Protocol v4 wire-contract tests: versioned identifiers, hello/ack negotiation, content-addressed
 * manifest/asset payloads, sync request, and safety caps.
 */
class ProtocolV3CodecTest {
    @Test void shipCruiseUsesTelemetryBetweenProcedures() {
        var cruise = ShipProgram.IDLE.resolved(false);
        assertEquals(7,cruise.phase().ordinal());
        assertEquals(ShipProgram.IDLE,cruise.resolved(true));
        assertEquals(false,cruise.isLanding());
        assertEquals(false,cruise.isTakingOff());
        assertEquals(0f,cruise.progress());
        for (int i=1;i<=6;i++) {
            var active = ShipProgram.decode(i,50);
            assertEquals(active,active.resolved(false));
            assertEquals(active,active.resolved(true));
        }
    }
    @Test void collectiveAndRotorTelemetryRoundTrip() {
        var id = java.util.UUID.randomUUID();
        var axes = new VehicleNetworking.ControlAxesPayload(17,id,.75f,-.3f,.2f,.1f,false);
        var input = new VehicleNetworking.CollectiveControl(axes);
        assertEquals(input,roundTrip(VehicleNetworking.CollectiveControl.CODEC,input));
        var status = new dev.flymetothemcoo.api.RotorStatus(.88f,.24f,.4f,0,.95f,.2f,0,.1f,false,true);
        var packet = new VehicleNetworking.RotorTelemetry(12,id,status);
        assertEquals(packet,roundTrip(VehicleNetworking.RotorTelemetry.CODEC,packet));
        var clear = new VehicleNetworking.RotorTelemetry(12,id,null);
        assertEquals(clear,roundTrip(VehicleNetworking.RotorTelemetry.CODEC,clear));
    }

    @Test void collectiveControlValidatesInstanceAndAbsoluteAxesAtBoundary() {
        var id = java.util.UUID.randomUUID();
        assertTrue(new VehicleNetworking.CollectiveControl(
                new VehicleNetworking.ControlAxesPayload(1, id, 0f, 1f, -1f, 0.5f, true))
                .hasValidAxes());
        assertTrue(new VehicleNetworking.CollectiveControl(
                new VehicleNetworking.ControlAxesPayload(1, id, 1f, -1f, 1f, -1f, false))
                .hasValidAxes());

        for (float throttle : new float[] {Float.NaN, Float.POSITIVE_INFINITY,
                Float.NEGATIVE_INFINITY, -0.01f, 1.01f}) {
            assertFalse(new VehicleNetworking.CollectiveControl(
                    new VehicleNetworking.ControlAxesPayload(2, id, throttle, 0f, 0f, 0f, true))
                    .hasValidAxes(), "invalid throttle must be rejected: " + throttle);
        }
        for (float yaw : new float[] {Float.NaN, Float.POSITIVE_INFINITY, 1.01f, -1.01f}) {
            assertFalse(new VehicleNetworking.CollectiveControl(
                    new VehicleNetworking.ControlAxesPayload(3, id, 0.5f, yaw, 0f, 0f, true))
                    .hasValidAxes(), "invalid yaw must be rejected: " + yaw);
        }
        assertFalse(new VehicleNetworking.CollectiveControl(
                new VehicleNetworking.ControlAxesPayload(4, id, 0.5f, 0f, Float.POSITIVE_INFINITY,
                        0f, true)).hasValidAxes());
        assertFalse(new VehicleNetworking.CollectiveControl(
                new VehicleNetworking.ControlAxesPayload(5, id, 0.5f, 0f, 0f, -2f, true))
                .hasValidAxes());
        assertFalse(new VehicleNetworking.CollectiveControl(
                new VehicleNetworking.ControlAxesPayload(6, null, 0.5f, 0f, 0f, 0f, true))
                .hasValidAxes(), "a missing instance id must be rejected");
        assertFalse(new VehicleNetworking.CollectiveControl(null).hasValidAxes());

        var invalid = new VehicleNetworking.CollectiveControl(
                new VehicleNetworking.ControlAxesPayload(7, id, Float.NaN, 0f, 0f, 0f, true));
        var decoded = roundTrip(VehicleNetworking.CollectiveControl.CODEC, invalid);
        assertFalse(decoded.hasValidAxes(), "wire decoding must not bless an invalid frame");
        assertTrue(Float.isNaN(decoded.axes().throttle()));
    }

    @Test void aeroTelemetryRoundTripCarriesSnapshotAndClearFrame() {
        var id = java.util.UUID.randomUUID();
        var status = new dev.flymetothemcoo.api.AeroStatus(80f, 4.2f, -1.5f, 10f, -5f, 20f,
                1.8f, 0.3f, false, true);
        var packet = new VehicleNetworking.AeroTelemetry(12, id, status);
        assertEquals(packet, roundTrip(VehicleNetworking.AeroTelemetry.CODEC, packet));
        var clear = new VehicleNetworking.AeroTelemetry(12, id, null);
        assertEquals(clear, roundTrip(VehicleNetworking.AeroTelemetry.CODEC, clear));
        assertEquals("flymetothemcoo:v4/aero_status",
                VehicleNetworking.AeroTelemetry.TYPE.id().toString());
    }

    @Test void aeroTelemetryDecodeSanitizesDirtyFloats() {
        var id = java.util.UUID.randomUUID();
        var packet = new VehicleNetworking.AeroTelemetry(9, id,
                new dev.flymetothemcoo.api.AeroStatus(Float.NaN, 999f, -999f, 9999f, -9999f,
                        Float.POSITIVE_INFINITY, -99f, 9f, true, false));
        var decoded = roundTrip(VehicleNetworking.AeroTelemetry.CODEC, packet);
        assertEquals(packet, decoded);
        assertEquals(0f, decoded.status().airspeed());
        assertEquals(180f, decoded.status().aoaDeg());
        assertEquals(-180f, decoded.status().sideslipDeg());
        assertEquals(720f, decoded.status().yawRateDeg());
        assertEquals(-720f, decoded.status().pitchRateDeg());
        assertEquals(0f, decoded.status().rollRateDeg());
        assertEquals(-20f, decoded.status().loadFactorG());
        assertEquals(1f, decoded.status().stallFactor());
        assertTrue(decoded.status().stalling());
        assertFalse(decoded.status().aeroActive());
    }

    @Test void aeroTelemetryRawWireDecodeRejectsNonFiniteFloats() {
        var id = java.util.UUID.randomUUID();
        ByteBuf raw = Unpooled.buffer();
        try {
            RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(raw, RegistryAccess.EMPTY);
            buffer.writeVarInt(5);
            buffer.writeUUID(id);
            buffer.writeBoolean(true);
            buffer.writeFloat(Float.NaN);
            buffer.writeFloat(Float.POSITIVE_INFINITY);
            buffer.writeFloat(Float.NEGATIVE_INFINITY);
            buffer.writeFloat(Float.NaN);
            buffer.writeFloat(Float.NaN);
            buffer.writeFloat(Float.POSITIVE_INFINITY);
            buffer.writeFloat(Float.NEGATIVE_INFINITY);
            buffer.writeFloat(Float.NaN);
            buffer.writeBoolean(true);
            buffer.writeBoolean(true);
            var decoded = VehicleNetworking.AeroTelemetry.CODEC.decode(buffer);
            assertEquals(0f, decoded.status().airspeed());
            assertEquals(0f, decoded.status().aoaDeg());
            assertEquals(0f, decoded.status().sideslipDeg());
            assertEquals(0f, decoded.status().yawRateDeg());
            assertEquals(0f, decoded.status().pitchRateDeg());
            assertEquals(0f, decoded.status().rollRateDeg());
            assertEquals(0f, decoded.status().loadFactorG());
            assertEquals(0f, decoded.status().stallFactor());
        } finally {
            raw.release();
        }
    }

    @Test void aeroParamsRoundTripCarriesSnapshotAndClearFrame() {
        var params = new dev.flymetothemcoo.api.AeroParams("instance-a", "pack:plane",
                40f, 18f, 36f, 0.3f, 0.09f, 0.6f, 6f, 16f, 0.35f, 0.8f, 0.05f, 0.8f,
                0.4f, 0.7f, 1.2f, 1.1f, 0.9f, 0.5f);
        var packet = new VehicleNetworking.ProxyAeroParamsPayload(12, params);
        assertEquals(packet, roundTrip(VehicleNetworking.ProxyAeroParamsPayload.CODEC, packet));
        var clear = new VehicleNetworking.ProxyAeroParamsPayload(12, null);
        assertEquals(clear, roundTrip(VehicleNetworking.ProxyAeroParamsPayload.CODEC, clear));
        assertEquals("flymetothemcoo:v4/proxy_aero_params",
                VehicleNetworking.ProxyAeroParamsPayload.TYPE.id().toString());
    }

    @Test void aeroParamsDecodeSanitizesDirtyFloats() {
        ByteBuf raw = Unpooled.buffer();
        try {
            RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(raw, RegistryAccess.EMPTY);
            buffer.writeVarInt(5);
            buffer.writeBoolean(true);
            buffer.writeUtf("instance-a", 64);
            buffer.writeUtf("pack:plane", 128);
            float[] dirty = {
                    Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NaN,
                    999f, -999f, 999f, -999f, 999f, -999f, 999f, -999f, 999f, -999f,
                    999f, -999f, Float.NaN, Float.POSITIVE_INFINITY};
            for (float value : dirty) {
                buffer.writeFloat(value);
            }
            var decoded = VehicleNetworking.ProxyAeroParamsPayload.CODEC.decode(buffer);
            var params = decoded.params();
            assertEquals(5, decoded.entityId());
            assertEquals("instance-a", params.instanceId());
            assertEquals("pack:plane", params.definitionId());
            assertEquals(0f, params.referenceSpeed());
            assertEquals(0f, params.stallSpeed());
            assertEquals(0f, params.cornerSpeed());
            assertEquals(0f, params.cl0());
            assertEquals(0.5f, params.liftSlope());
            assertEquals(0f, params.invertedLiftRatio());
            assertEquals(15f, params.maxLiftG());
            assertEquals(0f, params.stallAoaDeg());
            assertEquals(1f, params.postStallLiftFloor());
            assertEquals(0f, params.stallNoseDrop());
            assertEquals(0.5f, params.inducedDrag());
            assertEquals(0f, params.sideForceGain());
            assertEquals(2f, params.knifeEdgeLift());
            assertEquals(0f, params.highSpeedAuthority());
            assertEquals(2f, params.rollResponse());
            assertEquals(0f, params.pitchResponse());
            assertEquals(0f, params.yawResponse());
            assertEquals(0f, params.angularDamping());
        } finally {
            raw.release();
        }
    }

    @Test void rotorTelemetryKeepsClampedSnapshotAcrossBoundaries() {
        var id = java.util.UUID.randomUUID();
        var raw = new dev.flymetothemcoo.api.RotorStatus(Float.NaN, -1f, 2f,
                Float.POSITIVE_INFINITY, 0.25f, -0.1f, 1.5f, Float.NEGATIVE_INFINITY, true, false);
        var packet = new VehicleNetworking.RotorTelemetry(9, id, raw);
        var decoded = roundTrip(VehicleNetworking.RotorTelemetry.CODEC, packet);
        assertEquals(raw, decoded.status());
        assertEquals(0f, decoded.status().rotorRpm());
        assertEquals(0f, decoded.status().collective());
        assertEquals(1f, decoded.status().engineLoad());
        assertEquals(0f, decoded.status().torque());
        assertEquals(0.25f, decoded.status().hoverCollective());
        assertEquals(0f, decoded.status().translationalLift());
        assertEquals(1f, decoded.status().groundEffect());
        assertEquals(0f, decoded.status().vortexRing());
        assertTrue(decoded.status().governorActive());
        assertFalse(decoded.status().autorotation());
    }

    @Test void shipProgramRoundTrip() {
        var id = java.util.UUID.randomUUID();
        var axes = new VehicleNetworking.ControlAxesPayload(123,id,.5f,0,0,0,true);
        var frame = new VehicleNetworking.ControlSpaceshipAxesPayload(axes,.7f,.3f,true);
        var coast = new VehicleNetworking.ShipCoastPayload(frame);
        assertEquals(coast,roundTrip(VehicleNetworking.ShipCoastPayload.CODEC,coast));
        for (var stage : ShipProgram.Phase.values()) {
            var program = new ShipProgram(stage,.37f);
            var input = new VehicleNetworking.ProgramControl(frame,true,program);
            assertEquals(input,roundTrip(VehicleNetworking.ProgramControl.CODEC,input));
            var state = new VehicleNetworking.ProgramState(22,id,program);
            assertEquals(state,roundTrip(VehicleNetworking.ProgramState.CODEC,state));
        }
        assertEquals(ShipProgram.IDLE, ShipProgram.decode(255,20));
        assertEquals(ShipProgram.IDLE, ShipProgram.decode(2,101));
    }
    private static final String CACHE_KEY = "0123456789abcdef";

    @Test
    void allPayloadIdentifiersAreVersionedUnderV3() {
        assertEquals("flymetothemcoo:v4/client_hello", ClientHelloPayload.TYPE.id().toString());
        assertEquals("flymetothemcoo:v4/server_hello_ack", ServerHelloAckPayload.TYPE.id().toString());
        assertEquals("flymetothemcoo:v4/sync_request", SyncRequestPayload.TYPE.id().toString());
        assertEquals("flymetothemcoo:v4/manifest", ManifestPayload.TYPE.id().toString());
        assertEquals("flymetothemcoo:v4/asset_data", AssetDataPayload.TYPE.id().toString());
        assertEquals("flymetothemcoo:v4/gui_request", VehicleProtocol.GuiRequestPayload.TYPE.id().toString());
        assertEquals("flymetothemcoo:v4/gui_state", VehicleProtocol.GuiStatePayload.TYPE.id().toString());
        assertEquals("flymetothemcoo:v4/control",
                dev.flymetothemcoo.adapter262.VehicleNetworking.ControlPayload.TYPE.id().toString());
        assertEquals("flymetothemcoo:v4/dismount",
                dev.flymetothemcoo.adapter262.VehicleNetworking.DismountPayload.TYPE.id().toString());
        assertEquals("flymetothemcoo:v4/hud",
                dev.flymetothemcoo.adapter262.VehicleNetworking.HudPayload.TYPE.id().toString());
        assertEquals("flymetothemcoo:v4/proxy_config",
                dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyConfigPayload.TYPE.id().toString());
        assertEquals("flymetothemcoo:v4/proxy_remove",
                dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyRemovePayload.TYPE.id().toString());
        assertEquals("flymetothemcoo:v4/proxy_telemetry",
                dev.flymetothemcoo.adapter262.VehicleNetworking.ProxyTelemetryPayload.TYPE.id().toString());
    }

    @Test
    void clientHelloCarriesCapabilitiesAndClampsHashList() {
        List<String> hashes = new ArrayList<>();
        for (int i = 0; i < VehicleProtocol.MAX_HELLO_HASHES + 100; i++) {
            hashes.add(String.format("%064d", i));
        }
        int capabilities = VehicleProtocol.CAPABILITY_HAS_HIORE
                | VehicleProtocol.CAPABILITY_HAS_GUI
                | VehicleProtocol.CAPABILITY_HAS_HUD;
        ClientHelloPayload decoded = roundTrip(ClientHelloPayload.CODEC,
                new ClientHelloPayload("3", hashes, capabilities));
        assertEquals("3", decoded.protocolVersion());
        assertEquals(capabilities, decoded.capabilities());
        assertEquals(VehicleProtocol.MAX_HELLO_HASHES, decoded.knownHashes().size());
        assertEquals(hashes.get(0), decoded.knownHashes().get(0));
    }

    @Test
    void serverHelloAckRoundTripsEveryReasonIncludingProtocolMismatch() {
        for (HelloReason reason : HelloReason.values()) {
            boolean accepted = reason == HelloReason.OK;
            ServerHelloAckPayload decoded = roundTrip(ServerHelloAckPayload.CODEC,
                    new ServerHelloAckPayload("3", accepted, reason, CACHE_KEY,
                            VehicleProtocol.FEATURE_ASSET_SYNC));
            assertEquals("3", decoded.serverProtocolVersion());
            assertEquals(accepted, decoded.accepted());
            assertEquals(reason, decoded.reason());
            assertEquals(CACHE_KEY, decoded.serverCacheKey());
            assertEquals(VehicleProtocol.FEATURE_ASSET_SYNC, decoded.features());
        }
        ServerHelloAckPayload mismatch = roundTrip(ServerHelloAckPayload.CODEC,
                new ServerHelloAckPayload("3", false, HelloReason.PROTOCOL_MISMATCH, CACHE_KEY, 0));
        assertFalse(mismatch.accepted());
        assertEquals(HelloReason.PROTOCOL_MISMATCH, mismatch.reason());
    }

    @Test
    void manifestRoundTripsDefinitionWiringAndSharedAssetsOnce() {
        String sharedTexture = PackSecurity.sha256Hex("shared-texture");
        String modelA = PackSecurity.sha256Hex("model-a");
        String modelB = PackSecurity.sha256Hex("model-b");
        List<AssetIndexEntry> assets = List.of(
                new AssetIndexEntry(modelA, PackAssetRef.KIND_MODEL, "a.bbmodel", 100),
                new AssetIndexEntry(modelB, PackAssetRef.KIND_MODEL, "b.bbmodel", 200),
                new AssetIndexEntry(sharedTexture, PackAssetRef.KIND_TEXTURE, "shared.png", 300),
                new AssetIndexEntry(PackSecurity.sha256Hex("lang"), PackAssetRef.KIND_LANG,
                        "zh_cn.json", 40));
        List<DefinitionAssetSummary> defs = List.of(
                new DefinitionAssetSummary("p:alpha", "a.bbmodel", modelA,
                        List.of(new ManifestFileRef("alpha.png", sharedTexture)), List.of()),
                new DefinitionAssetSummary("p:beta", "b.bbmodel", modelB,
                        List.of(new ManifestFileRef("beta.png", sharedTexture)),
                        List.of(new ManifestFileRef("zh_cn.json", PackSecurity.sha256Hex("lang")))));
        ManifestPayload manifest = new ManifestPayload(42L, CACHE_KEY, defs, assets);
        ManifestPayload decoded = roundTrip(ManifestPayload.CODEC, manifest);

        assertEquals(42L, decoded.manifestVersion());
        assertEquals(CACHE_KEY, decoded.serverCacheKey());
        assertEquals(List.of("p:alpha", "p:beta"), decoded.activeDefinitionIds());
        assertEquals(assets, decoded.assets());
        assertEquals(sharedTexture, decoded.definitions().get(0).textures().get(0).sha256());
        assertEquals(sharedTexture, decoded.definitions().get(1).textures().get(0).sha256());
    }

    @Test
    void manifestOverSafetyCapIsRejectedWithoutTruncation() {
        List<AssetIndexEntry> assets = new ArrayList<>();
        for (int i = 0; i < VehicleProtocol.MAX_MANIFEST_ASSETS; i++) {
            String file = String.format("tex_%04d_", i) + "x".repeat(110) + ".png";
            assets.add(new AssetIndexEntry(PackSecurity.sha256Hex("bulk-" + i),
                    PackAssetRef.KIND_TEXTURE, file, 10));
        }
        ManifestPayload huge = new ManifestPayload(1L, CACHE_KEY, List.of(), assets);
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> roundTrip(ManifestPayload.CODEC, huge));
        assertEquals("MANIFEST_TOO_LARGE", exception.getMessage());
    }

    @Test
    void assetDataRoundTripsAndRejectsOversizedBody() {
        byte[] data = new byte[4096];
        for (int i = 0; i < data.length; i++) {
            data[i] = (byte) (i * 13 + 5);
        }
        String sha = PackSecurity.sha256Hex(data);
        AssetDataPayload decoded = roundTrip(AssetDataPayload.CODEC,
                new AssetDataPayload(sha, PackAssetRef.KIND_MODEL, "a.bbmodel", data));
        assertEquals(sha, decoded.sha256());
        assertEquals(PackAssetRef.KIND_MODEL, decoded.kind());
        assertEquals("a.bbmodel", decoded.fileName());
        assertEquals(data.length, decoded.data().length);

        ByteBuf raw = Unpooled.buffer();
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(raw, RegistryAccess.EMPTY);
        try {
            buffer.writeUtf(PackSecurity.sha256Hex("x"), 64);
            buffer.writeUtf(PackAssetRef.KIND_MODEL, 16);
            buffer.writeUtf("a.bbmodel", 128);
            buffer.writeVarInt(VehicleProtocol.MAX_ASSET_DATA_BYTES + 1);
            assertThrows(IllegalArgumentException.class, () -> AssetDataPayload.CODEC.decode(buffer));
        } finally {
            raw.release();
        }
    }

    @Test
    void syncRequestRoundTripsAndUsesFiveSecondCooldown() {
        SyncRequestPayload decoded = roundTrip(SyncRequestPayload.CODEC, new SyncRequestPayload(77));
        assertEquals(77, decoded.requestId());

        CooldownGate gate = CooldownGate.ofSeconds(5);
        long now = 10_000L;
        assertTrue(gate.tryAcquire(now));
        assertFalse(gate.tryAcquire(now + 1));
        assertFalse(gate.tryAcquire(now + 4_999_999_999L));
        assertTrue(gate.tryAcquire(now + 5_000_000_000L));
    }


    @Test
    void guiToggleFavoriteRequestAndInstanceStateRoundTrip() {
        GuiRequestPayload toggleRequest = roundTrip(GuiRequestPayload.CODEC,
                new GuiRequestPayload("req-toggle", VehicleProtocol.ACTION_SET_TOGGLE, "",
                        "instance-uuid", "", "AFTERBURNER", true));
        assertEquals("req-toggle", toggleRequest.requestId());
        assertEquals(VehicleProtocol.ACTION_SET_TOGGLE, toggleRequest.action());
        assertEquals("instance-uuid", toggleRequest.instanceId());
        assertEquals("AFTERBURNER", toggleRequest.toggle());
        assertTrue(toggleRequest.value());

        GuiRequestPayload favoriteRequest = roundTrip(GuiRequestPayload.CODEC,
                new GuiRequestPayload("req-favorite", VehicleProtocol.ACTION_SET_FAVORITE,
                        "p:alpha", "", "", "", true));
        assertEquals("req-favorite", favoriteRequest.requestId());
        assertEquals(VehicleProtocol.ACTION_SET_FAVORITE, favoriteRequest.action());
        assertEquals("p:alpha", favoriteRequest.defId());
        assertTrue(favoriteRequest.value());

        List<DefView> defs = List.of(new DefView("p:alpha", "Alpha", "vehicle.alpha.name", "AIR", 3,
                true, true,
                List.of(new MatView("minecraft:bamboo", 10, 6, 4),
                        new MatView("#minecraft:planks", 8, 8, 0)),
                List.of(new MatView("minecraft:iron_ingot", 4, 4, 0)),
                List.of(new FuelView("minecraft:coal", 1, 2, 80f),
                        new FuelView("#minecraft:coals", 1, 3, 80f)), true,
                "A compact test airframe.", 12.5f, 256, 140f, 2, true, 120f));
        List<InstView> instances = List.of(new InstView("instance-uuid", "p:alpha", "Alpha",
                "vehicle.alpha.name", 90f, 100f, 10f, 20f, "ACTIVE",
                new ToggleView(true, false, true, false),
                new StatsView(1.5, 2.5, 3L, 4, 5, 6), 99L));
        GuiStatePayload state = new GuiStatePayload("req-9", 12, ResultCode.MATERIALS_MISSING,
                "缺材料", defs, instances, List.of("p:alpha"));
        GuiStatePayload decoded = roundTrip(GuiStatePayload.CODEC, state);

        assertEquals("req-9", decoded.requestId());
        assertEquals(ResultCode.MATERIALS_MISSING, decoded.resultCode());
        assertEquals("flymetothemcoo.result.materials_missing", decoded.messageKey());
        assertEquals("缺材料", decoded.message());
        assertEquals(List.of("p:alpha"), decoded.favorites());
        DefView decodedDef = decoded.defs().get(0);
        assertEquals("vehicle.alpha.name", decodedDef.nameKey());
        assertTrue(decodedDef.unlocked());
        assertTrue(decodedDef.submitted());
        assertTrue(decodedDef.craftable());
        assertEquals(4, decodedDef.craftMaterials().get(0).submitted());
        assertEquals(6, decodedDef.craftMaterials().get(0).available());
        assertEquals("#minecraft:planks", decodedDef.craftMaterials().get(1).itemOrTag());
        assertEquals(4, decodedDef.repairMaterials().get(0).available());
        assertEquals(80f, decodedDef.fuels().get(0).fuelValue(), 0.001f);
        assertEquals("A compact test airframe.", decodedDef.description());
        assertEquals(12.5f, decodedDef.maxSpeed(), 0.001f);
        assertEquals(256, decodedDef.maxAltitude());
        assertEquals(140f, decodedDef.maxHealth(), 0.001f);
        assertEquals(2, decodedDef.maxOwned());
        assertTrue(decodedDef.hasAfterburner());
        assertEquals(120f, decodedDef.fuelCapacity(), 0.001f);
        InstView inst = decoded.instances().get(0);
        assertEquals("instance-uuid", inst.instanceId());
        assertEquals("vehicle.alpha.name", inst.nameKey());
        assertTrue(inst.toggles().afterburner());
        assertFalse(inst.toggles().flightSimulator());
        assertTrue(inst.toggles().lowFuelAlert());
        assertEquals(1.5, inst.stats().distanceTraveled(), 1.0E-9);
        assertEquals(2.5, inst.stats().fuelConsumed(), 1.0E-9);
        assertEquals(3L, inst.stats().repairMaterialsUsed());
        assertEquals(4, inst.stats().refuelCount());
        assertEquals(5, inst.stats().summonCount());
        assertEquals(6, inst.stats().repairCount());
        assertEquals(99L, inst.lastUsedAt());
    }

    @Test
    void dimensionNotAllowedAppendsAfterInvalidRequestAndRoundTrips() {
        assertEquals(ResultCode.INVALID_REQUEST.ordinal() + 1,
                ResultCode.DIMENSION_NOT_ALLOWED.ordinal());
        GuiStatePayload state = new GuiStatePayload("req-dim", 0,
                ResultCode.DIMENSION_NOT_ALLOWED, "当前维度禁止召唤该载具",
                List.of(), List.of(), List.of());
        GuiStatePayload decoded = roundTrip(GuiStatePayload.CODEC, state);
        assertEquals(ResultCode.DIMENSION_NOT_ALLOWED, decoded.resultCode());
        assertEquals("flymetothemcoo.result.dimension_not_allowed", decoded.messageKey());
    }

    @Test
    void guiActionsAreFrozenToZeroThroughNineAndLegacyDestroyIsRejected() {
        for (int action = 0; action <= 9; action++) {
            assertTrue(VehicleProtocol.isValidAction(action), "action must be valid: " + action);
        }
        assertFalse(VehicleProtocol.isValidAction(-1));
        assertFalse(VehicleProtocol.isValidAction(10));
        assertFalse(VehicleProtocol.isValidAction(Integer.MAX_VALUE));
        assertEquals(2, VehicleProtocol.ACTION_SUBMIT_MATERIALS);
    }


    @Test
    void proxyModelRenderOverridesRoundTripAndClampInvalidValues() {
        assertEquals("flymetothemcoo:v4/proxy_model_render",
                ProxyModelRenderPayload.TYPE.id().toString());
        ProxyModelRenderPayload decoded = roundTrip(ProxyModelRenderPayload.CODEC,
                new ProxyModelRenderPayload(42, 180f, 1.5f, -2f, 3f, "Pose", 2.5f));
        assertEquals(42, decoded.entityId());
        assertEquals(180f, decoded.yawOffset(), 1.0E-6f);
        assertEquals(1.5f, decoded.originX(), 1.0E-6f);
        assertEquals(-2f, decoded.originY(), 1.0E-6f);
        assertEquals(3f, decoded.originZ(), 1.0E-6f);
        assertEquals("Pose", decoded.animationName());
        assertEquals(2.5f, decoded.animationSpeed(), 1.0E-6f);

        ProxyModelRenderPayload clamped = new ProxyModelRenderPayload(
                7, Float.NaN, 99f, -99f, Float.POSITIVE_INFINITY, "   ", 0f);
        assertEquals(0f, clamped.yawOffset(), 1.0E-6f);
        assertEquals(16f, clamped.originX(), 1.0E-6f);
        assertEquals(-16f, clamped.originY(), 1.0E-6f);
        assertEquals(0f, clamped.originZ(), 1.0E-6f);
        assertEquals("", clamped.animationName());
        assertEquals(0.1f, clamped.animationSpeed(), 1.0E-6f);

        ProxyModelRenderPayload defaults = ProxyModelRenderPayload.DEFAULT;
        assertEquals(0f, defaults.yawOffset(), 1.0E-6f);
        assertEquals("", defaults.animationName());
        assertEquals(1f, defaults.animationSpeed(), 1.0E-6f);
    }

    @Test
    void hudTelemetryAndProxyConfigFlagsRoundTrip() {
        HudPayload hud = roundTrip(HudPayload.CODEC,
                new HudPayload(12.5f, 40f, 100f, 75f, 100f, true, true, false, true, true,
                        0.75f, 128f));
        assertTrue(hud.powered());
        assertTrue(hud.afterburner());
        assertFalse(hud.lowFuelAlert());
        assertTrue(hud.lowHealthAlert());
        assertTrue(hud.flightSimulator());
        assertEquals(0.75f, hud.throttle(), 0.001f);
        assertEquals(128f, hud.altitude(), 0.001f);

        ProxyTelemetryPayload telemetry = roundTrip(ProxyTelemetryPayload.CODEC,
                new ProxyTelemetryPayload(42, 987_654, 128.25, 64.5, -88.75, 90f, -5f, 12f, 0.8f, 1f, 0.1f, -0.2f, 0.3f,
                        0.4f, -0.1f, 0.2f, false, true, true, false, true));
        assertEquals(42, telemetry.entityId());
        assertEquals(987_654, telemetry.serverTick(),
                "authoritative server tick must survive the varint round trip");
        assertEquals(128.25, telemetry.x(), 1.0E-9);
        assertEquals(64.5, telemetry.y(), 1.0E-9);
        assertEquals(-88.75, telemetry.z(), 1.0E-9);
        assertTrue(telemetry.afterburner());
        assertTrue(telemetry.lowFuelAlert());
        assertFalse(telemetry.lowHealthAlert());
        assertTrue(telemetry.flightSimulator());

        ProxyConfigPayload config = roundTrip(ProxyConfigPayload.CODEC,
                new ProxyConfigPayload(42, "p:flyer", "flyer.bbmodel", 2f, 1f, 0f, 0.5f, 0f,
                        0f, 0.2f, 0.1f, 5f, 3.5f, 3.5f,
                        1.25f, 20f, 0.7f, 0.4f, 7f, true, 1.5f, 0.1f, true,
                        "01234567-89ab-cdef-0123-456789abcdef", true, true,
                        List.of(new TrailEmitterConfig(1.5f, -0.25f, 2f, 4f, 1, 20, 0.04f),
                                new TrailEmitterConfig(-1.5f, 0.25f, 2f, 2f, 2, 40, 0.1f)),
                        "propeller_bamboo_hopper", "engine_start_bamboo_hopper", 0.42f, 0.9f));
        assertEquals("p:flyer", config.definitionId());
        assertEquals("01234567-89ab-cdef-0123-456789abcdef", config.instanceId());
        assertTrue(config.airplane());
        assertTrue(config.flightSimulatorSupported());
        assertTrue(config.flightSimulatorToggle());
        assertEquals(1.25f, config.modelScale());
        assertEquals(20f, config.lodDistance());
        assertEquals(0.7f, config.eyeHeight());
        assertEquals(0.4f, config.thirdPersonYOffset());
        assertEquals(7f, config.thirdPersonPitchOffset());
        assertTrue(config.mouseFlightEnabled());
        assertEquals(1.5f, config.mouseFlightSensitivity());
        assertEquals(0.1f, config.mouseFlightDeadzone());
        assertEquals(2, config.trails().size());
        assertEquals(1.5f, config.trails().get(0).x(), 0.001f);
        assertEquals(-0.25f, config.trails().get(0).y(), 0.001f);
        assertEquals(2f, config.trails().get(0).z(), 0.001f);
        assertEquals(4f, config.trails().get(0).minSpeed(), 0.001f);
        assertEquals(1, config.trails().get(0).interval());
        assertEquals(20, config.trails().get(0).lifetime());
        assertEquals(0.04f, config.trails().get(0).spread(), 0.001f);
        assertEquals(40, config.trails().get(1).lifetime());
        assertEquals(0.1f, config.trails().get(1).spread(), 0.001f);
        assertEquals("propeller_bamboo_hopper", config.engineSound());
        assertEquals("engine_start_bamboo_hopper", config.engineStartSound());
        assertEquals(0.42f, config.soundVolume(), 0.001f);
        assertEquals(0.9f, config.soundPitch(), 0.001f);
    }

    @Test
    void proxyConfigWithoutSoundFieldsStaysCompatibleAndSilent() {
        ProxyConfigPayload config = roundTrip(ProxyConfigPayload.CODEC,
                new ProxyConfigPayload(42, "p:legacy", "legacy.bbmodel", 2f, 1f, 0f, 0.5f, 0f,
                        0f, 0.2f, 0.1f, 5f, 3.5f, 3.5f, 1.25f, 20f, 0.7f, 0.4f, 7f,
                        true, 1.5f, 0.1f, true,
                        "01234567-89ab-cdef-0123-456789abcdef", true, true,
                        List.of()));

        assertEquals("", config.engineSound());
        assertEquals("", config.engineStartSound());
        assertEquals(0.35f, config.soundVolume(), 0.001f);
        assertEquals(1.0f, config.soundPitch(), 0.001f);
    }

    @Test
    void actuatorActionAndTelemetryFlagsRoundTrip() {
        assertEquals("flymetothemcoo:v4/actuator_action",
                ActuatorActionPayload.TYPE.id().toString());
        ActuatorActionPayload action = roundTrip(ActuatorActionPayload.CODEC,
                new ActuatorActionPayload(77, ActuatorActionPayload.ACTION_TOGGLE_DOOR, 2, 1234));
        assertEquals(77, action.entityId());
        assertEquals(ActuatorActionPayload.ACTION_TOGGLE_DOOR, action.action());
        assertEquals(2, action.targetIndex());
        assertEquals(1234, action.requestId());
        var afterburner = new ActuatorActionPayload(77, ActuatorActionPayload.ACTION_TOGGLE_AFTERBURNER, -1, 1235);
        assertEquals(afterburner, roundTrip(ActuatorActionPayload.CODEC, afterburner));

        int flags = ActuatorFlags.setDoorOpen(ActuatorFlags.DEFAULT_FLAGS, 1, true);
        flags = ActuatorFlags.setLightsOn(flags, true);
        ProxyTelemetryPayload telemetry = roundTrip(ProxyTelemetryPayload.CODEC,
                new ProxyTelemetryPayload(42, 987_654, 128.25, 64.5, -88.75, 90f, -5f, 12f,
                        0.8f, 1f, 0.1f, -0.2f, 0.3f, 0.4f, -0.1f, 0.2f, false, true, true,
                        false, true, flags));
        assertEquals(flags, telemetry.actuatorFlags());
        assertTrue(telemetry.afterburner());
    }

    @Test
    void proxyConfigCarriesExtendedActuatorRenderAndLoopSoundConfig() {
        String lightsSha = PackSecurity.sha256Hex("lights");
        String soundSha = PackSecurity.sha256Hex("sound");
        DoorHitbox closed = new DoorHitbox(0f, 1f, 0f, 0.4f, 0.7f, 0.2f);
        DoorHitbox open = new DoorHitbox(0.1f, 1.1f, 0.5f, 0.5f, 0.8f, 0.3f);
        DoorSync door = new DoorSync("left", "door_l", 12, 3.5f, closed, open,
                true, false, "door_open", "door_close");
        ActuatorSync actuators = new ActuatorSync(List.of(door),
                new LightsSync(true, true, lightsSha, 0f),
                new GearSync(true, false, "landing_gear", "gear_hatch", 8));
        RenderSync render = new RenderSync(List.of("#translucent_blur"),
                List.of(new PropellerBlurSync("propeller", "blur_propeller", 0.4f, 0.8f)));
        LoopSoundProfile loop = new LoopSoundProfile("engine_start", "engine_stop", "sputter",
                "crank", "crank_inside",
                List.of(new RpmBand("heli_loop", "heli_inside", "heli_distant", "heli_far",
                        0.25f, 0.5f, 0.9f, 1.2f, 0.8f)), 20f, 60f, 150f);
        ProxyConfigPayload config = roundTrip(ProxyConfigPayload.CODEC,
                new ProxyConfigPayload(42, "p:heli", "heli.bbmodel", 2f, 1f, 0f, 0.5f, 0f,
                        0f, 0.2f, 0.1f, 5f, 3.5f, 3.5f, 1.25f, 20f, 0.7f, 0.4f, 7f,
                        true, 1.5f, 0.1f, true, "01234567-89ab-cdef-0123-456789abcdef",
                        true, true, List.of(), "woosh", "engine_start", 0.4f, 1.0f,
                        actuators, render, loop, Map.of("heli_loop", soundSha)));

        assertEquals(1, config.actuators().doors().size());
        assertEquals(12, config.actuators().doors().get(0).moveTicks());
        assertEquals(0.4f, config.actuators().doors().get(0).closedHitbox().halfX(), 0.001f);
        assertEquals(0.5f, config.actuators().doors().get(0).openHitbox().halfX(), 0.001f);
        assertTrue(config.actuators().lights().enabled());
        assertEquals(lightsSha, config.actuators().lights().lightsSha256());
        assertTrue(config.actuators().landingGear().enabled());
        assertEquals(List.of("#translucent_blur"), config.render().translucentParts());
        assertEquals(0.8f, config.render().propellerBlurs().get(0).blurFull(), 0.001f);
        assertEquals(1, config.loopProfile().bands().size());
        assertEquals("heli_far", config.loopProfile().bands().get(0).farDistantKey());
        assertEquals(soundSha, config.soundAssetSha256().get("heli_loop"));
    }

    @Test
    void manifestAndAssetDataCarryLightsAndSoundHashes() {
        String lightsSha = PackSecurity.sha256Hex("lights-json");
        String soundSha = PackSecurity.sha256Hex("loop-ogg");
        String modelSha = PackSecurity.sha256Hex("model");
        DefinitionAssetSummary summary = new DefinitionAssetSummary("p:heli", "heli.bbmodel",
                modelSha, List.of(), List.of(), lightsSha, Map.of("heli_loop", List.of(soundSha)));
        List<AssetIndexEntry> assets = List.of(
                new AssetIndexEntry(lightsSha, PackAssetRef.KIND_LIGHTS, "heli.json", 10),
                new AssetIndexEntry(soundSha, PackAssetRef.KIND_SOUND, "loop.ogg", 20));
        ManifestPayload manifest = roundTrip(ManifestPayload.CODEC,
                new ManifestPayload(7L, CACHE_KEY, List.of(summary), assets));
        DefinitionAssetSummary decoded = manifest.definitions().get(0);
        assertEquals(lightsSha, decoded.lightsSha256());
        assertEquals(List.of(soundSha), decoded.soundAssetHashes().get("heli_loop"));
        assertEquals(PackAssetRef.KIND_LIGHTS, manifest.assets().get(0).kind());
        assertEquals(PackAssetRef.KIND_SOUND, manifest.assets().get(1).kind());
        assertTrue(VehicleProtocol.isValidKind(PackAssetRef.KIND_SOUND));
        assertTrue(VehicleProtocol.isValidKind(PackAssetRef.KIND_LIGHTS));

        byte[] lightsBytes = "{\"lights\":[]}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] soundBytes = new byte[] {'O', 'g', 'g', 'S', 1, 2, 3};
        AssetDataPayload lightsPayload = roundTrip(AssetDataPayload.CODEC,
                new AssetDataPayload(lightsSha, PackAssetRef.KIND_LIGHTS, "heli.json", lightsBytes));
        AssetDataPayload soundPayload = roundTrip(AssetDataPayload.CODEC,
                new AssetDataPayload(soundSha, PackAssetRef.KIND_SOUND, "loop.ogg", soundBytes));
        assertEquals(PackAssetRef.KIND_LIGHTS, lightsPayload.kind());
        assertEquals(PackAssetRef.KIND_SOUND, soundPayload.kind());
        assertEquals(soundBytes.length, soundPayload.data().length);
    }

    @Test
    void extendedConfigCollectionsAreClampedAtWireBudgets() {
        List<ActuatorSync> ignored = new ArrayList<>();
        List<DoorSync> doors = new ArrayList<>();
        DoorHitbox box = DoorHitbox.DEFAULT;
        for (int i = 0; i < 6; i++) {
            doors.add(new DoorSync("d" + i, "door_l", 10, 3f, box, box, false, true, "", ""));
        }
        ActuatorSync actuators = new ActuatorSync(doors, LightsSync.NONE, GearSync.NONE);
        assertEquals(4, actuators.doors().size());
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            parts.add("part" + i);
        }
        RenderSync render = new RenderSync(parts, List.of());
        assertEquals(32, render.translucentParts().size());
    }

    private static <T extends CustomPacketPayload> T roundTrip(
            StreamCodec<RegistryFriendlyByteBuf, T> codec, T payload) {
        ByteBuf raw = Unpooled.buffer();
        try {
            RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(raw, RegistryAccess.EMPTY);
            codec.encode(buffer, payload);
            return codec.decode(buffer);
        } finally {
            raw.release();
        }
    }
}
