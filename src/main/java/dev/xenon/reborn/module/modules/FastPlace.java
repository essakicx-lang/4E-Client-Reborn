package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.NumberSetting;

public class FastPlace extends Module {
    public final NumberSetting delay = add(new NumberSetting("Delay", 0, 0, 3, 1));
    public FastPlace() { super("FastPlace", "Removes the delay between placing blocks.", Category.UTILITIES); }
    @Override public void onTick() { if (mc.itemUseCooldown > delay.get()) mc.itemUseCooldown = delay.get().intValue(); }
}
