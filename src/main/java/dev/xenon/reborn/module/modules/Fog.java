package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.ModeSetting;
import dev.xenon.reborn.setting.NumberSetting;

/** Thick theme-coloured fog, like the pink haze in the reference clips. Purely visual. */
public class Fog extends Module {
    public final ModeSetting mode = add(new ModeSetting("Fog Mode", "Overlay", "Overlay", "Vanilla", "Both"));
    public final ModeSetting color = add(new ModeSetting("Color", "Theme", "Theme", "Light", "Deep", "Vanilla"));
    public final NumberSetting start = add(new NumberSetting("Start Distance", 2, 0, 96, 1));
    public final NumberSetting end = add(new NumberSetting("End Distance", 32, 8, 256, 4));
    public final NumberSetting strength = add(new NumberSetting("Density", 1.0, 0, 1, 0.05));
    public final NumberSetting brightness = add(new NumberSetting("Fog Brightness", 1.0, 0.2, 1.5, 0.05));
    public final BooleanSetting sky = add(new BooleanSetting("Hide Sky", true));
    public final BooleanSetting dayNight = add(new BooleanSetting("Night Dimming", false));
    public Fog() { super("Fog", "Thick glowing theme-coloured fog with adjustable distance and colour.", Category.RENDER); }
}
