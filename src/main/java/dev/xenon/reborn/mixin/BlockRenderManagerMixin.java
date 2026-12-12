package dev.xenon.reborn.mixin;

import dev.xenon.reborn.module.modules.Xray;
import net.minecraft.block.BlockState;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.block.BlockRenderManager;
import net.minecraft.fluid.FluidState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockRenderView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockRenderManager.class)
public class BlockRenderManagerMixin {
    @Inject(method = "renderFluid", at = @At("HEAD"), cancellable = true)
    private void xenon$xrayFluids(BlockPos pos, BlockRenderView world, VertexConsumer vc, BlockState bs, FluidState fs, CallbackInfo ci) {
        if (Xray.active && !Xray.showFluids) ci.cancel();
    }
}
