package dev.xenon.reborn.mixin;

import dev.xenon.reborn.module.modules.Xray;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Block.class)
public class BlockMixin {
    /** Xray: draw every face of a visible block, since its neighbours are hidden. */
    @Inject(method = "shouldDrawSide", at = @At("HEAD"), cancellable = true)
    private static void xenon$xraySides(BlockState state, BlockState other, Direction side, CallbackInfoReturnable<Boolean> cir) {
        if (Xray.active) cir.setReturnValue(Xray.isVisible(state.getBlock()) && !Xray.isVisible(other.getBlock()));
    }
}
