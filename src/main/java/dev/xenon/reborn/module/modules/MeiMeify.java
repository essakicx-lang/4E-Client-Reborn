package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.NumberSetting;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.sound.SoundEvents;

/**
 * Turns you into Mei Mei, the "tole tole" cat, as a full 3D model (see MeiMeiModel). Only on your screen: the
 * player model is hidden and the cat is drawn where they stand, following their turning, walking and sneaking.
 */
public class MeiMeify extends Module {
    public final NumberSetting size = add(new NumberSetting("Size", 1.0, 0.4, 3.0, 0.1));
    public final BooleanSetting others = add(new BooleanSetting("Other Players", false));
    public final BooleanSetting meow = add(new BooleanSetting("Meow", true));

    public MeiMeify() { super("Mei Meify", "Turns you into a 3D Mei Mei, the tole tole cat (third person).", Category.RENDER); }

    @Override public void onEnable() {
        if (meow.get() && mc.player != null) mc.getSoundManager().play(PositionedSoundInstance.ui(SoundEvents.ENTITY_CAT_AMBIENT, 1f));
    }

    /** True for a player who should be drawn as Mei Mei instead of their own model. */
    public boolean applies(Object entity) {
        if (!isEnabled() || !(entity instanceof PlayerEntity p) || mc.world == null) return false;
        return p == mc.player || others.get();
    }
}
