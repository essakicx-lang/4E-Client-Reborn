package dev.xenon.reborn.mixin;

import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.module.modules.PlayerESP;
import dev.xenon.reborn.util.Theme;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public class EntityMixin {
    /** Mouse movement turns the free camera instead of the player while FreeLook / Freecam is on. */
    @Inject(method = "changeLookDirection", at = @At("HEAD"), cancellable = true)
    private void xenon$redirectLook(double dx, double dy, org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        if ((Object) this != net.minecraft.client.MinecraftClient.getInstance().player) return;
        var fc = ModuleManager.get(dev.xenon.reborn.module.modules.Freecam.class);
        var fl = ModuleManager.get(dev.xenon.reborn.module.modules.FreeLook.class);
        if (fc.active()) { fc.look(dx, dy); ci.cancel(); }
        else if (fl.isEnabled()) { fl.look(dx, dy); ci.cancel(); }
    }

    @Inject(method = "getTeamColorValue", at = @At("HEAD"), cancellable = true)
    private void xenon$glowColor(CallbackInfoReturnable<Integer> cir) {
        if ((Object) this instanceof PlayerEntity && ModuleManager.get(PlayerESP.class).isEnabled())
            cir.setReturnValue(Theme.lerp(Theme.LIGHT, 0xFFFFFFFF, 0.25) & 0xFFFFFF);
    }
}
