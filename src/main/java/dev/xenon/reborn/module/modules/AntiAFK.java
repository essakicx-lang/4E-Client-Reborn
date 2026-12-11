package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.NumberSetting;
import net.minecraft.util.Hand;

/** Jumps and swings every so often so you are not kicked for being AFK. */
public class AntiAFK extends Module {
    public final NumberSetting interval = add(new NumberSetting("Interval (s)", 20, 5, 120, 5));
    private int timer;

    public AntiAFK() { super("AntiAFK", "Jumps and swings now and then so you don't get AFK-kicked.", Category.DONUT); }

    @Override public void onTick() {
        if (mc.player == null || ++timer < interval.get() * 20) return;
        timer = 0;
        if (mc.player.isOnGround()) mc.player.jump();
        mc.player.swingHand(Hand.MAIN_HAND);
    }
}
