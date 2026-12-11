package dev.xenon.reborn.mixin;

import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.module.modules.FreeLook;
import dev.xenon.reborn.module.modules.Freecam;
import net.minecraft.client.render.Camera;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow protected abstract void setRotation(float yaw, float pitch);
    @Shadow protected abstract void setPos(Vec3d pos);

    /** FreeLook: the camera uses the free-look angles instead of the player's. */
    @Redirect(method = "update", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/Camera;setRotation(FF)V"))
    private void xenon$freeLookRotation(Camera cam, float yaw, float pitch) {
        FreeLook fl = ModuleManager.get(FreeLook.class);
        if (fl.isEnabled()) setRotation(fl.yaw, fl.pitch);
        else setRotation(yaw, pitch);
    }

    /** Freecam: after vanilla positions the camera, move it to the free camera. */
    @Inject(method = "update", at = @At("TAIL"))
    private void xenon$freecam(World area, Entity focused, boolean thirdPerson, boolean inverse, float td, CallbackInfo ci) {
        Freecam fc = ModuleManager.get(Freecam.class);
        if (!fc.active()) return;
        setRotation(fc.yaw, fc.pitch);
        setPos(fc.lerped(td));
    }

    /** Render your own player while the camera is detached. */
    @Inject(method = "isThirdPerson", at = @At("HEAD"), cancellable = true)
    private void xenon$showSelf(CallbackInfoReturnable<Boolean> cir) {
        if (ModuleManager.get(Freecam.class).active()) cir.setReturnValue(true);
    }
}
