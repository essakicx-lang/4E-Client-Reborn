package dev.xenon.reborn.mixin;

import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.module.modules.MeiMeify;
import net.minecraft.client.render.entity.EntityRenderManager;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Mei Meify: a swapped player hands in their stand-in cat's render state, so the cat is drawn where they stand. */
@Mixin(EntityRenderManager.class)
public abstract class EntityRenderManagerMixin {
    @Shadow public abstract <E extends Entity> EntityRenderState getAndUpdateRenderState(E entity, float tickDelta);

    @Inject(method = "getAndUpdateRenderState", at = @At("HEAD"), cancellable = true)
    private <E extends Entity> void lovemacros$meiMei(E entity, float tickDelta, CallbackInfoReturnable<EntityRenderState> cir) {
        MeiMeify mm = ModuleManager.get(MeiMeify.class);
        if (!mm.applies(entity)) return;
        try {
            PlayerEntity p = (PlayerEntity) entity;
            EntityRenderState s = getAndUpdateRenderState(mm.catFor(p), tickDelta);
            mm.finish(p, s, tickDelta);
            cir.setReturnValue(s);
        } catch (Throwable t) {
            dev.xenon.reborn.XenonClient.failed("Mei Meify", t); // fall back to drawing the player as normal
        }
    }
}
