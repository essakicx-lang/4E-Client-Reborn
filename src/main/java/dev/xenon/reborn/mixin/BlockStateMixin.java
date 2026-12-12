package dev.xenon.reborn.mixin;

import dev.xenon.reborn.module.modules.Xray;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractBlock.AbstractBlockState.class)
public class BlockStateMixin {
    /** Xray: everything except the chosen blocks is left out of the world mesh. */
    @Inject(method = "getRenderType", at = @At("HEAD"), cancellable = true)
    private void xenon$xrayHide(CallbackInfoReturnable<BlockRenderType> cir) {
        if (Xray.active && !Xray.isVisible(((BlockState) (Object) this).getBlock())) cir.setReturnValue(BlockRenderType.INVISIBLE);
    }

    /** Xray: no ambient-occlusion shading from the hidden blocks around ores. */
    @Inject(method = "getAmbientOcclusionLightLevel", at = @At("HEAD"), cancellable = true)
    private void xenon$xrayAo(BlockView world, BlockPos pos, CallbackInfoReturnable<Float> cir) {
        if (Xray.active) cir.setReturnValue(1f);
    }
}
