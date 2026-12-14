package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.NumberSetting;

public class Shockwave extends Module {
    public final NumberSetting radius = add(new NumberSetting("Range", 7, 3, 14, 0.5));
    public final NumberSetting duration = add(new NumberSetting("Time", 2000, 400, 2500, 50));
    public final NumberSetting trail = add(new NumberSetting("Fade", 4, 0.5, 6, 0.5));
    public final BooleanSetting outline = add(new BooleanSetting("Outline", true));
    public final BooleanSetting pillars = add(new BooleanSetting("Pillars", false));
    public final BooleanSetting lift = add(new BooleanSetting("Lift Blocks", false));
    public final NumberSetting liftHeight = add(new NumberSetting("Lift Height", 0.55, 0.2, 1.2, 0.05));
    public final BooleanSetting onJump = add(new BooleanSetting("On Jump", true));
    public final BooleanSetting onHit = add(new BooleanSetting("On Hit", false));
    public Shockwave() { super("Shockwave", "When you jump, a wave of light runs across the blocks around you.", Category.VISUALS); }
}
