package dev.xenon.reborn.mixin;

import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.module.modules.Zoom;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import dev.xenon.reborn.module.modules.NoRender;
import net.minecraft.client.util.math.MatrixStack;

@Mixin(GameRenderer.class)
public class GameRendererMixin {
    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void xenon$zoom(Camera camera, float tickProgress, boolean changingFov, CallbackInfoReturnable<Float> cir) {
        Zoom zoom = ModuleManager.get(Zoom.class);
        if (zoom.isEnabled()) cir.setReturnValue(zoom.apply(cir.getReturnValue()));
        if (changingFov) dev.xenon.reborn.util.Projection.fov = cir.getReturnValue();
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void xenon$frame(net.minecraft.client.render.RenderTickCounter counter, boolean tick, CallbackInfo ci) {
        dev.xenon.reborn.util.UI.frame();
    }

    /** The hurt tilt + view bob matrix, right before renderWorld multiplies it into the projection. */
    @ModifyArg(method = "renderWorld", at = @At(value = "INVOKE", target = "Lorg/joml/Matrix4f;mul(Lorg/joml/Matrix4fc;)Lorg/joml/Matrix4f;", ordinal = 0))
    private org.joml.Matrix4fc xenon$captureBob(org.joml.Matrix4fc bob) {
        dev.xenon.reborn.util.Projection.captureBob(bob);
        return bob;
    }

    @Inject(method = "tiltViewWhenHurt", at = @At("HEAD"), cancellable = true)
    private void xenon$noHurtCam(MatrixStack matrices, float tickProgress, CallbackInfo ci) {
        NoRender nr = ModuleManager.get(NoRender.class);
        if (nr.isEnabled() && nr.hurtCam.get()) ci.cancel();
    }
}
