package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.ModeSetting;
import dev.xenon.reborn.setting.NumberSetting;

public class Ambience extends Module {
    public final ModeSetting colors = add(new ModeSetting("Colors", "Gradient", "Theme", "Gradient", "Rainbow"));
    public final BooleanSetting aurora = add(new BooleanSetting("Aurora", true));
    public final NumberSetting auroraBrightness = add(new NumberSetting("Aurora Glow", 1.3, 0.2, 3, 0.05));
    public final NumberSetting auroraHeight = add(new NumberSetting("Aurora Height", 1.2, 0.4, 2.5, 0.05));
    public final NumberSetting auroraDistance = add(new NumberSetting("Aurora Range", 110, 40, 220, 5));
    public final NumberSetting auroraLayers = add(new NumberSetting("Aurora Layers", 3, 1, 5, 1));
    public final NumberSetting auroraSpeed = add(new NumberSetting("Aurora Speed", 1, 0, 3, 0.1));
    public final BooleanSetting skyLines = add(new BooleanSetting("Sky Lines", true));
    public final NumberSetting lineCount = add(new NumberSetting("Line Count", 8, 1, 16, 1));
    public final NumberSetting lineWidth = add(new NumberSetting("Line Width", 2.5, 1, 6, 0.5));
    public final BooleanSetting lineGlow = add(new BooleanSetting("Line Glow", true));
    public final BooleanSetting stars = add(new BooleanSetting("Stars", true));
    public final NumberSetting starCount = add(new NumberSetting("Stars Amount", 140, 20, 500, 10));
    public final NumberSetting tint = add(new NumberSetting("Screen Tint", 0.35, 0, 1, 0.05));
    public Ambience() { super("Ambience", "Glowing aurora, flashing sky lines, twinkling stars and a screen tint, all adjustable.", Category.RENDER); }
}
