package dev.flymetothemcoo.adapter262.net;

import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import dev.flymetothemcoo.core.ResultCode;
import dev.flymetothemcoo.core.net.ProtocolConstants;
import dev.flymetothemcoo.core.net.VehicleViews.DefView;
import dev.flymetothemcoo.core.net.VehicleViews.FuelView;
import dev.flymetothemcoo.core.net.VehicleViews.InstView;
import dev.flymetothemcoo.core.net.VehicleViews.MatView;
import dev.flymetothemcoo.core.net.VehicleViews.StatsView;
import dev.flymetothemcoo.core.net.VehicleViews.ToggleView;
import dev.flymetothemcoo.core.net.VehicleViews.TuningBoundsView;
import dev.flymetothemcoo.core.net.VehicleViews.TuningStockView;
import dev.flymetothemcoo.core.appearance.OfficialAppearancePresets.AppearancePreset;
import dev.flymetothemcoo.core.pack.AssetIndexEntry;
import dev.flymetothemcoo.core.pack.PackAssetRef;
import dev.flymetothemcoo.core.pack.PackSecurity;
import dev.flymetothemcoo.core.physics.GroundTuningAxes;
import dev.flymetothemcoo.core.physics.OfficialTuningPresets.TuningPreset;
import dev.flymetothemcoo.core.physics.VehicleTuning;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Versioned v4 payload identifiers and codecs ({@code flymetothemcoo:v4/*}).
 *
 * <p>All identifiers are version-prefixed so an older client can never mis-decode a v4 body.
 * Legacy v2/v3 S2C identifiers are only registered (as discard receivers) on the client.</p>
 */
public final class VehicleProtocol {
    public static final String V4_PREFIX = "v4/";
    public static final String LEGACY_V3_PREFIX = "v3/";

    public static final int ACTION_OPEN = 0;
    public static final int ACTION_RESEARCH = 1;
    public static final int ACTION_SUBMIT_MATERIALS = 2;
    public static final int ACTION_CRAFT = 3;
    public static final int ACTION_REPAIR = 4;
    public static final int ACTION_REFUEL = ProtocolConstants.ACTION_REFUEL;
    public static final int ACTION_SUMMON = 6;
    public static final int ACTION_STORE = 7;
    public static final int ACTION_SET_TOGGLE = 8;
    public static final int ACTION_SET_FAVORITE = 9;

    public static final int MAX_ACTION = ACTION_SET_FAVORITE;

    public static final int CAPABILITY_HAS_HIORE = 1;
    public static final int CAPABILITY_HAS_FLIGHT_SIM = 1 << 1;
    public static final int CAPABILITY_HAS_GUI = 1 << 2;
    public static final int CAPABILITY_HAS_HUD = 1 << 3;
    public static final int CAPABILITY_CONTROL_AXES = 1 << 4;
    public static final int CAPABILITY_BODY_AXES = 1 << 5;
    public static final int CAPABILITY_ROTOR_AXES = 1 << 6;
    public static final int CAPABILITY_SPACESHIP_AXES = 1 << 7;
    /** Client capability bit: the client can receive {@code v4/aero_status} frames. */
    public static final int CAPABILITY_AERO_TELEMETRY = 1 << 8;
    public static final int CAPABILITY_AFTERBURNER_KEY = 1 << 9;

    public static final int FEATURE_ASSET_SYNC = 1;
    public static final int FEATURE_GUI_OPS = 1 << 1;
    public static final int FEATURE_AFTERBURNER = 1 << 2;
    public static final int FEATURE_FLIGHT_SIM_HOOK = 1 << 3;
    public static final int FEATURE_GROUND_PHYSICS = 1 << 4;
    public static final int FEATURE_ACTUATORS = 1 << 5;
    public static final int FEATURE_CONTROL_AXES = ProtocolConstants.FEATURE_CONTROL_AXES;
    public static final int FEATURE_BODY_AXES = ProtocolConstants.FEATURE_BODY_AXES;
    public static final int FEATURE_ROTOR_AXES = ProtocolConstants.FEATURE_ROTOR_AXES;
    public static final int FEATURE_SPACESHIP_AXES = ProtocolConstants.FEATURE_SPACESHIP_AXES;
    /** Server feature bit: fixed-wing aero telemetry is available on this connection. */
    public static final int FEATURE_AERO_TELEMETRY = ProtocolConstants.FEATURE_AERO_TELEMETRY;
    /** Optional action 6 on the existing v4 actuator channel. */
    public static final int FEATURE_AFTERBURNER_KEY = 1 << 11;

    public static final int MAX_HELLO_HASHES = 2048;
    public static final int MAX_MANIFEST_DEFINITIONS = 256;
    public static final int MAX_DEFINITION_TEXTURES = 64;
    public static final int MAX_DEFINITION_LANGS = 16;
    public static final int MAX_SOUND_ASSET_KEYS = 64;
    public static final int MAX_SOUND_HASHES_PER_KEY = 16;
    public static final int MAX_MANIFEST_ASSETS = 4096;
    public static final int MAX_MANIFEST_RAW_BYTES = 512 * 1024;
    public static final int MAX_ASSET_DATA_BYTES = 8 * 1024 * 1024;
    public static final int MAX_REQUEST_ID_CHARS = 64;
    public static final int MAX_MESSAGE_KEY_CHARS = 128;
    public static final int MAX_PREVIEW_ENTRIES = 64;
    /** Hard network cap for pack-authored tuning/appearance preset lists. */
    public static final int MAX_PRESETS = 4;
    /** Must stay >= the largest legitimate {@code definition.id} (PackSecurity 128). */
    public static final int MAX_DEFINITION_ID_CHARS = 128;
    /** UUID string form is exactly 36 chars; keep the historical wire cap. */
    public static final int MAX_INSTANCE_ID_CHARS = 36;
    /** Item ids and block tags are resource locations; 128 matches asset-name limits. */
    public static final int MAX_ITEM_ID_CHARS = 128;
    /** Display fallback names are free text; 256 is well above normal pack names (manifest 64). */
    public static final int MAX_DISPLAY_NAME_CHARS = 256;
    /** PackLang keys allow 256 chars; name_key/description_key are lang keys. */
    public static final int MAX_LANG_KEY_CHARS = 256;
    /** DefinitionLoader rejects display descriptions over 512 chars. */
    public static final int MAX_DESCRIPTION_CHARS = 512;
    /** Server-provided safe result messages; never stack traces. */
    public static final int MAX_MESSAGE_CHARS = 512;
    public static final int MAX_TYPE_CHARS = 16;
    /** Flight profiles are fixed enum-like tokens (AIRPLANE, HELICOPTER, ...). */
    public static final int MAX_FLIGHT_PROFILE_CHARS = 32;
    public static final int MAX_STATE_CHARS = 32;

    private VehicleProtocol() {
    }

    public static Identifier v4(String shortName) {
        return Identifier.fromNamespaceAndPath(FlyMeToTheMcoo.MOD_ID, V4_PREFIX + shortName);
    }

    /** @return true for the ten frozen v3 GUI actions {@code 0..9} */
    public static boolean isValidAction(int action) {
        return action >= ACTION_OPEN && action <= MAX_ACTION;
    }

    public static void register() {
        PayloadTypeRegistry.serverboundPlay().register(ClientHelloPayload.TYPE, ClientHelloPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(SyncRequestPayload.TYPE, SyncRequestPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(GuiRequestPayload.TYPE, GuiRequestPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ServerHelloAckPayload.TYPE, ServerHelloAckPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(GuiStatePayload.TYPE, GuiStatePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ManifestPayload.TYPE, ManifestPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().registerLarge(AssetDataPayload.TYPE, AssetDataPayload.CODEC,
                MAX_ASSET_DATA_BYTES);
    }

    public enum HelloReason {
        OK,
        PROTOCOL_MISMATCH,
        SERVER_DISABLED,
        SERVER_FULL
    }

    public record ClientHelloPayload(String protocolVersion, List<String> knownHashes, int capabilities)
            implements CustomPacketPayload {
        public static final Type<ClientHelloPayload> TYPE = new Type<>(v4("client_hello"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ClientHelloPayload> CODEC = StreamCodec.of(
                (buffer, payload) -> {
                    buffer.writeUtf(nullToEmpty(payload.protocolVersion), 16);
                    List<String> hashes = payload.knownHashes == null ? List.of() : payload.knownHashes;
                    int count = Math.min(MAX_HELLO_HASHES, hashes.size());
                    buffer.writeVarInt(count);
                    for (int i = 0; i < count; i++) {
                        buffer.writeUtf(nullToEmpty(hashes.get(i)), 64);
                    }
                    buffer.writeVarInt(payload.capabilities);
                },
                buffer -> {
                    String protocolVersion = ProtocolStrings.readBounded(buffer, 16);
                    int count = Math.min(MAX_HELLO_HASHES, Math.max(0, buffer.readVarInt()));
                    List<String> hashes = new ArrayList<>(count);
                    for (int i = 0; i < count; i++) {
                        hashes.add(ProtocolStrings.readBounded(buffer, 64));
                    }
                    int capabilities = buffer.readVarInt();
                    return new ClientHelloPayload(protocolVersion, hashes, capabilities);
                });

        public ClientHelloPayload(String protocolVersion, List<String> knownHashes) {
            this(protocolVersion, knownHashes, 0);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record ServerHelloAckPayload(
            String serverProtocolVersion,
            boolean accepted,
            HelloReason reason,
            String serverCacheKey,
            int features) implements CustomPacketPayload {
        public static final Type<ServerHelloAckPayload> TYPE = new Type<>(v4("server_hello_ack"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ServerHelloAckPayload> CODEC = StreamCodec.of(
                (buffer, payload) -> {
                    buffer.writeUtf(nullToEmpty(payload.serverProtocolVersion), 16);
                    buffer.writeBoolean(payload.accepted);
                    buffer.writeUtf(payload.reason == null ? HelloReason.SERVER_DISABLED.name()
                            : payload.reason.name(), 32);
                    buffer.writeUtf(nullToEmpty(payload.serverCacheKey), 32);
                    buffer.writeVarInt(payload.features);
                },
                buffer -> new ServerHelloAckPayload(
                        buffer.readUtf(16),
                        buffer.readBoolean(),
                        parseReason(buffer.readUtf(32)),
                        buffer.readUtf(32),
                        buffer.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record SyncRequestPayload(int requestId) implements CustomPacketPayload {
        public static final Type<SyncRequestPayload> TYPE = new Type<>(v4("sync_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SyncRequestPayload> CODEC = StreamCodec.of(
                (buffer, payload) -> buffer.writeVarInt(payload.requestId),
                buffer -> new SyncRequestPayload(buffer.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * One GUI action request. {@code requestId} is a client-generated non-blank unique token used
     * for the server replay window (fresh id for every request, including {@code OPEN}).
     */
    public record GuiRequestPayload(String requestId, int action, String defId, String instanceId,
                                    String itemId, String toggle, boolean value)
            implements CustomPacketPayload {
        public static final Type<GuiRequestPayload> TYPE = new Type<>(v4("gui_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, GuiRequestPayload> CODEC = StreamCodec.of(
                (buffer, payload) -> {
                    buffer.writeUtf(nullToEmpty(payload.requestId), MAX_REQUEST_ID_CHARS);
                    buffer.writeVarInt(payload.action);
                    buffer.writeUtf(nullToEmpty(payload.defId), MAX_DEFINITION_ID_CHARS);
                    buffer.writeUtf(nullToEmpty(payload.instanceId), MAX_INSTANCE_ID_CHARS);
                    buffer.writeUtf(nullToEmpty(payload.itemId), MAX_ITEM_ID_CHARS);
                    buffer.writeUtf(nullToEmpty(payload.toggle), 32);
                    buffer.writeBoolean(payload.value);
                },
                buffer -> new GuiRequestPayload(
                        ProtocolStrings.readBounded(buffer, MAX_REQUEST_ID_CHARS),
                        buffer.readVarInt(),
                        ProtocolStrings.readBounded(buffer, MAX_DEFINITION_ID_CHARS),
                        ProtocolStrings.readBounded(buffer, MAX_INSTANCE_ID_CHARS),
                        ProtocolStrings.readBounded(buffer, MAX_ITEM_ID_CHARS),
                        ProtocolStrings.readBounded(buffer, 32), buffer.readBoolean()));

        public GuiRequestPayload(String requestId, int action, String defId, String instanceId,
                                 String itemId) {
            this(requestId, action, defId, instanceId, itemId, "", false);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Authoritative GUI snapshot plus the structured result of the originating request. The
     * request id is echoed so clients can correlate responses; {@code messageKey} is the i18n key
     * and {@code message} is a safe short fallback only.
     */
    public record GuiStatePayload(String requestId, int experienceLevel, ResultCode resultCode,
                                  String messageKey, String message, List<DefView> defs,
                                  List<InstView> instances, List<String> favorites)
            implements CustomPacketPayload {
        public static final Type<GuiStatePayload> TYPE = new Type<>(v4("gui_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, GuiStatePayload> CODEC = StreamCodec.of(
                (buffer, payload) -> {
                    buffer.writeUtf(nullToEmpty(payload.requestId), MAX_REQUEST_ID_CHARS);
                    buffer.writeVarInt(payload.experienceLevel);
                    ResultCode code = payload.resultCode == null ? ResultCode.OK : payload.resultCode;
                    buffer.writeUtf(code.name(), 32);
                    buffer.writeUtf(nullToEmpty(payload.messageKey), MAX_MESSAGE_KEY_CHARS);
                    buffer.writeUtf(nullToEmpty(payload.message), MAX_MESSAGE_CHARS);
                    buffer.writeVarInt(payload.defs.size());
                    for (DefView def : payload.defs) {
                        buffer.writeUtf(def.id(), MAX_DEFINITION_ID_CHARS);
                        buffer.writeUtf(def.name(), MAX_DISPLAY_NAME_CHARS);
                        buffer.writeUtf(def.nameKey(), MAX_LANG_KEY_CHARS);
                        buffer.writeUtf(def.type(), MAX_TYPE_CHARS);
                        buffer.writeUtf(def.flightProfile(), MAX_FLIGHT_PROFILE_CHARS);
                        buffer.writeVarInt(def.researchLevels());
                        buffer.writeBoolean(def.unlocked());
                        buffer.writeBoolean(def.submitted());
                        buffer.writeBoolean(def.craftable());
                        buffer.writeUtf(def.description(), MAX_DESCRIPTION_CHARS);
                        buffer.writeFloat(def.maxSpeed());
                        buffer.writeVarInt(def.maxAltitude());
                        buffer.writeFloat(def.maxHealth());
                        buffer.writeVarInt(def.maxOwned());
                        buffer.writeBoolean(def.hasAfterburner());
                        buffer.writeFloat(def.fuelCapacity());
                        writeMaterials(buffer, def.craftMaterials(), true);
                        writeMaterials(buffer, def.repairMaterials(), false);
                        buffer.writeVarInt(def.fuels().size());
                        for (FuelView fuel : def.fuels()) {
                            buffer.writeUtf(fuel.itemOrTag(), MAX_ITEM_ID_CHARS);
                            buffer.writeVarInt(fuel.required());
                            buffer.writeVarInt(fuel.available());
                            buffer.writeFloat(fuel.fuelValue());
                        }
                        writeTuningBounds(buffer, def.tuningBounds());
                        writeTuningStock(buffer, def.stockValues());
                        writePackTuningPresets(buffer, def.packTuningPresets());
                        writePackAppearancePresets(buffer, def.packAppearancePresets());
                    }
                    buffer.writeVarInt(payload.instances.size());
                    for (InstView inst : payload.instances) {
                        buffer.writeUtf(inst.instanceId(), MAX_INSTANCE_ID_CHARS);
                        buffer.writeUtf(inst.defId(), MAX_DEFINITION_ID_CHARS);
                        buffer.writeUtf(inst.name(), MAX_DISPLAY_NAME_CHARS);
                        buffer.writeUtf(inst.nameKey(), MAX_LANG_KEY_CHARS);
                        buffer.writeFloat(inst.health());
                        buffer.writeFloat(inst.maxHealth());
                        buffer.writeFloat(inst.fuel());
                        buffer.writeFloat(inst.maxFuel());
                        buffer.writeUtf(inst.state(), MAX_STATE_CHARS);
                        writeToggles(buffer, inst.toggles());
                        writeStats(buffer, inst.stats());
                        buffer.writeLong(inst.lastUsedAt());
                        writeTuning(buffer, inst.tuning());
                        dev.flymetothemcoo.adapter262.net.AppearanceCodec.write(buffer,
                                inst.appearance());
                    }
                    List<String> favorites = payload.favorites == null ? List.of() : payload.favorites;
                    buffer.writeVarInt(favorites.size());
                    for (String favorite : favorites) {
                        buffer.writeUtf(favorite, MAX_DEFINITION_ID_CHARS);
                    }
                },
                buffer -> {
                    String requestId = ProtocolStrings.readBounded(buffer, MAX_REQUEST_ID_CHARS);
                    int experienceLevel = buffer.readVarInt();
                    ResultCode resultCode = ResultCode.byName(buffer.readUtf(32));
                    String messageKey = ProtocolStrings.readBounded(buffer, MAX_MESSAGE_KEY_CHARS);
                    String message = ProtocolStrings.readBounded(buffer, MAX_MESSAGE_CHARS);
                    int defCount = Math.min(MAX_MANIFEST_DEFINITIONS, Math.max(0, buffer.readVarInt()));
                    List<DefView> defs = new ArrayList<>(defCount);
                    for (int i = 0; i < defCount; i++) {
                        String id = ProtocolStrings.readBounded(buffer, MAX_DEFINITION_ID_CHARS);
                        String name = ProtocolStrings.readBounded(buffer, MAX_DISPLAY_NAME_CHARS);
                        String nameKey = ProtocolStrings.readBounded(buffer, MAX_LANG_KEY_CHARS);
                        String type = ProtocolStrings.readBounded(buffer, MAX_TYPE_CHARS);
                        String flightProfile = ProtocolStrings.readBounded(buffer,
                                MAX_FLIGHT_PROFILE_CHARS);
                        int researchLevels = buffer.readVarInt();
                        boolean unlocked = buffer.readBoolean();
                        boolean submitted = buffer.readBoolean();
                        boolean craftable = buffer.readBoolean();
                        String description = ProtocolStrings.readBounded(buffer,
                                MAX_DESCRIPTION_CHARS);
                        float maxSpeed = buffer.readFloat();
                        int maxAltitude = buffer.readVarInt();
                        float maxHealth = buffer.readFloat();
                        int maxOwned = buffer.readVarInt();
                        boolean hasAfterburner = buffer.readBoolean();
                        float fuelCapacity = buffer.readFloat();
                        List<MatView> craftMaterials = readMaterials(buffer, true);
                        List<MatView> repairMaterials = readMaterials(buffer, false);
                        int fuelCount = Math.min(MAX_PREVIEW_ENTRIES,
                                Math.max(0, buffer.readVarInt()));
                        List<FuelView> fuels = new ArrayList<>(fuelCount);
                        for (int j = 0; j < fuelCount; j++) {
                            fuels.add(new FuelView(
                                    ProtocolStrings.readBounded(buffer, MAX_ITEM_ID_CHARS),
                                    buffer.readVarInt(), buffer.readVarInt(), buffer.readFloat()));
                        }
                        TuningBoundsView tuningBounds = readTuningBounds(buffer);
                        TuningStockView stockValues = readTuningStock(buffer);
                        List<TuningPreset> packTuningPresets = readPackTuningPresets(buffer);
                        List<AppearancePreset> packAppearancePresets =
                                readPackAppearancePresets(buffer);
                        defs.add(new DefView(id, name, nameKey, type, researchLevels, unlocked, submitted,
                                craftMaterials, repairMaterials, fuels, craftable, description,
                                maxSpeed, maxAltitude, maxHealth, maxOwned, hasAfterburner,
                                fuelCapacity, tuningBounds, flightProfile, stockValues,
                                packTuningPresets, packAppearancePresets));
                    }
                    int instCount = Math.min(MAX_MANIFEST_DEFINITIONS, Math.max(0, buffer.readVarInt()));
                    List<InstView> instances = new ArrayList<>(instCount);
                    for (int i = 0; i < instCount; i++) {
                        instances.add(new InstView(
                                ProtocolStrings.readBounded(buffer, MAX_INSTANCE_ID_CHARS),
                                ProtocolStrings.readBounded(buffer, MAX_DEFINITION_ID_CHARS),
                                ProtocolStrings.readBounded(buffer, MAX_DISPLAY_NAME_CHARS),
                                ProtocolStrings.readBounded(buffer, MAX_LANG_KEY_CHARS),
                                buffer.readFloat(), buffer.readFloat(),
                                buffer.readFloat(), buffer.readFloat(),
                                ProtocolStrings.readBounded(buffer, MAX_STATE_CHARS),
                                readToggles(buffer), readStats(buffer), buffer.readLong(),
                                readTuning(buffer),
                                dev.flymetothemcoo.adapter262.net.AppearanceCodec.read(buffer)));
                    }
                    int favoriteCount = Math.min(MAX_MANIFEST_DEFINITIONS,
                            Math.max(0, buffer.readVarInt()));
                    List<String> favorites = new ArrayList<>(favoriteCount);
                    for (int i = 0; i < favoriteCount; i++) {
                        favorites.add(ProtocolStrings.readBounded(buffer, MAX_DEFINITION_ID_CHARS));
                    }
                    return new GuiStatePayload(requestId, experienceLevel, resultCode, messageKey,
                            message, defs, instances, favorites);
                });

        public GuiStatePayload {
            requestId = requestId == null ? "" : requestId;
            resultCode = resultCode == null ? ResultCode.OK : resultCode;
            messageKey = messageKey == null || messageKey.isBlank()
                    ? resultCode.messageKey() : messageKey;
            message = message == null ? "" : message;
            defs = defs == null ? List.of() : List.copyOf(defs);
            instances = instances == null ? List.of() : List.copyOf(instances);
            favorites = favorites == null ? List.of() : List.copyOf(favorites);
        }

        public GuiStatePayload(String requestId, int experienceLevel, ResultCode resultCode,
                               String message, List<DefView> defs, List<InstView> instances,
                               List<String> favorites) {
            this(requestId, experienceLevel, resultCode, resultCode.messageKey(), message,
                    defs, instances, favorites);
        }

        public boolean ok() {
            return resultCode == ResultCode.OK;
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static void writePackTuningPresets(RegistryFriendlyByteBuf buffer,
                                               List<TuningPreset> presets) {
        List<TuningPreset> value = presets == null ? List.of() : presets;
        int count = Math.min(MAX_PRESETS, value.size());
        buffer.writeVarInt(count);
        for (int index = 0; index < count; index++) {
            TuningPreset preset = value.get(index);
            if (preset == null) {
                buffer.writeUtf("", MAX_DEFINITION_ID_CHARS);
                buffer.writeUtf("", MAX_LANG_KEY_CHARS);
                buffer.writeUtf("", MAX_DISPLAY_NAME_CHARS);
                buffer.writeUtf("", MAX_LANG_KEY_CHARS);
                buffer.writeUtf("", MAX_DESCRIPTION_CHARS);
                writeTuning(buffer, VehicleTuning.STOCK);
                continue;
            }
            buffer.writeUtf(nullToEmpty(preset.id()), MAX_DEFINITION_ID_CHARS);
            buffer.writeUtf(nullToEmpty(preset.nameKey()), MAX_LANG_KEY_CHARS);
            buffer.writeUtf(nullToEmpty(preset.fallbackName()), MAX_DISPLAY_NAME_CHARS);
            buffer.writeUtf(nullToEmpty(preset.descKey()), MAX_LANG_KEY_CHARS);
            buffer.writeUtf(nullToEmpty(preset.fallbackDesc()), MAX_DESCRIPTION_CHARS);
            writeTuning(buffer, preset.tuning());
        }
    }

    private static List<TuningPreset> readPackTuningPresets(RegistryFriendlyByteBuf buffer) {
        int count = Math.min(MAX_PRESETS, Math.max(0, buffer.readVarInt()));
        List<TuningPreset> result = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            String id = ProtocolStrings.readBounded(buffer, MAX_DEFINITION_ID_CHARS);
            String nameKey = ProtocolStrings.readBounded(buffer, MAX_LANG_KEY_CHARS);
            String fallbackName = ProtocolStrings.readBounded(buffer, MAX_DISPLAY_NAME_CHARS);
            String descKey = ProtocolStrings.readBounded(buffer, MAX_LANG_KEY_CHARS);
            String fallbackDesc = ProtocolStrings.readBounded(buffer, MAX_DESCRIPTION_CHARS);
            result.add(new TuningPreset(id, nameKey, fallbackName, descKey, fallbackDesc,
                    readTuning(buffer)));
        }
        return List.copyOf(result);
    }

    private static void writePackAppearancePresets(RegistryFriendlyByteBuf buffer,
                                                   List<AppearancePreset> presets) {
        List<AppearancePreset> value = presets == null ? List.of() : presets;
        int count = Math.min(MAX_PRESETS, value.size());
        buffer.writeVarInt(count);
        for (int index = 0; index < count; index++) {
            AppearancePreset preset = value.get(index);
            if (preset == null) {
                buffer.writeUtf("", MAX_DEFINITION_ID_CHARS);
                buffer.writeUtf("", MAX_LANG_KEY_CHARS);
                buffer.writeUtf("", MAX_DISPLAY_NAME_CHARS);
                buffer.writeUtf("", MAX_LANG_KEY_CHARS);
                buffer.writeUtf("", MAX_DESCRIPTION_CHARS);
                AppearanceCodec.write(buffer, null);
                continue;
            }
            buffer.writeUtf(nullToEmpty(preset.id()), MAX_DEFINITION_ID_CHARS);
            buffer.writeUtf(nullToEmpty(preset.nameKey()), MAX_LANG_KEY_CHARS);
            buffer.writeUtf(nullToEmpty(preset.fallbackName()), MAX_DISPLAY_NAME_CHARS);
            buffer.writeUtf(nullToEmpty(preset.descKey()), MAX_LANG_KEY_CHARS);
            buffer.writeUtf(nullToEmpty(preset.fallbackDesc()), MAX_DESCRIPTION_CHARS);
            AppearanceCodec.write(buffer, preset.appearance());
        }
    }

    private static List<AppearancePreset> readPackAppearancePresets(
            RegistryFriendlyByteBuf buffer) {
        int count = Math.min(MAX_PRESETS, Math.max(0, buffer.readVarInt()));
        List<AppearancePreset> result = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            String id = ProtocolStrings.readBounded(buffer, MAX_DEFINITION_ID_CHARS);
            String nameKey = ProtocolStrings.readBounded(buffer, MAX_LANG_KEY_CHARS);
            String fallbackName = ProtocolStrings.readBounded(buffer, MAX_DISPLAY_NAME_CHARS);
            String descKey = ProtocolStrings.readBounded(buffer, MAX_LANG_KEY_CHARS);
            String fallbackDesc = ProtocolStrings.readBounded(buffer, MAX_DESCRIPTION_CHARS);
            result.add(new AppearancePreset(id, nameKey, fallbackName, descKey, fallbackDesc,
                    AppearanceCodec.read(buffer)));
        }
        return List.copyOf(result);
    }

    private static void writeMaterials(RegistryFriendlyByteBuf buffer, List<MatView> materials,
                                       boolean withSubmitted) {
        buffer.writeVarInt(materials.size());
        for (MatView mat : materials) {
            buffer.writeUtf(mat.itemOrTag(), MAX_ITEM_ID_CHARS);
            buffer.writeVarInt(mat.required());
            buffer.writeVarInt(mat.available());
            if (withSubmitted) {
                buffer.writeVarInt(mat.submitted());
            }
        }
    }

    private static List<MatView> readMaterials(RegistryFriendlyByteBuf buffer,
                                               boolean withSubmitted) {
        int count = Math.min(MAX_PREVIEW_ENTRIES, Math.max(0, buffer.readVarInt()));
        List<MatView> materials = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String item = ProtocolStrings.readBounded(buffer, MAX_ITEM_ID_CHARS);
            int required = buffer.readVarInt();
            int available = buffer.readVarInt();
            int submitted = withSubmitted ? buffer.readVarInt() : 0;
            materials.add(new MatView(item, required, available, submitted));
        }
        return materials;
    }

    private static void writeToggles(RegistryFriendlyByteBuf buffer, ToggleView toggles) {
        ToggleView value = toggles == null
                ? new ToggleView(false, false, false, false) : toggles;
        buffer.writeBoolean(value.afterburner());
        buffer.writeBoolean(value.flightSimulator());
        buffer.writeBoolean(value.lowFuelAlert());
        buffer.writeBoolean(value.lowHealthAlert());
    }

    private static ToggleView readToggles(RegistryFriendlyByteBuf buffer) {
        return new ToggleView(buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean(),
                buffer.readBoolean());
    }

    private static void writeStats(RegistryFriendlyByteBuf buffer, StatsView stats) {
        StatsView value = stats == null
                ? new StatsView(0.0, 0.0, 0L, 0, 0, 0) : stats;
        buffer.writeDouble(value.distanceTraveled());
        buffer.writeDouble(value.fuelConsumed());
        buffer.writeLong(value.repairMaterialsUsed());
        buffer.writeVarInt(value.refuelCount());
        buffer.writeVarInt(value.summonCount());
        buffer.writeVarInt(value.repairCount());
    }

    private static StatsView readStats(RegistryFriendlyByteBuf buffer) {
        return new StatsView(buffer.readDouble(), buffer.readDouble(), buffer.readLong(),
                buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt());
    }

    private static void writeTuningBounds(RegistryFriendlyByteBuf buffer,
                                          TuningBoundsView bounds) {
        TuningBoundsView value = bounds == null ? TuningBoundsView.LOCKED : bounds;
        buffer.writeFloat(value.gearMin());
        buffer.writeFloat(value.gearMax());
        buffer.writeFloat(value.driftMin());
        buffer.writeFloat(value.driftMax());
        buffer.writeFloat(value.brakeMin());
        buffer.writeFloat(value.brakeMax());
        buffer.writeFloat(value.suspensionMin());
        buffer.writeFloat(value.suspensionMax());
        buffer.writeFloat(value.steeringMin());
        buffer.writeFloat(value.steeringMax());
        buffer.writeBoolean(value.hasDrivetrain());
        buffer.writeUtf(value.drivetrainType(), 16);
        buffer.writeFloat(value.stockFrontTorqueRatio());
        buffer.writeFloat(value.stockLsdAccel());
        buffer.writeFloat(value.stockLsdCoast());
    }

    private static TuningBoundsView readTuningBounds(RegistryFriendlyByteBuf buffer) {
        return new TuningBoundsView(
                buffer.readFloat(), buffer.readFloat(),
                buffer.readFloat(), buffer.readFloat(),
                buffer.readFloat(), buffer.readFloat(),
                buffer.readFloat(), buffer.readFloat(),
                buffer.readFloat(), buffer.readFloat(),
                buffer.readBoolean(), ProtocolStrings.readBounded(buffer, 16),
                buffer.readFloat(), buffer.readFloat(), buffer.readFloat());
    }

    private static void writeTuningStock(RegistryFriendlyByteBuf buffer, TuningStockView stock) {
        TuningStockView value = stock == null ? TuningStockView.EMPTY : stock;
        buffer.writeFloat(value.maxForwardSpeedMps());
        buffer.writeFloat(value.accelerationMps2());
        buffer.writeFloat(value.gripG());
        buffer.writeFloat(value.brakingMps2());
        buffer.writeFloat(value.suspensionStiffness());
        buffer.writeFloat(value.turnRateMaxDegPerSec());
        buffer.writeFloat(value.fuelConsumption());
        buffer.writeFloat(value.auxiliary());
    }

    private static TuningStockView readTuningStock(RegistryFriendlyByteBuf buffer) {
        return new TuningStockView(
                buffer.readFloat(), buffer.readFloat(), buffer.readFloat(), buffer.readFloat(),
                buffer.readFloat(), buffer.readFloat(), buffer.readFloat(), buffer.readFloat());
    }

    private static void writeTuning(RegistryFriendlyByteBuf buffer, VehicleTuning tuning) {
        VehicleTuning value = tuning == null ? VehicleTuning.STOCK : tuning;
        buffer.writeFloat(value.gearRatio());
        buffer.writeFloat(value.driftBalance());
        buffer.writeFloat(value.brakeBias());
        buffer.writeFloat(value.suspension());
        buffer.writeFloat(value.steeringRatio());
        buffer.writeFloat(value.diffSplit());
        buffer.writeFloat(value.diffAccel());
        buffer.writeFloat(value.diffCoast());
        buffer.writeUtf(value.presetName(), VehicleTuning.MAX_PRESET_NAME_CHARS);
        GroundTuningAxes advanced = value.advanced() == null
                ? GroundTuningAxes.STOCK : value.advanced();
        for (int axis = 0; axis < GroundTuningAxes.AXIS_COUNT; axis++) {
            buffer.writeFloat(advanced.axis(axis));
        }
    }

    private static VehicleTuning readTuning(RegistryFriendlyByteBuf buffer) {
        float gearRatio = buffer.readFloat();
        float driftBalance = buffer.readFloat();
        float brakeBias = buffer.readFloat();
        float suspension = buffer.readFloat();
        float steeringRatio = buffer.readFloat();
        float diffSplit = buffer.readFloat();
        float diffAccel = buffer.readFloat();
        float diffCoast = buffer.readFloat();
        String name = ProtocolStrings.readBounded(buffer, VehicleTuning.MAX_PRESET_NAME_CHARS);
        float[] advanced = new float[GroundTuningAxes.AXIS_COUNT];
        for (int axis = 0; axis < GroundTuningAxes.AXIS_COUNT; axis++) {
            advanced[axis] = buffer.readFloat();
        }
        return VehicleTuning.sanitize(gearRatio, driftBalance, brakeBias, suspension,
                steeringRatio, diffSplit, diffAccel, diffCoast, name,
                GroundTuningAxes.fromArray(advanced, 0));
    }

    /**
     * Per-definition asset wiring. The global {@code assets[]} index is content-addressed, so the
     * definition summaries are what let the client bind {@code definitionId -> modelSha256} and
     * texture aliases without duplicating bytes in the manifest.
     */
    public record DefinitionAssetSummary(
            String id,
            String modelFile,
            String modelSha256,
            List<ManifestFileRef> textures,
            List<ManifestFileRef> langFiles,
            String lightsSha256,
            Map<String, List<String>> soundAssetHashes) {
        public DefinitionAssetSummary {
            textures = textures == null ? List.of() : List.copyOf(textures);
            langFiles = langFiles == null ? List.of() : List.copyOf(langFiles);
            lightsSha256 = lightsSha256 == null ? "" : lightsSha256;
            if (!lightsSha256.isEmpty() && !PackSecurity.isValidSha256(lightsSha256)) {
                throw new IllegalArgumentException("Invalid lights SHA-256 hash: " + lightsSha256);
            }
            Map<String, List<String>> normalized = new LinkedHashMap<>();
            if (soundAssetHashes != null) {
                for (Map.Entry<String, List<String>> entry : soundAssetHashes.entrySet()) {
                    if (normalized.size() >= MAX_SOUND_ASSET_KEYS) {
                        break;
                    }
                    String key = entry.getKey() == null ? "" : entry.getKey().trim();
                    if (key.isEmpty() || key.length() > MAX_REQUEST_ID_CHARS) {
                        throw new IllegalArgumentException("Invalid sound asset key: " + key);
                    }
                    List<String> hashes = new ArrayList<>();
                    if (entry.getValue() != null) {
                        for (String hash : entry.getValue()) {
                            if (hashes.size() >= MAX_SOUND_HASHES_PER_KEY) {
                                break;
                            }
                            if (!PackSecurity.isValidSha256(hash)) {
                                throw new IllegalArgumentException("Invalid sound SHA-256 hash: " + hash);
                            }
                            hashes.add(hash);
                        }
                    }
                    normalized.put(key, List.copyOf(hashes));
                }
            }
            soundAssetHashes = Collections.unmodifiableMap(new LinkedHashMap<>(normalized));
        }

        /** Compatibility constructor for pre-v4 summaries without light/sound wiring. */
        public DefinitionAssetSummary(String id, String modelFile, String modelSha256,
                                      List<ManifestFileRef> textures,
                                      List<ManifestFileRef> langFiles) {
            this(id, modelFile, modelSha256, textures, langFiles, "", Map.of());
        }
    }

    public record ManifestFileRef(String fileName, String sha256) {
        public ManifestFileRef {
            fileName = PackSecurity.sanitizeFileName(fileName);
            if (!PackSecurity.isValidSha256(sha256)) {
                throw new IllegalArgumentException("Invalid SHA-256 hash: " + sha256);
            }
        }
    }

    public record ManifestPayload(long manifestVersion, String serverCacheKey,
                                  List<DefinitionAssetSummary> definitions,
                                  List<AssetIndexEntry> assets)
            implements CustomPacketPayload {
        public static final Type<ManifestPayload> TYPE = new Type<>(v4("manifest"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ManifestPayload> CODEC = StreamCodec.of(
                (buffer, payload) -> {
                    int start = buffer.writerIndex();
                    buffer.writeLong(payload.manifestVersion);
                    buffer.writeUtf(nullToEmpty(payload.serverCacheKey), 32);
                    buffer.writeVarInt(payload.definitions.size());
                    for (DefinitionAssetSummary def : payload.definitions) {
                        buffer.writeUtf(nullToEmpty(def.id()), MAX_DEFINITION_ID_CHARS);
                        buffer.writeUtf(nullToEmpty(def.modelFile()), 128);
                        buffer.writeUtf(nullToEmpty(def.modelSha256()), 64);
                        buffer.writeVarInt(def.textures().size());
                        for (ManifestFileRef texture : def.textures()) {
                            buffer.writeUtf(texture.fileName(), 128);
                            buffer.writeUtf(texture.sha256(), 64);
                        }
                        buffer.writeVarInt(def.langFiles().size());
                        for (ManifestFileRef lang : def.langFiles()) {
                            buffer.writeUtf(lang.fileName(), 128);
                            buffer.writeUtf(lang.sha256(), 64);
                        }
                        buffer.writeUtf(nullToEmpty(def.lightsSha256()), 64);
                        buffer.writeVarInt(def.soundAssetHashes().size());
                        for (Map.Entry<String, List<String>> entry
                                : def.soundAssetHashes().entrySet()) {
                            buffer.writeUtf(entry.getKey(), MAX_REQUEST_ID_CHARS);
                            buffer.writeVarInt(entry.getValue().size());
                            for (String hash : entry.getValue()) {
                                buffer.writeUtf(hash, 64);
                            }
                        }
                    }
                    buffer.writeVarInt(payload.assets.size());
                    for (AssetIndexEntry entry : payload.assets) {
                        buffer.writeUtf(entry.sha256(), 64);
                        buffer.writeUtf(entry.kind(), 16);
                        buffer.writeUtf(entry.fileName(), 128);
                        buffer.writeVarInt(entry.sizeBytes());
                    }
                    if (buffer.writerIndex() - start > MAX_MANIFEST_RAW_BYTES) {
                        throw new IllegalArgumentException("MANIFEST_TOO_LARGE");
                    }
                },
                buffer -> {
                    long version = buffer.readLong();
                    String serverCacheKey = buffer.readUtf(32);
                    int defCount = Math.min(MAX_MANIFEST_DEFINITIONS, Math.max(0, buffer.readVarInt()));
                    List<DefinitionAssetSummary> defs = new ArrayList<>(defCount);
                    for (int i = 0; i < defCount; i++) {
                        String id = ProtocolStrings.readBounded(buffer, MAX_DEFINITION_ID_CHARS);
                        String modelFile = buffer.readUtf(128);
                        String modelSha = buffer.readUtf(64);
                        int texCount = Math.min(MAX_DEFINITION_TEXTURES,
                                Math.max(0, buffer.readVarInt()));
                        List<ManifestFileRef> textures = new ArrayList<>(texCount);
                        for (int j = 0; j < texCount; j++) {
                            textures.add(new ManifestFileRef(buffer.readUtf(128), buffer.readUtf(64)));
                        }
                        int langCount = Math.min(MAX_DEFINITION_LANGS,
                                Math.max(0, buffer.readVarInt()));
                        List<ManifestFileRef> langFiles = new ArrayList<>(langCount);
                        for (int j = 0; j < langCount; j++) {
                            langFiles.add(new ManifestFileRef(buffer.readUtf(128), buffer.readUtf(64)));
                        }
                        String lightsSha = buffer.readUtf(64);
                        int soundKeyCount = Math.min(MAX_SOUND_ASSET_KEYS,
                                Math.max(0, buffer.readVarInt()));
                        Map<String, List<String>> soundHashes = new LinkedHashMap<>();
                        for (int j = 0; j < soundKeyCount; j++) {
                            String key = buffer.readUtf(MAX_REQUEST_ID_CHARS);
                            int hashCount = Math.min(MAX_SOUND_HASHES_PER_KEY,
                                    Math.max(0, buffer.readVarInt()));
                            List<String> hashes = new ArrayList<>(hashCount);
                            for (int k = 0; k < hashCount; k++) {
                                hashes.add(buffer.readUtf(64));
                            }
                            soundHashes.put(key, hashes);
                        }
                        defs.add(new DefinitionAssetSummary(id, modelFile, modelSha, textures,
                                langFiles, lightsSha, soundHashes));
                    }
                    int assetCount = Math.min(MAX_MANIFEST_ASSETS, Math.max(0, buffer.readVarInt()));
                    List<AssetIndexEntry> assets = new ArrayList<>(assetCount);
                    for (int i = 0; i < assetCount; i++) {
                        assets.add(new AssetIndexEntry(
                                buffer.readUtf(64), buffer.readUtf(16), buffer.readUtf(128),
                                buffer.readVarInt()));
                    }
                    return new ManifestPayload(version, serverCacheKey, defs, assets);
                });

        /** Legacy accessor retained for the current PoC garage screen and tests. */
        public List<String> activeDefinitionIds() {
            List<String> ids = new ArrayList<>(definitions.size());
            for (DefinitionAssetSummary def : definitions) {
                ids.add(def.id());
            }
            return List.copyOf(ids);
        }

        /** Legacy accessor: manifest version. */
        public long definitionVersion() {
            return manifestVersion;
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Content-addressed asset bytes. Deliberately has no {@code definitionId}: a shared texture is
     * transferred exactly once ({@code VEHICLE_PACK_SPEC.md} §6.5).
     */
    public record AssetDataPayload(String sha256, String kind, String fileName, byte[] data)
            implements CustomPacketPayload {
        public static final Type<AssetDataPayload> TYPE = new Type<>(v4("asset_data"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AssetDataPayload> CODEC = StreamCodec.of(
                (buffer, payload) -> {
                    buffer.writeUtf(nullToEmpty(payload.sha256()), 64);
                    buffer.writeUtf(nullToEmpty(payload.kind()), 16);
                    buffer.writeUtf(nullToEmpty(payload.fileName()), 128);
                    byte[] data = payload.data == null ? new byte[0] : payload.data;
                    if (data.length > MAX_ASSET_DATA_BYTES) {
                        throw new IllegalArgumentException("ASSET_DATA_TOO_LARGE");
                    }
                    buffer.writeByteArray(data);
                },
                buffer -> {
                    String sha = buffer.readUtf(64);
                    String kind = buffer.readUtf(16);
                    String fileName = buffer.readUtf(128);
                    int size = buffer.readVarInt();
                    if (size < 0 || size > MAX_ASSET_DATA_BYTES) {
                        throw new IllegalArgumentException("ASSET_DATA_TOO_LARGE");
                    }
                    byte[] data = new byte[size];
                    buffer.readBytes(data);
                    return new AssetDataPayload(sha, kind, fileName, data);
                });

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static HelloReason parseReason(String value) {
        try {
            return HelloReason.valueOf(value);
        } catch (IllegalArgumentException exception) {
            return HelloReason.SERVER_DISABLED;
        }
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    /** True when the kind is a known content-addressed asset kind. */
    public static boolean isValidKind(String kind) {
        return PackAssetRef.KIND_MODEL.equals(kind)
                || PackAssetRef.KIND_TEXTURE.equals(kind)
                || PackAssetRef.KIND_LANG.equals(kind)
                || PackAssetRef.KIND_SOUND.equals(kind)
                || PackAssetRef.KIND_LIGHTS.equals(kind);
    }
}
