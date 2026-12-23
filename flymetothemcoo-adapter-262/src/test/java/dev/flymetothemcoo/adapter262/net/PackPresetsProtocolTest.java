package dev.flymetothemcoo.adapter262.net;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.flymetothemcoo.adapter262.net.VehicleProtocol.GuiStatePayload;
import dev.flymetothemcoo.core.ResultCode;
import dev.flymetothemcoo.core.appearance.AmbientLightMode;
import dev.flymetothemcoo.core.appearance.OfficialAppearancePresets.AppearancePreset;
import dev.flymetothemcoo.core.appearance.VehicleAppearance;
import dev.flymetothemcoo.core.net.VehicleViews.DefView;
import dev.flymetothemcoo.core.net.VehicleViews.TuningBoundsView;
import dev.flymetothemcoo.core.net.VehicleViews.TuningStockView;
import dev.flymetothemcoo.core.physics.OfficialTuningPresets.TuningPreset;
import dev.flymetothemcoo.core.physics.VehicleTuning;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import org.junit.jupiter.api.Test;

/** Wire contracts for pack-authored preset lists in the GUI state payload. */
class PackPresetsProtocolTest {
    @Test
    void guiStateRoundTripsPackTuningAndAppearancePresets() {
        TuningPreset tuningPreset = new TuningPreset("pack_tuning_1",
                "test.preset.tuning.one", "Pack Grip", "test.preset.tuning.one.desc",
                "Pack grip description",
                new VehicleTuning(0.2f, -0.3f, 0.1f, 0.4f, -0.2f, 0.1f, 0.2f, -0.1f,
                        "Pack Grip"));
        AppearancePreset appearancePreset = new AppearancePreset("pack_appearance_1",
                "test.preset.appearance.one", "Pack Ice",
                "test.preset.appearance.one.desc", "Pack ice description",
                new VehicleAppearance(0x112233, 0x445566, true, AmbientLightMode.BREATHE,
                        0x778899, 0xAABBCC, 5.0f, true, 0x00FF00));
        DefView def = def(List.of(tuningPreset), List.of(appearancePreset));

        GuiStatePayload decoded = roundTrip(GuiStatePayload.CODEC,
                new GuiStatePayload("req", 0, ResultCode.OK, "", List.of(def), List.of(),
                        List.of()));

        assertEquals(List.of(tuningPreset), decoded.defs().get(0).packTuningPresets());
        assertEquals(List.of(appearancePreset), decoded.defs().get(0).packAppearancePresets());
    }

    @Test
    void defViewAndWireCapPresetListsAtFour() {
        List<TuningPreset> tuning = new ArrayList<>();
        List<AppearancePreset> appearance = new ArrayList<>();
        for (int index = 0; index < 6; index++) {
            tuning.add(new TuningPreset("t" + index, "", "T" + index, "", "D" + index,
                    VehicleTuning.STOCK));
            appearance.add(new AppearancePreset("a" + index, "", "A" + index, "", "D" + index,
                    VehicleAppearance.DEFAULT));
        }
        DefView def = def(tuning, appearance);
        assertEquals(4, def.packTuningPresets().size());
        assertEquals(4, def.packAppearancePresets().size());

        GuiStatePayload decoded = roundTrip(GuiStatePayload.CODEC,
                new GuiStatePayload("req", 0, ResultCode.OK, "", List.of(def), List.of(),
                        List.of()));
        assertEquals(4, decoded.defs().get(0).packTuningPresets().size());
        assertEquals(4, decoded.defs().get(0).packAppearancePresets().size());
    }

    private static DefView def(List<TuningPreset> tuningPresets,
                               List<AppearancePreset> appearancePresets) {
        return new DefView("p:car", "Car", "vehicle.car.name", "GROUND", 0, true, false,
                List.of(), List.of(), List.of(), false, "", 30f, 0, 100f, 1, false, 100f,
                TuningBoundsView.LOCKED, "GROUND_BASIC", TuningStockView.EMPTY,
                tuningPresets, appearancePresets);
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
}
