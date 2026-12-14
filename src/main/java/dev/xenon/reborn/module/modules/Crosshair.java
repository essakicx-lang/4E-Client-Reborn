package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.ModeSetting;
import dev.xenon.reborn.setting.NumberSetting;

public class Crosshair extends Module {
    public final ModeSetting style = add(new ModeSetting("Style", "Plus", "Plus", "Dot", "Circle"));
    public final NumberSetting size = add(new NumberSetting("Size", 6, 2, 14, 1));
    public final NumberSetting gap = add(new NumberSetting("Gap", 3, 0, 8, 1));
    public final BooleanSetting dot = add(new BooleanSetting("Center Dot", true));
    public Crosshair() { super("Crosshair", "A clean crosshair in your theme colour that replaces the vanilla one.", Category.VISUALS); }
}
