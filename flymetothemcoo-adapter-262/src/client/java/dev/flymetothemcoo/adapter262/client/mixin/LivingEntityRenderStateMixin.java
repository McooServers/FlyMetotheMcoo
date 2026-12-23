package dev.flymetothemcoo.adapter262.client.mixin;

import dev.flymetothemcoo.adapter262.client.render.PassengerLivingEntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(LivingEntityRenderState.class)
public class LivingEntityRenderStateMixin implements PassengerLivingEntityRenderState {
    @Unique
    private PassengerLivingEntityRenderState.Store flyme$vehicleAttitude =
            new PassengerLivingEntityRenderState.Store();

    @Override
    public void flyme$setVehicleAttitude(float yaw, float pitch, float roll, float heave) {
        this.flyme$vehicleAttitude.set(yaw, pitch, roll, heave);
    }

    @Override
    public void flyme$clearVehicleAttitude() {
        this.flyme$vehicleAttitude.clear();
    }

    @Override
    public boolean flyme$hasVehicleAttitude() {
        return this.flyme$vehicleAttitude.active();
    }

    @Override
    public float flyme$vehicleYaw() {
        return this.flyme$vehicleAttitude.yaw();
    }

    @Override
    public float flyme$vehiclePitch() {
        return this.flyme$vehicleAttitude.pitch();
    }

    @Override
    public float flyme$vehicleRoll() {
        return this.flyme$vehicleAttitude.roll();
    }

    @Override
    public float flyme$vehicleHeave() {
        return this.flyme$vehicleAttitude.heave();
    }
}
