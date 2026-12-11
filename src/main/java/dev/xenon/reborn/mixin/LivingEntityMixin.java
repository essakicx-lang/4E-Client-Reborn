package dev.xenon.reborn.mixin;

import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.module.modules.PopCounter;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public class LivingEntityMixin {
    /** Status 35 = totem of undying used, 3 = death. */
    @Inject(method = "handleStatus", at = @At("HEAD"))
    private void xenon$status(byte status, CallbackInfo ci) {
        if (!((Object) this instanceof PlayerEntity p) || !p.getEntityWorld().isClient()) return;
        if (status == 35 && p == net.minecraft.client.MinecraftClient.getInstance().player)
            ModuleManager.get(dev.xenon.reborn.module.modules.AutoDoubleHand.class).onSelfPop();
        PopCounter pc = ModuleManager.get(PopCounter.class);
        if (!pc.isEnabled()) return;
        if (status == 35) pc.onPop(p);
        else if (status == 3) pc.onDeath(p);
    }
}
