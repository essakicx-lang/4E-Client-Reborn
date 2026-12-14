package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.ModeSetting;

/** Your active effects in a panel: icon, level, time left and a bar that runs down. */
public class PotionHud extends Module {
    public final ModeSetting side = add(new ModeSetting("Side", "Right", "Right", "Left"));
    public final BooleanSetting hideVanilla = add(new BooleanSetting("Hide Vanilla Icons", true));

    public PotionHud() { super("PotionHUD", "Your effects with their level, time left and a bar that runs down.", Category.HUD); }
}
