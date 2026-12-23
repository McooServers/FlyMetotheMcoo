package dev.flymetothemcoo.adapter262.net;

import dev.flymetothemcoo.core.appearance.AmbientLightMode;
import dev.flymetothemcoo.core.appearance.VehicleAppearance;
import net.minecraft.network.RegistryFriendlyByteBuf;

/**
 * Binary layout shared by {@code v4/apply_appearance}, {@code v4/proxy_appearance} and the
 * appearance section of {@code v4/gui_state}.
 *
 * <p>The layout writes nine fixed fields (two optional colors, the ambient block and the smoke
 * block). Decoding always rebuilds through the {@link VehicleAppearance} compact constructor, so
 * even a hostile frame is normalized before it can reach rendering code.</p>
 */
public final class AppearanceCodec {
    private AppearanceCodec() {
    }

    public static void write(RegistryFriendlyByteBuf buffer, VehicleAppearance appearance) {
        VehicleAppearance value = appearance == null ? VehicleAppearance.DEFAULT : appearance;
        buffer.writeInt(value.primaryLightRgb());
        buffer.writeInt(value.accentLightRgb());
        buffer.writeBoolean(value.ambientEnabled());
        buffer.writeVarInt(value.ambientMode().wireId());
        buffer.writeInt(value.ambientPrimaryRgb());
        buffer.writeInt(value.ambientSecondaryRgb());
        buffer.writeFloat(value.ambientCycleSeconds());
        buffer.writeBoolean(value.smokeEnabled());
        buffer.writeInt(value.smokeRgb());
    }

    public static VehicleAppearance read(RegistryFriendlyByteBuf buffer) {
        int primaryLightRgb = buffer.readInt();
        int accentLightRgb = buffer.readInt();
        boolean ambientEnabled = buffer.readBoolean();
        AmbientLightMode ambientMode = AmbientLightMode.fromWireId(buffer.readVarInt());
        int ambientPrimaryRgb = buffer.readInt();
        int ambientSecondaryRgb = buffer.readInt();
        float ambientCycleSeconds = buffer.readFloat();
        boolean smokeEnabled = buffer.readBoolean();
        int smokeRgb = buffer.readInt();
        return new VehicleAppearance(primaryLightRgb, accentLightRgb, ambientEnabled, ambientMode,
                ambientPrimaryRgb, ambientSecondaryRgb, ambientCycleSeconds, smokeEnabled, smokeRgb);
    }
}
