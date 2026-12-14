package dev.xenon.reborn.mixin;

import dev.xenon.reborn.module.modules.TimeChanger;
import dev.xenon.reborn.module.modules.Weather;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** TimeChanger and Weather: what your own (client) world reports. The server's world is never touched. */
@Mixin(World.class)
public abstract class WorldMixin {
    @Inject(method = "getTimeOfDay", at = @At("HEAD"), cancellable = true)
    private void xenon$time(CallbackInfoReturnable<Long> cir) {
        long t = TimeChanger.override;
        if (t >= 0 && ((World) (Object) this).isClient()) cir.setReturnValue(t);
    }

    @Inject(method = "getRainGradient", at = @At("HEAD"), cancellable = true)
    private void xenon$rain(float delta, CallbackInfoReturnable<Float> cir) {
        float[] w = Weather.override;
        if (w != null && ((World) (Object) this).isClient()) cir.setReturnValue(w[0]);
    }

    @Inject(method = "getThunderGradient", at = @At("HEAD"), cancellable = true)
    private void xenon$thunder(float delta, CallbackInfoReturnable<Float> cir) {
        float[] w = Weather.override;
        if (w != null && ((World) (Object) this).isClient()) cir.setReturnValue(w[1]);
    }
}
