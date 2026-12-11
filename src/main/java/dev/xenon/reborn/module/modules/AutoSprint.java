package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;

public class AutoSprint extends Module {
    public AutoSprint() { super("AutoSprint", "Keeps you sprinting while moving forward.", Category.UTILITIES); }

    @Override public void onTick() {
        if (mc.player == null) return;
        if (mc.options.forwardKey.isPressed() && !mc.player.isSneaking() && !mc.player.horizontalCollision)
            mc.player.setSprinting(true);
    }
}
