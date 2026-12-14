package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.NumberSetting;

public class TargetESP extends Module {
    public final NumberSetting speed = add(new NumberSetting("Speed", 1.0, 0.3, 3, 0.1));
    public final NumberSetting comets = add(new NumberSetting("Comets", 3, 1, 5, 1));
    public TargetESP() { super("TargetESP", "Glowing comets orbit whoever you are fighting.", Category.VISUALS); }
}
