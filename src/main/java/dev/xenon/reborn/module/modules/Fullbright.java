package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.util.NightVision;

public class Fullbright extends Module {
    public Fullbright() { super("Fullbright", "See clearly in the dark (client-side night vision).", Category.RENDER); }

    @Override public void onTick() { NightVision.keep(mc); }

    @Override public void onDisable() {
        if (!dev.xenon.reborn.module.ModuleManager.get(Xray.class).isEnabled()) NightVision.clear(mc);
    }
}
