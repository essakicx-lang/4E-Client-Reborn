package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.NumberSetting;

public class TargetHud extends Module {
    public final NumberSetting range = add(new NumberSetting("Range", 6, 3, 20, 1));
    public TargetHud() { super("TargetHUD", "Shows health of the entity you are looking at.", Category.COMBAT); }
}
