package dev.xenon.reborn.mixin;

import dev.xenon.reborn.XenonClient;
import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.module.modules.HiddenESP;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.BlockBreakingProgressS2CPacket;
import net.minecraft.network.packet.s2c.play.BlockEventS2CPacket;
import net.minecraft.network.packet.s2c.play.BlockUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.ChunkDeltaUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.PlaySoundS2CPacket;
import net.minecraft.network.packet.s2c.play.WorldEventS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feeds HiddenESP. Hooks at TAIL: the game first re-runs each of these on the main thread, so only that run gets here.
 * Block updates hook at HEAD instead, to see the block before it changes, and skip the first (network thread) pass.
 */
@Mixin(ClientPlayNetworkHandler.class)
public class ClientPlayNetworkHandlerMixin {
    @Inject(method = "onPlaySound", at = @At("TAIL"))
    private void xenon$sound(PlaySoundS2CPacket p, CallbackInfo ci) {
        // value().id() rather than the registry key: sounds sent as direct entries (like /playsound) have no key
        XenonClient.guard("HiddenESP sounds", () ->
                ModuleManager.get(HiddenESP.class).onSound(p.getSound().value().id(), p.getCategory(), p.getX(), p.getY(), p.getZ()));
    }

    @Inject(method = "onBlockEvent", at = @At("TAIL"))
    private void xenon$blockEvent(BlockEventS2CPacket p, CallbackInfo ci) {
        XenonClient.guard("HiddenESP block events", () -> ModuleManager.get(HiddenESP.class).onBlockEvent(p.getPos(), p.getBlock(), p.getType(), p.getData()));
    }

    @Inject(method = "onWorldEvent", at = @At("TAIL"))
    private void xenon$worldEvent(WorldEventS2CPacket p, CallbackInfo ci) {
        XenonClient.guard("HiddenESP world events", () -> ModuleManager.get(HiddenESP.class).onWorldEvent(p.getEventId(), p.getPos(), p.getData()));
    }

    @Inject(method = "onBlockBreakingProgress", at = @At("TAIL"))
    private void xenon$breaking(BlockBreakingProgressS2CPacket p, CallbackInfo ci) {
        XenonClient.guard("HiddenESP mining", () -> ModuleManager.get(HiddenESP.class).onBreaking(p.getEntityId(), p.getPos(), p.getProgress()));
    }

    @Inject(method = "onBlockUpdate", at = @At("HEAD"))
    private void xenon$blockUpdate(BlockUpdateS2CPacket p, CallbackInfo ci) {
        if (!MinecraftClient.getInstance().isOnThread()) return;
        XenonClient.guard("HiddenESP block updates", () -> ModuleManager.get(HiddenESP.class).onBlockChange(p.getPos(), p.getState()));
    }

    @Inject(method = "onChunkDeltaUpdate", at = @At("HEAD"))
    private void xenon$chunkDelta(ChunkDeltaUpdateS2CPacket p, CallbackInfo ci) {
        if (!MinecraftClient.getInstance().isOnThread()) return;
        HiddenESP hx = ModuleManager.get(HiddenESP.class);
        if (!hx.isEnabled()) return;
        XenonClient.guard("HiddenESP block updates", () -> p.visitUpdates((pos, state) -> hx.onBlockChange(pos.toImmutable(), state)));
    }
}
