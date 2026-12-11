package dev.xenon.reborn.mixin;

import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.module.modules.Fog;
import net.minecraft.client.option.CloudRenderMode;
import net.minecraft.client.render.CloudRenderer;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fog with Hide Sky on also hides the clouds, which would otherwise draw on top of the fog wall. */
@Mixin(CloudRenderer.class)
public class CloudRendererMixin {
    @Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true)
    private void xenon$hideClouds(int color, CloudRenderMode mode, float height, Vec3d cam, long time, float tick, CallbackInfo ci) {
        Fog f = ModuleManager.get(Fog.class);
        if (f != null && f.isEnabled() && f.sky.get()) ci.cancel();
    }
}
