package dev.xenon.reborn.mixin;

import dev.xenon.reborn.hud.Effects;
import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.module.modules.HiddenESP;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientPlayerInteractionManager.class)
public class ClientPlayerInteractionManagerMixin {
    @Inject(method = "attackEntity", at = @At("HEAD"))
    private void xenon$onAttack(PlayerEntity player, Entity target, CallbackInfo ci) {
        Effects.onAttack(target);
    }

    // your own clicks and digs, so HiddenESP does not mark what you did yourself
    @Inject(method = "interactBlock", at = @At("HEAD"))
    private void xenon$onUse(ClientPlayerEntity player, Hand hand, BlockHitResult hit, CallbackInfoReturnable<ActionResult> cir) {
        ModuleManager.get(HiddenESP.class).onOwnClick(hit.getBlockPos());
    }

    @Inject(method = "attackBlock", at = @At("HEAD"))
    private void xenon$onDig(BlockPos pos, Direction side, CallbackInfoReturnable<Boolean> cir) {
        ModuleManager.get(HiddenESP.class).onOwnClick(pos);
    }

    @Inject(method = "updateBlockBreakingProgress", at = @At("HEAD"))
    private void xenon$onDigging(BlockPos pos, Direction side, CallbackInfoReturnable<Boolean> cir) {
        ModuleManager.get(HiddenESP.class).onOwnClick(pos);
    }
}
