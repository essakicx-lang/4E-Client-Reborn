package dev.xenon.reborn.util;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;

/**
 * The client-side night vision used by Fullbright and Xray. It has no icon and no particles, which is how it is
 * told apart from a real potion: a real night vision effect is never overwritten or removed by these modules.
 */
public final class NightVision {
    private NightVision() {}

    private static boolean ours(StatusEffectInstance e) {
        return e != null && !e.shouldShowIcon() && !e.shouldShowParticles() && e.getAmplifier() == 0;
    }

    public static void keep(MinecraftClient mc) {
        if (mc.player == null) return;
        StatusEffectInstance cur = mc.player.getStatusEffect(StatusEffects.NIGHT_VISION);
        if (cur == null || (ours(cur) && cur.getDuration() < 400))
            mc.player.addStatusEffect(new StatusEffectInstance(StatusEffects.NIGHT_VISION, 1200, 0, false, false, false));
    }

    public static void clear(MinecraftClient mc) {
        if (mc.player != null && ours(mc.player.getStatusEffect(StatusEffects.NIGHT_VISION)))
            mc.player.removeStatusEffect(StatusEffects.NIGHT_VISION);
    }
}
