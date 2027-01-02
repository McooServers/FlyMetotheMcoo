package dev.flymetothemcoo.adapter262.mixin;

import dev.flymetothemcoo.adapter262.proxy.EntityProxyAccess;
import dev.flymetothemcoo.adapter262.proxy.ProxyClientHooks;
import dev.flymetothemcoo.core.ia.SeatTransform;
import dev.flymetothemcoo.core.physics.AirHitbox;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityDimensionsMixin implements EntityProxyAccess {
    @Shadow
    protected abstract void setRot(float yaw, float pitch);

    @Shadow
    private boolean onGround;

    @Unique
    private EntityDimensions flyme$customDimensions;

    @Unique
    private AirHitbox flyme$airBox;

    @Unique
    private boolean flyme$hasCustomSeat;

    @Unique
    private float flyme$seatX;

    @Unique
    private float flyme$seatY;

    @Unique
    private float flyme$seatZ;

    @Unique
    private boolean flyme$hasAttitude;

    @Unique
    private float flyme$flightYaw;

    @Unique
    private float flyme$flightPrevYaw;

    @Unique
    private float flyme$flightPitch;

    @Unique
    private float flyme$flightRoll;

    @Unique
    private int flyme$lastSeatYawTick = Integer.MIN_VALUE;

    @Override
    public void flyme$setCustomDimensions(float width, float height, float eyeHeight, boolean air) {
        this.flyme$customDimensions = EntityDimensions.fixed(width, height).withEyeHeight(eyeHeight);
        flyme$airBox = air ? new AirHitbox() : null;
        if (air && flyme$hasAttitude) {
            flyme$airBox.update(height, flyme$flightYaw, flyme$flightPitch, flyme$flightRoll);
        }
    }

    @Override
    public boolean flyme$hasCustomDimensions() {
        return this.flyme$customDimensions != null;
    }

    @Override
    public EntityDimensions flyme$getCustomDimensions() {
        return this.flyme$customDimensions;
    }

    @Override
    public void flyme$setSeatOffset(float x, float y, float z) {
        this.flyme$seatX = x;
        this.flyme$seatY = y;
        this.flyme$seatZ = z;
        this.flyme$hasCustomSeat = true;
    }

    @Override
    public boolean flyme$hasCustomSeat() {
        return this.flyme$hasCustomSeat;
    }

    @Override
    public float flyme$seatX() {
        return this.flyme$seatX;
    }

    @Override
    public float flyme$seatY() {
        return this.flyme$seatY;
    }

    @Override
    public float flyme$seatZ() {
        return this.flyme$seatZ;
    }

    @Override
    public void flyme$setFlightAttitude(float yaw, float pitch, float roll) {
        this.flyme$flightPrevYaw = this.flyme$hasAttitude ? this.flyme$flightYaw : yaw;
        this.flyme$flightYaw = yaw;
        this.flyme$flightPitch = pitch;
        this.flyme$flightRoll = roll;
        this.flyme$hasAttitude = true;
        if (flyme$airBox != null) {
            flyme$airBox.update(flyme$customDimensions.height(), yaw, pitch, roll);
            Entity self = (Entity) (Object) this;
            self.setBoundingBox(flyme$airBounds(self.position()));
        }
    }

    @Unique
    private AABB flyme$airBounds(Vec3 pos) {
        return flyme$customDimensions.makeBoundingBox(pos.x + flyme$airBox.x,
                pos.y + flyme$airBox.y, pos.z + flyme$airBox.z);
    }

    // Vanilla can rebuild the box after the attitude update, including during interpolation.
    @Inject(method = "makeBoundingBox(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/AABB;",
            at = @At("HEAD"), cancellable = true)
    private void flyme$airBoundsAt(Vec3 pos, CallbackInfoReturnable<AABB> cir) {
        if (flyme$airBox != null) {
            cir.setReturnValue(flyme$airBounds(pos));
        }
    }

    @Override
    public float flyme$flightYaw() {
        return this.flyme$flightYaw;
    }

    @Override
    public float flyme$flightPitch() {
        return this.flyme$flightPitch;
    }

    @Override
    public float flyme$flightRoll() {
        return this.flyme$flightRoll;
    }

    @Override
    public void flyme$setRot(float yaw, float pitch) {
        setRot(yaw, pitch);
    }

    @Override
    public void flyme$setOnGround(boolean onGround) {
        this.onGround = onGround;
    }

    @Inject(method = "getDimensions", at = @At("HEAD"), cancellable = true)
    private void flyme$overrideEntityDimensions(Pose pose, CallbackInfoReturnable<EntityDimensions> cir) {
        if (this.flyme$customDimensions != null) {
            cir.setReturnValue(this.flyme$customDimensions);
        }
    }

    @Inject(method = "positionRider(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity$MoveFunction;)V",
            at = @At("HEAD"), cancellable = true)
    private void flyme$positionProxyRider(Entity passenger, Entity.MoveFunction positionUpdater, CallbackInfo ci) {
        if (!this.flyme$hasCustomSeat) {
            return;
        }
        Entity self = (Entity) (Object) this;
        float yaw = this.flyme$hasAttitude ? this.flyme$flightYaw : self.getYRot();
        float pitch = this.flyme$hasAttitude ? this.flyme$flightPitch : self.getXRot();
        float roll = this.flyme$hasAttitude ? this.flyme$flightRoll : 0.0f;

        Vec3 attachment = passenger.getVehicleAttachmentPoint(self);
        SeatTransform.SeatPosition worldPos = SeatTransform.compute(
                self.getX(), self.getY(), self.getZ(), yaw, pitch, roll,
                this.flyme$seatX, this.flyme$seatY, this.flyme$seatZ,
                attachment.x, attachment.y, attachment.z);

        if (!self.level().isClientSide()) {
            // Server authority positions the rider only. Never overwrite the player's yRot here:
            // that fights the client's mouse look across network RTT and causes rubber-banding.
            positionUpdater.accept(passenger, worldPos.x(), worldPos.y(), worldPos.z());
            ci.cancel();
            return;
        }

        passenger.setPos(worldPos.x(), worldPos.y(), worldPos.z());

        boolean suppressed = ProxyClientHooks.isSeatYawSuppressed(self, passenger);
        if (!suppressed) {
            float deltaYaw = this.flyme$hasAttitude
                    ? Mth.wrapDegrees(this.flyme$flightYaw - this.flyme$flightPrevYaw)
                    : Mth.wrapDegrees(self.getYRot() - self.yRotO);
            // Apply the vehicle turn at most once per tick; some vanilla paths call
            // positionRider multiple times and would otherwise double-rotate the camera.
            if (Math.abs(deltaYaw) > 1.0E-4f && self.tickCount != this.flyme$lastSeatYawTick) {
                this.flyme$lastSeatYawTick = self.tickCount;
                passenger.yRotO += deltaYaw;
                passenger.setYRot(passenger.getYRot() + deltaYaw);
            }
        }

        // Body follows the hull; head/camera yaw is only visual and is softly clamped so the
        // seated player stays inside the cockpit without ever snapping passenger.yRot.
        float relativeYaw = Mth.wrapDegrees(passenger.getYRot() - yaw);
        passenger.setYBodyRot(yaw);
        passenger.setYHeadRot(yaw + Mth.clamp(relativeYaw, -85.0f, 85.0f));

        positionUpdater.accept(passenger, worldPos.x(), worldPos.y(), worldPos.z());
        ci.cancel();
    }
}
