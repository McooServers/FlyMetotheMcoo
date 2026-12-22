package dev.flymetothemcoo.adapter262.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flymetothemcoo.adapter262.VehicleNetworking.ApplyGroundTuningPayload;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol.GuiStatePayload;
import dev.flymetothemcoo.core.ResultCode;
import dev.flymetothemcoo.core.gui.TuningDraftSyncLogic;
import dev.flymetothemcoo.core.net.VehicleViews.DefView;
import dev.flymetothemcoo.core.net.VehicleViews.InstView;
import dev.flymetothemcoo.core.net.VehicleViews.StatsView;
import dev.flymetothemcoo.core.net.VehicleViews.ToggleView;
import dev.flymetothemcoo.core.net.VehicleViews.TuningBoundsView;
import dev.flymetothemcoo.core.net.VehicleViews.TuningStockView;
import dev.flymetothemcoo.core.physics.GroundTuningAxes;
import dev.flymetothemcoo.core.physics.VehicleTuning;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.List;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import org.junit.jupiter.api.Test;

/** v4 Phase 7B Slice 2 wire contracts: tuning views and the apply channel. */
class GroundTuningProtocolTest {
    private static final String INSTANCE_ID = "01234567-89ab-cdef-0123-456789abcdef";

    @Test
    void guiStateRoundTripsTuningBoundsAndPersistedTuning() {
        TuningBoundsView bounds = new TuningBoundsView(
                -0.7f, 0.7f, -0.6f, 0.65f, -0.7f, 0.7f, -0.75f, 0.7f, -0.7f, 0.7f,
                true, "AWD", 0.4f, 0.2f, 0.1f);
        DefView def = new DefView("p:car", "Car", "vehicle.car.name", "GROUND", 0, true, false,
                List.of(), List.of(), List.of(), false, "", 30f, 0, 100f, 1, false, 100f,
                bounds);
        VehicleTuning tuning = new VehicleTuning(0.25f, -0.5f, 0.1f, 0.2f, -0.3f,
                0.4f, -0.2f, 0.1f, "Hill");
        InstView instance = new InstView(INSTANCE_ID, "p:car", "Car", "vehicle.car.name",
                100f, 100f, 50f, 60f, "STORED", new ToggleView(false, false, false, false),
                new StatsView(0, 0, 0L, 0, 0, 0), 0L, tuning);
        GuiStatePayload decoded = roundTrip(GuiStatePayload.CODEC,
                new GuiStatePayload("req", 0, ResultCode.OK, "", List.of(def), List.of(instance),
                        List.of()));
        TuningBoundsView decodedBounds = decoded.defs().get(0).tuningBounds();
        assertEquals(-0.7f, decodedBounds.gearMin());
        assertEquals(0.7f, decodedBounds.gearMax());
        assertTrue(decodedBounds.hasDrivetrain());
        assertEquals("AWD", decodedBounds.drivetrainType());
        assertEquals(0.4f, decodedBounds.stockFrontTorqueRatio());
        assertEquals(0.2f, decodedBounds.stockLsdAccel());
        assertEquals(0.1f, decodedBounds.stockLsdCoast());
        assertEquals(tuning, decoded.instances().get(0).tuning());
    }

    @Test
    void guiStateRoundTripsTuningStockView() {
        TuningStockView stock = new TuningStockView(28f, 7.5f, 0.9f, 14f, 0.55f, 90f, 3.2f, 0f);
        TuningBoundsView bounds = new TuningBoundsView(
                -0.7f, 0.7f, -0.6f, 0.65f, -0.7f, 0.7f, -0.75f, 0.7f, -0.7f, 0.7f,
                true, "AWD", 0.4f, 0.2f, 0.1f);
        DefView def = new DefView("p:car", "Car", "vehicle.car.name", "GROUND", 0, true, false,
                List.of(), List.of(), List.of(), false, "", 30f, 0, 100f, 1, false, 100f,
                bounds, "GROUND_BASIC", stock);
        GuiStatePayload decoded = roundTrip(GuiStatePayload.CODEC,
                new GuiStatePayload("req", 0, ResultCode.OK, "", List.of(def), List.of(),
                        List.of()));
        assertEquals(stock, decoded.defs().get(0).stockValues());
    }

    @Test
    void appliedTuningEchoesAfterGuiStateRoundTripAndReopenUsesServerValue() {
        TuningStockView stock = new TuningStockView(28f, 7.5f, 0.9f, 14f, 0.55f, 90f, 3.2f, 0f);
        TuningBoundsView bounds = new TuningBoundsView(
                -0.7f, 0.7f, -0.6f, 0.65f, -0.7f, 0.7f, -0.75f, 0.7f, -0.7f, 0.7f,
                true, "AWD", 0.4f, 0.2f, 0.1f);
        DefView def = new DefView("p:car", "Car", "vehicle.car.name", "GROUND", 0, true, false,
                List.of(), List.of(), List.of(), false, "", 30f, 0, 100f, 1, false, 100f,
                bounds, "GROUND_BASIC", stock);
        VehicleTuning saved = new VehicleTuning(
                0.31f, -0.22f, 0.13f, 0.44f, -0.35f, 0.2f, -0.1f, 0.05f, "Hill");
        InstView instance = new InstView(INSTANCE_ID, "p:car", "Car", "vehicle.car.name",
                100f, 100f, 50f, 60f, "STORED", new ToggleView(false, false, false, false),
                new StatsView(0, 0, 0L, 0, 0, 0), 0L, saved);
        GuiStatePayload decoded = roundTrip(GuiStatePayload.CODEC,
                new GuiStatePayload("req", 0, ResultCode.OK, "", List.of(def), List.of(instance),
                        List.of()));
        VehicleTuning echoed = decoded.instances().get(0).tuning();
        assertEquals(saved, echoed, "the saved axes must survive the GuiStatePayload echo");
        assertEquals(saved, TuningDraftSyncLogic.initialDraft(decoded.instances().get(0)),
                "reopening the editor must seed the draft from the server snapshot");
        assertFalse(echoed.isStock(), "the reopened draft must not reset to stock");
    }

    @Test
    void legacyViewConstructorsDefaultToLockedAndStock() {
        DefView def = new DefView("p:car", "Car", "GROUND", 0, true, false, List.of(), List.of(),
                List.of(), false);
        InstView instance = new InstView(INSTANCE_ID, "p:car", "Car", 100f, 100f, 50f, 60f,
                "STORED", new ToggleView(false, false, false, false),
                new StatsView(0, 0, 0L, 0, 0, 0), 0L);
        assertEquals(TuningBoundsView.LOCKED, def.tuningBounds());
        assertEquals(VehicleTuning.STOCK, instance.tuning());
    }

    @Test
    void applyGroundTuningPayloadRoundTripsAndValidatesAxes() {
        ApplyGroundTuningPayload payload = new ApplyGroundTuningPayload(INSTANCE_ID,
                0.1f, -0.2f, 0.3f, -0.4f, 0.5f, -0.6f, 0.7f, -0.8f, "Preset", 41);
        assertEquals(payload, roundTrip(ApplyGroundTuningPayload.CODEC, payload));
        assertTrue(payload.hasValidAxes());
        assertFalse(new ApplyGroundTuningPayload(INSTANCE_ID, Float.NaN, 0f, 0f, 0f, 0f, 0f,
                0f, 0f, "", 1).hasValidAxes());
        assertFalse(new ApplyGroundTuningPayload(INSTANCE_ID, 0f, 0f, 0f, 0f, 0f, 0f, 0f,
                1.01f, "", 1).hasValidAxes());
    }

    @Test
    void guiStateRoundTripsEveryAdvancedTuningAxis() {
        GroundTuningAxes advanced = GroundTuningAxes.STOCK
                .withAxis(0, 0.25f).withAxis(1, -0.15f).withAxis(2, 0.4f)
                .withAxis(3, -0.5f).withAxis(6, 0.1f).withAxis(7, 0.6f)
                .withAxis(8, -0.35f).withAxis(11, 0.2f).withAxis(14, -0.45f)
                .withAxis(16, 0.55f).withAxis(18, -0.6f).withAxis(19, 0.3f)
                .withAxis(20, 0.7f);
        VehicleTuning tuning = new VehicleTuning(0.25f, -0.5f, 0.1f, 0.2f, -0.3f,
                0.4f, -0.2f, 0.1f, "Workshop", advanced);
        InstView instance = new InstView(INSTANCE_ID, "p:car", "Car", "vehicle.car.name",
                100f, 100f, 50f, 60f, "STORED", new ToggleView(false, false, false, false),
                new StatsView(0, 0, 0L, 0, 0, 0), 0L, tuning);
        GuiStatePayload decoded = roundTrip(GuiStatePayload.CODEC,
                new GuiStatePayload("req", 0, ResultCode.OK, "", List.of(), List.of(instance),
                        List.of()));
        assertEquals(tuning, decoded.instances().get(0).tuning());
    }

    @Test
    void applyGroundTuningPayloadRoundTripsAdvancedAxes() {
        GroundTuningAxes advanced = GroundTuningAxes.STOCK
                .withAxis(0, 0.2f).withAxis(8, -0.3f).withAxis(15, 0.05f)
                .withAxis(16, 0.6f).withAxis(20, 0.55f);
        ApplyGroundTuningPayload payload = new ApplyGroundTuningPayload(INSTANCE_ID,
                0.1f, -0.2f, 0.3f, -0.4f, 0.5f, -0.6f, 0.7f, -0.8f, "Preset", 41, advanced);
        ApplyGroundTuningPayload decoded = roundTrip(ApplyGroundTuningPayload.CODEC, payload);
        assertEquals(payload, decoded);
        assertTrue(decoded.hasValidAxes());
        assertEquals(new VehicleTuning(0.1f, -0.2f, 0.3f, -0.4f, 0.5f, -0.6f, 0.7f,
                -0.8f, "Preset", advanced), decoded.toTuning());
    }

    @Test
    void applyGroundTuningDecodeRejectsOverlongPresetName() {
        withBuffer(buffer -> {
            buffer.writeUtf(INSTANCE_ID, VehicleProtocol.MAX_INSTANCE_ID_CHARS);
            for (int index = 0; index < 8; index++) {
                buffer.writeFloat(0f);
            }
            buffer.writeUtf("x".repeat(VehicleTuning.MAX_PRESET_NAME_CHARS + 1));
            buffer.writeVarInt(1);
            assertThrows(RuntimeException.class, () -> ApplyGroundTuningPayload.CODEC.decode(buffer));
        });
    }

    private static <T> T roundTrip(StreamCodec<RegistryFriendlyByteBuf, T> codec, T payload) {
        ByteBuf raw = Unpooled.buffer();
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(raw, RegistryAccess.EMPTY);
        try {
            codec.encode(buffer, payload);
            return codec.decode(buffer);
        } finally {
            raw.release();
        }
    }

    private static void withBuffer(BufferAction action) {
        ByteBuf raw = Unpooled.buffer();
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(raw, RegistryAccess.EMPTY);
        try {
            action.run(buffer);
        } finally {
            raw.release();
        }
    }

    @FunctionalInterface
    private interface BufferAction {
        void run(RegistryFriendlyByteBuf buffer);
    }
}
