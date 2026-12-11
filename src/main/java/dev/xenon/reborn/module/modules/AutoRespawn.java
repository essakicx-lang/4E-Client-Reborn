package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.NumberSetting;
import net.minecraft.client.gui.screen.DeathScreen;

/** Clicks respawn for you after you die. */
public class AutoRespawn extends Module {
    public final NumberSetting delay = add(new NumberSetting("Delay", 5, 0, 40, 1));
    private int timer;
    private boolean requested;

    public AutoRespawn() { super("AutoRespawn", "Respawns you automatically after you die.", Category.UTILITIES); }

    @Override public void onTick() {
        if (!(mc.currentScreen instanceof DeathScreen) || mc.world.getLevelProperties().isHardcore()) { timer = 0; requested = false; return; }
        timer++;
        // ask once after the delay, then again every two seconds only if the server has not respawned us yet;
        // the death screen closes by itself when the respawn arrives
        if (!requested ? timer < delay.get() : timer < 40) return;
        timer = 0;
        requested = true;
        mc.player.requestRespawn();
    }
}
